# Inbox chrome: visual vs folder list

Date: 2026-12-04  
Status: approved for implementation planning  
Workspace: `petasos-combined`  
Layer: `groups-visual-browse`

## Problem

The chats screen always shows **DMs | Groups | All**. All is redundant once DMs and Groups exist, and Molly’s chat-folder pills only appear *inside* the All list (and only when more than one folder exists). People who want the stock conversation list with folder tabs have no way to choose that over the visual DMs/Groups browse.

## Goals

- Remove the **All** chip from the top row.
- Two exclusive inbox modes. The user picks one; they are never on together.
- **Visual** (default): chips are **DMs | Groups | custom-named folders**. DMs and Groups keep today’s overlays. Tapping a custom folder shows the stock list filtered to that folder.
- **Folder list**: hide DMs/Groups chips and overlays. The same top row shows Molly’s folder pills. The stock conversation list is always visible.
- Put the switch in **Settings → Chats**, next to Chat folders.

## Non-goals

- Groups card layout (message bubble, photos, mute icon, fade-read, @ outline). Separate lane.
- Contact-level starring / local message archive. Separate lane.
- Publish hygiene (local paths, dist hashes). Separate lane.
- Changing how folders are created, edited, synced, or suggested.
- Putting this toggle on Settings → Petasos.

## Approach

One Compose chip row owns every inbox tab. `ConversationListFragment` stays attached for long-press. Its inner `chat_folder_list` stays `GONE`. Mode is a local preference next to the existing inbox tab, not Labs.

## Design

### Modes

Stored as `InboxStyle` in `GroupsVisualBrowseValues` (new key, e.g. `groups_visual.inbox_style`). Values: `VISUAL` (default) and `FOLDER_LIST`. `keysToIncludeInBackup` stays empty.

The two styles replace each other immediately on the chats screen. No process restart.

### Visual chrome

Chip order: **DMs**, **Groups**, then each `ChatFolderRecord` with `FolderType.CUSTOM`, in folder position order.

Not shown in visual mode:

- The All chip
- The built-in All chats folder
- Suggested/preset folders (`INDIVIDUAL`, `GROUP`, `UNREAD`) even if the user added them

If there are no custom folders, the row is just **DMs | Groups**.

Selection:

- **DMs** / **Groups**: current overlays. List fragment stays composed at alpha 0 so long-press still uses the Molly chat menu.
- **Custom folder**: overlay off, list fragment alpha 1, `ConversationListViewModel` selects that folder so the stock list is filtered the same way All-tab folders work today. Tapping DMs or Groups leaves the folder and restores the overlay.

### Folder-list chrome (Molly)

DMs and Groups chips are not drawn. Overlays are not drawn.

The same top row shows every current Molly folder (All chats plus any presets or custom folders the user has), same labels and unread badges as today’s inner row.

The stock list is always visible. Selected folder is the existing list ViewModel selection (default All chats when entering this mode).

### Shared chrome behaviour

- Overflow: the chip row scrolls horizontally.
- Custom (and, in folder-list mode, all) folder chips keep Molly’s long-press menu: mute all, mark all read, edit, delete.
- Creating, renaming, or deleting a custom folder updates the visual-mode chip row live.
- If the selected custom folder is deleted, fall back to DMs.

### Settings → Chats

Under the existing **Chat folders** section header, immediately above the add/edit folders row:

- Title: **Chat list**
- Two exclusive radio choices (not a Boolean that can look like both on):
  - **DMs and Groups** → `VISUAL`
  - **Folders** → `FOLDER_LIST`
- Helper: DMs and Groups is the cover-card / large-avatar inbox; Folders is the stock conversation list with folder pills.

Takes effect as soon as the user returns to chats (preference write is immediate).

### Persistence

Keep last visual chip (`DIRECT` or `GROUPS`) and last selected custom folder id separately.

On launch:

- Visual + last chip DMs/Groups → that overlay.
- Visual + last selection was a custom folder that still exists → that folder’s stock list.
- Visual + last selection was All, or a missing folder → DMs.
- Existing `groups_visual.inbox_tab == ALL` migrates to DMs.

Mode switches:

- Visual → Folders: select All chats, show the stock list.
- Folders → Visual: restore last DMs or Groups chip (not a Molly preset).

### Hosting

`keepsConversationListAttached` stays true in both modes so Groups/DMs long-press keeps working in visual mode.

`ConversationListFragment.onChatFoldersChanged` never shows `chat_folder_list`. Folders only render in `GroupsVisualBrowseChrome`.

`InboxBrowseTab.ALL` is no longer a user-facing chip. Internal “show the stock list” is the custom-folder (visual) or folder-list (Molly) path, not an All tab.

## Success criteria

1. Visual mode never shows an All chip.
2. Visual mode chip row is DMs, Groups, then `FolderType.CUSTOM` only.
3. Tapping a custom folder shows the filtered stock list; tapping DMs or Groups returns to the overlay.
4. Folder-list mode never shows DMs/Groups chips or visual overlays; the top row is Molly’s folders; the stock list is visible.
5. Inner fragment folder row is never visible.
6. Settings → Chats → Chat list switches modes immediately and survives process death.
7. Modes cannot both apply at once.
8. Focused tests cover: All chip absent; custom-only folders in visual; folder-list hides DMs/Groups; inner row gone; setting round-trip; All-tab ordinal migrates to DMs.

## Risks / notes

- Folder-list mode still hosts the list fragment; do not un-compose it when leaving visual mode.
- Chat folder records sync via Storage Service already; this feature only changes which chips the inbox draws.
- Screenshot evidence (API 35): visual DMs/Groups with and without a custom folder chip; folder-list All chats; Settings → Chats radio.
- Later lanes (Groups cards, starred users, publish hygiene) stay out of this PR.
