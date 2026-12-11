/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings.petasos

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ApplicationProvider
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isLessThanOrEqualTo
import assertk.assertions.isTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.signal.appsettings.R
import org.signal.appsettings.labs.LabsSettingsEvent
import org.signal.appsettings.labs.LabsSettingsState
import org.signal.appsettings.labs.LabsSettingsTestTags

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PetasosSettingsScreenTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private val events = mutableListOf<LabsSettingsEvent>()

  @Test
  fun `the Petasos screen no longer lists Labs`() {
    setContent(LabsSettingsState())

    composeTestRule.onNodeWithText("Petasos").assertIsDisplayed()
    composeTestRule.onNodeWithText("Labs").assertDoesNotExist()
  }

  @Test
  fun `Hardening is hidden by default`() {
    setContent(LabsSettingsState())

    composeTestRule.onNodeWithText("Hardening").assertDoesNotExist()
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.ROW_PROTECT_BACKUP_KEY).assertDoesNotExist()
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.ROW_RECOVERY_PIN_GUARD).assertDoesNotExist()
  }

  @Test
  fun `Hardening shows both controls and lets the caller authorize updates`() {
    val pinChanges = mutableListOf<Boolean>()
    val backupChanges = mutableListOf<Boolean>()
    composeTestRule.setContent {
      PetasosSettingsScreen(
        state = LabsSettingsState(),
        onEvent = {},
        showHardening = true,
        onRecoveryPinGuardChanged = { pinChanges += it },
        protectBackupKey = true,
        onProtectBackupKeyChanged = { backupChanges += it }
      )
    }

    composeTestRule.onNodeWithText("Hardening").assertIsDisplayed()
    val pin = CollieSettingsTestTags.ROW_RECOVERY_PIN_GUARD
    scrollTo(pin)
    switchIn(pin).assertIsOff()
    composeTestRule.onNodeWithTag(pin).performClick()
    switchIn(pin).assertIsOff()
    assertThat(pinChanges).containsExactly(true)

    val backup = CollieSettingsTestTags.ROW_PROTECT_BACKUP_KEY
    scrollTo(backup)
    switchIn(backup).assertIsOn()
    composeTestRule.onNodeWithTag(backup).performClick()
    switchIn(backup).assertIsOn()
    assertThat(backupChanges).containsExactly(false)
  }

  @Test
  fun `clicking back emits NavigateBackClicked`() {
    setContent(LabsSettingsState())
    val description = ApplicationProvider.getApplicationContext<Application>().getString(R.string.AppSettingsScreen__go_back)

    composeTestRule.onNodeWithContentDescription(description).performClick()

    assertThat(events).containsExactly(LabsSettingsEvent.NavigateBackClicked)
  }

  @Test
  fun `App updates is hidden when disabled`() {
    setContent(LabsSettingsState())
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.ROW_APP_UPDATES).assertDoesNotExist()
  }

  @Test
  fun `App updates invokes its destination callback when enabled`() {
    var clicked = false
    setContent(LabsSettingsState(), showAppUpdates = true) { clicked = true }
    val tag = CollieSettingsTestTags.ROW_APP_UPDATES
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.SCROLLER)
      .performScrollToNode(hasTestTag(tag))
    composeTestRule.onNodeWithTag(tag).assertIsDisplayed().performClick()

    assertThat(clicked).isTrue()
  }

  @Test
  fun `group privacy is hidden when feature entry point is disabled`() {
    composeTestRule.setContent {
      PetasosSettingsScreen(state = LabsSettingsState(), onEvent = {}, showGroupPrivacy = false)
    }

    composeTestRule.onNodeWithTag(CollieSettingsTestTags.ROW_GROUP_PRIVACY).assertDoesNotExist()
  }

  @Test
  fun `group privacy appears after app updates and before Hardening and Labs when enabled`() {
    var opened = false
    composeTestRule.setContent {
      PetasosSettingsScreen(
        state = LabsSettingsState(),
        onEvent = {},
        showAppUpdates = true,
        showGroupPrivacy = true,
        showHardening = true,
        onGroupPrivacyClicked = { opened = true }
      )
    }

    scrollTo(CollieSettingsTestTags.ROW_APP_UPDATES)
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.ROW_APP_UPDATES).assertIsDisplayed()
    val updatesScroll = scrollPosition()

    scrollTo(CollieSettingsTestTags.ROW_GROUP_PRIVACY)
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.ROW_GROUP_PRIVACY).assertIsDisplayed()
    val privacyScroll = scrollPosition()

    scrollTo(CollieSettingsTestTags.SECTION_HARDENING)
    composeTestRule.onNodeWithText("Hardening").assertIsDisplayed()
    val hardeningScroll = scrollPosition()

    assertThat(updatesScroll).isLessThanOrEqualTo(privacyScroll)
    assertThat(privacyScroll).isLessThanOrEqualTo(hardeningScroll)
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.SECTION_LABS).assertDoesNotExist()
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.ROW_OFFLINE_MAPS).assertDoesNotExist()

    scrollTo(CollieSettingsTestTags.ROW_GROUP_PRIVACY)
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.ROW_GROUP_PRIVACY).performClick()
    assertThat(opened).isTrue()
  }

  @Test
  fun `story archive, incognito, better search, and starred messages are not on this screen`() {
    setContent(
      LabsSettingsState(
        storyArchive = true,
        incognito = true,
        betterSearch = true,
        starredMessages = true
      )
    )

    listOf(
      CollieSettingsTestTags.ROW_STORY_ARCHIVE,
      CollieSettingsTestTags.ROW_INCOGNITO,
      CollieSettingsTestTags.ROW_BETTER_SEARCH,
      CollieSettingsTestTags.ROW_STARRED_MESSAGES,
      CollieSettingsTestTags.SECTION_LABS
    ).forEach { tag ->
      composeTestRule.onNodeWithTag(tag).assertDoesNotExist()
    }
  }

  @Test
  fun `internal experiments are not offered even when their flags are enabled`() {
    setContent(
      LabsSettingsState(
        individualChatPlaintextExport = true,
        incognito = true,
        improvedMessageDeletion = true
      )
    )

    listOf(
      CollieSettingsTestTags.ROW_STORY_ARCHIVE,
      CollieSettingsTestTags.ROW_INCOGNITO,
      CollieSettingsTestTags.ROW_BETTER_SEARCH,
      CollieSettingsTestTags.ROW_STARRED_MESSAGES
    ).forEach { tag ->
      composeTestRule.onNodeWithTag(tag).assertDoesNotExist()
    }
    composeTestRule.onNodeWithTag(LabsSettingsTestTags.ROW_INDIVIDUAL_CHAT_PLAINTEXT_EXPORT).assertDoesNotExist()
    composeTestRule.onNodeWithTag(LabsSettingsTestTags.ROW_IMPROVED_MESSAGE_DELETION).assertDoesNotExist()
  }

  private fun switchIn(rowTag: String) = composeTestRule.onNode(isToggleable() and hasAnyAncestor(hasTestTag(rowTag)))

  private fun setContent(state: LabsSettingsState, showAppUpdates: Boolean = false, onAppUpdatesClick: () -> Unit = {}) {
    composeTestRule.setContent {
      PetasosSettingsScreen(
        state = state,
        onEvent = { events += it },
        showAppUpdates = showAppUpdates,
        onAppUpdatesClick = onAppUpdatesClick
      )
    }
  }

  private fun scrollTo(testTag: String) {
    composeTestRule.onNodeWithTag(CollieSettingsTestTags.SCROLLER)
      .performScrollToNode(hasTestTag(testTag))
  }

  private fun scrollPosition(): Float = composeTestRule.onNodeWithTag(CollieSettingsTestTags.SCROLLER)
    .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
}
