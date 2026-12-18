/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import android.content.Context
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.MessageTypes
import org.thoughtcrime.securesms.database.NoSuchMessageException
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.ThreadBodyUtil
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.database.model.ThreadWithRecipient

/**
 * Group cards should not label a membership or safety-number update as a media message.
 */
object GroupCardPreview {

  fun text(context: Context, thread: ThreadWithRecipient): String {
    val stored = thread.body.orEmpty()
    if (!thread.recipient.isGroup || !isStatus(thread.type)) {
      return stored
    }
    val latest = try {
      SignalDatabase.messages.getConversationSnippet(thread.threadId)
    } catch (_: NoSuchMessageException) {
      null
    }
    val described = latest?.let { plain(context, it) }
    if (described != null) {
      return described
    }
    val previous = SignalDatabase.messages.latestNonStatusPreview(thread.threadId) ?: return ""
    return ThreadBodyUtil.getFormattedBodyFor(context, previous).body.toString()
  }

  fun plain(context: Context, record: MessageRecord): String? {
    if (!isStatus(record.type)) return null
    val text = try {
      record.getDisplayBody(context).toString().replace('\n', ' ').trim()
    } catch (_: RuntimeException) {
      return null
    }
    if (text.isEmpty() || text == context.getString(R.string.ThreadRecord_media_message)) {
      return null
    }
    return text
  }

  fun isStatus(type: Long): Boolean {
    return MessageTypes.isGroupUpdate(type) ||
      MessageTypes.isGroupQuit(type) ||
      MessageTypes.isIdentityUpdate(type) ||
      MessageTypes.isIdentityVerified(type) ||
      MessageTypes.isIdentityDefault(type)
  }
}
