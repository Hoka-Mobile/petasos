<p align="center">
  <img src="docs/assets/hoka-logo.png" alt="Petasos" width="220">
</p>

# Petasos

A Signal-compatible Android messenger. Messages and calls still use the Signal protocol. The local database is still passphrase-encrypted, the same model Molly uses. The extra pieces are privacy controls that stay out of the way: a chat capture stays in the app, and the timing and image leaks below are handled in settings that are already on.

Latest APK: [v8.36.3-22 arm64-v8a](https://github.com/Hoka-Mobile/petasos/releases/tag/v8.36.3-22) · source: this repository · licence: [AGPL-3.0-only](LICENSE)

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22im.petasos.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FHoka-Mobile%2Fpetasos%22%2C%22author%22%3A%22Hoka-Mobile%22%2C%22name%22%3A%22Petasos%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Epetasos-pixel8-arm64%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D"><img src="docs/assets/badge_obtainium.png" alt="Get it on Obtainium" height="56"></a>
</p>

On a phone with [Obtainium](https://obtainium.imranr.dev/) installed, that badge adds this GitHub repo and tracks `petasos-pixel8-arm64.apk`. If Obtainium is not installed yet, the same link offers a download.

This build is signed with the Hoka-Mobile key. It will not install over a copy of `im.petasos.app` signed by someone else. Uninstall that copy first if Android refuses the update.

## Chat captures

A screenshot of a private chat saved to the phone gallery sits outside the app. Other apps can read the gallery, and backups copy it off the phone.

Signal and Molly do not strip all identifiable data from images. A photo that is small enough to send without being re-encoded can still carry its original metadata, including location. A photo that is re-encoded can still carry a color profile that names the phone's maker.

Petasos keeps the copy you meant to keep inside the app. Tap the capture button in a conversation and the messages on screen are saved to Notes. The overflow menu does the same thing and lets you scroll to add or remove messages before you save. The capture is stored in the encrypted database. Nothing is written to the gallery. Photos saved in the capture have the same metadata removed as photos you send.

Open Notes and choose Chat captures to read it back: name, profile photo, message text, and the time footer from the conversation. Search stays on the phone. If you share a capture, Petasos makes a temporary PNG or JPEG for the share sheet only. That file is not saved to the gallery, and the capture itself stays in Petasos.

## Leaks Signal and Molly leave open

Petasos addresses personal-information leaks that Signal and Molly leave open, including the [Careless Whisper](https://arxiv.org/abs/2411.11194) exploit. The controls are under Settings → Privacy → Traffic privacy. They default to on, and sending a message works the same way either way.

**Receipt timing.** Careless Whisper times silent delivery receipts to learn when a phone is online. Receipt timing protection delays delivery, read, and viewed receipts by a few seconds, and it does not send the silent receipts for reactions, edits, and deletes that the attack uses. You can be notified when a burst of those silent events shows up. Probe history stays encrypted on the device for 30 days and is left out of backups. This does not close every way a network observer can tell that a phone is online.

**Photos you send.** A normal send re-encodes the photo, which drops EXIF. A photo that skips re-encoding used to keep its original file, including location. Petasos now removes EXIF, XMP, IPTC, and comments from JPEG, PNG, and WebP on that path, and comments from a GIF, before the file is sent. The orientation value is kept so the picture is not turned. Strip image OS identifiers, on by default, still removes the OEM color profile. Neither step changes what the picture itself shows. Turning the color-profile switch off does not put location metadata back.

**Reading without announcing it.** Long-press a chat and choose Open Incognito. You can read it without marking messages read or sending read receipts. Ordinary chats are unchanged.

## Is this safe to run?

The cryptography is Signal's, the source is this tree, and this APK is the FOSS arm64 build of it. Read it. Hash it. Decide.

- Messages and calls use the Signal protocol, on Signal's servers. Signal's [terms](https://signal.org/legal/) apply.
- The local database is passphrase-encrypted. The phone can lock itself.
- This release is FOSS: no Firebase, no FCM, no Google Maps SDK. Notifications default to WebSocket. Natives are arm64-v8a and 16 KB page-aligned for GrapheneOS.
- Check the APK: `sha256sum` against the sidecar on the release, then `apksigner verify --print-certs`. The expected signer SHA-256 is in [docs/PIXEL8-GRAPHENE-INSTALL.md](docs/PIXEL8-GRAPHENE-INSTALL.md).
- Nobody has sold you an audit of this whole tree. If that is a deal-breaker, do not install it. Open an issue if you find a problem, or use [private reporting](https://github.com/Hoka-Mobile/petasos/security/advisories/new).

## Also in this build

**Inbox.** Visual cards for DMs and Groups, or a classic folder list. Custom folders sit in the same chip row. Settings → Chats picks the mode.

**Maps.** Share a location or a driving ETA inside the app, with OpenStreetMap tiles. Routes stay in the app.

**Account keys.** Settings → Petasos → Hardening can require phone authentication before you view the backup recovery key, and your current PIN before you change recovery PIN settings. Both are off until you turn them on. Proxy and Tor still work. Muted groups can skip automatic media downloads (Settings → Chats); opening the chat and tapping still downloads.

**Signal UUIDs.** Settings → Help → Developer options → Show Signal UUIDs shows your ACI and PNI, and other people's Signal UUIDs from conversation settings or a contact sheet.

Messaging, calling, local backups, unknown-sender blocking, and RAM wiping work as they do in Signal and Molly.

## Install (Pixel 8 / GrapheneOS)

**Obtainium (updates included):** tap [Get it on Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22im.petasos.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FHoka-Mobile%2Fpetasos%22%2C%22author%22%3A%22Hoka-Mobile%22%2C%22name%22%3A%22Petasos%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Epetasos-pixel8-arm64%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D) on the phone. Package `im.petasos.app`, arm64-v8a only.

**Manual:**

1. Download `petasos-pixel8-arm64.apk` from [Releases](https://github.com/Hoka-Mobile/petasos/releases/latest).
2. Check the SHA-256 on that page.
3. Sideload it. Package is `im.petasos.app`.

Full notes: [docs/PIXEL8-GRAPHENE-INSTALL.md](docs/PIXEL8-GRAPHENE-INSTALL.md). Build it yourself: [docs/BUILD.md](docs/BUILD.md).

Petasos can sit next to Signal or Molly. To use the same Signal account, link this app as a secondary device. Registering the number here as primary will kick the other app off.

## Source

This GitHub account publishes this tree. Fork and PR against `Hoka-Mobile/petasos`. Contributor setup: [.github/CONTRIBUTING.md](.github/CONTRIBUTING.md).

Petasos is independent of Signal Messenger and the Signal Foundation. It includes work from Signal and Molly contributors; see [LEGAL.md](docs/LEGAL.md).
