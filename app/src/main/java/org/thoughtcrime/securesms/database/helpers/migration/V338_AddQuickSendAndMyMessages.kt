/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.thoughtcrime.securesms.database.QuickSendTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * PETASOS: quick-send lists and saved message templates, inside the encrypted database.
 */
@Suppress("ClassName")
object V338_AddQuickSendAndMyMessages : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    QuickSendTable.CREATE_TABLES.forEach { statement ->
      db.execSQL(statement)
    }
  }
}
