/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.reactivex.rxjava3.disposables.Disposable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.rx3.asFlow
import org.signal.core.util.concurrent.SignalDispatchers
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord.FolderType
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFoldersRepository
import org.thoughtcrime.securesms.database.RxDatabaseObserver
import org.thoughtcrime.securesms.database.AttachmentTable
import org.signal.core.models.database.AttachmentId
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes

class GroupsVisualBrowseViewModel @JvmOverloads constructor(
  application: Application,
  source: GroupsVisualThreadSource = DatabaseGroupsVisualThreadSource(application)
) : AndroidViewModel(application) {

  companion object {
    private val TAG = Log.tag(GroupsVisualBrowseViewModel::class.java)

    /** Same throttle the stock ConversationListViewModel applies before onDataInvalidated(). */
    private const val OBSERVER_THROTTLE_MS = 500L

    /** Batch window for enrichment results so a burst of covers is one state emission. */
    private const val ENRICHMENT_FLUSH_MS = 48L

    /** Bound concurrent database/media lookups when many group cards become visible together. */
    private const val MAX_CONCURRENT_ENRICHMENTS = 2
  }

  private val loader = GroupsVisualBrowseLoader(source)
  private val coverCache = GroupsVisualCoverCache()
  private val enrichmentSemaphore = Semaphore(MAX_CONCURRENT_ENRICHMENTS)

  private val _state = MutableStateFlow(
    GroupsVisualBrowseState(
      tab = GroupsVisualBrowseRepository.selectedTab(),
      style = GroupsVisualBrowseRepository.selectedStyle(),
      lineGroupLayoutEnabled = GroupsVisualBrowseRepository.isLineGroupLayoutEnabled()
    )
  )
  val state: StateFlow<GroupsVisualBrowseState> = _state.asStateFlow()

  private val _folderChipMeta = MutableStateFlow<Map<Long, FolderChipMeta>>(emptyMap())
  val folderChipMeta: StateFlow<Map<Long, FolderChipMeta>> = _folderChipMeta.asStateFlow()

  private val launchReady = CompletableDeferred<Unit>()
  private var screenVisible = false
  private var visibleGeneration = 0

  /** Enrichment by threadId, separate from the card list so one cover never rewrites groupCards. */
  private val _enrichment = MutableStateFlow<Map<Long, CardEnrichment>>(emptyMap())
  val enrichment: StateFlow<Map<Long, CardEnrichment>> = _enrichment.asStateFlow()

  private val snapshots = HashMap<InboxKind, InboxSnapshot>()
  private var loadJob: Job? = null
  private var moreJob: Job? = null

  private val invalidations = Channel<Unit>(Channel.CONFLATED)
  private var conversationObserver: Disposable? = null
  private var folderObserver: Disposable? = null

  private val enrichJobs = HashMap<Long, Pair<EnrichKey, Job>>()
  private val groupMediaDownloadJobs = HashMap<AttachmentId, Job>()
  private val pendingEnrichment = HashMap<Long, CardEnrichment>()
  private var flushJob: Job? = null

  init {
    viewModelScope.launch {
      invalidations.receiveAsFlow().collect { patchActiveTab() }
    }
    viewModelScope.launch {
      try {
        applyLaunchChrome()
      } catch (e: Exception) {
        Log.w(TAG, "Failed to load inbox chrome", e)
      } finally {
        launchReady.complete(Unit)
      }
      reload()
    }
  }

  fun setStyle(style: InboxStyle) {
    val current = _state.value
    if (current.style == style) return
    GroupsVisualBrowseRepository.setSelectedStyle(style)
    if (style == InboxStyle.FOLDER_LIST) {
      _state.update {
        it.copy(
          style = style,
          tab = InboxBrowseTab.ALL,
          unreadOnly = false,
          selectedFolderId = InboxChrome.allChatsFolderId(it.folders)
        )
      }
    } else {
      val tab = InboxChrome.visualTabAfterLeavingFolderList(GroupsVisualBrowseRepository.selectedTab())
      GroupsVisualBrowseRepository.setSelectedTab(tab)
      GroupsVisualBrowseRepository.setLastCustomFolderId(null)
      _state.update { it.copy(style = style, tab = tab, unreadOnly = false, selectedFolderId = null) }
    }
    reload()
    ensureConversationObserver()
  }

  fun setTab(tab: InboxBrowseTab) {
    if (_state.value.tab == tab && _state.value.selectedFolderId == null) return
    GroupsVisualBrowseRepository.setSelectedTab(tab)
    GroupsVisualBrowseRepository.setLastCustomFolderId(null)
    _state.update { it.copy(tab = tab, unreadOnly = false, selectedFolderId = null) }
    reload()
    ensureConversationObserver()
  }

  fun setCustomFolder(folder: ChatFolderRecord) {
    GroupsVisualBrowseRepository.setLastCustomFolderId(folder.id)
    _state.update {
      it.copy(tab = InboxBrowseTab.ALL, unreadOnly = false, selectedFolderId = folder.id)
    }
    ensureConversationObserver()
  }

  fun setUnreadOnly(enabled: Boolean) {
    if (_state.value.unreadOnly == enabled) return
    _state.update { it.copy(unreadOnly = enabled) }
    reload()
  }

  fun clearUnreadFilter() = setUnreadOnly(false)

  /** Full (re)load of the active tab: tab switch or unread toggle only. */
  fun refreshActiveTab() = reload()

  /**
   * Screen started. Re-reads inbox style so Settings applies immediately, refreshes folder chips,
   * and subscribes to conversation-list changes only while the visual overlay is showing.
   */
  fun onVisible() {
    screenVisible = true
    val generation = ++visibleGeneration
    viewModelScope.launch {
      launchReady.await()
      if (!isVisibleGeneration(generation)) return@launch
      val style = withContext(SignalDispatchers.IO) { GroupsVisualBrowseRepository.selectedStyle() }
      val lineGroupLayoutEnabled = withContext(SignalDispatchers.IO) { GroupsVisualBrowseRepository.isLineGroupLayoutEnabled() }
      if (!isVisibleGeneration(generation)) return@launch
      _state.update { it.copy(lineGroupLayoutEnabled = lineGroupLayoutEnabled) }
      if (_state.value.style != style) {
        val loaded = withContext(SignalDispatchers.IO) { loadFolderBundle() }
        if (!isVisibleGeneration(generation)) return@launch
        _folderChipMeta.value = loaded.meta
        _state.update { it.copy(folders = loaded.folders) }
        setStyle(style)
      } else {
        refreshFolders()
      }
      if (!isVisibleGeneration(generation)) return@launch
      ensureConversationObserver()
      ensureFolderObserver()
    }
  }

  /** Screen stopped. Stock list keeps its own conversation observer. */
  fun onHidden() {
    screenVisible = false
    visibleGeneration++
    conversationObserver?.dispose()
    conversationObserver = null
    folderObserver?.dispose()
    folderObserver = null
  }

  fun loadMore() {
    val current = _state.value
    val kind = current.tab.kind ?: return
    val snapshot = snapshots[kind] ?: return
    if (snapshot.endReached || loadJob?.isActive == true || moreJob?.isActive == true) return

    val unreadOnly = current.unreadOnly
    moreJob = viewModelScope.launch {
      val next = withContext(SignalDispatchers.IO) { loader.loadMore(kind, unreadOnly, snapshot) }
      if (isCurrent(kind, unreadOnly) && snapshots[kind] === snapshot) {
        publish(kind, next)
      }
    }
  }

  fun expandGroup(threadId: Long) {
    cancelGroupMediaDownloadObservers()
    _state.update { it.copy(expandedGroupMessages = ExpandedGroupMessages(threadId = threadId, loading = true)) }
    viewModelScope.launch {
      try {
        val messages = withContext(SignalDispatchers.IO) { GroupsVisualBrowseRepository.loadGroupMessages(threadId, 0) }
        if (_state.value.expandedGroupMessages?.threadId == threadId) {
          _state.update {
            it.copy(
              expandedGroupMessages = ExpandedGroupMessages(
                threadId = threadId,
                messages = messages,
                hasMore = messages.size == GroupsVisualBrowseRepository.GROUP_MESSAGE_PAGE_SIZE
              )
            )
          }
        }
      } catch (e: Exception) {
        Log.w(TAG, "Failed to load group conversation preview", e)
        _state.update { state ->
          state.copy(expandedGroupMessages = state.expandedGroupMessages?.takeIf { it.threadId == threadId }?.copy(loading = false, error = true))
        }
      }
    }
  }

  fun collapseGroup() {
    cancelGroupMediaDownloadObservers()
    _state.update { it.copy(expandedGroupMessages = null) }
  }

  fun downloadGroupMedia(threadId: Long, messageId: Long, attachmentId: AttachmentId) {
    val expanded = _state.value.expandedGroupMessages ?: return
    if (expanded.threadId != threadId || attachmentId in expanded.loadingMediaAttachmentIds) return

    _state.update { state ->
      val current = state.expandedGroupMessages?.takeIf { it.threadId == threadId } ?: return@update state
      state.copy(
        expandedGroupMessages = current.copy(
          loadingMediaAttachmentIds = current.loadingMediaAttachmentIds + attachmentId
        )
      )
    }

    groupMediaDownloadJobs[attachmentId] = viewModelScope.launch {
      try {
        withContext(SignalDispatchers.IO) {
          GroupsVisualBrowseRepository.requestGroupMediaDownload(attachmentId)
        }
        val refreshedMessage = withTimeout(2.minutes) {
          merge(
            RxDatabaseObserver.conversation(threadId).toObservable().asFlow(),
            flow {
              while (true) {
                delay(2_000)
                emit(Unit)
              }
            }
          )
            .map {
              withContext(SignalDispatchers.IO) {
                GroupsVisualBrowseRepository.loadGroupMessage(threadId, messageId)
              }
            }
            .first { message ->
              message?.media?.any {
                it.attachmentId == attachmentId &&
                  (it.transferState == AttachmentTable.TRANSFER_PROGRESS_DONE ||
                    it.transferState == AttachmentTable.TRANSFER_PROGRESS_FAILED ||
                    it.transferState == AttachmentTable.TRANSFER_PROGRESS_PERMANENT_FAILURE)
              } == true
            } ?: error("Preview message disappeared while downloading its media")
        }
        _state.update { state ->
          val current = state.expandedGroupMessages?.takeIf { it.threadId == threadId } ?: return@update state
          state.copy(
            expandedGroupMessages = current.copy(
              messages = current.messages.map { if (it.id == messageId) refreshedMessage else it },
              loadingMediaAttachmentIds = current.loadingMediaAttachmentIds - attachmentId
            )
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Failed to download group preview media", e)
      } finally {
        if (groupMediaDownloadJobs[attachmentId] === currentCoroutineContext()[Job]) {
          groupMediaDownloadJobs.remove(attachmentId)
        }
        _state.update { state ->
          val current = state.expandedGroupMessages?.takeIf { it.threadId == threadId } ?: return@update state
          state.copy(
            expandedGroupMessages = current.copy(
              loadingMediaAttachmentIds = current.loadingMediaAttachmentIds - attachmentId
            )
          )
        }
      }
    }
  }

  fun loadOlderGroupMessages(threadId: Long) {
    val current = _state.value.expandedGroupMessages ?: return
    if (current.threadId != threadId || current.loading || current.loadingOlder || !current.hasMore) return
    _state.update { it.copy(expandedGroupMessages = current.copy(loadingOlder = true, error = false)) }
    viewModelScope.launch {
      try {
        val page = withContext(SignalDispatchers.IO) {
          GroupsVisualBrowseRepository.loadGroupMessages(threadId, current.messages.size)
        }

        _state.update { state ->
          val expanded = state.expandedGroupMessages?.takeIf { it.threadId == threadId } ?: return@update state
          state.copy(
            expandedGroupMessages = expanded.copy(
              messages = expanded.messages + page,
              loadingOlder = false,
              hasMore = page.size == GroupsVisualBrowseRepository.GROUP_MESSAGE_PAGE_SIZE
            )
          )
        }
      } catch (e: Exception) {
        Log.w(TAG, "Failed to load older group messages", e)
        _state.update { state ->
          state.copy(expandedGroupMessages = state.expandedGroupMessages?.takeIf { it.threadId == threadId }?.copy(loadingOlder = false, error = true))
        }
      }
    }
  }

  private fun cancelGroupMediaDownloadObservers() {
    groupMediaDownloadJobs.values.forEach { it.cancel() }
    groupMediaDownloadJobs.clear()
  }

  /**
   * The Groups surface reports exactly what is on screen. Starts enrichment for visible cards whose key has no
   * cached result, and cancels in-flight work for cards that scrolled off.
   */
  fun onVisibleCards(visible: List<VisibleCard>) {
    val visibleIds = visible.mapTo(HashSet()) { it.threadId }

    val iterator = enrichJobs.entries.iterator()
    while (iterator.hasNext()) {
      val (threadId, entry) = iterator.next()
      if (threadId !in visibleIds) {
        entry.second.cancel()
        coverCache.abandon(threadId, entry.first)
        iterator.remove()
      }
    }

    visible.forEach { card ->
      val cached = coverCache.cached(card.threadId, card.key)
      if (cached != null) {
        if (_enrichment.value[card.threadId] != cached) queueEnrichment(card.threadId, cached)
        return@forEach
      }
      if (!coverCache.tryBegin(card.threadId, card.key)) return@forEach

      enrichJobs[card.threadId]?.second?.cancel()
      val job = viewModelScope.launch {
        try {
          val result = enrichmentSemaphore.withPermit {
            withContext(SignalDispatchers.IO) {
              GroupsVisualBrowseRepository.enrich(
                card.threadId,
                card.key.attention,
                includeCoverMedia = card.key.includeCoverMedia
              )
            }
          }
          coverCache.complete(card.threadId, card.key, result)
          queueEnrichment(card.threadId, result)
        } finally {
          coverCache.abandon(card.threadId, card.key)
          if (enrichJobs[card.threadId]?.first == card.key) {
            enrichJobs.remove(card.threadId)
          }
        }
      }
      enrichJobs[card.threadId] = card.key to job
    }
  }

  override fun onCleared() {
    onHidden()
    invalidations.close()
    super.onCleared()
  }

  private suspend fun applyLaunchChrome() {
    val snapshot = withContext(SignalDispatchers.IO) { readLaunchSnapshot() }
    _state.update { state ->
      state.copy(
        style = snapshot.style,
        tab = snapshot.tab,
        folders = snapshot.folders,
        selectedFolderId = snapshot.selectedFolderId
      )
    }
    _folderChipMeta.value = snapshot.meta
  }

  private fun readLaunchSnapshot(): ChromeSnapshot {
    val style = GroupsVisualBrowseRepository.selectedStyle()
    val loaded = loadFolderBundle()
    val customIds = customIds(loaded.folders)
    val savedTab = GroupsVisualBrowseRepository.selectedTab()
    val lastCustom = GroupsVisualBrowseRepository.lastCustomFolderId()
    val tab = InboxChrome.tabAfterLaunch(
      style,
      savedTab,
      lastCustom,
      lastCustom != null && lastCustom in customIds
    )
    return ChromeSnapshot(
      style = style,
      tab = tab,
      folders = loaded.folders,
      selectedFolderId = InboxChrome.launchSelectedFolderId(style, tab, loaded.folders, lastCustom),
      meta = loaded.meta
    )
  }

  private suspend fun refreshFolders() {
    val loaded = withContext(SignalDispatchers.IO) { loadFolderBundle() }
    val customIds = customIds(loaded.folders)
    val current = _state.value
    if (current.style == InboxStyle.VISUAL && current.selectedFolderId != null && current.selectedFolderId !in customIds) {
      _folderChipMeta.value = loaded.meta
      _state.update { it.copy(folders = loaded.folders) }
      setTab(InboxBrowseTab.DIRECT)
      return
    }
    val selectedFolderId = when (current.style) {
      InboxStyle.FOLDER_LIST -> {
        val id = current.selectedFolderId
        if (id != null && loaded.folders.any { it.id == id }) id else InboxChrome.allChatsFolderId(loaded.folders)
      }
      InboxStyle.VISUAL -> if (current.tab == InboxBrowseTab.ALL) current.selectedFolderId else null
    }
    _folderChipMeta.value = loaded.meta
    _state.update { it.copy(folders = loaded.folders, selectedFolderId = selectedFolderId) }
  }

  private fun loadFolderBundle(): FolderLoad {
    val folders = loadFolders()
    return FolderLoad(folders, readFolderMeta(folders))
  }

  private fun loadFolders(): List<ChatFolderRecord> {
    return try {
      ChatFoldersRepository.getCurrentFolders()
    } catch (e: Exception) {
      Log.w(TAG, "Failed to load chat folders", e)
      emptyList()
    }
  }

  private fun readFolderMeta(folders: List<ChatFolderRecord>): Map<Long, FolderChipMeta> {
    if (folders.isEmpty()) return emptyMap()
    val status = try {
      ChatFoldersRepository.getUnreadCountAndEmptyAndMutedStatusForFolders(folders)
    } catch (e: Exception) {
      Log.w(TAG, "Failed to load folder chip status", e)
      emptyMap()
    }
    return folders.associate { folder ->
      val triple = status[folder.id]
      folder.id to FolderChipMeta(
        unreadCount = triple?.first ?: 0,
        isEmpty = triple?.second ?: false,
        isMuted = triple?.third ?: false
      )
    }
  }

  private fun customIds(folders: List<ChatFolderRecord>): Set<Long> {
    return folders.filter { it.folderType == FolderType.CUSTOM }.map { it.id }.toSet()
  }

  private fun ensureConversationObserver() {
    val overlay = InboxChrome.showsBrowseOverlay(_state.value.style, _state.value.tab)
    if (!screenVisible || !overlay) {
      conversationObserver?.dispose()
      conversationObserver = null
      return
    }
    if (conversationObserver != null) return
    conversationObserver = RxDatabaseObserver.conversationList
      .throttleLatest(OBSERVER_THROTTLE_MS, TimeUnit.MILLISECONDS, true)
      .subscribe { invalidations.trySend(Unit) }
  }

  private fun ensureFolderObserver() {
    if (!screenVisible || folderObserver != null) return
    folderObserver = RxDatabaseObserver.chatFolders
      .throttleLatest(OBSERVER_THROTTLE_MS, TimeUnit.MILLISECONDS, true)
      .subscribe { viewModelScope.launch { refreshFolders() } }
  }

  private fun isVisibleGeneration(generation: Int): Boolean {
    return screenVisible && generation == visibleGeneration
  }

  private data class FolderLoad(val folders: List<ChatFolderRecord>, val meta: Map<Long, FolderChipMeta>)

  private data class ChromeSnapshot(
    val style: InboxStyle,
    val tab: InboxBrowseTab,
    val folders: List<ChatFolderRecord>,
    val selectedFolderId: Long?,
    val meta: Map<Long, FolderChipMeta>
  )

  private fun reload() {
    loadJob?.cancel()
    moreJob?.cancel()
    val tab = _state.value.tab
    val kind = tab.kind ?: run {
      _state.update { it.copy(loading = false) }
      return
    }
    val unreadOnly = _state.value.unreadOnly

    loadJob = viewModelScope.launch {
      _state.update { it.copy(loading = true) }
      val snapshot = withContext(SignalDispatchers.IO) { loader.initial(kind, unreadOnly) }
      if (isCurrent(kind, unreadOnly)) {
        publish(kind, snapshot)
      }
    }
  }

  /** Observer path: cheap re-read of loaded rows, patched in place. Never touches covers. */
  private suspend fun patchActiveTab() {
    val current = _state.value
    val kind = current.tab.kind ?: return
    val snapshot = snapshots[kind] ?: return
    if (loadJob?.isActive == true) return

    val unreadOnly = current.unreadOnly
    val next = withContext(SignalDispatchers.IO) { loader.refreshLoaded(kind, unreadOnly, snapshot) }
    if (isCurrent(kind, unreadOnly) && snapshots[kind] === snapshot && loadJob?.isActive != true) {
      publish(kind, next)
    }
  }

  private fun isCurrent(kind: InboxKind, unreadOnly: Boolean): Boolean {
    val state = _state.value
    return state.tab.kind == kind && state.unreadOnly == unreadOnly
  }

  private fun publish(kind: InboxKind, snapshot: InboxSnapshot) {
    snapshots[kind] = snapshot
    when (kind) {
      InboxKind.GROUPS -> {
        val cards = snapshot.rows.map { it.toGroupCard(snapshot.attention[it.threadId] ?: GroupAttentionKind.NONE) }
        _state.update { state ->
          state.copy(
            groupCards = GroupsVisualPatch.patch(state.groupCards, cards) { it.threadId },
            groupsEndReached = snapshot.endReached,
            loading = false
          )
        }
      }
      InboxKind.DIRECT -> {
        val items = snapshot.rows.map { it.toDirectItem() }
        _state.update { state ->
          state.copy(
            directItems = GroupsVisualPatch.patch(state.directItems, items) { it.threadId },
            directEndReached = snapshot.endReached,
            loading = false
          )
        }
      }
    }
  }

  private fun queueEnrichment(threadId: Long, enrichment: CardEnrichment) {
    pendingEnrichment[threadId] = enrichment
    if (flushJob?.isActive == true) return
    flushJob = viewModelScope.launch {
      delay(ENRICHMENT_FLUSH_MS)
      val batch = HashMap(pendingEnrichment)
      pendingEnrichment.clear()
      _enrichment.update { it + batch }
    }
  }

  private fun InboxThreadRow.toGroupCard(attention: GroupAttentionKind): GroupBrowseCard {
    return GroupBrowseCard(
      threadId = threadId,
      recipientId = recipientId,
      title = title,
      snippet = snippet,
      snippetSenderId = snippetSenderId,
      unreadCount = unreadCount,
      forcedUnread = forcedUnread,
      date = date,
      distributionType = distributionType,
      attention = attention,
      pinRank = pinRank,
      muted = muted,
      chatColorArgb = chatColorArgb
    )
  }

  private fun InboxThreadRow.toDirectItem(): DirectBrowseItem {
    return DirectBrowseItem(
      threadId = threadId,
      recipientId = recipientId,
      title = title,
      snippet = snippet,
      unreadCount = unreadCount,
      date = date,
      distributionType = distributionType,
      forcedUnread = forcedUnread,
      pinRank = pinRank,
      muted = muted
    )
  }
}
