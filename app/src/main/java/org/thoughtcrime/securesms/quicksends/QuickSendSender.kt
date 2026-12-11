/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import android.content.Context
import android.net.Uri
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.QuickSendTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.database.model.MmsMessageRecord
import org.thoughtcrime.securesms.database.model.databaseprotos.BodyRangeList
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.mms.ImageSlide
import org.thoughtcrime.securesms.mms.OutgoingMessage
import org.thoughtcrime.securesms.mms.SlideDeck
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.sms.MessageSender
import org.thoughtcrime.securesms.util.MediaUtil
import java.util.concurrent.TimeUnit

/**
 * Copies one outgoing message, or one saved template, into each selected chat.
 * [skipSafetyNumberPrompt] is only for a quick-send the user already confirmed.
 */
internal object QuickSendSender {

  private val TAG = Log.tag(QuickSendSender::class.java)
  private const val MAX_IMAGE_BYTES = 32 * 1024 * 1024

  data class Payload(val body: String, val bodyRanges: BodyRangeList?, val media: List<QuickSendTable.MediaPart>)

  fun payloadFromMessage(context: Context, record: MessageRecord): Payload {
    val media = if (record is MmsMessageRecord) {
      imageParts(context, record)
    } else {
      emptyList()
    }
    return Payload(record.body ?: "", record.messageRanges, media)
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

  fun encodeRanges(ranges: BodyRangeList?): ByteArray? {
    if (ranges == null || ranges.ranges.isEmpty()) {
      return null
    }
    return BodyRangeList.ADAPTER.encode(ranges)
  }

  /**
   * @return how many chats accepted the insert
   */
  fun send(context: Context, payload: Payload, chatIds: Collection<RecipientId>, skipSafetyNumberPrompt: Boolean): Int {
    val chats = chatIds.map { Recipient.resolved(it) }.filter { isListChat(it) }.distinctBy { it.id }
    if (chats.isEmpty()) {
      return 0
    }
    if (payload.body.isBlank() && payload.media.isEmpty()) {
      return 0
    }
    if (skipSafetyNumberPrompt) {
      QuickSendIdentityApproval.approve(chats.map { it.id })
    }
    var sent = 0
    for (recipient in chats) {
      try {
        val expiresIn = TimeUnit.SECONDS.toMillis(recipient.expiresInSeconds.toLong())
        val threadId = SignalDatabase.threads.getOrCreateThreadIdFor(recipient)
        val message = outgoing(context, recipient, payload, expiresIn)
        MessageSender.send(context, message, threadId, MessageSender.SendType.SIGNAL, null, null)
        sent += 1
      } catch (e: Exception) {
        Log.w(TAG, "Quick send failed for ${recipient.id}", e)
      }
    }
    return sent
  }

  private fun outgoing(context: Context, recipient: Recipient, payload: Payload, expiresIn: Long): OutgoingMessage {
    if (payload.media.isEmpty()) {
      return OutgoingMessage.text(
        threadRecipient = recipient,
        body = payload.body,
        expiresIn = expiresIn,
        bodyRanges = payload.bodyRanges
      )
    }
    val deck = SlideDeck()
    payload.media.forEach { part ->
      val type = part.contentType.ifBlank { MediaUtil.IMAGE_JPEG }
      val uri = AppDependencies.blobs
        .forData(part.bytes)
        .withMimeType(type)
        .createForSingleSessionInMemory()
      deck.addSlide(ImageSlide(context, uri, type, part.bytes.size.toLong(), 0, 0, false, null, null))
    }
    return OutgoingMessage(
      recipient = recipient,
      slideDeck = deck,
      body = payload.body,
      timestamp = System.currentTimeMillis(),
      expiresIn = expiresIn,
      isSecure = true,
      bodyRanges = payload.bodyRanges
    )
  }

  private fun imageParts(context: Context, record: MmsMessageRecord): List<QuickSendTable.MediaPart> {
    val parts = mutableListOf<QuickSendTable.MediaPart>()
    for (slide in record.slideDeck.slides) {
      if (!slide.hasImage()) {
        continue
      }
      val uri: Uri = slide.uri ?: continue
      val bytes = readBytes(context, uri) ?: continue
      val type = slide.contentType?.takeIf { it.isNotBlank() } ?: MediaUtil.IMAGE_JPEG
      parts += QuickSendTable.MediaPart(type, bytes)
    }
    return parts
  }

  private fun readBytes(context: Context, uri: Uri): ByteArray? {
    return try {
      context.contentResolver.openInputStream(uri)?.use { input ->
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
