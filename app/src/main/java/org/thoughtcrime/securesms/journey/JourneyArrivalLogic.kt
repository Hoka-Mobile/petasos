/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

/**
 * Pure rules for when GPS proximity should arm the near-destination / confirm-arrival chrome.
 * Straight-line distance alone is not enough: a coarse or stale fix can sit inside the arrive
 * radius while the planned drive is still kilometers long.
 */
object JourneyArrivalLogic {

  const val DEFAULT_ARRIVE_RADIUS_M = 100.0
  const val DEFAULT_MAX_ROUTE_REMAINING_M = 300.0
  const val DEFAULT_MAX_ETA_MINUTES = 2

  @JvmStatic
  @JvmOverloads
  fun shouldArmNearDestination(
    straightLineMeters: Double,
    etaMinutes: Int,
    routeRemainingMeters: Double,
    locationAccuracyMeters: Float? = null,
    arriveRadiusM: Double = DEFAULT_ARRIVE_RADIUS_M,
    maxRouteRemainingM: Double = DEFAULT_MAX_ROUTE_REMAINING_M,
    maxEtaMinutes: Int = DEFAULT_MAX_ETA_MINUTES
  ): Boolean {
    if (straightLineMeters > arriveRadiusM) return false
    if (locationAccuracyMeters != null && locationAccuracyMeters > arriveRadiusM) return false
    if (routeRemainingMeters > maxRouteRemainingM && etaMinutes > maxEtaMinutes) return false
    return true
  }
}
