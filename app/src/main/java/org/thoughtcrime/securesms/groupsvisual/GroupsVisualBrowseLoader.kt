/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import androidx.annotation.WorkerThread

/**
 * What one tab currently holds. [rows] are already ordered; [unpinnedOffset] is how far the unpinned,
 * non-attention page query has been read.
 */
data class InboxSnapshot(
  val attention: Map<Long, GroupAttentionKind> = emptyMap(),
  val rows: List<InboxThreadRow> = emptyList(),
  val unpinnedOffset: Int = 0,
  val endReached: Boolean = false
)

/**
 * Pure paging / merge logic over a [GroupsVisualThreadSource]:
 *  - the whole attention set from one query (no LIMIT, not a slice of recent threads),
 *  - all pins in pin order,
 *  - the rest paged [pageSize] at a time with the attention set excluded.
 * No media here; covers are enriched separately and only for visible cards.
 */
class GroupsVisualBrowseLoader(
  private val source: GroupsVisualThreadSource,
  private val pageSize: Int = PAGE_SIZE
) {

  companion object {
    /** Unpinned, non-attention rows per page. Attention and pins are always loaded whole. */
    const val PAGE_SIZE = 60
  }

  @WorkerThread
  fun initial(kind: InboxKind, unreadOnly: Boolean): InboxSnapshot {
    val attention = loadAttention(kind)
    val attentionRows = source.rows(kind, unreadOnly, attention.keys)
    val pinned = source.pinned(kind, unreadOnly).filterNot { it.threadId in attention }
    val page = source.page(kind, unreadOnly, attention.keys, 0, pageSize)

    return InboxSnapshot(
      attention = attention,
      rows = GroupsVisualBrowseSort.sortRows(dedupe(attentionRows + pinned + page), attention),
      unpinnedOffset = page.size,
      endReached = page.size < pageSize
    )
  }

  @WorkerThread
  fun loadMore(kind: InboxKind, unreadOnly: Boolean, current: InboxSnapshot): InboxSnapshot {
    if (current.endReached) return current

    val page = source.page(kind, unreadOnly, current.attention.keys, current.unpinnedOffset, pageSize)
    val known = current.rows.mapTo(HashSet()) { it.threadId }
    val fresh = page.filterNot { it.threadId in known }

    return current.copy(
      rows = if (fresh.isEmpty()) current.rows else GroupsVisualBrowseSort.sortRows(current.rows + fresh, current.attention),
      unpinnedOffset = current.unpinnedOffset + page.size,
      endReached = page.size < pageSize
    )
  }

  /**
   * Observer path. Re-reads the rows already loaded (cheap thread/recipient columns only), the attention
   * set, and the pins, plus one extra cheap head page (offset 0, [pageSize]) to insert newer unpinned
   * threads that arrived above the loaded range. Never
   * re-reads covers. Rows that vanish from the re-read (deleted, archived, or read while unread-only) drop.
   */
  @WorkerThread
  fun refreshLoaded(kind: InboxKind, unreadOnly: Boolean, current: InboxSnapshot): InboxSnapshot {
    val attention = loadAttention(kind)
    val pinned = source.pinned(kind, unreadOnly)
    val pinnedIds = pinned.mapTo(HashSet()) { it.threadId }

    val loadedIds = current.rows.mapTo(LinkedHashSet()) { it.threadId }
    val rereadIds = LinkedHashSet<Long>(loadedIds).apply { addAll(attention.keys) }
    val reread = source.rows(kind, unreadOnly, rereadIds)

    val attentionRows = reread.filter { it.threadId in attention }
    val unpinnedRows = reread.filter { it.threadId !in attention && it.threadId !in pinnedIds && it.pinRank == null }
    val pinnedRows = pinned.filterNot { it.threadId in attention }

    // Threads not loaded yet that now sort into the loaded range (a new message bumped them up).
    val oldestLoaded = current.rows.filter { it.pinRank == null && it.threadId !in current.attention }.minOfOrNull { it.date }
    val head = source.page(kind, unreadOnly, attention.keys, 0, pageSize)
    val arrivals = head.filter { row ->
      row.threadId !in rereadIds &&
        row.threadId !in pinnedIds &&
        (current.endReached || oldestLoaded == null || row.date >= oldestLoaded)
    }

    val unpinnedCount = unpinnedRows.size + arrivals.size
    return InboxSnapshot(
      attention = attention,
      rows = GroupsVisualBrowseSort.sortRows(dedupe(attentionRows + pinnedRows + unpinnedRows + arrivals), attention),
      unpinnedOffset = unpinnedCount,
      endReached = current.endReached
    )
  }

  private fun loadAttention(kind: InboxKind): Map<Long, GroupAttentionKind> {
    if (kind != InboxKind.GROUPS) return emptyMap()
    return source.attention()
      .filter { it.kind != GroupAttentionKind.NONE }
      .associate { it.threadId to it.kind }
  }

  private fun dedupe(rows: List<InboxThreadRow>): List<InboxThreadRow> {
    val seen = HashSet<Long>()
    return rows.filter { seen.add(it.threadId) }
  }
}

/**
 * IN-list limits for the thread queries. SQLite's default variable limit is 999, so every includedChats /
 * excludedChats list handed to ThreadTable stays at or below [MAX_IN_LIST] ids.
 */
object GroupsVisualInLists {
  const val MAX_IN_LIST = 900

  /** Distinct [ids] split into lists of at most [MAX_IN_LIST]. */
  fun chunks(ids: Collection<Long>): List<List<Long>> = ids.distinct().chunked(MAX_IN_LIST)

  /**
   * One page of rows skipping [excluded], where [offset] / [limit] count rows after exclusion.
   * At most [MAX_IN_LIST] ids (the first, i.e. newest attention threads) go to SQL via [fetchRaw]; when
   * [excluded] is larger, the rest are skipped in memory while reading forward in [limit]-sized batches.
   */
  fun pageExcluding(
    excluded: Set<Long>,
    offset: Int,
    limit: Int,
    fetchRaw: (sqlExcluded: List<Long>, rawOffset: Int, rawLimit: Int) -> List<InboxThreadRow>
  ): List<InboxThreadRow> {
    if (limit <= 0) return emptyList()
    val ordered = excluded.toList()
    val sqlExcluded = ordered.take(MAX_IN_LIST)
    if (ordered.size <= MAX_IN_LIST) {
      return fetchRaw(sqlExcluded, offset, limit)
    }

    val memoryExcluded = ordered.drop(MAX_IN_LIST).toHashSet()
    val result = ArrayList<InboxThreadRow>(limit)
    var skipped = 0
    var rawOffset = 0
    while (result.size < limit) {
      val raw = fetchRaw(sqlExcluded, rawOffset, limit)
      rawOffset += raw.size
      for (row in raw) {
        if (row.threadId in memoryExcluded) continue
        if (skipped < offset) {
          skipped++
          continue
        }
        result += row
        if (result.size == limit) break
      }
      if (raw.size < limit) break
    }
    return result
  }
}
