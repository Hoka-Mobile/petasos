package org.thoughtcrime.securesms.conversationlist

import android.content.res.Resources
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.thoughtcrime.securesms.R

class ConversationContextMenuActionsTest {

  private val resources = mockk<Resources>(relaxed = true).also { res ->
    every { res.getString(any()) } answers { "string-${firstArg<Int>()}" }
    every { res.getQuantityString(any(), any()) } returns "quantity"
  }

  private val callbacks = mockk<ConversationContextMenuActions.Callbacks>(relaxed = true)

  @Test
  fun `open incognito is present with incognito icon and darker tint when enabled`() {
    val items = ConversationContextMenuActions.buildItems(
      resources = resources,
      snapshot = baseSnapshot(incognitoEnabled = true),
      fromSearch = false,
      callbacks = callbacks
    )

    val incognito = items.single {
      it.title == "string-${R.string.ConversationListFragment_open_incognito}"
    }
    assertThat(incognito.iconRes).isEqualTo(R.drawable.symbol_incognito_24)
    assertThat(incognito.tintRes).isEqualTo(ConversationContextMenuActions.INCOGNITO_TINT)
  }

  @Test
  fun `open incognito is absent when disabled`() {
    val items = ConversationContextMenuActions.buildItems(
      resources = resources,
      snapshot = baseSnapshot(incognitoEnabled = false),
      fromSearch = false,
      callbacks = callbacks
    )

    assertThat(
      items.any { it.title == "string-${R.string.ConversationListFragment_open_incognito}" }
    ).isFalse()
  }

  @Test
  fun `molly core actions are present for an active chat`() {
    val items = ConversationContextMenuActions.buildItems(
      resources = resources,
      snapshot = baseSnapshot(incognitoEnabled = true, canAddToFolder = true),
      fromSearch = false,
      callbacks = callbacks
    )

    val titles = items.map { it.title.toString() }.toSet()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_pin}")).isTrue()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_mute}")).isTrue()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_select}")).isTrue()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_add_to_folder}")).isTrue()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_archive}")).isFalse()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_delete}")).isTrue()
  }

  @Test
  fun `groups and dms omit select because multi-select belongs to the All list`() {
    val items = ConversationContextMenuActions.buildItems(
      resources = resources,
      snapshot = baseSnapshot(
        incognitoEnabled = true,
        canAddToFolder = true,
        allowSelect = false
      ),
      fromSearch = false,
      callbacks = callbacks
    )

    val titles = items.map { it.title.toString() }.toSet()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_select}")).isFalse()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_remove_from_folder}")).isFalse()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_add_to_folder}")).isTrue()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_pin}")).isTrue()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_mute}")).isTrue()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_archive}")).isFalse()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_delete}")).isTrue()
    assertThat(titles.contains("string-${R.string.ConversationListFragment_open_incognito}")).isTrue()
  }

  private fun baseSnapshot(
    incognitoEnabled: Boolean,
    canAddToFolder: Boolean = false,
    canRemoveFromFolder: Boolean = false,
    allowSelect: Boolean = true
  ): ConversationContextMenuActions.Snapshot {
    return ConversationContextMenuActions.Snapshot(
      archived = false,
      read = true,
      pinned = false,
      muted = false,
      canAddToFolder = canAddToFolder,
      canRemoveFromFolder = canRemoveFromFolder,
      isActiveGroup = false,
      incognitoEnabled = incognitoEnabled,
      allowSelect = allowSelect
    )
  }
}
