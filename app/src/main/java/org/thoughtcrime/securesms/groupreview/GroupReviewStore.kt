/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupreview

import org.signal.core.models.ServiceId.ACI
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.NoSuchMessageException
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Stores a review after the message row exists. Safe to call more than once.
 */
object GroupReviewStore {

  private val TAG = Log.tag(GroupReviewStore::class.java)

  fun remember(messageId: Long) {
    try {
      val record = SignalDatabase.messages.getMessageRecord(messageId)
      val group = SignalDatabase.threads.getRecipientForThreadId(record.threadId) ?: return
      if (!group.isGroup) return
      val body = record.body ?: return
      val polarity = GroupReviewRules.polarity(body) ?: return
      val aci = targetAci(record) ?: return
      if (ACI.parseOrNull(aci) == null) return
      SignalDatabase.groupReviews.insert(
        messageId = record.id,
        senderId = record.fromRecipient.id.toLong(),
        targetAci = aci,
        polarity = polarity,
        body = body,
        groupRecipientId = group.id.toLong(),
        sentAt = record.dateSent
      )
    } catch (_: NoSuchMessageException) {
      Unit
    } catch (e: Exception) {
      Log.w(TAG, "Could not store a group review", e)
    }
  }

  /**
   * Petasos tags one person with its own body range. Signal and Molly use a normal
   * group @mention instead. Exactly one of either is a review. The body is left as typed.
   */
  private fun targetAci(record: MessageRecord): String? {
    val tagged = record.messageRanges?.ranges.orEmpty().mapNotNull { it.petasosReviewAci }.filter { it.isNotBlank() }
    if (tagged.size == 1) return tagged[0]
    if (tagged.isNotEmpty()) return null
    val mentions = SignalDatabase.mentions.getMentionsForMessage(record.id)
    if (mentions.size != 1) return null
    val recipient = Recipient.resolved(mentions[0].recipientId)
    if (!recipient.aci.isPresent) return null
    return recipient.requireAci().toString()
  }
}
