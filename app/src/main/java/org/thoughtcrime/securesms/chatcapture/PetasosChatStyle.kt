package org.thoughtcrime.securesms.chatcapture

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.avatar.AvatarImage
import org.thoughtcrime.securesms.database.IdentityTable
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.DateUtils
import org.signal.core.ui.util.ThemeUtil

data class CaptureChatInfo(val group: Boolean, val expires: Int, val verified: Boolean)

@Composable
fun rememberChatInfo(id: RecipientId): CaptureChatInfo = remember(id) {
  val recipient = Recipient.resolved(id)
  val record = AppDependencies.protocolStore.aci().identities().getIdentityRecord(id).orElse(null)
  CaptureChatInfo(recipient.isGroup, recipient.expiresInSeconds, record?.verifiedStatus == IdentityTable.VerifiedStatus.VERIFIED)
}

@Composable
fun chatBackground() = Color(ThemeUtil.getThemedColor(LocalContext.current, android.R.attr.colorBackground))

@Composable
fun incomingBubbleColor() = Color(ThemeUtil.getThemedColor(LocalContext.current, R.attr.conversation_item_recv_bubble_color_normal))

@Composable
fun captureTime(timestamp: Long): String = DateUtils.getOnlyTimeString(LocalContext.current, timestamp)

@Composable
private fun ChromeIcon(res: Int, size: Int = 24) {
  Icon(painterResource(res), null, Modifier.size(size.dp), tint = MaterialTheme.colorScheme.onSurface)
}

/** Message text with the time beside its last line, or underneath when it does not fit. */
@Composable
fun BubbleText(text: AnnotatedString, modifier: Modifier, footer: @Composable () -> Unit) {
  val result = remember { arrayOfNulls<TextLayoutResult>(1) }
  Layout(
    modifier = modifier,
    content = {
      Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, onTextLayout = { result[0] = it })
      Box { footer() }
    }
  ) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val end = measurables[1].measure(loose)
    val body = measurables[0].measure(loose)
    val last = result[0]?.let { it.getLineRight(it.lineCount - 1).toInt() } ?: body.width
    val beside = last + 8.dp.roundToPx() + end.width
    val inline = beside <= constraints.maxWidth
    val width = maxOf(body.width, if (inline) beside else end.width, constraints.minWidth)
    val height = if (inline) maxOf(body.height, end.height) else body.height + end.height
    layout(width, height) {
      body.place(0, 0)
      end.place(width - end.width, height - end.height)
    }
  }
}

@Composable
fun ChatReplayHeader(capture: ChatCapture) {
  val info = rememberChatInfo(capture.recipientId)
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  Row(
    Modifier.fillMaxWidth().background(chatBackground()).height(64.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    ChromeIcon(org.signal.core.ui.R.drawable.symbol_arrow_start_24)
    Spacer(Modifier.width(18.dp))
    AvatarImage(recipientId = capture.recipientId, modifier = Modifier.size(34.dp))
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
      Text(capture.chatTitle, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (info.expires > 0) {
          val s = info.expires
          val label = when {
            s % 604800 == 0 -> "${s / 604800}w"
            s % 86400 == 0 -> "${s / 86400}d"
            s % 3600 == 0 -> "${s / 3600}h"
            s % 60 == 0 -> "${s / 60}m"
            else -> "${s}s"
          }
          Icon(painterResource(R.drawable.symbol_timer_24), null, Modifier.size(13.dp), tint = muted)
          Text(label, style = MaterialTheme.typography.labelMedium, color = muted)
          Spacer(Modifier.width(6.dp))
        }
        if (info.verified) {
          Icon(painterResource(R.drawable.symbol_safety_number_24), null, Modifier.size(13.dp), tint = muted)
          Text("Verified", style = MaterialTheme.typography.labelMedium, color = muted)
        }
      }
    }
    ChromeIcon(R.drawable.ic_chat_capture_24)
    Spacer(Modifier.width(22.dp))
    ChromeIcon(if (info.group) R.drawable.ic_video_call_24 else org.signal.core.ui.R.drawable.symbol_phone_24)
    Spacer(Modifier.width(18.dp))
    ChromeIcon(R.drawable.ic_more_vert_24)
  }
}

@Composable
fun CaptureComposer() {
  Row(
    Modifier.fillMaxWidth().background(chatBackground()).padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Row(
      Modifier.weight(1f).height(40.dp).background(incomingBubbleColor(), CircleShape).padding(horizontal = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      ChromeIcon(R.drawable.ic_emoji_smiley_24)
      Spacer(Modifier.width(12.dp))
      Text("Message", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
      ChromeIcon(R.drawable.ic_camera_24)
      Spacer(Modifier.width(16.dp))
      ChromeIcon(org.signal.core.ui.R.drawable.symbol_mic_24)
    }
    Spacer(Modifier.width(10.dp))
    Box(Modifier.size(40.dp).background(Color(0xFF315FF4), CircleShape), contentAlignment = Alignment.Center) {
      Icon(painterResource(org.signal.core.ui.R.drawable.symbol_plus_24), null, tint = Color.White)
    }
  }
}

/** Places reactions as the chat does: lower left of your own bubbles, lower right of other people's. */
@Composable
fun BubbleWithReactions(outgoing: Boolean, reactions: List<Pair<String, String>>, bubble: @Composable () -> Unit) {
  Layout(
    content = {
      Box { bubble() }
      Box { if (reactions.isNotEmpty()) MessageReactions(reactions, 0.dp) }
    }
  ) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val body = measurables[0].measure(loose)
    val pills = measurables[1].measure(loose)
    val inset = 5.dp.roundToPx()
    val width = if (pills.width == 0) body.width else maxOf(body.width, pills.width + inset)
    val bodyX = if (outgoing) width - body.width else 0
    val fits = pills.width + inset <= body.width
    val pillsX = when {
      outgoing && fits -> bodyX + inset
      outgoing -> width - pills.width - inset
      fits -> body.width - pills.width - inset
      else -> inset
    }
    val pillsY = (body.height - 6.dp.roundToPx()).coerceAtLeast(0)
    val height = if (pills.height == 0) body.height else maxOf(body.height, pillsY + pills.height)
    layout(width, height) {
      body.place(bodyX, 0)
      if (pills.height > 0) pills.place(pillsX.coerceAtLeast(0), pillsY)
    }
  }
}
