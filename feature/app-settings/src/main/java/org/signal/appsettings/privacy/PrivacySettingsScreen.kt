/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings.privacy

import android.text.format.DateUtils
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.signal.appsettings.AppSettingsLazyColumn
import org.signal.appsettings.R
import org.signal.core.ui.compose.DayNightPreviews
import org.signal.core.ui.compose.Dialogs
import org.signal.core.ui.compose.Dividers
import org.signal.core.ui.compose.Rows
import org.signal.core.ui.compose.Scaffolds
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.SignalPreviewWrapper
import org.signal.core.ui.compose.Snackbars
import org.signal.core.ui.compose.Texts
import org.signal.core.ui.util.ExpirationUtil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import org.signal.core.ui.R as CoreUiR

@VisibleForTesting
object PrivacySettingsTestTags {
  const val SCROLLER = "scroller"
  const val ROW_NETWORK_CHECK_CONNECTION = "row-network-check-connection"
  const val ROW_NETWORK_PROXY = "row-network-proxy"
  const val ROW_PHONE_NUMBER = "row-phone-number"
  const val ROW_BLOCKED = "row-blocked"
  const val ROW_BLOCK_UNKNOWN = "row-block-unknown"
  const val ROW_READ_RECEIPTS = "row-read-receipts"
  const val ROW_TYPING_INDICATORS = "row-typing-indicators"
  const val ROW_RECEIPT_TIMING_PROTECTION = "row-receipt-timing-protection"
  const val ROW_STRIP_IMAGE_OS_IDENTIFIERS = "row-strip-image-os-identifiers"
  const val ROW_NOTIFY_TIMING_PROBES = "row-notify-timing-probes"
  const val ROW_TIMING_PROBE_ALERT = "row-timing-probe-alert"
  const val ROW_TIMING_PROBE_HISTORY = "row-timing-probe-history"
  const val ROW_TIMING_PROBE_SENDER = "row-timing-probe-sender"
  const val ROW_CLEAR_TIMING_PROBE_HISTORY = "row-clear-timing-probe-history"
  const val ROW_DEFAULT_TIMER = "row-default-timer"
  const val ROW_PASSPHRASE_LOCK = "row-passphrase-lock"
  const val ROW_CHANGE_PASSPHRASE = "row-change-passphrase"
  const val ROW_AUTOMATIC_LOCKDOWN = "row-automatic-lockdown"
  const val ROW_PASSPHRASE_LOCK_TIMEOUT = "row-passphrase-lock-timeout"
  const val ROW_BIOMETRIC_SCREEN_LOCK = "row-biometric-screen-lock"
  const val ROW_SCREEN_SECURITY = "row-screen-security"
  const val ROW_INCOGNITO_KEYBOARD = "row-incognito-keyboard"
  const val TEXT_INCOGNITO_KEYBOARD_DISCLAIMER = "text-incognito-keyboard-disclaimer"
  const val ROW_ADVANCED = "row-advanced"
}

/**
 * The top level privacy settings: who can see the user's number, blocked contacts, messaging privacy, disappearing
 * message defaults and app security.
 */
@Composable
fun PrivacySettingsScreen(
  state: PrivacySettingsState,
  onEvent: (PrivacySettingsEvent) -> Unit,
  modifier: Modifier = Modifier
) {
  // Skip the first resume: init already loaded state, and firing here races the enter transition.
  var allowResumeRefresh by remember { mutableStateOf(false) }
  LifecycleResumeEffect(Unit) {
    if (allowResumeRefresh) {
      onEvent(PrivacySettingsEvent.ScreenResumed)
    }
    onPauseOrDispose { allowResumeRefresh = true }
  }

  // Survive fragment view destruction when navigating to Advanced / PnP / etc.
  val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }

  Scaffolds.Settings(
    title = stringResource(R.string.PrivacySettingsScreen__privacy),
    onNavigationClick = { onEvent(PrivacySettingsEvent.NavigateBackClicked) },
    navigationIcon = SignalIcons.ArrowStart.imageVector,
    navigationContentDescription = stringResource(CoreUiR.string.CloseButton__content_description),
    snackbarHost = {
      Snackbars.Host(
        message = state.snackbar.message(),
        onDismissed = { onEvent(PrivacySettingsEvent.SnackbarDismissed) }
      )
    },
    modifier = modifier,
    expandableTitle = true
  ) { paddingValues ->
    AppSettingsLazyColumn(
      scaffoldPadding = paddingValues,
      state = listState,
      modifier = Modifier.testTag(PrivacySettingsTestTags.SCROLLER)
    ) {
      if (state.hasPhoneNumber) {
        item(key = "phone_number") {
          Rows.TextRow(
            text = stringResource(R.string.preferences_app_protection__phone_number),
            label = stringResource(R.string.preferences_app_protection__choose_who_can_see),
            onClick = { onEvent(PrivacySettingsEvent.PhoneNumberClicked) },
            modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_PHONE_NUMBER)
          )
        }

        item(key = "divider_phone") {
          Dividers.Default()
        }
      }

      item(key = "blocked") {
        Rows.TextRow(
          text = stringResource(R.string.PrivacySettingsFragment__blocked),
          label = pluralStringResource(R.plurals.PrivacySettingsFragment__d_contacts, state.blockedCount, state.blockedCount),
          onClick = { onEvent(PrivacySettingsEvent.BlockedClicked) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_BLOCKED)
        )
      }

      item(key = "block_unknown") {
        Rows.ToggleRow(
          checked = state.blockUnknown,
          text = stringResource(R.string.preferences__block_unknown),
          label = stringResource(R.string.preferences__block_users_youve_never_been_in_contact_with_and_who_are_not_saved_in_your_contacts),
          onCheckChanged = { onEvent(PrivacySettingsEvent.BlockUnknownToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_BLOCK_UNKNOWN)
        )
      }

      item(key = "divider_block") {
        Dividers.Default()
      }

      item(key = "section_messaging") {
        Texts.SectionHeader(text = stringResource(R.string.PrivacySettingsFragment__messaging))
      }

      item(key = "read_receipts") {
        Rows.ToggleRow(
          checked = state.readReceipts,
          text = stringResource(R.string.preferences__read_receipts),
          label = stringResource(R.string.preferences__if_read_receipts_are_disabled_you_wont_be_able_to_see_read_receipts),
          onCheckChanged = { onEvent(PrivacySettingsEvent.ReadReceiptsToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_READ_RECEIPTS)
        )
      }

      item(key = "typing_indicators") {
        Rows.ToggleRow(
          checked = state.typingIndicators,
          text = stringResource(R.string.preferences__typing_indicators),
          label = stringResource(R.string.preferences__if_typing_indicators_are_disabled_you_wont_be_able_to_see_typing_indicators),
          onCheckChanged = { onEvent(PrivacySettingsEvent.TypingIndicatorsToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_TYPING_INDICATORS)
        )
      }

      item(key = "divider_messaging") {
        Dividers.Default()
      }

      item(key = "section_traffic_privacy") {
        Texts.SectionHeader(text = stringResource(R.string.PrivacySettingsScreen__traffic_privacy))
      }

      item(key = "receipt_timing") {
        Rows.ToggleRow(
          checked = state.receiptTimingProtection,
          text = stringResource(R.string.PrivacySettingsScreen__receipt_timing_protection),
          label = stringResource(R.string.PrivacySettingsScreen__receipt_timing_protection_summary),
          onCheckChanged = { onEvent(PrivacySettingsEvent.ReceiptTimingProtectionToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_RECEIPT_TIMING_PROTECTION)
        )
      }

      item(key = "strip_icc") {
        Rows.ToggleRow(
          checked = state.stripImageOsIdentifiers,
          text = stringResource(R.string.PrivacySettingsScreen__strip_image_os_identifiers),
          label = stringResource(R.string.PrivacySettingsScreen__strip_image_os_identifiers_summary),
          onCheckChanged = { onEvent(PrivacySettingsEvent.StripImageOsIdentifiersToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_STRIP_IMAGE_OS_IDENTIFIERS)
        )
      }

      item(key = "notify_probes") {
        Rows.ToggleRow(
          checked = state.notifyTimingProbes,
          text = stringResource(R.string.PrivacySettingsScreen__notify_timing_probes),
          label = stringResource(R.string.PrivacySettingsScreen__notify_timing_probes_summary),
          onCheckChanged = { onEvent(PrivacySettingsEvent.NotifyTimingProbesToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_NOTIFY_TIMING_PROBES)
        )
      }

      timingProbeHistorySection(state, onEvent)

      item(key = "divider_traffic") {
        Dividers.Default()
      }

      item(key = "section_data_at_rest") {
        Texts.SectionHeader(text = stringResource(R.string.PrivacySettingsFragment_data_at_rest))
      }

      item(key = "passphrase_lock") {
        Rows.ToggleRow(
          checked = state.passphraseLock,
          text = stringResource(R.string.preferences__passphrase_lock),
          label = stringResource(R.string.preferences__protect_molly_database_with_a_passphrase),
          onCheckChanged = { onEvent(PrivacySettingsEvent.PassphraseLockToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_PASSPHRASE_LOCK)
        )
      }

      item(key = "change_passphrase") {
        Rows.TextRow(
          text = stringResource(R.string.preferences__change_passphrase),
          enabled = state.passphraseLock,
          onClick = { onEvent(PrivacySettingsEvent.ChangePassphraseClicked) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_CHANGE_PASSPHRASE)
        )
      }

      item(key = "automatic_lockdown") {
        Rows.TextRow(
          text = stringResource(R.string.preferences__automatic_lockdown),
          label = automaticLockdownSummary(state),
          enabled = state.passphraseLock,
          onClick = { onEvent(PrivacySettingsEvent.AutomaticLockdownClicked) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_AUTOMATIC_LOCKDOWN)
        )
      }

      item(key = "passphrase_lock_timeout") {
        Rows.TextRow(
          text = stringResource(R.string.preferences__device_lock_timeout),
          label = passphraseLockTimeoutSummary(state.passphraseLockTimeout),
          enabled = state.passphraseLock && state.isPassphraseLockTimeoutEnabled,
          onClick = { onEvent(PrivacySettingsEvent.PassphraseLockTimeoutClicked) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_PASSPHRASE_LOCK_TIMEOUT)
        )
      }

      item(key = "divider_data_at_rest") {
        Dividers.Default()
      }

      item(key = "section_disappearing") {
        Texts.SectionHeader(text = stringResource(R.string.PrivacySettingsScreen__disappearing_messages))
      }

      item(key = "default_timer") {
        DefaultTimerRow(
          timer = state.universalExpireTimer,
          onClick = { onEvent(PrivacySettingsEvent.DefaultTimerClicked) }
        )
      }

      item(key = "divider_disappearing") {
        Dividers.Default()
      }

      item(key = "section_app_security") {
        Texts.SectionHeader(text = stringResource(R.string.PrivacySettingsFragment__app_security))
      }

      item(key = "biometric_screen_lock") {
        Rows.ToggleRow(
          checked = state.biometricScreenLock,
          text = stringResource(R.string.preferences_app_protection__screen_lock),
          label = stringResource(R.string.PrivacySettingsFragment__lock_molly_access_with_fingerprint_or_face_recognition),
          onCheckChanged = { onEvent(PrivacySettingsEvent.BiometricScreenLockToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_BIOMETRIC_SCREEN_LOCK)
        )
      }

      item(key = "screen_security") {
        Rows.ToggleRow(
          checked = state.isScreenSecurityEnabled,
          enabled = !state.isScreenSecurityForced,
          text = stringResource(R.string.preferences__screen_security),
          label = stringResource(R.string.PrivacySettingsFragment__block_screenshots_in_the_recents_list_and_inside_the_app),
          onCheckChanged = { onEvent(PrivacySettingsEvent.ScreenSecurityToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_SCREEN_SECURITY)
        )
      }

      item(key = "incognito_keyboard") {
        Rows.ToggleRow(
          checked = state.incognitoKeyboard,
          text = stringResource(R.string.preferences__incognito_keyboard),
          label = stringResource(R.string.preferences__request_keyboard_to_disable),
          onCheckChanged = { onEvent(PrivacySettingsEvent.IncognitoKeyboardToggled(it)) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_INCOGNITO_KEYBOARD)
        )
      }

      item(key = "incognito_disclaimer") {
        IncognitoKeyboardDisclaimer(onEvent = onEvent)
      }

      item(key = "divider_app_security") {
        Dividers.Default()
      }

      networkSection(state, onEvent)

      item(key = "advanced") {
        Rows.TextRow(
          text = stringResource(R.string.PrivacySettingsScreen__advanced),
          label = stringResource(R.string.PrivacySettingsFragment__signal_message_and_calls),
          onClick = { onEvent(PrivacySettingsEvent.AdvancedClicked) },
          modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_ADVANCED)
        )
      }
    }

    when (state.dialog) {
      PrivacySettingsState.Dialog.None -> Unit
      PrivacySettingsState.Dialog.ClearTimingProbeHistory -> {
        Dialogs.SimpleAlertDialog(
          title = stringResource(R.string.PrivacySettingsScreen__clear_timing_probe_history_title),
          body = stringResource(R.string.PrivacySettingsScreen__clear_timing_probe_history_body),
          confirm = stringResource(R.string.PrivacySettingsScreen__clear),
          dismiss = stringResource(R.string.PrivacySettingsScreen__cancel),
          onConfirm = { onEvent(PrivacySettingsEvent.ClearTimingProbeHistoryConfirmed) },
          onDismiss = { onEvent(PrivacySettingsEvent.DialogDismissed) }
        )
      }
      PrivacySettingsState.Dialog.AutomaticLockdown -> {
        Dialogs.MultiSelectListDialog(
          title = stringResource(R.string.preferences__automatic_lockdown),
          labels = state.passphraseLockTriggerOptions.map { it.label }.toTypedArray(),
          values = state.passphraseLockTriggerOptions.map { it.key }.toTypedArray(),
          selection = state.passphraseLockTriggerValues.toTypedArray(),
          onSelectionChanged = { onEvent(PrivacySettingsEvent.AutomaticLockdownSelected(it.toSet())) },
          onDismissRequest = { onEvent(PrivacySettingsEvent.DialogDismissed) }
        )
      }
    }
  }
}

@Composable
private fun automaticLockdownSummary(state: PrivacySettingsState): String {
  if (state.passphraseLockTriggerValues.isEmpty()) {
    return stringResource(CoreUiR.string.preferences__none)
  }

  val labels = state.passphraseLockTriggerOptions.associate { it.key to it.label }
  return state.passphraseLockTriggerValues.joinToString(", ") { labels[it] ?: it }
}

@Composable
private fun passphraseLockTimeoutSummary(timeout: Duration): String {
  return if (timeout <= Duration.ZERO) {
    stringResource(R.string.AppProtectionPreferenceFragment_instant)
  } else {
    ExpirationUtil.getExpirationDisplayValue(LocalContext.current, timeout.inWholeSeconds.toInt())
  }
}

@Composable
private fun DefaultTimerRow(
  timer: Duration,
  onClick: () -> Unit
) {
  val context = LocalContext.current
  val seconds = timer.inWholeSeconds.toInt()
  val value = ExpirationUtil.getExpirationAbbreviatedDisplayValue(context, seconds)
  val valueDescription = ExpirationUtil.getExpirationDisplayValue(context, seconds)

  Rows.TextRow(
    text = {
      with(Rows) {
        TextAndLabel(
          text = stringResource(R.string.PrivacySettingsFragment__default_timer_for_new_changes),
          label = stringResource(R.string.PrivacySettingsFragment__set_a_default_disappearing_message_timer_for_all_new_chats_started_by_you)
        )
      }

      Spacer(Modifier.width(16.dp))

      Text(
        text = value,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { contentDescription = valueDescription }
      )
    },
    onClick = onClick,
    modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_DEFAULT_TIMER)
  )
}

@Composable
private fun IncognitoKeyboardDisclaimer(onEvent: (PrivacySettingsEvent) -> Unit) {
  Text(
    text = buildAnnotatedString {
      append(stringResource(R.string.preferences__this_setting_is_not_a_guarantee))
      append(" ")

      withLink(
        LinkAnnotation.Clickable(
          tag = "learn-more",
          styles = TextLinkStyles(style = SpanStyle(color = MaterialTheme.colorScheme.onSurface)),
          linkInteractionListener = { onEvent(PrivacySettingsEvent.IncognitoKeyboardLearnMoreClicked) }
        )
      ) {
        append(stringResource(R.string.PrivacySettingsScreen__learn_more))
      }
    },
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier
      .padding(horizontal = dimensionResource(CoreUiR.dimen.gutter), vertical = 16.dp)
      .testTag(PrivacySettingsTestTags.TEXT_INCOGNITO_KEYBOARD_DISCLAIMER)
  )
}

/**
 * PETASOS: Careless Whisper probe alert banner and per-sender history. Lives inside the always-visible
 * Traffic privacy section; there is deliberately no gate that hides it.
 */
private fun LazyListScope.timingProbeHistorySection(
  state: PrivacySettingsState,
  onEvent: (PrivacySettingsEvent) -> Unit
) {
  val alert = state.timingProbeAlert
  if (alert != null) {
    item(key = "timing_probe_alert") {
      val context = LocalContext.current
      val whenText = relativeTime(context, alert.timestampMillis)
      val detail = if (alert.isSlow) {
        stringResource(R.string.PrivacySettingsScreen__timing_probe_alert_slow, whenText)
      } else {
        stringResource(R.string.PrivacySettingsScreen__timing_probe_alert_burst, whenText)
      }
      val label = if (alert.notificationsOff) {
        detail + " " + stringResource(R.string.PrivacySettingsScreen__timing_probe_alert_notifications_off)
      } else {
        detail
      }
      Rows.TextRow(
        text = stringResource(R.string.PrivacySettingsScreen__timing_probe_alert_title, alert.displayName),
        label = label,
        foregroundTint = MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_TIMING_PROBE_ALERT)
      )
    }
  }

  item(key = "timing_probe_history") {
    Rows.TextRow(
      text = stringResource(R.string.PrivacySettingsScreen__timing_probe_history),
      label = if (state.timingProbeHistory.isEmpty()) {
        stringResource(R.string.PrivacySettingsScreen__timing_probe_history_empty)
      } else {
        stringResource(R.string.PrivacySettingsScreen__timing_probe_history_summary)
      },
      modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_TIMING_PROBE_HISTORY)
    )
  }

  state.timingProbeHistory.forEach { sender ->
    item(key = "timing_probe_sender_${sender.key}") {
      val context = LocalContext.current
      val parts = buildList {
        add(pluralStringResource(R.plurals.PrivacySettingsScreen__timing_probe_count, sender.probeCount, sender.probeCount))
        if (sender.stealthyCount > 0) {
          add(stringResource(R.string.PrivacySettingsScreen__timing_probe_silent_count, sender.stealthyCount))
        }
        add(
          when (sender.chatType) {
            TimingProbeChatType.DIRECT -> stringResource(R.string.PrivacySettingsScreen__timing_probe_direct)
            TimingProbeChatType.GROUP -> stringResource(R.string.PrivacySettingsScreen__timing_probe_group)
            TimingProbeChatType.DIRECT_AND_GROUP -> stringResource(R.string.PrivacySettingsScreen__timing_probe_direct_and_group)
          }
        )
        if (sender.alertCount > 0) {
          add(pluralStringResource(R.plurals.PrivacySettingsScreen__timing_probe_alert_count, sender.alertCount, sender.alertCount))
        }
        add(stringResource(R.string.PrivacySettingsScreen__timing_probe_last_seen, relativeTime(context, sender.lastSeenMillis)))
      }
      Rows.TextRow(
        text = sender.displayName,
        label = parts.joinToString(" · "),
        modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_TIMING_PROBE_SENDER)
      )
    }
  }

  if (state.timingProbeHistory.isNotEmpty()) {
    item(key = "timing_probe_clear") {
      Rows.TextRow(
        text = stringResource(R.string.PrivacySettingsScreen__clear_timing_probe_history),
        onClick = { onEvent(PrivacySettingsEvent.ClearTimingProbeHistoryClicked) },
        modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_CLEAR_TIMING_PROBE_HISTORY)
      )
    }
  }
}

private fun relativeTime(context: android.content.Context, timestampMillis: Long): String {
  return DateUtils.getRelativeDateTimeString(context, timestampMillis, DateUtils.MINUTE_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString()
}

/** PETASOS: Inline network checks, so a connection problem can be diagnosed without leaving Privacy. */
private fun LazyListScope.networkSection(
  state: PrivacySettingsState,
  onEvent: (PrivacySettingsEvent) -> Unit
) {
  item(key = "section_network") {
    Texts.SectionHeader(text = stringResource(R.string.preferences__network))
  }

  item(key = "network_check") {
    Rows.TextRow(
      text = stringResource(R.string.preferences_network__check_connection),
      label = state.networkConnectionStatus.message(),
      enabled = state.networkConnectionStatus !is PrivacySettingsState.NetworkConnectionStatus.Checking,
      onClick = { onEvent(PrivacySettingsEvent.NetworkCheckConnectionClicked) },
      modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_NETWORK_CHECK_CONNECTION)
    )
  }

  item(key = "network_proxy") {
    Rows.TextRow(
      text = stringResource(R.string.preferences_use_proxy),
      label = state.proxySummary.message(),
      onClick = { onEvent(PrivacySettingsEvent.NetworkProxyClicked) },
      modifier = Modifier.testTag(PrivacySettingsTestTags.ROW_NETWORK_PROXY)
    )
  }

  item(key = "divider_network") {
    Dividers.Default()
  }
}

@Composable
private fun PrivacySettingsState.NetworkConnectionStatus.message(): String {
  return when (this) {
    PrivacySettingsState.NetworkConnectionStatus.NotChecked -> stringResource(R.string.network_privacy_inline__not_checked)
    is PrivacySettingsState.NetworkConnectionStatus.Checking -> if (throughProxy) {
      stringResource(R.string.network_privacy_inline__checking_through_proxy)
    } else {
      stringResource(R.string.network_privacy_inline__checking)
    }
    PrivacySettingsState.NetworkConnectionStatus.Succeeded -> stringResource(R.string.network_privacy_inline__test_succeeded)
    PrivacySettingsState.NetworkConnectionStatus.Failed -> stringResource(R.string.network_privacy_inline__test_failed)
  }
}

@Composable
private fun PrivacySettingsState.ProxySummary.message(): String {
  return when (this) {
    PrivacySettingsState.ProxySummary.None -> stringResource(R.string.network_privacy_inline__proxy_not_configured)
    PrivacySettingsState.ProxySummary.Orbot -> stringResource(R.string.network_privacy_inline__proxy_orbot_configured)
    is PrivacySettingsState.ProxySummary.Socks5 -> stringResource(R.string.network_privacy_inline__proxy_socks5_configured, host, port)
  }
}

@Composable
private fun PrivacySettingsState.Snackbar.message(): String? {
  return when (this) {
    PrivacySettingsState.Snackbar.None -> null
    PrivacySettingsState.Snackbar.BiometricsUnavailable -> stringResource(R.string.PrivacySettingsFragment__no_biometric_features_available_on_this_device)
    PrivacySettingsState.Snackbar.BiometricEnrollmentRequired -> stringResource(R.string.PrivacySettingsFragment__please_first_setup_your_biometrics_in_android_settings)
    PrivacySettingsState.Snackbar.DeviceSecuritySettingsUnavailable -> stringResource(R.string.PrivacySettingsFragment__failed_to_navigate_to_system_settings)
  }
}

private val previewState = PrivacySettingsState(
  blockedCount = 3,
  readReceipts = true,
  typingIndicators = true,
  universalExpireTimer = 1.days,
  passphraseLock = true,
  passphraseLockTriggerValues = setOf("timeout"),
  passphraseLockTriggerOptions = listOf(PassphraseLockTriggerOption("timeout", "On inactivity timeout")),
  isPassphraseLockTimeoutEnabled = true,
  passphraseLockTimeout = 5.minutes,
  biometricScreenLock = true,
  screenSecurity = true
)

@PreviewWrapper(SignalPreviewWrapper::class)
@DayNightPreviews
@Composable
private fun PrivacySettingsScreenPreview() {
  PrivacySettingsScreen(state = previewState, onEvent = {})
}

@PreviewWrapper(SignalPreviewWrapper::class)
@DayNightPreviews
@Composable
private fun PrivacySettingsScreenTimingProbeHistoryPreview() {
  PrivacySettingsScreen(
    state = previewState.copy(
      timingProbeAlert = TimingProbeAlert("Mallory", 0L, isSlow = true, isGroup = false, notificationsOff = true),
      timingProbeHistory = listOf(
        TimingProbeSender(1L, "Mallory", 0L, probeCount = 24, stealthyCount = 20, alertCount = 2, chatType = TimingProbeChatType.DIRECT),
        TimingProbeSender(2L, "Eve", 0L, probeCount = 5, stealthyCount = 0, alertCount = 0, chatType = TimingProbeChatType.GROUP)
      )
    ),
    onEvent = {}
  )
}

@PreviewWrapper(SignalPreviewWrapper::class)
@DayNightPreviews
@Composable
private fun PrivacySettingsScreenDefaultsPreview() {
  PrivacySettingsScreen(state = PrivacySettingsState(), onEvent = {})
}

@PreviewWrapper(SignalPreviewWrapper::class)
@DayNightPreviews
@Composable
private fun PrivacySettingsScreenInsecureDevicePreview() {
  PrivacySettingsScreen(state = previewState.copy(hasPhoneNumber = false), onEvent = {})
}

@PreviewWrapper(SignalPreviewWrapper::class)
@DayNightPreviews
@Composable
private fun PrivacySettingsScreenPassphrasePreview() {
  PrivacySettingsScreen(
    state = previewState.copy(passphraseLockTimeout = 2.hours),
    onEvent = {}
  )
}

@PreviewWrapper(SignalPreviewWrapper::class)
@DayNightPreviews
@Composable
private fun PrivacySettingsScreenAutomaticLockdownDialogPreview() {
  PrivacySettingsScreen(
    state = previewState.copy(dialog = PrivacySettingsState.Dialog.AutomaticLockdown),
    onEvent = {}
  )
}
