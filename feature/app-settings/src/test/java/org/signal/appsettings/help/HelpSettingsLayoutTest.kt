/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings.help

import org.junit.Test
import org.signal.core.ui.SignalLayoutStressTest

class HelpSettingsLayoutTest : SignalLayoutStressTest() {

  @Test
  fun `empty`() = assertPassesLayoutChecks {
    HelpSettingsScreen(state = HelpSettingsState(), onEvent = {})
  }

  @Test
  fun `populated`() = assertPassesLayoutChecks {
    HelpSettingsScreen(state = HelpSettingsState(versionName = "8.33.1-nightly-1767-3 | Oct 19 @ 14:32 UTC"), onEvent = {})
  }

  @Test
  fun `signal uuids`() = assertPassesLayoutChecks {
    HelpSettingsScreen(
      state = HelpSettingsState(
        versionName = "8.36.3-4",
        developerOptionsEnabled = true,
        showSignalUuids = true,
        ownAci = "11111111-1111-1111-1111-111111111111",
        ownPni = "22222222-2222-2222-2222-222222222222"
      ),
      onEvent = {}
    )
  }
}
