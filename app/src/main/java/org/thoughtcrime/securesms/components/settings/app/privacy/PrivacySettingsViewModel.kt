package org.thoughtcrime.securesms.components.settings.app.privacy

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.signal.appsettings.privacy.PassphraseDialogMode
import org.signal.appsettings.privacy.PrivacySettingsAction
import org.signal.appsettings.privacy.PrivacySettingsEvent
import org.signal.appsettings.privacy.PrivacySettingsState
import org.signal.appsettings.privacy.PrivacySettingsState.Dialog
import org.signal.appsettings.privacy.PrivacySettingsState.NetworkConnectionStatus
import org.signal.appsettings.privacy.PrivacySettingsState.Snackbar
import org.signal.appsettings.routes.AppSettingsNavigationEvent
import org.signal.appsettings.routes.AppSettingsRoute
import org.signal.appsettings.routes.navigateBack
import org.signal.appsettings.routes.navigateTo
import org.signal.core.ui.compose.EventDrivenViewModel
import org.signal.core.util.concurrent.SignalDispatchers
import org.signal.core.util.logging.Log

/**
 * Drives [org.signal.appsettings.privacy.PrivacySettingsScreen]. Navigation goes straight to [parentEventEmitter].
 */
class PrivacySettingsViewModel(
  private val parentEventEmitter: (AppSettingsNavigationEvent) -> Unit
) : EventDrivenViewModel<PrivacySettingsEvent>(TAG) {

  companion object {
    private val TAG = Log.tag(PrivacySettingsViewModel::class)
  }

  private val _state = MutableStateFlow(PrivacySettingsState())
  private val _actions = Channel<PrivacySettingsAction>(Channel.BUFFERED)

  val state: StateFlow<PrivacySettingsState> = _state.asStateFlow()
  val actions: Flow<PrivacySettingsAction> = _actions.receiveAsFlow()

  init {
    refresh()
    // Prefetch blocked count so the first resume does not jump 0 → N after the enter animation.
    viewModelScope.launch {
      val blocked = PrivacySettingsRepository.getBlockedCount()
      _state.update { it.copy(blockedCount = blocked) }
    }
    viewModelScope.launch {
      refreshTimingProbes()
    }
  }

  override suspend fun processEvent(event: PrivacySettingsEvent) {
    when (event) {
      PrivacySettingsEvent.ScreenResumed -> {
        // Off the main thread so pop-back / enter animations are not competing with SQLite + prefs I/O.
        // Only emit when something actually changed so LazyColumn does not recompose on every back.
        withContext(SignalDispatchers.Default) {
          val blocked = PrivacySettingsRepository.getBlockedCount()
          val passphraseLock = PrivacySettingsRepository.isPassphraseLockEnabled()
          val biometricScreenLock = PrivacySettingsRepository.isBiometricScreenLockEnabled()
          val screenSecurity = PrivacySettingsRepository.isScreenSecurityEnabled()
          val isScreenSecurityForced = PrivacySettingsRepository.isScreenSecurityForced()
          val universalExpireTimer = PrivacySettingsRepository.getUniversalExpireTimer()
          val proxySummary = PrivacySettingsRepository.getProxySummary()
          val passphraseLockTriggerValues = PrivacySettingsRepository.getPassphraseLockTriggers()
          val isPassphraseLockTimeoutEnabled = PrivacySettingsRepository.isPassphraseLockTimeoutEnabled()
          val passphraseLockTimeout = PrivacySettingsRepository.getPassphraseLockTimeout()
          val current = _state.value
          if (
            current.blockedCount != blocked ||
            current.passphraseLock != passphraseLock ||
            current.biometricScreenLock != biometricScreenLock ||
            current.screenSecurity != screenSecurity ||
            current.isScreenSecurityForced != isScreenSecurityForced ||
            current.universalExpireTimer != universalExpireTimer ||
            current.proxySummary != proxySummary ||
            current.passphraseLockTriggerValues != passphraseLockTriggerValues ||
            current.isPassphraseLockTimeoutEnabled != isPassphraseLockTimeoutEnabled ||
            current.passphraseLockTimeout != passphraseLockTimeout
          ) {
            _state.update {
              it.copy(
                blockedCount = blocked,
                passphraseLock = passphraseLock,
                biometricScreenLock = biometricScreenLock,
                screenSecurity = screenSecurity,
                isScreenSecurityForced = isScreenSecurityForced,
                universalExpireTimer = universalExpireTimer,
                proxySummary = proxySummary,
                passphraseLockTriggerValues = passphraseLockTriggerValues,
                isPassphraseLockTimeoutEnabled = isPassphraseLockTimeoutEnabled,
                passphraseLockTimeout = passphraseLockTimeout
              )
            }
          }
        }
        // PETASOS: loaded separately so a new probe shows up when returning to this screen.
        refreshTimingProbes()
      }

      PrivacySettingsEvent.NavigateBackClicked -> parentEventEmitter.navigateBack()

      PrivacySettingsEvent.NetworkCheckConnectionClicked -> {
        if (_state.value.networkConnectionStatus !is NetworkConnectionStatus.Checking) {
          _actions.send(PrivacySettingsAction.StartNetworkConnectionCheck)
        }
      }

      is PrivacySettingsEvent.NetworkConnectionCheckStarted -> {
        _state.update { it.copy(networkConnectionStatus = NetworkConnectionStatus.Checking(event.throughProxy)) }
      }

      is PrivacySettingsEvent.NetworkConnectionCheckFinished -> {
        val status = if (event.succeeded) NetworkConnectionStatus.Succeeded else NetworkConnectionStatus.Failed
        _state.update { it.copy(networkConnectionStatus = status) }
      }

      PrivacySettingsEvent.NetworkProxyClicked -> {
        _actions.send(PrivacySettingsAction.InvalidateNetworkConnectionCheck)
        _state.update { it.copy(networkConnectionStatus = NetworkConnectionStatus.NotChecked) }
        parentEventEmitter.navigateTo(AppSettingsRoute.DataAndStorageRoute.Proxy)
      }

      PrivacySettingsEvent.PhoneNumberClicked -> parentEventEmitter.navigateTo(AppSettingsRoute.PrivacyRoute.PhoneNumberPrivacy)

      PrivacySettingsEvent.BlockedClicked -> parentEventEmitter.navigateTo(AppSettingsRoute.PrivacyRoute.BlockedUsers)

      is PrivacySettingsEvent.ReadReceiptsToggled -> {
        PrivacySettingsRepository.setReadReceiptsEnabled(event.enabled)
        _state.update { it.copy(readReceipts = event.enabled) }
      }

      is PrivacySettingsEvent.TypingIndicatorsToggled -> {
        PrivacySettingsRepository.setTypingIndicatorsEnabled(event.enabled)
        _state.update { it.copy(typingIndicators = event.enabled) }
      }

      is PrivacySettingsEvent.ReceiptTimingProtectionToggled -> {
        PrivacySettingsRepository.setReceiptTimingProtectionEnabled(event.enabled)
        _state.update { it.copy(receiptTimingProtection = event.enabled) }
      }

      is PrivacySettingsEvent.StripImageOsIdentifiersToggled -> {
        PrivacySettingsRepository.setStripImageOsIdentifiersEnabled(event.enabled)
        _state.update { it.copy(stripImageOsIdentifiers = event.enabled) }
      }

      is PrivacySettingsEvent.NotifyTimingProbesToggled -> {
        PrivacySettingsRepository.setNotifyTimingProbesEnabled(event.enabled)
        _state.update { it.copy(notifyTimingProbes = event.enabled) }
      }

      PrivacySettingsEvent.ClearTimingProbeHistoryClicked -> _state.update { it.copy(dialog = Dialog.ClearTimingProbeHistory) }

      PrivacySettingsEvent.ClearTimingProbeHistoryConfirmed -> {
        if (_state.value.dialog != Dialog.ClearTimingProbeHistory) return
        _state.update { it.copy(dialog = Dialog.None) }
        PrivacySettingsRepository.clearTimingProbeHistory()
        refreshTimingProbes()
      }

      PrivacySettingsEvent.DefaultTimerClicked -> parentEventEmitter.navigateTo(AppSettingsRoute.PrivacyRoute.ExpiringMessages)

      is PrivacySettingsEvent.PassphraseLockToggled -> {
        val mode = if (event.enabled) PassphraseDialogMode.ENABLE else PassphraseDialogMode.DISABLE
        _actions.send(PrivacySettingsAction.LaunchPassphraseDialog(mode))
      }

      PrivacySettingsEvent.ChangePassphraseClicked -> _actions.send(PrivacySettingsAction.LaunchPassphraseDialog(PassphraseDialogMode.CHANGE))

      PrivacySettingsEvent.AutomaticLockdownClicked -> _state.update { it.copy(dialog = Dialog.AutomaticLockdown) }

      is PrivacySettingsEvent.AutomaticLockdownSelected -> {
        if (_state.value.dialog != Dialog.AutomaticLockdown) return
        _state.update { it.copy(dialog = Dialog.None) }
        PrivacySettingsRepository.setPassphraseLockTriggers(event.triggers)
        _state.update {
          it.copy(
            passphraseLockTriggerValues = PrivacySettingsRepository.getPassphraseLockTriggers(),
            isPassphraseLockTimeoutEnabled = PrivacySettingsRepository.isPassphraseLockTimeoutEnabled()
          )
        }
      }

      PrivacySettingsEvent.PassphraseLockTimeoutClicked -> {
        _actions.send(PrivacySettingsAction.LaunchPassphraseLockTimeoutPicker(_state.value.passphraseLockTimeout))
      }

      is PrivacySettingsEvent.PassphraseLockTimeoutSelected -> {
        PrivacySettingsRepository.setPassphraseLockTimeout(event.timeout.inWholeSeconds)
        _state.update { it.copy(passphraseLockTimeout = PrivacySettingsRepository.getPassphraseLockTimeout()) }
      }

      is PrivacySettingsEvent.BiometricScreenLockToggled -> {
        if (event.enabled) {
          _actions.send(PrivacySettingsAction.EnableBiometricScreenLock)
        } else {
          applyBiometricScreenLock(false)
        }
      }

      PrivacySettingsEvent.BiometricScreenLockEnableAuthenticated -> applyBiometricScreenLock(true)

      PrivacySettingsEvent.BiometricScreenLockUnavailable -> _state.update { it.copy(snackbar = Snackbar.BiometricsUnavailable) }

      PrivacySettingsEvent.BiometricEnrollmentRequired -> _state.update { it.copy(snackbar = Snackbar.BiometricEnrollmentRequired) }

      is PrivacySettingsEvent.BlockUnknownToggled -> {
        PrivacySettingsRepository.setBlockUnknownEnabled(event.enabled)
        _state.update { it.copy(blockUnknown = event.enabled) }
      }

      is PrivacySettingsEvent.ScreenSecurityToggled -> {
        PrivacySettingsRepository.setScreenSecurityEnabled(event.enabled)
        _state.update { it.copy(screenSecurity = event.enabled) }
        _actions.send(PrivacySettingsAction.ApplyScreenSecurity(event.enabled))
      }

      is PrivacySettingsEvent.IncognitoKeyboardToggled -> {
        PrivacySettingsRepository.setIncognitoKeyboardEnabled(event.enabled)
        _state.update { it.copy(incognitoKeyboard = event.enabled) }
      }

      PrivacySettingsEvent.IncognitoKeyboardLearnMoreClicked -> _actions.send(PrivacySettingsAction.OpenIncognitoKeyboardLearnMore)

      PrivacySettingsEvent.DeviceSecuritySettingsUnavailable -> _state.update { it.copy(snackbar = Snackbar.DeviceSecuritySettingsUnavailable) }

      PrivacySettingsEvent.AdvancedClicked -> parentEventEmitter.navigateTo(AppSettingsRoute.PrivacyRoute.Advanced)

      PrivacySettingsEvent.DialogDismissed -> _state.update { it.copy(dialog = Dialog.None) }

      PrivacySettingsEvent.SnackbarDismissed -> _state.update { it.copy(snackbar = Snackbar.None) }
    }
  }

  /** PETASOS: The host dropped a running connection test (its screen went away), so its result will never arrive. */
  fun onNetworkConnectionCheckAbandoned() {
    _state.update { it.copy(networkConnectionStatus = NetworkConnectionStatus.NotChecked) }
  }

  /** Host callback after native enable/disable succeeds. Kept synchronous so key caching observes the new lock state. */
  fun completePassphraseLockChange(enabled: Boolean) {
    PrivacySettingsRepository.setPassphraseLockEnabled(enabled)
    _state.update {
      it.copy(
        passphraseLock = enabled,
        passphraseLockTriggerValues = PrivacySettingsRepository.getPassphraseLockTriggers(),
        isPassphraseLockTimeoutEnabled = PrivacySettingsRepository.isPassphraseLockTimeoutEnabled(),
        passphraseLockTimeout = PrivacySettingsRepository.getPassphraseLockTimeout()
      )
    }
  }

  /** PETASOS: Reload Careless Whisper probe history and the in-app alert banner (off the main thread). */
  private suspend fun refreshTimingProbes() {
    val history = PrivacySettingsRepository.getTimingProbeHistory()
    val alert = PrivacySettingsRepository.getRecentTimingProbeAlert()
    val current = _state.value
    if (current.timingProbeHistory != history || current.timingProbeAlert != alert) {
      _state.update { it.copy(timingProbeHistory = history, timingProbeAlert = alert) }
    }
  }

  private suspend fun applyBiometricScreenLock(enabled: Boolean) {
    PrivacySettingsRepository.setBiometricScreenLockEnabled(enabled)
    _state.update { it.copy(biometricScreenLock = enabled) }
    _actions.send(PrivacySettingsAction.ApplyBiometricScreenLock(enabled))
  }

  private fun refresh() {
    _state.update {
      it.copy(
        hasPhoneNumber = PrivacySettingsRepository.hasPhoneNumber(),
        blockUnknown = PrivacySettingsRepository.isBlockUnknownEnabled(),
        readReceipts = PrivacySettingsRepository.isReadReceiptsEnabled(),
        typingIndicators = PrivacySettingsRepository.isTypingIndicatorsEnabled(),
        receiptTimingProtection = PrivacySettingsRepository.isReceiptTimingProtectionEnabled(),
        stripImageOsIdentifiers = PrivacySettingsRepository.isStripImageOsIdentifiersEnabled(),
        notifyTimingProbes = PrivacySettingsRepository.isNotifyTimingProbesEnabled(),
        universalExpireTimer = PrivacySettingsRepository.getUniversalExpireTimer(),
        passphraseLock = PrivacySettingsRepository.isPassphraseLockEnabled(),
        passphraseLockTriggerValues = PrivacySettingsRepository.getPassphraseLockTriggers(),
        passphraseLockTriggerOptions = PrivacySettingsRepository.getPassphraseLockTriggerOptions(),
        isPassphraseLockTimeoutEnabled = PrivacySettingsRepository.isPassphraseLockTimeoutEnabled(),
        passphraseLockTimeout = PrivacySettingsRepository.getPassphraseLockTimeout(),
        biometricScreenLock = PrivacySettingsRepository.isBiometricScreenLockEnabled(),
        screenSecurity = PrivacySettingsRepository.isScreenSecurityEnabled(),
        isScreenSecurityForced = PrivacySettingsRepository.isScreenSecurityForced(),
        incognitoKeyboard = PrivacySettingsRepository.isIncognitoKeyboardEnabled(),
        proxySummary = PrivacySettingsRepository.getProxySummary()
      )
    }
  }
}
