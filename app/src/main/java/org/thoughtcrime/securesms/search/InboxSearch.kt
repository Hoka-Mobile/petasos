/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.search

import org.thoughtcrime.securesms.groupsvisual.InboxBrowseTab
import org.thoughtcrime.securesms.groupsvisual.InboxStyle

/**
 * Inbox search rules. Message text still goes through the encrypted full-text index.
 *
 * Words that start with @ or # are selectors. Every other word, in the order written, is the
 * keyword. Several # groups are OR. Several @ people are OR. Groups, people, and the keyword
 * are AND. A leading @ does not drop later groups: messages must be in one of those groups.
 */
object InboxSearch {
  const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L
  const val SUGGESTION_LIMIT: Int = 4

  /** Keeps a multi-word name inside one selector token. It displays as a normal space. */
  private const val NAME_SPACE: Char = '\u00A0'

  enum class Surface {
    DIRECT,
    GROUPS,
    ALL
  }

  enum class Suggest {
    PERSON,
    GROUP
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
    val groups: List<String>,
    val authors: List<String>,
    val keyword: String,
    val suggest: Suggest?,
    val suggestPrefix: String
  ) {
    val hasSelectors: Boolean
      get() = groups.isNotEmpty() || authors.isNotEmpty() || suggest != null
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
      val start = if (limitToDay) dayStart else null
      return SearchFilter(
        startDate = start,
        endDate = sheet.endDate,
        author = null,
        authorName = null,
        messageQuery = if (parsed.hasSelectors) parsed.keyword else null,
        threadKind = threadKind,
        authorNames = parsed.authors,
        groupNames = parsed.groups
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
      InboxBrowseTab.QUICK -> Surface.ALL
      InboxBrowseTab.ALL -> Surface.ALL
    }
  }

  @JvmStatic
  fun parse(raw: String): Parsed {
    val endsWithSpace = raw.endsWith(" ")
    val tokens = raw.split(' ').filter { it.isNotEmpty() }
    val groups = ArrayList<String>()
    val authors = ArrayList<String>()
    val words = ArrayList<String>()
    for (token in tokens) {
      when {
        token.startsWith("#") && token.length > 1 -> groups += displayName(token.drop(1))
        token.startsWith("@") && token.length > 1 -> authors += displayName(token.drop(1))
        token == "#" || token == "@" -> Unit
        else -> words += displayName(token)
      }
    }
    val last = tokens.lastOrNull()
    val suggest = if (!endsWithSpace && last != null && (last.startsWith("@") || last.startsWith("#"))) {
      if (last.startsWith("#")) Suggest.GROUP else Suggest.PERSON
    } else {
      null
    }
    val prefix = if (suggest != null && last != null) displayName(last.drop(1)) else ""
    return Parsed(groups, authors, words.joinToString(" "), suggest, prefix)
  }

  @JvmStatic
  fun applySuggestion(raw: String, marker: Char, label: String): String {
    val token = marker + label.trim().replace(' ', NAME_SPACE)
    val trimmedEnd = raw.trimEnd()
    val lastSpace = trimmedEnd.lastIndexOf(' ')
    val head = if (lastSpace >= 0) trimmedEnd.substring(0, lastSpace + 1) else ""
    val last = if (lastSpace >= 0) trimmedEnd.substring(lastSpace + 1) else trimmedEnd
    val replaced = if (last.startsWith(marker.toString())) head + token else trimmedEnd + " " + token
    return replaced.trimStart() + " "
  }

  @JvmStatic
  @Suppress("UNUSED_PARAMETER")
  fun plan(raw: String, surface: Surface, limitToDay: Boolean, now: Long, chosenLabel: String?): Plan {
    val parsed = parse(raw)
    val dayStart = if (limitToDay) now - DAY_MILLIS else null
    val text = raw.trim()
    val threadKind = when {
      parsed.groups.isNotEmpty() -> SearchFilter.ThreadKind.ANY
      surface == Surface.DIRECT -> SearchFilter.ThreadKind.DIRECT
      surface == Surface.GROUPS -> SearchFilter.ThreadKind.GROUP
      else -> SearchFilter.ThreadKind.ANY
    }
    val selectors = parsed.hasSelectors
    return Plan(
      threadKind = threadKind,
      includeChats = !selectors,
      includeGroupsWithMembers = !selectors && surface == Surface.ALL,
      includeContactsWithoutThreads = !selectors && surface != Surface.GROUPS,
      includeMessages = if (selectors) {
        parsed.keyword.isNotEmpty() || parsed.authors.isNotEmpty() || parsed.groups.isNotEmpty()
      } else {
        text.isNotEmpty()
      },
      parsed = parsed,
      limitToDay = limitToDay,
      dayStart = dayStart
    )
  }

  fun suggestions(people: List<Person>, prefix: String, limit: Int = SUGGESTION_LIMIT): List<Suggestion> {
    val needle = prefix.trim().removePrefix("@").removePrefix("#")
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

  private fun displayName(token: String): String = token.replace(NAME_SPACE, ' ')
}
