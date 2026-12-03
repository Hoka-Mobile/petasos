/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupsvisual

/** What fills the bottom two-thirds of a Groups cover card. */
sealed class GroupCoverBottom {
  data class Images(val media: List<CoverMedia>) : GroupCoverBottom()
  data class Messages(val texts: List<String>) : GroupCoverBottom()
}

object GroupCoverLayout {

  fun isUnread(unreadCount: Int, forcedUnread: Boolean): Boolean {
    return unreadCount > 0 || forcedUnread
  }

  fun showsAttentionMarks(attention: GroupAttentionKind): Boolean {
    return attention != GroupAttentionKind.NONE
  }

  /**
   * Newest gallery items take the bottom of the card. With no images, the next two message
   * bodies after the latest (already in the top bubble) fill that space.
   */
  fun bottom(coverMedia: List<CoverMedia>, extraSnippets: List<String>): GroupCoverBottom {
    val images = coverMedia.take(2)
    if (images.isNotEmpty()) return GroupCoverBottom.Images(images)
    return GroupCoverBottom.Messages(extraSnippets.filter { it.isNotBlank() }.take(2))
  }
}
