# Groups-visual lane (`local/groups`): merge list for shared files

Only this lane's entries. The copies of `strings2.xml`, `tooling/layers.toml` and `tooling/features.toml`
in this worktree also carry branding (Petasos renames) and maps (`journey-nav`, `chat-motion`) entries
copied from Colliefork; those belong to their own lanes and are **not** listed here. Do not delete them
when merging, and do not take them from this lane either.

## `app/src/main/res/values/strings2.xml`

- **No entries from this lane.** The four pull strings
  `GroupsVisualBrowse__pull_for_unread`, `GroupsVisualBrowse__release_for_unread`,
  `GroupsVisualBrowse__pull_to_show_all`, `GroupsVisualBrowse__release_to_show_all`
  were moved into the lane-owned `app/src/main/res/values/collie_groups_visual.xml`.
- When merging: if another branch still adds those four names to `strings2.xml`, drop them there,
  otherwise resource merging fails on duplicate names.

## `tooling/layers.toml`

Add exactly:

```toml
[layers.groups-visual-browse]
kind = "feature"
about = "Inbox tabs: Groups cover cards, large-avatar DMs, and All chats with pull-to-unread"
```

(Placed after `[layers.chat-motion]` / before `[layers.settings]` in this worktree.)

## `tooling/features.toml`

Add exactly:

```toml
[features.groups-visual-browse]
about = "Hybrid Groups browse mode with media cover cards and avatar grid"
paths = [
  "app/src/main/java/org/thoughtcrime/securesms/groupsvisual/**",
  "app/src/main/java/org/thoughtcrime/securesms/keyvalue/GroupsVisualBrowseValues.kt",
  "app/src/main/res/values/collie_groups_visual.xml",
  "app/src/test/java/org/thoughtcrime/securesms/groupsvisual/**",
  "docs/GROUPS-VISUAL-MERGE-LIST.md",
]
shared_paths = [
  "app/src/main/java/org/thoughtcrime/securesms/chats/ChatsNavigation.kt",
  "app/src/main/java/org/thoughtcrime/securesms/keyvalue/SignalStore.kt",
  "tooling/layers.toml",
]
```

Notes:

- `ConversationListFragment.java` is **not** in `shared_paths` because this lane now leaves it at
  stock (the always-GONE folder-chip override was reverted so custom folder chips show again in All).
  If a later change touches it again, add
  `"app/src/main/java/org/thoughtcrime/securesms/conversationlist/ConversationListFragment.java"`
  to `shared_paths`.
- `strings2.xml` is not in `shared_paths` because the lane no longer adds strings there.

## Other shared files this lane edits (not in the three above)

- `app/src/main/java/org/thoughtcrime/securesms/chats/ChatsNavigation.kt`: `ChatsListPane` wraps the
  stock `ConversationListFragment` in `ChatsListWithGroupsMode`.
- `app/src/main/java/org/thoughtcrime/securesms/keyvalue/SignalStore.kt`: registers
  `GroupsVisualBrowseValues` (tab selection, not backed up).

## Query limits in this lane

- The attention query (`DatabaseGroupsVisualThreadSource.ATTENTION_SQL`) has **no LIMIT**: every group
  with an unread self-mention or unread reply to self is returned, ordered by thread date DESC.
- The rest of the list pages at `GroupsVisualBrowseLoader.PAGE_SIZE = 60`; the observer refresh re-reads
  loaded rows plus one extra cheap head page.
- IN lists stay chunked at 900 (`GroupsVisualInLists.MAX_IN_LIST`): `rows()` includedChats in chunks;
  `page()` sends at most 900 excludedChats ids to SQL and skips any remainder in memory.

## Possible follow-up (not this lane's next edit)

- Porting Groups / Direct to stock `PagedData` with `PagingConfig(pageSize = 15, bufferPages = 2)`
  (as `ConversationListViewModel` does) is a possible later change. This lane deliberately keeps its own
  60-row pages.

