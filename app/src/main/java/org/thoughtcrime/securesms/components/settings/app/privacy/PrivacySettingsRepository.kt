package org.thoughtcrime.securesms.components.settings.app.privacy

import kotlinx.coroutines.withContext
import org.signal.appsettings.privacy.PassphraseLockTriggerOption
import org.signal.appsettings.privacy.TimingProbeAlert
import org.signal.appsettings.privacy.TimingProbeChatType
import org.signal.appsettings.privacy.TimingProbeSender
import org.signal.appsettings.privacy.PrivacySettingsState.ProxySummary
import org.signal.core.util.concurrent.SignalDispatchers
import org.signal.storage.keyvalue.PlainTextKeyValueStore
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.ScreenLockController
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobs.MultiDeviceConfigurationUpdateJob
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.net.ProxyType
import org.thoughtcrime.securesms.notifications.NotificationChannels
import org.thoughtcrime.securesms.preferences.widgets.PassphraseLockTriggerPreference
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import org.thoughtcrime.securesms.util.CarelessWhisperAlert
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * All of the storage access behind [PrivacySettingsViewModel].
 */
object PrivacySettingsRepository {

  private const val TIMING_PROBE_HISTORY_LIMIT = 20
  private val TIMING_PROBE_ALERT_BANNER_WINDOW = 7.days

  suspend fun getBlockedCount(): Int {
    return withContext(SignalDispatchers.Default) {
      SignalDatabase.recipients.getBlockedCount()
    }
  }

  fun hasPhoneNumber(): Boolean = !SignalStore.account.isPhoneNumberless

  fun isBlockUnknownEnabled(): Boolean = SignalStore.molly.blockUnknownEnabled

  fun setBlockUnknownEnabled(enabled: Boolean) {
    SignalStore.molly.blockUnknownEnabled = enabled
  }

  fun isReadReceiptsEnabled(): Boolean = SignalStore.settings.isReadReceiptsEnabled

  suspend fun setReadReceiptsEnabled(enabled: Boolean) {
    SignalStore.settings.isReadReceiptsEnabled = enabled
    syncConfiguration()
  }

  fun isTypingIndicatorsEnabled(): Boolean = SignalStore.settings.isTypingIndicatorsEnabled

  suspend fun setTypingIndicatorsEnabled(enabled: Boolean) {
    SignalStore.settings.isTypingIndicatorsEnabled = enabled
    syncConfiguration()

    if (!enabled) {
      AppDependencies.typingStatusRepository.clear()
    }
  }

  fun isReceiptTimingProtectionEnabled(): Boolean = SignalStore.molly.receiptTimingObfuscationEnabled

  fun setReceiptTimingProtectionEnabled(enabled: Boolean) {
    SignalStore.molly.receiptTimingObfuscationEnabled = enabled
  }

  fun isStripImageOsIdentifiersEnabled(): Boolean = SignalStore.molly.stripOutboundImageOsIdentifiers

  fun setStripImageOsIdentifiersEnabled(enabled: Boolean) {
    SignalStore.molly.stripOutboundImageOsIdentifiers = enabled
  }

  fun isNotifyTimingProbesEnabled(): Boolean = SignalStore.molly.notifyCarelessWhisperProbes

  fun setNotifyTimingProbesEnabled(enabled: Boolean) {
    SignalStore.molly.notifyCarelessWhisperProbes = enabled
  }

  /** PETASOS: Per-sender Careless Whisper probe history from the SQLCipher probe log. */
  suspend fun getTimingProbeHistory(): List<TimingProbeSender> {
    return withContext(SignalDispatchers.IO) {
      val context = AppDependencies.application
      SignalDatabase.carelessWhisperProbes.getSenderHistory(TIMING_PROBE_HISTORY_LIMIT).map { row ->
        TimingProbeSender(
          key = row.recipientId.toLong(),
          displayName = Recipient.resolved(row.recipientId).getDisplayName(context),
          lastSeenMillis = row.lastSeen,
          probeCount = row.probeCount,
          stealthyCount = row.stealthyCount,
          alertCount = row.alertCount,
          chatType = when {
            row.seenInDirect && row.seenInGroup -> TimingProbeChatType.DIRECT_AND_GROUP
            row.seenInGroup -> TimingProbeChatType.GROUP
            else -> TimingProbeChatType.DIRECT
          }
        )
      }
    }
  }

  /** PETASOS: The latest probe alert within [TIMING_PROBE_ALERT_BANNER_WINDOW], for the in-app banner. */
  suspend fun getRecentTimingProbeAlert(): TimingProbeAlert? {
    return withContext(SignalDispatchers.IO) {
      val context = AppDependencies.application
      val since = System.currentTimeMillis() - TIMING_PROBE_ALERT_BANNER_WINDOW.inWholeMilliseconds
      SignalDatabase.carelessWhisperProbes.getLatestAlertSince(since)?.let { latest ->
        TimingProbeAlert(
          displayName = Recipient.resolved(latest.recipientId).getDisplayName(context),
          timestampMillis = latest.timestamp,
          isSlow = latest.alert == CarelessWhisperAlert.SLOW,
          isGroup = latest.isGroup,
          notificationsOff = !SignalStore.molly.notifyCarelessWhisperProbes || !NotificationChannels.getInstance().areNotificationsEnabled()
        )
      }
    }
  }

  suspend fun clearTimingProbeHistory() {
    withContext(SignalDispatchers.IO) {
      SignalDatabase.carelessWhisperProbes.clearAll()
    }
  }

  fun getUniversalExpireTimer(): Duration = SignalStore.settings.universalExpireTimer.seconds

  fun isPassphraseLockEnabled(): Boolean = PlainTextKeyValueStore.passphraseLockEnabled

  fun setPassphraseLockEnabled(enabled: Boolean) {
    PlainTextKeyValueStore.passphraseLockEnabled = enabled
  }

  fun getPassphraseLockTriggers(): Set<String> = SignalStore.molly.passphraseLockTrigger.triggers

  fun isPassphraseLockTimeoutEnabled(): Boolean = SignalStore.molly.passphraseLockTrigger.isTimeoutEnabled

  fun setPassphraseLockTriggers(triggers: Set<String>) {
    SignalStore.molly.passphraseLockTrigger = PassphraseLockTriggerPreference(triggers)
  }

  fun getPassphraseLockTimeout(): Duration = SignalStore.molly.passphraseLockTimeout.seconds

  fun setPassphraseLockTimeout(seconds: Long) {
    SignalStore.molly.passphraseLockTimeout = seconds
  }

  fun getPassphraseLockTriggerOptions(): List<PassphraseLockTriggerOption> {
    val resources = AppDependencies.application.resources
    val keys = resources.getStringArray(R.array.pref_passphrase_lock_trigger_entries)
    val labels = resources.getStringArray(R.array.pref_passphrase_lock_trigger_values)
    return keys.indices.map { PassphraseLockTriggerOption(keys[it], labels[it]) }
  }

  fun isBiometricScreenLockEnabled(): Boolean = PlainTextKeyValueStore.biometricScreenLockEnabled

  fun setBiometricScreenLockEnabled(enabled: Boolean) {
    PlainTextKeyValueStore.biometricScreenLockEnabled = enabled
    ScreenLockController.enableAutoLock(enabled)
    ScreenLockController.lockScreenAtStart = false
  }

  fun isScreenSecurityForced(): Boolean = ScreenLockController.alwaysSetSecureFlagOnResume

  fun isScreenSecurityEnabled(): Boolean = SignalStore.settings.isScreenSecurityEnabled

  fun setScreenSecurityEnabled(enabled: Boolean) {
    SignalStore.settings.isScreenSecurityEnabled = enabled
  }

  fun isIncognitoKeyboardEnabled(): Boolean = SignalStore.settings.isIncognitoKeyboardEnabled

  fun setIncognitoKeyboardEnabled(enabled: Boolean) {
    SignalStore.settings.isIncognitoKeyboardEnabled = enabled
  }

  /** PETASOS: The configured proxy, for the inline network section. */
  fun getProxySummary(): ProxySummary {
    return when (SignalStore.molly.proxyType) {
      ProxyType.NONE -> ProxySummary.None
      ProxyType.ORBOT -> ProxySummary.Orbot
      ProxyType.SOCKS5 -> ProxySummary.Socks5(
        host = SignalStore.molly.proxySocksHost,
        port = SignalStore.molly.proxySocksPort.toIntOrNull() ?: 0
      )
    }
  }

  private suspend fun syncConfiguration() {
    withContext(SignalDispatchers.Default) {
      SignalDatabase.recipients.markNeedsSync(Recipient.self().id)
      StorageSyncHelper.scheduleSyncForDataChange()
      AppDependencies.jobManager.add(
        MultiDeviceConfigurationUpdateJob(
          SignalStore.settings.isReadReceiptsEnabled,
          SignalStore.settings.isTypingIndicatorsEnabled,
          SignalStore.settings.isShowUnidentifiedDeliveryIndicatorsEnabled,
          SignalStore.settings.isLinkPreviewsEnabled
        )
      )
    }
  }
}
