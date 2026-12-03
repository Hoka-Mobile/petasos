/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import org.thoughtcrime.securesms.database.PetasosChatCaptureTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * PETASOS: persist whether a captured row is a Signal update event (left, renamed, banned, …)
 * so replay can render it as a centered status line instead of a bubble.
 * Safe if V335 already created the column via the current CREATE_TABLES.
 */
@Suppress("ClassName")
object V336_AddPetasosChatCaptureUpdateColumn : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    if (!columnExists(db, PetasosChatCaptureTable.MESSAGE_TABLE, PetasosChatCaptureTable.MESSAGE_UPDATE)) {
      db.execSQL(
        "ALTER TABLE ${PetasosChatCaptureTable.MESSAGE_TABLE} ADD COLUMN ${PetasosChatCaptureTable.MESSAGE_UPDATE} INTEGER NOT NULL DEFAULT 0"
      )
    }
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
