/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import android.content.ContentValues
import org.intellij.lang.annotations.Language
import org.signal.core.database.withinTransaction
import org.signal.core.models.recipients.RecipientId

/**
 * PETASOS: quick-send lists and saved message templates. Rows stay in the encrypted database.
 * Do not log list names, message text, or image bytes.
 */
class QuickSendTable(context: android.content.Context, databaseHelper: SignalDatabase) : DatabaseTable(context, databaseHelper) {

  data class ListSummary(val id: Long, val name: String, val chatCount: Int)

  data class TemplateSummary(val id: Long, val body: String, val hasImage: Boolean, val updatedAt: Long)

  data class Template(
    val id: Long,
    val body: String,
    val bodyRanges: ByteArray?,
    val image: ByteArray?,
    val updatedAt: Long
  )

  companion object {
    const val LIST_TABLE = "quick_send_list"
    const val MEMBER_TABLE = "quick_send_member"
    const val TEMPLATE_TABLE = "my_message"
    const val ID = "_id"
    const val NAME = "name"
    const val CREATED_AT = "created_at"
    const val LIST_ID = "list_id"
    const val RECIPIENT_ID = "recipient_id"
    const val BODY = "body"
    const val BODY_RANGES = "body_ranges"
    const val IMAGE = "image"
    const val UPDATED_AT = "updated_at"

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
      """
    )
  }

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
      db.execSQL("DELETE FROM $LIST_TABLE WHERE $ID = ?", arrayOf(listId.toString()))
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
        SELECT $ID, $BODY, CASE WHEN $IMAGE IS NULL THEN 0 ELSE 1 END, $UPDATED_AT
        FROM $TEMPLATE_TABLE
        ORDER BY $UPDATED_AT DESC
      """.trimIndent(),
      null
    ).use { cursor ->
      while (cursor.moveToNext()) {
        rows += TemplateSummary(
          id = cursor.getLong(0),
          body = cursor.getString(1) ?: "",
          hasImage = cursor.getInt(2) == 1,
          updatedAt = cursor.getLong(3)
        )
      }
    }
    return rows
  }

  fun template(id: Long): Template? {
    readableDatabase.rawQuery(
      "SELECT $ID, $BODY, $BODY_RANGES, $IMAGE, $UPDATED_AT FROM $TEMPLATE_TABLE WHERE $ID = ?",
      arrayOf(id.toString())
    ).use { cursor ->
      if (!cursor.moveToFirst()) {
        return null
      }
      return Template(
        id = cursor.getLong(0),
        body = cursor.getString(1) ?: "",
        bodyRanges = cursor.getBlob(2),
        image = cursor.getBlob(3),
        updatedAt = cursor.getLong(4)
      )
    }
  }

  fun saveTemplate(id: Long?, body: String, bodyRanges: ByteArray?, image: ByteArray?): Long {
    val now = System.currentTimeMillis()
    val values = ContentValues().apply {
      put(BODY, body)
      if (bodyRanges == null) {
        putNull(BODY_RANGES)
      } else {
        put(BODY_RANGES, bodyRanges)
      }
      if (image == null) {
        putNull(IMAGE)
      } else {
        put(IMAGE, image)
      }
      put(UPDATED_AT, now)
    }
    if (id == null) {
      values.put(CREATED_AT, now)
      return writableDatabase.insert(
        TEMPLATE_TABLE,
        android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
        values
      )
    }
    writableDatabase.update(
      TEMPLATE_TABLE,
      android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
      values,
      "$ID = ?",
      arrayOf(id.toString())
    )
    return id
  }

  fun deleteTemplate(id: Long) {
    writableDatabase.execSQL("DELETE FROM $TEMPLATE_TABLE WHERE $ID = ?", arrayOf(id.toString()))
  }
}
