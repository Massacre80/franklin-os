#!/bin/bash
# Sign an app APK with this ROM's own platform release key (~/.android-certs/platform), so that
# `adb install -r` can update the copy in the signed ROM without a flash. Runs on falcon.
# Undo on the box: adb shell pm uninstall-system-updates <package>
# Usage: sign_app_update.sh <in.apk> <out.apk>      (sign_platform_test.sh is for test-key ROMs)
set -euo pipefail
T=~/aosp17; K=~/.android-certs/platform
export PATH=$T/prebuilts/jdk/jdk21/linux-x86/bin:$PATH
tmp=$(mktemp --suffix=.apk); trap 'rm -f "$tmp"' EXIT
$T/prebuilts/sdk/tools/linux/bin/zipalign -f -p 4 "$1" "$tmp"
java -jar $T/prebuilts/sdk/tools/linux/lib/apksigner.jar sign --key $K.pk8 --cert $K.x509.pem --out "$2" "$tmp"
got=$(java -jar $T/prebuilts/sdk/tools/linux/lib/apksigner.jar verify --print-certs "$2" | grep -m1 -oE '[0-9a-f]{64}')
want=$(openssl x509 -in $K.x509.pem -outform der | sha256sum | cut -c1-64)
[ "$got" = "$want" ] || { echo "wrong signer: $got" >&2; exit 1; }
echo "signed: $2 ($got)"
