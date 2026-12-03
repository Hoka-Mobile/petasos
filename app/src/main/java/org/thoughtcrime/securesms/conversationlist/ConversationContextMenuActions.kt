/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversationlist

import android.content.res.Resources
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.VisibleForTesting
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.components.menu.ActionItem

/**
 * Builds the Molly-style conversation long-press menu used by All / Groups / DMs.
 */
object ConversationContextMenuActions {

  /** Slightly darker than default menu rows so Open Incognito reads as charcoal, not brand accent. */
  @ColorRes
  val INCOGNITO_TINT: Int = R.color.conversation_incognito_menu_tint

  @DrawableRes
  val INCOGNITO_ICON: Int = R.drawable.symbol_incognito_24

  data class Snapshot(
    val archived: Boolean,
    val read: Boolean,
    val pinned: Boolean,
    val muted: Boolean,
    val canAddToFolder: Boolean,
    val canRemoveFromFolder: Boolean,
    val isActiveGroup: Boolean,
    val incognitoEnabled: Boolean,
    val allowSelect: Boolean = true
  )

  interface Callbacks {
    fun onMarkUnread()
    fun onMarkRead()
    fun onPin()
    fun onUnpin()
    fun onMute()
    fun onUnmute()
    fun onOpenIncognito()
    fun onSelect()
    fun onAddToFolder()
    fun onRemoveFromFolder()
    fun onArchive()
    fun onUnarchive()
    fun onDelete()
  }

  @VisibleForTesting
  fun buildItems(
    resources: Resources,
    snapshot: Snapshot,
    fromSearch: Boolean,
    callbacks: Callbacks
  ): List<ActionItem> {
    val items = ArrayList<ActionItem>()

    if (!snapshot.archived) {
      if (snapshot.read) {
        items.add(
          ActionItem(
            R.drawable.symbol_chat_badge_24,
            resources.getQuantityString(R.plurals.ConversationListFragment_unread_plural, 1)
          ) { callbacks.onMarkUnread() }
        )
      } else {
        items.add(
          ActionItem(
            org.signal.core.ui.R.drawable.symbol_chat_24,
            resources.getQuantityString(R.plurals.ConversationListFragment_read_plural, 1)
          ) { callbacks.onMarkRead() }
        )
      }

      if (snapshot.pinned) {
        items.add(
          ActionItem(
            R.drawable.symbol_pin_slash_24,
            resources.getString(R.string.ConversationListFragment_unpin)
          ) { callbacks.onUnpin() }
        )
      } else {
        items.add(
          ActionItem(
            R.drawable.symbol_pin_24,
            resources.getString(R.string.ConversationListFragment_pin)
          ) { callbacks.onPin() }
        )
      }

      if (snapshot.muted) {
        items.add(
          ActionItem(
            R.drawable.symbol_bell_24,
            resources.getString(R.string.ConversationListFragment_unmute)
          ) { callbacks.onUnmute() }
        )
      } else {
        items.add(
          ActionItem(
            R.drawable.symbol_bell_slash_24,
            resources.getString(R.string.ConversationListFragment_mute)
          ) { callbacks.onMute() }
        )
      }

      if (snapshot.incognitoEnabled) {
        items.add(
          ActionItem(
            INCOGNITO_ICON,
            resources.getString(R.string.ConversationListFragment_open_incognito),
            INCOGNITO_TINT
          ) { callbacks.onOpenIncognito() }
        )
      }
    }

    if (!fromSearch && snapshot.allowSelect) {
      items.add(
        ActionItem(
          org.signal.core.ui.R.drawable.symbol_check_circle_24,
          resources.getString(R.string.ConversationListFragment_select)
        ) { callbacks.onSelect() }
      )
    }

    if (snapshot.archived) {
      items.add(
        ActionItem(
          R.drawable.symbol_archive_up_24,
          resources.getString(R.string.ConversationListFragment_unarchive)
        ) { callbacks.onUnarchive() }
      )
    } else {
      if (!fromSearch) {
        if (snapshot.canAddToFolder) {
          items.add(
            ActionItem(
              R.drawable.symbol_folder_add,
              resources.getString(R.string.ConversationListFragment_add_to_folder)
            ) { callbacks.onAddToFolder() }
          )
        } else if (snapshot.canRemoveFromFolder) {
          items.add(
            ActionItem(
              R.drawable.symbol_folder_minus,
              resources.getString(R.string.ConversationListFragment_remove_from_folder)
            ) { callbacks.onRemoveFromFolder() }
          )
        }
      }
      items.add(
        ActionItem(
          R.drawable.symbol_archive_24,
          resources.getString(R.string.ConversationListFragment_archive)
        ) { callbacks.onArchive() }
      )
    }

    items.add(
      ActionItem(
        org.signal.core.ui.R.drawable.symbol_trash_24,
        resources.getString(R.string.ConversationListFragment_delete)
      ) { callbacks.onDelete() }
    )

    return items
  }
}
