/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.net.Networking
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * New Zealand–scoped address search via OSM Nominatim.
 * Respects Nominatim usage policy with a descriptive User-Agent.
 * Uses Molly [Networking] so Tor / SOCKS proxy builds match tile egress.
 */
object NominatimNzClient {
  private val TAG = Log.tag(NominatimNzClient::class.java)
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
    .callTimeout(15, TimeUnit.SECONDS)
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build()

  data class PlaceResult(
    val displayName: String,
    val lat: Double,
    val lon: Double
  )

  @JvmStatic
  @Throws(IOException::class)
  fun search(query: String, limit: Int = 6): List<PlaceResult> {
    val q = query.trim()
    if (q.length < 2) return emptyList()
    throttle()

    val encoded = URLEncoder.encode(q, StandardCharsets.UTF_8.name())
    val url = "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&addressdetails=0&limit=$limit&countrycodes=nz"
    val request = Request.Builder()
      .url(url)
      .header("User-Agent", "Petasos/1.0 (NZ journey; https://petasos.im)")
      .header("Accept-Language", "en-NZ,en")
      .get()
      .build()

    client.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        throw IOException("Nominatim HTTP ${response.code}")
      }
      val body = response.body?.string().orEmpty()
      val array = JSONArray(body)
      val results = ArrayList<PlaceResult>(array.length())
      for (i in 0 until array.length()) {
        val obj = array.getJSONObject(i)
        results.add(
          PlaceResult(
            displayName = obj.optString("display_name"),
            lat = obj.getString("lat").toDouble(),
            lon = obj.getString("lon").toDouble()
          )
        )
      }
      Log.d(TAG, "Nominatim NZ returned ${results.size} for query length ${q.length}")
      return results
    }
  }

  /** Reverse-geocode a pin (GrapheneOS often has no Geocoder backends). */
  @JvmStatic
  fun reverse(lat: Double, lon: Double): PlaceResult? {
    throttle()

    return try {
      val latS = String.format(Locale.US, "%.6f", lat)
      val lonS = String.format(Locale.US, "%.6f", lon)
      val url = "https://nominatim.openstreetmap.org/reverse?lat=$latS&lon=$lonS&format=json&zoom=18&addressdetails=0"
      val request = Request.Builder()
        .url(url)
        .header("User-Agent", "Petasos/1.0 (NZ journey; https://petasos.im)")
        .header("Accept-Language", "en-NZ,en")
        .get()
        .build()
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return null
        val obj = JSONObject(response.body?.string().orEmpty())
        val name = obj.optString("display_name")
        if (name.isBlank()) return null
        PlaceResult(displayName = name, lat = lat, lon = lon)
      }
    } catch (e: Exception) {
      Log.w(TAG, "Nominatim reverse failed", e)
      null
    }
  }
}
