# Install on GrapheneOS (Pixel 8)

FOSS website build: **Petasos**, package `im.petasos.app`, **arm64-v8a** only.
No Firebase. Use WebSocket or a MollySocket you run yourself — not FCM.

## APK

After a local build:

```text
dist/petasos-pixel8-arm64.apk
```

SHA-256 sidecar: `dist/petasos-pixel8-arm64.apk.sha256`.

This file is signed with the **local** release keystore. It will not update an
official Obtainium / F-Droid Petasos install (different signer, same package id).
Uninstall the other copy first if Package Manager refuses the install.

## Verify

```sh
sha256sum -c dist/petasos-pixel8-arm64.apk.sha256
apksigner verify --print-certs dist/petasos-pixel8-arm64.apk
```

Local signer SHA-256:

```text
89:C7:91:EC:FE:11:11:81:24:5B:23:C8:A1:66:A6:DE:F0:85:A9:38:D8:2C:DE:7B:13:71:6F:5C:D0:41:BE:89
```

## Install

1. Settings → Apps → Special app access → Install unknown apps → allow Files /
   Vanadium / the app you use to open the APK.
2. Open the APK and install.
3. Register a number, or link as a secondary device.

When the phone is attached:

```sh
adb install -r dist/petasos-pixel8-arm64.apk
```

On GrapheneOS Android 15+, natives must be 16 KB page-aligned. This build packs
them that way. Prefer WebSocket; UnifiedPush only with a server you fully trust.

Privacy toggles: [PRIVACY-HARDENING.md](PRIVACY-HARDENING.md).
Build/sign: [BUILD.md](BUILD.md).
