#!/usr/bin/env bash
# Sign a locally built Petasos APK with the CI/local keystore env vars.
# Never prints the password. Requires: apksigner, sha256sum.
#
#   export CI_KEYSTORE_PATH=/path/to/petasos-release.jks
#   export CI_KEYSTORE_PASSWORD='…'
#   export CI_KEYSTORE_ALIAS=petasos
#   bash tooling/release/sign-local-apk.sh unsigned.apk dist/petasos-pixel8-arm64.apk
set -euo pipefail

if (( $# != 2 )); then
  echo "Usage: sign-local-apk.sh INPUT.apk OUTPUT.apk" >&2
  exit 2
fi

in=$1
out=$2
: "${CI_KEYSTORE_PATH:?set CI_KEYSTORE_PATH to the .jks/.pkcs12 file}"
: "${CI_KEYSTORE_PASSWORD:?set CI_KEYSTORE_PASSWORD}"
: "${CI_KEYSTORE_ALIAS:?set CI_KEYSTORE_ALIAS}"

if [[ ! -f $in ]]; then
  echo "sign-local-apk: missing input APK: $in" >&2
  exit 1
fi
if [[ ! -f $CI_KEYSTORE_PATH ]]; then
  echo "sign-local-apk: missing keystore: $CI_KEYSTORE_PATH" >&2
  exit 1
fi

mkdir -p "$(dirname -- "$out")"
rm -f -- "$out" "$out.idsig" "$out.sha256"

apksigner sign \
  --ks "$CI_KEYSTORE_PATH" \
  --ks-key-alias "$CI_KEYSTORE_ALIAS" \
  --ks-pass env:CI_KEYSTORE_PASSWORD \
  --key-pass env:CI_KEYSTORE_PASSWORD \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --v4-signing-enabled false \
  --out "$out" \
  "$in"

apksigner verify --verbose --print-certs "$out"
sha256sum -- "$out" | tee "$out.sha256"
echo "Signed APK: $out"
