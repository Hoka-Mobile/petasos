/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.chatcapture

import org.signal.core.models.recipients.RecipientId

/**
 * A local snapshot of selected chat messages. Stored only on this phone, never sent or synced.
 *
 * [toString] is redacted so a capture cannot land in a log by accident.
 */
data class ChatCapture(
  val id: Long,
  val threadId: Long,
  val recipientId: RecipientId,
  val chatTitle: String,
  val createdAt: Long,
  val tags: List<String>,
  val messages: List<ChatCaptureMessage>
) {
  override fun toString(): String {
    return "ChatCapture(id=$id, messageCount=${messages.size}, tags=${tags.size})"
  }
}

enum class ChatCaptureReceipt {
  NONE,
  DELIVERED,
  READ;

  companion object {
    fun fromStored(value: Int): ChatCaptureReceipt {
      return entries.getOrElse(value) { NONE }
    }
  }
}

data class ChatCaptureMessage(
  override val id: Long,
  val senderId: RecipientId,
  val senderName: String,
  val isOutgoing: Boolean,
  val body: String,
  override val sentTimestamp: Long,
  val isUpdate: Boolean,
  val reactions: List<ChatCaptureReaction>,
  val images: List<ChatCaptureImage>,
  val quoteAuthorName: String? = null,
  val quoteBody: String? = null,
  val receipt: ChatCaptureReceipt = ChatCaptureReceipt.NONE,
  val forceTime: Boolean = false
) : ChatCaptureRules.Stamp

data class ChatCaptureReaction(
  val emoji: String,
  val authorId: RecipientId,
  val authorName: String
)

data class ChatCaptureImage(
  val id: Long,
  val filePath: String,
  val contentType: String
)

data class ChatCaptureListItem(
  val id: Long,
  val recipientId: RecipientId,
  val chatTitle: String,
  val createdAt: Long,
  val tags: List<String>,
  val messageCount: Int,
  val searchFields: List<String> = emptyList()
) {
  override fun toString(): String {
    return "ChatCaptureListItem(id=$id, messageCount=$messageCount, tags=${tags.size})"
  }
}
