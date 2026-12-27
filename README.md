<p align="center">
  <img src="docs/assets/hoka-logo.png" alt="Petasos" width="220">
</p>

# Petasos

A Signal-compatible Android messenger. Messages and calls still use the Signal protocol. The local database is still passphrase-encrypted, the same model Molly uses. The extras below stay out of the way of an ordinary chat: a capture stays in the app, a photo you send drops identifying metadata, and a review reads as a normal sentence.

Latest APK: [v8.36.3-26 arm64-v8a](https://github.com/Hoka-Mobile/petasos/releases/tag/v8.36.3-26) · source: this repository · licence: [AGPL-3.0-only](LICENSE)

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22im.petasos.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FHoka-Mobile%2Fpetasos%22%2C%22author%22%3A%22Hoka-Mobile%22%2C%22name%22%3A%22Petasos%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Epetasos-pixel8-arm64%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D"><img src="docs/assets/badge_obtainium.png" alt="Get it on Obtainium" height="56"></a>
</p>

On a phone with [Obtainium](https://obtainium.imranr.dev/) installed, that badge adds this GitHub repo and tracks `petasos-pixel8-arm64.apk`. If Obtainium is not installed yet, the same link offers a download.

This build is signed with the Hoka-Mobile key. It will not install over a copy of `im.petasos.app` signed by someone else. Uninstall that copy first if Android refuses the update.

## Chat captures

A screenshot of a private chat saved to the phone gallery sits outside the app. Other apps can read the gallery, and backups copy it off the phone.

Signal and Molly do not strip all identifiable data from images. A photo that is small enough to send without being re-encoded can still carry its original metadata, including location. A photo that is re-encoded can still carry a color profile that names the phone's maker.

Petasos keeps the copy you meant to keep inside the app. The capture button sits in the conversation toolbar. Tap it and the messages on screen are saved to Notes. The overflow menu does the same thing and lets you scroll to add or remove messages before you save. Capture details are stored in the encrypted database, and copied photos are encrypted in app-private storage. Nothing is written to the gallery. Photos saved in the capture have the same metadata removed as photos you send.

Open Notes and choose Chat captures to read it back: name, profile photo, message text, and the time footer from the conversation. Search stays on the phone. If you share a capture, Petasos makes a temporary PNG or JPEG for the share sheet only. That file is not saved to the gallery, and the capture itself stays in Petasos.

## Photos you send

A normal send re-encodes the photo, which drops EXIF. A photo that skips re-encoding used to keep its original file, including location. Petasos removes EXIF, XMP, IPTC, and comments from JPEG, PNG, and WebP on that path, and comments from a GIF, before the file is sent. The orientation value is kept so the picture is not turned. Strip image OS identifiers, on by default under Settings → Privacy → Traffic privacy, still removes the OEM color profile. Neither step changes what the picture itself shows. Turning the color-profile switch off does not put location metadata back. A HEIC file that skips re-encoding is not rewritten.

## Group reviews

In a group, a message that starts with `+rep` or `-rep` and tags one person is a review. **Tag someone** sits above the message field while that prefix is there. The person can be a contact who is not in the group. The sentence stays ordinary text, for example `+rep Alex paid the same day`. Signal and Molly show that sentence with no UUID and no hidden characters. A review written in Petasos carries the tagged person's Signal UUID in a Petasos body range. A review written in Signal or Molly with a normal group @mention of one member is stored the same way. The text on screen stays whatever was typed. The prefix is shown once on the profile. This phone stores the review (who wrote it, plus or minus, the text, the group, and the time). Open that person's profile and the reviews are directly above Groups in common. A `+rep` row has a slight green tint. A `-rep` row has a slight red tint. A `+rep` or `-rep` with no tag is a normal message and is not stored as a review.

## Quick lists

Quick lists sit on the inbox tab line, to the right of DMs and Groups. Create and edit them there: **New list**, then **Edit** on a row to rename it and choose the group chats and direct chats it sends to. There is no quick-list section in Settings. Opening a list is the same composer as any other chat. Sending from the list delivers that message to the chats on it.

## Search

Inbox search has a help button, **How search works**. On DMs, results are direct chats and people you can message. On Groups, results are group chats and their messages. **Last 24 hours** limits message search to the past day. `@person` limits messages to that person. `#group` limits messages to that group. You can use several of each, in any order. Several people mean any of those people, several groups mean any of those groups, and the groups, people, and keyword all have to match. Example: `#examplegroup @usera @userb keyword`.

## Keyword alerts

On a notification profile, **Group keywords** is a comma-separated list of words. A group message that contains one of those words still notifies you when that chat is muted, or when the chat is not on the profile.

## Leaks Signal and Molly leave open

Petasos addresses personal-information leaks that Signal and Molly leave open, including the [Careless Whisper](https://arxiv.org/abs/2411.11194) exploit. The controls are under Settings → Privacy → Traffic privacy. They default to on, and sending a message works the same way either way.

**Receipt timing.** Careless Whisper times silent delivery receipts to learn when a phone is online. Receipt timing protection delays delivery, read, and viewed receipts by a few seconds, and it does not send the silent receipts for reactions, edits, and deletes that the attack uses. You can be notified when a burst of those silent events shows up. Probe history stays encrypted on the device for 30 days and is left out of backups. This does not close every way a network observer can tell that a phone is online.

**Reading without announcing it.** Long-press a chat and choose Open Incognito. You can read it without marking messages read or sending read receipts. Ordinary chats are unchanged.

## Is this safe to run?

The cryptography is Signal's, the source is this tree, and this APK is the FOSS arm64 build of it. Read it. Hash it. Decide.

- Messages and calls use the Signal protocol, on Signal's servers. Signal's [terms](https://signal.org/legal/) apply.
- The local database is passphrase-encrypted. The phone can lock itself.
- This release is FOSS: no Firebase, no FCM, no Google Maps SDK. Notifications default to WebSocket. Natives are arm64-v8a and 16 KB page-aligned for GrapheneOS.
- Check the APK: `sha256sum` against the sidecar on the release, then `apksigner verify --print-certs`. The expected signer SHA-256 is in [docs/PIXEL8-GRAPHENE-INSTALL.md](docs/PIXEL8-GRAPHENE-INSTALL.md).
- Nobody has sold you an audit of this whole tree. If that is a deal-breaker, do not install it. Open an issue if you find a problem, or use [private reporting](https://github.com/Hoka-Mobile/petasos/security/advisories/new).

## Also in this build

**Inbox.** Visual cards for DMs and Groups, or a classic folder list. Custom folders sit in the same chip row. Settings → Chats picks the mode. A group card shows that group's photo at the top right. A membership update or a safety-number change is a short description, or the previous real message, instead of "Media message".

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
