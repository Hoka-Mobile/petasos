/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import java.util.Locale
import java.util.regex.Pattern

/**
 * Standardized Petasos location text and parsers for coordinates / geo URIs / OSM links (NZ-focused).
 */
object LocationFormat {
  // geo:-36.848460,174.763336 or geo:-36.848460,174.763336?q=Label
  private val GEO = Pattern.compile(
    "geo:(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)(?:\\?[^\\s]*)?",
    Pattern.CASE_INSENSITIVE
  )

  // bare coordinates: -36.848460, 174.763336
  private val COORDS = Pattern.compile(
    "(?<!\\d)(-?(?:3[6-9]|4[0-7])\\.\\d{3,8})\\s*,\\s*(-?(?:16[6-9]|17[0-9]|18[0-1])\\.\\d{3,8})(?!\\d)"
  )

  // openstreetmap.org/?mlat=..&mlon=..
  private val OSM = Pattern.compile(
    "openstreetmap\\.org/[^\\s]*[?&]mlat=(-?\\d+(?:\\.\\d+)?)[^\\s]*[?&]mlon=(-?\\d+(?:\\.\\d+)?)",
    Pattern.CASE_INSENSITIVE
  )

  // maps.google.com/maps?q=lat,lon
  private val GMAPS = Pattern.compile(
    "maps\\.google\\.com/maps\\?q=(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)",
    Pattern.CASE_INSENSITIVE
  )

  data class ParsedLocation(
    val lat: Double,
    val lon: Double,
    val label: String = ""
  )

  fun standardizedBody(address: String, lat: Double, lon: Double): String {
    val latS = String.format(Locale.US, "%.6f", lat)
    val lonS = String.format(Locale.US, "%.6f", lon)
    val label = address.trim().ifEmpty { "$latS, $lonS" }
    return buildString {
      append("📍 ").append(label).append('\n')
      append("geo:").append(latS).append(',').append(lonS)
      if (address.isNotBlank()) {
        append("?q=").append(address.trim())
      }
      append('\n')
      append("OpenStreetMap: https://www.openstreetmap.org/?mlat=").append(latS)
        .append("&mlon=").append(lonS).append("&zoom=16")
    }
  }

  fun parseFromText(body: String): ParsedLocation? {
    GEO.matcher(body).let { m ->
      if (m.find()) {
        return ParsedLocation(m.group(1)!!.toDouble(), m.group(2)!!.toDouble())
      }
    }
    OSM.matcher(body).let { m ->
      if (m.find()) {
        return ParsedLocation(m.group(1)!!.toDouble(), m.group(2)!!.toDouble())
      }
    }
    GMAPS.matcher(body).let { m ->
      if (m.find()) {
        return ParsedLocation(m.group(1)!!.toDouble(), m.group(2)!!.toDouble())
      }
    }
    COORDS.matcher(body).let { m ->
      if (m.find()) {
        return ParsedLocation(m.group(1)!!.toDouble(), m.group(2)!!.toDouble())
      }
    }
    return null
  }

  /** Rough NZ bounding box used to prefer local coords (includes Chatham Islands ~176°W). */
  fun isLikelyNewZealand(lat: Double, lon: Double): Boolean {
    if (lat !in -47.5..-34.0) return false
    // Mainland / Stewart: 166E–179E; Chatham: ~176.5W (−176.5) which also appears as ~183.5
    return lon in 166.0..179.0 || lon in -180.0..-175.0 || lon in 179.0..184.0
  }
}
