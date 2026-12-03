#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
NDK="${ANDROID_NDK_HOME:-}"
if [[ -z "$NDK" ]]; then
  NDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}/ndk/28.0.13004108"
fi
if [[ ! -x "$NDK/ndk-build" ]]; then
  echo "NDK ndk-build not found at $NDK" >&2
  exit 1
fi

jobs="$(nproc 2>/dev/null || sysctl -n hw.ncpu 2>/dev/null || echo 2)"

build_install() {
  local dir="$1"
  local so_name="$2"
  (cd "$dir" && rm -rf obj libs && "$NDK/ndk-build" -j"$jobs")
  for abi in arm64-v8a armeabi-v7a x86_64; do
    mkdir -p "$ROOT/app/src/main/jniLibs/$abi"
    cp "$dir/libs/$abi/$so_name" "$ROOT/app/src/main/jniLibs/$abi/"
  done
}

build_install "$ROOT/tooling/16kb-native/native-utils" libnative-utils.so
build_install "$ROOT/tooling/16kb-native/argon2" libargon2.so
echo "Installed 16KB-aligned libs into app/src/main/jniLibs"
