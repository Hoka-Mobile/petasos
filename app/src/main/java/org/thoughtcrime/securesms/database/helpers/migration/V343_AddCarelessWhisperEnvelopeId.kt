/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import org.thoughtcrime.securesms.database.CarelessWhisperProbeTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * Stores the server-assigned envelope id used to distinguish redelivery from sender timestamp reuse.
 */
@Suppress("ClassName")
object V343_AddCarelessWhisperEnvelopeId : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    if (!columnExists(db, CarelessWhisperProbeTable.TABLE_NAME, CarelessWhisperProbeTable.ENVELOPE_ID)) {
      db.execSQL(
        "ALTER TABLE ${CarelessWhisperProbeTable.TABLE_NAME} ADD COLUMN ${CarelessWhisperProbeTable.ENVELOPE_ID} TEXT DEFAULT NULL"
      )
    }
    db.execSQL(
      "CREATE INDEX IF NOT EXISTS careless_whisper_probe_envelope_id_index ON ${CarelessWhisperProbeTable.TABLE_NAME} (${CarelessWhisperProbeTable.RECIPIENT_ID}, ${CarelessWhisperProbeTable.ENVELOPE_ID})"
    )
  }

  private fun columnExists(db: SupportSQLiteDatabase, table: String, column: String): Boolean {
    db.query("PRAGMA table_info($table)", arrayOf()).use { cursor ->
      val nameColumnIndex = cursor.getColumnIndexOrThrow("name")
      while (cursor.moveToNext()) {
        if (cursor.getString(nameColumnIndex) == column) {
          return true
        }
      }
    }
    return false
  }
}
