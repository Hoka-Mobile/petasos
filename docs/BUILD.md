# Building Petasos

Start with the [contributor guide](../.github/CONTRIBUTING.md) to set up your SDK,
build a debug APK, and run tests.

The application source is maintained directly in this repository. See the
[maintainer development cycle](https://github.com/0cwa/petasos-release-engineering/blob/main/docs/DEVELOPMENT-CYCLE.md),
the [source verification guide](security/VERIFY.md), and
[RELEASING.md](RELEASING.md) for the release build and signing process.
The release build uses `tooling/reproducible-builds/build-release.sh` and the
native inputs recorded in `build-inputs`.

## Local Pixel 8 / 16 GB RAM build

This tree is set up for a **16 GB** host and an **arm64-v8a** GrapheneOS Pixel 8 APK:

- Gradle heap 3 GB, Kotlin daemon 2 GB, `--max-workers=2` (`gradle.properties`)
- NDK `abiFilters` is `arm64-v8a` only
- Native libsignal and RingRTC use Molly's published Maven artifacts, resolved through Maven Central; no private native repository or local artifacts are required
- FOSS path: `mollyFirebaseFree=true` (no Firebase)

```sh
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export CI_KEYSTORE_PATH=/path/to/keystore.jks
export CI_KEYSTORE_PASSWORD
export CI_KEYSTORE_ALIAS=petasos

./gradlew :app:assembleProdWebsiteRelease --max-workers=1 --no-configuration-cache
bash tooling/release/sign-local-apk.sh \
  app/build/outputs/apk/prodWebsite/release/app-prod-website-release.apk \
  dist/petasos-pixel8-arm64.apk
```

`assembleProdWebsiteRelease` is the published minified arm64-v8a variant (R8). A 16 GB host needs about 6 GB of Gradle heap for that minify. Debug is `assembleProdWebsiteDebug`. Install notes: [PIXEL8-GRAPHENE-INSTALL.md](PIXEL8-GRAPHENE-INSTALL.md).


## Beta release preparation

Prepare a Beta source commit on a review branch with a version code above the last Beta hold. For example, from a clean source commit after the release notes are ready:

```sh
python3 tooling/petasos-log/stamp.py 8.36.3-3-beta1 --edition beta --version-code 178302 --date 2026-11-24
```

Review and commit the generated Beta release record, changelog, and version properties. The normal build keeps preparation optional. To require it locally, run `COLLIE_BUILD_EDITION=beta COLLIE_REQUIRE_RELEASE_PREP=1 tooling/reproducible-builds/build-release.sh <output-dir>`; the verifier must report a prepared Beta build before Gradle receives `-PcollieReleasePrepared=true`.

The workflow enables that strict check only for a direct `workflow_dispatch` on `Hoka-Mobile/petasos` main, with edition `beta`, the caller workflow matching the running workflow, and the requested `ref` exactly equal to the dispatch SHA. Dispatch `Build unsigned release APK` on `main`, choose `beta`, and enter the full SHA of the prepared commit. Other workflow calls and ordinary Stable builds do not opt into strict preparation.

If unrelated changes land on `main` before the preparation merges, recreate the
preparation from the updated clean `main` with the pending fragments still present.
Dispatch the new prepared commit after it lands. Changing the dispatch SHA alone
leaves the recorded preparation source unchanged.
