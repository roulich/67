#!/usr/bin/env bash
set -euo pipefail
if ! command -v gradle >/dev/null 2>&1; then
  echo "Gradle is not installed. Open this project in Android Studio and sync Gradle." >&2
  exit 2
fi
gradle --no-daemon :app:assembleDebug
echo "APK output: app/build/outputs/apk/debug/app-debug.apk"
