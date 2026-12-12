/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import android.content.Context
import android.net.Uri
import org.signal.core.models.media.Media
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.attachments.DatabaseAttachment
import org.thoughtcrime.securesms.contacts.paged.ContactSearchKey
import org.thoughtcrime.securesms.database.QuickSendTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.withAttachments
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.database.model.MmsMessageRecord
import org.thoughtcrime.securesms.database.model.StoryType
import org.thoughtcrime.securesms.database.model.databaseprotos.BodyRangeList
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.mms.OutgoingMessage
import org.thoughtcrime.securesms.mms.PartAuthority
import org.thoughtcrime.securesms.mms.Slide
import org.thoughtcrime.securesms.mms.SlideDeck
import org.thoughtcrime.securesms.mms.SlideFactory
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.sharing.MultiShareArgs
import org.thoughtcrime.securesms.sharing.MultiShareSender
import org.thoughtcrime.securesms.sms.MessageSender
import org.thoughtcrime.securesms.util.MediaUtil

/**
 * Delivers one text-and-images message to every chat on a quick list.
 *
 * The network copy uses [MultiShareSender], the same engine as forwarding a message:
 * each destination gets one Signal message whose body and slides come from the original
 * attachment URIs. The quick-list chat itself only stores a local copy.
 * [skipSafetyNumberPrompt] is only for a quick-send the user already confirmed.
 */
internal object QuickSendSender {

  private val TAG = Log.tag(QuickSendSender::class.java)
  private const val MAX_IMAGE_BYTES = 32 * 1024 * 1024

  data class Payload(
    val body: String,
    val bodyRanges: BodyRangeList?,
    val media: List<QuickSendTable.MediaPart>,
    val shareMedia: List<Media> = emptyList()
  ) {
    fun hasAnything(): Boolean {
      return body.isNotBlank() || media.isNotEmpty() || shareMedia.isNotEmpty()
    }
  }

  fun payloadFromMessage(context: Context, record: MessageRecord): Payload {
    // getMessageRecord leaves the slide deck empty. Images live in the attachment table.
    val loaded = record.withAttachments()
    val slides = (loaded as? MmsMessageRecord)?.slideDeck?.slides.orEmpty()
    val shareMedia = slides.mapNotNull { mediaFromSlide(it) }
    val media = slides.mapNotNull { partFromSlide(context, it) }
    val caption = slides.firstNotNullOfOrNull { slide ->
      slide.caption.orElse(null)?.takeIf { it.isNotBlank() }
    }
    val body = loaded.body?.takeIf { it.isNotBlank() } ?: caption.orEmpty()
    return Payload(body, loaded.messageRanges, media, shareMedia)
  }

  fun payloadFromTemplate(body: String, bodyRanges: ByteArray?, media: List<QuickSendTable.MediaPart>): Payload {
    val ranges = bodyRanges?.let { encoded ->
      try {
        BodyRangeList.ADAPTER.decode(encoded)
      } catch (e: Exception) {
        Log.w(TAG, "Could not read saved formatting", e)
        null
      }
    }
    return Payload(body, ranges, media)
  }

  fun payloadFromCompose(
    context: Context,
    body: String,
    ranges: BodyRangeList?,
    deck: SlideDeck?,
    preUploads: List<MessageSender.PreUploadResult> = emptyList()
  ): Payload {
    val shareMedia = mutableListOf<Media>()
    val stored = mutableListOf<QuickSendTable.MediaPart>()
    deck?.slides?.forEach { slide ->
      val shared = mediaFromSlide(slide)
      if (shared != null) {
        shareMedia += shared
      } else {
        partFromSlide(context, slide)?.let { stored += it }
      }
    }
    preUploads.forEach { upload ->
      val media = upload.media
      val type = media.contentType
      if (type != null && isVisualType(type)) {
        shareMedia += media
      }
    }
    return Payload(body, ranges, stored, shareMedia)
  }

  /**
   * Writes the same text and images into a chat without sending them on the network.
   * @return the local message id
   */
  fun keepLocal(context: Context, recipient: Recipient, threadId: Long, payload: Payload): Long {
    val message = localCopy(context, recipient, payload)
    val messageId = SignalDatabase.messages.insertMessageOutbox(message, threadId, false, null).messageId
    SignalDatabase.messages.markAsSent(messageId)
    SignalDatabase.threads.update(threadId, false)
    return messageId
  }

  /**
   * Writes the same text and images into the quick-list chat without sending them on the network.
   */
  fun keepInListChat(context: Context, recipient: Recipient, threadId: Long, payload: Payload) {
    keepLocal(context, recipient, threadId, payload)
    SignalDatabase.threads.archiveConversation(threadId)
  }

  fun encodeRanges(ranges: BodyRangeList?): ByteArray? {
    if (ranges == null || ranges.ranges.isEmpty()) {
      return null
    }
    return BodyRangeList.ADAPTER.encode(ranges)
  }

  /**
   * @return how many chats were handed to the forward send
   */
  fun send(context: Context, payload: Payload, chatIds: Collection<RecipientId>, skipSafetyNumberPrompt: Boolean): Int {
    val chats = chatIds.map { Recipient.resolved(it) }.filter { isListChat(it) }.distinctBy { it.id }
    if (chats.isEmpty()) {
      return 0
    }
    val shareMedia = resolvedShareMedia(context, payload)
    if (payload.body.isBlank() && shareMedia.isEmpty()) {
      return 0
    }
    if (skipSafetyNumberPrompt) {
      QuickSendIdentityApproval.approve(chats.map { it.id })
    }
    val keys = chats.map { ContactSearchKey.RecipientSearchKey(it.id, false) }.toSet()
    val args = MultiShareArgs.Builder(keys)
      .withDraftText(payload.body)
      .withBodyRanges(payload.bodyRanges)
      .withMedia(shareMedia)
      .build()
    val result = MultiShareSender.sendSync(args)
    if (result.containsFailures()) {
      Log.w(TAG, "Quick list send did not reach every chat")
    }
    return chats.size
  }

  private fun localCopy(context: Context, recipient: Recipient, payload: Payload): OutgoingMessage {
    val shareMedia = resolvedShareMedia(context, payload)
    if (shareMedia.isEmpty()) {
      return OutgoingMessage.text(
        threadRecipient = recipient,
        body = payload.body,
        expiresIn = 0L,
        sentTimeMillis = System.currentTimeMillis(),
        bodyRanges = payload.bodyRanges
      )
    }
    val deck = SlideDeck()
    shareMedia.forEach { media ->
      val type = media.contentType
      val uri = media.uri
      if (type != null) {
        val slide = SlideFactory.getSlide(context, type, uri, media.width, media.height, media.transformProperties)
        if (slide != null) {
          deck.addSlide(slide)
        }
      }
    }
    return OutgoingMessage(
      recipient,
      deck,
      payload.body,
      System.currentTimeMillis(),
      0L,
      1,
      false,
      StoryType.NONE,
      emptyList(),
      emptyList(),
      true,
      payload.bodyRanges,
      emptyList()
    )
  }

  private fun resolvedShareMedia(context: Context, payload: Payload): List<Media> {
    if (payload.shareMedia.isNotEmpty()) {
      return payload.shareMedia
    }
    return payload.media.mapNotNull { part -> mediaFromStored(context, part) }
  }

  private fun mediaFromStored(context: Context, part: QuickSendTable.MediaPart): Media? {
    if (part.bytes.size > MAX_IMAGE_BYTES) {
      return null
    }
    val type = part.contentType.ifBlank { MediaUtil.IMAGE_JPEG }
    val uri = AppDependencies.blobs
      .forData(part.bytes.copyOf())
      .withMimeType(type)
      .createForSingleSessionOnDisk(context)
    return Media(
      uri = uri,
      contentType = type,
      date = System.currentTimeMillis(),
      width = 0,
      height = 0,
      size = part.bytes.size.toLong(),
      duration = 0,
      isBorderless = false,
      isVideoGif = MediaUtil.isGif(type),
      bucketId = null,
      caption = null,
      transformProperties = null,
      fileName = null
    )
  }

  private fun mediaFromSlide(slide: Slide): Media? {
    if (!isVisual(slide)) {
      return null
    }
    val attachment = slide.asAttachment()
    val uri = attachment.uri ?: return null
    val type = attachment.contentType ?: slide.contentType ?: return null
    return Media(
      uri = uri,
      contentType = type,
      date = System.currentTimeMillis(),
      width = attachment.width,
      height = attachment.height,
      size = attachment.size,
      duration = 0,
      isBorderless = attachment.borderless,
      isVideoGif = attachment.videoGif,
      bucketId = null,
      caption = attachment.caption,
      transformProperties = attachment.transformProperties,
      fileName = attachment.fileName
    )
  }

  private fun partFromSlide(context: Context, slide: Slide): QuickSendTable.MediaPart? {
    if (!isVisual(slide)) {
      return null
    }
    val type = slide.contentType?.takeIf { it.isNotBlank() } ?: MediaUtil.IMAGE_JPEG
    val bytes = readSlide(context, slide) ?: return null
    return QuickSendTable.MediaPart(type, bytes)
  }

  private fun isVisual(slide: Slide): Boolean {
    val type = slide.contentType
    return slide.hasImage() || slide.hasVideo() || (type != null && isVisualType(type))
  }

  private fun isVisualType(type: String): Boolean {
    return MediaUtil.isImageType(type) || MediaUtil.isGif(type) || MediaUtil.isVideoType(type)
  }

  private fun readSlide(context: Context, slide: Slide): ByteArray? {
    val attachment = slide.asAttachment()
    if (attachment is DatabaseAttachment) {
      readAttachment(attachment.attachmentId)?.let { return it }
    }
    val uri = slide.uri ?: return null
    return readBytes(context, uri)
  }

  private fun readAttachment(attachmentId: org.signal.core.models.database.AttachmentId): ByteArray? {
    return try {
      SignalDatabase.attachments.getAttachmentStream(attachmentId, 0).use { input ->
        val bytes = input.readBytes()
        if (bytes.size > MAX_IMAGE_BYTES) null else bytes
      }
    } catch (e: Exception) {
      Log.w(TAG, "Could not read an attachment", e)
      null
    }
  }

  private fun readBytes(context: Context, uri: Uri): ByteArray? {
    return try {
      val stream = if (PartAuthority.isLocalUri(uri)) {
        PartAuthority.getAttachmentStream(context, uri)
      } else {
        context.contentResolver.openInputStream(uri)
      }
      stream?.use { input ->
        val bytes = input.readBytes()
        if (bytes.size > MAX_IMAGE_BYTES) null else bytes
      }
    } catch (e: Exception) {
      Log.w(TAG, "Could not copy a message image", e)
      null
    }
  }

  internal fun isListChat(recipient: Recipient): Boolean {
    if (recipient.isPushGroup) {
      return true
    }
    if (recipient.isGroup || recipient.isDistributionList) {
      return false
    }
    return recipient.isIndividual
  }
}
