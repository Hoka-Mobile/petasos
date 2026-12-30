/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.sqlite.db.SupportSQLiteDatabase
import org.intellij.lang.annotations.Language
import org.signal.core.database.SqlUtil
import org.signal.core.database.withFtsSecureDelete
import org.signal.core.database.withinTransaction
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.signal.core.util.readToList
import org.signal.core.util.requireLong
import org.signal.core.util.requireLongOrNull
import org.signal.core.util.requireNonNullString
import org.thoughtcrime.securesms.notes.PetasosNote
import org.thoughtcrime.securesms.notes.PetasosNoteReference
import org.thoughtcrime.securesms.notes.PetasosNoteText

/**
 * Petasos on-device notes.
 *
 * Notes live only in this encrypted database. They are never sent, synced, uploaded, or exported:
 * - Not part of Storage Service (unlike [RecipientTable.NOTE], which syncs and is shown by ViewNoteSheet).
 * - Content is blocklisted in the legacy local backup ([org.thoughtcrime.securesms.backup.FullBackupExporter]).
 * - There is no Backup V2 archive processor for these tables.
 *
 * Privacy rule for this class: never log a note title, body, tag, or search query. Log ids and counts only.
 *
 * Person and chat references store only ids (no names). Names are resolved at display/search time.
 */
@Suppress("RecipientIdDatabaseReferenceUsage", "ThreadIdDatabaseReferenceUsage")
class PetasosNotesTable(context: Context, databaseHelper: SignalDatabase) : DatabaseTable(context, databaseHelper), RecipientIdDatabaseReference, ThreadIdDatabaseReference {

  companion object {
    private val TAG = Log.tag(PetasosNotesTable::class.java)

    const val TABLE_NAME = "petasos_note"
    const val ID = "_id"
    const val TITLE = "title"
    const val BODY = "body"
    const val DATE_CREATED = "date_created"
    const val DATE_MODIFIED = "date_modified"

    const val REFERENCE_TABLE_NAME = "petasos_note_reference"
    const val REFERENCE_ID = "_id"
    const val REFERENCE_NOTE_ID = "note_id"
    const val REFERENCE_TYPE = "type"
    const val REFERENCE_RECIPIENT_ID = "recipient_id"
    const val REFERENCE_THREAD_ID = "thread_id"

    const val TAG_TABLE_NAME = "petasos_note_tag"
    const val TAG_ID = "_id"
    const val TAG_NOTE_ID = "note_id"
    const val TAG_NAME = "tag"

    const val FTS_TABLE_NAME = "petasos_note_fts"

    /** All tables whose *content* must never leave the device through Signal/Petasos exporters. */
    @JvmField
    val CONTENT_TABLES: Set<String> = setOf(TABLE_NAME, REFERENCE_TABLE_NAME, TAG_TABLE_NAME, FTS_TABLE_NAME)

    private const val REFERENCE_RECIPIENT_INDEX = "petasos_note_reference_recipient_index"
    private const val REFERENCE_THREAD_INDEX = "petasos_note_reference_thread_index"
    private const val TAG_NAME_INDEX = "petasos_note_tag_name_index"

    private const val TRIGGER_AFTER_INSERT = "petasos_note_ai"
    private const val TRIGGER_AFTER_DELETE = "petasos_note_ad"
    private const val TRIGGER_AFTER_UPDATE = "petasos_note_au"

    @Language("sql")
    val CREATE_TABLES = arrayOf(
      """
        CREATE TABLE IF NOT EXISTS $TABLE_NAME (
          $ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $TITLE TEXT NOT NULL DEFAULT '',
          $BODY TEXT NOT NULL DEFAULT '',
          $DATE_CREATED INTEGER NOT NULL,
          $DATE_MODIFIED INTEGER NOT NULL
        )
      """,
      """
        CREATE TABLE IF NOT EXISTS $REFERENCE_TABLE_NAME (
          $REFERENCE_ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $REFERENCE_NOTE_ID INTEGER NOT NULL REFERENCES $TABLE_NAME ($ID) ON DELETE CASCADE,
          $REFERENCE_TYPE INTEGER NOT NULL,
          $REFERENCE_RECIPIENT_ID INTEGER NOT NULL,
          $REFERENCE_THREAD_ID INTEGER DEFAULT NULL,
          UNIQUE($REFERENCE_NOTE_ID, $REFERENCE_TYPE, $REFERENCE_RECIPIENT_ID)
        )
      """,
      """
        CREATE TABLE IF NOT EXISTS $TAG_TABLE_NAME (
          $TAG_ID INTEGER PRIMARY KEY AUTOINCREMENT,
          $TAG_NOTE_ID INTEGER NOT NULL REFERENCES $TABLE_NAME ($ID) ON DELETE CASCADE,
          $TAG_NAME TEXT NOT NULL COLLATE NOCASE,
          UNIQUE($TAG_NOTE_ID, $TAG_NAME)
        )
      """
    )

    @Language("sql")
    val CREATE_INDEXES = arrayOf(
      "CREATE INDEX IF NOT EXISTS $REFERENCE_RECIPIENT_INDEX ON $REFERENCE_TABLE_NAME ($REFERENCE_RECIPIENT_ID)",
      "CREATE INDEX IF NOT EXISTS $REFERENCE_THREAD_INDEX ON $REFERENCE_TABLE_NAME ($REFERENCE_THREAD_ID)",
      "CREATE INDEX IF NOT EXISTS $TAG_NAME_INDEX ON $TAG_TABLE_NAME ($TAG_NAME)"
    )

    /** Same external-content FTS5 pattern and tokenizer as [SearchTable]. The index lives inside the SQLCipher database. */
    @Language("sql")
    val CREATE_FTS_TABLE = arrayOf(
      """CREATE VIRTUAL TABLE IF NOT EXISTS $FTS_TABLE_NAME USING fts5($TITLE, $BODY, content=$TABLE_NAME, content_rowid=$ID, tokenize = "unicode61 categories 'L* N* Co Sc So'")"""
    )

    @Language("sql")
    val CREATE_FTS_TRIGGERS = arrayOf(
      """
        CREATE TRIGGER IF NOT EXISTS $TRIGGER_AFTER_INSERT AFTER INSERT ON $TABLE_NAME BEGIN
          INSERT INTO $FTS_TABLE_NAME(rowid, $TITLE, $BODY) VALUES (new.$ID, new.$TITLE, new.$BODY);
        END;
      """,
      """
        CREATE TRIGGER IF NOT EXISTS $TRIGGER_AFTER_DELETE AFTER DELETE ON $TABLE_NAME BEGIN
          INSERT INTO $FTS_TABLE_NAME($FTS_TABLE_NAME, rowid, $TITLE, $BODY) VALUES ('delete', old.$ID, old.$TITLE, old.$BODY);
        END;
      """,
      """
        CREATE TRIGGER IF NOT EXISTS $TRIGGER_AFTER_UPDATE AFTER UPDATE ON $TABLE_NAME BEGIN
          INSERT INTO $FTS_TABLE_NAME($FTS_TABLE_NAME, rowid, $TITLE, $BODY) VALUES ('delete', old.$ID, old.$TITLE, old.$BODY);
          INSERT INTO $FTS_TABLE_NAME(rowid, $TITLE, $BODY) VALUES (new.$ID, new.$TITLE, new.$BODY);
        END;
      """
    )

    /**
     * Creates every notes table, index, FTS table and trigger. Idempotent, so it is safe for both
     * [SignalDatabase.onCreate] and the V334 migration.
     */
    @JvmStatic
    fun createAll(db: SupportSQLiteDatabase) {
      CREATE_TABLES.forEach { db.execSQL(it) }
      CREATE_INDEXES.forEach { db.execSQL(it) }
      CREATE_FTS_TABLE.forEach { db.execSQL(it) }
      CREATE_FTS_TRIGGERS.forEach { db.execSQL(it) }
    }

    /**
     * Drops and recreates only the notes FTS table and triggers, then rebuilds the index from [TABLE_NAME].
     * Notes are the source of truth (external-content FTS), so no note data is lost.
     * Safe to call before the notes tables exist (does nothing in that case).
     */
    @JvmStatic
    fun resetFtsTables(db: SupportSQLiteDatabase) {
      if (!SqlUtil.tableExists(db, TABLE_NAME)) {
        return
      }

      Log.w(TAG, "[resetFtsTables] Recreating notes FTS index.")
      try {
        db.execSQL("DROP TABLE IF EXISTS $FTS_TABLE_NAME")
      } catch (e: SQLiteException) {
        Log.w(TAG, "[resetFtsTables] Plain drop failed, using safe drop.", e)
        // Mirrors SearchTable.fullyResetTables' safe-drop sequence for a possibly-corrupt FTS5 table.
        if (SqlUtil.tableExists(db, FTS_TABLE_NAME)) {
          val dataExists = SqlUtil.tableExists(db, "${FTS_TABLE_NAME}_data")
          val configExists = SqlUtil.tableExists(db, "${FTS_TABLE_NAME}_config")
          if (dataExists) db.execSQL("DELETE FROM ${FTS_TABLE_NAME}_data")
          if (configExists) db.execSQL("DELETE FROM ${FTS_TABLE_NAME}_config")
          if (dataExists) db.execSQL("INSERT INTO ${FTS_TABLE_NAME}_data VALUES(10, X'0000000000')")
          if (configExists) db.execSQL("INSERT INTO ${FTS_TABLE_NAME}_config VALUES('version', 4)")
          db.execSQL("DROP TABLE $FTS_TABLE_NAME")
        }
      }

      db.execSQL("DROP TRIGGER IF EXISTS $TRIGGER_AFTER_INSERT")
      db.execSQL("DROP TRIGGER IF EXISTS $TRIGGER_AFTER_DELETE")
      db.execSQL("DROP TRIGGER IF EXISTS $TRIGGER_AFTER_UPDATE")

      CREATE_FTS_TABLE.forEach { db.execSQL(it) }
      CREATE_FTS_TRIGGERS.forEach { db.execSQL(it) }
      db.execSQL("INSERT INTO $FTS_TABLE_NAME($FTS_TABLE_NAME) VALUES('rebuild')")
      Log.w(TAG, "[resetFtsTables] Done.")
    }

    /** Common prefix of every notes table, FTS shadow table, index and trigger name. */
    private const val NAME_PREFIX = "petasos_note"

    private const val RESTORE_REFS_TABLE = "petasos_note_restore_refs"

    /**
     * True for a notes table or one of its FTS5 shadow tables (petasos_note_fts_data, _idx, _content, _docsize, _config).
     * Used by the legacy backup importer so a restore never drops notes that are already on this phone.
     */
    @JvmStatic
    fun isNotesTableName(table: String?): Boolean {
      if (table == null) return false
      return CONTENT_TABLES.contains(table) || table.startsWith(FTS_TABLE_NAME)
    }

    /**
     * True if a backup SQL statement touches any notes table, FTS table, index or trigger.
     * Backup statements are parameterized, so their text holds only schema/table names, never note text.
     */
    @JvmStatic
    fun isNotesStatement(sql: String?): Boolean {
      if (sql == null) return false
      return sql.lowercase(java.util.Locale.ROOT).contains(NAME_PREFIX)
    }

    /**
     * Before a legacy (.backup) restore replaces the recipient and thread tables: remember each note reference by a
     * stable identity (ACI, E164, group id) instead of a local recipient row id, which the restore will reassign.
     * No note text is read or copied. Does nothing if the notes tables don't exist.
     */
    @JvmStatic
    fun snapshotReferencesBeforeLegacyRestore(db: SupportSQLiteDatabase) {
      db.execSQL("DROP TABLE IF EXISTS temp.$RESTORE_REFS_TABLE")
      if (!SqlUtil.tableExists(db, REFERENCE_TABLE_NAME) || !SqlUtil.tableExists(db, RecipientTable.TABLE_NAME)) {
        return
      }
      db.execSQL(
        """
          CREATE TEMP TABLE $RESTORE_REFS_TABLE AS
            SELECT
              r.$REFERENCE_NOTE_ID AS note_id,
              r.$REFERENCE_TYPE AS type,
              rec.${RecipientTable.ACI_COLUMN} AS aci,
              rec.${RecipientTable.E164} AS e164,
              rec.${RecipientTable.GROUP_ID} AS group_id
            FROM $REFERENCE_TABLE_NAME r
              LEFT JOIN ${RecipientTable.TABLE_NAME} rec ON rec.${RecipientTable.ID} = r.$REFERENCE_RECIPIENT_ID
        """
      )
    }

    /**
     * After a legacy (.backup) restore. The importer never drops or imports notes tables, but it drops every trigger
     * and replaces the recipient and thread tables. This:
     * 1. Re-points note references at the restored recipients/threads by stable identity; references that can't be
     *    matched are removed (the note itself is kept), so a note is never linked to the wrong person.
     * 2. Recreates the notes FTS triggers (dropped with all other triggers) and rebuilds the FTS index from the notes
     *    table, without touching note rows.
     * If the notes tables don't exist (older database), nothing happens; the V334 migration creates them.
     */
    @JvmStatic
    fun restoreAfterLegacyRestore(db: SupportSQLiteDatabase) {
      if (!SqlUtil.tableExists(db, TABLE_NAME)) {
        db.execSQL("DROP TABLE IF EXISTS temp.$RESTORE_REFS_TABLE")
        return
      }

      if (SqlUtil.tableExists(db, REFERENCE_TABLE_NAME)) {
        try {
          db.execSQL("DELETE FROM $REFERENCE_TABLE_NAME")
          db.execSQL(
            """
              INSERT OR IGNORE INTO $REFERENCE_TABLE_NAME ($REFERENCE_NOTE_ID, $REFERENCE_TYPE, $REFERENCE_RECIPIENT_ID, $REFERENCE_THREAD_ID)
                SELECT
                  s.note_id,
                  s.type,
                  rec.${RecipientTable.ID},
                  (SELECT t.${ThreadTable.ID} FROM ${ThreadTable.TABLE_NAME} t WHERE t.${ThreadTable.RECIPIENT_ID} = rec.${RecipientTable.ID})
                FROM temp.$RESTORE_REFS_TABLE s
                  INNER JOIN ${RecipientTable.TABLE_NAME} rec ON
                    (s.group_id IS NOT NULL AND rec.${RecipientTable.GROUP_ID} = s.group_id) OR
                    (s.group_id IS NULL AND s.aci IS NOT NULL AND rec.${RecipientTable.ACI_COLUMN} = s.aci) OR
                    (s.group_id IS NULL AND s.aci IS NULL AND s.e164 IS NOT NULL AND rec.${RecipientTable.E164} = s.e164)
                WHERE s.note_id IN (SELECT $ID FROM $TABLE_NAME)
            """
          )
        } catch (e: android.database.SQLException) {
          // e.g. no snapshot, or a restored schema without these recipient columns. Keep notes, drop their links.
          Log.w(TAG, "[restoreAfterLegacyRestore] Could not re-link note references (${e.javaClass.simpleName}); removing links, keeping notes.")
          db.execSQL("DELETE FROM $REFERENCE_TABLE_NAME")
        }
      }
      db.execSQL("DROP TABLE IF EXISTS temp.$RESTORE_REFS_TABLE")

      if (SqlUtil.tableExists(db, FTS_TABLE_NAME)) {
        CREATE_FTS_TRIGGERS.forEach { db.execSQL(it) }
        db.execSQL("INSERT INTO $FTS_TABLE_NAME($FTS_TABLE_NAME) VALUES('rebuild')")
      } else {
        resetFtsTables(db)
      }
      Log.i(TAG, "[restoreAfterLegacyRestore] Notes kept; FTS triggers restored and index rebuilt.")
    }

    private fun isFtsError(e: SQLiteException): Boolean {
      val message = e.message ?: return false
      if (message.contains("syntax error")) return false
      return message.contains("fts5") || message.contains("vtable constructor failed") || message.contains(FTS_TABLE_NAME)
    }
  }

  /** All notes, newest edit first, with tags and references attached. */
  fun getAllNotes(): List<PetasosNote> {
    val notes = readableDatabase
      .query(TABLE_NAME, null, null, null, null, null, "$DATE_MODIFIED DESC")
      .readToList { cursor ->
        PetasosNote(
          id = cursor.requireLong(ID),
          title = cursor.requireNonNullString(TITLE),
          body = cursor.requireNonNullString(BODY),
          dateCreated = cursor.requireLong(DATE_CREATED),
          dateModified = cursor.requireLong(DATE_MODIFIED),
          tags = emptyList(),
          references = emptyList()
        )
      }

    if (notes.isEmpty()) {
      return notes
    }

    val tagsByNote: Map<Long, List<String>> = readableDatabase
      .query(TAG_TABLE_NAME, arrayOf(TAG_NOTE_ID, TAG_NAME), null, null, null, null, "$TAG_NAME COLLATE NOCASE ASC")
      .readToList { it.requireLong(TAG_NOTE_ID) to it.requireNonNullString(TAG_NAME) }
      .groupBy({ it.first }, { it.second })

    val referencesByNote: Map<Long, List<PetasosNoteReference>> = readableDatabase
      .query(REFERENCE_TABLE_NAME, null, null, null, null, null, "$REFERENCE_ID ASC")
      .readToList { cursor ->
        cursor.requireLong(REFERENCE_NOTE_ID) to PetasosNoteReference(
          type = PetasosNoteReference.Type.fromId(cursor.requireLong(REFERENCE_TYPE).toInt()),
          recipientId = RecipientId.from(cursor.requireLong(REFERENCE_RECIPIENT_ID)),
          threadId = cursor.requireLongOrNull(REFERENCE_THREAD_ID)
        )
      }
      .groupBy({ it.first }, { it.second })

    return notes.map { note ->
      note.copy(
        tags = tagsByNote[note.id] ?: emptyList(),
        references = referencesByNote[note.id] ?: emptyList()
      )
    }
  }

  /**
   * Note ids whose title or body match [query] (FTS5 prefix match) or that carry a tag matching it.
   * The query is never logged. Returns an empty set for a blank query.
   */
  fun searchNoteIds(query: String): Set<Long> {
    val ftsQuery = PetasosNoteText.toFtsQuery(query)
    if (ftsQuery.isEmpty()) {
      return emptySet()
    }

    val ftsIds = try {
      queryFtsIds(ftsQuery)
    } catch (e: SQLiteException) {
      if (!isFtsError(e)) throw e
      // Don't pass the exception: an FTS error message can echo query tokens.
      Log.w(TAG, "Notes FTS failed (${e.javaClass.simpleName}); rebuilding the notes index.")
      writableDatabase.withinTransaction { db -> resetFtsTables(db) }
      queryFtsIds(ftsQuery)
    }

    val tagPattern = "%" + PetasosNoteText.escapeLike(query.trim().removePrefix("#")) + "%"
    val tagIds = readableDatabase
      .query("SELECT DISTINCT $TAG_NOTE_ID FROM $TAG_TABLE_NAME WHERE $TAG_NAME LIKE ? ESCAPE '\\'", arrayOf<Any?>(tagPattern))
      .readToList { it.requireLong(TAG_NOTE_ID) }

    return ftsIds.toSet() + tagIds
  }

  private fun queryFtsIds(ftsQuery: String): List<Long> {
    return readableDatabase
      .query("SELECT rowid AS note_rowid FROM $FTS_TABLE_NAME WHERE $FTS_TABLE_NAME MATCH ? ORDER BY rank LIMIT 1000", arrayOf<Any?>(ftsQuery))
      .readToList { it.requireLong("note_rowid") }
  }

  /**
   * Inserts or updates a note together with its full set of tags and references.
   * @return the note id.
   */
  fun saveNote(noteId: Long?, title: String, body: String, tags: Collection<String>, references: Collection<PetasosNoteReference>): Long {
    return try {
      writeNote(noteId, title, body, tags, references)
    } catch (e: SQLiteException) {
      if (!isFtsError(e)) throw e
      Log.w(TAG, "Notes FTS failed on save; rebuilding the notes index.")
      writableDatabase.withinTransaction { db -> resetFtsTables(db) }
      writeNote(noteId, title, body, tags, references)
    }
  }

  private fun writeNote(noteId: Long?, title: String, body: String, tags: Collection<String>, references: Collection<PetasosNoteReference>): Long {
    val now = System.currentTimeMillis()
    val normalizedTags = PetasosNoteText.normalizeTags(tags)

    return writableDatabase.withinTransaction { db ->
      val id = if (noteId == null) {
        db.insert(
          TABLE_NAME,
          android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
          ContentValues().apply {
            put(TITLE, title)
            put(BODY, body)
            put(DATE_CREATED, now)
            put(DATE_MODIFIED, now)
          }
        )
      } else {
        db.update(
          TABLE_NAME,
          android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,
          ContentValues().apply {
            put(TITLE, title)
            put(BODY, body)
            put(DATE_MODIFIED, now)
          },
          "$ID = ?",
          SqlUtil.buildArgs(noteId)
        )
        noteId
      }

      db.delete(TAG_TABLE_NAME, "$TAG_NOTE_ID = ?", SqlUtil.buildArgs(id))
      for (tag in normalizedTags) {
        db.insert(
          TAG_TABLE_NAME,
          android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE,
          ContentValues().apply {
            put(TAG_NOTE_ID, id)
            put(TAG_NAME, tag)
          }
        )
      }

      db.delete(REFERENCE_TABLE_NAME, "$REFERENCE_NOTE_ID = ?", SqlUtil.buildArgs(id))
      for (reference in references.distinctBy { it.type to it.recipientId }) {
        db.insert(
          REFERENCE_TABLE_NAME,
          android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE,
          ContentValues().apply {
            put(REFERENCE_NOTE_ID, id)
            put(REFERENCE_TYPE, reference.type.id)
            put(REFERENCE_RECIPIENT_ID, reference.recipientId.toLong())
            if (reference.threadId != null) put(REFERENCE_THREAD_ID, reference.threadId) else putNull(REFERENCE_THREAD_ID)
          }
        )
      }

      Log.d(TAG, "Saved note $id (tags: ${normalizedTags.size}, references: ${references.size})")
      id
    }
  }

  /** Deletes a note. FTS5 secure-delete is enabled for this delete so the note's tokens are purged from the index. */
  fun deleteNote(noteId: Long) {
    writableDatabase.withFtsSecureDelete(FTS_TABLE_NAME) {
      writableDatabase.delete(REFERENCE_TABLE_NAME, "$REFERENCE_NOTE_ID = ?", SqlUtil.buildArgs(noteId))
      writableDatabase.delete(TAG_TABLE_NAME, "$TAG_NOTE_ID = ?", SqlUtil.buildArgs(noteId))
      writableDatabase.delete(TABLE_NAME, "$ID = ?", SqlUtil.buildArgs(noteId))
    }
    Log.d(TAG, "Deleted note $noteId")
  }

  /** Recent, unarchived chats (thread id + chat recipient), for linking a chat to a note. Ids only. */
  fun getRecentChats(limit: Int): List<Pair<Long, RecipientId>> {
    return readableDatabase
      .query(
        ThreadTable.TABLE_NAME,
        arrayOf(ThreadTable.ID, ThreadTable.RECIPIENT_ID),
        "${ThreadTable.ACTIVE} = 1 AND ${ThreadTable.ARCHIVED} = 0",
        null,
        null,
        null,
        "${ThreadTable.DATE} DESC",
        limit.toString()
      )
      .readToList { it.requireLong(ThreadTable.ID) to RecipientId.from(it.requireLong(ThreadTable.RECIPIENT_ID)) }
  }

  override fun remapRecipient(fromId: RecipientId, toId: RecipientId) {
    writableDatabase.withinTransaction { db ->
      db.execSQL(
        "UPDATE OR IGNORE $REFERENCE_TABLE_NAME SET $REFERENCE_RECIPIENT_ID = ? WHERE $REFERENCE_RECIPIENT_ID = ?",
        arrayOf<Any?>(toId.toLong(), fromId.toLong())
      )
      // Rows left behind were duplicates of an existing reference to the merged recipient.
      db.delete(REFERENCE_TABLE_NAME, "$REFERENCE_RECIPIENT_ID = ?", SqlUtil.buildArgs(fromId.toLong()))
    }
    Log.d(TAG, "Remapped note references from $fromId to $toId")
  }

  override fun onDeletedRecipient(recipientId: RecipientId) {
    val count = writableDatabase.delete(REFERENCE_TABLE_NAME, "$REFERENCE_RECIPIENT_ID = ?", SqlUtil.buildArgs(recipientId.toLong()))
    Log.d(TAG, "Removed $count note references for deleted recipient $recipientId")
  }

  override fun remapThread(fromId: Long, toId: Long) {
    writableDatabase.update(
      REFERENCE_TABLE_NAME,
      android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE,
      ContentValues().apply { put(REFERENCE_THREAD_ID, toId) },
      "$REFERENCE_THREAD_ID = ?",
      SqlUtil.buildArgs(fromId)
    )
  }

  override fun onDeletedGroupThread(threadId: Long) {
    // Keep the note and the chat reference (by recipient); only forget the stale thread id.
    writableDatabase.update(
      REFERENCE_TABLE_NAME,
      android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE,
      ContentValues().apply { putNull(REFERENCE_THREAD_ID) },
      "$REFERENCE_THREAD_ID = ?",
      SqlUtil.buildArgs(threadId)
    )
  }
}
