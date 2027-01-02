/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.chatcapture

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.ImageMetadataSanitizer
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.MentionUtil
import org.thoughtcrime.securesms.components.mention.MentionAnnotation
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.conversation.ConversationMessage
import org.thoughtcrime.securesms.database.PetasosChatCaptureTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.database.model.MmsMessageRecord
import org.thoughtcrime.securesms.mms.PartAuthority
import org.thoughtcrime.securesms.chatcapture.ChatCaptureReceipt
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.EncryptedStreamUtils
import java.io.File
import java.io.IOException

/**
 * Saves and loads chat captures. Copies image bytes into encrypted app-private files so the
 * snapshot survives if the original message is deleted. Never writes to the system gallery.
 */
class ChatCaptureRepository(private val context: Context) {

  companion object {
    private val TAG = Log.tag(ChatCaptureRepository::class.java)
    private const val DIR = "chat_captures"
    private val IMAGE_MIGRATION_LOCK = Any()
  }

  suspend fun listCaptures(): List<ChatCaptureListItem> = withContext(Dispatchers.IO) {
    migrateLegacyImages()
    SignalDatabase.petasosChatCaptures.getListItems()
  }

  suspend fun getCapture(id: Long): ChatCapture? = withContext(Dispatchers.IO) {
    migrateLegacyImages()
    SignalDatabase.petasosChatCaptures.getCapture(id)
  }

  suspend fun deleteCapture(id: Long) = withContext(Dispatchers.IO) {
    PetasosCaptureSnapshot.file(context, id).delete()
    migrateLegacyImages()
    val capture = SignalDatabase.petasosChatCaptures.getCapture(id)
    SignalDatabase.petasosChatCaptures.deleteCapture(id)
    capture?.messages?.forEach { message ->
      message.images.forEach { image -> File(image.filePath).delete() }
    }
  }

  suspend fun save(
    threadId: Long,
    recipientId: RecipientId,
    chatTitle: String,
    conversationMessages: List<ConversationMessage>
  ): Long = withContext(Dispatchers.IO) {
    migrateLegacyImages()
    val you = context.getString(R.string.ChatCapture__you)
    File(context.filesDir, DIR).mkdirs()
    val drafts = conversationMessages
      .map { it.messageRecord }
      .filterNot { it.isInMemoryMessageRecord }
      .distinctBy { it.id }
    val names = drafts.mapNotNull { record ->
      when {
        record.isUpdate -> null
        record.isOutgoing -> you
        else -> record.fromRecipient.getDisplayName(context).ifBlank { you }
      }
    }
    val tags = ChatCaptureRules.participantTags(names)
    val createdAt = System.currentTimeMillis()
    val newMessages = drafts.map { record ->
      val outgoing = record.isOutgoing
      val isUpdate = record.isUpdate
      val sender = if (outgoing) Recipient.self() else record.fromRecipient
      val senderName = when {
        isUpdate -> ""
        outgoing -> you
        else -> record.fromRecipient.getDisplayName(context).ifBlank { you }
      }
      PetasosChatCaptureTable.NewMessage(
        senderId = sender.id,
        senderName = senderName,
        isOutgoing = outgoing,
        body = snapshotBody(record),
        sentTimestamp = record.dateSent,
        isUpdate = isUpdate,
        reactions = if (isUpdate) {
          emptyList()
        } else {
          record.reactions.map { reaction ->
            val author = Recipient.resolved(reaction.author)
            val authorName = if (author.isSelf) you else author.getDisplayName(context).ifBlank { you }
            reaction.emoji to (reaction.author to authorName)
          }
        },
        images = if (isUpdate) emptyList() else copyImages(record, createdAt),
        quoteAuthorName = (record as? MmsMessageRecord)?.quote?.let { quote ->
          Recipient.resolved(quote.author).getDisplayName(context).ifBlank { you }
        },
        quoteBody = (record as? MmsMessageRecord)?.quote?.displayText?.let { t -> MentionMarks.mark(MentionUtil.updateBodyAndMentionsWithDisplayNames(context, t, MentionAnnotation.getMentionsFromAnnotations(t))) }?.takeIf { it.isNotBlank() },
        receipt = snapshotReceipt(record, outgoing, isUpdate),
        forceTime = record.isEditMessage || record.expiresIn > 0L || record.pinnedUntil > 0L || record.isStarred
      )
    }

    val captureId = SignalDatabase.petasosChatCaptures.insertCapture(
      threadId = threadId,
      recipientId = recipientId,
      chatTitle = chatTitle,
      createdAt = createdAt,
      tags = tags,
      messages = newMessages
    )
    Log.i(TAG, "Saved capture id=$captureId")
    captureId
  }

  private fun snapshotReceipt(record: MessageRecord, outgoing: Boolean, isUpdate: Boolean): ChatCaptureReceipt {
    if (!outgoing || isUpdate) {
      return ChatCaptureReceipt.NONE
    }
    val read = SignalStore.settings.isReadReceiptsEnabled && record.hasReadReceipt()
    return if (read) ChatCaptureReceipt.READ else ChatCaptureReceipt.DELIVERED
  }

  private fun snapshotBody(record: MessageRecord): String {
    if (!record.isUpdate) {
      if (record.isRemoteDelete) return deletedText(context, record)
      return MentionMarks.mark(MentionUtil.updateBodyWithDisplayNames(context, record, record.body ?: ""))
    }
    return try {
      record.getDisplayBody(context).toString().trim()
    } catch (_: Throwable) {
      Log.w(TAG, "Could not resolve update body for message id=${record.id}")
      ""
    }
  }

  private fun copyImages(record: MessageRecord, createdAt: Long): List<Pair<String, String>> {
    val mms = record as? MmsMessageRecord ?: return emptyList()
    val copied = ArrayList<Pair<String, String>>()
    mms.slideDeck.slides.forEachIndexed { index, slide ->
      if (!slide.hasImage() || slide.hasVideo() || slide.uri == null) {
        return@forEachIndexed
      }
      val type = slide.contentType ?: "image/*"
      val dest = File(context.filesDir, "$DIR/${createdAt}_${record.id}_$index.enc")
      try {
        val original = PartAuthority.getAttachmentStream(context, slide.uri!!).use { it.readBytes() }
        val sanitized = sanitizeCopiedImage(original, type)
        if (sanitized.isNotEmpty()) {
          EncryptedStreamUtils.getOutputStream(context, dest).use { output -> output.write(sanitized) }
          copied += dest.absolutePath to type
        }
      } catch (_: IOException) {
        Log.w(TAG, "Could not copy image for message id=${record.id}")
        dest.delete()
      }
    }
    return copied
  }

  /** Drops EXIF, comments, and the ICC profile from the private copy. Pixels stay. */
  private fun sanitizeCopiedImage(original: ByteArray, type: String): ByteArray {
    return ImageMetadataSanitizer.stripOsIdentifyingMetadata(
      ImageMetadataSanitizer.stripPrivacyMetadata(original, type),
      type
    )
  }

  /**
   * Capture images predate encrypted file storage. Encrypt each file before changing its database
   * path, so an interruption leaves the original copy available for a later retry.
   */
  private fun migrateLegacyImages() = synchronized(IMAGE_MIGRATION_LOCK) {
    val captureDirectory = File(context.filesDir, DIR)
    val canonicalDirectory = captureDirectory.canonicalFile
    val table = SignalDatabase.petasosChatCaptures
    table.getImageFiles().forEach { (imageId, path) ->
      val source = File(path)
      if (source.name.endsWith(".enc")) {
        return@forEach
      }
      if (!source.exists()) {
        return@forEach
      }
      if (source.parentFile?.canonicalFile != canonicalDirectory) {
        throw IOException("Capture image is outside the private capture directory")
      }

      val encrypted = File(source.parentFile, "${source.name}.enc")
      val temporary = File(source.parentFile, "${encrypted.name}.tmp")
      try {
        source.inputStream().use { input ->
          EncryptedStreamUtils.getOutputStream(context, temporary).use { output -> input.copyTo(output) }
        }
        if (encrypted.exists() && !encrypted.delete()) {
          throw IOException("Could not replace migrated capture image")
        }
        if (!temporary.renameTo(encrypted)) {
          throw IOException("Could not finalize migrated capture image")
        }
        if (!table.updateImagePath(imageId, encrypted.absolutePath)) {
          encrypted.delete()
          throw IOException("Could not update migrated capture image reference")
        }
        if (source.exists() && !source.delete()) {
          throw IOException("Could not remove plaintext capture image")
        }
      } finally {
        temporary.delete()
      }
    }

    val referencedPaths = table.getImageFiles().mapTo(HashSet()) { it.second }
    captureDirectory.listFiles().orEmpty()
      .filter { !it.name.endsWith(".enc") && it.absolutePath !in referencedPaths }
      .forEach { legacy ->
        if (legacy.exists() && !legacy.delete()) {
          throw IOException("Could not remove orphaned plaintext capture image")
        }
      }
  }

}
