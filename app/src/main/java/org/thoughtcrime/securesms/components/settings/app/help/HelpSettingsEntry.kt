/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.help

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import im.molly.app.base.ApkInfo
import org.signal.appsettings.R as AppSettingsR
import org.signal.appsettings.help.HelpSettingsAction
import org.signal.appsettings.help.HelpSettingsEvent
import org.signal.appsettings.help.HelpSettingsScreen
import org.signal.appsettings.help.HelpSettingsViewModel
import org.signal.core.ui.compose.Rows
import org.signal.appsettings.routes.AppSettingsNavigationEvent
import org.signal.core.ui.compose.CollectActions
import org.signal.core.util.Util
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.flags.PetasosFlags
import org.thoughtcrime.securesms.components.settings.app.AppSettingsRepository
import org.thoughtcrime.securesms.components.settings.app.privacy.NetworkSettingsController
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.osm.OfflineMapsActivity
import org.thoughtcrime.securesms.util.CommunicationActions

/**
 * The help section, wired to its view model and to the links it opens.
 */
@Composable
fun HelpSettingsEntry(parentEventEmitter: (AppSettingsNavigationEvent) -> Unit) {
  val context = LocalContext.current
  val supportCenterUrl = stringResource(R.string.support_center_url)
  val termsAndPrivacyPolicyUrl = stringResource(R.string.terms_and_privacy_policy_url)
  val websiteUrl = stringResource(R.string.website_url)
  val viewModel: HelpSettingsViewModel = viewModel {
    HelpSettingsViewModel(
      getLogEnabled = { SignalStore.molly.logEnabled },
      setLogEnabled = { SignalStore.molly.logEnabled = it },
      getDeveloperOptionsEnabled = { SignalStore.molly.developerOptionsEnabled },
      setDeveloperOptionsEnabled = { SignalStore.molly.developerOptionsEnabled = it },
      getShowSignalUuids = { SignalStore.molly.showSignalUuids },
      setShowSignalUuids = { SignalStore.molly.showSignalUuids = it },
      getOwnAci = { SignalStore.account.aci?.toString() },
      getOwnPni = { SignalStore.account.pni?.toString() },
      versionName = ApkInfo.versionName,
      showAppUpdates = AppSettingsRepository.showAppUpdates(),
      showProjectLog = PetasosFlags.projectLog,
      parentEventEmitter = parentEventEmitter
    )
  }
  val state by viewModel.state.collectAsStateWithLifecycle()

  LifecycleResumeEffect(viewModel) {
    viewModel.refresh()
    onPauseOrDispose {}
  }

  CollectActions(viewModel.actions) { action ->
    when (action) {
      HelpSettingsAction.OpenWebsite -> CommunicationActions.openBrowserLink(context, websiteUrl)
      HelpSettingsAction.OpenSupportCenter -> CommunicationActions.openBrowserLink(context, supportCenterUrl)
      is HelpSettingsAction.CopyVersionToClipboard -> Util.copyToClipboard(context, action.versionName)
      is HelpSettingsAction.CopyUuidToClipboard -> Util.copyToClipboard(context, action.value)
      HelpSettingsAction.ConfirmDisableDebugLogging -> {
        MaterialAlertDialogBuilder(context)
          .setMessage(R.string.HelpSettingsFragment_disable_and_delete_debug_log)
          .setPositiveButton(android.R.string.ok) { _, _ -> viewModel.onEvent(HelpSettingsEvent.DisableDebugLoggingConfirmed) }
          .setNegativeButton(android.R.string.cancel, null)
          .show()
      }
      HelpSettingsAction.OpenTermsAndPrivacyPolicy -> CommunicationActions.openBrowserLink(context, termsAndPrivacyPolicyUrl)
    }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  val networkProbe = remember { NetworkSettingsController() }
  var incognito by remember { mutableStateOf(SignalStore.labs.incognito) }
  var probeLabel by remember { mutableStateOf(context.getString(AppSettingsR.string.network_privacy_inline__not_checked)) }
  var probeRunning by remember { mutableStateOf(false) }
  val checking = stringResource(AppSettingsR.string.network_privacy_inline__checking)
  val checkingProxy = stringResource(AppSettingsR.string.network_privacy_inline__checking_through_proxy)
  val probeSucceeded = stringResource(AppSettingsR.string.network_privacy_inline__test_succeeded)
  val probeFailed = stringResource(AppSettingsR.string.network_privacy_inline__test_failed)

  HelpSettingsScreen(
    state = state,
    onEvent = viewModel::onEvent,
    showAppUpdatesRow = !PetasosFlags.appUpdatesInCollieSettings,
    developerTools = {
      item {
        Rows.ToggleRow(
          checked = incognito,
          text = stringResource(AppSettingsR.string.HelpSettingsFragment__incognito_view_chats),
          label = stringResource(AppSettingsR.string.CollieSettings__incognito_description),
          onCheckChanged = { enabled ->
            SignalStore.labs.incognito = enabled
            incognito = enabled
          }
        )
      }
      item {
        Rows.TextRow(
          text = stringResource(AppSettingsR.string.CollieSettings__offline_maps),
          label = stringResource(AppSettingsR.string.OfflineMaps__summary),
          onClick = { context.startActivity(Intent(context, OfflineMapsActivity::class.java)) }
        )
      }
      item {
        Rows.TextRow(
          text = stringResource(AppSettingsR.string.HelpSettingsFragment__network_probe),
          label = probeLabel,
          enabled = !probeRunning,
          onClick = {
            networkProbe.startConnectionCheck(
              lifecycleOwner.lifecycle,
              { throughProxy ->
                probeRunning = true
                probeLabel = if (throughProxy) checkingProxy else checking
              },
              { succeeded ->
                probeRunning = false
                probeLabel = if (succeeded) probeSucceeded else probeFailed
              }
            )
          }
        )
      }
    }
  )
}
