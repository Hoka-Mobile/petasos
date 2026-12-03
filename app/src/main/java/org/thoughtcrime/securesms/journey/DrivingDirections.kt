/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import android.content.Context
import org.signal.core.util.logging.Log

/**
 * Petasos keeps turn-by-turn entirely in-app on the OSM shim
 * (GrapheneOS-friendly: no Google Maps SDK, no third-party nav download).
 */
object DrivingDirections {
  private val TAG = Log.tag(DrivingDirections::class.java)

  /**
   * No-op hook: [JourneyActivity] owns route planning and live directions.
   * Callers must not launch external map apps for Start route.
   */
  fun openInApp(context: Context, lat: Double, lon: Double, label: String) {
    Log.d(TAG, "In-app OSM navigation only for $label ($lat,$lon) — no external app")
  }
}
