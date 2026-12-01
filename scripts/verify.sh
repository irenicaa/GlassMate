#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$PROJECT_DIR"

TASK_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$TASK_SDK_ROOT" && -f local.properties ]]; then
  TASK_SDK_ROOT="$(sed -n 's/^sdk\.dir=//p' local.properties | tail -n 1)"
fi
if [[ -z "$TASK_SDK_ROOT" || ! -d "$TASK_SDK_ROOT" ]]; then
  echo "Android SDK not found. Set ANDROID_SDK_ROOT or sdk.dir in local.properties." >&2
  exit 2
fi

export ANDROID_HOME="$TASK_SDK_ROOT"
export ANDROID_SDK_ROOT="$TASK_SDK_ROOT"

./gradlew \
  :mobile:testDebugUnitTest :glass-xe:testDebugUnitTest \
  :mobile:lintDebug :glass-xe:lintDebug \
  :mobile:assembleDebug :glass-xe:assembleDebug \
  :mobile:assembleRelease :glass-xe:assembleRelease

APK_FILES=(
  mobile/build/outputs/apk/debug/mobile-debug.apk
  glass-xe/build/outputs/apk/debug/glass-xe-debug.apk
  mobile/build/outputs/apk/release/mobile-release.apk
  glass-xe/build/outputs/apk/release/glass-xe-release.apk
)

echo
echo "APK SHA-256:"
sha256sum "${APK_FILES[@]}"

BUILD_TOOLS="$(find "$TASK_SDK_ROOT/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)"
if [[ -x "$BUILD_TOOLS/apksigner" ]]; then
  echo
  echo "APK signature checks:"
  for apk in "${APK_FILES[@]}"; do
    "$BUILD_TOOLS/apksigner" verify "$apk"
    echo "verified  $apk"
  done
fi
