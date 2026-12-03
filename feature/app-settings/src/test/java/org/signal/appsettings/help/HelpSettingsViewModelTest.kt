/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings.help

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.signal.appsettings.routes.AppSettingsNavigationEvent
import org.signal.appsettings.routes.AppSettingsRoute

@OptIn(ExperimentalCoroutinesApi::class)
class HelpSettingsViewModelTest {

  companion object {
    private const val VERSION_NAME = "8.33.0"
  }

  private val testDispatcher = UnconfinedTestDispatcher()
  private val navigationEvents = mutableListOf<AppSettingsNavigationEvent>()

  private var logEnabled = false
  private var developerOptionsEnabled = false
  private var showSignalUuids = false
  private var ownAci: String? = null
  private var ownPni: String? = null

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    logEnabled = false
    developerOptionsEnabled = false
    showSignalUuids = false
    ownAci = null
    ownPni = null
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `initial state contains the version name`() = runTest(testDispatcher) {
    val viewModel = createViewModel()

    assertThat(viewModel.state.value).isEqualTo(HelpSettingsState(versionName = VERSION_NAME))
  }

  @Test
  fun `NavigateBackClicked navigates back`() = assertEventNavigates(HelpSettingsEvent.NavigateBackClicked, AppSettingsNavigationEvent.NavigateBack())

  @Test
  fun `ContactUsClicked opens the contact form`() = assertEventNavigates(
    HelpSettingsEvent.ContactUsClicked,
    AppSettingsNavigationEvent.NavigateToScreen(AppSettingsRoute.HelpRoute.Help())
  )

  @Test
  fun `DebugLogClicked opens the debug log`() = assertEventNavigates(
    HelpSettingsEvent.DebugLogClicked,
    AppSettingsNavigationEvent.NavigateToScreen(AppSettingsRoute.HelpRoute.DebugLog)
  )

  @Test
  fun `LicensesClicked opens the licenses`() = assertEventNavigates(
    HelpSettingsEvent.LicensesClicked,
    AppSettingsNavigationEvent.NavigateToScreen(AppSettingsRoute.HelpRoute.Licenses)
  )

  @Test
  fun `ProjectLogClicked opens the project log`() = assertEventNavigates(
    HelpSettingsEvent.ProjectLogClicked,
    AppSettingsNavigationEvent.NavigateToScreen(AppSettingsRoute.HelpRoute.ProjectLog)
  )

  @Test
  fun `WebsiteClicked opens Molly's website`() = assertEventEmits(HelpSettingsEvent.WebsiteClicked, HelpSettingsAction.OpenWebsite)

  @Test
  fun `VersionClicked opens app updates when this build has them`() = runTest(testDispatcher) {
    val viewModel = createViewModel(showAppUpdates = true)

    viewModel.onEvent(HelpSettingsEvent.VersionClicked)

    assertThat(navigationEvents).containsExactly(AppSettingsNavigationEvent.NavigateToScreen(AppSettingsRoute.AppUpdates))
  }

  @Test
  fun `VersionClicked does nothing without app updates`() = runTest(testDispatcher) {
    val viewModel = createViewModel()
    val actions = collectActions(viewModel.actions)

    viewModel.onEvent(HelpSettingsEvent.VersionClicked)

    assertThat(navigationEvents).isEmpty()
    assertThat(actions).isEmpty()
  }

  @Test
  fun `enabling logging persists and exposes the choice`() = runTest(testDispatcher) {
    val viewModel = createViewModel()

    viewModel.onEvent(HelpSettingsEvent.DebugLoggingChanged(true))

    assertThat(logEnabled).isTrue()
    assertThat(viewModel.state.value.logEnabled).isTrue()
  }

  @Test
  fun `disabling logging requires confirmation`() = assertEventEmits(HelpSettingsEvent.DebugLoggingChanged(false), HelpSettingsAction.ConfirmDisableDebugLogging)

  @Test
  fun `disabling logging persists only after confirmation`() = runTest(testDispatcher) {
    logEnabled = true
    val viewModel = createViewModel()

    viewModel.onEvent(HelpSettingsEvent.DebugLoggingChanged(false))
    assertThat(logEnabled).isTrue()

    viewModel.onEvent(HelpSettingsEvent.DisableDebugLoggingConfirmed)
    assertThat(logEnabled).isFalse()
    assertThat(viewModel.state.value.logEnabled).isFalse()
  }

  @Test
  fun `SupportCenterClicked opens the support center`() = assertEventEmits(HelpSettingsEvent.SupportCenterClicked, HelpSettingsAction.OpenSupportCenter)

  @Test
  fun `TermsAndPrivacyPolicyClicked opens the terms and privacy policy`() = assertEventEmits(HelpSettingsEvent.TermsAndPrivacyPolicyClicked, HelpSettingsAction.OpenTermsAndPrivacyPolicy)

  @Test
  fun `enabling developer options persists the choice`() = runTest(testDispatcher) {
    val viewModel = createViewModel()

    viewModel.onEvent(HelpSettingsEvent.DeveloperOptionsChanged(true))

    assertThat(developerOptionsEnabled).isTrue()
    assertThat(viewModel.state.value.developerOptionsEnabled).isTrue()
  }

  @Test
  fun `disabling developer options also turns off uuid display`() = runTest(testDispatcher) {
    developerOptionsEnabled = true
    showSignalUuids = true
    val viewModel = createViewModel()

    viewModel.onEvent(HelpSettingsEvent.DeveloperOptionsChanged(false))

    assertThat(developerOptionsEnabled).isFalse()
    assertThat(showSignalUuids).isFalse()
    assertThat(viewModel.state.value.developerOptionsEnabled).isFalse()
    assertThat(viewModel.state.value.showSignalUuids).isFalse()
  }

  @Test
  fun `copy own aci copies without putting the uuid on the event`() = runTest(testDispatcher) {
    ownAci = "11111111-1111-1111-1111-111111111111"
    val viewModel = createViewModel()
    val actions = collectActions(viewModel.actions)

    viewModel.onEvent(HelpSettingsEvent.CopyOwnAciClicked)

    assertThat(actions).containsExactly(HelpSettingsAction.CopyUuidToClipboard("11111111-1111-1111-1111-111111111111"))
    assertThat(viewModel.state.value.snackbar).isEqualTo(HelpSettingsState.Snackbar.UuidCopied)
    assertThat(HelpSettingsEvent.CopyOwnAciClicked.toString()).isEqualTo("CopyOwnAciClicked")
  }

  @Test
  fun `VersionLongClicked copies the version name and says so until the snackbar is dismissed`() = runTest(testDispatcher) {
    val viewModel = createViewModel()
    val actions = collectActions(viewModel.actions)

    viewModel.onEvent(HelpSettingsEvent.VersionLongClicked)

    assertThat(actions).containsExactly(HelpSettingsAction.CopyVersionToClipboard(VERSION_NAME))
    assertThat(viewModel.state.value.snackbar).isEqualTo(HelpSettingsState.Snackbar.VersionCopied)

    viewModel.onEvent(HelpSettingsEvent.SnackbarDismissed)

    assertThat(viewModel.state.value.snackbar).isEqualTo(HelpSettingsState.Snackbar.None)
  }

  private fun assertEventEmits(event: HelpSettingsEvent, expected: HelpSettingsAction) = runTest(testDispatcher) {
    val viewModel = createViewModel()
    val actions = collectActions(viewModel.actions)

    viewModel.onEvent(event)

    assertThat(actions).containsExactly(expected)
    assertThat(navigationEvents).isEmpty()
  }

  private fun assertEventNavigates(event: HelpSettingsEvent, expected: AppSettingsNavigationEvent) = runTest(testDispatcher) {
    val viewModel = createViewModel()
    val actions = collectActions(viewModel.actions)

    viewModel.onEvent(event)

    assertThat(navigationEvents).containsExactly(expected)
    assertThat(actions).isEmpty()
  }

  private fun createViewModel(showAppUpdates: Boolean = false): HelpSettingsViewModel = HelpSettingsViewModel(
    getLogEnabled = { logEnabled },
    setLogEnabled = { logEnabled = it },
    getDeveloperOptionsEnabled = { developerOptionsEnabled },
    setDeveloperOptionsEnabled = { developerOptionsEnabled = it },
    getShowSignalUuids = { showSignalUuids },
    setShowSignalUuids = { showSignalUuids = it },
    getOwnAci = { ownAci },
    getOwnPni = { ownPni },
    versionName = VERSION_NAME,
    showAppUpdates = showAppUpdates,
    parentEventEmitter = { navigationEvents += it }
  )

  private fun TestScope.collectActions(actions: Flow<HelpSettingsAction>): List<HelpSettingsAction> {
    val collected = mutableListOf<HelpSettingsAction>()
    backgroundScope.launch { actions.toList(collected) }
    return collected
  }
}
