/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.search

import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.ThreadWithRecipient
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Recent people the user can message, ranked for the @ dropdown. Reads the encrypted store only.
 */
object InboxMentionLoader {
  private val TAG = Log.tag(InboxMentionLoader::class.java)

  fun load(prefix: String): List<InboxSearch.Suggestion> = load(prefix, groupsOnly = false)

  fun loadGroups(prefix: String): List<InboxSearch.Suggestion> = load(prefix, groupsOnly = true)

  private fun load(prefix: String, groupsOnly: Boolean): List<InboxSearch.Suggestion> {
    return try {
      val context = AppDependencies.application
      val people = ArrayList<InboxSearch.Person>()
      SignalDatabase.threads.getRecentConversationList(
        40,
        false,
        !groupsOnly,
        groupsOnly,
        true,
        true,
        true
      ).use { cursor ->
        val reader = SignalDatabase.threads.readerFor(cursor)
        var rank = 0
        var record: ThreadWithRecipient? = reader.getNext()
        while (record != null && people.size < 40) {
          val recipient = record.recipient
          val include = if (groupsOnly) recipient.isGroup else !recipient.isGroup && !recipient.isSelf
          if (include) {
            people += person(recipient, context, rank)
            rank += 1
          }
          record = reader.getNext()
        }
      }

      if (!groupsOnly && prefix.isNotEmpty()) {
        var extraRank = 1_000
        for (recipient in SignalDatabase.recipients.queryRecipientsForMentions(prefix)) {
          if (recipient.isGroup || recipient.isSelf || people.any { it.recipientId == recipient.id.toLong() }) {
            continue
          }
          people += person(recipient, context, extraRank)
          extraRank += 1
        }
      }

      InboxSearch.suggestions(people, prefix)
    } catch (e: Exception) {
      Log.w(TAG, "Could not load mention suggestions", e)
      emptyList()
    }
  }

  private fun person(recipient: Recipient, context: android.content.Context, recency: Int): InboxSearch.Person {
    return InboxSearch.Person(
      recipientId = recipient.id.toLong(),
      displayName = recipient.getDisplayName(context),
      username = recipient.username.orElse(null),
      recency = recency
    )
  }
}
