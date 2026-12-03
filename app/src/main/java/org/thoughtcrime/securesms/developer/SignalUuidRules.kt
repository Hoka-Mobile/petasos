/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.developer

/**
 * Local developer UUID inspector. Values are copied only after the Help toggle is on.
 */
object SignalUuidRules {

  fun isVisible(developerOptionsEnabled: Boolean, showSignalUuids: Boolean): Boolean {
    return developerOptionsEnabled && showSignalUuids
  }

  fun copyableUuid(value: String?): String? {
    val trimmed = value?.trim().orEmpty()
    return trimmed.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
  }
}
