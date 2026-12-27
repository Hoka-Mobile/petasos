/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.keyvalue

import org.signal.storage.keyvalue.KeyValueStore
import org.signal.storage.keyvalue.SignalStoreValues
import org.signal.storage.keyvalue.booleanValue
import org.signal.storage.keyvalue.integerValue
import org.signal.storage.keyvalue.longValue
import org.thoughtcrime.securesms.groupsvisual.InboxBrowseTab
import org.thoughtcrime.securesms.groupsvisual.InboxStyle

/**
 * Persists the inbox browse tab selection (Groups / Direct / All).
 */
class GroupsVisualBrowseValues(store: KeyValueStore) : SignalStoreValues(store) {
  companion object {
    private const val INBOX_TAB = "groups_visual.inbox_tab"
    private const val INBOX_STYLE = "groups_visual.inbox_style"
    private const val LAST_CUSTOM_FOLDER = "groups_visual.last_custom_folder_id"
    private const val LINE_GROUP_LAYOUT = "groups_visual.line_group_layout"

    const val TAB_GROUPS = 0
    const val TAB_DIRECT = 1
    const val TAB_ALL = 2
    const val TAB_QUICK = 3
  }

  public override fun onFirstEverAppLaunch() = Unit

  override val keysToIncludeInBackup: List<String>
    get() = emptyList()

  /** Persisted [InboxBrowseTab] via [TAB_GROUPS]/[TAB_DIRECT]/[TAB_ALL]. */
  var inboxTabOrdinal: Int by integerValue(INBOX_TAB, TAB_DIRECT)

  var inboxStyleOrdinal: Int by integerValue(INBOX_STYLE, InboxStyle.ORDINAL_VISUAL)

  var inboxStyle: InboxStyle
    get() = InboxStyle.fromOrdinal(inboxStyleOrdinal)
    set(value) {
      inboxStyleOrdinal = when (value) {
        InboxStyle.VISUAL -> InboxStyle.ORDINAL_VISUAL
        InboxStyle.FOLDER_LIST -> InboxStyle.ORDINAL_FOLDER_LIST
      }
    }

  /** `0` means none. */
  var lastCustomFolderId: Long by longValue(LAST_CUSTOM_FOLDER, 0L)

  var lineGroupLayoutEnabled: Boolean by booleanValue(LINE_GROUP_LAYOUT, false)

  var inboxTab: InboxBrowseTab
    get() = when (inboxTabOrdinal) {
      TAB_GROUPS -> InboxBrowseTab.GROUPS
      TAB_DIRECT -> InboxBrowseTab.DIRECT
      TAB_QUICK -> InboxBrowseTab.QUICK
      else -> InboxBrowseTab.ALL
    }
    set(value) {
      inboxTabOrdinal = when (value) {
        InboxBrowseTab.GROUPS -> TAB_GROUPS
        InboxBrowseTab.DIRECT -> TAB_DIRECT
        InboxBrowseTab.QUICK -> TAB_QUICK
        InboxBrowseTab.ALL -> TAB_ALL
      }
    }
}
