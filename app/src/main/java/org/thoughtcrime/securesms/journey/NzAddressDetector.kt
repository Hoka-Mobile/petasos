/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import java.util.regex.Pattern

/**
 * Conservative NZ free-text address detector for in-chat minimaps.
 * High precision over recall — avoids turning arbitrary numbers into cards.
 */
object NzAddressDetector {

  private val ROAD_TYPES =
    "Street|St|Road|Rd|Avenue|Ave|Drive|Dr|Lane|Ln|Crescent|Cres|Place|Pl|" +
      "Terrace|Tce|Way|Boulevard|Blvd|Parade|Pde|Quay|Highway|Hwy|Close|Cl"

  private val CITIES =
    "Auckland|Wellington|Christchurch|Hamilton|Tauranga|Dunedin|Palmerston\\s+North|" +
      "Napier|Hastings|Nelson|Rotorua|New\\s+Plymouth|Whangarei|Invercargill|" +
      "Lower\\s+Hutt|Upper\\s+Hutt|Porirua|Gisborne|Queenstown|Wanaka|Timaru|" +
      "Blenheim|Whanganui|Kapiti|Masterton|Levin|Ashburton|Pukekohe|Cambridge|" +
      "Te\\s+Awamutu|Tokoroa|Taupo|Kerikeri|New\\s+Zealand|NZ"

  // e.g. 12 Queen Street, Auckland 1010
  private val ADDRESS: Pattern = Pattern.compile(
    "\\b(\\d{1,4}[A-Za-z]?)\\s+([A-Za-z][A-Za-z' .\\-]{1,40})\\s+($ROAD_TYPES)\\b" +
      "(?:\\s*,\\s*([A-Za-z][A-Za-z' .\\-]{1,40}))?" +
      "(?:\\s*,\\s*($CITIES))?" +
      "(?:\\s+(\\d{4}))?\\b",
    Pattern.CASE_INSENSITIVE
  )

  data class Match(
    val raw: String,
    val query: String
  )

  /**
   * Returns the first high-confidence NZ street address in [body], or null.
   * Skips bodies that already carry structured geo/OSM/journey data.
   */
  @JvmStatic
  fun find(body: String): Match? {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return null
    if (PetasosJourneyCodec.hasJourneyTrailer(trimmed)) return null
    if (LocationFormat.parseFromText(trimmed) != null) return null
    if (trimmed.length < 10) return null

    val matcher = ADDRESS.matcher(trimmed)
    if (!matcher.find()) return null

    val raw = matcher.group().trim().replace(Regex("\\s+"), " ")
    val hasLocality = !matcher.group(4).isNullOrBlank() || !matcher.group(5).isNullOrBlank()
    val hasPostcode = !matcher.group(6).isNullOrBlank()
    if (!hasLocality && !hasPostcode) return null

    return Match(raw = raw, query = "$raw, New Zealand")
  }

  @JvmStatic
  fun looksLikeAddress(body: String): Boolean = find(body) != null
}
