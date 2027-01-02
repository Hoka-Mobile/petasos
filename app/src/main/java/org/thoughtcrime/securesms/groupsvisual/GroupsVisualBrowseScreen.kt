/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import org.thoughtcrime.securesms.chatcapture.OutgoingTheme
import org.thoughtcrime.securesms.chatcapture.MentionMarks
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.scale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.BorderStroke
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.signal.core.models.database.AttachmentId
import org.signal.core.models.recipients.RecipientId
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.theme.NameColors
import org.signal.core.ui.R as CoreUiR
import org.signal.glide.compose.GlideImage
import org.signal.glide.compose.GlideImageScaleType
import org.signal.glide.decryptableuri.DecryptableUri
import android.app.Activity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.thoughtcrime.securesms.MainNavigator
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.ThreadTable
import org.thoughtcrime.securesms.quicksends.QuickListMembersActivity
import org.thoughtcrime.securesms.quicksends.QuickSendListsScreen
import org.thoughtcrime.securesms.avatar.AvatarImage
import org.thoughtcrime.securesms.chatcapture.ChatCaptureRules
import org.thoughtcrime.securesms.chatcapture.MessageQuotePreview
import org.thoughtcrime.securesms.chatcapture.MessageReactions
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderContextMenu
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord
import org.thoughtcrime.securesms.conversationlist.ChatFolderAdapter
import org.thoughtcrime.securesms.util.DateUtils
import org.thoughtcrime.securesms.util.PetasosMotion
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.signal.video.VideoPlayer
import org.thoughtcrime.securesms.database.AttachmentTable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import java.util.Locale

/** Upper bound for a decoded cover tile; Glide never decodes the original DecryptableUri size. */
private val MAX_COVER_TILE: Dp = 240.dp

/** Muted DMs are dimmed rather than hidden. Groups use a mute icon instead. */
private const val MUTED_ALPHA = 0.6f

/** Read group cards sit back so unread and @-attention cards read first. */
private const val READ_ALPHA = 0.58f

/** Start the next page when this close to the end of what is loaded. */
private const val LOAD_MORE_THRESHOLD = 12

object GroupsVisualBrowseTestTags {
  const val TAB_GROUPS = "inbox-tab-groups"
  const val EXPANDED_MESSAGES = "expanded-group-messages"
  const val TAB_DIRECT = "inbox-tab-direct"
  const val TAB_QUICK = "inbox-tab-quick"
  const val GRID = "groups-visual-grid"
  const val DIRECT_LIST = "direct-messages-list"
  const val UNREAD_BANNER = "inbox-unread-banner"
  const val CLEAR_UNREAD = "inbox-clear-unread"

  fun tabFolder(id: Long) = "inbox-tab-folder-$id"
}

@Composable
fun GroupsVisualBrowseChrome(
  viewModel: GroupsVisualBrowseViewModel,
  onFolderClick: (Long) -> Unit,
  folderCallbacks: ChatFolderAdapter.Callbacks?,
  modifier: Modifier = Modifier
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val folderMeta by viewModel.folderChipMeta.collectAsStateWithLifecycle()
  val chips = InboxChrome.chips(state.style, state.folders)
  val latestState = rememberUpdatedState(state)
  val latestMeta = rememberUpdatedState(folderMeta)
  val latestCallbacks = rememberUpdatedState(folderCallbacks)
  val anchor = LocalView.current

  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Row(
      modifier = Modifier
        .weight(1f)
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
    chips.forEach { chip ->
      val selected = InboxChrome.isChipSelected(
        chip,
        state.style,
        state.tab,
        state.selectedFolderId,
        state.folders
      )
      when (chip) {
        InboxChromeChip.Direct -> FilterChip(
          selected = selected,
          onClick = {
            PetasosMotion.haptic(anchor)
            viewModel.setTab(InboxBrowseTab.DIRECT)
          },
          label = { Text(stringResource(R.string.GroupsVisualBrowse__direct)) },
          modifier = Modifier.testTag(GroupsVisualBrowseTestTags.TAB_DIRECT)
        )
        InboxChromeChip.Groups -> FilterChip(
          selected = selected,
          onClick = {
            PetasosMotion.haptic(anchor)
            viewModel.setTab(InboxBrowseTab.GROUPS)
          },
          label = { Text(stringResource(R.string.GroupsVisualBrowse__groups)) },
          modifier = Modifier.testTag(GroupsVisualBrowseTestTags.TAB_GROUPS)
        )
        is InboxChromeChip.Folder -> FilterChip(
          selected = selected,
          onClick = {
            PetasosMotion.haptic(anchor)
            onFolderClick(chip.id)
          },
          label = { FolderChipLabel(chip, latestMeta.value[chip.id]?.unreadCount ?: chip.unreadCount) },
          modifier = Modifier
            .testTag(GroupsVisualBrowseTestTags.tabFolder(chip.id))
            .pointerInput(chip.id) {
              detectTapGestures(
                onLongPress = {
                  val callbacks = latestCallbacks.value
                  val folder = latestState.value.folders.find { it.id == chip.id }
                  if (callbacks != null && folder != null) {
                    val meta = latestMeta.value[chip.id]
                    ChatFolderContextMenu.show(
                      context = anchor.context,
                      anchorView = anchor,
                      folderType = chip.type,
                      unreadCount = meta?.unreadCount ?: chip.unreadCount,
                      isEmpty = meta?.isEmpty ?: false,
                      isMuted = meta?.isMuted ?: false,
                      onEdit = { callbacks.onEdit(folder) },
                      onMuteAll = { callbacks.onMuteAll(folder) },
                      onUnmuteAll = { callbacks.onUnmuteAll(folder) },
                      onReadAll = { callbacks.onReadAll(folder) },
                      onFolderSettings = { callbacks.onFolderSettings() }
                    )
                  }
                }

              )
            }
        )
      }
    }
    }
    if (state.style == InboxStyle.VISUAL) {
      Spacer(modifier = Modifier.width(24.dp))
      FilterChip(
        selected = state.tab == InboxBrowseTab.QUICK,
        onClick = {
          PetasosMotion.haptic(anchor)
          viewModel.setTab(InboxBrowseTab.QUICK)
        },
        label = { Text(stringResource(R.string.QuickSend__quick_lists)) },
        modifier = Modifier.testTag(GroupsVisualBrowseTestTags.TAB_QUICK)
      )
    }
  }
}

@Composable
private fun FolderChipLabel(chip: InboxChromeChip.Folder, unreadCount: Int) {
  val name = if (chip.type == ChatFolderRecord.FolderType.ALL) {
    stringResource(R.string.ChatFoldersFragment__all_chats)
  } else {
    chip.name
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(text = name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (unreadCount > 0) {
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = if (unreadCount > 99) "99+" else unreadCount.toString(),
        style = MaterialTheme.typography.labelSmall
      )
    }
  }
}

@Composable
fun InboxUnreadFilterBanner(
  onClear: () -> Unit,
  modifier: Modifier = Modifier
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 4.dp)
      .testTag(GroupsVisualBrowseTestTags.UNREAD_BANNER),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Text(
      text = stringResource(R.string.GroupsVisualBrowse__filtered_by_unread),
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    TextButton(
      onClick = onClear,
      modifier = Modifier.testTag(GroupsVisualBrowseTestTags.CLEAR_UNREAD)
    ) {
      Text(stringResource(R.string.GroupsVisualBrowse__clear_filter))
    }
  }
}

@Composable
fun GroupsVisualBrowseGrid(
  state: GroupsVisualBrowseState,
  enrichment: Map<Long, CardEnrichment>,
  onVisibleCards: (List<VisibleCard>) -> Unit,
  onLoadMore: () -> Unit,
  onOpenGroup: (GroupBrowseCard) -> Unit,
  onThreadLongPress: (Long, View) -> Unit,
  onExpandGroup: (Long) -> Unit,
  onCollapseGroup: () -> Unit,
  onLoadOlderGroupMessages: (Long) -> Unit,
  onDownloadGroupMedia: (Long, Long, AttachmentId) -> Unit,
  onPullUnread: () -> Unit,
  onClearUnread: () -> Unit,
  modifier: Modifier = Modifier
) {
  var refreshing by remember { mutableStateOf(false) }
  val pullState = rememberPullToRefreshState()
  val gridState = rememberLazyGridState()
  val lineListState = rememberLazyListState()
  val endReached = rememberUpdatedState(state.groupsEndReached)
  val haptics = LocalHapticFeedback.current

  LaunchedEffect(state.expandedGroupMessages?.threadId, state.expandedGroupMessages?.loading, state.lineGroupLayoutEnabled) {
    val expandedMessages = state.expandedGroupMessages ?: return@LaunchedEffect
    val expandedThreadId = expandedMessages.threadId
    if (!state.lineGroupLayoutEnabled || expandedMessages.loading) return@LaunchedEffect

    var previousItemHeight: Int? = null
    var stableFrames = 0
    var frameCount = 0
    while (frameCount < 60 && stableFrames < 5) {
      withFrameNanos { }
      val item = lineListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == expandedThreadId } ?: return@LaunchedEffect
      if (item.size == previousItemHeight) {
        stableFrames += 1
      } else {
        stableFrames = 0
        previousItemHeight = item.size
      }
      frameCount += 1
    }

    val layoutInfo = lineListState.layoutInfo
    val expandedItem = layoutInfo.visibleItemsInfo.firstOrNull { it.key == expandedThreadId } ?: return@LaunchedEffect
    val overflow = expandedItem.offset + expandedItem.size - layoutInfo.viewportEndOffset
    if (overflow > 0) {
      lineListState.animateScrollBy(overflow.toFloat())
    }
  }

  // Enrich only what is laid out on screen (visibleItemsInfo excludes prefetched items); re-requests when a
  // visible card's date, attention, or layout changes, and lets the ViewModel cancel cards that scrolled off.
  // Leaving the Groups surface (tab switch) cancels any in-flight enrichment. Wait for scroll idle so flings
  // do not start cover I/O for tiles that are only briefly on screen.
  DisposableEffect(Unit) {
    onDispose { onVisibleCards(emptyList()) }
  }

  val cardsById = remember(state.groupCards) { state.groupCards.associateBy { it.threadId } }

  LaunchedEffect(gridState, lineListState, cardsById, state.lineGroupLayoutEnabled) {
    snapshotFlow {
      val isScrolling = if (state.lineGroupLayoutEnabled) lineListState.isScrollInProgress else gridState.isScrollInProgress
      if (isScrolling) {
        null
      } else {
        if (state.lineGroupLayoutEnabled) {
          lineListState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
            (info.key as? Long)?.let { cardsById[it] }?.let {
              VisibleCard(
                it.threadId,
                it.enrichKey.copy(includeCoverMedia = false)
              )
            }
          }
        } else {
          gridState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
            (info.key as? Long)?.let { cardsById[it] }?.let {
              VisibleCard(
                it.threadId,
                it.enrichKey.copy(includeCoverMedia = true)
              )
            }
          }
        }
      }
    }
      .filter { it != null }
      .distinctUntilChanged()
      .collect { onVisibleCards(it!!) }
  }

  LaunchedEffect(gridState, lineListState, state.lineGroupLayoutEnabled) {
    snapshotFlow {
      val (itemCount, lastIndex) = if (state.lineGroupLayoutEnabled) {
        val layout = lineListState.layoutInfo
        layout.totalItemsCount to (layout.visibleItemsInfo.lastOrNull()?.index ?: -1)
      } else {
        val layout = gridState.layoutInfo
        layout.totalItemsCount to (layout.visibleItemsInfo.lastOrNull()?.index ?: -1)
      }
      !endReached.value && itemCount > 0 && lastIndex >= itemCount - LOAD_MORE_THRESHOLD
    }
      .distinctUntilChanged()
      .filter { it }
      .collect { onLoadMore() }
  }

  val pullFeedback = rememberPullFeedback(
    pullState = pullState,
    unreadOnly = state.unreadOnly,
    haptics = haptics
  )

  LaunchedEffect(refreshing) {
    if (refreshing) {
      if (state.unreadOnly) {
        onClearUnread()
      } else {
        onPullUnread()
      }
      refreshing = false
    }
  }

  PullToRefreshBox(
    isRefreshing = refreshing,
    onRefresh = { refreshing = true },
    state = pullState,
    modifier = modifier.fillMaxSize()
  ) {
    val emptyModifier = Modifier
      .fillMaxSize()
      .graphicsLayer { translationY = pullFeedback.contentOffsetPx }

    if (state.groupCards.isEmpty() && !state.loading) {
      Box(modifier = emptyModifier) {
        InboxPullAffordance(
          unreadOnly = state.unreadOnly,
          pullFeedback = pullFeedback,
          modifier = Modifier.align(Alignment.TopCenter)
        )
        LazyColumn(modifier = Modifier.fillMaxSize()) {
          item {
            Box(
              modifier = Modifier
                .fillParentMaxWidth()
                .height(420.dp),
              contentAlignment = Alignment.Center
            ) {
              Text(
                text = stringResource(
                  if (state.unreadOnly) {
                    R.string.GroupsVisualBrowse__no_unread_groups
                  } else {
                    R.string.GroupsVisualBrowse__empty_groups
                  }
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }
      }
      return@PullToRefreshBox
    }

    Box(modifier = Modifier.fillMaxSize()) {
      InboxPullAffordance(
        unreadOnly = state.unreadOnly,
        pullFeedback = pullFeedback,
        modifier = Modifier.align(Alignment.TopCenter)
      )

      if (state.lineGroupLayoutEnabled) {
        LazyColumn(
          state = lineListState,
          contentPadding = PaddingValues(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = pullFeedback.contentOffsetPx }
            .testTag(GroupsVisualBrowseTestTags.GRID)
        ) {
          items(items = state.groupCards, key = { it.threadId }, contentType = { "group-line" }) { card ->
            val expandedMessages = state.expandedGroupMessages?.takeIf { it.threadId == card.threadId }
            GroupLineCard(
              card = card,
              enrichment = enrichment[card.threadId],
              expandedMessages = expandedMessages,
              onOpen = { onOpenGroup(card) },
              onToggle = { if (expandedMessages != null) onCollapseGroup() else onExpandGroup(card.threadId) },
              onLongClick = { onThreadLongPress(card.threadId, it) },
              onLoadOlder = { onLoadOlderGroupMessages(card.threadId) },
              onDownloadMedia = { messageId, attachmentId ->
                onDownloadGroupMedia(card.threadId, messageId, attachmentId)
              },
              onRetry = { onExpandGroup(card.threadId) }
            )
          }
        }
      } else {
        LazyVerticalGrid(
          state = gridState,
          columns = GridCells.Fixed(2),
          contentPadding = PaddingValues(16.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = pullFeedback.contentOffsetPx }
            .testTag(GroupsVisualBrowseTestTags.GRID)
        ) {
          items(
            items = state.groupCards,
            key = { it.threadId },
            contentType = { if (it.attention != GroupAttentionKind.NONE) "attention" else "cover" }
          ) { card ->
            GroupCoverCard(
              card = card,
              enrichment = enrichment[card.threadId],
              onClick = { onOpenGroup(card) },
              onLongClick = { onThreadLongPress(card.threadId, it) }
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupLineCard(
  card: GroupBrowseCard,
  enrichment: CardEnrichment?,
  expandedMessages: ExpandedGroupMessages?,
  onOpen: () -> Unit,
  onToggle: () -> Unit,
  onLongClick: (View) -> Unit,
  onLoadOlder: () -> Unit,
  onDownloadMedia: (Long, AttachmentId) -> Unit,
  onRetry: () -> Unit
) {
  val anchor = LocalView.current
  val chevronRotation by animateFloatAsState(
    targetValue = if (expandedMessages != null) 90f else 0f,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "group-preview-chevron"
  )
  val previewTexts = buildList {
    enrichment?.extraSnippets?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { add(it) }
    card.snippet.takeIf { it.isNotBlank() }?.let { add(it) }
  }.takeLast(2)
  val attention = card.attention != GroupAttentionKind.NONE

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = if (attention) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    modifier = Modifier
      .fillMaxWidth()
      .alpha(if (card.isUnread) 1f else READ_ALPHA)
      .combinedClickable(
        onClick = onOpen,
        onLongClick = { onLongClick(anchor) }
      )
  ) {
    Column(modifier = Modifier.animateContentSize()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        AvatarImage(
          recipientId = card.recipientId,
          modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
        )
        Column(
          modifier = Modifier
            .weight(1f)
            .padding(horizontal = 10.dp)
        ) {
          Text(
            text = card.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          if (previewTexts.isEmpty()) {
            Text(
              text = stringResource(R.string.GroupsVisualBrowse__no_message_preview),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          } else {
            previewTexts.forEach { preview ->
              Text(
                text = preview,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
              )
            }
          }
        }
        Column(horizontalAlignment = Alignment.End) {
          if (card.pinRank != null) PinMark()
          if (card.unreadCount > 0) UnreadBadge(card.unreadCount, card.muted)
          IconButton(onClick = onToggle, modifier = Modifier.size(40.dp)) {
            Icon(
              imageVector = SignalIcons.ChevronRight.imageVector,
              contentDescription = stringResource(
                if (expandedMessages != null) R.string.GroupsVisualBrowse__collapse else R.string.GroupsVisualBrowse__expand
              ),
              modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
            )
          }
        }
      }

      if (expandedMessages != null) {
        androidx.compose.material3.HorizontalDivider()
        when {
          expandedMessages.loading -> Text(
            text = stringResource(R.string.GroupsVisualBrowse__loading_messages),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
          )
          expandedMessages.error && expandedMessages.messages.isEmpty() -> TextButton(
            onClick = onRetry,
            modifier = Modifier.align(Alignment.CenterHorizontally)
          ) {
            Text(stringResource(R.string.GroupsVisualBrowse__retry_loading_messages))
          }
          else -> ExpandedGroupMessageList(
            messages = expandedMessages,
            onLoadOlder = onLoadOlder,
            onDownloadMedia = onDownloadMedia
          )
        }
      }
    }
  }
}

@Composable
private fun ExpandedGroupMessageList(
  messages: ExpandedGroupMessages,
  onLoadOlder: () -> Unit,
  onDownloadMedia: (Long, AttachmentId) -> Unit
) {
  val listState = rememberLazyListState()
  val consumeBoundaryScroll = remember {
    object : NestedScrollConnection {
      override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        return Offset(x = 0f, y = available.y)
      }
    }
  }
  var activeVideoAttachmentId by remember(messages.threadId) { mutableStateOf<AttachmentId?>(null) }
  LaunchedEffect(listState, messages.messages.size, messages.hasMore, messages.loadingOlder) {
    snapshotFlow {
      val layout = listState.layoutInfo
      val lastVisible = layout.visibleItemsInfo.maxOfOrNull { it.index } ?: -1
      messages.hasMore && !messages.loadingOlder && layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 6
    }
      .distinctUntilChanged()
      .filter { it }
      .collect { onLoadOlder() }
  }

  Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
    if (messages.loadingOlder) {
      Text(
        text = stringResource(R.string.GroupsVisualBrowse__loading_messages),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.align(Alignment.CenterHorizontally)
      )
    } else if (messages.error) {
      TextButton(onClick = onLoadOlder, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Text(stringResource(R.string.GroupsVisualBrowse__retry_loading_messages))
      }
    }
    LazyColumn(
      state = listState,
      reverseLayout = true,
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(max = 480.dp)
        .nestedScroll(consumeBoundaryScroll)
        .testTag(GroupsVisualBrowseTestTags.EXPANDED_MESSAGES)
    ) {
      itemsIndexed(
        items = messages.messages,
        key = { _, message -> message.id },
        contentType = { _, message -> if (message.media.isEmpty()) "text-message" else "media-message" }
      ) { index, message ->
        val older = messages.messages.getOrNull(index + 1)
        val newer = messages.messages.getOrNull(index - 1)
        val startsCluster = ChatCaptureRules.clusterStarts(
          currentTimestamp = message.dateSent,
          currentSender = message.senderId.toLong(),
          currentIsUpdate = message.isUpdate,
          olderTimestamp = older?.dateSent,
          olderSender = older?.senderId?.toLong(),
          olderIsUpdate = older?.isUpdate == true
        )
        val endsCluster = ChatCaptureRules.clusterEnds(
          currentTimestamp = message.dateSent,
          currentSender = message.senderId.toLong(),
          currentIsUpdate = message.isUpdate,
          hasReactions = message.reactions.isNotEmpty(),
          newerTimestamp = newer?.dateSent,
          newerSender = newer?.senderId?.toLong(),
          newerIsUpdate = newer?.isUpdate == true
        )
        ExpandedGroupMessageRow(
          message = message,
          startsCluster = startsCluster,
          endsCluster = endsCluster,
          senderNameColor = expandedMessageNameColor(message.senderId, messages.messages),
          loadingMediaAttachmentIds = messages.loadingMediaAttachmentIds,
          activeVideoAttachmentId = activeVideoAttachmentId,
          onPlayVideo = { attachmentId -> activeVideoAttachmentId = attachmentId },
          onStopVideo = { attachmentId ->
            if (activeVideoAttachmentId == attachmentId) activeVideoAttachmentId = null
          },
          onDownloadMedia = { attachmentId -> onDownloadMedia(message.id, attachmentId) }
        )
      }
    }
    if (!messages.hasMore && messages.messages.isNotEmpty()) {
      Text(
        text = stringResource(R.string.GroupsVisualBrowse__beginning_of_conversation),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(4.dp)
      )
    }
  }
}

@Composable
private fun expandedMessageNameColor(senderId: RecipientId, messagesNewestFirst: List<ExpandedGroupMessage>): Color {
  val senderKeys = ChatCaptureRules.incomingSenderKeys(
    messagesNewestFirst.asReversed().map { it.senderId.toLong() to it.outgoing }
  )
  val index = ChatCaptureRules.nameColorIndex(senderId.toLong(), senderKeys)
  return NameColors.all[index % NameColors.all.size].resolve()
}

@Composable
private fun ExpandedGroupMessageRow(
  message: ExpandedGroupMessage,
  startsCluster: Boolean,
  endsCluster: Boolean,
  senderNameColor: Color,
  loadingMediaAttachmentIds: Set<AttachmentId>,
  activeVideoAttachmentId: AttachmentId?,
  onPlayVideo: (AttachmentId) -> Unit,
  onStopVideo: (AttachmentId) -> Unit,
  onDownloadMedia: (AttachmentId) -> Unit
) {
  val corners = ChatCaptureRules.bubbleCorners(message.outgoing, startsCluster, endsCluster)
  val dateText = ChatCaptureRules.formatTime12(message.dateSent)
  val outgoingColor = message.chatColor?.let { Color(it) }
  if (message.isUpdate) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 5.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      if (message.body.isNotBlank()) {
        Text(
          text = MentionMarks.annotate(message.body),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
      }
    }
    return
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxWidth()
      .padding(top = corners.topSpacing.dp, bottom = corners.bottomSpacing.dp)
  ) {
    val maxBubbleWidth = (maxWidth - 68.dp).coerceAtLeast(160.dp)
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start,
      verticalAlignment = Alignment.Bottom
    ) {
      if (!message.outgoing) {
        Box(
          modifier = Modifier.width(32.dp),
          contentAlignment = Alignment.BottomStart
        ) {
          if (endsCluster) {
            AvatarImage(
              recipientId = message.senderId,
              modifier = Modifier
                .padding(bottom = 2.dp)
                .size(26.dp)
                .clip(CircleShape)
            )
          }
        }
      }
      Column(
        modifier = Modifier
          .widthIn(max = if (message.media.isNotEmpty()) minOf(280.dp, maxBubbleWidth) else maxBubbleWidth)
          .clip(
            RoundedCornerShape(
              topStart = corners.topStart.dp,
              topEnd = corners.topEnd.dp,
              bottomEnd = corners.bottomEnd.dp,
              bottomStart = corners.bottomStart.dp
            )
          )
          .background(
            if (message.outgoing) outgoingColor ?: MaterialTheme.colorScheme.surfaceContainerHighest
            else MaterialTheme.colorScheme.surfaceContainerHigh
          )
          .padding(if (message.media.isEmpty()) PaddingValues(horizontal = 12.dp, vertical = 8.dp) else PaddingValues(0.dp))
      ) {
        OutgoingTheme(outgoingColor) {
        if (!message.outgoing && startsCluster) {
          Text(
            text = message.senderName,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = senderNameColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
          )
        }
        if (!message.quoteBody.isNullOrBlank()) {
          MessageQuotePreview(message.quoteAuthorName.orEmpty(), message.quoteBody)
        }
        message.media.forEachIndexed { index, media ->
          ExpandedGroupImage(
            media = media,
            corners = corners,
            imageIsLastContent = index == message.media.lastIndex && message.body.isBlank(),
            isLoading = media.attachmentId in loadingMediaAttachmentIds,
            isVideoActive = media.attachmentId == activeVideoAttachmentId,
            onPlayVideo = { onPlayVideo(media.attachmentId) },
            onStopVideo = { onStopVideo(media.attachmentId) },
            onDownload = { onDownloadMedia(media.attachmentId) }
          )
        }
        if (message.body.isNotBlank()) {
          Row(
            modifier = Modifier
              .then(
                if (message.media.isNotEmpty()) Modifier.fillMaxWidth()
                else Modifier.width(IntrinsicSize.Max)
              )
              .padding(if (message.media.isNotEmpty()) PaddingValues(horizontal = 12.dp, vertical = 8.dp) else PaddingValues(0.dp)),
            verticalAlignment = Alignment.Bottom
          ) {
            Text(
              text = MentionMarks.annotate(message.body),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f, fill = false)
            )
            Text(
              text = dateText,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(start = 8.dp)
            )
          }
        } else {
          Text(
            text = dateText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
              .align(Alignment.End)
              .padding(horizontal = 8.dp, vertical = 4.dp)
          )
        }
      }
      }
      Spacer(modifier = Modifier.width(32.dp))
    }
  }
  if (message.reactions.isNotEmpty()) {
    MessageReactions(message.reactions.map { it.emoji to it.authorName })
  }
}

@Composable
private fun ExpandedGroupImage(
  media: ExpandedGroupMedia,
  corners: ChatCaptureRules.BubbleCorners,
  imageIsLastContent: Boolean,
  isLoading: Boolean,
  isVideoActive: Boolean,
  onPlayVideo: () -> Unit,
  onStopVideo: () -> Unit,
  onDownload: () -> Unit
) {
  val imageShape = RoundedCornerShape(
    topStart = corners.topStart.dp,
    topEnd = corners.topEnd.dp,
    bottomEnd = if (imageIsLastContent) corners.bottomEnd.dp else 0.dp,
    bottomStart = if (imageIsLastContent) corners.bottomStart.dp else 0.dp
  )
  BoxWithConstraints(
    modifier = Modifier
      .widthIn(max = 280.dp)
      .heightIn(max = 360.dp)
      .clip(imageShape)
  ) {
    val mediaIsReady = media.uri != null &&
      (!media.isVideo || media.transferState == AttachmentTable.TRANSFER_PROGRESS_DONE)
    if (mediaIsReady) {
      if (media.isVideo) {
        ExpandedGroupVideo(
          media = media,
          isActive = isVideoActive,
          onPlay = onPlayVideo,
          onStop = onStopVideo,
          maxWidth = maxWidth.coerceAtMost(280.dp),
          maxHeight = maxHeight.coerceAtMost(360.dp)
        )
      } else {
        GlideImage(
          model = DecryptableUri(
            uri = media.uri,
            thumbnailTimeUs = media.thumbnailTimeUs,
            contentType = media.contentType
          ),
          imageSize = DpSize(width = maxWidth.coerceAtMost(280.dp), height = maxHeight.coerceAtMost(360.dp)),
          scaleType = GlideImageScaleType.FIT_CENTER,
          modifier = Modifier.fillMaxSize()
        )
      }
    } else {
      val isDownloading = isLoading ||
        media.transferState == AttachmentTable.TRANSFER_PROGRESS_STARTED ||
        media.transferState == AttachmentTable.TRANSFER_RESTORE_IN_PROGRESS
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(4f / 5f)
          .background(MaterialTheme.colorScheme.surfaceContainerHigh)
          .clickable(enabled = !isLoading) { onDownload() },
        contentAlignment = Alignment.Center
      ) {
        if (isDownloading) {
          CircularProgressIndicator()
        } else {
          Icon(
            painter = painterResource(R.drawable.symbol_arrow_down_tint_24),
            contentDescription = stringResource(R.string.GroupsVisualBrowse__download_preview_media),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(36.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun ExpandedGroupVideo(
  media: ExpandedGroupMedia,
  isActive: Boolean,
  onPlay: () -> Unit,
  onStop: () -> Unit,
  maxWidth: Dp,
  maxHeight: Dp
) {
  val aspectRatio = if (media.width > 0 && media.height > 0) {
    media.width.toFloat() / media.height
  } else {
    16f / 9f
  }
  val frameWidth = minOf(maxWidth, maxHeight * aspectRatio)
  val frameHeight = minOf(maxHeight, maxWidth / aspectRatio)
  val lifecycleOwner = LocalLifecycleOwner.current
  val isActiveState = rememberUpdatedState(isActive)
  val onStopState = rememberUpdatedState(onStop)

  DisposableEffect(media.attachmentId) {
    onDispose {
      if (isActiveState.value) onStopState.value()
    }
  }

  Box(modifier = Modifier.size(frameWidth, frameHeight), contentAlignment = Alignment.Center) {
    if (isActive) {
      var videoPlayer by remember(media.attachmentId) { mutableStateOf<VideoPlayer?>(null) }
      DisposableEffect(lifecycleOwner, videoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
          if (event == Lifecycle.Event.ON_PAUSE) videoPlayer?.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
      }
      AndroidView(
        factory = { context ->
          VideoPlayer(context).apply {
            setExoPlayerPool(AppDependencies.exoPlayerPool)
            setKeepContentOnPlayerReset(true)
            if (media.clipEndTimeMs > media.clipStartTimeMs) {
              setVideoSource(
                media.uri!!,
                true,
                GROUP_PREVIEW_VIDEO_PLAYER_TAG,
                media.clipStartTimeMs,
                media.clipEndTimeMs
              )
            } else {
              setVideoSource(media.uri!!, true, GROUP_PREVIEW_VIDEO_PLAYER_TAG)
            }
            videoPlayer = this
          }
        },
        onRelease = { player ->
          if (videoPlayer === player) videoPlayer = null
          player.cleanup()
        },
        modifier = Modifier.fillMaxSize()
      )
    } else {
      GlideImage(
        model = DecryptableUri(
          uri = media.uri!!,
          thumbnailTimeUs = media.thumbnailTimeUs,
          contentType = media.contentType
        ),
        imageSize = DpSize(frameWidth, frameHeight),
        scaleType = GlideImageScaleType.FIT_CENTER,
        modifier = Modifier.fillMaxSize()
      )
      Box(
        modifier = Modifier
          .size(56.dp)
          .background(Color.Black.copy(alpha = 0.65f), CircleShape)
          .clickable(onClick = onPlay),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          painter = painterResource(CoreUiR.drawable.symbol_play_fill_24),
          contentDescription = stringResource(R.string.GroupsVisualBrowse__play_video),
          tint = Color.White,
          modifier = Modifier.size(32.dp)
        )
      }
    }
  }
}

private const val GROUP_PREVIEW_VIDEO_PLAYER_TAG = "GroupPreview"

@Composable
fun DirectMessagesList(
  state: GroupsVisualBrowseState,
  onLoadMore: () -> Unit,
  onOpen: (DirectBrowseItem) -> Unit,
  onThreadLongPress: (Long, View) -> Unit,
  onPullUnread: () -> Unit,
  onClearUnread: () -> Unit,
  modifier: Modifier = Modifier
) {
  var refreshing by remember { mutableStateOf(false) }
  val pullState = rememberPullToRefreshState()
  val listState = rememberLazyListState()
  val endReached = rememberUpdatedState(state.directEndReached)
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current

  LaunchedEffect(listState) {
    snapshotFlow {
      val info = listState.layoutInfo
      val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
      !endReached.value && info.totalItemsCount > 0 && last >= info.totalItemsCount - LOAD_MORE_THRESHOLD
    }
      .distinctUntilChanged()
      .filter { it }
      .collect { onLoadMore() }
  }
  val pullFeedback = rememberPullFeedback(
    pullState = pullState,
    unreadOnly = state.unreadOnly,
    haptics = haptics
  )

  LaunchedEffect(refreshing) {
    if (refreshing) {
      if (state.unreadOnly) {
        onClearUnread()
      } else {
        onPullUnread()
      }
      refreshing = false
    }
  }

  PullToRefreshBox(
    isRefreshing = refreshing,
    onRefresh = { refreshing = true },
    state = pullState,
    modifier = modifier.fillMaxSize()
  ) {
    val emptyModifier = Modifier
      .fillMaxSize()
      .graphicsLayer { translationY = pullFeedback.contentOffsetPx }

    if (state.directItems.isEmpty() && !state.loading) {
      Box(modifier = emptyModifier) {
        InboxPullAffordance(
          unreadOnly = state.unreadOnly,
          pullFeedback = pullFeedback,
          modifier = Modifier.align(Alignment.TopCenter)
        )
        LazyColumn(modifier = Modifier.fillMaxSize()) {
          item {
            Box(
              modifier = Modifier
                .fillParentMaxWidth()
                .height(420.dp),
              contentAlignment = Alignment.Center
            ) {
              Text(
                text = stringResource(
                  if (state.unreadOnly) {
                    R.string.GroupsVisualBrowse__no_unread_direct
                  } else {
                    R.string.GroupsVisualBrowse__empty_direct
                  }
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }
      }
      return@PullToRefreshBox
    }

    Box(modifier = Modifier.fillMaxSize()) {
      InboxPullAffordance(
        unreadOnly = state.unreadOnly,
        pullFeedback = pullFeedback,
        modifier = Modifier.align(Alignment.TopCenter)
      )

      LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 8.dp),
        modifier = Modifier
          .fillMaxSize()
          .graphicsLayer { translationY = pullFeedback.contentOffsetPx }
          .testTag(GroupsVisualBrowseTestTags.DIRECT_LIST)
      ) {
        items(state.directItems, key = { it.threadId }) { item ->
          DirectMessageRow(
            item = item,
            relativeTime = remember(item.date) {
              DateUtils.getBriefRelativeTimeSpanString(context, Locale.getDefault(), item.date).first
            },
            onClick = { onOpen(item) },
            onLongClick = { onThreadLongPress(item.threadId, it) }
          )
        }
      }
    }
  }
}

private data class InboxPullFeedback(
  val visibleFraction: Float,
  val armed: Boolean,
  val contentOffsetPx: Float
)

@Composable
private fun rememberPullFeedback(
  pullState: PullToRefreshState,
  unreadOnly: Boolean,
  haptics: androidx.compose.ui.hapticfeedback.HapticFeedback
): InboxPullFeedback {
  val distance = pullState.distanceFraction.coerceAtLeast(0f)
  val visibleFraction = distance.coerceIn(0f, 1.15f)
  val armed = distance >= 1f
  var hapticArmed by remember(unreadOnly) { mutableStateOf(false) }

  LaunchedEffect(armed, unreadOnly) {
    if (armed && !hapticArmed) {
      hapticArmed = true
      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    } else if (!armed && distance < 0.6f) {
      hapticArmed = false
    }
  }

  val contentOffsetPx by animateFloatAsState(
    targetValue = (visibleFraction.coerceAtMost(1.05f) * 62f),
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioMediumBouncy,
      stiffness = Spring.StiffnessLow
    ),
    label = "inbox-pull-content-offset"
  )

  return InboxPullFeedback(
    visibleFraction = visibleFraction,
    armed = armed,
    contentOffsetPx = contentOffsetPx
  )
}

@Composable
private fun InboxPullAffordance(
  unreadOnly: Boolean,
  pullFeedback: InboxPullFeedback,
  modifier: Modifier = Modifier
) {
  val pillScale by animateFloatAsState(
    targetValue = 0.88f + (pullFeedback.visibleFraction.coerceAtMost(1f) * 0.12f),
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioMediumBouncy,
      stiffness = Spring.StiffnessMediumLow
    ),
    label = "inbox-pull-pill-scale"
  )

  val alpha = (pullFeedback.visibleFraction * 1.15f).coerceIn(0f, 1f)
  val label = when {
    unreadOnly && pullFeedback.armed -> stringResource(R.string.GroupsVisualBrowse__release_to_show_all)
    unreadOnly -> stringResource(R.string.GroupsVisualBrowse__pull_to_show_all)
    pullFeedback.armed -> stringResource(R.string.GroupsVisualBrowse__release_for_unread)
    else -> stringResource(R.string.GroupsVisualBrowse__pull_for_unread)
  }

  Surface(
    shape = RoundedCornerShape(999.dp),
    tonalElevation = if (pullFeedback.armed) 4.dp else 1.dp,
    shadowElevation = if (pullFeedback.armed) 6.dp else 0.dp,
    color = if (pullFeedback.armed) {
      MaterialTheme.colorScheme.primaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerHigh
    },
    modifier = modifier
      .offset(y = 10.dp)
      .graphicsLayer {
        this.alpha = alpha
        translationY = pullFeedback.contentOffsetPx * 0.3f
      }
      .scale(pillScale)
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      color = if (pullFeedback.armed) {
        MaterialTheme.colorScheme.onPrimaryContainer
      } else {
        MaterialTheme.colorScheme.onSurfaceVariant
      },
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DirectMessageRow(
  item: DirectBrowseItem,
  relativeTime: String,
  onClick: () -> Unit,
  onLongClick: (View) -> Unit,
  modifier: Modifier = Modifier
) {
  val anchor = LocalView.current
  Row(
    modifier = modifier
      .fillMaxWidth()
      .combinedClickable(
        onClick = onClick,
        onLongClick = { onLongClick(anchor) }
      )
      .padding(horizontal = 16.dp, vertical = 10.dp)
      .alpha(if (item.muted) MUTED_ALPHA else 1f),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Box {
      AvatarImage(
        recipientId = item.recipientId,
        modifier = Modifier
          .size(56.dp)
          .clip(CircleShape)
      )
      if (item.isUnread) {
        UnreadBadge(
          count = item.unreadCount.coerceAtLeast(1),
          muted = item.muted,
          modifier = Modifier.align(Alignment.TopEnd)
        )
      }
    }

    Spacer(modifier = Modifier.width(16.dp))

    Column(modifier = Modifier.weight(1f)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (item.pinRank != null) {
          PinMark()
          Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
          text = item.title,
          style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = if (item.isUnread) FontWeight.SemiBold else FontWeight.Medium
          ),
          // PETASOS: explicit colour. This list sits in MainActivity's transparent Scaffold, so the
          // inherited LocalContentColor is Compose's default black, invisible on the dark surface.
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = relativeTime,
          style = MaterialTheme.typography.labelMedium,
          color = if (item.isUnread) {
            MaterialTheme.colorScheme.onSurface
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          }
        )
      }
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = item.snippet.ifBlank { " " },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupCoverCard(
  card: GroupBrowseCard,
  enrichment: CardEnrichment?,
  onClick: () -> Unit,
  onLongClick: (View) -> Unit = {},
  modifier: Modifier = Modifier
) {
  val anchor = LocalView.current
  val attention = GroupCoverLayout.showsAttentionMarks(card.attention)
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = if (attention) {
      BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
      null
    },
    modifier = modifier
      .fillMaxWidth()
      .aspectRatio(0.85f)
      .alpha(if (card.isUnread) 1f else READ_ALPHA)
      .combinedClickable(
        onClick = onClick,
        onLongClick = { onLongClick(anchor) }
      )
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f)
          .padding(8.dp)
      ) {
        LatestMessageBubble(
          snippet = card.snippet,
          senderId = null,
          modifier = Modifier
            .align(Alignment.CenterStart)
            .padding(end = 52.dp)
        )
        if (attention) {
          MentionMark(modifier = Modifier.align(Alignment.TopStart))
        }
        Box(modifier = Modifier.align(Alignment.TopEnd)) {
          AvatarImage(
            recipientId = card.recipientId,
            modifier = Modifier
              .size(44.dp)
              .clip(CircleShape)
          )
          if (card.muted) {
            MuteMark(modifier = Modifier.align(Alignment.BottomEnd))
          }
        }
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .weight(2f)
          .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
      ) {
        val wash = card.chatColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primaryContainer
        when (val bottom = GroupCoverLayout.bottom(enrichment?.coverMedia.orEmpty(), enrichment?.extraSnippets.orEmpty())) {
          is GroupCoverBottom.Images -> MediaCollage(media = bottom.media)
          is GroupCoverBottom.Messages -> ExtraMessageStack(texts = bottom.texts, wash = wash)
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (card.pinRank != null) {
          PinMark()
          Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
          text = card.title,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        if (card.unreadCount > 0) {
          UnreadBadge(count = card.unreadCount, muted = card.muted)
        }
      }
    }
  }
}

@Composable
private fun LatestMessageBubble(
  snippet: String,
  senderId: RecipientId?,
  modifier: Modifier = Modifier
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    if (senderId != null) {
      AvatarImage(
        recipientId = senderId,
        modifier = Modifier
          .size(28.dp)
          .clip(CircleShape)
      )
    }
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHighest,
      modifier = Modifier.weight(1f, fill = false)
    ) {
      Text(
        text = snippet.ifBlank { " " },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
      )
    }
  }
}

@Composable
private fun ExtraMessageStack(texts: List<String>, wash: Color) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(wash)
      .padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    if (texts.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize())
    } else {
      texts.forEach { text ->
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
          modifier = Modifier.fillMaxWidth()
        ) {
          Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun MediaCollage(media: List<CoverMedia>) {
  when {
    media.isEmpty() -> Box(modifier = Modifier.fillMaxSize())
    media.size == 1 -> DecryptableMedia(media = media[0], modifier = Modifier.fillMaxSize())
    else -> Row(modifier = Modifier.fillMaxSize()) {
      DecryptableMedia(media = media[0], modifier = Modifier.weight(1f).fillMaxSize())
      DecryptableMedia(media = media[1], modifier = Modifier.weight(1f).fillMaxSize())
    }
  }
}

@Composable
private fun MuteMark(modifier: Modifier = Modifier) {
  Icon(
    painter = painterResource(R.drawable.symbol_bell_slash_compact_16),
    contentDescription = stringResource(R.string.GroupsVisualBrowse__muted),
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.size(18.dp)
  )
}

@Composable
private fun MentionMark(modifier: Modifier = Modifier) {
  Icon(
    painter = painterResource(R.drawable.ic_at_20),
    contentDescription = stringResource(R.string.GroupsVisualBrowse__mentioned),
    tint = MaterialTheme.colorScheme.primary,
    modifier = modifier.size(18.dp)
  )
}

@Composable
private fun PinMark(modifier: Modifier = Modifier) {
  Icon(
    painter = painterResource(R.drawable.symbol_pin_24),
    contentDescription = null,
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.size(14.dp)
  )
}

@Composable
private fun UnreadBadge(count: Int, muted: Boolean, modifier: Modifier = Modifier) {
  // Muted chats get a neutral badge so they do not compete with chats that want attention.
  val container = if (muted) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.primary
  val content = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .background(container, CircleShape)
      .padding(horizontal = 6.dp, vertical = 2.dp)
  ) {
    Text(
      text = if (count > 99) "99+" else count.toString(),
      style = MaterialTheme.typography.labelSmall,
      color = content
    )
  }
}

@Composable
private fun DecryptableMedia(media: CoverMedia, modifier: Modifier = Modifier) {
  // Bounded decode: Glide gets an explicit override from the tile's constraints (capped), never the
  // CustomTarget SIZE_ORIGINAL fallback that decoded the full DecryptableUri.
  BoxWithConstraints(modifier = modifier) {
    val size = DpSize(
      width = maxWidth.coerceIn(1.dp, MAX_COVER_TILE),
      height = maxHeight.coerceIn(1.dp, MAX_COVER_TILE)
    )
    GlideImage(
      model = DecryptableUri(media.uri, contentType = media.contentType),
      imageSize = size,
      scaleType = GlideImageScaleType.CENTER_CROP,
      modifier = Modifier.fillMaxSize()
    )
  }
}

@Composable
private fun QuickListsTab() {
  val context = LocalContext.current
  val activity = LocalActivity.current
  var tick by remember { mutableIntStateOf(0) }
  var rows by remember { mutableStateOf(emptyList<org.thoughtcrime.securesms.database.QuickSendTable.QuickListChat>()) }
  var showManager by remember { mutableStateOf(false) }
  var editListId by remember { mutableStateOf<Long?>(null) }
  LifecycleStartEffect(Unit) {
    tick += 1
    onStopOrDispose { }
  }
  LaunchedEffect(tick) {
    rows = withContext(Dispatchers.IO) { SignalDatabase.quickSends.inboxChats() }
  }

  if (showManager || editListId != null) {
    QuickSendListsScreen(
      onBack = {
        showManager = false
        editListId = null
        tick += 1
      },
      initialListId = editListId
    )
    return
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp),
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
      Column(modifier = Modifier.padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .size(56.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = SignalIcons.Send.imageVector,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.size(28.dp)
            )
          }
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.QuickSend__quick_lists),
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface
            )
            Text(
              text = stringResource(R.string.QuickSend__quick_lists_description),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          QuickListStepIcon(SignalIcons.Group)
          QuickListStepIcon(SignalIcons.Person)
          Icon(
            imageVector = SignalIcons.ArrowEnd.imageVector,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
          )
          QuickListStepIcon(SignalIcons.Send)
          Spacer(modifier = Modifier.weight(1f))
          TextButton(onClick = { showManager = true }) {
            Icon(
              imageVector = SignalIcons.Plus.imageVector,
              contentDescription = null,
              modifier = Modifier.size(18.dp)
            )
            Text(
              text = stringResource(R.string.QuickSend__new_list),
              modifier = Modifier.padding(start = 4.dp)
            )
          }
        }
      }
    }

    if (rows.isEmpty()) {
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .padding(horizontal = 28.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        Icon(
          imageVector = SignalIcons.Group.imageVector,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = stringResource(R.string.QuickSend__lists_empty),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = MaterialTheme.typography.bodyLarge,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
      }
    } else {
      LazyColumn(
        contentPadding = PaddingValues(bottom = 16.dp),
        modifier = Modifier.weight(1f)
      ) {
        items(rows, key = { it.listId }) { row ->
          QuickListRow(
            row = row,
            relativeTime = if (row.date > 0L) {
              DateUtils.getBriefRelativeTimeSpanString(context, Locale.getDefault(), row.date).first
            } else {
              ""
            },
            onOpen = {
              val host = activity as? Activity ?: return@QuickListRow
              PetasosMotion.haptic(host.window.decorView)
              MainNavigator.get(host).goToConversation(
                row.recipientId,
                row.threadId,
                ThreadTable.DistributionTypes.DEFAULT,
                -1
              )
            },
            onPhoto = {
              context.startActivity(QuickListMembersActivity.intent(context, row.listId))
            },
            onEdit = { editListId = row.listId }
          )
        }
      }
    }
  }
}

@Composable
private fun QuickListStepIcon(icon: SignalIcons) {
  Box(
    modifier = Modifier
      .size(32.dp)
      .clip(CircleShape)
      .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    contentAlignment = Alignment.Center
  ) {
    Icon(
      imageVector = icon.imageVector,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(18.dp)
    )
  }
}

@Composable
private fun QuickListRow(
  row: org.thoughtcrime.securesms.database.QuickSendTable.QuickListChat,
  relativeTime: String,
  onOpen: () -> Unit,
  onPhoto: () -> Unit,
  onEdit: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    AvatarImage(
      recipientId = row.recipientId,
      modifier = Modifier
        .size(56.dp)
        .clip(CircleShape)
        .clickable(onClick = onPhoto),
      contentDescription = stringResource(R.string.QuickSend__chats_on_list)
    )
    Spacer(modifier = Modifier.width(16.dp))
    Column(
      modifier = Modifier
        .weight(1f)
        .clickable(onClick = onOpen)
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = row.name,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        if (relativeTime.isNotEmpty()) {
          Text(
            text = relativeTime,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
        TextButton(onClick = onEdit) {
          Text(stringResource(R.string.QuickSend__edit))
        }
      }
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = row.snippet.ifBlank { stringResource(R.string.QuickSend__chat_count, row.chatCount) },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@Composable
fun ChatsListWithGroupsMode(
  viewModel: GroupsVisualBrowseViewModel,
  onOpenGroup: (GroupBrowseCard) -> Unit,
  onOpenDirect: (DirectBrowseItem) -> Unit,
  onThreadLongPress: (Long, View) -> Unit,
  onFolderClick: (Long) -> Unit,
  folderCallbacks: ChatFolderAdapter.Callbacks?,
  searchOpen: Boolean = false,
  modifier: Modifier = Modifier,
  listContent: @Composable () -> Unit
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val enrichment by viewModel.enrichment.collectAsStateWithLifecycle()
  val navigatorProvider = LocalActivity.current as? MainNavigator.NavigatorProvider
  val overlay = InboxChrome.showsBrowseOverlay(state.style, state.tab, searchOpen)

  // Started in both styles so returning from Settings re-reads inbox style. The conversation
  // observer itself is attached only while the visual overlay is showing.
  LifecycleStartEffect(viewModel) {
    viewModel.onVisible()
    onStopOrDispose { viewModel.onHidden() }
  }

  // MainActivity holds the first draw until onFirstRender(). The stock list signals that when
  // it is visible; Groups/DMs cover it, so release the hold while the overlay is up.
  LaunchedEffect(overlay, navigatorProvider) {
    if (overlay) {
      navigatorProvider?.onFirstRender()
    }
  }

  // One background for all three tabs: the theme surface, which is what the stock list paints
  // (?attr/colorSurface) under All, so Groups / Direct / All read as one surface (dynamic colour included).
  // PETASOS: give every uncoloured Text/Icon in Groups / Direct the surface's content colour (the
  // host Scaffold is transparent, so nothing else provides one).
  CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
  Column(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.surface)
  ) {
    GroupsVisualBrowseChrome(
      viewModel = viewModel,
      onFolderClick = onFolderClick,
      folderCallbacks = folderCallbacks
    )

    if (overlay && state.unreadOnly) {
      InboxUnreadFilterBanner(onClear = { viewModel.clearUnreadFilter() })
    }

    Box(modifier = Modifier.weight(1f)) {
      // Keep ConversationListFragment attached for long-press menus. Size it out of layout while
      // Groups/DMs are up so the hidden All list is not measured or drawn under the overlay.
      Box(
        modifier = if (overlay) {
          Modifier.size(0.dp)
        } else {
          Modifier.fillMaxSize()
        }
      ) {
        listContent()
      }

      if (overlay) {
        AnimatedContent(
          targetState = state.tab,
          transitionSpec = { fadeIn() togetherWith fadeOut() },
          label = "inbox-tab-crossfade",
          modifier = Modifier.fillMaxSize()
        ) { tab ->
          when (tab) {
            InboxBrowseTab.GROUPS -> GroupsVisualBrowseGrid(
              state = state,
              enrichment = enrichment,
              onVisibleCards = viewModel::onVisibleCards,
              onLoadMore = viewModel::loadMore,
              onOpenGroup = onOpenGroup,
              onThreadLongPress = onThreadLongPress,
              onExpandGroup = viewModel::expandGroup,
              onCollapseGroup = viewModel::collapseGroup,
              onLoadOlderGroupMessages = viewModel::loadOlderGroupMessages,
              onDownloadGroupMedia = viewModel::downloadGroupMedia,
              onPullUnread = { viewModel.setUnreadOnly(true) },
              onClearUnread = { viewModel.clearUnreadFilter() }
            )
            InboxBrowseTab.QUICK -> QuickListsTab()
            InboxBrowseTab.DIRECT -> DirectMessagesList(
              state = state,
              onLoadMore = viewModel::loadMore,
              onOpen = onOpenDirect,
              onThreadLongPress = onThreadLongPress,
              onPullUnread = { viewModel.setUnreadOnly(true) },
              onClearUnread = { viewModel.clearUnreadFilter() }
            )
            InboxBrowseTab.ALL -> Box(modifier = Modifier.fillMaxSize())
          }
        }
      }
    }
  }
  }
}
