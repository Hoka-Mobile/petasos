/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import org.thoughtcrime.securesms.database.NotificationProfileTables
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * PETASOS: keywords that notify for a group message while a notification profile is on.
 */
@Suppress("ClassName")
object V337_AddNotificationProfileKeywords : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    val table = NotificationProfileTables.NotificationProfileTable.TABLE_NAME
    val column = NotificationProfileTables.NotificationProfileTable.KEYWORDS
    if (!columnExists(db, table, column)) {
      db.execSQL("ALTER TABLE $table ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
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
