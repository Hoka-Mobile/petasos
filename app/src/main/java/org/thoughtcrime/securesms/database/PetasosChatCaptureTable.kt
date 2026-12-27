/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import android.content.ContentValues
import android.content.Context
import org.intellij.lang.annotations.Language
import org.signal.core.database.withinTransaction
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.signal.core.util.readToList
import org.signal.core.util.requireBoolean
import org.signal.core.util.requireLong
import org.signal.core.util.requireNonNullString
import org.thoughtcrime.securesms.chatcapture.ChatCapture
import org.thoughtcrime.securesms.chatcapture.ChatCaptureImage
import org.thoughtcrime.securesms.chatcapture.ChatCaptureReceipt
import org.thoughtcrime.securesms.chatcapture.ChatCaptureListItem
import org.thoughtcrime.securesms.chatcapture.ChatCaptureMessage
import org.thoughtcrime.securesms.chatcapture.ChatCaptureReaction
import org.thoughtcrime.securesms.chatcapture.ChatCaptureRules

/**
 * Local chat-capture snapshots. Rows never leave this encrypted database.
 *
 * Privacy: never log a body, tag, sender name, or file path.
 */
class PetasosChatCaptureTable(context: Context, databaseHelper: SignalDatabase) : DatabaseTable(context, databaseHelper) {

  companion object {
    private val TAG = Log.tag(PetasosChatCaptureTable::class.java)

    const val TABLE_NAME = "petasos_chat_capture"
    const val ID = "_id"
    const val THREAD_ID = "thread_id"
    const val RECIPIENT_ID = "recipient_id"
    const val CHAT_TITLE = "chat_title"
    const val CREATED_AT = "created_at"

    const val TAG_TABLE = "petasos_chat_capture_tag"
    const val TAG_ID = "_id"
    const val TAG_CAPTURE_ID = "capture_id"
    const val TAG_NAME = "tag"

    const val MESSAGE_TABLE = "petasos_chat_capture_message"
    const val MESSAGE_ID = "_id"
    const val MESSAGE_CAPTURE_ID = "capture_id"
    const val MESSAGE_SORT = "sort_index"
    const val MESSAGE_SENDER_ID = "sender_id"
    const val MESSAGE_SENDER_NAME = "sender_name"
    const val MESSAGE_OUTGOING = "is_outgoing"
    const val MESSAGE_BODY = "body"
    const val MESSAGE_SENT = "sent_timestamp"
    const val MESSAGE_UPDATE = "is_update"
    const val MESSAGE_RECEIPT = "receipt"
    const val MESSAGE_FORCE_TIME = "force_time"
    const val MESSAGE_QUOTE_AUTHOR = "quote_author"
    const val MESSAGE_QUOTE_BODY = "quote_body"

    const val REACTION_TABLE = "petasos_chat_capture_reaction"
    const val REACTION_ID = "_id"
    const val REACTION_MESSAGE_ID = "message_id"
    const val REACTION_EMOJI = "emoji"
    const val REACTION_AUTHOR_ID = "author_id"
    const val REACTION_AUTHOR_NAME = "author_name"

    const val IMAGE_TABLE = "petasos_chat_capture_image"
    const val IMAGE_ID = "_id"
    const val IMAGE_MESSAGE_ID = "message_id"
    const val IMAGE_PATH = "file_path"
    const val IMAGE_TYPE = "content_type"
    const val IMAGE_SORT = "sort_index"

    @JvmField
    val CONTENT_TABLES: Set<String> = setOf(TABLE_NAME, TAG_TABLE, MESSAGE_TABLE, REACTION_TABLE, IMAGE_TABLE)

    private const val NAME_PREFIX = "petasos_chat_capture"

    @Language("sql")
    val CREATE_TABLES = arrayOf(
      """
        CREATE TABLE IF NOT EXISTS $TABLE_NAME (
          $ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $THREAD_ID INTEGER NOT NULL,
          $RECIPIENT_ID INTEGER NOT NULL,
          $CHAT_TITLE TEXT NOT NULL,
          $CREATED_AT INTEGER NOT NULL
        )
      """.trimIndent(),
      """
        CREATE TABLE IF NOT EXISTS $TAG_TABLE (
          $TAG_ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $TAG_CAPTURE_ID INTEGER NOT NULL REFERENCES $TABLE_NAME($ID) ON DELETE CASCADE,
          $TAG_NAME TEXT NOT NULL
        )
      """.trimIndent(),
      """
        CREATE TABLE IF NOT EXISTS $MESSAGE_TABLE (
          $MESSAGE_ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $MESSAGE_CAPTURE_ID INTEGER NOT NULL REFERENCES $TABLE_NAME($ID) ON DELETE CASCADE,
          $MESSAGE_SORT INTEGER NOT NULL,
          $MESSAGE_SENDER_ID INTEGER NOT NULL,
          $MESSAGE_SENDER_NAME TEXT NOT NULL,
          $MESSAGE_OUTGOING INTEGER NOT NULL,
          $MESSAGE_BODY TEXT NOT NULL,
          $MESSAGE_SENT INTEGER NOT NULL,
          $MESSAGE_UPDATE INTEGER NOT NULL DEFAULT 0,
          $MESSAGE_RECEIPT INTEGER NOT NULL DEFAULT 0,
          $MESSAGE_FORCE_TIME INTEGER NOT NULL DEFAULT 0,
          $MESSAGE_QUOTE_AUTHOR TEXT,
          $MESSAGE_QUOTE_BODY TEXT
        )
      """.trimIndent(),
      """
        CREATE TABLE IF NOT EXISTS $REACTION_TABLE (
          $REACTION_ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $REACTION_MESSAGE_ID INTEGER NOT NULL REFERENCES $MESSAGE_TABLE($MESSAGE_ID) ON DELETE CASCADE,
          $REACTION_EMOJI TEXT NOT NULL,
          $REACTION_AUTHOR_ID INTEGER NOT NULL,
          $REACTION_AUTHOR_NAME TEXT NOT NULL
        )
      """.trimIndent(),
      """
        CREATE TABLE IF NOT EXISTS $IMAGE_TABLE (
          $IMAGE_ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $IMAGE_MESSAGE_ID INTEGER NOT NULL REFERENCES $MESSAGE_TABLE($MESSAGE_ID) ON DELETE CASCADE,
          $IMAGE_PATH TEXT NOT NULL,
          $IMAGE_TYPE TEXT NOT NULL,
          $IMAGE_SORT INTEGER NOT NULL
        )
      """.trimIndent()
    )

    @Language("sql")
    val CREATE_INDEXES = arrayOf(
      "CREATE INDEX IF NOT EXISTS petasos_chat_capture_created_index ON $TABLE_NAME ($CREATED_AT DESC)",
      "CREATE INDEX IF NOT EXISTS petasos_chat_capture_tag_capture_index ON $TAG_TABLE ($TAG_CAPTURE_ID)",
      "CREATE INDEX IF NOT EXISTS petasos_chat_capture_message_capture_index ON $MESSAGE_TABLE ($MESSAGE_CAPTURE_ID, $MESSAGE_SORT)",
      "CREATE INDEX IF NOT EXISTS petasos_chat_capture_reaction_message_index ON $REACTION_TABLE ($REACTION_MESSAGE_ID)",
      "CREATE INDEX IF NOT EXISTS petasos_chat_capture_image_message_index ON $IMAGE_TABLE ($IMAGE_MESSAGE_ID)"
    )

    @JvmStatic
    fun createAll(db: SQLiteDatabase) {
      CREATE_TABLES.forEach { db.execSQL(it) }
      CREATE_INDEXES.forEach { db.execSQL(it) }
    }

    @JvmStatic
    fun isChatCaptureTableName(table: String?): Boolean {
      if (table == null) return false
      return table.startsWith(NAME_PREFIX)
    }

    @JvmStatic
    fun isChatCaptureStatement(sql: String?): Boolean {
      if (sql == null) return false
      return sql.lowercase(java.util.Locale.ROOT).contains(NAME_PREFIX)
    }
  }

  data class NewMessage(
    val senderId: RecipientId,
    val senderName: String,
    val isOutgoing: Boolean,
    val body: String,
    val sentTimestamp: Long,
    val isUpdate: Boolean,
    val reactions: List<Pair<String, Pair<RecipientId, String>>>,
    val images: List<Pair<String, String>>,
    val receipt: ChatCaptureReceipt = ChatCaptureReceipt.NONE,
    val forceTime: Boolean = false,
    val quoteAuthorName: String? = null,
    val quoteBody: String? = null
  )

  fun insertCapture(
    threadId: Long,
    recipientId: RecipientId,
    chatTitle: String,
    createdAt: Long,
    tags: List<String>,
    messages: List<NewMessage>
  ): Long {
    val ordered = ChatCaptureRules.chronological(
      messages.mapIndexed { index, message -> IndexedStamp(index.toLong(), message.sentTimestamp, message) }
    )
    return writableDatabase.withinTransaction { db ->
      val captureId = db.insert(
        TABLE_NAME,
        android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
        ContentValues().apply {
          put(THREAD_ID, threadId)
          put(RECIPIENT_ID, recipientId.toLong())
          put(CHAT_TITLE, chatTitle)
          put(CREATED_AT, createdAt)
        }
      )
      tags.forEach { tag ->
        db.insert(
          TAG_TABLE,
          android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
          ContentValues().apply {
            put(TAG_CAPTURE_ID, captureId)
            put(TAG_NAME, tag)
          }
        )
      }
      ordered.forEachIndexed { sort, stamped ->
        val message = stamped.message
        val messageId = db.insert(
          MESSAGE_TABLE,
          android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
          ContentValues().apply {
            put(MESSAGE_CAPTURE_ID, captureId)
            put(MESSAGE_SORT, sort)
            put(MESSAGE_SENDER_ID, message.senderId.toLong())
            put(MESSAGE_SENDER_NAME, message.senderName)
            put(MESSAGE_OUTGOING, if (message.isOutgoing) 1 else 0)
            put(MESSAGE_BODY, message.body)
            put(MESSAGE_SENT, message.sentTimestamp)
            put(MESSAGE_UPDATE, if (message.isUpdate) 1 else 0)
            put(MESSAGE_RECEIPT, message.receipt.ordinal)
            put(MESSAGE_FORCE_TIME, if (message.forceTime) 1 else 0)
            put(MESSAGE_QUOTE_AUTHOR, message.quoteAuthorName)
            put(MESSAGE_QUOTE_BODY, message.quoteBody)
          }
        )
        message.reactions.forEach { (emoji, author) ->
          db.insert(
            REACTION_TABLE,
            android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
              put(REACTION_MESSAGE_ID, messageId)
              put(REACTION_EMOJI, emoji)
              put(REACTION_AUTHOR_ID, author.first.toLong())
              put(REACTION_AUTHOR_NAME, author.second)
            }
          )
        }
        message.images.forEachIndexed { imageSort, (path, type) ->
          db.insert(
            IMAGE_TABLE,
            android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
              put(IMAGE_MESSAGE_ID, messageId)
              put(IMAGE_PATH, path)
              put(IMAGE_TYPE, type)
              put(IMAGE_SORT, imageSort)
            }
          )
        }
      }
      Log.i(TAG, "Inserted capture id=$captureId messages=${ordered.size}")
      captureId
    }
  }

  fun getListItems(): List<ChatCaptureListItem> {
    val tagsByCapture = readableDatabase.query(TAG_TABLE, arrayOf(TAG_CAPTURE_ID, TAG_NAME), null, null, null, null, "$TAG_ID ASC")
      .use { cursor ->
        val map = LinkedHashMap<Long, MutableList<String>>()
        while (cursor.moveToNext()) {
          map.getOrPut(cursor.requireLong(TAG_CAPTURE_ID)) { mutableListOf() } += cursor.requireNonNullString(TAG_NAME)
        }
        map
      }
    val counts = readableDatabase.query(
      MESSAGE_TABLE,
      arrayOf(MESSAGE_CAPTURE_ID, "COUNT(*) AS c"),
      null,
      null,
      MESSAGE_CAPTURE_ID,
      null,
      null
    ).use { cursor ->
      val map = HashMap<Long, Int>()
      while (cursor.moveToNext()) {
        map[cursor.requireLong(MESSAGE_CAPTURE_ID)] = cursor.getInt(cursor.getColumnIndexOrThrow("c"))
      }
      map
    }
    val messageFieldsByCapture = readableDatabase.query(
      MESSAGE_TABLE,
      arrayOf(MESSAGE_CAPTURE_ID, MESSAGE_SENDER_NAME, MESSAGE_BODY),
      null,
      null,
      null,
      null,
      null
    ).use { cursor ->
      val map = LinkedHashMap<Long, MutableList<String>>()
      while (cursor.moveToNext()) {
        val captureId = cursor.requireLong(MESSAGE_CAPTURE_ID)
        val fields = map.getOrPut(captureId) { mutableListOf() }
        fields += cursor.requireNonNullString(MESSAGE_SENDER_NAME)
        fields += cursor.requireNonNullString(MESSAGE_BODY)
      }
      map
    }
    return readableDatabase.query(TABLE_NAME, null, null, null, null, null, "$CREATED_AT DESC")
      .readToList { cursor ->
        val id = cursor.requireLong(ID)
        val title = cursor.requireNonNullString(CHAT_TITLE)
        val tags = tagsByCapture[id].orEmpty()
        ChatCaptureListItem(
          id = id,
          recipientId = RecipientId.from(cursor.requireLong(RECIPIENT_ID)),
          chatTitle = title,
          createdAt = cursor.requireLong(CREATED_AT),
          tags = tags,
          messageCount = counts[id] ?: 0,
          searchFields = listOf(title) + tags + messageFieldsByCapture[id].orEmpty()
        )
      }
  }

  fun getCapture(captureId: Long): ChatCapture? {
    val header = readableDatabase.query(TABLE_NAME, null, "$ID = ?", arrayOf(captureId.toString()), null, null, null)
      .use { cursor ->
        if (!cursor.moveToFirst()) return null
        Triple(
          cursor.requireLong(THREAD_ID),
          RecipientId.from(cursor.requireLong(RECIPIENT_ID)),
          cursor.requireNonNullString(CHAT_TITLE) to cursor.requireLong(CREATED_AT)
        )
      }
    val tags = readableDatabase.query(TAG_TABLE, arrayOf(TAG_NAME), "$TAG_CAPTURE_ID = ?", arrayOf(captureId.toString()), null, null, "$TAG_ID ASC")
      .readToList { it.requireNonNullString(TAG_NAME) }
    val messages = readableDatabase.query(
      MESSAGE_TABLE,
      null,
      "$MESSAGE_CAPTURE_ID = ?",
      arrayOf(captureId.toString()),
      null,
      null,
      "$MESSAGE_SORT ASC"
    ).readToList { cursor ->
      val messageId = cursor.requireLong(MESSAGE_ID)
      ChatCaptureMessage(
        id = messageId,
        senderId = RecipientId.from(cursor.requireLong(MESSAGE_SENDER_ID)),
        senderName = cursor.requireNonNullString(MESSAGE_SENDER_NAME),
        isOutgoing = cursor.requireBoolean(MESSAGE_OUTGOING),
        body = cursor.requireNonNullString(MESSAGE_BODY),
        sentTimestamp = cursor.requireLong(MESSAGE_SENT),
        isUpdate = cursor.requireBoolean(MESSAGE_UPDATE),
        reactions = loadReactions(messageId),
        images = loadImages(messageId),
        quoteAuthorName = cursor.getString(cursor.getColumnIndexOrThrow(MESSAGE_QUOTE_AUTHOR)),
        quoteBody = cursor.getString(cursor.getColumnIndexOrThrow(MESSAGE_QUOTE_BODY)),
        receipt = ChatCaptureReceipt.fromStored(cursor.getInt(cursor.getColumnIndexOrThrow(MESSAGE_RECEIPT))),
        forceTime = cursor.requireBoolean(MESSAGE_FORCE_TIME)
      )
    }
    return ChatCapture(
      id = captureId,
      threadId = header.first,
      recipientId = header.second,
      chatTitle = header.third.first,
      createdAt = header.third.second,
      tags = tags,
      messages = messages
    )
  }

  fun deleteCapture(captureId: Long) {
    writableDatabase.delete(TABLE_NAME, "$ID = ?", arrayOf(captureId.toString()))
    Log.i(TAG, "Deleted capture id=$captureId")
  }

  fun getImageFiles(): List<Pair<Long, String>> {
    return readableDatabase.query(IMAGE_TABLE, arrayOf(IMAGE_ID, IMAGE_PATH), null, null, null, null, null)
      .readToList { cursor ->
        cursor.requireLong(IMAGE_ID) to cursor.requireNonNullString(IMAGE_PATH)
      }
  }

  fun updateImagePath(imageId: Long, filePath: String): Boolean {
    val values = ContentValues().apply {
      put(IMAGE_PATH, filePath)
    }
    return writableDatabase.update(IMAGE_TABLE, values, "$IMAGE_ID = ?", arrayOf(imageId.toString())) == 1
  }

  private fun loadReactions(messageId: Long): List<ChatCaptureReaction> {
    return readableDatabase.query(
      REACTION_TABLE,
      null,
      "$REACTION_MESSAGE_ID = ?",
      arrayOf(messageId.toString()),
      null,
      null,
      "$REACTION_ID ASC"
    ).readToList { cursor ->
      ChatCaptureReaction(
        emoji = cursor.requireNonNullString(REACTION_EMOJI),
        authorId = RecipientId.from(cursor.requireLong(REACTION_AUTHOR_ID)),
        authorName = cursor.requireNonNullString(REACTION_AUTHOR_NAME)
      )
    }
  }

  private fun loadImages(messageId: Long): List<ChatCaptureImage> {
    return readableDatabase.query(
      IMAGE_TABLE,
      null,
      "$IMAGE_MESSAGE_ID = ?",
      arrayOf(messageId.toString()),
      null,
      null,
      "$IMAGE_SORT ASC"
    ).readToList { cursor ->
      ChatCaptureImage(
        id = cursor.requireLong(IMAGE_ID),
        filePath = cursor.requireNonNullString(IMAGE_PATH),
        contentType = cursor.requireNonNullString(IMAGE_TYPE)
      )
    }
  }

  private data class IndexedStamp(
    override val id: Long,
    override val sentTimestamp: Long,
    val message: NewMessage
  ) : ChatCaptureRules.Stamp
}
