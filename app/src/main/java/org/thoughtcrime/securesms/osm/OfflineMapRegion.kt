/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.osm

import org.osmdroid.util.BoundingBox

/**
 * Offline tile packs users can download. Smaller regions finish much faster.
 */
enum class OfflineMapRegion(
  val id: String,
  val bbox: BoundingBox,
  val zoomMin: Int,
  val zoomMax: Int,
  /** Minimum saved bytes before the pack is considered ready. */
  val minReadyBytes: Long
) {
  /**
   * Greater Auckland metro — street-level for local driving (~1k tiles).
   * Bbox covers CBD, North Shore, West, South through Manukau / Airport.
   */
  AUCKLAND(
    id = "auckland",
    bbox = BoundingBox(-36.55, 175.05, -37.15, 174.55),
    zoomMin = 10,
    zoomMax = 14,
    minReadyBytes = 20_000L
  ),

  /**
   * Nationwide overview for highways / cities (no deep street zoom — use Auckland for that).
   * Zoom capped at 10 so the pack stays downloadable in a few minutes with parallel fetch.
   */
  NEW_ZEALAND(
    id = "nz",
    bbox = BoundingBox(-34.0, 179.0, -47.5, 166.0),
    zoomMin = 6,
    zoomMax = 10,
    minReadyBytes = 50_000L
  );
}
