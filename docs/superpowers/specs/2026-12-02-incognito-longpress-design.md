# Incognito setting + inbox long-press parity

Date: 2026-12-02  
Status: approved for implementation planning  
Workspace: `petasos-combined`

## Problem

1. **Incognito appears broken** on the current Petasos build. The preference lives under Labs and is forced off for non-internal users via `LabsValues.falseForExternalUsers()` (`RemoteConfig.internalUser`). The Petasos settings screen also does not surface the Incognito toggle today (only Story Archive / Better Search / Starred Messages).
2. **Groups / DMs long-press does nothing useful.** The All-tab Molly context menu (read/unread, pin, mute, select, folder, archive, delete, optional Open Incognito) is not wired into the Groups/DMs Compose inbox UI.

## Goals

- Put a working **Incognito** toggle on **Settings → Petasos**.
- When enabled, long-press on a chat shows **Open Incognito** **alongside** the normal Molly menu.
- Make **Open Incognito** visually more noticeable (stronger/darker tint) without looking like an error/destructive action.
- On **Groups** and **DMs**, long-press shows the **same** Molly action set as All.

## Non-goals

- New Folders top-level inbox tab.
- Changing what Incognito does inside a conversation (still: do not mark read / do not send read receipts; existing open path).
- Promoting other Labs-only / internal-gated features.

## Approach

Promote Incognito out of the internal-user Labs gate into a first-class Petasos setting, keep the existing preference key, and share one long-press menu builder across All / Groups / DMs.

## Design

### Settings → Petasos

- Add an Incognito `ToggleRow` on `PetasosSettingsScreen`, with the other Labs-ish rows.
- Wire through existing `LabsSettingsEvent` / `LabsSettingsViewModel` (or equivalent Petasos entry) so the toggle persists to `labs.incognito`.
- User-facing title: **Incognito** (no “(Labs)” suffix).
- Description: long-press option to open a chat without marking it read or sending read receipts.
- **Ungate:** stop applying `falseForExternalUsers()` to `LabsValues.incognito` so the stored value is what the UI and menus read for everyone.
- Keep preference key `labs.incognito` (no migration). Default remains on for new stores that already defaulted true; external users who previously always saw false will now see the real stored/default value.

### Long-press menu (All + Groups + DMs)

- Extract / share the Molly action list currently built in `ConversationListFragment.showConversationContextMenu` so Groups and DMs call the same builder and cannot drift.
- Actions when chat is not archived (same as Molly today):
  - Mark unread / mark read
  - Pin / unpin
  - Mute / unmute
  - **Open Incognito** (only if Petasos Incognito enabled)
  - Select (enter multi-select / action mode) when not from search
  - Add to folder / remove from folder when folder rules match All-tab behaviour
  - Archive / unarchive
  - Delete
- Groups grid cards and DMs list rows: long-press anchors the same `SignalContextMenu` (or equivalent) and runs the same handlers (pin, mute, archive, delete, open incognito, select, folders).
- Folder add/remove rules stay identical to All (folder type ALL + individual/V2 group eligibility).

### Open Incognito emphasis

- `ActionItem` already supports `tintRes` (icon + title via `ContextMenuList`).
- Use a stronger/darker on-surface tint for Open Incognito only (e.g. high-emphasis on-surface / primary-container–adjacent dark tone that still works in light and dark themes). Avoid error/red and avoid neon accent.
- Placement: with primary chat actions (after mute/unmute, before Select), not at the bottom with archive/delete.
- Copy: **Open Incognito** (drop “(Labs)”).

### Behaviour unchanged inside chat

- Opening via Open Incognito continues to use the existing incognito conversation args / `handleOpenIncognito` path.

## Success criteria

1. Settings → Petasos shows Incognito; toggling on/off survives process death.
2. With Incognito on, long-press on All / Groups / DMs includes Open Incognito and opens an unread-preserving session.
3. With Incognito off, Open Incognito is absent; other Molly actions still appear on all three tabs.
4. Open Incognito row is visually distinct (darker/stronger tint) vs neighbouring items.
5. Focused unit/UI tests cover: ungated preference read/write; Petasos row presence; menu includes/excludes Incognito from the flag; Groups/DMs long-press invokes shared builder.

## Risks / notes

- Other Labs flags remain internal-gated; only Incognito is promoted.
- Sharing the Java fragment menu with Compose Groups/DMs needs a careful host bridge (fragment callbacks or a small shared helper that takes conversation + anchor view). Prefer the smallest bridge that reuses handlers.
- Theme tint must be verified in light and dark; screenshot evidence on API 35 emulator for Petasos settings + long-press menu states.
