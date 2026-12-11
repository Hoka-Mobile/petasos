/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.search

import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.groupsvisual.InboxBrowseTab
import org.thoughtcrime.securesms.groupsvisual.InboxStyle

/**
 * Rules for inbox search. Message text still goes through the encrypted full-text index.
 * This only decides which threads are in scope, the 24-hour window, and @author parsing.
 */
object InboxSearch {
  const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L
  const val SUGGESTION_LIMIT: Int = 4

  enum class Surface {
    DIRECT,
    GROUPS,
    ALL
  }

  data class Person(
    val recipientId: Long,
    val displayName: String,
    val username: String?,
    val recency: Int
  )

  data class Suggestion(
    val recipientId: Long,
    val label: String,
    val detail: String?
  )

  data class Parsed(
    val authorToken: String?,
    val messageText: String,
    val suggesting: Boolean,
    val fromChoice: Boolean
  ) {
    val authorQuery: Boolean
      get() = authorToken != null
  }

  class Plan(
    val threadKind: SearchFilter.ThreadKind,
    val includeChats: Boolean,
    val includeGroupsWithMembers: Boolean,
    val includeContactsWithoutThreads: Boolean,
    val includeMessages: Boolean,
    val parsed: Parsed,
    private val limitToDay: Boolean,
    private val dayStart: Long?
  ) {
    fun toFilter(chosenRecipientId: Long?, sheet: SearchFilter): SearchFilter {
      val chosen = if (parsed.fromChoice) chosenRecipientId else null
      val start = if (limitToDay) dayStart else sheet.startDate
      return SearchFilter(
        startDate = start,
        endDate = sheet.endDate,
        author = when {
          chosen != null -> RecipientId.from(chosen)
          parsed.authorToken == null -> sheet.author
          else -> null
        },
        authorName = if (chosen == null) parsed.authorToken?.takeIf { it.isNotEmpty() } else null,
        messageQuery = if (parsed.authorQuery) parsed.messageText else null,
        threadKind = threadKind
      )
    }
  }

  @JvmStatic
  fun surface(style: InboxStyle, tab: InboxBrowseTab): Surface {
    if (style != InboxStyle.VISUAL) {
      return Surface.ALL
    }
    return when (tab) {
      InboxBrowseTab.DIRECT -> Surface.DIRECT
      InboxBrowseTab.GROUPS -> Surface.GROUPS
      InboxBrowseTab.ALL -> Surface.ALL
    }
  }

  @JvmStatic
  fun keepsChosenMention(query: String, label: String): Boolean {
    val trimmed = query.trimStart()
    val prefix = "@$label"
    if (!trimmed.startsWith(prefix)) {
      return false
    }
    return trimmed.length == prefix.length || trimmed[prefix.length].isWhitespace()
  }

  @JvmStatic
  fun suggesting(raw: String, surface: Surface, chosenLabel: String?): Boolean {
    if (surface != Surface.GROUPS) {
      return false
    }
    return parse(raw, chosenLabel).suggesting
  }

  @JvmStatic
  fun mentionPrefix(raw: String): String {
    return parse(raw, null).authorToken.orEmpty()
  }

  @JvmStatic
  fun plan(raw: String, surface: Surface, limitToDay: Boolean, now: Long, chosenLabel: String?): Plan {
    val parsed = if (surface == Surface.GROUPS) parse(raw, chosenLabel) else Parsed(null, raw.trim(), suggesting = false, fromChoice = false)
    val dayStart = if (limitToDay) now - DAY_MILLIS else null
    val text = raw.trim()
    return when (surface) {
      Surface.DIRECT -> Plan(
        threadKind = SearchFilter.ThreadKind.DIRECT,
        includeChats = true,
        includeGroupsWithMembers = false,
        includeContactsWithoutThreads = true,
        includeMessages = text.isNotEmpty(),
        parsed = parsed,
        limitToDay = limitToDay,
        dayStart = dayStart
      )
      Surface.GROUPS -> Plan(
        threadKind = SearchFilter.ThreadKind.GROUP,
        includeChats = !parsed.authorQuery,
        includeGroupsWithMembers = false,
        includeContactsWithoutThreads = false,
        includeMessages = if (parsed.authorQuery) !parsed.authorToken.isNullOrEmpty() else text.isNotEmpty(),
        parsed = parsed,
        limitToDay = limitToDay,
        dayStart = dayStart
      )
      Surface.ALL -> Plan(
        threadKind = SearchFilter.ThreadKind.ANY,
        includeChats = true,
        includeGroupsWithMembers = true,
        includeContactsWithoutThreads = true,
        includeMessages = text.isNotEmpty(),
        parsed = parsed,
        limitToDay = limitToDay,
        dayStart = dayStart
      )
    }
  }

  fun parse(raw: String, chosenLabel: String?): Parsed {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("@")) {
      return Parsed(authorToken = null, messageText = trimmed, suggesting = false, fromChoice = false)
    }
    if (!chosenLabel.isNullOrEmpty() && keepsChosenMention(trimmed, chosenLabel)) {
      val rest = trimmed.removePrefix("@$chosenLabel").trim()
      return Parsed(authorToken = chosenLabel, messageText = rest, suggesting = false, fromChoice = true)
    }
    val body = trimmed.removePrefix("@")
    val space = body.indexOf(' ')
    if (space < 0) {
      return Parsed(authorToken = body, messageText = "", suggesting = true, fromChoice = false)
    }
    return Parsed(
      authorToken = body.substring(0, space),
      messageText = body.substring(space + 1).trim(),
      suggesting = false,
      fromChoice = false
    )
  }

  fun suggestions(people: List<Person>, prefix: String, limit: Int = SUGGESTION_LIMIT): List<Suggestion> {
    val needle = prefix.trim().removePrefix("@")
    val ranked = people.distinctBy { it.recipientId }.sortedBy { it.recency }
    val matched = if (needle.isEmpty()) {
      ranked
    } else {
      ranked.filter { person ->
        person.displayName.startsWith(needle, ignoreCase = true) ||
          person.username?.startsWith(needle, ignoreCase = true) == true
      }
    }
    return matched.take(limit).map { person ->
      val handle = person.username?.trim().orEmpty()
      val label = handle.ifEmpty { person.displayName.trim() }
      val detail = person.displayName.trim().takeIf { it.isNotEmpty() && !it.equals(label, ignoreCase = true) }
      Suggestion(person.recipientId, label, detail)
    }
  }
}
