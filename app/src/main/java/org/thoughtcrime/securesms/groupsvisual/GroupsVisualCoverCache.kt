/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

/**
 * Per-thread memory of cover enrichment, keyed by threadId with an [EnrichKey] (last-message date +
 * attention kind). A thread is refetched only when its key changes; an empty [CardEnrichment] is kept
 * so "looked, nothing found" is not retried; at most one fetch per thread is in flight.
 */
class GroupsVisualCoverCache {

  private val entries = HashMap<Long, Pair<EnrichKey, CardEnrichment>>()
  private val inFlight = HashMap<Long, EnrichKey>()

  /** Result for exactly [key], or null if missing or stale. */
  @Synchronized
  fun cached(threadId: Long, key: EnrichKey): CardEnrichment? {
    return entries[threadId]?.takeIf { it.first == key }?.second
  }

  /** Last known result for the thread, even if stale; used to keep showing the old cover while refetching. */
  @Synchronized
  fun latest(threadId: Long): CardEnrichment? = entries[threadId]?.second

  /** Claims a fetch for [key]. Returns false when it is cached already or the same fetch is in flight. */
  @Synchronized
  fun tryBegin(threadId: Long, key: EnrichKey): Boolean {
    if (entries[threadId]?.first == key) return false
    if (inFlight[threadId] == key) return false
    inFlight[threadId] = key
    return true
  }

  @Synchronized
  fun complete(threadId: Long, key: EnrichKey, result: CardEnrichment) {
    if (inFlight[threadId] == key) {
      inFlight.remove(threadId)
    }
    val existing = entries[threadId]
    if (existing == null || existing.first != key || existing.second != result) {
      entries[threadId] = key to result
    }
  }

  /** Releases an in-flight claim without storing anything (cancelled because the tile scrolled off). */
  @Synchronized
  fun abandon(threadId: Long, key: EnrichKey) {
    if (inFlight[threadId] == key) {
      inFlight.remove(threadId)
    }
  }

  @Synchronized
  fun isInFlight(threadId: Long): Boolean = inFlight.containsKey(threadId)
}
