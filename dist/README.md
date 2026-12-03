# Sideload APK (GrapheneOS / Pixel 8)

`dist/petasos-pixel8-arm64.apk` is produced by a local signed minified build
(gitignores `*.apk` and `*.sha256`). Package `im.petasos.app`, arm64-v8a.

Install: [docs/PIXEL8-GRAPHENE-INSTALL.md](../docs/PIXEL8-GRAPHENE-INSTALL.md)

```sh
bash tooling/release/sign-local-apk.sh \
  app/build/outputs/apk/prodWebsite/release/app-prod-website-release.apk \
  dist/petasos-pixel8-arm64.apk
```

Do not commit the keystore or its password.
