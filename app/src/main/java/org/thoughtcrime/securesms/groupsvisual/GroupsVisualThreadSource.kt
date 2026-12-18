/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import android.content.Context
import android.database.Cursor
import androidx.annotation.WorkerThread
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord
import org.thoughtcrime.securesms.conversationlist.model.ConversationFilter
import org.thoughtcrime.securesms.conversationlist.model.ConversationReader
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.ThreadTable
import org.thoughtcrime.securesms.database.model.ThreadWithRecipient
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Data access for the Groups / Direct tabs. Kept behind an interface so paging, merge and ordering in
 * [GroupsVisualBrowseLoader] can be unit-tested with a fake.
 */
interface GroupsVisualThreadSource {
  /**
   * Every group that needs the user's attention (unread self-mention or unread reply to self), newest
   * first (thread date DESC), in one query. No LIMIT: a huge attention set is returned whole.
   */
  fun attention(): List<AttentionHit>

  /** Every pinned thread of [kind] in pin order, with [InboxThreadRow.pinRank] set. */
  fun pinned(kind: InboxKind, unreadOnly: Boolean): List<InboxThreadRow>

  /**
   * One page of unpinned threads of [kind], newest first, skipping [excluded]. [offset] and [limit] count
   * rows after exclusion, however large [excluded] is.
   */
  fun page(kind: InboxKind, unreadOnly: Boolean, excluded: Set<Long>, offset: Int, limit: Int): List<InboxThreadRow>

  /** Re-reads exactly [ids] (pinned or not). Ids missing from the result are gone or filtered out. */
  fun rows(kind: InboxKind, unreadOnly: Boolean, ids: Collection<Long>): List<InboxThreadRow>
}

/**
 * [GroupsVisualThreadSource] over the public [ThreadTable.getUnarchivedConversationList] plus one raw
 * attention query. Does not modify ThreadTable.
 */
class DatabaseGroupsVisualThreadSource(context: Context) : GroupsVisualThreadSource {

  private val context: Context = context.applicationContext

  companion object {
    private const val GROUPS_FOLDER_ID = 1L
    private const val DIRECT_FOLDER_ID = 2L
    private const val IDS_FOLDER_ID = 3L

    /**
     * One query for the whole attention set. The reply sub-select keeps the exact filters of the old
     * per-thread hasUnreadReplyToSelf; unary + on the low-selectivity story/parent/original columns stops
     * SQLite picking their single-column indexes on un-ANALYZEd databases, so it seeks read = 0 instead
     * (and the partial unread index when stats exist). quote_author is bound as RecipientId.serialize().
     */
    //language=sql
    internal val ATTENTION_SQL: String = """
      WITH reply_threads AS (
        SELECT DISTINCT ${MessageTable.THREAD_ID} AS tid
        FROM ${MessageTable.TABLE_NAME}
        WHERE
          ${MessageTable.READ} = 0 AND
          +${MessageTable.STORY_TYPE} = 0 AND
          +${MessageTable.PARENT_STORY_ID} <= 0 AND
          ${MessageTable.SCHEDULED_DATE} = -1 AND
          +${MessageTable.ORIGINAL_MESSAGE_ID} IS NULL AND
          ${MessageTable.QUOTE_ID} > 0 AND
          ${MessageTable.QUOTE_AUTHOR} = ?
      )
      SELECT
        ${ThreadTable.TABLE_NAME}.${ThreadTable.ID},
        ${ThreadTable.TABLE_NAME}.${ThreadTable.UNREAD_SELF_MENTION_COUNT},
        ${ThreadTable.TABLE_NAME}.${ThreadTable.ID} IN (SELECT tid FROM reply_threads) AS has_reply
      FROM ${ThreadTable.TABLE_NAME}
        INNER JOIN ${RecipientTable.TABLE_NAME} ON ${ThreadTable.TABLE_NAME}.${ThreadTable.RECIPIENT_ID} = ${RecipientTable.TABLE_NAME}.${RecipientTable.ID}
      WHERE
        ${ThreadTable.TABLE_NAME}.${ThreadTable.ACTIVE} = 1 AND
        ${ThreadTable.TABLE_NAME}.${ThreadTable.ARCHIVED} = 0 AND
        ${RecipientTable.TABLE_NAME}.${RecipientTable.TYPE} = ${RecipientTable.RecipientType.GV2.id} AND
        (
          ${ThreadTable.TABLE_NAME}.${ThreadTable.UNREAD_SELF_MENTION_COUNT} > 0 OR
          ${ThreadTable.TABLE_NAME}.${ThreadTable.ID} IN (SELECT tid FROM reply_threads)
        )
      ORDER BY ${ThreadTable.TABLE_NAME}.${ThreadTable.DATE} DESC
    """.trimIndent()
  }

  @WorkerThread
  override fun attention(): List<AttentionHit> {
    val hits = mutableListOf<AttentionHit>()
    SignalDatabase.readableDatabase
      .rawQuery(ATTENTION_SQL, arrayOf(Recipient.self().id.serialize()))
      .use { cursor ->
        while (cursor.moveToNext()) {
          hits += AttentionHit(
            threadId = cursor.getLong(0),
            unreadMentions = cursor.getInt(1),
            hasUnreadReplyToSelf = cursor.getInt(2) != 0
          )
        }
      }
    return hits
  }

  @WorkerThread
  override fun pinned(kind: InboxKind, unreadOnly: Boolean): List<InboxThreadRow> {
    val cursor = SignalDatabase.threads.getUnarchivedConversationList(filter(unreadOnly), true, 0, 0, folder(kind))
    return dropHiddenChats(kind, readRows(cursor, pinned = true))
  }

  @WorkerThread
  override fun page(kind: InboxKind, unreadOnly: Boolean, excluded: Set<Long>, offset: Int, limit: Int): List<InboxThreadRow> {
    // excludedChats goes into SQL as one NOT IN list of at most MAX_IN_LIST ids; any remaining attention
    // ids (only when the attention set is larger than that) are skipped in memory by GroupsVisualInLists.
    return GroupsVisualInLists.pageExcluding(excluded, offset, limit) { sqlExcluded, rawOffset, rawLimit ->
      val folder = folder(kind).copy(excludedChats = sqlExcluded)
      val cursor = SignalDatabase.threads.getUnarchivedConversationList(filter(unreadOnly), false, rawOffset.toLong(), rawLimit.toLong(), folder)
      dropHiddenChats(kind, readRows(cursor, pinned = false))
    }
  }

  @WorkerThread
  override fun rows(kind: InboxKind, unreadOnly: Boolean, ids: Collection<Long>): List<InboxThreadRow> {
    if (ids.isEmpty()) return emptyList()
    val result = mutableListOf<InboxThreadRow>()
    GroupsVisualInLists.chunks(ids).forEach { chunk ->
      // CUSTOM folder with only includedChats: ThreadTable turns this into "thread._id IN (chunk)".
      val folder = ChatFolderRecord(
        id = IDS_FOLDER_ID,
        folderType = ChatFolderRecord.FolderType.CUSTOM,
        includedChats = chunk,
        showGroupChats = false,
        showIndividualChats = false,
        showMutedChats = true
      )
      result += dropHiddenChats(kind, readRows(SignalDatabase.threads.getUnarchivedConversationList(filter(unreadOnly), true, 0, 0, folder), pinned = true))
      result += dropHiddenChats(kind, readRows(SignalDatabase.threads.getUnarchivedConversationList(filter(unreadOnly), false, 0, 0, folder), pinned = false))
    }
    return result
  }

  private fun dropHiddenChats(kind: InboxKind, rows: List<InboxThreadRow>): List<InboxThreadRow> {
    if (rows.isEmpty()) {
      return rows
    }
    val withoutLists = if (kind == InboxKind.GROUPS) {
      val hidden = SignalDatabase.quickSends.quickListRecipientIds()
      if (hidden.isEmpty()) rows else rows.filterNot { it.recipientId in hidden }
    } else {
      rows
    }
    if (kind != InboxKind.DIRECT) {
      return withoutLists
    }
    val selfId = Recipient.self().id
    return withoutLists.filterNot { it.recipientId == selfId }
  }

  private fun filter(unreadOnly: Boolean): ConversationFilter {
    return if (unreadOnly) ConversationFilter.UNREAD else ConversationFilter.OFF
  }

  private fun folder(kind: InboxKind): ChatFolderRecord {
    return when (kind) {
      InboxKind.GROUPS -> ChatFolderRecord(
        id = GROUPS_FOLDER_ID,
        showGroupChats = true,
        showMutedChats = true,
        folderType = ChatFolderRecord.FolderType.GROUP,
        includedChats = listOf(-1L)
      )
      InboxKind.DIRECT -> ChatFolderRecord(
        id = DIRECT_FOLDER_ID,
        showIndividualChats = true,
        showMutedChats = true,
        folderType = ChatFolderRecord.FolderType.INDIVIDUAL,
        includedChats = listOf(-1L)
      )
    }
  }

  /**
   * Reads a thread cursor and resolves recipients in one batch, like ConversationListDataSource#load.
   * Pinned cursors arrive in pin order, so the index is the pin rank.
   */
  @WorkerThread
  private fun readRows(cursor: Cursor, pinned: Boolean): List<InboxThreadRow> {
    val threads = mutableListOf<ThreadWithRecipient>()
    ConversationReader(cursor).use { reader ->
      var record = reader.getNext()
      while (record != null) {
        threads += record
        record = reader.getNext()
      }
    }
    if (threads.isEmpty()) return emptyList()

    AppDependencies.recipientCache.addToCache(threads.map { it.recipient })
    val needsResolve: Set<RecipientId> = threads
      .map { it.recipient }
      .filterNot { it.isGroup }
      .mapTo(HashSet()) { it.id }
    if (needsResolve.isNotEmpty()) {
      Recipient.resolvedList(needsResolve)
    }

    return threads.mapIndexed { index, thread ->
      val recipient = thread.recipient
      InboxThreadRow(
        threadId = thread.threadId,
        recipientId = recipient.id,
        title = recipient.getDisplayName(context),
        snippet = GroupCardPreview.text(context, thread),
        snippetSenderId = thread.individualRecipientId.takeUnless { it.isUnknown },
        unreadCount = thread.unreadCount,
        unreadMentions = thread.unreadSelfMentionsCount,
        forcedUnread = thread.isForcedUnread,
        date = thread.date,
        distributionType = thread.distributionType,
        pinRank = if (pinned) index else null,
        muted = recipient.isMuted,
        chatColorArgb = recipient.chatColors.asSingleColor()
      )
    }
  }
}
