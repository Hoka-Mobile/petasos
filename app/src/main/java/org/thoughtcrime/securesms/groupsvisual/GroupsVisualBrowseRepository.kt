/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import org.thoughtcrime.securesms.database.model.withReactions
import org.thoughtcrime.securesms.chatcapture.deletedText
import org.thoughtcrime.securesms.chatcapture.MentionMarks
import androidx.annotation.WorkerThread
import org.signal.core.models.database.AttachmentId
import org.signal.core.database.select
import org.signal.core.util.requireLong
import org.thoughtcrime.securesms.database.MentionUtil
import org.thoughtcrime.securesms.components.mention.MentionAnnotation
import org.thoughtcrime.securesms.database.MediaTable
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.withAttachments
import org.thoughtcrime.securesms.attachments.DatabaseAttachment
import org.thoughtcrime.securesms.database.model.MmsMessageRecord
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.jobs.AttachmentDownloadJob
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Tab persistence plus per-card enrichment for the Groups inbox. Thread lists come from
 * [GroupsVisualThreadSource] via [GroupsVisualBrowseLoader]; enrichment runs only for visible cards.
 */
object GroupsVisualBrowseRepository {

  private const val MAX_COVERS = 2
  private const val EXTRA_SNIPPET_SCAN = 3
  private const val VIDEO_THUMBNAIL_TIME_US = 1_000L
  const val GROUP_MESSAGE_PAGE_SIZE = 40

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

  fun isLineGroupLayoutEnabled(): Boolean = SignalStore.groupsVisualBrowse.lineGroupLayoutEnabled

  fun setLineGroupLayoutEnabled(enabled: Boolean) {
    SignalStore.groupsVisualBrowse.lineGroupLayoutEnabled = enabled
  }

  /** Loads covers and extra message bodies for one card. Returns an empty value when nothing exists. */
  @WorkerThread
  fun enrich(threadId: Long, attention: GroupAttentionKind, includeCoverMedia: Boolean = true): CardEnrichment {
    val preview = if (attention != GroupAttentionKind.NONE) loadAttentionPreview(threadId, attention, includeCoverMedia) else null
    return CardEnrichment(
      coverMedia = if (includeCoverMedia) loadCoverMedia(threadId) else emptyList(),
      extraSnippets = loadExtraSnippets(threadId),
      attentionPreview = preview?.media?.takeIf { includeCoverMedia },
      attentionPreviewText = preview?.text
    )
  }

  @WorkerThread
  fun loadGroupMessages(threadId: Long, offset: Int): List<ExpandedGroupMessage> {
    val context = org.thoughtcrime.securesms.dependencies.AppDependencies.application
    val records = MessageTable.mmsReaderFor(
      SignalDatabase.messages.getConversation(
        threadId = threadId,
        offset = offset.toLong(),
        limit = GROUP_MESSAGE_PAGE_SIZE.toLong(),
        dateReceiveOrderBy = "DESC",
        filterCollapsed = true
      )
    ).use { reader ->
      reader.toList()
    }
    val reactions = SignalDatabase.reactions.getReactionsForMessages(records.map { it.id })
    return records.withAttachments().map { record -> record.withReactions(reactions[record.id].orEmpty()).toExpandedGroupMessage(context) }
  }

  @WorkerThread
  fun loadGroupMessage(threadId: Long, messageId: Long): ExpandedGroupMessage? {
    val record = SignalDatabase.messages.getMessageRecord(messageId)
    if (record.threadId != threadId) return null
    val reactions = SignalDatabase.reactions.getReactionsForMessages(listOf(record.id))
    return record.withAttachments().withReactions(reactions[record.id].orEmpty()).toExpandedGroupMessage(org.thoughtcrime.securesms.dependencies.AppDependencies.application)
  }

  private fun MessageRecord.toExpandedGroupMessage(context: android.content.Context): ExpandedGroupMessage {
    val media = if (this is MmsMessageRecord) {
      slideDeck.slides.mapNotNull { slide ->
        if (!slide.hasImage() && !slide.hasVideo()) return@mapNotNull null
        val attachment = slide.asAttachment() as? DatabaseAttachment ?: return@mapNotNull null
        val videoTransform = attachment.transformProperties?.takeIf { !it.skipTransform && it.videoTrim }
        ExpandedGroupMedia(
          attachmentId = attachment.attachmentId,
          uri = attachment.uri,
          contentType = attachment.contentType,
          transferState = attachment.transferState,
          thumbnailTimeUs = if (slide.hasVideo()) {
            videoTransform
              ?.videoTrimStartTimeUs
              ?.takeIf { it > 0L }
              ?: VIDEO_THUMBNAIL_TIME_US
          } else {
            0L
          },
          isVideo = slide.hasVideo(),
          width = attachment.width,
          height = attachment.height,
          clipStartTimeMs = (videoTransform?.videoTrimStartTimeUs ?: 0L) / 1_000,
          clipEndTimeMs = (videoTransform?.videoTrimEndTimeUs ?: 0L) / 1_000
        )
      }
    } else {
      emptyList()
    }

    return ExpandedGroupMessage(
      id = id,
      senderId = fromRecipient.id,
      senderName = fromRecipient.getDisplayName(context),
      outgoing = isOutgoing,
      body = if (isRemoteDelete) deletedText(context, this) else MentionMarks.mark(MentionUtil.updateBodyWithDisplayNames(context, this)).trim(),
      chatColor = if (isOutgoing) toRecipient.chatColors.asSingleColor() else null,
      dateSent = dateSent,
      media = media,
      isUpdate = isUpdate,
      quoteAuthorName = (this as? MmsMessageRecord)?.quote?.let { quote ->
        org.thoughtcrime.securesms.recipients.Recipient.resolved(quote.author).getDisplayName(context)
      },
      quoteBody = (this as? MmsMessageRecord)?.quote?.displayText?.let { t -> MentionMarks.mark(MentionUtil.updateBodyAndMentionsWithDisplayNames(context, t, MentionAnnotation.getMentionsFromAnnotations(t))) }?.takeIf { it.isNotBlank() },
      reactions = reactions.map { reaction ->
        val author = Recipient.resolved(reaction.author)
        ExpandedGroupReaction(
          emoji = reaction.emoji,
          authorId = reaction.author,
          authorName = author.getDisplayName(context)
        )
      }
    )
  }

  @WorkerThread
  fun requestGroupMediaDownload(attachmentId: AttachmentId) {
    val attachment = requireNotNull(SignalDatabase.attachments.getAttachment(attachmentId)) {
      "Preview media attachment no longer exists"
    }
    val jobId = AttachmentDownloadJob.downloadAttachmentIfNeeded(attachment)
    check(jobId != null || attachment.uri != null) {
      "Unable to queue preview media download"
    }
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
      .select(MessageTable.ID, MessageTable.BODY)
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
          bodies += withNames(cursor.requireLong(MessageTable.ID), body)
        }
      }
    return bodies.drop(1).filter { it.isNotBlank() }.take(2)
  }

  @WorkerThread
  private fun loadAttentionPreview(threadId: Long, kind: GroupAttentionKind, includeMedia: Boolean): AttentionPreview? {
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
        AttentionPreview(media = if (includeMedia) firstAttachment(messageId) else null, text = body?.let { withNames(messageId, it) }?.takeIf { it.isNotBlank() })
      }
  }

  private fun withNames(messageId: Long, body: String): String {
    val app = org.thoughtcrime.securesms.dependencies.AppDependencies.application
    val mentions = SignalDatabase.mentions.getMentionsForMessage(messageId)
    return MentionUtil.updateBodyAndMentionsWithDisplayNames(app, body, mentions).body?.toString().orEmpty()
  }

  @WorkerThread
  private fun firstAttachment(messageId: Long): CoverMedia? {
    val attachment = SignalDatabase.attachments.getAttachmentsForMessage(messageId).firstOrNull { it.uri != null } ?: return null
    return CoverMedia(uri = attachment.uri!!, contentType = attachment.contentType)
  }

  private data class AttentionPreview(val media: CoverMedia?, val text: String?)
}
