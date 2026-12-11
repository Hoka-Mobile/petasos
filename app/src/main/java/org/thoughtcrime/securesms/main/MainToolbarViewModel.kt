/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.main

import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.reactivex.rxjava3.core.Flowable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.asFlowable
import kotlinx.coroutines.withContext
import org.signal.core.util.concurrent.SignalDispatchers
import org.thoughtcrime.securesms.backup.v2.BackupRepository
import org.thoughtcrime.securesms.calls.log.CallLogFilter
import org.thoughtcrime.securesms.conversationlist.model.ConversationFilter
import org.thoughtcrime.securesms.groupsvisual.InboxBrowseTab
import org.thoughtcrime.securesms.groupsvisual.InboxStyle
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.main.setup.StatusLine
import org.thoughtcrime.securesms.search.InboxMentionLoader
import org.thoughtcrime.securesms.search.InboxSearch
import org.signal.storage.keyvalue.PlainTextKeyValueStore
import org.thoughtcrime.securesms.recipients.Recipient

class MainToolbarViewModel : ViewModel() {
  private val internalStateFlow = MutableStateFlow(MainToolbarState())
  private val internalEvents = MutableSharedFlow<Event>()
  private var mentionJob: Job? = null

  val state: StateFlow<MainToolbarState> = internalStateFlow

  fun setSetupStatus(statusLine: StatusLine, hasSetupItems: Boolean) {
    internalStateFlow.update { it.copy(statusLine = statusLine, hasSetupItems = hasSetupItems) }
  }

  fun refresh() {
    viewModelScope.launch {
      val self = withContext(SignalDispatchers.Default) {
        Recipient.self().resolve()
      }

      internalStateFlow.update {
        it.copy(self = self)
      }
    }

    internalStateFlow.update {
      it.copy(
        hasFailedBackups = BackupRepository.shouldDisplayBackupFailedIndicator() || BackupRepository.shouldDisplayBackupAlreadyRedeemedIndicator(),
        isOutOfRemoteStorageSpace = BackupRepository.shouldDisplayOutOfRemoteStorageSpaceUx(),
        hasPassphrase = PlainTextKeyValueStore.passphraseLockEnabled
      )
    }
  }

  fun emitEvent(event: Event) {
    viewModelScope.launch {
      internalEvents.emit(event)
    }
  }

  fun setToolbarColor(@ColorInt color: Int) {
    internalStateFlow.update {
      it.copy(toolbarColor = Color(color))
    }
  }

  fun setSearchQuery(query: String) {
    val current = internalStateFlow.value
    val keepMention = current.mentionLabel != null && InboxSearch.keepsChosenMention(query, current.mentionLabel)
    internalStateFlow.update {
      it.copy(
        searchQuery = query,
        mentionRecipientId = if (keepMention) it.mentionRecipientId else null,
        mentionLabel = if (keepMention) it.mentionLabel else null
      )
    }

    viewModelScope.launch {
      internalEvents.emit(Event.Search.Query(query))
    }
    refreshMentionSuggestions(query)
  }

  fun setLimitMessageSearchToDay(limit: Boolean) {
    internalStateFlow.update { it.copy(limitMessageSearchToDay = limit) }
    val query = internalStateFlow.value.searchQuery
    viewModelScope.launch {
      internalEvents.emit(Event.Search.Query(query))
    }
  }

  fun chooseMention(recipientId: Long, label: String) {
    val query = "@$label "
    mentionJob?.cancel()
    internalStateFlow.update {
      it.copy(
        searchQuery = query,
        mentionRecipientId = recipientId,
        mentionLabel = label,
        mentionSuggestions = emptyList()
      )
    }
    viewModelScope.launch {
      internalEvents.emit(Event.Search.Query(query))
    }
  }

  fun setActionModeCount(count: Int) {
    internalStateFlow.update {
      it.copy(actionModeCount = count)
    }
  }

  fun isInActionMode(): Boolean = state.value.mode == MainToolbarMode.ACTION_MODE

  fun presentToolbarForConversationListFragment() {
    setToolbarMode(MainToolbarMode.FULL, destination = MainListRoute.Chats, overwriteExtraMode = false)
  }

  fun presentToolbarForConversationListArchiveFragment() {
    setToolbarMode(MainToolbarMode.BASIC, destination = MainListRoute.Chats)
  }

  fun presentToolbarForStoriesLandingFragment() {
    setToolbarMode(MainToolbarMode.FULL, destination = MainListRoute.Stories)
  }

  fun presentToolbarForNotes() {
    setToolbarMode(MainToolbarMode.FULL, destination = MainListRoute.Notes)
  }

  fun presentToolbarForCallLogFragment() {
    setToolbarMode(MainToolbarMode.FULL, destination = MainListRoute.Calls)
  }

  fun presentToolbarForMultiselect() {
    setToolbarMode(MainToolbarMode.ACTION_MODE)
  }

  fun presentToolbarForCurrentDestination() {
    when (state.value.destination) {
      MainListRoute.Archive -> setToolbarMode(MainToolbarMode.BASIC)
      else -> setToolbarMode(MainToolbarMode.FULL)
    }
  }

  @JvmOverloads
  fun setToolbarMode(
    mode: MainToolbarMode,
    destination: MainListRoute? = null,
    overwriteExtraMode: Boolean = true
  ) {
    val previousMode = internalStateFlow.value.mode
    val newMode = if ((previousMode == MainToolbarMode.SEARCH || previousMode == MainToolbarMode.ACTION_MODE) && !overwriteExtraMode) {
      previousMode
    } else {
      mode
    }

    val newSearchQuery = if (previousMode == MainToolbarMode.SEARCH && !overwriteExtraMode) {
      internalStateFlow.value.searchQuery
    } else {
      ""
    }

    val enteringSearch = newMode == MainToolbarMode.SEARCH && previousMode != MainToolbarMode.SEARCH
    val leavingSearch = previousMode == MainToolbarMode.SEARCH && newMode != MainToolbarMode.SEARCH
    if (enteringSearch || leavingSearch) {
      mentionJob?.cancel()
    }

    internalStateFlow.update {
      it.copy(
        mode = newMode,
        destination = destination ?: it.destination,
        searchQuery = newSearchQuery,
        limitMessageSearchToDay = if (enteringSearch) true else it.limitMessageSearchToDay,
        mentionRecipientId = if (enteringSearch || leavingSearch) null else it.mentionRecipientId,
        mentionLabel = if (enteringSearch || leavingSearch) null else it.mentionLabel,
        mentionSuggestions = if (enteringSearch || leavingSearch) emptyList() else it.mentionSuggestions
      )
    }

    emitPossibleSearchStateChangeEvent(previousMode, newMode)
  }

  fun setProxyState(proxyState: MainToolbarState.ProxyState) {
    internalStateFlow.update {
      it.copy(proxyState = proxyState)
    }
  }

  fun setNotificationProfileEnabled(hasEnabledNotificationProfile: Boolean) {
    internalStateFlow.update {
      it.copy(hasEnabledNotificationProfile = hasEnabledNotificationProfile)
    }
  }

  fun setShowNotificationProfilesTooltip(showNotificationProfilesTooltip: Boolean) {
    internalStateFlow.update {
      it.copy(showNotificationProfilesTooltip = showNotificationProfilesTooltip)
    }
  }

  fun setChatFilter(conversationFilter: ConversationFilter) {
    internalStateFlow.update {
      it.copy(chatFilter = conversationFilter)
    }

    viewModelScope.launch {
      when (conversationFilter) {
        ConversationFilter.UNREAD -> internalEvents.emit(Event.Chats.ApplyFilter)
        else -> internalEvents.emit(Event.Chats.ClearFilter)
      }
    }
  }

  fun setCallLogFilter(callLogFilter: CallLogFilter) {
    internalStateFlow.update {
      it.copy(callFilter = callLogFilter)
    }

    viewModelScope.launch {
      when (callLogFilter) {
        CallLogFilter.MISSED -> internalEvents.emit(Event.CallLog.ApplyFilter)
        else -> internalEvents.emit(Event.CallLog.ClearFilter)
      }
    }
  }

  fun getSearchEventsFlowable(): Flowable<Event.Search> {
    return internalEvents.filterIsInstance(Event.Search::class).asFlowable()
  }

  fun getCallLogEventsFlowable(): Flowable<Event.CallLog> {
    return internalEvents.filterIsInstance(Event.CallLog::class).asFlowable()
  }

  fun getChatEventsFlowable(): Flowable<Event.Chats> {
    return internalEvents.filterIsInstance(Event.Chats::class).asFlowable()
  }

  fun clearCallHistory() {
    viewModelScope.launch {
      internalEvents.emit(Event.CallLog.ClearHistory)
    }
  }

  fun markAllMessagesRead() {
    MainToolbarRepository.markAllMessagesRead()
  }

  fun setSearchHint(@StringRes hint: Int) {
    internalStateFlow.update {
      it.copy(searchHint = hint)
    }
  }

  fun setHasActiveSearchFilter(hasActiveSearchFilter: Boolean) {
    internalStateFlow.update {
      it.copy(hasActiveSearchFilter = hasActiveSearchFilter)
    }
  }

  private fun refreshMentionSuggestions(query: String) {
    mentionJob?.cancel()
    val browse = SignalStore.groupsVisualBrowse
    val surface = InboxSearch.surface(browse.inboxStyle, browse.inboxTab)
    val label = internalStateFlow.value.mentionLabel
    if (browse.inboxStyle != InboxStyle.VISUAL || browse.inboxTab != InboxBrowseTab.GROUPS || !InboxSearch.suggesting(query, surface, label)) {
      internalStateFlow.update { it.copy(mentionSuggestions = emptyList()) }
      return
    }
    val prefix = InboxSearch.mentionPrefix(query)
    mentionJob = viewModelScope.launch {
      val suggestions = withContext(SignalDispatchers.IO) { InboxMentionLoader.load(prefix) }
      if (internalStateFlow.value.searchQuery != query) {
        return@launch
      }
      internalStateFlow.update {
        it.copy(mentionSuggestions = suggestions.map { suggestion -> MentionSuggestion(suggestion.recipientId, suggestion.label, suggestion.detail) })
      }
    }
  }

  private fun emitPossibleSearchStateChangeEvent(previousMode: MainToolbarMode, mode: MainToolbarMode) {
    if (previousMode == MainToolbarMode.SEARCH && mode != MainToolbarMode.SEARCH) {
      emitEvent(Event.Search.Close)
    } else if (mode == MainToolbarMode.SEARCH && previousMode != MainToolbarMode.SEARCH) {
      emitEvent(Event.Search.Open)
    }
  }

  sealed interface Event {
    sealed interface Search : Event {
      data object Open : Search
      data object Close : Search
      data class Query(val query: String) : Search
    }

    sealed interface Chats : Event {
      data object ApplyFilter : Chats
      data object ClearFilter : Chats
      data object CloseArchive : Chats
    }

    sealed interface CallLog : Event {
      data object ApplyFilter : CallLog
      data object ClearFilter : CallLog
      data object ClearHistory : CallLog
    }
  }
}
