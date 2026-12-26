/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.chatcapture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.theme.LocalExtendedColors
import org.signal.core.ui.compose.theme.NameColors
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.avatar.AvatarImage
import org.thoughtcrime.securesms.recipients.rememberRecipientField
import org.thoughtcrime.securesms.util.EncryptedStreamUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import org.signal.core.ui.R as CoreUiR

@Composable
fun ChatCaptureScreen(
  viewModel: ChatCaptureViewModel,
  onNavigateBack: () -> Unit,
  onShare: (ChatCapture, ChatCaptureRules.ShareFormat) -> Unit
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val open = state.open
  var pendingShare by remember { mutableStateOf(false) }

  if (open == null) {
    CaptureList(
      state = state,
      onNavigateBack = onNavigateBack,
      onQueryChanged = viewModel::setQuery,
      onOpen = viewModel::open,
      onDelete = viewModel::requestDelete
    )
  } else {
    BackHandler {
      pendingShare = false
      viewModel.close()
    }
    CaptureReplay(
      capture = open,
      onClose = {
        pendingShare = false
        viewModel.close()
      },
      onShare = { pendingShare = true },
      onDelete = { viewModel.requestDelete(open.id) }
    )
  }

  val pending = state.pendingDeleteId
  if (pending != null) {
    AlertDialog(
      onDismissRequest = viewModel::cancelDelete,
      title = { Text(stringResource(R.string.ChatCapture__delete_question)) },
      text = { Text(stringResource(R.string.ChatCapture__delete_body)) },
      confirmButton = {
        TextButton(onClick = viewModel::confirmDelete) {
          Text(stringResource(R.string.ChatCapture__delete), color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = viewModel::cancelDelete) {
          Text(stringResource(R.string.PetasosNotes__cancel))
        }
      }
    )
  }

  if (pendingShare && open != null) {
    AlertDialog(
      onDismissRequest = { pendingShare = false },
      title = { Text(stringResource(R.string.ChatCapture__share_as)) },
      text = { Text(stringResource(R.string.ChatCapture__share_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            pendingShare = false
            onShare(open, ChatCaptureRules.ShareFormat.PNG)
          }
        ) {
          Text(stringResource(R.string.ChatCapture__share_png))
        }
      },
      dismissButton = {
        Row {
          TextButton(
            onClick = {
              pendingShare = false
              onShare(open, ChatCaptureRules.ShareFormat.JPEG)
            }
          ) {
            Text(stringResource(R.string.ChatCapture__share_jpeg))
          }
          TextButton(onClick = { pendingShare = false }) {
            Text(stringResource(R.string.PetasosNotes__cancel))
          }
        }
      }
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaptureList(
  state: ChatCaptureViewModel.State,
  onNavigateBack: () -> Unit,
  onQueryChanged: (String) -> Unit,
  onOpen: (Long) -> Unit,
  onDelete: (Long) -> Unit
) {
  val visible = state.visibleItems()
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.ChatCapture__saved_chats)) },
        navigationIcon = {
          IconButton(onClick = onNavigateBack) {
            Icon(
              imageVector = SignalIcons.ArrowStart.imageVector,
              contentDescription = stringResource(CoreUiR.string.DefaultTopAppBar__navigate_up_content_description)
            )
          }
        }
      )
    }
  ) { padding ->
    when {
      state.loading -> Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
      }

      state.items.isEmpty() -> Column(
        modifier = Modifier
          .padding(padding)
          .fillMaxSize()
          .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
      ) {
        Text(stringResource(R.string.ChatCapture__empty), style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          stringResource(R.string.ChatCapture__empty_body),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }

      else -> Column(
        modifier = Modifier
          .padding(padding)
          .fillMaxSize()
      ) {
        OutlinedTextField(
          value = state.query,
          onValueChange = onQueryChanged,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
          singleLine = true,
          shape = RoundedCornerShape(28.dp),
          placeholder = { Text(stringResource(R.string.ChatCapture__search)) },
          leadingIcon = { Icon(imageVector = SignalIcons.Search.imageVector, contentDescription = null) },
          trailingIcon = {
            if (state.query.isNotEmpty()) {
              IconButton(onClick = { onQueryChanged("") }) {
                Icon(
                  imageVector = SignalIcons.X.imageVector,
                  contentDescription = stringResource(R.string.ChatCapture__clear_search)
                )
              }
            }
          },
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
        )
        if (visible.isEmpty()) {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
              text = stringResource(R.string.ChatCapture__no_matches),
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            items(visible, key = { it.id }) { item ->
              CaptureCard(item = item, onClick = { onOpen(item.id) }, onDelete = { onDelete(item.id) })
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaptureCard(
  item: ChatCaptureListItem,
  onClick: () -> Unit,
  onDelete: () -> Unit
) {
  ElevatedCard(onClick = onClick, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
    Column(modifier = Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        AvatarImage(recipientId = item.recipientId, modifier = Modifier.size(44.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = item.chatTitle,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = stringResource(R.string.ChatCapture__messages, item.messageCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
        IconButton(onClick = onDelete) {
          Icon(
            imageVector = SignalIcons.Trash.imageVector,
            contentDescription = stringResource(R.string.ChatCapture__delete)
          )
        }
      }
      if (item.tags.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          item.tags.forEach { tag ->
            Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(50)) {
              Text(
                text = tag,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
              )
            }
          }
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = DateUtils.getRelativeTimeSpanString(item.createdAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaptureReplay(
  capture: ChatCapture,
  onClose: () -> Unit,
  onShare: () -> Unit,
  onDelete: () -> Unit
) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          ConversationHeader(capture)
        },
        navigationIcon = {
          IconButton(onClick = onClose) {
            Icon(
              imageVector = SignalIcons.ArrowStart.imageVector,
              contentDescription = stringResource(CoreUiR.string.DefaultTopAppBar__navigate_up_content_description)
            )
          }
        },
        actions = {
          IconButton(onClick = onShare) {
            Icon(
              imageVector = SignalIcons.Share.imageVector,
              contentDescription = stringResource(R.string.ChatCapture__share)
            )
          }
          IconButton(onClick = onDelete) {
            Icon(
              imageVector = SignalIcons.Trash.imageVector,
              contentDescription = stringResource(R.string.ChatCapture__delete)
            )
          }
        }
      )
    }
  ) { padding ->
    val isGroup by rememberRecipientField(capture.recipientId) { isGroup }
    val senderKeys = remember(capture.messages) {
      ChatCaptureRules.incomingSenderKeys(
        capture.messages.filter { !it.isUpdate }.map { it.senderId.toLong() to it.isOutgoing }
      )
    }
    LazyColumn(
      modifier = Modifier
        .padding(padding)
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.surface),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      itemsIndexed(capture.messages, key = { _, message -> message.id }) { index, message ->
        val previous = capture.messages.getOrNull(index - 1)
        Column(modifier = Modifier.fillMaxWidth()) {
          if (previous == null || !ChatCaptureRules.isSameLocalDay(previous.sentTimestamp, message.sentTimestamp)) {
            DateHeader(message.sentTimestamp)
          }
          if (message.isUpdate) {
            ReplayUpdate(message)
          } else {
            ReplayBubble(
              message = message,
              showTime = showsCaptureTime(capture.messages, index),
              showSenderName = isGroup && !message.isOutgoing,
              senderNameColor = groupSenderNameColor(message.senderId, senderKeys)
            )
          }
        }
      }
    }
  }
}

@Composable
internal fun ChatCaptureShareDocument(capture: ChatCapture, preloadedImages: Map<String, CaptureImageBitmap?>) {
  val isGroup by rememberRecipientField(capture.recipientId) { isGroup }
  val senderKeys = remember(capture.messages) {
    ChatCaptureRules.incomingSenderKeys(
      capture.messages.filter { !it.isUpdate }.map { it.senderId.toLong() to it.isOutgoing }
    )
  }
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .background(MaterialTheme.colorScheme.background)
  ) {
    ShareScreenshotToolbar(capture = capture, isGroup = isGroup)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .background(LocalExtendedColors.current.colorSurface1)
        .padding(horizontal = 12.dp, vertical = 16.dp)
    ) {
      capture.messages.forEachIndexed { index, message ->
        val previous = capture.messages.getOrNull(index - 1)
        if (previous == null || !ChatCaptureRules.isSameLocalDay(previous.sentTimestamp, message.sentTimestamp)) {
          DateHeader(message.sentTimestamp)
        }
        if (message.isUpdate) {
          ReplayUpdate(message)
        } else {
          ReplayBubble(
            message = message,
            preloadedImages = preloadedImages,
            showTime = showsCaptureTime(capture.messages, index),
            showSenderName = isGroup && !message.isOutgoing,
            senderNameColor = groupSenderNameColor(message.senderId, senderKeys)
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
      }
    }
  }
}

@Composable
private fun ShareScreenshotToolbar(capture: ChatCapture, isGroup: Boolean) {
  val subtitle = if (isGroup) {
    capture.tags.filter { it.isNotBlank() && it != ChatCaptureRules.YOU }.joinToString(", ")
  } else {
    ""
  }
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
      .fillMaxWidth()
      .background(MaterialTheme.colorScheme.surface)
      .height(56.dp)
      .padding(start = 4.dp, end = 8.dp)
  ) {
    Icon(
      imageVector = SignalIcons.ArrowStart.imageVector,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier
        .padding(8.dp)
        .size(24.dp)
    )
    AvatarImage(recipientId = capture.recipientId, modifier = Modifier.size(36.dp))
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = capture.chatTitle,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      if (subtitle.isNotBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
    ShareChromeIcon(SignalIcons.Video)
    if (!isGroup) {
      ShareChromeIcon(SignalIcons.Phone)
    }
    ShareChromeIcon(SignalIcons.MoreVertical)
  }
}

@Composable
private fun ShareChromeIcon(icon: SignalIcons) {
  Icon(
    imageVector = icon.imageVector,
    contentDescription = null,
    tint = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier
      .padding(6.dp)
      .size(22.dp)
  )
}

@Composable
private fun groupSenderNameColor(senderId: RecipientId, orderedKeys: List<Long>): Color {
  val index = ChatCaptureRules.nameColorIndex(senderId.toLong(), orderedKeys)
  return NameColors.all[index % NameColors.all.size].resolve()
}

@Composable
internal fun ConversationHeader(capture: ChatCapture) {
  val isGroup by rememberRecipientField(capture.recipientId) { isGroup }
  val subtitle = if (isGroup) {
    capture.tags.filter { it.isNotBlank() && it != ChatCaptureRules.YOU }.joinToString(", ")
  } else {
    ""
  }
  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
    AvatarImage(recipientId = capture.recipientId, modifier = Modifier.size(40.dp))
    Spacer(modifier = Modifier.width(10.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = capture.chatTitle,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      if (subtitle.isNotBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}

@Composable
internal fun DateHeader(timestamp: Long) {
  val context = LocalContext.current
  val label = DateUtils.formatDateTime(
    context,
    timestamp,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_MONTH
  )
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 8.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}

@Composable
internal fun ReplayUpdate(message: ChatCaptureMessage) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 24.dp, vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    if (message.body.isNotBlank()) {
      Text(
        text = message.body,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
      )
    }
    Text(
      text = ChatCaptureRules.formatTime24(message.sentTimestamp),
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}

@Composable
internal fun ReplayBubble(
  message: ChatCaptureMessage,
  preloadedImages: Map<String, CaptureImageBitmap?>? = null,
  showTime: Boolean = true,
  showSenderName: Boolean = !message.isOutgoing,
  senderNameColor: Color = MaterialTheme.colorScheme.primary
) {
  val align = if (message.isOutgoing) Alignment.End else Alignment.Start
  Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = align) {
    Row(
      verticalAlignment = Alignment.Bottom,
      horizontalArrangement = if (message.isOutgoing) Arrangement.End else Arrangement.Start,
      modifier = Modifier.fillMaxWidth()
    ) {
      if (!message.isOutgoing) {
        AvatarImage(recipientId = message.senderId, modifier = Modifier.size(28.dp))
        Spacer(modifier = Modifier.width(8.dp))
      }
      Surface(
        color = if (message.isOutgoing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(
          topStart = 16.dp,
          topEnd = 16.dp,
          bottomStart = if (message.isOutgoing) 16.dp else 4.dp,
          bottomEnd = if (message.isOutgoing) 4.dp else 16.dp
        ),
        modifier = Modifier.widthIn(max = 320.dp)
      ) {
        Column(modifier = Modifier.padding(10.dp)) {
          if (showSenderName && message.senderName.isNotBlank()) {
            Text(
              text = message.senderName,
              style = MaterialTheme.typography.labelSmall,
              color = senderNameColor
            )
            Spacer(modifier = Modifier.height(2.dp))
          }
          message.images.forEach { image ->
            val decoded = if (preloadedImages?.containsKey(image.filePath) == true) {
              preloadedImages[image.filePath]
            } else {
              rememberCaptureImage(image.filePath)
            }
            val ratio = decoded?.aspectRatio ?: 1f
            val imageModifier = Modifier
              .fillMaxWidth()
              .aspectRatio(ratio)
              .clip(RoundedCornerShape(12.dp))
              .padding(bottom = 6.dp)
            if (decoded != null) {
              Image(
                bitmap = decoded.bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = imageModifier
              )
            }
          }
          if (message.body.isNotBlank()) {
            Text(
              text = message.body,
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurface
            )
          }
          if (showTime) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
              modifier = Modifier.align(Alignment.End),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Text(
                text = ChatCaptureRules.formatTime24(message.sentTimestamp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              if (message.isOutgoing) {
                ReceiptMark(message.receipt)
              }
            }
          }
        }
      }
    }
    if (message.reactions.isNotEmpty()) {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = message.reactions.joinToString(" ") { "${it.emoji} ${it.authorName}" },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}

private fun showsCaptureTime(messages: List<ChatCaptureMessage>, index: Int): Boolean {
  val message = messages[index]
  val next = messages.getOrNull(index + 1)
  return ChatCaptureRules.showsMessageTime(
    currentTimestamp = message.sentTimestamp,
    nextTimestamp = next?.sentTimestamp,
    sameSenderAsNext = next != null && next.senderId == message.senderId,
    nextIsUpdate = next?.isUpdate == true,
    hasReactions = message.reactions.isNotEmpty(),
    force = message.forceTime
  )
}

@Composable
private fun ReceiptMark(receipt: ChatCaptureReceipt) {
  val icon = if (receipt == ChatCaptureReceipt.READ) {
    R.drawable.symbol_messagestatus_read_24
  } else {
    R.drawable.symbol_messagestatus_delivered_24
  }
  Icon(
    painter = painterResource(icon),
    contentDescription = null,
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.size(16.dp)
  )
}

internal data class CaptureImageBitmap(
  val bitmap: Bitmap,
  val aspectRatio: Float
)

private const val CHAT_CAPTURE_SCREEN_TAG = "ChatCaptureScreen"

@Composable
private fun rememberCaptureImage(path: String): CaptureImageBitmap? {
  val context = LocalContext.current
  val image by produceState<CaptureImageBitmap?>(initialValue = null, key1 = path) {
    value = withContext(Dispatchers.IO) {
      try {
        decodeCaptureImage(context, path)
      } catch (e: IOException) {
        Log.w(CHAT_CAPTURE_SCREEN_TAG, "Could not decrypt capture image", e)
        null
      }
    }
  }
  return image
}

internal fun decodeCaptureImage(context: Context, path: String): CaptureImageBitmap? {
  val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  EncryptedStreamUtils.getInputStream(context, File(path)).use { BitmapFactory.decodeStream(it, null, options) }
  if (options.outWidth <= 0 || options.outHeight <= 0) {
    return null
  }

  var sampleSize = 1
  while (maxOf(options.outWidth / sampleSize, options.outHeight / sampleSize) > 1024) {
    sampleSize *= 2
  }
  val bitmap = EncryptedStreamUtils.getInputStream(context, File(path)).use { input ->
    BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inSampleSize = sampleSize })
  } ?: return null
  return CaptureImageBitmap(bitmap, options.outWidth.toFloat() / options.outHeight)
}
