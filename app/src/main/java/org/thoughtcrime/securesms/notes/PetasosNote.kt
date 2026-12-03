/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.notes

import org.signal.core.models.recipients.RecipientId

/**
 * A private, on-device note. Never sent, synced, uploaded or exported.
 *
 * [toString] is redacted on purpose so a note can never end up in a log by accident.
 */
data class PetasosNote(
  val id: Long,
  val title: String,
  val body: String,
  val dateCreated: Long,
  val dateModified: Long,
  val tags: List<String>,
  val references: List<PetasosNoteReference>
) {
  override fun toString(): String {
    return "PetasosNote(id=$id, titleLength=${title.length}, bodyLength=${body.length}, tags=${tags.size}, references=${references.size})"
  }
}

/**
 * A link from a note to a person or a chat. Only ids are stored; names are resolved when displayed.
 *
 * For [Type.CHAT], [recipientId] is the chat's recipient (a person, a group, or Note to Self) and [threadId] is the
 * thread at the time it was linked. The thread id can go stale if a chat is deleted, so callers open the chat by recipient.
 */
data class PetasosNoteReference(
  val type: Type,
  val recipientId: RecipientId,
  val threadId: Long?
) {
  enum class Type(val id: Int) {
    PERSON(0),
    CHAT(1);

    companion object {
      fun fromId(id: Int): Type = entries.firstOrNull { it.id == id } ?: PERSON
    }
  }
}
