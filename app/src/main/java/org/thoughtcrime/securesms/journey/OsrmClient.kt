/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.net.Networking
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

/**
 * Driving routes / ETA via the public OSRM demo server (covers New Zealand).
 * Used for in-app Petasos navigation on GrapheneOS (no Google Directions SDK).
 * Uses Molly [Networking] so Tor / SOCKS proxy builds can reach OSRM the same way as tiles.
 */
object OsrmClient {
  private val TAG = Log.tag(OsrmClient::class.java)
  private const val MIN_INTERVAL_MS = 1100L
  private val requestLock = Any()
  @Volatile private var lastRequestAt = 0L

  private fun throttle() {
    synchronized(requestLock) {
      val wait = lastRequestAt + MIN_INTERVAL_MS - System.currentTimeMillis()
      if (wait > 0) {
        try {
          Thread.sleep(wait)
        } catch (_: InterruptedException) {
          Thread.currentThread().interrupt()
        }
      }
      lastRequestAt = System.currentTimeMillis()
    }
  }

  private val client = OkHttpClient.Builder()
    .socketFactory(Networking.socketFactory)
    .proxySelector(Networking.proxySelectorForSocks)
    .dns(Networking.dns)
    .callTimeout(20, TimeUnit.SECONDS)
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()

  data class Maneuver(
    val instruction: String,
    val locationLat: Double,
    val locationLon: Double,
    val distanceMeters: Double
  )

  data class RouteSummary(
    val durationSeconds: Double,
    val distanceMeters: Double,
    /** Encoded polyline geometry (optional; overview=simplified/full). */
    val geometryPolyline: String? = null,
    val steps: List<Maneuver> = emptyList()
  ) {
    val etaMinutes: Int
      get() = ceil(durationSeconds / 60.0).toInt().coerceAtLeast(1)
  }

  @Throws(IOException::class)
  fun drivingRoute(
    fromLat: Double,
    fromLon: Double,
    toLat: Double,
    toLon: Double,
    withGeometry: Boolean = false,
    withSteps: Boolean = false
  ): RouteSummary {
    throttle()
    val overview = when {
      withGeometry || withSteps -> "full"
      else -> "false"
    }
    val steps = if (withSteps) "true" else "false"
    val url =
      "https://router.project-osrm.org/route/v1/driving/" +
        "$fromLon,$fromLat;$toLon,$toLat?overview=$overview&geometries=polyline&steps=$steps"
    val request = Request.Builder()
      .url(url)
      .header("User-Agent", "Petasos/1.0 (NZ journey; https://petasos.im)")
      .get()
      .build()

    client.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        throw IOException("OSRM HTTP ${response.code}")
      }
      val root = JSONObject(response.body?.string().orEmpty())
      if (root.optString("code") != "Ok") {
        throw IOException("OSRM code=${root.optString("code")}")
      }
      val route = root.getJSONArray("routes").getJSONObject(0)
      val maneuvers = mutableListOf<Maneuver>()
      if (withSteps) {
        val legs = route.optJSONArray("legs")
        if (legs != null) {
          for (i in 0 until legs.length()) {
            val stepsArr = legs.getJSONObject(i).optJSONArray("steps") ?: continue
            for (s in 0 until stepsArr.length()) {
              val step = stepsArr.getJSONObject(s)
              val man = step.optJSONObject("maneuver")
              val loc = man?.optJSONArray("location")
              val name = step.optString("name").orEmpty()
              val type = man?.optString("type").orEmpty()
              val modifier = man?.optString("modifier").orEmpty()
              val instruction = buildString {
                if (type.isNotBlank()) append(type.replaceFirstChar { it.uppercase() })
                if (modifier.isNotBlank()) append(' ').append(modifier)
                if (name.isNotBlank()) append(" onto ").append(name)
              }.ifBlank { "Continue" }
              maneuvers.add(
                Maneuver(
                  instruction = instruction,
                  locationLat = loc?.optDouble(1) ?: 0.0,
                  locationLon = loc?.optDouble(0) ?: 0.0,
                  distanceMeters = step.optDouble("distance")
                )
              )
            }
          }
        }
      }
      val summary = RouteSummary(
        durationSeconds = route.getDouble("duration"),
        distanceMeters = route.getDouble("distance"),
        geometryPolyline = if (withGeometry || withSteps) route.optString("geometry", null) else null,
        steps = maneuvers
      )
      Log.d(TAG, "OSRM ETA ${summary.etaMinutes} min, ${summary.distanceMeters.toInt()} m, ${summary.steps.size} steps")
      return summary
    }
  }
}
