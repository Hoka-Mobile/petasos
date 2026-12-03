/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PetasosNoteTextTest {

  @Test
  fun `fts query quotes and prefixes each token`() {
    assertEquals("\"pick\"* \"up\"*", PetasosNoteText.toFtsQuery("  pick   up "))
  }

  @Test
  fun `fts query escapes quotes and strips hash`() {
    assertEquals("\"\"\"hi\"\"\"*", PetasosNoteText.toFtsQuery("\"hi\""))
    assertEquals("\"work\"*", PetasosNoteText.toFtsQuery("#work"))
  }

  @Test
  fun `blank query gives empty fts query`() {
    assertEquals("", PetasosNoteText.toFtsQuery("   "))
  }

  @Test
  fun `tags are normalized and de-duplicated case-insensitively`() {
    assertEquals(listOf("Work", "family-trip"), PetasosNoteText.normalizeTags(listOf(" #Work", "work", "family trip", " ", "#")))
  }

  @Test
  fun `blank tag is null`() {
    assertNull(PetasosNoteText.normalizeTag("  # "))
  }

  @Test
  fun `tag input splits on commas`() {
    assertEquals(listOf("a", "b-c"), PetasosNoteText.parseTagInput("a, #b c,,"))
  }

  @Test
  fun `like wildcards are escaped`() {
    assertEquals("50\\%\\_off\\\\", PetasosNoteText.escapeLike("50%_off\\"))
  }

  @Test
  fun `toString never contains the body`() {
    val note = PetasosNote(1, "secret title", "secret body", 0, 0, listOf("tag"), emptyList())
    org.junit.Assert.assertFalse(note.toString().contains("secret"))
  }
}
