/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import androidx.annotation.WorkerThread
import org.signal.core.database.select
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.requireLong
import org.thoughtcrime.securesms.database.MediaTable
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Tab persistence plus per-card media enrichment for the Groups grid. Thread lists come from
 * [GroupsVisualThreadSource] via [GroupsVisualBrowseLoader]; enrichment runs only for visible cards.
 */
object GroupsVisualBrowseRepository {

  private const val MAX_COVERS = 2
  private const val EXTRA_SNIPPET_SCAN = 3

  fun selectedTab(): InboxBrowseTab = SignalStore.groupsVisualBrowse.inboxTab

  fun setSelectedTab(tab: InboxBrowseTab) {
    SignalStore.groupsVisualBrowse.inboxTab = tab
  }

  fun selectedStyle(): InboxStyle = SignalStore.groupsVisualBrowse.inboxStyle

  fun setSelectedStyle(style: InboxStyle) {
    SignalStore.groupsVisualBrowse.inboxStyle = style
  }

  fun lastCustomFolderId(): Long? =
    SignalStore.groupsVisualBrowse.lastCustomFolderId.takeIf { it > 0L }

  fun setLastCustomFolderId(id: Long?) {
    SignalStore.groupsVisualBrowse.lastCustomFolderId = id ?: 0L
  }

  /** Loads covers and extra message bodies for one card. Returns an empty value when nothing exists. */
  @WorkerThread
  fun enrich(threadId: Long, attention: GroupAttentionKind): CardEnrichment {
    val preview = if (attention != GroupAttentionKind.NONE) loadAttentionPreview(threadId, attention) else null
    return CardEnrichment(
      coverMedia = loadCoverMedia(threadId),
      extraSnippets = loadExtraSnippets(threadId),
      recentPosterIds = loadRecentPosterIds(threadId),
      attentionPreview = preview?.media,
      attentionPreviewText = preview?.text
    )
  }

  @WorkerThread
  private fun loadCoverMedia(threadId: Long): List<CoverMedia> {
    val media = mutableListOf<CoverMedia>()
    SignalDatabase.media.getGalleryMediaForThread(threadId, MediaTable.Sorting.Newest, MAX_COVERS).use { cursor ->
      while (cursor.moveToNext() && media.size < MAX_COVERS) {
        val attachment = MediaTable.MediaRecord.from(cursor).attachment ?: continue
        val uri = attachment.uri ?: continue
        media += CoverMedia(uri = uri, contentType = attachment.contentType)
      }
    }
    return media
  }

  @WorkerThread
  private fun loadExtraSnippets(threadId: Long): List<String> {
    val bodies = mutableListOf<String>()
    SignalDatabase.readableDatabase
      .select(MessageTable.BODY)
      .from(MessageTable.TABLE_NAME)
      .where(
        """
          ${MessageTable.THREAD_ID} = ? AND
          ${MessageTable.STORY_TYPE} = 0 AND
          ${MessageTable.PARENT_STORY_ID} <= 0 AND
          ${MessageTable.SCHEDULED_DATE} = -1 AND
          ${MessageTable.ORIGINAL_MESSAGE_ID} IS NULL
        """.trimIndent(),
        threadId
      )
      .orderBy("${MessageTable.DATE_RECEIVED} DESC")
      .limit(EXTRA_SNIPPET_SCAN)
      .run()
      .use { cursor ->
        while (cursor.moveToNext()) {
          val body = cursor.getString(cursor.getColumnIndexOrThrow(MessageTable.BODY)).orEmpty()
          bodies += body
        }
      }
    return bodies.drop(1).filter { it.isNotBlank() }.take(2)
  }

  @WorkerThread
  private fun loadRecentPosterIds(threadId: Long): List<RecipientId> {
    val ids = linkedSetOf<RecipientId>()
    SignalDatabase.readableDatabase
      .select(MessageTable.FROM_RECIPIENT_ID)
      .from(MessageTable.TABLE_NAME)
      .where(
        """
          ${MessageTable.THREAD_ID} = ? AND
          ${MessageTable.STORY_TYPE} = 0 AND
          ${MessageTable.PARENT_STORY_ID} <= 0 AND
          ${MessageTable.SCHEDULED_DATE} = -1 AND
          ${MessageTable.FROM_RECIPIENT_ID} > 0
        """.trimIndent(),
        threadId
      )
      .orderBy("${MessageTable.DATE_RECEIVED} DESC")
      .limit(40)
      .run()
      .use { cursor ->
        while (cursor.moveToNext() && ids.size < 4) {
          ids += RecipientId.from(cursor.requireLong(MessageTable.FROM_RECIPIENT_ID))
        }
      }
    return ids.toList()
  }

  @WorkerThread
  private fun loadAttentionPreview(threadId: Long, kind: GroupAttentionKind): AttentionPreview? {
    val (where, args) = when (kind) {
      GroupAttentionKind.MENTION ->
        (
          "${MessageTable.THREAD_ID} = ? AND ${MessageTable.READ} = 0 AND ${MessageTable.MENTIONS_SELF} = 1 AND ${MessageTable.STORY_TYPE} = 0 AND ${MessageTable.PARENT_STORY_ID} <= 0 AND ${MessageTable.SCHEDULED_DATE} = -1 AND ${MessageTable.ORIGINAL_MESSAGE_ID} IS NULL"
            to arrayOf<Any>(threadId)
          )
      GroupAttentionKind.REPLY_TO_YOU ->
        (
          "${MessageTable.THREAD_ID} = ? AND ${MessageTable.READ} = 0 AND ${MessageTable.QUOTE_ID} > 0 AND ${MessageTable.QUOTE_AUTHOR} = ? AND ${MessageTable.STORY_TYPE} = 0 AND ${MessageTable.PARENT_STORY_ID} <= 0 AND ${MessageTable.SCHEDULED_DATE} = -1 AND ${MessageTable.ORIGINAL_MESSAGE_ID} IS NULL"
            to arrayOf<Any>(threadId, Recipient.self().id.serialize())
          )
      GroupAttentionKind.NONE -> return null
    }

    return SignalDatabase.readableDatabase
      .select(MessageTable.ID, MessageTable.BODY)
      .from(MessageTable.TABLE_NAME)
      .where(where, *args)
      .orderBy("${MessageTable.DATE_RECEIVED} DESC")
      .limit(1)
      .run()
      .use { cursor ->
        if (!cursor.moveToFirst()) return null
        val messageId = cursor.requireLong(MessageTable.ID)
        val body = cursor.getString(cursor.getColumnIndexOrThrow(MessageTable.BODY))
        AttentionPreview(media = firstAttachment(messageId), text = body?.takeIf { it.isNotBlank() })
      }
  }

  @WorkerThread
  private fun firstAttachment(messageId: Long): CoverMedia? {
    val attachment = SignalDatabase.attachments.getAttachmentsForMessage(messageId).firstOrNull { it.uri != null } ?: return null
    return CoverMedia(uri = attachment.uri!!, contentType = attachment.contentType)
  }

  private data class AttentionPreview(val media: CoverMedia?, val text: String?)
}
