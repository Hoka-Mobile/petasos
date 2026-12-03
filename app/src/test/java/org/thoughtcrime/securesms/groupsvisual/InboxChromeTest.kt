/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord.FolderType

class InboxChromeTest {

  private fun folder(
    id: Long,
    name: String,
    type: FolderType,
    position: Int
  ) = ChatFolderRecord(id = id, name = name, position = position, folderType = type)

  private val all = folder(1, "All chats", FolderType.ALL, 0)
  private val unread = folder(2, "Unread", FolderType.UNREAD, 1)
  private val work = folder(3, "Work", FolderType.CUSTOM, 2)
  private val family = folder(4, "Family", FolderType.CUSTOM, 3)
  private val oneToOne = folder(5, "1:1", FolderType.INDIVIDUAL, 4)
  private val groupsPreset = folder(6, "Groups", FolderType.GROUP, 5)

  @Test
  fun `visual chips are DMs, Groups, then custom folders in position order`() {
    val chips = InboxChrome.chips(
      InboxStyle.VISUAL,
      listOf(all, unread, family, work, oneToOne, groupsPreset)
    )
    assertThat(chips).containsExactly(
      InboxChromeChip.Direct,
      InboxChromeChip.Groups,
      InboxChromeChip.Folder(3, "Work", FolderType.CUSTOM),
      InboxChromeChip.Folder(4, "Family", FolderType.CUSTOM)
    )
  }

  @Test
  fun `visual chips omit All Unread 1-1 and Groups presets`() {
    val chips = InboxChrome.chips(InboxStyle.VISUAL, listOf(all, unread, oneToOne, groupsPreset))
    assertThat(chips).containsExactly(InboxChromeChip.Direct, InboxChromeChip.Groups)
  }

  @Test
  fun `folder-list chips are every Molly folder in position order`() {
    val chips = InboxChrome.chips(InboxStyle.FOLDER_LIST, listOf(work, all, unread))
    assertThat(chips).containsExactly(
      InboxChromeChip.Folder(1, "All chats", FolderType.ALL),
      InboxChromeChip.Folder(2, "Unread", FolderType.UNREAD),
      InboxChromeChip.Folder(3, "Work", FolderType.CUSTOM)
    )
  }

  @Test
  fun `visual overlay is only DMs and Groups`() {
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.DIRECT)).isTrue()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.GROUPS)).isTrue()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.ALL)).isFalse()
  }

  @Test
  fun `folder-list never shows the visual overlay`() {
    InboxBrowseTab.entries.forEach { tab ->
      assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.FOLDER_LIST, tab)).isFalse()
    }
  }

  @Test
  fun `launch migrates saved All tab to DMs in visual mode`() {
    assertThat(
      InboxChrome.tabAfterLaunch(InboxStyle.VISUAL, InboxBrowseTab.ALL, customFolderId = null, customFolderStillExists = false)
    ).isEqualTo(InboxBrowseTab.DIRECT)
  }

  @Test
  fun `launch restores a still-existing custom folder as stock list`() {
    assertThat(
      InboxChrome.tabAfterLaunch(InboxStyle.VISUAL, InboxBrowseTab.DIRECT, customFolderId = 3, customFolderStillExists = true)
    ).isEqualTo(InboxBrowseTab.ALL)
  }

  @Test
  fun `launch falls back to DMs when the custom folder is gone`() {
    assertThat(
      InboxChrome.tabAfterLaunch(InboxStyle.VISUAL, InboxBrowseTab.GROUPS, customFolderId = 3, customFolderStillExists = false)
    ).isEqualTo(InboxBrowseTab.DIRECT)
  }

  @Test
  fun `launch restores Groups tab in visual mode when no custom folder is selected`() {
    assertThat(
      InboxChrome.tabAfterLaunch(InboxStyle.VISUAL, InboxBrowseTab.GROUPS, customFolderId = null, customFolderStillExists = false)
    ).isEqualTo(InboxBrowseTab.GROUPS)
  }

  @Test
  fun `launch in folder-list mode always returns All`() {
    InboxBrowseTab.entries.forEach { tab ->
      assertThat(
        InboxChrome.tabAfterLaunch(InboxStyle.FOLDER_LIST, tab, customFolderId = null, customFolderStillExists = false)
      ).isEqualTo(InboxBrowseTab.ALL)
    }
  }

  @Test
  fun `leaving folder-list restores DMs or Groups never All`() {
    assertThat(InboxChrome.visualTabAfterLeavingFolderList(InboxBrowseTab.GROUPS)).isEqualTo(InboxBrowseTab.GROUPS)
    assertThat(InboxChrome.visualTabAfterLeavingFolderList(InboxBrowseTab.DIRECT)).isEqualTo(InboxBrowseTab.DIRECT)
    assertThat(InboxChrome.visualTabAfterLeavingFolderList(InboxBrowseTab.ALL)).isEqualTo(InboxBrowseTab.DIRECT)
  }

  @Test
  fun `missing selected custom folder returns DMs`() {
    assertThat(InboxChrome.visualTabIfFolderMissing(3, remainingCustomIds = setOf(4))).isEqualTo(InboxBrowseTab.DIRECT)
    assertThat(InboxChrome.visualTabIfFolderMissing(3, remainingCustomIds = setOf(3))).isEqualTo(InboxBrowseTab.ALL)
    assertThat(InboxChrome.visualTabIfFolderMissing(null, remainingCustomIds = setOf(3))).isEqualTo(InboxBrowseTab.DIRECT)
  }

  @Test
  fun `fromOrdinal treats unknown as visual`() {
    assertThat(InboxStyle.fromOrdinal(0)).isEqualTo(InboxStyle.VISUAL)
    assertThat(InboxStyle.fromOrdinal(1)).isEqualTo(InboxStyle.FOLDER_LIST)
    assertThat(InboxStyle.fromOrdinal(99)).isEqualTo(InboxStyle.VISUAL)
  }

  @Test
  fun `empty custom list does not crash visual chips`() {
    assertThat(InboxChrome.chips(InboxStyle.VISUAL, emptyList())).containsExactly(
      InboxChromeChip.Direct,
      InboxChromeChip.Groups
    )
    assertThat(InboxChrome.chips(InboxStyle.FOLDER_LIST, emptyList())).isEmpty()
  }

  @Test
  fun `launch selection is All chats in folder-list mode even if it is not first`() {
    val laterAll = folder(9, "All chats", FolderType.ALL, 5)
    val earlyUnread = folder(2, "Unread", FolderType.UNREAD, 0)
    assertThat(
      InboxChrome.launchSelectedFolderId(
        InboxStyle.FOLDER_LIST,
        InboxBrowseTab.DIRECT,
        listOf(earlyUnread, laterAll, work),
        lastCustomFolderId = 3
      )
    ).isEqualTo(9L)
    assertThat(InboxChrome.allChatsFolderId(listOf(earlyUnread, work))).isEqualTo(2L)
  }

  @Test
  fun `launch selection keeps the custom folder when the visual tab is the stock list`() {
    assertThat(
      InboxChrome.launchSelectedFolderId(
        InboxStyle.VISUAL,
        InboxBrowseTab.ALL,
        listOf(all, work),
        lastCustomFolderId = 3
      )
    ).isEqualTo(3L)
  }

  @Test
  fun `launch selection is empty on visual DMs and Groups`() {
    assertThat(
      InboxChrome.launchSelectedFolderId(InboxStyle.VISUAL, InboxBrowseTab.DIRECT, listOf(all, work), null)
    ).isNull()
    assertThat(
      InboxChrome.launchSelectedFolderId(InboxStyle.VISUAL, InboxBrowseTab.GROUPS, listOf(all, work), 3)
    ).isNull()
  }

  @Test
  fun `direct and groups chips are selected only in visual mode on that tab`() {
    assertThat(
      InboxChrome.isChipSelected(InboxChromeChip.Direct, InboxStyle.VISUAL, InboxBrowseTab.DIRECT, null, listOf(all))
    ).isTrue()
    assertThat(
      InboxChrome.isChipSelected(InboxChromeChip.Groups, InboxStyle.VISUAL, InboxBrowseTab.GROUPS, null, listOf(all))
    ).isTrue()
    assertThat(
      InboxChrome.isChipSelected(InboxChromeChip.Direct, InboxStyle.VISUAL, InboxBrowseTab.ALL, 3, listOf(all, work))
    ).isFalse()
    assertThat(
      InboxChrome.isChipSelected(InboxChromeChip.Direct, InboxStyle.FOLDER_LIST, InboxBrowseTab.DIRECT, null, listOf(all))
    ).isFalse()
  }

  @Test
  fun `folder chip is selected when its id is the selected folder`() {
    val chip = InboxChromeChip.Folder(3, "Work", FolderType.CUSTOM)
    assertThat(
      InboxChrome.isChipSelected(chip, InboxStyle.VISUAL, InboxBrowseTab.ALL, 3, listOf(all, work))
    ).isTrue()
    assertThat(
      InboxChrome.isChipSelected(chip, InboxStyle.FOLDER_LIST, InboxBrowseTab.ALL, 3, listOf(all, unread, work))
    ).isTrue()
    assertThat(
      InboxChrome.isChipSelected(chip, InboxStyle.VISUAL, InboxBrowseTab.DIRECT, null, listOf(all, work))
    ).isFalse()
  }

  @Test
  fun `folder-list with no selection highlights All chats even if it is not first`() {
    val laterAll = folder(9, "All chats", FolderType.ALL, 5)
    val earlyUnread = folder(2, "Unread", FolderType.UNREAD, 0)
    assertThat(
      InboxChrome.isChipSelected(
        InboxChromeChip.Folder(9, "All chats", FolderType.ALL),
        InboxStyle.FOLDER_LIST,
        InboxBrowseTab.ALL,
        selectedFolderId = null,
        folders = listOf(laterAll, earlyUnread)
      )
    ).isTrue()
    assertThat(
      InboxChrome.isChipSelected(
        InboxChromeChip.Folder(2, "Unread", FolderType.UNREAD),
        InboxStyle.FOLDER_LIST,
        InboxBrowseTab.ALL,
        selectedFolderId = null,
        folders = listOf(laterAll, earlyUnread)
      )
    ).isFalse()
  }
}
