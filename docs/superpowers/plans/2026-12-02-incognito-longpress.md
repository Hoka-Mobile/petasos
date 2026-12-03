# Incognito + long-press Implementation Plan

> **For agentic workers:** Implement task-by-task. Steps use checkbox syntax.

**Goal:** Finish Petasos Incognito (already mostly in tree) and wire Groups/DMs long-press into the shared Molly menu.

**Architecture:** Shared `ConversationContextMenuActions` + `ConversationListFragment.showContextMenuForThread`; Compose inbox passes long-press threadId + anchor View.

**Tech Stack:** Kotlin Compose, Java ConversationListFragment, LabsValues, SignalContextMenu

## Global Constraints

- Incognito toggle on Settings → Petasos; key `labs.incognito`; not internal-gated
- Open Incognito emphasized via ActionItem tint; copy without “(Labs)”
- Groups/DMs long-press = same Molly menu as All

---

### Task 1: Wire Groups/DMs long-press to shared menu

**Files:** `GroupsVisualBrowseScreen.kt`, already calls from `ChatsNavigation.kt`

- [ ] Add `onThreadLongPress: (Long, View) -> Unit` to `ChatsListWithGroupsMode`, grid, DM list, card/row
- [ ] `combinedClickable` / long-click → `onThreadLongPress(threadId, LocalView.current)`
- [ ] Verify `ConversationContextMenuActions` + fragment bridge already correct
- [ ] Run `ConversationContextMenuActionsTest` + Petasos settings tests
- [ ] Build/install debug APK and verify on device

### Task 2: Incognito visual + settings smoke

- [ ] Confirm Petasos row + ungated LabsValues
- [ ] Adjust tint if primary is too weak/bright (prefer darker high-emphasis)
- [ ] Device: toggle on → long-press shows emphasized Open Incognito; toggle off → absent
