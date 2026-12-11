/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings.petasos

import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewWrapper
import org.signal.appsettings.AppSettingsLazyColumn
import org.signal.appsettings.R
import org.signal.appsettings.labs.LabsSettingsEvent
import org.signal.appsettings.labs.LabsSettingsState
import org.signal.core.ui.compose.DayNightPreviews
import org.signal.core.ui.compose.Rows
import org.signal.core.ui.compose.Scaffolds
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.SignalPreviewWrapper
import org.signal.core.ui.compose.Texts

@VisibleForTesting
object CollieSettingsTestTags {
  const val SCROLLER = "petasos-settings-scroller"
  const val ROW_APP_UPDATES = "petasos-app-updates"
  const val ROW_GROUP_PRIVACY = "petasos-group-privacy"
  const val SECTION_GROUP_PRIVACY = "petasos-group-privacy-section"
  const val SECTION_HARDENING = "petasos-hardening-section"
  const val SECTION_LABS = "petasos-labs-section"
  const val ROW_RECOVERY_PIN_GUARD = "petasos-recovery-pin-guard"
  const val ROW_PROTECT_BACKUP_KEY = "petasos-protect-backup-key"
  const val ROW_STORY_ARCHIVE = "petasos-story-archive"
  const val ROW_INCOGNITO = "petasos-incognito"
  const val ROW_BETTER_SEARCH = "petasos-better-search"
  const val ROW_STARRED_MESSAGES = "petasos-starred-messages"
  const val ROW_OFFLINE_MAPS = "petasos-offline-maps"
}

/** Petasos settings. Incognito, maps, and the network probe live under Help → Developer options. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun PetasosSettingsScreen(
  state: LabsSettingsState,
  onEvent: (LabsSettingsEvent) -> Unit,
  modifier: Modifier = Modifier,
  showAppUpdates: Boolean = false,
  showGroupPrivacy: Boolean = false,
  showHardening: Boolean = false,
  onAppUpdatesClick: () -> Unit = {},
  onGroupPrivacyClicked: () -> Unit = {},
  recoveryPinGuardEnabled: Boolean = false,
  onRecoveryPinGuardChanged: (Boolean) -> Unit = {},
  protectBackupKey: Boolean = false,
  onProtectBackupKeyChanged: (Boolean) -> Unit = {}
) {
  Scaffolds.Settings(
    title = stringResource(R.string.CollieSettings__title),
    navigationContentDescription = stringResource(R.string.AppSettingsScreen__go_back),
    navigationIcon = SignalIcons.ArrowStart.imageVector,
    onNavigationClick = { onEvent(LabsSettingsEvent.NavigateBackClicked) },
    modifier = modifier,
    expandableTitle = true
  ) { contentPadding ->
    AppSettingsLazyColumn(
      contentPadding = contentPadding,
      modifier = Modifier.testTag(CollieSettingsTestTags.SCROLLER)
    ) {
      if (showAppUpdates) {
        item {
          Rows.TextRow(
            text = stringResource(R.string.preferences_app_updates__title),
            icon = SignalIcons.Calendar.painter,
            onClick = onAppUpdatesClick,
            modifier = Modifier.testTag(CollieSettingsTestTags.ROW_APP_UPDATES)
          )
        }
      }

      if (showGroupPrivacy) {
        item {
          Texts.SectionHeader(
            text = stringResource(R.string.CollieSettings__privacy),
            modifier = Modifier.testTag(CollieSettingsTestTags.SECTION_GROUP_PRIVACY)
          )
        }

        item {
          Rows.TextRow(
            text = stringResource(R.string.GroupPrivacySettings__title),
            label = stringResource(R.string.GroupPrivacySettings__summary),
            onClick = onGroupPrivacyClicked,
            modifier = Modifier.testTag(CollieSettingsTestTags.ROW_GROUP_PRIVACY)
          )
        }
      }

      if (showHardening) {
        item {
          Texts.SectionHeader(
            text = stringResource(R.string.CollieSettings__hardening),
            modifier = Modifier.testTag(CollieSettingsTestTags.SECTION_HARDENING)
          )
        }

        item {
          Rows.ToggleRow(
            checked = protectBackupKey,
            text = stringResource(R.string.CollieSettings__protect_backup_key),
            label = stringResource(R.string.CollieSettings__protect_backup_key_description),
            onCheckChanged = onProtectBackupKeyChanged,
            modifier = Modifier.testTag(CollieSettingsTestTags.ROW_PROTECT_BACKUP_KEY)
          )
        }

        item {
          Rows.ToggleRow(
            checked = recoveryPinGuardEnabled,
            text = stringResource(R.string.CollieSettings__recovery_pin_guard),
            label = stringResource(R.string.CollieSettings__recovery_pin_guard_description),
            onCheckChanged = onRecoveryPinGuardChanged,
            modifier = Modifier.testTag(CollieSettingsTestTags.ROW_RECOVERY_PIN_GUARD)
          )
        }
      }

    }
  }
}

@PreviewWrapper(SignalPreviewWrapper::class)
@DayNightPreviews
@Composable
private fun CollieSettingsScreenPreview() {
  PetasosSettingsScreen(state = LabsSettingsState(), onEvent = {})
}
