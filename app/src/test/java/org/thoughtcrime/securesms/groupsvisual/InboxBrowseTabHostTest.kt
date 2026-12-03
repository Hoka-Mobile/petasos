package org.thoughtcrime.securesms.groupsvisual

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class InboxBrowseTabHostTest {

  @Test
  fun `conversation list stays attached on every tab`() {
    InboxBrowseTab.entries.forEach { tab ->
      assertThat(tab.keepsConversationListAttached).isTrue()
    }
  }

  @Test
  fun `visual DMs and Groups overlay the stock list`() {
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.DIRECT)).isTrue()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.GROUPS)).isTrue()
  }

  @Test
  fun `stock list is used for visual custom folders and for folder-list mode`() {
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.ALL)).isFalse()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.FOLDER_LIST, InboxBrowseTab.DIRECT)).isFalse()
  }
}
