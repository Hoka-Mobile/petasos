/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.thoughtcrime.securesms.database.PetasosGroupReviewTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * PETASOS: local group reviews. Fresh installs create the same table from SignalDatabase.onCreate.
 */
@Suppress("ClassName")
object V342_AddPetasosGroupReview : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    PetasosGroupReviewTable.createAll(db)
  }
}
