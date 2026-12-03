/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.thoughtcrime.securesms.database.PetasosChatCaptureTable

class FullBackupExporterChatCaptureTest {

  @Test
  fun `every chat capture content table is content-blocklisted`() {
    for (table in PetasosChatCaptureTable.CONTENT_TABLES) {
      assertTrue("$table must be in TABLE_CONTENT_BLOCKLIST", FullBackupExporter.TABLE_CONTENT_BLOCKLIST.contains(table))
    }
  }

  @Test
  fun `chat capture tables are not dropped on restore`() {
    for (table in PetasosChatCaptureTable.CONTENT_TABLES) {
      assertFalse(FullBackupImporter.shouldDropTable(table, false))
      assertFalse(FullBackupImporter.shouldDropTable(table, true))
    }
  }

  @Test
  fun `chat capture inserts from a backup are ignored`() {
    assertTrue(FullBackupImporter.shouldIgnoreStatement("INSERT INTO petasos_chat_capture VALUES (?,?,?,?,?)"))
    assertTrue(FullBackupImporter.shouldIgnoreStatement("INSERT INTO petasos_chat_capture_message VALUES (?,?,?)"))
  }
}
