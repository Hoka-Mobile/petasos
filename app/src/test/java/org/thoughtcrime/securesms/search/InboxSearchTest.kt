/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.search

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test
import org.thoughtcrime.securesms.groupsvisual.InboxBrowseTab
import org.thoughtcrime.securesms.groupsvisual.InboxChrome
import org.thoughtcrime.securesms.groupsvisual.InboxStyle

class InboxSearchTest {

  private val now = 1_700_000_000_000L

  @Test
  fun `search hides the visual overlay and closing it brings Groups and DMs back`() {
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.DIRECT, searchOpen = true)).isFalse()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.GROUPS, searchOpen = true)).isFalse()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.DIRECT, searchOpen = false)).isTrue()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.GROUPS, searchOpen = false)).isTrue()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.FOLDER_LIST, InboxBrowseTab.DIRECT, searchOpen = false)).isFalse()
  }

  @Test
  fun `message window is the last day unless the checkbox is off`() {
    val limited = InboxSearch.plan("hello", InboxSearch.Surface.GROUPS, limitToDay = true, now = now, chosenLabel = null)
      .toFilter(null, SearchFilter.EMPTY)
    val allTime = InboxSearch.plan("hello", InboxSearch.Surface.GROUPS, limitToDay = false, now = now, chosenLabel = null)
      .toFilter(null, SearchFilter.EMPTY)

    assertThat(limited.startDate).isEqualTo(now - InboxSearch.DAY_MILLIS)
    assertThat(allTime.startDate).isNull()
    assertThat(limited.threadKind).isEqualTo(SearchFilter.ThreadKind.GROUP)
  }

  @Test
  fun `DMs search is direct threads and people without a thread`() {
    val plan = InboxSearch.plan("ada", InboxSearch.Surface.DIRECT, limitToDay = true, now = now, chosenLabel = null)

    assertThat(plan.threadKind).isEqualTo(SearchFilter.ThreadKind.DIRECT)
    assertThat(plan.includeChats).isTrue()
    assertThat(plan.includeContactsWithoutThreads).isTrue()
    assertThat(plan.includeGroupsWithMembers).isFalse()
    assertThat(plan.includeMessages).isTrue()
  }

  @Test
  fun `a normal group word still searches messages`() {
    val plan = InboxSearch.plan("hello", InboxSearch.Surface.GROUPS, limitToDay = true, now = now, chosenLabel = null)
    val filter = plan.toFilter(null, SearchFilter.EMPTY)

    assertThat(plan.includeMessages).isTrue()
    assertThat(plan.includeChats).isTrue()
    assertThat(filter.messageQuery).isNull()
    assertThat(filter.authorNames).isEqualTo(emptyList<String>())
    assertThat(filter.threadKind).isEqualTo(SearchFilter.ThreadKind.GROUP)
  }

  @Test
  fun `at name pulls that persons messages and at name word requires the word`() {
    val authorOnly = InboxSearch.plan("@alice", InboxSearch.Surface.GROUPS, limitToDay = false, now = now, chosenLabel = null)
      .toFilter(null, SearchFilter.EMPTY)
    val authoredWord = InboxSearch.plan("@alice hello", InboxSearch.Surface.GROUPS, limitToDay = false, now = now, chosenLabel = null)
      .toFilter(null, SearchFilter.EMPTY)

    assertThat(authorOnly.authorNames).isEqualTo(listOf("alice"))
    assertThat(authorOnly.messageQuery).isEqualTo("")
    assertThat(authoredWord.authorNames).isEqualTo(listOf("alice"))
    assertThat(authoredWord.messageQuery).isEqualTo("hello")
    assertThat(authoredWord.threadKind).isEqualTo(SearchFilter.ThreadKind.GROUP)
  }

  @Test
  fun `hash and at combine with or inside a kind and and across kinds`() {
    val filter = InboxSearch.plan("#examplegroup @usera @userb keyword", InboxSearch.Surface.DIRECT, limitToDay = false, now = now, chosenLabel = null)
      .toFilter(null, SearchFilter.EMPTY)
    val leadingAt = InboxSearch.plan("@usera #examplegroup #other keyword", InboxSearch.Surface.GROUPS, limitToDay = true, now = now, chosenLabel = null)
      .toFilter(null, SearchFilter.EMPTY)

    assertThat(filter.groupNames).containsExactly("examplegroup")
    assertThat(filter.authorNames).containsExactly("usera", "userb")
    assertThat(filter.messageQuery).isEqualTo("keyword")
    assertThat(filter.threadKind).isEqualTo(SearchFilter.ThreadKind.ANY)
    assertThat(leadingAt.groupNames).containsExactly("examplegroup", "other")
    assertThat(leadingAt.authorNames).containsExactly("usera")
    assertThat(leadingAt.messageQuery).isEqualTo("keyword")
    assertThat(leadingAt.threadKind).isEqualTo(SearchFilter.ThreadKind.ANY)
    assertThat(leadingAt.startDate).isEqualTo(now - InboxSearch.DAY_MILLIS)
  }

  @Test
  fun `typing at or hash opens that dropdown until the token is finished`() {
    assertThat(InboxSearch.parse("@").suggest).isEqualTo(InboxSearch.Suggest.PERSON)
    assertThat(InboxSearch.parse("#exa").suggest).isEqualTo(InboxSearch.Suggest.GROUP)
    assertThat(InboxSearch.parse("#exa").suggestPrefix).isEqualTo("exa")
    assertThat(InboxSearch.parse("#examplegroup @us").suggest).isEqualTo(InboxSearch.Suggest.PERSON)
    assertThat(InboxSearch.parse("@alice hello").suggest).isNull()
    assertThat(InboxSearch.applySuggestion("#ex", '#', "examplegroup")).isEqualTo("#examplegroup ")
  }

  @Test
  fun `mention dropdown is the top four matches`() {
    val people = (1..6).map { index ->
      InboxSearch.Person(index.toLong(), "Person $index", username = "user$index", recency = index)
    } + InboxSearch.Person(9, "Ada Lovelace", username = "ada", recency = 0)

    val top = InboxSearch.suggestions(people, "")
    val ada = InboxSearch.suggestions(people, "ad")

    assertThat(top.size).isEqualTo(4)
    assertThat(top.first().label).isEqualTo("ada")
    assertThat(ada.map { it.label }).isEqualTo(listOf("ada"))
  }
}
