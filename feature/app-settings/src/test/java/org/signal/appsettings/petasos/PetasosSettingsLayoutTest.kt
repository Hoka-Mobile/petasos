/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings.petasos

import org.junit.Test
import org.signal.appsettings.labs.LabsSettingsState
import org.signal.core.ui.SignalLayoutStressTest

class PetasosSettingsLayoutTest : SignalLayoutStressTest() {

  @Test
  fun `all off`() = assertPassesLayoutChecks {
    PetasosSettingsScreen(state = LabsSettingsState(), onEvent = {})
  }

  @Test
  fun `all on`() = assertPassesLayoutChecks {
    PetasosSettingsScreen(
      state = LabsSettingsState(storyArchive = true, betterSearch = true, starredMessages = true),
      onEvent = {}
    )
  }
}
