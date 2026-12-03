/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.notes

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.notes.PetasosNotesRepository.PickerEntry
import java.util.Locale

/**
 * State holder for the Notes screen (list + editor + link picker).
 *
 * Never logs note titles, bodies, tags, or queries.
 */
class PetasosNotesViewModel(
  private val repository: PetasosNotesRepository,
  private val scopeRecipientId: RecipientId?,
  private val scopeThreadId: Long?
) : ViewModel() {

  companion object {
    private val TAG = Log.tag(PetasosNotesViewModel::class.java)
    private const val SEARCH_DEBOUNCE_MS = 150L
  }

  private val internalState = MutableStateFlow(
    NotesState(
      scopedToChat = scopeRecipientId != null,
      hasChatScope = scopeRecipientId != null
    )
  )
  val state: StateFlow<NotesState> = internalState.asStateFlow()

  private var allNotes: List<PetasosNote> = emptyList()
  private var names: Map<RecipientId, PickerEntry> = emptyMap()
  private var ftsMatches: Set<Long>? = null
  private var searchJob: Job? = null
  private var pickerJob: Job? = null
  private var session = EditorSession()

  init {
    reload()
  }

  fun reload() {
    viewModelScope.launch {
      allNotes = repository.getNotes()
      names = repository.resolveNames(allNotes.flatMap { note -> note.references.map { it.recipientId } } + listOfNotNull(scopeRecipientId))
      val query = internalState.value.query
      ftsMatches = if (query.isBlank()) null else repository.searchNoteIds(query)
      publishList()
    }
  }

  fun onQueryChanged(query: String) {
    internalState.update { it.copy(query = query) }
    searchJob?.cancel()
    if (query.isBlank()) {
      ftsMatches = null
      publishList()
      return
    }
    searchJob = viewModelScope.launch {
      delay(SEARCH_DEBOUNCE_MS)
      ftsMatches = repository.searchNoteIds(query)
      publishList()
    }
  }

  fun onTagSelected(tag: String?) {
    internalState.update { it.copy(selectedTag = tag) }
    publishList()
  }

  fun onChatScopeChanged(scoped: Boolean) {
    internalState.update { it.copy(scopedToChat = scoped) }
    publishList()
  }

  private fun publishList() {
    val current = internalState.value
    val query = current.query.trim()
    val selectedTag = current.selectedTag

    val filtered = allNotes.filter { note ->
      val inScope = !current.scopedToChat || scopeRecipientId == null || note.references.any { it.recipientId == scopeRecipientId }
      val hasTag = selectedTag == null || note.tags.any { it.equals(selectedTag, ignoreCase = true) }
      val matches = query.isEmpty() ||
        ftsMatches?.contains(note.id) == true ||
        note.references.any { reference -> names[reference.recipientId]?.name?.contains(query, ignoreCase = true) == true }
      inScope && hasTag && matches
    }

    val allTags = allNotes
      .flatMap { it.tags }
      .groupBy { it.lowercase(Locale.ROOT) }
      .map { (_, spellings) -> spellings.first() }
      .sortedBy { it.lowercase(Locale.ROOT) }

    internalState.update {
      it.copy(
        loading = false,
        notes = filtered.map { note -> NoteListItem(note, note.references.map { reference -> linkedEntry(reference) }) },
        totalCount = allNotes.size,
        allTags = allTags,
        selectedTag = if (selectedTag != null && allTags.none { tag -> tag.equals(selectedTag, ignoreCase = true) }) null else selectedTag,
        scopeName = scopeRecipientId?.let { id -> names[id]?.name }
      )
    }
  }

  private fun linkedEntry(reference: PetasosNoteReference): PickerEntry {
    val resolved = names[reference.recipientId]
    return PickerEntry(reference = reference, name = resolved?.name ?: "", isGroup = resolved?.isGroup ?: false)
  }

  // Editor

  fun onCreateNote() {
    session = EditorSession()
    val initialLinks = if (scopeRecipientId != null) {
      val resolved = names[scopeRecipientId]
      listOf(
        PickerEntry(
          reference = PetasosNoteReference(PetasosNoteReference.Type.CHAT, scopeRecipientId, scopeThreadId),
          name = resolved?.name ?: "",
          isGroup = resolved?.isGroup ?: false
        )
      )
    } else {
      emptyList()
    }
    internalState.update { it.copy(editor = EditorState(noteId = null, title = "", body = "", tags = emptyList(), links = initialLinks)) }
  }

  fun onOpenNote(noteId: Long) {
    session = EditorSession()
    val note = allNotes.firstOrNull { it.id == noteId } ?: return
    internalState.update {
      it.copy(editor = EditorState(noteId = note.id, title = note.title, body = note.body, tags = note.tags, links = note.references.map { reference -> linkedEntry(reference) }))
    }
  }

  fun onTitleChanged(title: String) = updateEditor { it.copy(title = title, dirty = true) }
  fun onBodyChanged(body: String) = updateEditor { it.copy(body = body, dirty = true) }
  fun onTagInputChanged(input: String) = updateEditor { it.copy(tagInput = input) }

  fun onAddTagsFromInput() = updateEditor { editor ->
    val added = PetasosNoteText.parseTagInput(editor.tagInput)
    editor.copy(tags = PetasosNoteText.normalizeTags(editor.tags + added), tagInput = "", dirty = editor.dirty || added.isNotEmpty())
  }

  fun onRemoveTag(tag: String) = updateEditor { it.copy(tags = it.tags - tag, dirty = true) }

  fun onRemoveLink(entry: PickerEntry) = updateEditor { editor ->
    editor.copy(links = editor.links.filterNot { it.reference.type == entry.reference.type && it.reference.recipientId == entry.reference.recipientId }, dirty = true)
  }

  fun onAddLink(entry: PickerEntry) {
    updateEditor { editor ->
      val exists = editor.links.any { it.reference.type == entry.reference.type && it.reference.recipientId == entry.reference.recipientId }
      if (exists) editor else editor.copy(links = editor.links + entry, dirty = true)
    }
    names = names + (entry.reference.recipientId to entry)
    onDismissPicker()
  }

  /** Saves (if needed) and closes the editor. A new note with no content is discarded. */
  fun onCloseEditor() {
    val editor = internalState.value.editor ?: return
    val withPendingTags = if (editor.tagInput.isNotBlank()) {
      editor.copy(tags = PetasosNoteText.normalizeTags(editor.tags + PetasosNoteText.parseTagInput(editor.tagInput)), dirty = true)
    } else {
      editor
    }
    internalState.update { it.copy(editor = null, picker = null) }

    val closingSession = session
    val isEmpty = withPendingTags.title.isBlank() && withPendingTags.body.isBlank()
    viewModelScope.launch {
      closingSession.saveJob?.join()
      val noteId = withPendingTags.noteId ?: closingSession.savedNewNoteId

      if (isEmpty && noteId == null) {
        return@launch
      }
      if (!withPendingTags.dirty && noteId != null) {
        reload()
        return@launch
      }

      if (isEmpty && noteId != null) {
        repository.deleteNote(noteId)
      } else {
        repository.saveNote(
          noteId = noteId,
          title = withPendingTags.title.trim(),
          body = withPendingTags.body,
          tags = withPendingTags.tags,
          references = withPendingTags.links.map { it.reference }
        )
      }
      reload()
    }
  }

  /** Saves a dirty editor without closing it (e.g. when the app goes to the background). */
  fun onSaveInPlace() {
    val editor = internalState.value.editor ?: return
    if (!editor.dirty || (editor.title.isBlank() && editor.body.isBlank())) return
    updateEditor { it.copy(dirty = false) }
    launchSave(editor)
  }

  /**
   * PETASOS: explicit Save from the editor top bar. Folds in a typed-but-not-added tag, saves through
   * the same path as autosave, keeps the editor open on the same note, and refreshes the list.
   * A note with no title and no body is not saved (same rule as autosave).
   */
  fun onSave() {
    val editor = internalState.value.editor ?: return
    val toSave = if (editor.tagInput.isNotBlank()) {
      editor.copy(tags = PetasosNoteText.normalizeTags(editor.tags + PetasosNoteText.parseTagInput(editor.tagInput)), tagInput = "", dirty = true)
    } else {
      editor
    }
    if (toSave.title.isBlank() && toSave.body.isBlank()) return
    updateEditor { it.copy(tags = toSave.tags, tagInput = "", dirty = false) }
    launchSave(toSave)
  }

  private fun launchSave(editor: EditorState) {
    val savingSession = session
    val previous = savingSession.saveJob
    savingSession.saveJob = viewModelScope.launch {
      previous?.join()
      val id = repository.saveNote(
        noteId = editor.noteId ?: savingSession.savedNewNoteId,
        title = editor.title.trim(),
        body = editor.body,
        tags = editor.tags,
        references = editor.links.map { it.reference }
      )
      if (editor.noteId == null) savingSession.savedNewNoteId = id
      // Keep the open editor on this note's id, so a later Save/close updates it rather than inserting again.
      if (session === savingSession) {
        updateEditor { if (it.noteId == null) it.copy(noteId = id) else it }
      }
      allNotes = repository.getNotes()
      names = repository.resolveNames(allNotes.flatMap { note -> note.references.map { it.recipientId } } + listOfNotNull(scopeRecipientId))
      publishList()
    }
  }

  fun onRequestDelete() = internalState.update { it.copy(confirmDelete = true) }
  fun onCancelDelete() = internalState.update { it.copy(confirmDelete = false) }

  fun onConfirmDelete() {
    val editorNoteId = internalState.value.editor?.noteId
    internalState.update { it.copy(editor = null, picker = null, confirmDelete = false) }
    val deletingSession = session
    viewModelScope.launch {
      deletingSession.saveJob?.join()
      val noteId = editorNoteId ?: deletingSession.savedNewNoteId
      if (noteId == null) return@launch
      repository.deleteNote(noteId)
      reload()
    }
  }

  private fun updateEditor(transform: (EditorState) -> EditorState) {
    internalState.update { state -> state.editor?.let { state.copy(editor = transform(it)) } ?: state }
  }

  // Link picker

  fun onShowPicker() {
    internalState.update { it.copy(picker = PickerState()) }
    loadPicker()
  }

  fun onDismissPicker() {
    pickerJob?.cancel()
    internalState.update { it.copy(picker = null) }
  }

  fun onPickerModeChanged(mode: PetasosNoteReference.Type) {
    internalState.update { state -> state.picker?.let { state.copy(picker = it.copy(mode = mode, loading = true)) } ?: state }
    loadPicker()
  }

  fun onPickerQueryChanged(query: String) {
    internalState.update { state -> state.picker?.let { state.copy(picker = it.copy(query = query)) } ?: state }
    loadPicker(debounce = true)
  }

  private fun loadPicker(debounce: Boolean = false) {
    pickerJob?.cancel()
    pickerJob = viewModelScope.launch {
      if (debounce) delay(SEARCH_DEBOUNCE_MS)
      val picker = internalState.value.picker ?: return@launch
      val results = when (picker.mode) {
        PetasosNoteReference.Type.CHAT -> repository.getChatCandidates(picker.query)
        PetasosNoteReference.Type.PERSON -> repository.getPeopleCandidates(picker.query)
      }
      internalState.update { state -> state.picker?.let { state.copy(picker = it.copy(results = results, loading = false)) } ?: state }
    }
  }

  suspend fun createOpenChatIntent(reference: PetasosNoteReference): Intent {
    Log.d(TAG, "Opening a linked chat from notes.")
    return repository.createOpenChatIntent(reference)
  }

  /** One open-editor session, so a background save can never attach to a different note. */
  private class EditorSession {
    var saveJob: Job? = null
    var savedNewNoteId: Long? = null
  }

  data class NotesState(
    val loading: Boolean = true,
    val notes: List<NoteListItem> = emptyList(),
    val totalCount: Int = 0,
    val allTags: List<String> = emptyList(),
    val query: String = "",
    val selectedTag: String? = null,
    val hasChatScope: Boolean = false,
    val scopedToChat: Boolean = false,
    val scopeName: String? = null,
    val editor: EditorState? = null,
    val picker: PickerState? = null,
    val confirmDelete: Boolean = false
  ) {
    override fun toString(): String = "NotesState(loading=$loading, notes=${notes.size}, editorOpen=${editor != null}, pickerOpen=${picker != null})"
  }

  data class NoteListItem(
    val note: PetasosNote,
    val links: List<PickerEntry>
  )

  data class EditorState(
    val noteId: Long?,
    val title: String,
    val body: String,
    val tags: List<String>,
    val links: List<PickerEntry>,
    val tagInput: String = "",
    val dirty: Boolean = false
  ) {
    override fun toString(): String = "EditorState(noteId=$noteId, dirty=$dirty)"
  }

  data class PickerState(
    val mode: PetasosNoteReference.Type = PetasosNoteReference.Type.CHAT,
    val query: String = "",
    val results: List<PickerEntry> = emptyList(),
    val loading: Boolean = true
  ) {
    override fun toString(): String = "PickerState(mode=$mode, results=${results.size}, loading=$loading)"
  }
}
