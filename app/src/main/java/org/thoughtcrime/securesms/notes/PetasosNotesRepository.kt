/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.notes

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.requireString
import org.thoughtcrime.securesms.conversation.ConversationIntents
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Data access for Petasos notes. All work happens off the main thread.
 *
 * This repository deliberately has no dependency on any message sending, sharing, sync or upload code:
 * notes can be read, written, searched, and deleted locally, and can open a chat, but can never be sent anywhere.
 */
class PetasosNotesRepository(private val context: Context) {

  suspend fun getNotes(): List<PetasosNote> = withContext(Dispatchers.IO) {
    SignalDatabase.petasosNotes.getAllNotes()
  }

  suspend fun searchNoteIds(query: String): Set<Long> = withContext(Dispatchers.IO) {
    SignalDatabase.petasosNotes.searchNoteIds(query)
  }

  suspend fun saveNote(noteId: Long?, title: String, body: String, tags: List<String>, references: List<PetasosNoteReference>): Long = withContext(Dispatchers.IO) {
    SignalDatabase.petasosNotes.saveNote(noteId, title, body, tags, references)
  }

  suspend fun deleteNote(noteId: Long) = withContext(Dispatchers.IO) {
    SignalDatabase.petasosNotes.deleteNote(noteId)
  }

  /** Resolves display names for the given recipients. Names stay in memory and are never written to the notes tables. */
  suspend fun resolveNames(ids: Collection<RecipientId>): Map<RecipientId, PickerEntry> = withContext(Dispatchers.IO) {
    ids.distinct().associateWith { id -> toEntry(Recipient.resolved(id), PetasosNoteReference.Type.PERSON, null) }
  }

  /** Recent chats to link, filtered by [query] on display name in memory. */
  suspend fun getChatCandidates(query: String): List<PickerEntry> = withContext(Dispatchers.IO) {
    SignalDatabase.petasosNotes.getRecentChats(limit = 200)
      .map { (threadId, recipientId) -> toEntry(Recipient.resolved(recipientId), PetasosNoteReference.Type.CHAT, threadId) }
      .filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
      .take(100)
  }

  /** People to link: contacts matching [query], or people from recent 1:1 chats when the query is blank. */
  suspend fun getPeopleCandidates(query: String): List<PickerEntry> = withContext(Dispatchers.IO) {
    val ids: List<RecipientId> = if (query.isBlank()) {
      SignalDatabase.petasosNotes.getRecentChats(limit = 200).map { it.second }
    } else {
      val result = ArrayList<RecipientId>()
      SignalDatabase.recipients.queryAllContacts(query.trim(), RecipientTable.IncludeSelfMode.Exclude)?.use { cursor ->
        while (cursor.moveToNext()) {
          val id = cursor.requireString(RecipientTable.ID) ?: continue
          result += RecipientId.from(id)
        }
      }
      result
    }

    ids.distinct()
      .map { Recipient.resolved(it) }
      .filter { !it.isGroup && !it.isSelf }
      .map { toEntry(it, PetasosNoteReference.Type.PERSON, null) }
      .take(100)
  }

  /** Builds an intent that opens (never sends to) the chat for a reference. */
  suspend fun createOpenChatIntent(reference: PetasosNoteReference): Intent = withContext(Dispatchers.IO) {
    val existingThreadId = SignalDatabase.threads.getThreadIdIfExistsFor(reference.recipientId)
    val threadId = if (existingThreadId > 0) existingThreadId else (reference.threadId ?: -1L)
    ConversationIntents.createBuilderSync(context, reference.recipientId, threadId).build()
  }

  private fun toEntry(recipient: Recipient, type: PetasosNoteReference.Type, threadId: Long?): PickerEntry {
    return PickerEntry(
      reference = PetasosNoteReference(type = type, recipientId = recipient.id, threadId = threadId),
      name = recipient.getDisplayName(context),
      isGroup = recipient.isGroup
    )
  }

  /** A person or chat that can be linked to a note, with its display name (in memory only). */
  data class PickerEntry(
    val reference: PetasosNoteReference,
    val name: String,
    val isGroup: Boolean
  )
}
