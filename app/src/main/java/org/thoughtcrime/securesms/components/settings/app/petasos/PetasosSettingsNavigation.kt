/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.petasos

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import org.signal.appsettings.routes.AppSettingsNavigationEvent
import org.signal.appsettings.routes.AppSettingsRoute
import org.signal.core.ui.compose.split.detailEntry
import org.thoughtcrime.securesms.components.settings.app.petasos.groups.ChooseGroupPeopleEntry
import org.thoughtcrime.securesms.components.settings.app.petasos.groups.GroupPrivacySettingsEntry
import org.thoughtcrime.securesms.flags.PetasosFlags

fun EntryProviderScope<NavKey>.registerCollieRoutes(parentEventEmitter: (AppSettingsNavigationEvent) -> Unit) {
  detailEntry<AppSettingsRoute.Petasos> {
    PetasosSettingsEntry(parentEventEmitter = parentEventEmitter)
  }
  if (PetasosFlags.groupAdmission) {
    detailEntry<AppSettingsRoute.CollieRoute.GroupPrivacy> {
      GroupPrivacySettingsEntry(parentEventEmitter = parentEventEmitter)
    }
    detailEntry<AppSettingsRoute.CollieRoute.ChooseGroupPeople> {
      ChooseGroupPeopleEntry(parentEventEmitter = parentEventEmitter)
    }
  }
}
