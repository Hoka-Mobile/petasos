# Maps lane merge list

Uncommitted work in `petasos-lane-maps` (`local/maps`) that other lanes must merge carefully.
Do not treat this as a commit. ChatsNavigation.kt and SignalStore.kt were not edited.

## Must merge by hand

### `app/src/main/res/values/strings2.xml`

Maps-owned additions / updates (keep these):

- `JourneyActivity__exit_to_chat`
- `JourneyActivity__close`
- `JourneyActivity__journey_cancelled`
- `JourneyActivity__my_location`
- `JourneyActivity__directions_in_notification`
- `JourneyCard__lookup_address` (updated: lookup leaves the device / Nominatim)
- `JourneyCard__load_map_tiles`
- `PlacePickerActivity_search` (Search button label; was referenced from activity_place_picker.xml before the string existed)
- `JourneyActivity__cancel_route`
- `JourneyActivity__confirm_arrival`
- `JourneyActivity__privacy_note`
- `JourneyActivity__banner_eta_minutes`
- `JourneyActivity__near_destination`
- `JourneyActivity__overlay_permission_needed` (kept, but the UI no longer launches overlay settings)
- `JourneyActivity__pip_hint`
- `JourneyNavHud__tap_to_open`
- `OfflineMaps__auckland_ready`

Also already dirty in this worktree, **not maps-owned** — coordinate with the identity / groups lanes rather than dropping or rewriting blindly:

- Petasos branding string replacements (`Petasos` → `Petasos` on existing Molly keys such as `preferences__autoupdate_molly`, donate / updates / link-device copy, etc.)
- `GroupsVisualBrowse__*` strings

### `tooling/features.toml`

Maps-owned:

- `[features.journey-nav]`

Already dirty, **not maps-owned**:

- `[features.chat-motion]`
- `[features.groups-visual-browse]`

### `tooling/layers.toml`

Maps-owned:

- `[layers.journey-nav]`

Already dirty, **not maps-owned**:

- `[layers.chat-motion]`
- `[layers.groups-visual-browse]`

## Notes

- Identity in `gradle.properties` and `app/build.gradle.kts` is already `basePackageId=im.petasos.app`. Branding icons/themes were not copied.
- Conversation list snippet sanitizing lives in `ConversationListItem.java` via `CollieJourneyCodec.stripTrailerForDisplay`.
- Link-preview suppression for OSM journey URLs lives in `MessageRecordUtil.shouldDisplayLinkPreview`.
