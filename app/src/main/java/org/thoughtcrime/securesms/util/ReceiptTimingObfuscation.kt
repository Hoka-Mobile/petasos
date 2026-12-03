/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.util

import org.thoughtcrime.securesms.keyvalue.SignalStore
import java.security.SecureRandom

/**
 * Client-side mitigations for delivery-receipt RTT side channels such as
 * "Careless Whisper" (RAID 2025 / arXiv:2411.11194) and "Hope of Delivery".
 *
 * When enabled in settings, receipts are delayed into a fixed window so
 * device-state timing is harder to recover, and silent probe types
 * (reactions / edits / deletes) do not emit delivery receipts at all.
 */
object ReceiptTimingObfuscation {
  private val secureRandom = SecureRandom()

  /**
   * Lower bound matches the upper end of device-side delays observed in the
   * Careless Whisper measurements so injected noise covers the true RTT mass.
   */
  const val MIN_DELAY_MS: Long = 3_000L
  const val MAX_DELAY_MS: Long = 5_000L

  @JvmStatic
  fun isEnabled(): Boolean {
    return !SignalStore.isInitialized || SignalStore.molly.receiptTimingObfuscationEnabled
  }

  /** Uniform delay in [[MIN_DELAY_MS], [MAX_DELAY_MS]], or 0 when the setting is off. */
  @JvmStatic
  fun randomReceiptDelayMs(): Long {
    if (!isEnabled()) {
      return 0L
    }
    val range = MAX_DELAY_MS - MIN_DELAY_MS
    return MIN_DELAY_MS + (secureRandom.nextDouble() * range).toLong()
  }

  /**
   * Delivery receipts for these envelopes enable high-frequency silent probing
   * without notifying the receiver.
   */
  @JvmStatic
  fun shouldSuppressDeliveryReceipt(hasReaction: Boolean, hasRemoteDelete: Boolean, isEdit: Boolean): Boolean {
    if (!isEnabled()) {
      return false
    }
    return hasReaction || hasRemoteDelete || isEdit
  }
}
