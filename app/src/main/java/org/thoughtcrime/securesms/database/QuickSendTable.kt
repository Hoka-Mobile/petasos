/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import android.content.ContentValues
import org.intellij.lang.annotations.Language
import org.signal.core.database.withinTransaction
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.groups.GroupId
import org.thoughtcrime.securesms.recipients.Recipient
import java.security.SecureRandom

/**
 * PETASOS: quick-send lists and saved message templates. Rows stay in the encrypted database.
 * Do not log list names, message text, or image bytes.
 */
class QuickSendTable(context: android.content.Context, databaseHelper: SignalDatabase) : DatabaseTable(context, databaseHelper) {

  data class ListSummary(val id: Long, val name: String, val chatCount: Int)

  data class MediaPart(val contentType: String, val bytes: ByteArray)

  data class TemplateSummary(val id: Long, val body: String, val imageCount: Int, val updatedAt: Long)

  data class Template(
    val id: Long,
    val body: String,
    val bodyRanges: ByteArray?,
    val media: List<MediaPart>,
    val updatedAt: Long
  )

  companion object {
    const val LIST_TABLE = "quick_send_list"
    const val MEMBER_TABLE = "quick_send_member"
    const val CHAT_TABLE = "quick_send_chat"
    const val TEMPLATE_TABLE = "my_message"
    const val MEDIA_TABLE = "my_message_media"
    const val ID = "_id"
    const val NAME = "name"
    const val CREATED_AT = "created_at"
    const val LIST_ID = "list_id"
    const val RECIPIENT_ID = "recipient_id"
    const val BODY = "body"
    const val BODY_RANGES = "body_ranges"
    const val IMAGE = "image"
    const val UPDATED_AT = "updated_at"
    const val MEDIA_TEMPLATE_ID = "template_id"
    const val MEDIA_SORT = "sort_index"
    const val MEDIA_TYPE = "content_type"
    const val MEDIA_BYTES = "bytes"

    @Language("sql")
    val CREATE_TABLES = arrayOf(
      """
        CREATE TABLE IF NOT EXISTS $LIST_TABLE (
          $ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $NAME TEXT NOT NULL,
          $CREATED_AT INTEGER NOT NULL
        )
      """,
      """
        CREATE TABLE IF NOT EXISTS $MEMBER_TABLE (
          $LIST_ID INTEGER NOT NULL REFERENCES $LIST_TABLE ($ID) ON DELETE CASCADE,
          $RECIPIENT_ID INTEGER NOT NULL,
          PRIMARY KEY ($LIST_ID, $RECIPIENT_ID)
        )
      """,
      """
        CREATE TABLE IF NOT EXISTS $TEMPLATE_TABLE (
          $ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $BODY TEXT NOT NULL,
          $BODY_RANGES BLOB,
          $IMAGE BLOB,
          $CREATED_AT INTEGER NOT NULL,
          $UPDATED_AT INTEGER NOT NULL
        )
      """,
      """
        CREATE TABLE IF NOT EXISTS $MEDIA_TABLE (
          $ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $MEDIA_TEMPLATE_ID INTEGER NOT NULL REFERENCES $TEMPLATE_TABLE ($ID) ON DELETE CASCADE,
          $MEDIA_SORT INTEGER NOT NULL,
          $MEDIA_TYPE TEXT NOT NULL,
          $MEDIA_BYTES BLOB NOT NULL
        )
      """,
      "CREATE INDEX IF NOT EXISTS my_message_media_template_index ON $MEDIA_TABLE ($MEDIA_TEMPLATE_ID)",
      """
        CREATE TABLE IF NOT EXISTS $CHAT_TABLE (
          $LIST_ID INTEGER PRIMARY KEY,
          $RECIPIENT_ID INTEGER NOT NULL
        )
      """
    )
  }

  data class QuickListChat(
    val listId: Long,
    val name: String,
    val chatCount: Int,
    val recipientId: RecipientId,
    val threadId: Long,
    val snippet: String,
    val date: Long
  )

  fun lists(): List<ListSummary> {
    val summaries = mutableListOf<ListSummary>()
    readableDatabase.rawQuery(
      """
        SELECT l.$ID, l.$NAME, COUNT(m.$RECIPIENT_ID)
        FROM $LIST_TABLE l
        LEFT JOIN $MEMBER_TABLE m ON m.$LIST_ID = l.$ID
        GROUP BY l.$ID
        ORDER BY l.$NAME COLLATE NOCASE
      """.trimIndent(),
      null
    ).use { cursor ->
      while (cursor.moveToNext()) {
        summaries += ListSummary(cursor.getLong(0), cursor.getString(1) ?: "", cursor.getInt(2))
      }
    }
    return summaries
  }

  fun members(listId: Long): List<RecipientId> {
    val ids = mutableListOf<RecipientId>()
    readableDatabase.rawQuery(
      "SELECT $RECIPIENT_ID FROM $MEMBER_TABLE WHERE $LIST_ID = ?",
      arrayOf(listId.toString())
    ).use { cursor ->
      while (cursor.moveToNext()) {
        ids += RecipientId.from(cursor.getLong(0))
      }
    }
    return ids
  }

  fun recipientIdsForLists(listIds: Collection<Long>): LinkedHashSet<RecipientId> {
    val ids = LinkedHashSet<RecipientId>()
    if (listIds.isEmpty()) {
      return ids
    }
    val marks = listIds.joinToString(",") { "?" }
    val args = listIds.map { it.toString() }.toTypedArray()
    readableDatabase.rawQuery(
      "SELECT DISTINCT $RECIPIENT_ID FROM $MEMBER_TABLE WHERE $LIST_ID IN ($marks)",
      args
    ).use { cursor ->
      while (cursor.moveToNext()) {
        ids += RecipientId.from(cursor.getLong(0))
      }
    }
    return ids
  }

  fun createList(name: String): Long {
    return writableDatabase.insert(
      LIST_TABLE,
      android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
      ContentValues().apply {
        put(NAME, name.trim())
        put(CREATED_AT, System.currentTimeMillis())
      }
    )
  }

  fun renameList(listId: Long, name: String) {
    writableDatabase.update(
      LIST_TABLE,
      android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
      ContentValues().apply { put(NAME, name.trim()) },
      "$ID = ?",
      arrayOf(listId.toString())
    )
  }

  fun deleteList(listId: Long) {
    writableDatabase.withinTransaction { db ->
      db.execSQL("DELETE FROM $MEMBER_TABLE WHERE $LIST_ID = ?", arrayOf(listId.toString()))
      db.execSQL("DELETE FROM $CHAT_TABLE WHERE $LIST_ID = ?", arrayOf(listId.toString()))
      db.execSQL("DELETE FROM $LIST_TABLE WHERE $ID = ?", arrayOf(listId.toString()))
    }
  }

  fun listIdForRecipient(recipientId: RecipientId): Long? {
    readableDatabase.rawQuery(
      "SELECT $LIST_ID FROM $CHAT_TABLE WHERE $RECIPIENT_ID = ?",
      arrayOf(recipientId.toLong().toString())
    ).use { cursor ->
      return if (cursor.moveToFirst()) cursor.getLong(0) else null
    }
  }

  fun quickListRecipientIds(): Set<RecipientId> {
    val ids = mutableSetOf<RecipientId>()
    readableDatabase.rawQuery("SELECT $RECIPIENT_ID FROM $CHAT_TABLE", null).use { cursor ->
      while (cursor.moveToNext()) {
        ids += RecipientId.from(cursor.getLong(0))
      }
    }
    return ids
  }

  /**
   * Gives the list a local group chat so it can open in the normal conversation screen.
   * The group has no other members; list sends are fanned out separately.
   */
  fun ensureChat(listId: Long, name: String): RecipientId {
    val existing = chatRecipientId(listId)
    if (existing != null) {
      val recipient = Recipient.resolved(existing)
      if (recipient.isGroup) {
        SignalDatabase.groups.updateTitle(recipient.requireGroupId(), name)
        Recipient.live(existing).refresh()
      }
      return existing
    }
    val groupId = GroupId.createMms(SecureRandom())
    SignalDatabase.groups.create(groupId, name, listOf(Recipient.self().id))
    val recipientId = SignalDatabase.recipients.getOrInsertFromGroupId(groupId)
    writableDatabase.insert(
      CHAT_TABLE,
      android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
      ContentValues().apply {
        put(LIST_ID, listId)
        put(RECIPIENT_ID, recipientId.toLong())
      }
    )
    return recipientId
  }

  fun inboxChats(): List<QuickListChat> {
    return lists().map { summary ->
      val recipientId = ensureChat(summary.id, summary.name)
      val recipient = Recipient.resolved(recipientId)
      val threadId = SignalDatabase.threads.getOrCreateThreadIdFor(recipient)
    SignalDatabase.threads.archiveConversation(threadId)
      val snippet = lastSnippet(threadId)
      QuickListChat(
        listId = summary.id,
        name = summary.name,
        chatCount = summary.chatCount,
        recipientId = recipientId,
        threadId = threadId,
        snippet = snippet.first,
        date = snippet.second
      )
    }
  }

  internal fun chatRecipient(listId: Long): RecipientId? = chatRecipientId(listId)

  private fun chatRecipientId(listId: Long): RecipientId? {
    readableDatabase.rawQuery(
      "SELECT $RECIPIENT_ID FROM $CHAT_TABLE WHERE $LIST_ID = ?",
      arrayOf(listId.toString())
    ).use { cursor ->
      return if (cursor.moveToFirst()) RecipientId.from(cursor.getLong(0)) else null
    }
  }

  private fun lastSnippet(threadId: Long): Pair<String, Long> {
    readableDatabase.rawQuery(
      """
        SELECT ${MessageTable.BODY}, ${MessageTable.DATE_SENT}
        FROM ${MessageTable.TABLE_NAME}
        WHERE ${MessageTable.THREAD_ID} = ?
        ORDER BY ${MessageTable.DATE_SENT} DESC
        LIMIT 1
      """.trimIndent(),
      arrayOf(threadId.toString())
    ).use { cursor ->
      return if (cursor.moveToFirst()) {
        (cursor.getString(0) ?: "") to cursor.getLong(1)
      } else {
        "" to 0L
      }
    }
  }

  fun setMembers(listId: Long, recipientIds: Collection<RecipientId>) {
    writableDatabase.withinTransaction { db ->
      db.execSQL("DELETE FROM $MEMBER_TABLE WHERE $LIST_ID = ?", arrayOf(listId.toString()))
      recipientIds.distinct().forEach { recipientId ->
        db.insert(
          MEMBER_TABLE,
          android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE,
          ContentValues().apply {
            put(LIST_ID, listId)
            put(RECIPIENT_ID, recipientId.toLong())
          }
        )
      }
    }
  }

  fun listsContaining(recipientId: RecipientId): Set<Long> {
    val ids = mutableSetOf<Long>()
    readableDatabase.rawQuery(
      "SELECT $LIST_ID FROM $MEMBER_TABLE WHERE $RECIPIENT_ID = ?",
      arrayOf(recipientId.toLong().toString())
    ).use { cursor ->
      while (cursor.moveToNext()) {
        ids += cursor.getLong(0)
      }
    }
    return ids
  }

  fun setMember(listId: Long, recipientId: RecipientId, include: Boolean) {
    if (include) {
      writableDatabase.insert(
        MEMBER_TABLE,
        android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE,
        ContentValues().apply {
          put(LIST_ID, listId)
          put(RECIPIENT_ID, recipientId.toLong())
        }
      )
    } else {
      writableDatabase.execSQL(
        "DELETE FROM $MEMBER_TABLE WHERE $LIST_ID = ? AND $RECIPIENT_ID = ?",
        arrayOf(listId.toString(), recipientId.toLong().toString())
      )
    }
  }

  fun conversationChats(): List<RecipientId> {
    val ids = mutableListOf<RecipientId>()
    readableDatabase.rawQuery(
      """
        SELECT ${ThreadTable.RECIPIENT_ID}
        FROM ${ThreadTable.TABLE_NAME}
        WHERE ${ThreadTable.MEANINGFUL_MESSAGES} != 0
        ORDER BY ${ThreadTable.DATE} DESC
        LIMIT 400
      """.trimIndent(),
      null
    ).use { cursor ->
      while (cursor.moveToNext()) {
        ids += RecipientId.from(cursor.getLong(0))
      }
    }
    return ids
  }

  fun templates(): List<TemplateSummary> {
    val rows = mutableListOf<TemplateSummary>()
    readableDatabase.rawQuery(
      """
        SELECT $ID, $BODY,
          (SELECT COUNT(*) FROM $MEDIA_TABLE m WHERE m.$MEDIA_TEMPLATE_ID = $TEMPLATE_TABLE.$ID),
          $UPDATED_AT
        FROM $TEMPLATE_TABLE
        ORDER BY $UPDATED_AT DESC
      """.trimIndent(),
      null
    ).use { cursor ->
      while (cursor.moveToNext()) {
        rows += TemplateSummary(
          id = cursor.getLong(0),
          body = cursor.getString(1) ?: "",
          imageCount = cursor.getInt(2),
          updatedAt = cursor.getLong(3)
        )
      }
    }
    return rows
  }

  fun template(id: Long): Template? {
    val row = readableDatabase.rawQuery(
      "SELECT $ID, $BODY, $BODY_RANGES, $IMAGE, $UPDATED_AT FROM $TEMPLATE_TABLE WHERE $ID = ?",
      arrayOf(id.toString())
    ).use { cursor ->
      if (!cursor.moveToFirst()) {
        return null
      }
      TemplateRow(
        id = cursor.getLong(0),
        body = cursor.getString(1) ?: "",
        bodyRanges = cursor.getBlob(2),
        legacyImage = cursor.getBlob(3),
        updatedAt = cursor.getLong(4)
      )
    }
    val stored = mediaFor(row.id)
    val media = if (stored.isNotEmpty()) {
      stored
    } else if (row.legacyImage != null) {
      listOf(MediaPart("image/jpeg", row.legacyImage))
    } else {
      emptyList()
    }
    return Template(
      id = row.id,
      body = row.body,
      bodyRanges = row.bodyRanges,
      media = media,
      updatedAt = row.updatedAt
    )
  }

  private data class TemplateRow(
    val id: Long,
    val body: String,
    val bodyRanges: ByteArray?,
    val legacyImage: ByteArray?,
    val updatedAt: Long
  )

  private fun mediaFor(templateId: Long): List<MediaPart> {
    val parts = mutableListOf<MediaPart>()
    readableDatabase.rawQuery(
      "SELECT $MEDIA_TYPE, $MEDIA_BYTES FROM $MEDIA_TABLE WHERE $MEDIA_TEMPLATE_ID = ? ORDER BY $MEDIA_SORT",
      arrayOf(templateId.toString())
    ).use { cursor ->
      while (cursor.moveToNext()) {
        val bytes = cursor.getBlob(1) ?: continue
        parts += MediaPart(cursor.getString(0) ?: "image/jpeg", bytes)
      }
    }
    return parts
  }

  fun saveTemplate(body: String, bodyRanges: ByteArray?, media: List<MediaPart>): Long {
    val now = System.currentTimeMillis()
    return writableDatabase.withinTransaction { db ->
      val templateId = db.insert(
        TEMPLATE_TABLE,
        android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
        ContentValues().apply {
          put(BODY, body)
          if (bodyRanges == null) putNull(BODY_RANGES) else put(BODY_RANGES, bodyRanges)
          putNull(IMAGE)
          put(CREATED_AT, now)
          put(UPDATED_AT, now)
        }
      )
      media.forEachIndexed { index, part ->
        db.insert(
          MEDIA_TABLE,
          android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
          ContentValues().apply {
            put(MEDIA_TEMPLATE_ID, templateId)
            put(MEDIA_SORT, index)
            put(MEDIA_TYPE, part.contentType)
            put(MEDIA_BYTES, part.bytes)
          }
        )
      }
      templateId
    }
  }

  fun deleteTemplate(id: Long) {
    writableDatabase.withinTransaction { db ->
      db.execSQL("DELETE FROM $MEDIA_TABLE WHERE $MEDIA_TEMPLATE_ID = ?", arrayOf(id.toString()))
      db.execSQL("DELETE FROM $TEMPLATE_TABLE WHERE $ID = ?", arrayOf(id.toString()))
    }
  }
}
