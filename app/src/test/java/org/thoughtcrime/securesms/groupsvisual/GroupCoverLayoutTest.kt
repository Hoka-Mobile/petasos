package org.thoughtcrime.securesms.groupsvisual

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class GroupCoverLayoutTest {

  @Test
  fun `unread includes forced unread with a zero count`() {
    assertThat(GroupCoverLayout.isUnread(0, forcedUnread = false)).isFalse()
    assertThat(GroupCoverLayout.isUnread(0, forcedUnread = true)).isTrue()
    assertThat(GroupCoverLayout.isUnread(2, forcedUnread = false)).isTrue()
  }

  @Test
  fun `attention marks only when mentioned or replied to`() {
    assertThat(GroupCoverLayout.showsAttentionMarks(GroupAttentionKind.NONE)).isFalse()
    assertThat(GroupCoverLayout.showsAttentionMarks(GroupAttentionKind.MENTION)).isTrue()
    assertThat(GroupCoverLayout.showsAttentionMarks(GroupAttentionKind.REPLY_TO_YOU)).isTrue()
  }

  @Test
  fun `no images uses the next two non-blank messages`() {
    val bottom = GroupCoverLayout.bottom(emptyList(), extraSnippets = listOf("  ", "hello", "there", "drop"))
    assertThat(bottom).isEqualTo(GroupCoverBottom.Messages(listOf("hello", "there")))
  }

  @Test
  fun `empty extras with no images yields an empty message stack`() {
    assertThat(GroupCoverLayout.bottom(emptyList(), extraSnippets = emptyList()))
      .isEqualTo(GroupCoverBottom.Messages(emptyList()))
  }
}
