/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import android.content.Context
import org.signal.core.models.recipients.RecipientId

/**
 * Opens in-app Journey / ETA watch from geo or OSM URLs (no third-party maps app).
 * Shared by body URL clicks and link-preview taps.
 */
object JourneyLinkHandler {

  /**
   * @return true if the URL was handled as a Petasos NZ journey / location link
   */
  @JvmStatic
  fun openIfJourneyLink(
    context: Context,
    url: String,
    recipientId: RecipientId?,
    threadId: Long
  ): Boolean {
    val parsed = LocationFormat.parseFromText(url)
      ?: LocationFormat.parseFromText(url.replace('+', ' '))
      ?: return false
    if (!LocationFormat.isLikelyNewZealand(parsed.lat, parsed.lon)) return false

    val etaFromUrl = Regex("[?&]collie_eta=(\\d+)").find(url)?.groupValues?.getOrNull(1)?.toIntOrNull()
    val statusFromUrl = Regex("[?&]collie_s=([a-z]+)").find(url)?.groupValues?.getOrNull(1)
    val journeyIdFromUrl = Regex("[?&]collie_jid=([^&#]+)").find(url)?.groupValues?.getOrNull(1)
    val parkLat = Regex("[?&]collie_plat=([-0-9.]+)").find(url)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    val parkLon = Regex("[?&]collie_plon=([-0-9.]+)").find(url)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

    if (etaFromUrl != null || statusFromUrl != null) {
      JourneyActivity.openEtaWatch(
        context,
        parsed.lat,
        parsed.lon,
        parsed.label,
        etaFromUrl ?: 0,
        statusFromUrl,
        parkLat,
        parkLon
      )
      return true
    }

    if (recipientId != null && threadId >= 0) {
      JourneyActivity.openForDrive(
        context,
        recipientId,
        threadId,
        parsed.lat,
        parsed.lon,
        parsed.label,
        journeyIdFromUrl
      )
      return true
    }
    return false
  }
}
