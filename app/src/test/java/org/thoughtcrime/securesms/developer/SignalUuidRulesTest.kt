/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.developer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalUuidRulesTest {

  @Test
  fun `uuids stay hidden until both developer options and the uuid toggle are on`() {
    assertFalse(SignalUuidRules.isVisible(developerOptionsEnabled = false, showSignalUuids = false))
    assertFalse(SignalUuidRules.isVisible(developerOptionsEnabled = true, showSignalUuids = false))
    assertFalse(SignalUuidRules.isVisible(developerOptionsEnabled = false, showSignalUuids = true))
    assertTrue(SignalUuidRules.isVisible(developerOptionsEnabled = true, showSignalUuids = true))
  }

  @Test
  fun `blank and null placeholders are not copyable`() {
    assertNull(SignalUuidRules.copyableUuid(null))
    assertNull(SignalUuidRules.copyableUuid(""))
    assertNull(SignalUuidRules.copyableUuid("  "))
    assertNull(SignalUuidRules.copyableUuid("null"))
    assertEquals("11111111-1111-1111-1111-111111111111", SignalUuidRules.copyableUuid(" 11111111-1111-1111-1111-111111111111 "))
  }
}
