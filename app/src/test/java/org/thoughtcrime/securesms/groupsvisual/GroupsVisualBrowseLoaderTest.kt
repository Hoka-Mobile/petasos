/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.doesNotContain
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test
import org.signal.core.models.recipients.RecipientId

class GroupsVisualBrowseLoaderTest {

  @Test
  fun `initial puts attention first, then pins in order, then a page that excludes attention`() {
    val source = FakeSource(
      threads = (1L..10L).map { row(it, date = it * 10) } +
        row(20, date = 1, pinned = 1) +
        row(21, date = 2, pinned = 0),
      attention = listOf(AttentionHit(3, unreadMentions = 1, hasUnreadReplyToSelf = false), AttentionHit(7, 0, true))
    )

    val snapshot = GroupsVisualBrowseLoader(source, pageSize = 4).initial(InboxKind.GROUPS, unreadOnly = false)

    assertThat(snapshot.rows.map { it.threadId }).containsExactly(7L, 3L, 21L, 20L, 10L, 9L, 8L, 6L)
    assertThat(snapshot.attention[3]).isEqualTo(GroupAttentionKind.MENTION)
    assertThat(snapshot.attention[7]).isEqualTo(GroupAttentionKind.REPLY_TO_YOU)
    assertThat(source.lastExcluded).isEqualTo(setOf(3L, 7L))
    assertThat(snapshot.unpinnedOffset).isEqualTo(4)
    assertThat(snapshot.endReached).isFalse()
  }

  @Test
  fun `attention found outside the first pages still shows`() {
    val source = FakeSource(
      threads = (1L..500L).map { row(it, date = it) },
      attention = listOf(AttentionHit(2, unreadMentions = 1, hasUnreadReplyToSelf = false))
    )

    val snapshot = GroupsVisualBrowseLoader(source, pageSize = 60).initial(InboxKind.GROUPS, unreadOnly = false)

    assertThat(snapshot.rows.first().threadId).isEqualTo(2L)
    assertThat(snapshot.rows.size).isEqualTo(61)
  }

  @Test
  fun `direct tab never asks for attention`() {
    val source = FakeSource(threads = listOf(row(1, date = 1)), attention = listOf(AttentionHit(1, 1, false)))

    val snapshot = GroupsVisualBrowseLoader(source).initial(InboxKind.DIRECT, unreadOnly = false)

    assertThat(source.attentionCalls).isEqualTo(0)
    assertThat(snapshot.attention.isEmpty()).isTrue()
  }

  @Test
  fun `loadMore appends the next page and stops at the end`() {
    val source = FakeSource(threads = (1L..6L).map { row(it, date = it) })
    val loader = GroupsVisualBrowseLoader(source, pageSize = 4)

    val first = loader.initial(InboxKind.GROUPS, unreadOnly = false)
    val second = loader.loadMore(InboxKind.GROUPS, unreadOnly = false, current = first)

    assertThat(second.rows.map { it.threadId }).containsExactly(6L, 5L, 4L, 3L, 2L, 1L)
    assertThat(second.endReached).isTrue()
    assertThat(loader.loadMore(InboxKind.GROUPS, unreadOnly = false, current = second)).isEqualTo(second)
  }

  @Test
  fun `refreshLoaded patches loaded rows, picks up new attention and arrivals, drops deleted`() {
    val source = FakeSource(threads = (1L..6L).map { row(it, date = it * 10) })
    val loader = GroupsVisualBrowseLoader(source, pageSize = 4)
    val first = loader.initial(InboxKind.GROUPS, unreadOnly = false)
    assertThat(first.rows.map { it.threadId }).containsExactly(6L, 5L, 4L, 3L)

    // Thread 4 gets a new unread message, thread 5 is deleted, thread 1 (not loaded) gets newest message,
    // thread 2 (not loaded) gets a mention.
    source.threads = source.threads
      .filterNot { it.threadId == 5L }
      .map {
        when (it.threadId) {
          4L -> it.copy(date = 65, unreadCount = 1)
          1L -> it.copy(date = 70)
          else -> it
        }
      }
    source.attention = listOf(AttentionHit(2, unreadMentions = 1, hasUnreadReplyToSelf = false))

    val refreshed = loader.refreshLoaded(InboxKind.GROUPS, unreadOnly = false, current = first)

    assertThat(refreshed.rows.map { it.threadId }).containsExactly(2L, 1L, 4L, 6L, 3L)
    assertThat(refreshed.rows.first { it.threadId == 4L }.unreadCount).isEqualTo(1)
    assertThat(source.rowsRequested).isEqualTo(setOf(6L, 5L, 4L, 3L, 2L))
  }

  @Test
  fun `refreshLoaded with no changes yields equal rows`() {
    val source = FakeSource(threads = (1L..3L).map { row(it, date = it) })
    val loader = GroupsVisualBrowseLoader(source, pageSize = 10)
    val first = loader.initial(InboxKind.DIRECT, unreadOnly = false)

    val refreshed = loader.refreshLoaded(InboxKind.DIRECT, unreadOnly = false, current = first)

    assertThat(refreshed.rows).isEqualTo(first.rows)
    assertThat(GroupsVisualPatch.patch(first.rows, refreshed.rows) { it.threadId } === first.rows).isTrue()
  }

  @Test
  fun `unread-only drops rows that became read`() {
    val source = FakeSource(threads = listOf(row(1, date = 1, unread = 1), row(2, date = 2, unread = 1)))
    val loader = GroupsVisualBrowseLoader(source, pageSize = 10)
    val first = loader.initial(InboxKind.GROUPS, unreadOnly = true)

    source.threads = source.threads.map { if (it.threadId == 2L) it.copy(unreadCount = 0) else it }
    val refreshed = loader.refreshLoaded(InboxKind.GROUPS, unreadOnly = true, current = first)

    assertThat(refreshed.rows.map { it.threadId }).containsExactly(1L)
  }

  @Test
  fun `attention is not capped and returns more than 300 hits`() {
    val source = FakeSource(
      threads = (1L..1000L).map { row(it, date = it) },
      attention = (1L..450L).map { AttentionHit(it, unreadMentions = 1, hasUnreadReplyToSelf = false) }
    )

    val snapshot = GroupsVisualBrowseLoader(source).initial(InboxKind.GROUPS, unreadOnly = false)

    assertThat(snapshot.attention.size).isEqualTo(450)
    assertThat(snapshot.rows.take(450).map { it.threadId }).isEqualTo((450L downTo 1L).toList())
    assertThat(snapshot.rows.size).isEqualTo(450 + GroupsVisualBrowseLoader.PAGE_SIZE)
    assertThat(source.lastExcluded.size).isEqualTo(450)
  }

  @Test
  fun `attention keeps the source's newest-first order`() {
    val source = FakeSource(
      threads = listOf(row(1, date = 10), row(2, date = 30), row(3, date = 20)),
      attention = listOf(AttentionHit(1, 1, false), AttentionHit(2, 0, true), AttentionHit(3, 1, false))
    )

    val snapshot = GroupsVisualBrowseLoader(source).initial(InboxKind.GROUPS, unreadOnly = false)

    assertThat(snapshot.attention.keys.toList()).containsExactly(2L, 3L, 1L)
    assertThat(snapshot.rows.map { it.threadId }).containsExactly(2L, 3L, 1L)
  }

  @Test
  fun `attention SQL orders by thread date DESC and has no LIMIT`() {
    val sql = DatabaseGroupsVisualThreadSource.ATTENTION_SQL

    assertThat(sql).contains("ORDER BY thread.date DESC")
    assertThat(sql.uppercase()).doesNotContain("LIMIT")
    assertThat(sql).contains("quote_author = ?")
  }

  @Test
  fun `page size stays 60 and the default loader asks for 60`() {
    val source = FakeSource(threads = (1L..200L).map { row(it, date = it) })

    val snapshot = GroupsVisualBrowseLoader(source).initial(InboxKind.GROUPS, unreadOnly = false)

    assertThat(GroupsVisualBrowseLoader.PAGE_SIZE).isEqualTo(60)
    assertThat(source.pageCalls).containsExactly(0 to 60)
    assertThat(snapshot.rows.size).isEqualTo(60)
  }

  @Test
  fun `refreshLoaded includes the extra cheap head page`() {
    val source = FakeSource(threads = (1L..200L).map { row(it, date = it) })
    val loader = GroupsVisualBrowseLoader(source)
    val first = loader.initial(InboxKind.GROUPS, unreadOnly = false)
    source.pageCalls.clear()

    loader.refreshLoaded(InboxKind.GROUPS, unreadOnly = false, current = first)

    assertThat(source.pageCalls).containsExactly(0 to GroupsVisualBrowseLoader.PAGE_SIZE)
  }

  @Test
  fun `IN lists chunk at 900`() {
    val chunks = GroupsVisualInLists.chunks((1L..1801L).toList() + listOf(1L, 2L))

    assertThat(GroupsVisualInLists.MAX_IN_LIST).isEqualTo(900)
    assertThat(chunks.map { it.size }).containsExactly(900, 900, 1)
  }

  @Test
  fun `page excluding a huge attention set keeps the SQL list at 900 and skips the rest in memory`() {
    val all = (1L..3000L).map { row(it, date = it) }.sortedByDescending { it.date }
    val excluded = (3000L downTo 1801L).toCollection(LinkedHashSet()) // 1200 newest threads
    val sqlListSizes = mutableListOf<Int>()
    val fetch: (List<Long>, Int, Int) -> List<InboxThreadRow> = { sqlExcluded, rawOffset, rawLimit ->
      sqlListSizes += sqlExcluded.size
      val skip = sqlExcluded.toHashSet()
      all.filterNot { it.threadId in skip }.drop(rawOffset).take(rawLimit)
    }
    val expected = all.filterNot { it.threadId in excluded }

    val first = GroupsVisualInLists.pageExcluding(excluded, offset = 0, limit = 60, fetchRaw = fetch)
    val second = GroupsVisualInLists.pageExcluding(excluded, offset = 60, limit = 60, fetchRaw = fetch)

    assertThat(sqlListSizes.all { it <= GroupsVisualInLists.MAX_IN_LIST }).isTrue()
    assertThat(first.map { it.threadId }).isEqualTo(expected.take(60).map { it.threadId })
    assertThat(second.map { it.threadId }).isEqualTo(expected.drop(60).take(60).map { it.threadId })
  }

  @Test
  fun `page excluding a small set passes it straight to SQL`() {
    val calls = mutableListOf<Triple<Int, Int, Int>>()
    GroupsVisualInLists.pageExcluding(setOf(1L, 2L), offset = 120, limit = 60) { sqlExcluded, rawOffset, rawLimit ->
      calls += Triple(sqlExcluded.size, rawOffset, rawLimit)
      emptyList()
    }

    assertThat(calls).containsExactly(Triple(2, 120, 60))
  }

  @Test
  fun `empty source gives empty end-reached snapshot`() {
    val snapshot = GroupsVisualBrowseLoader(FakeSource(threads = emptyList())).initial(InboxKind.GROUPS, unreadOnly = false)

    assertThat(snapshot.rows).isEmpty()
    assertThat(snapshot.endReached).isTrue()
  }

  private fun row(id: Long, date: Long, pinned: Int? = null, unread: Int = 0): InboxThreadRow {
    return InboxThreadRow(
      threadId = id,
      recipientId = RecipientId.from(id),
      title = "t$id",
      snippet = "",
      unreadCount = unread,
      unreadMentions = 0,
      forcedUnread = false,
      date = date,
      distributionType = 2,
      pinRank = pinned,
      muted = false
    )
  }

  /** In-memory source mirroring the ThreadTable semantics the real source relies on. */
  private class FakeSource(
    var threads: List<InboxThreadRow>,
    var attention: List<AttentionHit> = emptyList()
  ) : GroupsVisualThreadSource {
    var lastExcluded: Set<Long> = emptySet()
    var rowsRequested: Set<Long> = emptySet()
    var attentionCalls = 0
    val pageCalls = mutableListOf<Pair<Int, Int>>()

    /** Contract: every attention hit, newest first (thread date DESC), no limit. */
    override fun attention(): List<AttentionHit> {
      attentionCalls++
      val byId = threads.associateBy { it.threadId }
      return attention.filter { it.threadId in byId }.sortedByDescending { byId.getValue(it.threadId).date }
    }

    override fun pinned(kind: InboxKind, unreadOnly: Boolean): List<InboxThreadRow> {
      return threads.filter { it.pinRank != null && (!unreadOnly || it.unreadCount > 0) }.sortedBy { it.pinRank }
    }

    override fun page(kind: InboxKind, unreadOnly: Boolean, excluded: Set<Long>, offset: Int, limit: Int): List<InboxThreadRow> {
      lastExcluded = excluded
      pageCalls += offset to limit
      return threads
        .filter { it.pinRank == null && it.threadId !in excluded && (!unreadOnly || it.unreadCount > 0) }
        .sortedByDescending { it.date }
        .drop(offset)
        .take(limit)
    }

    override fun rows(kind: InboxKind, unreadOnly: Boolean, ids: Collection<Long>): List<InboxThreadRow> {
      if (ids.isNotEmpty()) rowsRequested = ids.toSet()
      return threads.filter { it.threadId in ids && (!unreadOnly || it.unreadCount > 0) }
    }
  }
}
