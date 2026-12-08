#!/usr/bin/env bash
# Fast UI loop for the Franklin box: build the debug launcher (com.franklin.tv.dev), install it over
# Wi-Fi adb, make it the HOME app (so the Home key opens it, not the ROM's com.franklin.tv), launch.
#
#   tools/dev-run.sh                 # build + install + home + launch
#   tools/dev-run.sh --no-build      # reinstall the last APK
#   tools/dev-run.sh --restore-home  # give HOME back to the ROM launcher (com.franklin.tv)
#
# Needs FRANKLIN_DEV_APP_ID=true in local.properties. Touches only the app and the HOME role;
# nothing on the box's partitions.
set -euo pipefail

DEVICE="${FRANKLIN_DEVICE:-192.168.68.100:5555}"
DEV_PKG="com.franklin.tv.dev"
ROM_PKG="com.franklin.tv"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="$ROOT/app/build/outputs/apk/full/debug/app-full-debug.apk"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"

adb connect "$DEVICE" >/dev/null 2>&1 || true

if [[ "${1:-}" == "--restore-home" ]]; then
  adb -s "$DEVICE" shell cmd role add-role-holder android.app.role.HOME "$ROM_PKG" 0
  adb -s "$DEVICE" shell cmd role get-role-holders android.app.role.HOME
  exit 0
fi

if [[ "${1:-}" != "--no-build" ]]; then
  start=$(date +%s)
  (cd "$ROOT" && ./gradlew -q :app:assembleFullDebug)
  echo "build: $(( $(date +%s) - start ))s"
fi

start=$(date +%s)
android install --device="$DEVICE" --apks="$APK" | tail -1
echo "install: $(( $(date +%s) - start ))s"

adb -s "$DEVICE" shell cmd role add-role-holder android.app.role.HOME "$DEV_PKG" 0
adb -s "$DEVICE" shell am force-stop "$DEV_PKG"
adb -s "$DEVICE" shell input keyevent KEYCODE_HOME
echo "HOME -> $(adb -s "$DEVICE" shell cmd role get-role-holders android.app.role.HOME)"
