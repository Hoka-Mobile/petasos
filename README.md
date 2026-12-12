<p align="center">
  <img src="docs/assets/hoka-logo.png" alt="Petasos" width="220">
</p>

# Petasos

A Signal-compatible Android messenger for people who want the protocol, not the Google stack. This tree is a GrapheneOS-friendly FOSS build with extra traffic, map, and inbox controls.

Latest APK: [v8.36.3-17 arm64-v8a](https://github.com/Hoka-Mobile/petasos/releases/tag/v8.36.3-17) · source: this repository · licence: [AGPL-3.0-only](LICENSE)

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22im.petasos.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FHoka-Mobile%2Fpetasos%22%2C%22author%22%3A%22Hoka-Mobile%22%2C%22name%22%3A%22Petasos%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Epetasos-pixel8-arm64%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D"><img src="docs/assets/badge_obtainium.png" alt="Get it on Obtainium" height="56"></a>
</p>

On a phone with [Obtainium](https://obtainium.imranr.dev/) installed, that badge adds this GitHub repo and tracks `petasos-pixel8-arm64.apk`. If Obtainium is not installed yet, the same link offers a download.

## Why this exists

Signal's cryptography is sound. The official app still assumes Google Play services, and other forks still leave timing leaks, device fingerprints, and map traffic on the table. Petasos keeps the Signal network and Molly's on-device encryption, then adds the controls we want on a locked-down phone. It is also a set of quality-of-life improvements for people who want more out of Signal than the stock client: inbox, capture, incognito reading, and the rest of the list below.

It is not Signal. It is not Molly. It is not an official Petasos Obtainium/F-Droid build either: this APK is signed with the Hoka-Mobile key. Uninstall the other copy first if Android refuses the update.

## Is this safe to run?

Short version: **the crypto is Signal's, the source is here, and this APK is the FOSS arm64 build of this tree.** Read it. Hash it. Decide.

- Messages and calls still use the Signal protocol, on Signal's servers. Signal's [terms](https://signal.org/legal/) apply.
- The local database is passphrase-encrypted (Molly's model). The phone can lock itself.
- This release is **FOSS**: no Firebase, no FCM, no Google Maps SDK. Notifications default to WebSocket. Natives are **arm64-v8a** and 16 KB page-aligned for GrapheneOS.
- You can check the APK: `sha256sum` against the sidecar on the release, then `apksigner verify --print-certs`. Expected signer SHA-256 is in [docs/PIXEL8-GRAPHENE-INSTALL.md](docs/PIXEL8-GRAPHENE-INSTALL.md).
- Nobody has sold you an audit of this whole tree. If that is a deal-breaker, do not install it. Open an issue if you find a problem, or use [private reporting](https://github.com/Hoka-Mobile/petasos/security/advisories/new).

## What is unique here

**Incognito chats.** Settings → Petasos → Incognito. Long-press a chat and choose Open Incognito: you can read it without marking messages read or sending read receipts.

**DMs / Groups inbox.** Visual cards for DMs and Groups, or a classic folder list. Custom folders sit in the same chip row. Settings → Chats picks the mode. Group cards show the latest message, up to two images, a mute mark, and an `@` outline when you were mentioned.

**Chat capture.** Conversation menu → Chat capture snapshots the messages on screen into Notes. Replay looks like the chat (name, profile photo, 24-hour times, status lines). Search by person or keyword. Share as PNG or JPEG through the share sheet; the image is cache-only and is not saved to the gallery.

**Maps, in-app.** Share a location or a driving ETA without Google Maps. OSM tiles, optional offline pack, routes stay inside the app. Built for GrapheneOS.

**Traffic privacy.** Settings → Privacy → Traffic privacy. Receipts are delayed so Careless Whisper-style timing probes are less useful; silent receipts for reactions, edits, and deletes are not sent; you can get an alert if someone probes you. Outbound photos drop ICC / OEM colour profiles that can fingerprint your OS.

**Hardening.** Require phone authentication to see the backup recovery key. Require the current PIN to change recovery PIN settings. Skip auto-download of media in muted groups. Proxy and Tor still work.

**Signal UUIDs (developer).** Settings → Help → Developer options → Show Signal UUIDs. View and copy your ACI and PNI, and other people's Signal UUIDs from conversation settings or a contact sheet.

**Labs (Settings → Petasos).** Better Search (filter by date and sender), starred messages, story archive controls.

Everything Signal and Molly already did for messaging, calling, local backups, unknown-sender blocking, and RAM wiping is still there.

## Install (Pixel 8 / GrapheneOS)

**Obtainium (updates included):** tap [Get it on Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22im.petasos.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FHoka-Mobile%2Fpetasos%22%2C%22author%22%3A%22Hoka-Mobile%22%2C%22name%22%3A%22Petasos%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Epetasos-pixel8-arm64%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D) on the phone. Package `im.petasos.app`, arm64-v8a only.

**Manual:**

1. Download `petasos-pixel8-arm64.apk` from [Releases](https://github.com/Hoka-Mobile/petasos/releases/latest).
2. Check the SHA-256 on that page.
3. Sideload it. Package is `im.petasos.app`.

Full notes: [docs/PIXEL8-GRAPHENE-INSTALL.md](docs/PIXEL8-GRAPHENE-INSTALL.md). Build it yourself: [docs/BUILD.md](docs/BUILD.md).

Petasos can sit next to Signal or Molly. To use the **same** Signal account, link this app as a secondary device. Registering the number here as primary will kick the other app off.

## Source

This GitHub account publishes this tree. Fork and PR against `Hoka-Mobile/petasos`. Contributor setup: [.github/CONTRIBUTING.md](.github/CONTRIBUTING.md).

Petasos is independent of Signal Messenger and the Signal Foundation. It includes work from Signal and Molly contributors; see [LEGAL.md](docs/LEGAL.md).
