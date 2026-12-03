/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneyArrivalLogicTest {

  @Test
  fun `rejects long remaining route even inside arrive radius`() {
    assertFalse(
      JourneyArrivalLogic.shouldArmNearDestination(
        straightLineMeters = 80.0,
        etaMinutes = 5,
        routeRemainingMeters = 3600.0
      )
    )
  }

  @Test
  fun `rejects coarse location fixes wider than arrive radius`() {
    assertFalse(
      JourneyArrivalLogic.shouldArmNearDestination(
        straightLineMeters = 40.0,
        etaMinutes = 1,
        routeRemainingMeters = 90.0,
        locationAccuracyMeters = 250f
      )
    )
  }

  @Test
  fun `arms when close with short remaining drive`() {
    assertTrue(
      JourneyArrivalLogic.shouldArmNearDestination(
        straightLineMeters = 60.0,
        etaMinutes = 1,
        routeRemainingMeters = 120.0,
        locationAccuracyMeters = 20f
      )
    )
  }

  @Test
  fun `arms when close with short eta even if route meters are unknown`() {
    assertTrue(
      JourneyArrivalLogic.shouldArmNearDestination(
        straightLineMeters = 50.0,
        etaMinutes = 1,
        routeRemainingMeters = 0.0
      )
    )
  }
}
