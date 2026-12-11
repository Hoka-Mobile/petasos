/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord.FolderType

enum class InboxStyle {
  VISUAL,
  FOLDER_LIST;

  companion object {
    const val ORDINAL_VISUAL = 0
    const val ORDINAL_FOLDER_LIST = 1

    fun fromOrdinal(ordinal: Int): InboxStyle {
      return if (ordinal == ORDINAL_FOLDER_LIST) FOLDER_LIST else VISUAL
    }
  }
}

sealed class InboxChromeChip {
  data object Direct : InboxChromeChip()
  data object Groups : InboxChromeChip()
  data class Folder(
    val id: Long,
    val name: String,
    val type: FolderType,
    val unreadCount: Int = 0
  ) : InboxChromeChip()
}

object InboxChrome {

  fun chips(style: InboxStyle, folders: List<ChatFolderRecord>): List<InboxChromeChip> {
    val ordered = folders.sortedBy { it.position }
    return when (style) {
      InboxStyle.VISUAL -> buildList {
        add(InboxChromeChip.Direct)
        add(InboxChromeChip.Groups)
        ordered.filter { it.folderType == FolderType.CUSTOM }.forEach { folder ->
          add(InboxChromeChip.Folder(folder.id, folder.name, folder.folderType))
        }
      }
      InboxStyle.FOLDER_LIST -> ordered.map { folder ->
        InboxChromeChip.Folder(folder.id, folder.name, folder.folderType)
      }
    }
  }

  fun showsBrowseOverlay(style: InboxStyle, tab: InboxBrowseTab): Boolean {
    if (style == InboxStyle.FOLDER_LIST) return false
    return tab == InboxBrowseTab.DIRECT || tab == InboxBrowseTab.GROUPS || tab == InboxBrowseTab.QUICK
  }

  /** Toolbar search uses the stock results list, then Groups/DMs return when search closes. */
  fun showsBrowseOverlay(style: InboxStyle, tab: InboxBrowseTab, searchOpen: Boolean): Boolean {
    if (searchOpen) return false
    return showsBrowseOverlay(style, tab)
  }

  fun tabAfterLaunch(
    style: InboxStyle,
    savedTab: InboxBrowseTab,
    customFolderId: Long?,
    customFolderStillExists: Boolean
  ): InboxBrowseTab {
    if (style == InboxStyle.FOLDER_LIST) return InboxBrowseTab.ALL
    if (customFolderId != null) {
      return if (customFolderStillExists) InboxBrowseTab.ALL else InboxBrowseTab.DIRECT
    }
    return when (savedTab) {
      InboxBrowseTab.GROUPS -> InboxBrowseTab.GROUPS
      InboxBrowseTab.DIRECT -> InboxBrowseTab.DIRECT
      InboxBrowseTab.QUICK -> InboxBrowseTab.QUICK
      InboxBrowseTab.ALL -> InboxBrowseTab.DIRECT
    }
  }

  fun visualTabAfterLeavingFolderList(savedVisualTab: InboxBrowseTab): InboxBrowseTab {
    return when (savedVisualTab) {
      InboxBrowseTab.GROUPS -> InboxBrowseTab.GROUPS
      InboxBrowseTab.QUICK -> InboxBrowseTab.QUICK
      else -> InboxBrowseTab.DIRECT
    }
  }

  fun visualTabIfFolderMissing(selectedFolderId: Long?, remainingCustomIds: Set<Long>): InboxBrowseTab {
    return if (selectedFolderId != null && selectedFolderId in remainingCustomIds) {
      InboxBrowseTab.ALL
    } else {
      InboxBrowseTab.DIRECT
    }
  }

  /** All chats folder id, or the first folder by position if All chats is missing. */
  fun allChatsFolderId(folders: List<ChatFolderRecord>): Long? {
    return folders.firstOrNull { it.folderType == FolderType.ALL }?.id
      ?: folders.sortedBy { it.position }.firstOrNull()?.id
  }

  /** Folder id to highlight after launch. Folder-list uses All chats; visual stock-list uses the saved custom folder. */
  fun launchSelectedFolderId(
    style: InboxStyle,
    tab: InboxBrowseTab,
    folders: List<ChatFolderRecord>,
    lastCustomFolderId: Long?
  ): Long? {
    return when {
      style == InboxStyle.FOLDER_LIST -> allChatsFolderId(folders)
      tab == InboxBrowseTab.ALL -> lastCustomFolderId
      else -> null
    }
  }

  fun isChipSelected(
    chip: InboxChromeChip,
    style: InboxStyle,
    tab: InboxBrowseTab,
    selectedFolderId: Long?,
    folders: List<ChatFolderRecord>
  ): Boolean {
    return when (chip) {
      InboxChromeChip.Direct -> style == InboxStyle.VISUAL && tab == InboxBrowseTab.DIRECT
      InboxChromeChip.Groups -> style == InboxStyle.VISUAL && tab == InboxBrowseTab.GROUPS
      is InboxChromeChip.Folder -> chip.id == selectedFolderIdForChip(style, selectedFolderId, folders)
    }
  }

  private fun selectedFolderIdForChip(
    style: InboxStyle,
    selectedFolderId: Long?,
    folders: List<ChatFolderRecord>
  ): Long? {
    if (style == InboxStyle.FOLDER_LIST && selectedFolderId == null) {
      return allChatsFolderId(folders)
    }
    return selectedFolderId
  }
}

/** Unread / empty / muted facts for a folder chip's badge and long-press menu. */
data class FolderChipMeta(
  val unreadCount: Int = 0,
  val isEmpty: Boolean = false,
  val isMuted: Boolean = false
)
