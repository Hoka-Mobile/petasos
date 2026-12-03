/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.thoughtcrime.securesms.database.PetasosNotesTable

/**
 * PETASOS: a legacy (.backup) restore keeps on-device notes and never imports note schema or rows.
 */
class FullBackupImporterNotesTest {

  private val notesTables = listOf(
    "petasos_note",
    "petasos_note_reference",
    "petasos_note_tag",
    "petasos_note_fts",
    "petasos_note_fts_data",
    "petasos_note_fts_idx",
    "petasos_note_fts_content",
    "petasos_note_fts_docsize",
    "petasos_note_fts_config"
  )

  @Test
  fun `notes tables are never dropped on restore`() {
    for (table in notesTables) {
      assertFalse("$table must be kept", FullBackupImporter.shouldDropTable(table, false))
      assertFalse("$table must be kept", FullBackupImporter.shouldDropTable(table, true))
    }
  }

  @Test
  fun `every notes content table is protected`() {
    for (table in PetasosNotesTable.CONTENT_TABLES) {
      assertFalse(FullBackupImporter.shouldDropTable(table, false))
    }
  }

  @Test
  fun `other tables are still dropped and key tables follow excludeKeyTables`() {
    assertTrue(FullBackupImporter.shouldDropTable("message", false))
    assertTrue(FullBackupImporter.shouldDropTable("recipient", true))
    assertTrue(FullBackupImporter.shouldDropTable("one_time_prekeys", false))
    assertFalse(FullBackupImporter.shouldDropTable("one_time_prekeys", true))
  }

  @Test
  fun `note row inserts from a backup are ignored`() {
    assertTrue(FullBackupImporter.shouldIgnoreStatement("INSERT INTO petasos_note VALUES (?,?,?,?,?)"))
    assertTrue(FullBackupImporter.shouldIgnoreStatement("INSERT INTO petasos_note_reference VALUES (?,?,?,?,?)"))
    assertTrue(FullBackupImporter.shouldIgnoreStatement("INSERT INTO petasos_note_tag VALUES (?,?,?)"))
    assertTrue(FullBackupImporter.shouldIgnoreStatement("INSERT INTO petasos_note_fts_data VALUES (?,?)"))
  }

  @Test
  fun `notes schema, fts, index and trigger statements from a backup are ignored`() {
    assertTrue(FullBackupImporter.shouldIgnoreStatement("CREATE TABLE petasos_note (_id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, body TEXT)"))
    assertTrue(FullBackupImporter.shouldIgnoreStatement("CREATE VIRTUAL TABLE petasos_note_fts USING fts5(title, body, content=petasos_note, content_rowid=_id)"))
    assertTrue(FullBackupImporter.shouldIgnoreStatement("CREATE INDEX petasos_note_tag_name_index ON petasos_note_tag (tag)"))
    assertTrue(FullBackupImporter.shouldIgnoreStatement("CREATE TRIGGER petasos_note_ai AFTER INSERT ON petasos_note BEGIN SELECT 1; END"))
    assertTrue(FullBackupImporter.shouldIgnoreStatement("DROP TABLE IF EXISTS PETASOS_NOTE"))
  }

  @Test
  fun `ordinary backup statements are still applied`() {
    assertFalse(FullBackupImporter.shouldIgnoreStatement("INSERT INTO message VALUES (?,?,?)"))
    assertFalse(FullBackupImporter.shouldIgnoreStatement("CREATE TABLE recipient (_id INTEGER PRIMARY KEY)"))
    assertFalse(FullBackupImporter.shouldIgnoreStatement("CREATE TRIGGER message_ai AFTER INSERT ON message BEGIN SELECT 1; END"))
  }
}
