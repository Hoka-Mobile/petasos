/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import android.net.Uri
import org.signal.core.models.database.AttachmentId
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord

/** Top-level inbox browse tabs (single row). */
enum class InboxBrowseTab {
  GROUPS,
  DIRECT,
  ALL,
  QUICK;

  /** The thread set this tab browses, or null for the stock All list and quick lists. */
  val kind: InboxKind?
    get() = when (this) {
      GROUPS -> InboxKind.GROUPS
      DIRECT -> InboxKind.DIRECT
      ALL -> null
      QUICK -> null
    }

  /**
   * ConversationListFragment stays attached on every tab so Groups/DMs long-press can reuse the
   * Molly chat options menu. Binding is suppressed while the overlay is showing.
   */
  val keepsConversationListAttached: Boolean
    get() = true

  /** Groups and DMs draw over the All list host; All uses the list itself. */
  val showsBrowseOverlay: Boolean
    get() = this != ALL
}

/** Which thread set a [GroupsVisualThreadSource] call is about. */
enum class InboxKind {
  GROUPS,
  DIRECT
}

enum class GroupAttentionKind {
  NONE,
  MENTION,
  REPLY_TO_YOU
}

/**
 * Cheap thread row: thread + recipient columns only. No media lookups and no per-thread message scans,
 * so the observer path can re-read loaded rows without touching covers.
 */
data class InboxThreadRow(
  val threadId: Long,
  val recipientId: RecipientId,
  val title: String,
  val snippet: String,
  val snippetSenderId: RecipientId? = null,
  val unreadCount: Int,
  val unreadMentions: Int,
  val forcedUnread: Boolean,
  val date: Long,
  val distributionType: Int,
  /** Position in pin order (0 = first pin), or null when the thread is not pinned. */
  val pinRank: Int?,
  val muted: Boolean,
  val chatColorArgb: Int? = null
)

/** One row of the batched attention query. */
data class AttentionHit(
  val threadId: Long,
  val unreadMentions: Int,
  val hasUnreadReplyToSelf: Boolean
) {
  val kind: GroupAttentionKind
    get() = GroupsVisualBrowseSort.attentionKind(unreadMentions, hasUnreadReplyToSelf)
}

/**
 * Lightweight card model for the Groups cover-card grid. Media enrichment lives separately in
 * [CardEnrichment] so a cover arriving does not rewrite the card list.
 */
data class GroupBrowseCard(
  val threadId: Long,
  val recipientId: RecipientId,
  val title: String,
  val snippet: String = "",
  val snippetSenderId: RecipientId? = null,
  val unreadCount: Int,
  val forcedUnread: Boolean = false,
  val date: Long,
  val distributionType: Int,
  val attention: GroupAttentionKind,
  val pinRank: Int? = null,
  val muted: Boolean = false,
  val chatColorArgb: Int? = null
) {
  val isUnread: Boolean
    get() = GroupCoverLayout.isUnread(unreadCount, forcedUnread)

  val enrichKey: EnrichKey
    get() = EnrichKey(date, attention)
}

/** A media item to draw on a card; [contentType] lets Glide pick a video frame decoder. */
data class CoverMedia(
  val uri: Uri,
  val contentType: String?
)

/** Covers / posters / attention preview for one card. An empty value means "looked, nothing found". */
data class CardEnrichment(
  val coverMedia: List<CoverMedia> = emptyList(),
  val extraSnippets: List<String> = emptyList(),
  val recentPosterIds: List<RecipientId> = emptyList(),
  val attentionPreview: CoverMedia? = null,
  val attentionPreviewText: String? = null
)

data class ExpandedGroupMessage(
  val id: Long,
  val senderId: RecipientId,
  val senderName: String,
  val outgoing: Boolean,
  val isUpdate: Boolean,
  val body: String,
  val dateSent: Long,
  val media: List<ExpandedGroupMedia>,
  val quoteAuthorName: String? = null,
  val quoteBody: String? = null,
  val reactions: List<ExpandedGroupReaction> = emptyList(),
  val chatColor: Int? = null
)

data class ExpandedGroupMedia(
  val attachmentId: AttachmentId,
  val uri: Uri?,
  val contentType: String?,
  val transferState: Int,
  val thumbnailTimeUs: Long = 0,
  val isVideo: Boolean = false,
  val width: Int = 0,
  val height: Int = 0,
  val clipStartTimeMs: Long = 0,
  val clipEndTimeMs: Long = 0
)

data class ExpandedGroupReaction(
  val emoji: String,
  val authorId: RecipientId,
  val authorName: String
)

data class ExpandedGroupMessages(
  val threadId: Long,
  val messages: List<ExpandedGroupMessage> = emptyList(),
  val loading: Boolean = false,
  val loadingOlder: Boolean = false,
  val loadingMediaAttachmentIds: Set<AttachmentId> = emptySet(),
  val hasMore: Boolean = true,
  val error: Boolean = false
)

/** Enrichment is refetched when the latest message, attention kind, or requested media changes. */
data class EnrichKey(
  val date: Long,
  val attention: GroupAttentionKind,
  val includeCoverMedia: Boolean = true
)

/** What the grid reports as on screen right now. */
data class VisibleCard(
  val threadId: Long,
  val key: EnrichKey
)

/**
 * 1:1 row for the Direct Messages tab (avatar + preview).
 */
data class DirectBrowseItem(
  val threadId: Long,
  val recipientId: RecipientId,
  val title: String,
  val snippet: String,
  val unreadCount: Int,
  val date: Long,
  val distributionType: Int,
  val forcedUnread: Boolean = false,
  val pinRank: Int? = null,
  val muted: Boolean = false
) {
  val isUnread: Boolean
    get() = unreadCount > 0 || forcedUnread
}

data class GroupsVisualBrowseState(
  val tab: InboxBrowseTab = InboxBrowseTab.DIRECT,
  val style: InboxStyle = InboxStyle.VISUAL,
  val folders: List<ChatFolderRecord> = emptyList(),
  val selectedFolderId: Long? = null,
  val unreadOnly: Boolean = false,
  val groupCards: List<GroupBrowseCard> = emptyList(),
  val directItems: List<DirectBrowseItem> = emptyList(),
  val lineGroupLayoutEnabled: Boolean = true,
  val expandedGroupMessages: ExpandedGroupMessages? = null,
  val loading: Boolean = false,
  val groupsEndReached: Boolean = false,
  val directEndReached: Boolean = false
)

/**
 * Pure ordering: attention groups first (newest first), then pinned in pin order, then everything else
 * newest first. DMs have no attention section: pinned in pin order, then newest first.
 */
object GroupsVisualBrowseSort {

  private const val SECTION_ATTENTION = 0
  private const val SECTION_PINNED = 1
  private const val SECTION_REST = 2

  fun sort(cards: List<GroupBrowseCard>): List<GroupBrowseCard> {
    return cards.sortedWith(
      compareBy<GroupBrowseCard> { section(it.attention, it.pinRank) }
        .thenBy { if (section(it.attention, it.pinRank) == SECTION_PINNED) it.pinRank!! else 0 }
        .thenByDescending { it.date }
    )
  }

  fun sortDirect(items: List<DirectBrowseItem>): List<DirectBrowseItem> {
    return items.sortedWith(
      compareBy<DirectBrowseItem> { if (it.pinRank != null) SECTION_PINNED else SECTION_REST }
        .thenBy { it.pinRank ?: 0 }
        .thenByDescending { it.date }
    )
  }

  fun sortRows(rows: List<InboxThreadRow>, attention: Map<Long, GroupAttentionKind>): List<InboxThreadRow> {
    return rows.sortedWith(
      compareBy<InboxThreadRow> { section(attention[it.threadId] ?: GroupAttentionKind.NONE, it.pinRank) }
        .thenBy { if (section(attention[it.threadId] ?: GroupAttentionKind.NONE, it.pinRank) == SECTION_PINNED) it.pinRank!! else 0 }
        .thenByDescending { it.date }
    )
  }

  fun attentionKind(unreadMentions: Int, hasUnreadReplyToSelf: Boolean): GroupAttentionKind {
    return when {
      unreadMentions > 0 -> GroupAttentionKind.MENTION
      hasUnreadReplyToSelf -> GroupAttentionKind.REPLY_TO_YOU
      else -> GroupAttentionKind.NONE
    }
  }

  private fun section(attention: GroupAttentionKind, pinRank: Int?): Int {
    return when {
      attention != GroupAttentionKind.NONE -> SECTION_ATTENTION
      pinRank != null -> SECTION_PINNED
      else -> SECTION_REST
    }
  }
}

/**
 * Keeps unchanged instances so Compose can skip rows the observer did not actually change.
 * Returns [old] itself when nothing differs.
 */
object GroupsVisualPatch {
  fun <T : Any> patch(old: List<T>, new: List<T>, id: (T) -> Long): List<T> {
    if (old.isEmpty()) return new
    val previous = old.associateBy(id)
    val merged = new.map { item -> previous[id(item)]?.takeIf { it == item } ?: item }
    return if (merged.size == old.size && merged.indices.all { merged[it] === old[it] }) old else merged
  }
}
