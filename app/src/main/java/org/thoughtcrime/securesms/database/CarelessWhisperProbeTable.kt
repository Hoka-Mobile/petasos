/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import android.content.Context
import org.signal.core.database.delete
import org.signal.core.database.deleteAll
import org.signal.core.database.insertInto
import org.signal.core.database.update
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.readToList
import org.signal.core.util.readToSingleInt
import org.signal.core.util.readToSingleLongOrNull
import org.signal.core.util.requireBoolean
import org.signal.core.util.requireInt
import org.signal.core.util.requireLong
import org.thoughtcrime.securesms.util.CarelessWhisperAlert
import org.thoughtcrime.securesms.util.CarelessWhisperProbeEvent
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind
import org.thoughtcrime.securesms.util.CarelessWhisperProbeStore

/**
 * PETASOS: Append-only log of inbound events that look like Careless Whisper
 * (arXiv:2411.11194) delivery-receipt probes, kept in the SQLCipher database only.
 *
 * - Contents are excluded from legacy local backups / device transfer (see FullBackupExporter
 *   TABLE_CONTENT_BLOCKLIST) and are never written to logs.
 * - Rows are pruned after [org.thoughtcrime.securesms.util.CarelessWhisperDetector.RETENTION_MS].
 * - Stores no message body, emoji, ACI/e164 or name; names are resolved at display time.
 * - [WEIGHT] is the burst weight actually applied (0 for applied edits and for true envelope
 *   redeliveries); [RECEIPT_SENT] is whether a client delivery receipt was enqueued.
 *
 * Do not log [RECIPIENT_ID] values from this table.
 */
class CarelessWhisperProbeTable(context: Context, databaseHelper: SignalDatabase) :
  DatabaseTable(context, databaseHelper),
  CarelessWhisperProbeStore,
  RecipientIdDatabaseReference,
  ThreadIdDatabaseReference {

  companion object {
    const val TABLE_NAME = "careless_whisper_probe"
    const val ID = "_id"
    const val RECIPIENT_ID = "recipient_id"
    const val THREAD_ID = "thread_id"
    const val IS_GROUP = "is_group"
    const val KIND = "kind"
    const val WEIGHT = "weight"
    const val RECEIPT_SENT = "receipt_sent"
    const val ALERT = "alert"
    const val SENT_TIMESTAMP = "sent_timestamp"
    const val ENVELOPE_ID = "envelope_id"
    const val TIMESTAMP = "timestamp"

    const val CREATE_TABLE = """
      CREATE TABLE $TABLE_NAME (
        $ID INTEGER PRIMARY KEY,
        $RECIPIENT_ID INTEGER NOT NULL REFERENCES ${RecipientTable.TABLE_NAME} (${RecipientTable.ID}) ON DELETE CASCADE,
        $THREAD_ID INTEGER DEFAULT NULL REFERENCES ${ThreadTable.TABLE_NAME} (${ThreadTable.ID}) ON DELETE SET NULL,
        $IS_GROUP INTEGER NOT NULL DEFAULT 0,
        $KIND INTEGER NOT NULL,
        $WEIGHT INTEGER NOT NULL DEFAULT 0,
        $RECEIPT_SENT INTEGER NOT NULL DEFAULT 0,
        $ALERT INTEGER NOT NULL DEFAULT 0,
        $SENT_TIMESTAMP INTEGER DEFAULT NULL,
        $ENVELOPE_ID TEXT DEFAULT NULL,
        $TIMESTAMP INTEGER NOT NULL
      )
    """

    @JvmField
    val CREATE_INDEXES = arrayOf(
      "CREATE INDEX careless_whisper_probe_recipient_timestamp_index ON $TABLE_NAME ($RECIPIENT_ID, $TIMESTAMP)",
      "CREATE INDEX careless_whisper_probe_thread_index ON $TABLE_NAME ($THREAD_ID)",
      "CREATE INDEX careless_whisper_probe_sent_timestamp_index ON $TABLE_NAME ($RECIPIENT_ID, $SENT_TIMESTAMP)",
      "CREATE INDEX careless_whisper_probe_envelope_id_index ON $TABLE_NAME ($RECIPIENT_ID, $ENVELOPE_ID)"
    )
  }

  /** Aggregated per-sender history for the Privacy screen. Only probe events (weight > 0) are counted. */
  data class SenderHistory(
    val recipientId: RecipientId,
    val lastSeen: Long,
    val probeCount: Int,
    val stealthyCount: Int,
    val alertCount: Int,
    val seenInDirect: Boolean,
    val seenInGroup: Boolean
  ) {
    override fun toString(): String = "SenderHistory(probeCount=$probeCount, stealthyCount=$stealthyCount, alertCount=$alertCount)"
  }

  /** The most recent alert raised for any sender. */
  data class LatestAlert(
    val recipientId: RecipientId,
    val alert: CarelessWhisperAlert,
    val isGroup: Boolean,
    val timestamp: Long
  ) {
    override fun toString(): String = "LatestAlert(alert=$alert, isGroup=$isGroup)"
  }

  override fun insert(event: CarelessWhisperProbeEvent): Long {
    return writableDatabase
      .insertInto(TABLE_NAME)
      .values(
        RECIPIENT_ID to event.senderId,
        THREAD_ID to event.threadId,
        IS_GROUP to if (event.isGroup) 1 else 0,
        KIND to event.kind.id,
        WEIGHT to event.weight,
        RECEIPT_SENT to if (event.receiptSent) 1 else 0,
        SENT_TIMESTAMP to event.sentTimestamp,
        ENVELOPE_ID to event.envelopeId,
        TIMESTAMP to event.timestamp
      )
      .run()
  }

  override fun sumWeightSince(senderId: Long, sinceMs: Long): Int {
    return readableDatabase
      .rawQuery("SELECT COALESCE(SUM($WEIGHT), 0) FROM $TABLE_NAME WHERE $RECIPIENT_ID = ? AND $TIMESTAMP >= ?", senderId, sinceMs)
      .readToSingleInt(0)
  }

  override fun hasEventWithEnvelopeId(senderId: Long, envelopeId: String): Boolean {
    return readableDatabase
      .rawQuery("SELECT EXISTS(SELECT 1 FROM $TABLE_NAME WHERE $RECIPIENT_ID = ? AND $ENVELOPE_ID = ?)", senderId, envelopeId)
      .readToSingleInt(0) == 1
  }

  override fun countStealthySince(senderId: Long, sinceMs: Long): Int {
    val kinds = CarelessWhisperProbeKind.STEALTHY_IDS.joinToString(",")
    return readableDatabase
      .rawQuery("SELECT COUNT(*) FROM $TABLE_NAME WHERE $RECIPIENT_ID = ? AND $KIND IN ($kinds) AND $WEIGHT > 0 AND $TIMESTAMP >= ?", senderId, sinceMs)
      .readToSingleInt(0)
  }

  override fun lastAlertAt(senderId: Long, alert: CarelessWhisperAlert): Long? {
    return readableDatabase
      .rawQuery("SELECT MAX($TIMESTAMP) FROM $TABLE_NAME WHERE $RECIPIENT_ID = ? AND $ALERT = ?", senderId, alert.id)
      .readToSingleLongOrNull()
  }

  override fun markAlert(rowId: Long, alert: CarelessWhisperAlert) {
    writableDatabase
      .update(TABLE_NAME)
      .values(ALERT to alert.id)
      .where("$ID = ?", rowId)
      .run()
  }

  override fun deleteOlderThan(cutoffMs: Long) {
    writableDatabase
      .delete(TABLE_NAME)
      .where("$TIMESTAMP < ?", cutoffMs)
      .run()
  }

  fun getSenderHistory(limit: Int): List<SenderHistory> {
    val stealthy = CarelessWhisperProbeKind.STEALTHY_IDS.joinToString(",")
    return readableDatabase
      .rawQuery(
        """
        SELECT
          $RECIPIENT_ID,
          MAX($TIMESTAMP) AS last_seen,
          COUNT(*) AS probe_count,
          SUM(CASE WHEN $KIND IN ($stealthy) THEN 1 ELSE 0 END) AS stealthy_count,
          SUM(CASE WHEN $ALERT != 0 THEN 1 ELSE 0 END) AS alert_count,
          MAX(CASE WHEN $IS_GROUP = 0 THEN 1 ELSE 0 END) AS seen_direct,
          MAX($IS_GROUP) AS seen_group
        FROM $TABLE_NAME
        WHERE $WEIGHT > 0
        GROUP BY $RECIPIENT_ID
        ORDER BY last_seen DESC
        LIMIT $limit
        """,
        arrayOf<String>()
      )
      .readToList { cursor ->
        SenderHistory(
          recipientId = RecipientId.from(cursor.requireLong(RECIPIENT_ID)),
          lastSeen = cursor.requireLong("last_seen"),
          probeCount = cursor.requireInt("probe_count"),
          stealthyCount = cursor.requireInt("stealthy_count"),
          alertCount = cursor.requireInt("alert_count"),
          seenInDirect = cursor.requireBoolean("seen_direct"),
          seenInGroup = cursor.requireBoolean("seen_group")
        )
      }
  }

  fun getLatestAlertSince(sinceMs: Long): LatestAlert? {
    return readableDatabase
      .rawQuery("SELECT $RECIPIENT_ID, $ALERT, $IS_GROUP, $TIMESTAMP FROM $TABLE_NAME WHERE $ALERT != 0 AND $TIMESTAMP >= ? ORDER BY $TIMESTAMP DESC LIMIT 1", sinceMs)
      .readToList { cursor ->
        LatestAlert(
          recipientId = RecipientId.from(cursor.requireLong(RECIPIENT_ID)),
          alert = CarelessWhisperAlert.fromId(cursor.requireInt(ALERT)),
          isGroup = cursor.requireBoolean(IS_GROUP),
          timestamp = cursor.requireLong(TIMESTAMP)
        )
      }
      .firstOrNull()
  }

  fun clearAll() {
    writableDatabase.deleteAll(TABLE_NAME)
  }

  override fun remapRecipient(fromId: RecipientId, toId: RecipientId) {
    writableDatabase
      .update(TABLE_NAME)
      .values(RECIPIENT_ID to toId.serialize())
      .where("$RECIPIENT_ID = ?", fromId)
      .run()
  }

  override fun onDeletedRecipient(recipientId: RecipientId) {
    writableDatabase
      .delete(TABLE_NAME)
      .where("$RECIPIENT_ID = ?", recipientId)
      .run()
  }

  override fun remapThread(fromId: Long, toId: Long) {
    writableDatabase
      .update(TABLE_NAME)
      .values(THREAD_ID to toId)
      .where("$THREAD_ID = ?", fromId)
      .run()
  }

  override fun onDeletedGroupThread(threadId: Long) {
    writableDatabase
      .update(TABLE_NAME)
      .values(THREAD_ID to null)
      .where("$THREAD_ID = ?", threadId)
      .run()
  }
}
