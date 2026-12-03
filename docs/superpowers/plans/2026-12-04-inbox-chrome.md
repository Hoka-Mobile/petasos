# Inbox Chrome Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the DMs | Groups | All chips with exclusive Visual vs Folders inbox modes, put custom folders in the visual chip row, and add the switch under Settings → Chats.

**Architecture:** Pure `InboxChrome` rules decide which chips and overlay to show. `GroupsVisualBrowseValues` stores style + last visual tab + last custom folder id. Compose chrome is the only folder row; `ConversationListFragment`’s inner `chat_folder_list` stays gone. Folder taps reuse `ConversationListFragment.onChatFolderClicked`.

**Tech Stack:** Kotlin, Jetpack Compose FilterChip, `Rows.RadioRow`, `ChatFolderRecord` / `ChatFoldersRepository`, ConversationListFragment (Java), Robolectric/assertk unit tests.

## Global Constraints

- Layer trailer on every commit: `Layer: groups-visual-browse`
- Two exclusive modes: `InboxStyle.VISUAL` (default) and `InboxStyle.FOLDER_LIST`; never both
- Visual chips: DMs | Groups | `FolderType.CUSTOM` only; no All chip; no Unread/1:1/Groups presets
- Folder-list chips: every Molly folder (All chats + presets + custom); no DMs/Groups chips or overlays
- Setting lives in Settings → Chats, Chat folders section, radios **DMs and Groups** / **Folders**
- `keysToIncludeInBackup` stays empty
- ConversationListFragment stays attached (`keepsConversationListAttached = true`)
- Inner `R.id.chat_folder_list` is never `VISIBLE` on the main chats list
- English strings only (do not add translated copies)
- Do not implement Groups card polish, starred-user archive, or publish hygiene

## File structure

- Create: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/InboxChrome.kt` — `InboxStyle`, chips, overlay, launch restore
- Create: `app/src/test/java/org/thoughtcrime/securesms/groupsvisual/InboxChromeTest.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/keyvalue/GroupsVisualBrowseValues.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/GroupsVisualBrowseRepository.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/GroupsVisualBrowseModels.kt` (`GroupsVisualBrowseState`)
- Modify: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/GroupsVisualBrowseViewModel.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/GroupsVisualBrowseScreen.kt`
- Modify: `app/src/test/java/org/thoughtcrime/securesms/groupsvisual/InboxBrowseTabHostTest.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/chats/ChatsNavigation.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/conversationlist/ConversationListFragment.java`
- Modify: `feature/app-settings/src/main/java/org/signal/appsettings/chats/ChatsSettingsState.kt`
- Modify: `feature/app-settings/src/main/java/org/signal/appsettings/chats/ChatsSettingsEvents.kt`
- Modify: `feature/app-settings/src/main/java/org/signal/appsettings/chats/ChatsSettingsScreen.kt`
- Modify: `feature/app-settings/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsRepository.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsViewModel.kt`
- Modify: `feature/app-settings/src/test/java/org/signal/appsettings/chats/ChatsSettingsScreenTest.kt`
- Modify: `app/src/test/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsViewModelTest.kt`
- Modify: `tooling/features.toml` (shared_paths for chats settings + ConversationListFragment)

---

### Task 1: Pure chrome rules

**Files:**
- Create: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/InboxChrome.kt`
- Create: `app/src/test/java/org/thoughtcrime/securesms/groupsvisual/InboxChromeTest.kt`

**Interfaces:**
- Consumes: `ChatFolderRecord` / `ChatFolderRecord.FolderType`, `InboxBrowseTab`
- Produces: `InboxStyle`, `InboxChromeChip`, `InboxChrome.chips`, `InboxChrome.showsBrowseOverlay`, `InboxChrome.tabAfterLaunch`, `InboxChrome.visualTabAfterLeavingFolderList`, `InboxChrome.visualTabIfFolderMissing`

- [ ] **Step 1: Write the failing test**

```kotlin
package org.thoughtcrime.securesms.groupsvisual

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord.FolderType

class InboxChromeTest {

  private fun folder(
    id: Long,
    name: String,
    type: FolderType,
    position: Int
  ) = ChatFolderRecord(id = id, name = name, position = position, folderType = type)

  private val all = folder(1, "All chats", FolderType.ALL, 0)
  private val unread = folder(2, "Unread", FolderType.UNREAD, 1)
  private val work = folder(3, "Work", FolderType.CUSTOM, 2)
  private val family = folder(4, "Family", FolderType.CUSTOM, 3)
  private val oneToOne = folder(5, "1:1", FolderType.INDIVIDUAL, 4)
  private val groupsPreset = folder(6, "Groups", FolderType.GROUP, 5)

  @Test
  fun `visual chips are DMs, Groups, then custom folders in position order`() {
    val chips = InboxChrome.chips(
      InboxStyle.VISUAL,
      listOf(all, unread, family, work, oneToOne, groupsPreset)
    )
    assertThat(chips).containsExactly(
      InboxChromeChip.Direct,
      InboxChromeChip.Groups,
      InboxChromeChip.Folder(3, "Work", FolderType.CUSTOM),
      InboxChromeChip.Folder(4, "Family", FolderType.CUSTOM)
    )
  }

  @Test
  fun `visual chips omit All Unread 1-1 and Groups presets`() {
    val chips = InboxChrome.chips(InboxStyle.VISUAL, listOf(all, unread, oneToOne, groupsPreset))
    assertThat(chips).containsExactly(InboxChromeChip.Direct, InboxChromeChip.Groups)
  }

  @Test
  fun `folder-list chips are every Molly folder in position order`() {
    val chips = InboxChrome.chips(InboxStyle.FOLDER_LIST, listOf(all, unread, work))
    assertThat(chips).containsExactly(
      InboxChromeChip.Folder(1, "All chats", FolderType.ALL),
      InboxChromeChip.Folder(2, "Unread", FolderType.UNREAD),
      InboxChromeChip.Folder(3, "Work", FolderType.CUSTOM)
    )
  }

  @Test
  fun `visual overlay is only DMs and Groups`() {
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.DIRECT)).isTrue()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.GROUPS)).isTrue()
    assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.VISUAL, InboxBrowseTab.ALL)).isFalse()
  }

  @Test
  fun `folder-list never shows the visual overlay`() {
    InboxBrowseTab.entries.forEach { tab ->
      assertThat(InboxChrome.showsBrowseOverlay(InboxStyle.FOLDER_LIST, tab)).isFalse()
    }
  }

  @Test
  fun `launch migrates saved All tab to DMs in visual mode`() {
    assertThat(
      InboxChrome.tabAfterLaunch(InboxStyle.VISUAL, InboxBrowseTab.ALL, customFolderId = null, customFolderStillExists = false)
    ).isEqualTo(InboxBrowseTab.DIRECT)
  }

  @Test
  fun `launch restores a still-existing custom folder as stock list`() {
    assertThat(
      InboxChrome.tabAfterLaunch(InboxStyle.VISUAL, InboxBrowseTab.DIRECT, customFolderId = 3, customFolderStillExists = true)
    ).isEqualTo(InboxBrowseTab.ALL)
  }

  @Test
  fun `launch falls back to DMs when the custom folder is gone`() {
    assertThat(
      InboxChrome.tabAfterLaunch(InboxStyle.VISUAL, InboxBrowseTab.GROUPS, customFolderId = 3, customFolderStillExists = false)
    ).isEqualTo(InboxBrowseTab.DIRECT)
  }

  @Test
  fun `leaving folder-list restores DMs or Groups never All`() {
    assertThat(InboxChrome.visualTabAfterLeavingFolderList(InboxBrowseTab.GROUPS)).isEqualTo(InboxBrowseTab.GROUPS)
    assertThat(InboxChrome.visualTabAfterLeavingFolderList(InboxBrowseTab.DIRECT)).isEqualTo(InboxBrowseTab.DIRECT)
    assertThat(InboxChrome.visualTabAfterLeavingFolderList(InboxBrowseTab.ALL)).isEqualTo(InboxBrowseTab.DIRECT)
  }

  @Test
  fun `missing selected custom folder returns DMs`() {
    assertThat(InboxChrome.visualTabIfFolderMissing(3, remainingCustomIds = setOf(4))).isEqualTo(InboxBrowseTab.DIRECT)
    assertThat(InboxChrome.visualTabIfFolderMissing(3, remainingCustomIds = setOf(3))).isEqualTo(InboxBrowseTab.ALL)
    assertThat(InboxChrome.visualTabIfFolderMissing(null, remainingCustomIds = setOf(3))).isEqualTo(InboxBrowseTab.DIRECT)
  }

  @Test
  fun `fromOrdinal treats unknown as visual`() {
    assertThat(InboxStyle.fromOrdinal(0)).isEqualTo(InboxStyle.VISUAL)
    assertThat(InboxStyle.fromOrdinal(1)).isEqualTo(InboxStyle.FOLDER_LIST)
    assertThat(InboxStyle.fromOrdinal(99)).isEqualTo(InboxStyle.VISUAL)
  }

  @Test
  fun `empty custom list does not crash visual chips`() {
    assertThat(InboxChrome.chips(InboxStyle.VISUAL, emptyList())).containsExactly(
      InboxChromeChip.Direct,
      InboxChromeChip.Groups
    )
    assertThat(InboxChrome.chips(InboxStyle.FOLDER_LIST, emptyList())).isEmpty()
  }
}
```

- [ ] **Step 2: Run test to verify it fails**

```sh
./gradlew :app:testProdWebsiteDebugUnitTest --tests org.thoughtcrime.securesms.groupsvisual.InboxChromeTest -Dorg.gradle.dependency.verification=lenient --max-workers=2 --no-configuration-cache
```

Expected: FAIL compiling (`Unresolved reference: InboxChrome`).

- [ ] **Step 3: Write minimal implementation**

Create `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/InboxChrome.kt`:

```kotlin
package org.thoughtcrime.securesms.groupsvisual

import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderRecord.FolderType

enum class InboxStyle {
  VISUAL,
  FOLDER_LIST;

  companion object {
    const val ORDINAL_VISUAL = 0
    const val ORDINAL_FOLDER_LIST = 1

    fun fromOrdinal(ordinal: Int): InboxStyle {
      return if (ordinal == ORDINAL_FOLDER_LIST) FOLDER_LIST else VISUAL
    }
  }
}

sealed class InboxChromeChip {
  data object Direct : InboxChromeChip()
  data object Groups : InboxChromeChip()
  data class Folder(
    val id: Long,
    val name: String,
    val type: FolderType,
    val unreadCount: Int = 0
  ) : InboxChromeChip()
}

object InboxChrome {

  fun chips(style: InboxStyle, folders: List<ChatFolderRecord>): List<InboxChromeChip> {
    val ordered = folders.sortedBy { it.position }
    return when (style) {
      InboxStyle.VISUAL -> buildList {
        add(InboxChromeChip.Direct)
        add(InboxChromeChip.Groups)
        ordered.filter { it.folderType == FolderType.CUSTOM }.forEach { folder ->
          add(InboxChromeChip.Folder(folder.id, folder.name, folder.folderType))
        }
      }
      InboxStyle.FOLDER_LIST -> ordered.map { folder ->
        InboxChromeChip.Folder(folder.id, folder.name, folder.folderType)
      }
    }
  }

  fun showsBrowseOverlay(style: InboxStyle, tab: InboxBrowseTab): Boolean {
    if (style == InboxStyle.FOLDER_LIST) return false
    return tab == InboxBrowseTab.DIRECT || tab == InboxBrowseTab.GROUPS
  }

  fun tabAfterLaunch(
    style: InboxStyle,
    savedTab: InboxBrowseTab,
    customFolderId: Long?,
    customFolderStillExists: Boolean
  ): InboxBrowseTab {
    if (style == InboxStyle.FOLDER_LIST) return InboxBrowseTab.ALL
    if (customFolderId != null && customFolderStillExists) return InboxBrowseTab.ALL
    return when (savedTab) {
      InboxBrowseTab.GROUPS -> InboxBrowseTab.GROUPS
      InboxBrowseTab.DIRECT -> InboxBrowseTab.DIRECT
      InboxBrowseTab.ALL -> InboxBrowseTab.DIRECT
    }
  }

  fun visualTabAfterLeavingFolderList(savedVisualTab: InboxBrowseTab): InboxBrowseTab {
    return if (savedVisualTab == InboxBrowseTab.GROUPS) InboxBrowseTab.GROUPS else InboxBrowseTab.DIRECT
  }

  fun visualTabIfFolderMissing(selectedFolderId: Long?, remainingCustomIds: Set<Long>): InboxBrowseTab {
    return if (selectedFolderId != null && selectedFolderId in remainingCustomIds) {
      InboxBrowseTab.ALL
    } else {
      InboxBrowseTab.DIRECT
    }
  }
}
```

- [ ] **Step 4: Run the tests and make sure they pass**

Same gradle command as Step 2. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/org/thoughtcrime/securesms/groupsvisual/InboxChrome.kt \
  app/src/test/java/org/thoughtcrime/securesms/groupsvisual/InboxChromeTest.kt
git commit -m "$(cat <<'EOF'
Add pure inbox chrome chip and overlay rules.

Layer: groups-visual-browse
EOF
)"
```

---

### Task 2: Persist style, last folder, and All-tab migration

**Files:**
- Modify: `app/src/main/java/org/thoughtcrime/securesms/keyvalue/GroupsVisualBrowseValues.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/GroupsVisualBrowseRepository.kt`
- Modify: `app/src/test/java/org/thoughtcrime/securesms/groupsvisual/InboxBrowseTabHostTest.kt`

**Interfaces:**
- Consumes: `InboxStyle`, `InboxBrowseTab`, `InboxChrome.tabAfterLaunch`
- Produces: `GroupsVisualBrowseValues.inboxStyle`, `lastCustomFolderId`, repository getters/setters `selectedStyle()`, `setSelectedStyle`, `lastCustomFolderId()`, `setLastCustomFolderId`

- [ ] **Step 1: Write the failing host-test for overlay-with-style**

Replace the overlay test in `InboxBrowseTabHostTest.kt` so overlay is decided by `InboxChrome`, not a user-facing All chip:

```kotlin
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
```

- [ ] **Step 2: Extend `GroupsVisualBrowseValues`**

```kotlin
companion object {
  private const val INBOX_TAB = "groups_visual.inbox_tab"
  private const val INBOX_STYLE = "groups_visual.inbox_style"
  private const val LAST_CUSTOM_FOLDER = "groups_visual.last_custom_folder_id"

  const val TAB_GROUPS = 0
  const val TAB_DIRECT = 1
  const val TAB_ALL = 2
}

var inboxStyleOrdinal: Int by integerValue(INBOX_STYLE, InboxStyle.ORDINAL_VISUAL)

var inboxStyle: InboxStyle
  get() = InboxStyle.fromOrdinal(inboxStyleOrdinal)
  set(value) {
    inboxStyleOrdinal = when (value) {
      InboxStyle.VISUAL -> InboxStyle.ORDINAL_VISUAL
      InboxStyle.FOLDER_LIST -> InboxStyle.ORDINAL_FOLDER_LIST
    }
  }

/** `0` means none. */
var lastCustomFolderId: Long
  get() = store.getLong(LAST_CUSTOM_FOLDER, 0L)
  set(value) = store.putLong(LAST_CUSTOM_FOLDER, value)
```

Keep `inboxTab` mapping as it is. Do **not** add these keys to `keysToIncludeInBackup`.

If `getLong`/`putLong` are not on `SignalStoreValues`, use the same long delegate the store already uses (`longValue` in `SignalStoreValueDelegates.kt`) defaulting to `0L`.

- [ ] **Step 3: Extend `GroupsVisualBrowseRepository`**

```kotlin
fun selectedStyle(): InboxStyle = SignalStore.groupsVisualBrowse.inboxStyle

fun setSelectedStyle(style: InboxStyle) {
  SignalStore.groupsVisualBrowse.inboxStyle = style
}

fun lastCustomFolderId(): Long? =
  SignalStore.groupsVisualBrowse.lastCustomFolderId.takeIf { it > 0L }

fun setLastCustomFolderId(id: Long?) {
  SignalStore.groupsVisualBrowse.lastCustomFolderId = id ?: 0L
}
```

- [ ] **Step 4: Run host tests**

```sh
./gradlew :app:testProdWebsiteDebugUnitTest --tests org.thoughtcrime.securesms.groupsvisual.InboxBrowseTabHostTest --tests org.thoughtcrime.securesms.groupsvisual.InboxChromeTest -Dorg.gradle.dependency.verification=lenient --max-workers=2 --no-configuration-cache
```

Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/org/thoughtcrime/securesms/keyvalue/GroupsVisualBrowseValues.kt \
  app/src/main/java/org/thoughtcrime/securesms/groupsvisual/GroupsVisualBrowseRepository.kt \
  app/src/test/java/org/thoughtcrime/securesms/groupsvisual/InboxBrowseTabHostTest.kt
git commit -m "$(cat <<'EOF'
Persist inbox style and last custom folder locally.

Layer: groups-visual-browse
EOF
)"
```

---

### Task 3: Settings → Chats radios

**Files:**
- Modify: `feature/app-settings/src/main/java/org/signal/appsettings/chats/ChatsSettingsState.kt`
- Modify: `feature/app-settings/src/main/java/org/signal/appsettings/chats/ChatsSettingsEvents.kt`
- Modify: `feature/app-settings/src/main/java/org/signal/appsettings/chats/ChatsSettingsScreen.kt`
- Modify: `feature/app-settings/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsRepository.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsViewModel.kt`
- Modify: `feature/app-settings/src/test/java/org/signal/appsettings/chats/ChatsSettingsScreenTest.kt`
- Modify: `app/src/test/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsViewModelTest.kt`

**Interfaces:**
- Consumes: `GroupsVisualBrowseRepository.selectedStyle` / `setSelectedStyle` via `ChatsSettingsRepository`
- Produces: `ChatsSettingsState.chatListIsFolders: Boolean`, `ChatsSettingsEvents.ChatListStyleChanged(folders: Boolean)`

- [ ] **Step 1: Add English strings** in `feature/app-settings/src/main/res/values/strings.xml` only:

```xml
<string name="ChatsSettingsFragment__chat_list">Chat list</string>
<string name="ChatsSettingsFragment__chat_list_dms_and_groups">DMs and Groups</string>
<string name="ChatsSettingsFragment__chat_list_dms_and_groups_summary">Cover cards for groups and large-avatar direct messages</string>
<string name="ChatsSettingsFragment__chat_list_folders">Folders</string>
<string name="ChatsSettingsFragment__chat_list_folders_summary">Stock conversation list with folder pills</string>
```

Add test tags on `ChatsSettingsTestTags`:

```kotlin
const val ROW_CHAT_LIST_DMS_AND_GROUPS = "row-chat-list-dms-and-groups"
const val ROW_CHAT_LIST_FOLDERS = "row-chat-list-folders"
```

- [ ] **Step 2: Write the failing screen test**

Add `chatListIsFolders: Boolean = false` to `createState()` / `ChatsSettingsState`. Then:

```kotlin
@Test
fun givenVisualChatList_whenFoldersRadioClicked_thenIExpectFoldersStyleEvent() {
  setContent(createState(chatListIsFolders = false))
  scrollTo(ChatsSettingsTestTags.ROW_CHAT_LIST_FOLDERS)
  composeTestRule.onNodeWithTag(ChatsSettingsTestTags.ROW_CHAT_LIST_FOLDERS).performClick()
  assertThat(events).contains(ChatsSettingsEvents.ChatListStyleChanged(folders = true))
}

@Test
fun givenFoldersChatList_whenDmsAndGroupsClicked_thenIExpectVisualStyleEvent() {
  setContent(createState(chatListIsFolders = true))
  scrollTo(ChatsSettingsTestTags.ROW_CHAT_LIST_DMS_AND_GROUPS)
  composeTestRule.onNodeWithTag(ChatsSettingsTestTags.ROW_CHAT_LIST_DMS_AND_GROUPS).performClick()
  assertThat(events).contains(ChatsSettingsEvents.ChatListStyleChanged(folders = false))
}
```

- [ ] **Step 3: Run screen tests to verify they fail**

```sh
./gradlew :feature:app-settings:testDebugUnitTest --tests org.signal.appsettings.chats.ChatsSettingsScreenTest -Dorg.gradle.dependency.verification=lenient --max-workers=2 --no-configuration-cache
```

If the module’s test task is not `testDebugUnitTest`, use the existing task that already runs `ChatsSettingsScreenTest`. Expected: FAIL (missing state/event/rows).

- [ ] **Step 4: Wire state, event, UI, repository, viewmodel**

`ChatsSettingsState`: add `val chatListIsFolders: Boolean = false`.

`ChatsSettingsEvents`: add `data class ChatListStyleChanged(val folders: Boolean) : ChatsSettingsEvents`.

In `ChatsSettingsScreen`, under `Texts.SectionHeader(chat_folders)` and **above** the add/edit folders row, add two `Rows.RadioRow`s matching `GroupPrivacySettingsScreen` (`Modifier.selectable` + `Role.RadioButton`):

- DMs and Groups → `ChatListStyleChanged(false)`, selected when `!state.chatListIsFolders`
- Folders → `ChatListStyleChanged(true)`, selected when `state.chatListIsFolders`

`ChatsSettingsRepository`:

```kotlin
fun isChatListFolders(): Boolean =
  SignalStore.groupsVisualBrowse.inboxStyle == InboxStyle.FOLDER_LIST

fun setChatListFolders(folders: Boolean) {
  SignalStore.groupsVisualBrowse.inboxStyle =
    if (folders) InboxStyle.FOLDER_LIST else InboxStyle.VISUAL
}
```

`ChatsSettingsViewModel` initial state reads `isChatListFolders()`. Handle `ChatListStyleChanged` by updating state and calling `setChatListFolders`.

In `ChatsSettingsViewModelTest` `setUp`, mock:

```kotlin
every { ChatsSettingsRepository.isChatListFolders() } returns false
every { ChatsSettingsRepository.setChatListFolders(any()) } just Runs
```

Add a test that `ChatListStyleChanged(true)` calls `setChatListFolders(true)` and sets `state.chatListIsFolders`.

- [ ] **Step 5: Run tests**

```sh
./gradlew :feature:app-settings:testDebugUnitTest --tests org.signal.appsettings.chats.ChatsSettingsScreenTest -Dorg.gradle.dependency.verification=lenient --max-workers=2 --no-configuration-cache
./gradlew :app:testProdWebsiteDebugUnitTest --tests org.thoughtcrime.securesms.components.settings.app.chats.ChatsSettingsViewModelTest -Dorg.gradle.dependency.verification=lenient --max-workers=2 --no-configuration-cache
```

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add feature/app-settings/src/main/java/org/signal/appsettings/chats/ \
  feature/app-settings/src/main/res/values/strings.xml \
  feature/app-settings/src/test/java/org/signal/appsettings/chats/ChatsSettingsScreenTest.kt \
  app/src/main/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsRepository.kt \
  app/src/main/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsViewModel.kt \
  app/src/test/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsViewModelTest.kt
git commit -m "$(cat <<'EOF'
Add Chat list radios under Chats settings folders.

Layer: groups-visual-browse
EOF
)"
```

---

### Task 4: Compose chrome, hide inner folder row, wire folder taps

**Files:**
- Modify: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/GroupsVisualBrowseModels.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/GroupsVisualBrowseViewModel.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/groupsvisual/GroupsVisualBrowseScreen.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/chats/ChatsNavigation.kt`
- Modify: `app/src/main/java/org/thoughtcrime/securesms/conversationlist/ConversationListFragment.java`
- Modify: `tooling/features.toml`

**Interfaces:**
- Consumes: `InboxChrome.chips`, `InboxChrome.showsBrowseOverlay`, `InboxChrome.tabAfterLaunch`, `InboxChrome.visualTabAfterLeavingFolderList`, `InboxChrome.visualTabIfFolderMissing`, `ChatFoldersRepository.getCurrentFolders()`, `ConversationListFragment.onChatFolderClicked`, `ChatFolderAdapter.Callbacks`
- Produces: chrome with no All chip; visual custom-folder chips; folder-list chips; stock list when overlay is off; inner folder row gone

- [ ] **Step 1: Hide the fragment folder row**

In `ConversationListFragment.onChatFoldersChanged`, always `chatFolderList.setVisibility(View.GONE);` then `submitList`. Do not use `folders.size() > 1`. Archive fragment is unchanged.

- [ ] **Step 2: Extend browse state**

```kotlin
data class GroupsVisualBrowseState(
  val tab: InboxBrowseTab = InboxBrowseTab.DIRECT,
  val style: InboxStyle = InboxStyle.VISUAL,
  val folders: List<ChatFolderRecord> = emptyList(),
  val selectedFolderId: Long? = null,
  val unreadOnly: Boolean = false,
  val groupCards: List<GroupBrowseCard> = emptyList(),
  val directItems: List<DirectBrowseItem> = emptyList(),
  val loading: Boolean = false,
  val groupsEndReached: Boolean = false,
  val directEndReached: Boolean = false
)
```

- [ ] **Step 3: ViewModel load style + folders; APIs**

On `init` / `onVisible` / `reload`:

```kotlin
val style = GroupsVisualBrowseRepository.selectedStyle()
val folders = ChatFoldersRepository.getCurrentFolders()
val customIds = folders.filter { it.folderType == FolderType.CUSTOM }.map { it.id }.toSet()
val savedTab = GroupsVisualBrowseRepository.selectedTab()
val lastCustom = GroupsVisualBrowseRepository.lastCustomFolderId()
val tab = InboxChrome.tabAfterLaunch(
  style,
  savedTab,
  lastCustom,
  lastCustom != null && lastCustom in customIds
)
val selectedFolderId = when {
  style == InboxStyle.FOLDER_LIST -> folders.firstOrNull()?.id
  tab == InboxBrowseTab.ALL -> lastCustom
  else -> null
}
```

Add:

```kotlin
fun setStyle(style: InboxStyle) {
  val current = _state.value
  if (current.style == style) return
  GroupsVisualBrowseRepository.setSelectedStyle(style)
  if (style == InboxStyle.FOLDER_LIST) {
    _state.update {
      it.copy(
        style = style,
        tab = InboxBrowseTab.ALL,
        unreadOnly = false,
        selectedFolderId = it.folders.firstOrNull()?.id
      )
    }
  } else {
    val tab = InboxChrome.visualTabAfterLeavingFolderList(GroupsVisualBrowseRepository.selectedTab())
    GroupsVisualBrowseRepository.setSelectedTab(tab)
    GroupsVisualBrowseRepository.setLastCustomFolderId(null)
    _state.update { it.copy(style = style, tab = tab, unreadOnly = false, selectedFolderId = null) }
  }
  reload()
}

fun setTab(tab: InboxBrowseTab) {
  if (_state.value.tab == tab && _state.value.selectedFolderId == null) return
  GroupsVisualBrowseRepository.setSelectedTab(tab)
  GroupsVisualBrowseRepository.setLastCustomFolderId(null)
  _state.update { it.copy(tab = tab, unreadOnly = false, selectedFolderId = null) }
  reload()
}

fun setCustomFolder(folder: ChatFolderRecord) {
  GroupsVisualBrowseRepository.setLastCustomFolderId(folder.id)
  _state.update {
    it.copy(tab = InboxBrowseTab.ALL, unreadOnly = false, selectedFolderId = folder.id)
  }
}
```

When folders refresh, if `style == VISUAL && selectedFolderId != null` and that id is no longer custom, `setTab(DIRECT)`.

Re-read `selectedStyle()` in `onVisible()` so returning from Settings applies immediately (`setStyle` if it changed).

- [ ] **Step 4: Rewrite `GroupsVisualBrowseChrome`**

`Row(Modifier.horizontalScroll(rememberScrollState())…)` of `FilterChip`s from `InboxChrome.chips(state.style, state.folders)`.

- Direct → `viewModel.setTab(DIRECT)`
- Groups → `viewModel.setTab(GROUPS)`
- Folder → `onFolderClick(folderId)` (new chrome param)

Selected:

- Direct: `style == VISUAL && tab == DIRECT`
- Groups: `style == VISUAL && tab == GROUPS`
- Folder: `chip.id == state.selectedFolderId` in visual custom-folder or any folder-list chip matching `selectedFolderId`

Folder-list All chats with null selectedFolderId: select the first folder chip.

Do **not** draw an All chip. Remove `GroupsVisualBrowseTestTags.TAB_ALL` uses. Keep `TAB_DIRECT` / `TAB_GROUPS`. Add `fun tabFolder(id: Long) = "inbox-tab-folder-$id"`.

Folder label: `ChatFoldersFragment__all_chats` when `type == ALL`, else `name`.

Long-press on a folder chip: `ChatFolderContextMenu.show` using `LocalView.current`, forwarding to `ChatFolderAdapter.Callbacks` passed into chrome (same actions as today’s inner row). Direct/Groups chips have no long-press.

- [ ] **Step 5: Overlay host uses InboxChrome**

In `ChatsListWithGroupsMode`:

```kotlin
val overlay = InboxChrome.showsBrowseOverlay(state.style, state.tab)
if (overlay) { LifecycleStartEffect … onVisible() }
LaunchedEffect(overlay, …) { if (overlay) navigatorProvider?.onFirstRender() }
graphicsLayer { alpha = if (overlay) 0f else 1f }
if (overlay) { AnimatedContent … GROUPS / DIRECT only }
unread banner only if overlay && unreadOnly
```

- [ ] **Step 6: `ChatsListPane` folder bridge**

```kotlin
onFolderClick = { folderId ->
  val folder = viewModel.state.value.folders.find { it.id == folderId } ?: return@ChatsListWithGroupsMode
  viewModel.setCustomFolder(folder)
  conversationListFragment?.onChatFolderClicked(folder)
}
folderCallbacks = conversationListFragment  // implements ChatFolderAdapter.Callbacks
```

When `setStyle(FOLDER_LIST)`, also `conversationListFragment?.onChatFolderClicked` for the All chats folder (`folders.firstOrNull { it.folderType == ALL }`).

When `setTab(DIRECT|GROUPS)`, do not change the fragment’s selected folder; overlay hides it.

- [ ] **Step 7: features.toml**

Add to `[features.groups-visual-browse].shared_paths`:

```
"app/src/main/java/org/thoughtcrime/securesms/conversationlist/ConversationListFragment.java",
"app/src/main/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsRepository.kt",
"app/src/main/java/org/thoughtcrime/securesms/components/settings/app/chats/ChatsSettingsViewModel.kt",
"feature/app-settings/src/main/java/org/signal/appsettings/chats/ChatsSettingsScreen.kt",
"feature/app-settings/src/main/java/org/signal/appsettings/chats/ChatsSettingsState.kt",
"feature/app-settings/src/main/java/org/signal/appsettings/chats/ChatsSettingsEvents.kt",
"feature/app-settings/src/test/java/org/signal/appsettings/chats/ChatsSettingsScreenTest.kt",
```

- [ ] **Step 8: Run focused tests**

```sh
./gradlew :app:testProdWebsiteDebugUnitTest --tests org.thoughtcrime.securesms.groupsvisual.InboxChromeTest --tests org.thoughtcrime.securesms.groupsvisual.InboxBrowseTabHostTest --tests org.thoughtcrime.securesms.components.settings.app.chats.ChatsSettingsViewModelTest -Dorg.gradle.dependency.verification=lenient --max-workers=2 --no-configuration-cache
./gradlew :feature:app-settings:testDebugUnitTest --tests org.signal.appsettings.chats.ChatsSettingsScreenTest -Dorg.gradle.dependency.verification=lenient --max-workers=2 --no-configuration-cache
```

Expected: PASS.

- [ ] **Step 9: Device check (debug APK already used on the Pixel)**

Visual: DMs | Groups only if no custom folders; adding a custom folder shows it; tapping it shows the stock list; tapping DMs returns cards. Settings → Chats → Folders hides DMs/Groups and shows Molly folder pills. Inner list has no second folder row. Switching back restores DMs or Groups.

Screenshots (API 35, FLAG_SECURE off then restore): visual DMs; visual with one custom folder selected (stock list); folder-list All chats; Settings → Chats radios.

- [ ] **Step 10: Commit**

```bash
git add app/src/main/java/org/thoughtcrime/securesms/groupsvisual/ \
  app/src/main/java/org/thoughtcrime/securesms/chats/ChatsNavigation.kt \
  app/src/main/java/org/thoughtcrime/securesms/conversationlist/ConversationListFragment.java \
  tooling/features.toml
git commit -m "$(cat <<'EOF'
Drive inbox chips from visual vs folder-list style.

Layer: groups-visual-browse
EOF
)"
```

---

## Self-review

1. Spec coverage: All chip gone — Task 4 chrome. Custom-only visual folders — Task 1 chips. Folder tap stock list — Task 4 `setCustomFolder` + `onChatFolderClicked`. Folder-list hides DMs/Groups — Task 1 overlay + Task 4 chrome. Inner row gone — Task 4 step 1. Settings radios — Task 3. Exclusive modes — `InboxStyle` + `setStyle`. All-tab migrate — `tabAfterLaunch`. Attached list — host test. Backup keys empty — Task 2. Screenshots — Task 4 step 9.
2. Placeholders: none.
3. Types: `InboxStyle`, `InboxChromeChip.Folder(id, name, type, unreadCount)`, `ChatsSettingsEvents.ChatListStyleChanged(folders: Boolean)`, `chatListIsFolders` used consistently.
