#!/bin/bash
# Builds all 4 Franklin TV UI release APKs + R8-rewritten ART baseline profiles,
# stages them into FranklinTvUiApps/ & FranklinRemoteSetup/, and verifies permissions.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
TV_UI_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
FRANKLIN_DIR="$(cd "$TV_UI_DIR/.." && pwd)"

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}"
export ANDROID_HOME="${ANDROID_HOME:-/Users/abidmajid/Library/Android/sdk}"
GRADLE_BIN="${GRADLE_BIN:-/opt/homebrew/bin/gradle}"
AAPT2_BIN="$(ls -d "$ANDROID_HOME"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -n 1 || true)"

echo "==> Building tv-ui release APKs..."
(cd "$TV_UI_DIR" && "$GRADLE_BIN" \
    :tv-settings:assembleRelease \
    :remote-setup:assembleRelease \
    :tv-ime:assembleRelease \
    :voice-overlay:assembleRelease \
    --console=plain)

stage_app() {
    local module="$1"
    local apk_dest="$2"
    local prof_dest="$3"
    local apk_src="$TV_UI_DIR/$module/build/outputs/apk/release/${module}-release-unsigned.apk"
    local prof_src="$TV_UI_DIR/$module/build/intermediates/combined_art_profile/release/compileReleaseArtProfile/baseline-prof.txt"
    if [ ! -f "$apk_src" ]; then
        apk_src="$TV_UI_DIR/$module/build/outputs/apk/release/${module}-release.apk"
    fi
    cp "$apk_src" "$apk_dest"
    if [ -f "$prof_src" ]; then
        cp "$prof_src" "$prof_dest"
    else
        echo "WARN: baseline profile not found for $module at $prof_src" >&2
    fi
    echo "  staged $(basename "$apk_dest") ($(wc -c < "$apk_dest" | tr -d ' ') B)"
}

echo "==> Staging APKs and ART profiles..."
stage_app "tv-settings" \
    "$FRANKLIN_DIR/FranklinTvUiApps/FranklinTvSettings.apk" \
    "$FRANKLIN_DIR/FranklinTvUiApps/FranklinTvSettings-prof.txt"
stage_app "remote-setup" \
    "$FRANKLIN_DIR/FranklinRemoteSetup/FranklinRemoteSetup.apk" \
    "$FRANKLIN_DIR/FranklinRemoteSetup/FranklinRemoteSetup-prof.txt"
stage_app "tv-ime" \
    "$FRANKLIN_DIR/FranklinTvUiApps/FranklinKeyboard.apk" \
    "$FRANKLIN_DIR/FranklinTvUiApps/FranklinKeyboard-prof.txt"
stage_app "voice-overlay" \
    "$FRANKLIN_DIR/FranklinTvUiApps/FranklinVoiceOverlay.apk" \
    "$FRANKLIN_DIR/FranklinTvUiApps/FranklinVoiceOverlay-prof.txt"

if [ -n "$AAPT2_BIN" ]; then
    echo "==> Verifying FranklinTvSettings.apk critical permissions..."
    PERMS="$("$AAPT2_BIN" dump permissions "$FRANKLIN_DIR/FranklinTvUiApps/FranklinTvSettings.apk")"
    for req in \
        android.permission.MODIFY_PHONE_STATE \
        android.permission.RECOVERY \
        android.permission.HDMI_CEC \
        android.permission.UPDATE_DOMAIN_VERIFICATION_USER_SELECTION \
        android.permission.CHANGE_CONFIGURATION \
        android.permission.GET_ACCOUNTS_PRIVILEGED \
        android.permission.BLUETOOTH_ADVERTISE \
        android.permission.ACCESS_LOCAL_NETWORK; do
        if ! echo "$PERMS" | grep -q "$req"; then
            echo "ERROR: FranklinTvSettings.apk missing required permission: $req" >&2
            exit 1
        fi
    done
    echo "  All critical FranklinTvSettings permissions verified."
fi

echo "==> Done staging tv-ui APKs."
