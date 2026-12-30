package org.thoughtcrime.securesms.chatcapture

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.MentionUtil
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.recipients.Recipient

private const val START = '\uE000'
private const val END = '\uE001'

object MentionMarks {
  fun mark(updated: MentionUtil.UpdatedBodyAndMentions): String {
    val out = StringBuilder(updated.body?.toString().orEmpty())
    updated.mentions.sortedByDescending { it.start }.forEach {
      out.insert(it.start + it.length, END)
      out.insert(it.start, START)
    }
    return out.toString()
  }

  fun annotate(text: String): AnnotatedString = buildAnnotatedString {
    var from = -1
    text.forEach { c ->
      when (c) {
        START -> from = length
        END -> if (from >= 0) {
          addStyle(SpanStyle(background = Color.Gray.copy(alpha = 0.4f)), from, length)
          from = -1
        }
        else -> append(c)
      }
    }
  }
}

fun deletedText(context: Context, record: MessageRecord): String {
  val by = record.deletedBy ?: return ""
  val name = Recipient.resolved(by).getDisplayName(context)
  return when {
    by == Recipient.self().id -> context.getString(R.string.ConversationItem_you_deleted_this_message)
    by == record.fromRecipient.id -> context.getString(R.string.ConversationItem_s_deleted_this_message, name)
    else -> context.getString(R.string.ConversationItem_admin_s_deleted_this_message, name)
  }
}

@Composable
fun OutgoingTheme(color: Color?, content: @Composable () -> Unit) {
  if (color == null) {
    content()
  } else {
    MaterialTheme(
      colorScheme = MaterialTheme.colorScheme.copy(
        onSurface = Color.White,
        onSurfaceVariant = Color.White.copy(alpha = 0.75f),
        primary = Color.White,
        surfaceContainerHighest = Color.Black.copy(alpha = 0.2f)
      ),
      content = content
    )
  }
}
