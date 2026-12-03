/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings.privacy

import kotlin.time.Duration

/** A selectable automatic-lockdown trigger, with its localized display label. */
data class PassphraseLockTriggerOption(
  val key: String,
  val label: String
)

/** PETASOS: Where a sender's probe events arrived. */
enum class TimingProbeChatType {
  DIRECT,
  GROUP,
  DIRECT_AND_GROUP
}

/**
 * PETASOS: One sender's Careless Whisper probe history. [key] is an opaque stable list key.
 * The display name is kept out of [toString] because state can end up in logs.
 */
data class TimingProbeSender(
  val key: Long,
  val displayName: String,
  val lastSeenMillis: Long,
  val probeCount: Int,
  /** Events of the paper's invisible kinds (self-reaction, reaction removal, missing target, rejected edit/delete). */
  val stealthyCount: Int,
  val alertCount: Int,
  val chatType: TimingProbeChatType
) {
  override fun toString(): String = "TimingProbeSender(probeCount=$probeCount, stealthyCount=$stealthyCount, alertCount=$alertCount, chatType=$chatType)"
}

/** PETASOS: The latest probe alert. [isSlow] is the slower-window rule, otherwise the burst rule. */
data class TimingProbeAlert(
  val displayName: String,
  val timestampMillis: Long,
  val isSlow: Boolean,
  val isGroup: Boolean,
  val notificationsOff: Boolean
) {
  override fun toString(): String = "TimingProbeAlert(isSlow=$isSlow, isGroup=$isGroup, notificationsOff=$notificationsOff)"
}

/**
 * Everything [PrivacySettingsScreen] needs to render.
 */
data class PrivacySettingsState(
  val hasPhoneNumber: Boolean = true,
  val blockedCount: Int = 0,
  val blockUnknown: Boolean = false,
  val readReceipts: Boolean = false,
  val typingIndicators: Boolean = false,
  val receiptTimingProtection: Boolean = true,
  val stripImageOsIdentifiers: Boolean = true,
  val notifyTimingProbes: Boolean = true,
  /** PETASOS: Per-sender Careless Whisper probe history, newest first. Always shown under Traffic privacy. */
  val timingProbeHistory: List<TimingProbeSender> = emptyList(),
  /** PETASOS: The most recent probe alert, shown in-app so it is never lost when notifications are off. */
  val timingProbeAlert: TimingProbeAlert? = null,
  val universalExpireTimer: Duration = Duration.ZERO,
  val passphraseLock: Boolean = false,
  val passphraseLockTriggerValues: Set<String> = emptySet(),
  val passphraseLockTriggerOptions: List<PassphraseLockTriggerOption> = emptyList(),
  val isPassphraseLockTimeoutEnabled: Boolean = false,
  val passphraseLockTimeout: Duration = Duration.ZERO,
  val biometricScreenLock: Boolean = false,
  val screenSecurity: Boolean = false,
  val isScreenSecurityForced: Boolean = false,
  val incognitoKeyboard: Boolean = false,
  /** PETASOS: Result of the inline network connection test. */
  val networkConnectionStatus: NetworkConnectionStatus = NetworkConnectionStatus.NotChecked,
  /** PETASOS: The configured proxy, summarized under the proxy row. */
  val proxySummary: ProxySummary = ProxySummary.None,
  val dialog: Dialog = Dialog.None,
  val snackbar: Snackbar = Snackbar.None
) {

  /** Biometric auto-lock can force secure windows independently of the user's screen-security preference. */
  val isScreenSecurityEnabled: Boolean
    get() = screenSecurity || isScreenSecurityForced

  /** PETASOS: State of the inline connection test in the network section. */
  sealed interface NetworkConnectionStatus {
    data object NotChecked : NetworkConnectionStatus

    /** A test is running, through the configured proxy when [throughProxy] is true. */
    data class Checking(val throughProxy: Boolean) : NetworkConnectionStatus

    data object Succeeded : NetworkConnectionStatus

    data object Failed : NetworkConnectionStatus
  }

  /** PETASOS: The proxy the app is configured to use. */
  sealed interface ProxySummary {
    data object None : ProxySummary

    data object Orbot : ProxySummary

    /** Host names are user configuration, not secrets, but keep them out of logs anyway. */
    data class Socks5(val host: String, val port: Int) : ProxySummary {
      override fun toString(): String = "Socks5"
    }
  }

  /** Whichever dialog the screen is showing, if any. */
  sealed interface Dialog {
    data object None : Dialog

    /** Lets the user choose when Molly should automatically require its passphrase. */
    data object AutomaticLockdown : Dialog

    /** PETASOS: Confirms clearing all Careless Whisper probe history. */
    data object ClearTimingProbeHistory : Dialog
  }

  /** Whichever snackbar the screen is showing, if any. */
  sealed interface Snackbar {
    data object None : Snackbar

    /** The device has no biometric hardware, or it is currently unavailable. */
    data object BiometricsUnavailable : Snackbar

    /** Biometrics are supported but none are enrolled. */
    data object BiometricEnrollmentRequired : Snackbar

    /** The system settings for setting up device security couldn't be opened. */
    data object DeviceSecuritySettingsUnavailable : Snackbar
  }
}
