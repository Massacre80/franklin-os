#!/usr/bin/env bash
# Regenerates the Franklin launcher's Baseline + Startup Profile on the box, without touching the
# box's own launcher installs (com.franklin.tv = ROM system app, com.franklin.tv.dev = HOME dev app).
#
#   tools/baseline-profile.sh            # build, install, clone Home data, collect, merge
#   tools/baseline-profile.sh --no-build # reuse the last APKs
#   tools/baseline-profile.sh --cleanup  # uninstall the two extra packages this script installs
#
# How:
#  1. Builds the plugin's non-minified, non-debuggable variant of :app (applicationId com.franklin.tv.bp,
#     see app/build.gradle.kts) and the :baselineprofile test APK for it. Profiles have to come from a
#     non-minified build so the rules carry real class names; ART only records profiles for
#     non-debuggable apps, so the debug build can't be used.
#  2. Installs both with adb (only com.franklin.tv.bp and com.nuvio.tv.baselineprofile).
#  3. Copies the dev install's app data into com.franklin.tv.bp (read-only on the source, needs the
#     box's root adb shell) so Home has the real rows, profiles and add-ons to scroll through.
#  4. Runs FranklinBaselineProfileGenerator with `am instrument` (not Gradle's connected test task,
#     which uninstalls what it installed when the run ends).
#  5. Pulls the collected profiles and merges them into app/src/main/generated/baselineProfiles:
#     baseline-prof.txt = union of the old rules and the new ones (coverage is never lost);
#     startup-prof.txt  = the startup portion of this run only (cold start from HOME), so it stays
#     small enough for R8's DEX layout to keep the start path in classes.dex.
set -euo pipefail

DEVICE="${FRANKLIN_DEVICE:-192.168.68.100:5555}"
TARGET_PKG="com.franklin.tv.bp"
TEST_PKG="com.nuvio.tv.baselineprofile"
SOURCE_PKG="com.franklin.tv.dev"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APP_APK="$ROOT/app/build/outputs/apk/full/nonMinifiedRelease/app-full-nonMinifiedRelease.apk"
TEST_APK="$ROOT/baselineprofile/build/outputs/apk/nonMinifiedRelease/baselineprofile-nonMinifiedRelease.apk"
OUT_DIR="$ROOT/app/src/main/generated/baselineProfiles"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
adbs() { adb -s "$DEVICE" "$@"; }

if [[ "${1:-}" == "--cleanup" ]]; then
  adbs uninstall "$TEST_PKG" || true
  adbs uninstall "$TARGET_PKG" || true
  exit 0
fi

if [[ "${1:-}" != "--no-build" ]]; then
  # Wait for any other build on this machine (match the wrapper JVM, never a waiting shell).
  while ps -axo command | grep -q '^[^ ]*java .*gradle-wrapper[.]jar'; do sleep 5; done
  (cd "$ROOT" && ./gradlew -q :app:assembleFullNonMinifiedRelease :baselineprofile:assembleNonMinifiedRelease)
fi
[[ -f "$APP_APK" ]] || APP_APK="$(ls "$ROOT"/app/build/outputs/apk/full/nonMinifiedRelease/*.apk | head -1)"
[[ -f "$TEST_APK" ]] || TEST_APK="$(ls "$ROOT"/baselineprofile/build/outputs/apk/nonMinifiedRelease/*.apk | head -1)"

adbs install -r -g "$APP_APK"
adbs install -r -g "$TEST_APK"
adbs shell pm list packages "$TARGET_PKG" | grep -qx "package:$TARGET_PKG" || { echo "$TARGET_PKG missing"; exit 1; }

# 3. Real Home content: copy the dev install's data (cp -a reads the source, never writes it).
adbs shell "am force-stop $TARGET_PKG
U=\$(stat -c %u /data/data/$TARGET_PKG); G=\$(stat -c %g /data/data/$TARGET_PKG)
for d in shared_prefs databases files no_backup; do
  rm -rf /data/data/$TARGET_PKG/\$d
  [ -d /data/data/$SOURCE_PKG/\$d ] && cp -a /data/data/$SOURCE_PKG/\$d /data/data/$TARGET_PKG/\$d
done
chown -R \$U:\$G /data/data/$TARGET_PKG && restorecon -RF /data/data/$TARGET_PKG"

# 4. Collect.
adbs shell rm -rf "/sdcard/Android/media/$TEST_PKG"
adbs shell am instrument -w \
  -e class com.nuvio.tv.baselineprofile.FranklinBaselineProfileGenerator \
  -e androidx.benchmark.targetPackageName "$TARGET_PKG" \
  -e androidx.benchmark.suppressErrors EMULATOR \
  "$TEST_PKG/androidx.test.runner.AndroidJUnitRunner" | tail -5

# 5. Pull + merge. The collected rules name com.franklin.tv.bp's classes, which are the app's own.
TMP="$(mktemp -d)"
adbs pull "/sdcard/Android/media/$TEST_PKG" "$TMP" >/dev/null
# One file per test: FranklinBaselineProfileGenerator_startup-startup-prof.txt (startup rules, also
# merged into the baseline profile) and FranklinBaselineProfileGenerator_journeys-baseline-prof.txt.
# The time-stamped copies next to them (*-prof-<date>.txt) are duplicates and don't match '*-prof.txt'.
find "$TMP" -name '*-prof.txt' -exec cat {} + | sort -u > "$TMP/all.txt"
find "$TMP" -name '*startup-prof.txt' -exec cat {} + | sort -u > "$TMP/startup.txt"
[[ -s "$TMP/all.txt" && -s "$TMP/startup.txt" ]] || { echo "no profile collected, see $TMP"; exit 1; }
echo "collected: $(wc -l < "$TMP/all.txt") rules, startup: $(wc -l < "$TMP/startup.txt") rules"
sort -u "$OUT_DIR/baseline-prof.txt" "$TMP/all.txt" > "$TMP/merged.txt"
mv "$TMP/merged.txt" "$OUT_DIR/baseline-prof.txt"
cp "$TMP/startup.txt" "$OUT_DIR/startup-prof.txt"
echo "baseline-prof.txt: $(wc -l < "$OUT_DIR/baseline-prof.txt") rules; startup-prof.txt: $(wc -l < "$OUT_DIR/startup-prof.txt") rules"
echo "The two extra packages stay installed for the next run; remove them with --cleanup."
