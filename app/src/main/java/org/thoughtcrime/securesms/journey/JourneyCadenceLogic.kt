/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

/**
 * Chat-ping cadence for an in-progress drive:
 * one start ping (only once a real ETA is known), then one ping when ETA first
 * drops to five minutes, then the driver confirms arrival or cancels.
 * Never streams live GPS into the thread.
 */
object JourneyCadenceLogic {

  const val FIVE_MINUTE_THRESHOLD = 5

  data class State(
    var sentStartPing: Boolean = false,
    var sentFiveMinuteMark: Boolean = false
  )

  enum class ChatPing {
    NONE,
    START,
    FIVE_MINUTE
  }

  /**
   * [etaMinutes] must be a known, positive driving ETA.
   * Unknown or non-positive values must not be passed in — they would produce a
   * bogus “0 minutes away” start message.
   */
  @JvmStatic
  fun onKnownEta(state: State, etaMinutes: Int): ChatPing {
    if (etaMinutes <= 0) return ChatPing.NONE
    if (!state.sentStartPing) {
      state.sentStartPing = true
      if (etaMinutes <= FIVE_MINUTE_THRESHOLD) {
        state.sentFiveMinuteMark = true
      }
      return ChatPing.START
    }
    if (!state.sentFiveMinuteMark && etaMinutes <= FIVE_MINUTE_THRESHOLD) {
      state.sentFiveMinuteMark = true
      return ChatPing.FIVE_MINUTE
    }
    return ChatPing.NONE
  }
}
