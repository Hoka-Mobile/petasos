/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.thoughtcrime.securesms.database.PetasosNotesTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * PETASOS: Adds the on-device notes tables (notes, tags, person/chat references) and their FTS5 index.
 * All statements are idempotent (IF NOT EXISTS), so this is safe when:
 * - a database at 333 (Privacy's Careless Whisper probe, V333_AddCarelessWhisperProbeTable) upgrades to 334
 * - this runs again after a restore that lowered the user_version below 334
 * Fresh installs do not run this migration. SignalDatabase.onCreate creates the same tables, indexes,
 * FTS virtual table and triggers with the same IF NOT EXISTS statements.
 *
 * Version 333 is Privacy's probe table. Do not reuse 333 for notes.
 */
@Suppress("ClassName")
object V334_AddPetasosNotesTables : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    PetasosNotesTable.createAll(db)
  }
}
