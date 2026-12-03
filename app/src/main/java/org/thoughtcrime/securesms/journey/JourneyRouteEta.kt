/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import android.location.Location
import android.location.LocationManager
import com.google.android.gms.maps.model.LatLng
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Local remaining-ETA math from a previously fetched OSRM route geometry.
 * Used so live GPS fixes are not sent to the public OSRM demo on a timer.
 */
object JourneyRouteEta {

  data class Progress(
    val distanceToRouteMeters: Double,
    val remainingMeters: Double,
    val etaMinutes: Int
  )

  @JvmStatic
  fun progress(
    lat: Double,
    lon: Double,
    route: List<LatLng>,
    totalMeters: Double,
    totalDurationSeconds: Double
  ): Progress? {
    if (route.size < 2 || totalMeters <= 0.0 || totalDurationSeconds <= 0.0) return null

    var bestDist = Double.POSITIVE_INFINITY
    var bestIndex = 0
    var bestT = 0.0
    for (i in 0 until route.size - 1) {
      val (dist, t) = distanceToSegmentMeters(lat, lon, route[i], route[i + 1])
      if (dist < bestDist) {
        bestDist = dist
        bestIndex = i
        bestT = t
      }
    }

    var remaining = (1.0 - bestT) * haversineMeters(route[bestIndex], route[bestIndex + 1])
    for (i in (bestIndex + 1) until route.size - 1) {
      remaining += haversineMeters(route[i], route[i + 1])
    }

    val etaMinutes = kotlin.math.ceil((remaining / totalMeters) * totalDurationSeconds / 60.0)
      .toInt()
      .coerceAtLeast(1)
    return Progress(bestDist, remaining, etaMinutes)
  }

  private fun distanceToSegmentMeters(lat: Double, lon: Double, a: LatLng, b: LatLng): Pair<Double, Double> {
    val ax = 0.0
    val ay = 0.0
    val bx = eastMeters(a.latitude, a.longitude, b.latitude, b.longitude)
    val by = northMeters(a.latitude, b.latitude)
    val px = eastMeters(a.latitude, a.longitude, lat, lon)
    val py = northMeters(a.latitude, lat)
    val len2 = bx * bx + by * by
    val t = if (len2 == 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
    val dx = px - t * bx
    val dy = py - t * by
    return sqrt(dx * dx + dy * dy) to t
  }

  private fun eastMeters(lat0: Double, lon0: Double, lat1: Double, lon1: Double): Double {
    val midLat = Math.toRadians((lat0 + lat1) / 2.0)
    return Math.toRadians(lon1 - lon0) * 6371000.0 * cos(midLat)
  }

  private fun northMeters(lat0: Double, lat1: Double): Double {
    return Math.toRadians(lat1 - lat0) * 6371000.0
  }

  @JvmStatic
  fun isUsableForRouting(location: Location): Boolean {
    if (location.provider == LocationManager.NETWORK_PROVIDER) return false
    if (location.hasAccuracy() && location.accuracy > 150f) return false
    return true
  }

  private fun haversineMeters(a: LatLng, b: LatLng): Double {
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val x = sin(dLat / 2) * sin(dLat / 2) +
      cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) *
      sin(dLon / 2) * sin(dLon / 2)
    return 2 * 6371000.0 * atan2(sqrt(x), sqrt(1 - x))
  }
}
