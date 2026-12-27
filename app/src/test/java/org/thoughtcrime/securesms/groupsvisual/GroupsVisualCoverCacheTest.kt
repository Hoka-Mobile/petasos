/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test
import org.signal.core.models.recipients.RecipientId

class GroupsVisualCoverCacheTest {

  private val key = EnrichKey(date = 10, attention = GroupAttentionKind.NONE)

  @Test
  fun `dedupes in-flight fetches for the same key`() {
    val cache = GroupsVisualCoverCache()

    assertThat(cache.tryBegin(1, key)).isTrue()
    assertThat(cache.tryBegin(1, key)).isFalse()
    assertThat(cache.isInFlight(1)).isTrue()
  }

  @Test
  fun `remembers enriched-nothing-found and does not refetch`() {
    val cache = GroupsVisualCoverCache()
    cache.tryBegin(1, key)
    cache.complete(1, key, CardEnrichment())

    assertThat(cache.cached(1, key)).isEqualTo(CardEnrichment())
    assertThat(cache.tryBegin(1, key)).isFalse()
    assertThat(cache.isInFlight(1)).isFalse()
  }

  @Test
  fun `refetches when date or attention changes but keeps the stale value visible`() {
    val cache = GroupsVisualCoverCache()
    val posters = CardEnrichment(recentPosterIds = listOf(RecipientId.from(5)))
    cache.tryBegin(1, key)
    cache.complete(1, key, posters)

    val newDate = key.copy(date = 11)
    val newAttention = key.copy(attention = GroupAttentionKind.MENTION)

    assertThat(cache.cached(1, newDate)).isNull()
    assertThat(cache.latest(1)).isEqualTo(posters)
    assertThat(cache.tryBegin(1, newDate)).isTrue()
    cache.abandon(1, newDate)
    assertThat(cache.tryBegin(1, newAttention)).isTrue()
  }

  @Test
  fun `abandon releases the claim so a visible tile can retry`() {
    val cache = GroupsVisualCoverCache()
    cache.tryBegin(1, key)
    cache.abandon(1, key)

    assertThat(cache.isInFlight(1)).isFalse()
    assertThat(cache.tryBegin(1, key)).isTrue()
  }

  @Test
  fun `abandon of an old key does not drop a newer claim`() {
    val cache = GroupsVisualCoverCache()
    val newer = key.copy(date = 20)
    cache.tryBegin(1, key)
    cache.tryBegin(1, newer)
    cache.abandon(1, key)

    assertThat(cache.isInFlight(1)).isTrue()
    assertThat(cache.tryBegin(1, newer)).isFalse()
  }

  @Test
  fun `late completion from an old request does not replace the newer result`() {
    val cache = GroupsVisualCoverCache()
    val newer = key.copy(includeCoverMedia = false)
    val newerResult = CardEnrichment(extraSnippets = listOf("newer"))

    cache.tryBegin(1, key)
    cache.tryBegin(1, newer)
    cache.complete(1, key, CardEnrichment(extraSnippets = listOf("stale")))
    cache.complete(1, newer, newerResult)

    assertThat(cache.cached(1, newer)).isEqualTo(newerResult)
  }
}
