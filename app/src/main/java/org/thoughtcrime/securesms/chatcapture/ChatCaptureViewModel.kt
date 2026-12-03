/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.chatcapture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.signal.core.util.logging.Log

class ChatCaptureViewModel(
  private val repository: ChatCaptureRepository
) : ViewModel() {

  companion object {
    private val TAG = Log.tag(ChatCaptureViewModel::class.java)
  }

  private val internal = MutableStateFlow(State())
  val state: StateFlow<State> = internal.asStateFlow()

  init {
    reload()
  }

  fun reload() {
    viewModelScope.launch {
      internal.update { it.copy(loading = true) }
      val items = repository.listCaptures()
      internal.update { it.copy(loading = false, items = items) }
    }
  }

  fun open(id: Long) {
    viewModelScope.launch {
      val capture = repository.getCapture(id)
      if (capture == null) {
        Log.w(TAG, "Missing capture id=$id")
        reload()
      } else {
        internal.update { it.copy(open = capture) }
      }
    }
  }

  fun close() {
    internal.update { it.copy(open = null) }
  }

  fun setQuery(query: String) {
    internal.update { it.copy(query = query) }
  }

  fun requestDelete(id: Long) {
    internal.update { it.copy(pendingDeleteId = id) }
  }

  fun cancelDelete() {
    internal.update { it.copy(pendingDeleteId = null) }
  }

  fun confirmDelete() {
    val id = internal.value.pendingDeleteId ?: return
    viewModelScope.launch {
      repository.deleteCapture(id)
      internal.update { it.copy(pendingDeleteId = null, open = if (it.open?.id == id) null else it.open) }
      reload()
    }
  }

  data class State(
    val loading: Boolean = true,
    val items: List<ChatCaptureListItem> = emptyList(),
    val query: String = "",
    val open: ChatCapture? = null,
    val pendingDeleteId: Long? = null
  ) {
    fun visibleItems(): List<ChatCaptureListItem> {
      return items.filter { ChatCaptureRules.matchesQuery(query, it.searchFields) }
    }
  }
}
