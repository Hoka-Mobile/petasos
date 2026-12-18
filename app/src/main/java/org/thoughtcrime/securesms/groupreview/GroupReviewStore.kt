/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupreview

import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.NoSuchMessageException
import org.thoughtcrime.securesms.database.SignalDatabase
import org.signal.core.models.ServiceId.ACI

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
      val ranges = record.messageRanges?.ranges.orEmpty().filter { !it.petasosReviewAci.isNullOrBlank() }
      if (ranges.size != 1) return
      val aci = ranges[0].petasosReviewAci ?: return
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
}
