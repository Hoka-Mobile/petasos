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
 * PETASOS: on-device notes must never have their contents written to a local backup.
 */
class FullBackupExporterNotesTest {

  @Test
  fun `every notes content table is content-blocklisted`() {
    for (table in PetasosNotesTable.CONTENT_TABLES) {
      assertTrue("$table must be in TABLE_CONTENT_BLOCKLIST", FullBackupExporter.TABLE_CONTENT_BLOCKLIST.contains(table))
    }
  }

  @Test
  fun `notes content tables include note, reference, tag and fts tables`() {
    assertTrue(PetasosNotesTable.CONTENT_TABLES.contains("petasos_note"))
    assertTrue(PetasosNotesTable.CONTENT_TABLES.contains("petasos_note_reference"))
    assertTrue(PetasosNotesTable.CONTENT_TABLES.contains("petasos_note_tag"))
    assertTrue(PetasosNotesTable.CONTENT_TABLES.contains("petasos_note_fts"))
  }

  @Test
  fun `notes fts shadow tables are not exported`() {
    for (suffix in listOf("_data", "_idx", "_content", "_docsize", "_config")) {
      assertFalse(FullBackupExporter.isTableAllowed(PetasosNotesTable.FTS_TABLE_NAME + suffix))
    }
  }

  @Test
  fun `notes tables keep their schema in the backup`() {
    assertTrue(FullBackupExporter.isTableAllowed(PetasosNotesTable.TABLE_NAME))
    assertTrue(FullBackupExporter.isTableAllowed(PetasosNotesTable.FTS_TABLE_NAME))
  }
}
