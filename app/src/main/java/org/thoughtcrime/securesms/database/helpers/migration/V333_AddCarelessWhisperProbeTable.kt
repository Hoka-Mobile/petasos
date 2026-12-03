/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.thoughtcrime.securesms.database.CarelessWhisperProbeTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * PETASOS: Adds the encrypted, append-only Careless Whisper probe event log.
 * If another fork lane also claims V333, renumber whichever merges second.
 */
@Suppress("ClassName")
object V333_AddCarelessWhisperProbeTable : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    db.execSQL(CarelessWhisperProbeTable.CREATE_TABLE)
    for (statement in CarelessWhisperProbeTable.CREATE_INDEXES) {
      db.execSQL(statement)
    }
  }
}
