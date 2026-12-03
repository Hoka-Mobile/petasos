/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.thoughtcrime.securesms.database.PetasosChatCaptureTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * PETASOS: local chat-capture snapshots (messages, reactions, copied images).
 * Idempotent IF NOT EXISTS. Fresh installs create the same tables from SignalDatabase.onCreate.
 */
@Suppress("ClassName")
object V335_AddPetasosChatCaptureTables : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    PetasosChatCaptureTable.createAll(db)
  }
}
