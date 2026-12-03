/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.regex.Pattern

/**
 * Dual-format journey ETA messages:
 * - Human text for every client
 * - Invisible Petasos trailer so peers can render an interactive map card
 *   (waiting / en route / arrived / parked) without sharing live GPS.
 */
object PetasosJourneyCodec {
  private const val MARKER = "\u2063CJ1:"
  private val TRAILER = Pattern.compile("\u2063CJ1:([A-Za-z0-9_\\-=]+)")

  data class Payload(
    val journeyId: String,
    val status: Status,
    val etaMinutes: Int,
    val destLat: Double,
    val destLon: Double,
    val destLabel: String = "",
    /** Optional parking pin when the driver parked away from the destination. */
    val parkLat: Double? = null,
    val parkLon: Double? = null
  )

  enum class Status(val wire: String) {
    WAITING("waiting"),
    ENROUTE("enroute"),
    ARRIVED("arrived"),
    PARKED("parked"),
    CANCELLED("cancelled");

    companion object {
      fun fromWire(value: String?): Status {
        return entries.firstOrNull { it.wire == value } ?: ENROUTE
      }
    }
  }

  @JvmStatic
  fun encodeHumanMessage(etaMinutes: Int, status: Status): String {
    return when (status) {
      Status.WAITING -> "Location shared. Waiting to start route."
      Status.ARRIVED -> "I've arrived."
      Status.PARKED -> "I've parked nearby."
      Status.CANCELLED -> "Journey cancelled."
      Status.ENROUTE -> {
        if (etaMinutes <= 0) "On my way."
        else if (etaMinutes == 1) "On my way. 1 minute away"
        else "On my way. $etaMinutes minutes away"
      }
    }
  }

  @JvmStatic
  fun statusLabel(status: Status, etaMinutes: Int): String {
    return when (status) {
      Status.WAITING -> "Waiting for route to start"
      Status.ENROUTE -> when {
        etaMinutes <= 0 -> "On the way"
        etaMinutes == 1 -> "1 minute away"
        else -> "$etaMinutes minutes away"
      }
      Status.ARRIVED -> "Arrived"
      Status.PARKED -> "Parked nearby"
      Status.CANCELLED -> "Cancelled"
    }
  }

  @JvmStatic
  fun encodeMessage(payload: Payload): String {
    val human = encodeHumanMessage(payload.etaMinutes, payload.status)
    val lat = String.format(Locale.US, "%.6f", payload.destLat)
    val lon = String.format(Locale.US, "%.6f", payload.destLon)
    val osm = buildString {
      append("https://www.openstreetmap.org/?mlat=$lat&mlon=$lon&zoom=14")
      append("&collie_eta=${payload.etaMinutes}&collie_s=${payload.status.wire}")
      append("&collie_jid=${payload.journeyId}")
      if (payload.parkLat != null && payload.parkLon != null) {
        append("&collie_plat=${String.format(Locale.US, "%.6f", payload.parkLat)}")
        append("&collie_plon=${String.format(Locale.US, "%.6f", payload.parkLon)}")
      }
    }
    // Pipe-delimited: id|status|eta|lat|lon|label|parkLat|parkLon
    val wire = listOf(
      payload.journeyId,
      payload.status.wire,
      payload.etaMinutes.toString(),
      lat,
      lon,
      payload.destLabel.replace('|', ' '),
      payload.parkLat?.let { String.format(Locale.US, "%.6f", it) }.orEmpty(),
      payload.parkLon?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()
    ).joinToString("|")
    val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(wire.toByteArray(StandardCharsets.UTF_8))
    return "$human\n$osm$MARKER$b64"
  }

  /** Append a WAITING trailer to a standardized location body when sharing a pin. */
  @JvmStatic
  @JvmOverloads
  fun appendWaitingTrailer(locationBody: String, destLat: Double, destLon: Double, destLabel: String, journeyId: String = UUID.randomUUID().toString()): String {
    val payload = Payload(
      journeyId = journeyId,
      status = Status.WAITING,
      etaMinutes = 0,
      destLat = destLat,
      destLon = destLon,
      destLabel = destLabel
    )
    val trailerOnly = encodeMessage(payload).substringAfter(MARKER).let { "$MARKER$it" }
    // Keep the location body clean; trailer is invisible. Drop Google Maps clutter for Petasos.
    return "${stripGoogleMapsFooter(locationBody).trimEnd()}$trailerOnly"
  }

  @JvmStatic
  fun stripGoogleMapsFooter(body: String): String {
    return body.replace(Regex("(?s)\\n\\nGoogle Maps:.*"), "").trimEnd()
  }

  @JvmStatic
  fun stripTrailerForDisplay(body: String): String {
    val payload = parse(body)
    if (payload != null) {
      return displayBody(payload)
    }
    return stripGoogleMapsFooter(TRAILER.matcher(body).replaceAll("").trim())
  }

  /** Clean bubble text for Petasos peers (status + destination; no geo/OSM/Google clutter). */
  @JvmStatic
  fun displayBody(payload: Payload): String {
    val label = payload.destLabel.ifBlank { String.format(Locale.US, "%.5f, %.5f", payload.destLat, payload.destLon) }
    return when (payload.status) {
      Status.WAITING -> "📍 $label\n${statusLabel(payload.status, payload.etaMinutes)}"
      Status.ENROUTE -> "📍 $label\n${statusLabel(payload.status, payload.etaMinutes)}"
      Status.ARRIVED -> "📍 $label\n${statusLabel(payload.status, payload.etaMinutes)}"
      Status.PARKED -> {
        val park = if (payload.parkLat != null && payload.parkLon != null) {
          String.format(Locale.US, " (%.5f, %.5f)", payload.parkLat, payload.parkLon)
        } else {
          ""
        }
        "📍 $label\n${statusLabel(payload.status, payload.etaMinutes)}$park"
      }
      Status.CANCELLED -> statusLabel(payload.status, payload.etaMinutes)
    }
  }

  @JvmStatic
  fun parse(body: String): Payload? {
    val matcher = TRAILER.matcher(body)
    if (!matcher.find()) return null
    return try {
      val wire = String(Base64.getUrlDecoder().decode(matcher.group(1)), StandardCharsets.UTF_8)
      val parts = wire.split('|')
      if (parts.size < 5) return null
      Payload(
        journeyId = parts[0].ifBlank { UUID.randomUUID().toString() },
        status = Status.fromWire(parts[1]),
        etaMinutes = parts[2].toIntOrNull() ?: 0,
        destLat = parts[3].toDouble(),
        destLon = parts[4].toDouble(),
        destLabel = parts.getOrNull(5).orEmpty(),
        parkLat = parts.getOrNull(6)?.toDoubleOrNull(),
        parkLon = parts.getOrNull(7)?.toDoubleOrNull()
      )
    } catch (_: Exception) {
      null
    }
  }

  @JvmStatic
  fun hasJourneyTrailer(body: String): Boolean = TRAILER.matcher(body).find()
}
