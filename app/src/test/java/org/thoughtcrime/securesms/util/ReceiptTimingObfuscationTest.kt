package org.thoughtcrime.securesms.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptTimingObfuscationTest {

  @Test
  fun `delay window covers Careless Whisper observed device RTT mass`() {
    assertTrue(ReceiptTimingObfuscation.MIN_DELAY_MS >= 3_000L)
    assertTrue(ReceiptTimingObfuscation.MAX_DELAY_MS > ReceiptTimingObfuscation.MIN_DELAY_MS)

    repeat(50) {
      val delay = ReceiptTimingObfuscation.randomReceiptDelayMs()
      assertTrue(delay >= ReceiptTimingObfuscation.MIN_DELAY_MS)
      assertTrue(delay <= ReceiptTimingObfuscation.MAX_DELAY_MS)
    }
  }

  @Test
  fun `silent probe types suppress delivery receipts`() {
    assertTrue(ReceiptTimingObfuscation.shouldSuppressDeliveryReceipt(hasReaction = true, hasRemoteDelete = false, isEdit = false))
    assertTrue(ReceiptTimingObfuscation.shouldSuppressDeliveryReceipt(hasReaction = false, hasRemoteDelete = true, isEdit = false))
    assertTrue(ReceiptTimingObfuscation.shouldSuppressDeliveryReceipt(hasReaction = false, hasRemoteDelete = false, isEdit = true))
    assertFalse(ReceiptTimingObfuscation.shouldSuppressDeliveryReceipt(hasReaction = false, hasRemoteDelete = false, isEdit = false))
  }

  @Test
  fun `feature defaults to enabled when SignalStore is not initialized`() {
    assertTrue(ReceiptTimingObfuscation.isEnabled())
  }
}
