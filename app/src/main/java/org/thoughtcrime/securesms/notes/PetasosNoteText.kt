/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.notes

import java.util.Locale

/**
 * Pure text helpers for notes. No Android dependencies so they can be unit tested on the JVM.
 */
object PetasosNoteText {

  const val MAX_TAG_LENGTH = 32

  /**
   * Turns a user query into an FTS5 MATCH expression, using the same approach as SearchTable:
   * split on whitespace, quote each token (escaping quotes), and make it a prefix query.
   */
  fun toFtsQuery(query: String): String {
    return query
      .split(Regex("\\s+"))
      .map { it.trim().removePrefix("#") }
      .filter { it.isNotEmpty() }
      .joinToString(separator = " ") { "\"" + it.replace("\"", "\"\"") + "\"*" }
  }

  /** Escapes LIKE wildcards for use with `ESCAPE '\'`. */
  fun escapeLike(value: String): String {
    return value
      .replace("\\", "\\\\")
      .replace("%", "\\%")
      .replace("_", "\\_")
  }

  /** Normalizes one tag: trims, drops a leading '#', collapses inner whitespace to '-', caps the length. Returns null if blank. */
  fun normalizeTag(raw: String): String? {
    val cleaned = raw.trim().removePrefix("#").trim().replace(Regex("\\s+"), "-").take(MAX_TAG_LENGTH)
    return cleaned.ifEmpty { null }
  }

  /** Normalizes and de-duplicates tags case-insensitively, keeping the first spelling. */
  fun normalizeTags(raw: Collection<String>): List<String> {
    val seen = HashSet<String>()
    val result = ArrayList<String>()
    for (tag in raw) {
      val normalized = normalizeTag(tag) ?: continue
      if (seen.add(normalized.lowercase(Locale.ROOT))) {
        result += normalized
      }
    }
    return result
  }

  /** Splits free text typed into the tag field ("work, #family trip") into tags. */
  fun parseTagInput(input: String): List<String> {
    return normalizeTags(input.split(','))
  }
}
