/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isSameInstanceAs
import org.junit.Test
import org.signal.core.models.recipients.RecipientId

class GroupsVisualBrowseSortTest {

  @Test
  fun `attention first, then pinned in pin order, then by date`() {
    val plainOld = card(1, date = 10)
    val mention = card(2, date = 30, attention = GroupAttentionKind.MENTION)
    val reply = card(3, date = 20, attention = GroupAttentionKind.REPLY_TO_YOU)
    val plainNew = card(4, date = 40)
    val pinSecond = card(5, date = 50, pinRank = 1)
    val pinFirst = card(6, date = 5, pinRank = 0)

    assertThat(GroupsVisualBrowseSort.sort(listOf(plainOld, mention, reply, plainNew, pinSecond, pinFirst)).map { it.threadId })
      .containsExactly(2L, 3L, 6L, 5L, 4L, 1L)
  }

  @Test
  fun `pinned attention group sorts with attention, not with pins`() {
    val pinnedMention = card(1, date = 10, attention = GroupAttentionKind.MENTION, pinRank = 0)
    val pinned = card(2, date = 99, pinRank = 1)

    assertThat(GroupsVisualBrowseSort.sort(listOf(pinned, pinnedMention)).map { it.threadId })
      .containsExactly(1L, 2L)
  }

  @Test
  fun `direct messages keep pin order before date`() {
    val items = listOf(
      direct(1, date = 100),
      direct(2, date = 1, pinRank = 1),
      direct(3, date = 2, pinRank = 0),
      direct(4, date = 200)
    )

    assertThat(GroupsVisualBrowseSort.sortDirect(items).map { it.threadId }).containsExactly(3L, 2L, 4L, 1L)
  }

  @Test
  fun `mention wins over reply for attention kind`() {
    assertThat(GroupsVisualBrowseSort.attentionKind(1, true)).isEqualTo(GroupAttentionKind.MENTION)
    assertThat(GroupsVisualBrowseSort.attentionKind(0, true)).isEqualTo(GroupAttentionKind.REPLY_TO_YOU)
    assertThat(GroupsVisualBrowseSort.attentionKind(0, false)).isEqualTo(GroupAttentionKind.NONE)
  }

  @Test
  fun `patch keeps unchanged instances and returns old list when nothing changed`() {
    val a = card(1, date = 10)
    val b = card(2, date = 20)
    val old = listOf(a, b)

    assertThat(GroupsVisualPatch.patch(old, listOf(a.copy(), b.copy())) { it.threadId }).isSameInstanceAs(old)

    val patched = GroupsVisualPatch.patch(old, listOf(b.copy(date = 30), a.copy())) { it.threadId }
    assertThat(patched[1]).isSameInstanceAs(a)
    assertThat(patched[0].date).isEqualTo(30L)
  }

  private fun card(id: Long, date: Long, attention: GroupAttentionKind = GroupAttentionKind.NONE, pinRank: Int? = null): GroupBrowseCard {
    return GroupBrowseCard(
      threadId = id,
      recipientId = RecipientId.from(id),
      title = "g$id",
      unreadCount = 0,
      date = date,
      distributionType = 2,
      attention = attention,
      pinRank = pinRank
    )
  }

  private fun direct(id: Long, date: Long, pinRank: Int? = null): DirectBrowseItem {
    return DirectBrowseItem(
      threadId = id,
      recipientId = RecipientId.from(id),
      title = "d$id",
      snippet = "",
      unreadCount = 0,
      date = date,
      distributionType = 1,
      pinRank = pinRank
    )
  }
}
