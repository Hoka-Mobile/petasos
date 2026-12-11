/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.thoughtcrime.securesms.database.QuickSendTable
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * PETASOS: saved messages keep every image, with its original type, so a resend matches the message.
 */
@Suppress("ClassName")
object V339_AddMyMessageMedia : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    QuickSendTable.CREATE_TABLES.forEach { statement ->
      db.execSQL(statement)
    }
    db.execSQL(
      """
        INSERT INTO ${QuickSendTable.MEDIA_TABLE} (
          ${QuickSendTable.MEDIA_TEMPLATE_ID},
          ${QuickSendTable.MEDIA_SORT},
          ${QuickSendTable.MEDIA_TYPE},
          ${QuickSendTable.MEDIA_BYTES}
        )
        SELECT ${QuickSendTable.ID}, 0, 'image/jpeg', ${QuickSendTable.IMAGE}
        FROM ${QuickSendTable.TEMPLATE_TABLE}
        WHERE ${QuickSendTable.IMAGE} IS NOT NULL
          AND ${QuickSendTable.ID} NOT IN (
            SELECT ${QuickSendTable.MEDIA_TEMPLATE_ID} FROM ${QuickSendTable.MEDIA_TABLE}
          )
      """.trimIndent()
    )
  }
}