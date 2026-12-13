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
 * PETASOS: remember whether a captured outgoing message was read or only delivered,
 * and whether the conversation would force a time onto that bubble.
 * Safe if a fresh install already created the columns.
 */
@Suppress("ClassName")
object V341_AddPetasosChatCaptureReceipt : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    if (!columnExists(db, PetasosChatCaptureTable.MESSAGE_TABLE, PetasosChatCaptureTable.MESSAGE_RECEIPT)) {
      db.execSQL(
        "ALTER TABLE ${PetasosChatCaptureTable.MESSAGE_TABLE} ADD COLUMN ${PetasosChatCaptureTable.MESSAGE_RECEIPT} INTEGER NOT NULL DEFAULT 0"
      )
    }
    if (!columnExists(db, PetasosChatCaptureTable.MESSAGE_TABLE, PetasosChatCaptureTable.MESSAGE_FORCE_TIME)) {
      db.execSQL(
        "ALTER TABLE ${PetasosChatCaptureTable.MESSAGE_TABLE} ADD COLUMN ${PetasosChatCaptureTable.MESSAGE_FORCE_TIME} INTEGER NOT NULL DEFAULT 0"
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
