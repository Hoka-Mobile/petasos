# Privacy hardening (Careless Whisper + ICC)

This Petasos build includes client-side privacy hardenings. They default to **on**
and can be toggled under **Settings → Privacy → Traffic privacy**.

## Careless Whisper / delivery-receipt RTT

**Setting:** Receipt timing protection

When enabled:

- Silent delivery receipts for reactions, edits, and remote deletes are not sent.
- Delivery, read, and viewed receipts are delayed uniformly between 3 and 5 seconds
  before leaving the device.
- Delivery receipts are also refused for blocked contacts.

These changes reduce the usefulness of high-frequency RTT sampling described in
[Careless Whisper](https://arxiv.org/abs/2411.11194) and related delivery-receipt
geolocation work. They do not claim to eliminate every online/offline side
channel.

**Setting:** Notify on timing probes

When enabled, Petasos watches for bursts of silent reactions / edits / deletes
(especially self-reactions, the classic Careless Whisper probe). If a contact
sends enough of them in a short window, you get a critical-app alert pointing at
Privacy settings. Alerts are rate-limited per sender.

### Probe detection details (Petasos)

Detection never changes whether a receipt is sent. Ordinary sealed-sender delivery receipts
are still sent (with the 3–5 s delay above). Typing indicators are not part of this attack and
are not recorded.

**Storage.** Every candidate event is appended to `careless_whisper_probe` in the SQLCipher
database (migration `V333_AddCarelessWhisperProbeTable`): `recipient_id` (FK, cascade),
`thread_id` (nullable), `is_group`, `kind`, `weight`, `receipt_sent` (whether a client delivery
receipt was actually enqueued), `alert`, `sent_timestamp` (to collapse replays of one logical
event), `timestamp`. No body, emoji, ACI/e164 or name. Rows older than 30 days are pruned. The
table's contents are on the `FullBackupExporter` blocklist (legacy backups / device transfer),
and nothing from it is logged.

**Kinds.** Stealthy (paper vectors, count toward both rules): self-reaction (add or remove,
burst weight 2), reaction removal, reaction that could not be applied (missing target etc.),
rejected / out-of-window / repeat remote delete, rejected / out-of-window / missing-target edit.
Non-stealthy (history + burst only): reaction to someone else's message, applied remote delete,
malformed reaction (unknown author ACI or not an emoji), and *pending* reactions / deletes / edits
whose target simply is not in the database yet. Applied edits (typo fixes) are recorded with
weight 0 and never alert.

**Missing targets.** A missing target is usually ordinary out-of-order delivery, so it is
recorded as pending (not stealthy). It is stealthy only when it cannot be a late arrival: the
thread is a 1:1 with someone who is not self, not a system contact and not profile-sharing (a
stranger), or the target timestamp is more than 24 h ahead of the envelope's server time, or older
than max(48 h, the delete/edit receive window). If the target later arrives, the early-cache
replay of the same envelope (same sender + sent timestamp) is stored with weight 0 and the
original pending row is not upgraded.

**Rules.**
- Burst (unchanged): burst weight ≥ 5 within 20 s; one alert per sender per 30 min.
- Slow (new): stealthy events only, ≥ 8 in 10 min or ≥ 20 in 24 h; one alert per sender per
  6 h and none during that sender's burst cooldown. This covers the 20 s / 60 s probing
  intervals that the burst rule misses. The numbers are ours, chosen high to avoid false
  positives, not taken from the paper.
- Later probes are never discarded after an alert; cooldowns are read from stored alert rows,
  so they survive process death. A repeat of the same logical event (same sender and sent
  timestamp, e.g. an early-message-cache replay) is stored with weight 0.

**Setting.** *Notify on timing probes* only controls the system notification. Recording,
detection, the in-app banner and history continue when it is off; *Clear probe history* deletes
stored events.

**Alerts.** Notifications are `VISIBILITY_PRIVATE` with a generic public version, so the
sender's name is not shown on a locked lockscreen. If notifications are off, the alert appears
as a banner in **Settings → Privacy → Traffic privacy**, which also lists per-sender history
(name resolved at display time, probe count, silent count, alerts, 1:1 / group, last seen) and
offers *Clear probe history*.

## ICC / OS identifiers in outbound images

**Setting:** Strip image OS identifiers

When enabled (the default), outbound images are forced through an sRGB re-encode
when compressed, and ICC / vendor color-profile chunks are stripped from JPEG,
PNG, and WebP payloads (including skip-transform and “already small enough”
paths). This prevents OEM ICC profiles (for example Google Display P3 tags)
from identifying the sender’s OS or device family.

EXIF, XMP, IPTC, and comments are removed from JPEG, PNG, and WebP that are
sent without a re-encode, including location. GIF comments are removed too.
A non-normal JPEG orientation is kept as a one-tag EXIF segment. This metadata
strip runs even when the color-profile switch is off. Chat-capture copies of
those images are stripped the same way, including the color profile. The
pixels of the photo are not changed. HEIC that is actually re-encoded becomes
a JPEG without the original EXIF; this pass does not rewrite a HEIC container
that skipped re-encoding.

## Performance: muted group media

**Setting (Chats):** Skip muted group media downloads

When enabled (default), muted group chats do not auto-download media in the
background. Opening a chat and tapping still downloads. This cuts network, CPU,
and battery use when you are in many large groups.
