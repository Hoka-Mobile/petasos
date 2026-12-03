/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves chat bodies into a journey payload for client-side minimaps.
 * Structured coords / trailers are resolved without the network.
 * Free-text Nominatim lookup is user-initiated only — never auto-run on bind
 * (that would leak incoming message content to nominatim.openstreetmap.org).
 */
object JourneyPlaceResolver {

  private val geocodeCache = ConcurrentHashMap<String, PetasosJourneyCodec.Payload>()

  /**
   * Synchronous resolve from already-known structure (trailer / geo / OSM).
   * Does not hit the network.
   */
  @JvmStatic
  fun resolveStructured(body: String): PetasosJourneyCodec.Payload? {
    PetasosJourneyCodec.parse(body)?.let { return it }

    val parsed = LocationFormat.parseFromText(body) ?: return null
    val label = extractLabel(body).ifBlank {
      String.format("%.5f, %.5f", parsed.lat, parsed.lon)
    }
    return PetasosJourneyCodec.Payload(
      journeyId = "geo-${parsed.lat}-${parsed.lon}",
      status = PetasosJourneyCodec.Status.WAITING,
      etaMinutes = 0,
      destLat = parsed.lat,
      destLon = parsed.lon,
      destLabel = label
    )
  }

  /**
   * NZ free-text address → Nominatim (cached). Call off the main thread,
   * and only after an explicit user tap — never while presenting a bubble.
   */
  @JvmStatic
  fun resolveNzAddressBlocking(body: String): PetasosJourneyCodec.Payload? {
    val match = NzAddressDetector.find(body) ?: return null
    geocodeCache[match.query]?.let { return it }

    return try {
      val results = NominatimNzClient.search(match.query, limit = 1)
      val hit = results.firstOrNull() ?: return null
      val payload = PetasosJourneyCodec.Payload(
        journeyId = "addr-${hit.lat}-${hit.lon}",
        status = PetasosJourneyCodec.Status.WAITING,
        etaMinutes = 0,
        destLat = hit.lat,
        destLon = hit.lon,
        destLabel = hit.displayName.ifBlank { match.raw }
      )
      geocodeCache[match.query] = payload
      payload
    } catch (_: Exception) {
      null
    }
  }

  private fun extractLabel(body: String): String {
    val first = body.lineSequence().firstOrNull()?.trim().orEmpty()
    return first.removePrefix("📍").trim()
  }
}
