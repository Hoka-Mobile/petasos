# Petasos - The Signal Fork

<p align="center">
  <img src="docs/assets/petasos-icon.svg" alt="Petasos icon" width="240">
</p>

<p align="center">
  <a href="https://github.com/Hoka-Mobile/petasos/releases/latest"><img src="https://img.shields.io/github/downloads/Hoka-Mobile/petasos/total?style=flat&amp;label=release%20downloads&amp;color=687E59&amp;labelColor=5A4033" alt="Total release asset downloads"></a>
  <a href="https://github.com/Hoka-Mobile/petasos/releases"><img src="https://img.shields.io/badge/Android-8.1%2B-2F4F3A?style=flat&amp;labelColor=5A4033" alt="Android 8.1 or newer"></a>
  <a href="https://github.com/Hoka-Mobile/petasos/blob/main/LICENSE"><img src="https://img.shields.io/badge/license-AGPL--3.0--only-687E59?style=flat&amp;labelColor=5A4033" alt="AGPL 3.0 only"></a>
</p>

Welcome!  Petasos is an independent Android messenger built on [Signal](https://signal.org/) and [Molly](https://molly.im/). It uses the Signal network for private messages and calls, with Molly's protections for data stored on your device.  [We contribute](https://github.com/mollyim/mollyim-android/pull/852) [back upstream](https://github.com/mollyim/mollyim-android/pull/853).

Petasos builds on the work of [Molly](https://github.com/mollyim/mollyim-android), supporting newer Signal releases, and develops new functionality independently.

## Download

The arm64-v8a APK for this tree is on the [Releases page](https://github.com/Hoka-Mobile/petasos/releases). Package `im.petasos.app`. It can sit alongside Signal or Molly. It will not update an official Obtainium or F-Droid Petasos install, because those use a different signing key.

See [PIXEL8-GRAPHENE-INSTALL.md](docs/PIXEL8-GRAPHENE-INSTALL.md) for GrapheneOS install notes.

_[Throw the dog a bone? 🐶🦴](https://liberapay.com/Petasos)_ - It helps me speed up development - I want to work on a desktop client too.

## Features

The releases retain Signal's messaging and calling features and Molly's additions, including:

- Passphrase encryption for the local message database and automatic locking.
- Clearing sensitive data from memory and the option to disable debug logging.
- Blocking messages and calls from unknown contacts.
- Scheduled local backups.
- Proxy and Tor support.
- WebSocket and UnifiedPush notifications as alternatives to Google's push service.
- Careless Whisper mitigations: randomized receipt timing and no delivery receipts for silent probes (reactions / edits / deletes). See [docs/PRIVACY-HARDENING.md](docs/PRIVACY-HARDENING.md).
- Outbound images strip ICC / OEM color-profile identifiers that can reveal OS or device family.

> [!CAUTION]
> ***If you use Unifiedpush only do so with a server you entrust your entire account and all the metadata of your account.*** (I found, reported, and verified this new major security risk to the Mollysocket developer - more details will be disclosed at a later date.)

## Free and open source

Petasos is free and open-source software. Optional FCM notifications use an open-source client and Google's FCM service; WebSocket and [UnifiedPush](https://unifiedpush.org/) are alternatives.

UnifiedPush lets you choose a notification provider. It requires access to a [MollySocket](https://github.com/mollyim/mollysocket) server, *use your own!* **Do not use a public one!** UnifiedPush has never been available on linked devices. Android battery restrictions can affect notification delivery.

## Compatibility with Signal

Petasos connects to Signal's servers and can communicate with Signal contacts. You can install Petasos alongside Signal or Molly.

To use the same Signal account in two apps, one must be linked as a secondary device. Registering the same phone number independently in a second app will disconnect the first. You can also use separate numbers for separate accounts.

Signal's [Terms and Privacy Policy](https://signal.org/legal/) apply when using its service.

## Security
Petasos's native libraries (including libringrtc and libsignal) combine Signal sources, all of Molly's proxy protections, plus Petasos adaptations. [Release-engineering PR #17 documents their origins and testing.](https://github.com/0cwa/petasos-release-engineering/pull/17)
See the [source verification guide](docs/security/VERIFY.md) to verify the source used for a build.

## Backups

Petasos supports local Signal-format backups. Restoring a backup requires an app version that supports the version of the backup being imported.

## Feedback

<p align="left">
  <a href="https://github.com/Hoka-Mobile/petasos/commits/main/"><img src="https://img.shields.io/github/last-commit/Hoka-Mobile/petasos?style=flat&amp;labelColor=5A4033&amp;label=last%20commit" alt="Last commit on main"></a>
  <a href="https://github.com/Hoka-Mobile/petasos/issues"><img src="https://img.shields.io/github/issues/Hoka-Mobile/petasos?style=flat&amp;labelColor=5A4033&amp;label=issues" alt="Open GitHub issues"></a>
  <a href="https://github.com/Hoka-Mobile/petasos/pulls"><img src="https://img.shields.io/github/issues-pr/Hoka-Mobile/petasos?style=flat&amp;labelColor=5A4033&amp;label=PRs" alt="Open pull requests"></a>
  <a href="https://github.com/Hoka-Mobile/petasos/security/advisories/new"><img src="https://img.shields.io/badge/security-report%20privately-687E59?style=flat&amp;labelColor=5A4033" alt="Report vulnerabilities privately"></a>
</p>

[Report bugs or suggest changes](https://github.com/Hoka-Mobile/petasos/issues) in this repository.

## Contributing

Fork pull requests are welcome. The [contributor guide](.github/CONTRIBUTING.md) covers local setup, builds, and submitting a pull request.

## License

Licensed under the GNU Affero General Public License, version 3 only ([AGPL-3.0-only](LICENSE)). See [LEGAL.md](docs/LEGAL.md) for legal and copyright information.

## Acknowledgements

Petasos is independent of Signal and Molly and builds on the work of their contributors.
