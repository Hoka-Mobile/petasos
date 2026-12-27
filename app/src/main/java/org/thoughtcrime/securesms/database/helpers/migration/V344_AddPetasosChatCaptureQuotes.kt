/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import org.thoughtcrime.securesms.database.PetasosChatCaptureTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

@Suppress("ClassName")
object V344_AddPetasosChatCaptureQuotes : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    addColumnIfMissing(db, PetasosChatCaptureTable.MESSAGE_QUOTE_AUTHOR)
    addColumnIfMissing(db, PetasosChatCaptureTable.MESSAGE_QUOTE_BODY)
  }

  private fun addColumnIfMissing(db: SupportSQLiteDatabase, column: String) {
    db.query("PRAGMA table_info(${PetasosChatCaptureTable.MESSAGE_TABLE})", arrayOf()).use { cursor ->
      val nameIndex = cursor.getColumnIndexOrThrow("name")
      while (cursor.moveToNext()) {
        if (cursor.getString(nameIndex) == column) return
      }
    }
    db.execSQL("ALTER TABLE ${PetasosChatCaptureTable.MESSAGE_TABLE} ADD COLUMN $column TEXT")
  }
}
