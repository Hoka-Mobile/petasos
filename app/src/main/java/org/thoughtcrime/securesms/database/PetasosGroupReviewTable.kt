/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import android.content.ContentValues
import android.content.Context
import org.intellij.lang.annotations.Language
import org.signal.core.util.logging.Log
import org.signal.core.util.readToList
import org.signal.core.util.requireInt
import org.signal.core.util.requireLong
import org.signal.core.util.requireNonNullString
import org.signal.core.database.select

/**
 * Reviews this phone has seen in group chats. They are not sent as their own message.
 */
class PetasosGroupReviewTable(context: Context, databaseHelper: SignalDatabase) : DatabaseTable(context, databaseHelper) {

  data class Review(
    val senderId: Long,
    val targetAci: String,
    val polarity: Int,
    val body: String,
    val groupRecipientId: Long,
    val sentAt: Long
  )

  fun insert(
    messageId: Long,
    senderId: Long,
    targetAci: String,
    polarity: Int,
    body: String,
    groupRecipientId: Long,
    sentAt: Long
  ) {
    val values = ContentValues().apply {
      put(MESSAGE_ID, messageId)
      put(SENDER_ID, senderId)
      put(TARGET_ACI, targetAci)
      put(POLARITY, polarity)
      put(BODY, body)
      put(GROUP_RECIPIENT_ID, groupRecipientId)
      put(SENT_AT, sentAt)
    }
    writableDatabase.insert(TABLE_NAME, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE, values)
  }

  fun forTarget(targetAci: String): List<Review> {
    return readableDatabase
      .select(SENDER_ID, TARGET_ACI, POLARITY, BODY, GROUP_RECIPIENT_ID, SENT_AT)
      .from(TABLE_NAME)
      .where("$TARGET_ACI = ?", targetAci)
      .orderBy("$SENT_AT DESC")
      .run()
      .readToList { cursor ->
        Review(
          senderId = cursor.requireLong(SENDER_ID),
          targetAci = cursor.requireNonNullString(TARGET_ACI),
          polarity = cursor.requireInt(POLARITY),
          body = cursor.requireNonNullString(BODY),
          groupRecipientId = cursor.requireLong(GROUP_RECIPIENT_ID),
          sentAt = cursor.requireLong(SENT_AT)
        )
      }
  }

  companion object {
    private val TAG = Log.tag(PetasosGroupReviewTable::class.java)

    const val TABLE_NAME = "petasos_group_review"
    const val ID = "_id"
    const val MESSAGE_ID = "message_id"
    const val SENDER_ID = "sender_id"
    const val TARGET_ACI = "target_aci"
    const val POLARITY = "polarity"
    const val BODY = "body"
    const val GROUP_RECIPIENT_ID = "group_recipient_id"
    const val SENT_AT = "sent_at"

    @Language("sql")
    val CREATE_TABLE = """
      CREATE TABLE $TABLE_NAME (
        $ID INTEGER PRIMARY KEY,
        $MESSAGE_ID INTEGER NOT NULL UNIQUE,
        $SENDER_ID INTEGER NOT NULL,
        $TARGET_ACI TEXT NOT NULL,
        $POLARITY INTEGER NOT NULL,
        $BODY TEXT NOT NULL,
        $GROUP_RECIPIENT_ID INTEGER NOT NULL,
        $SENT_AT INTEGER NOT NULL
      )
    """

    @Language("sql")
    val CREATE_INDEX = """
      CREATE INDEX IF NOT EXISTS petasos_group_review_target ON $TABLE_NAME ($TARGET_ACI, $SENT_AT)
    """

    fun createAll(db: SQLiteDatabase) {
      db.execSQL(CREATE_TABLE.replace("CREATE TABLE", "CREATE TABLE IF NOT EXISTS"))
      db.execSQL(CREATE_INDEX)
    }
  }
}
