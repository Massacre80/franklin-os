#!/bin/bash
# Sign a test APK with the ROM platform key (public AOSP test key, cert sha256 c8a2e9bc..2ab8)
# so `adb install -r` can update a platform-signed system app for testing.
# Undo on the box: adb shell pm uninstall-system-updates <package>
# Usage: sign_platform_test.sh <in.apk> <out.apk>
set -euo pipefail
T=~/aosp17; S=$T/build/make/target/product/security
export PATH=$T/prebuilts/jdk/jdk21/linux-x86/bin:$PATH
tmp=$(mktemp --suffix=.apk)
$T/prebuilts/sdk/tools/linux/bin/zipalign -f -p 4 "$1" "$tmp"
java -jar $T/prebuilts/sdk/tools/linux/lib/apksigner.jar sign --key $S/platform.pk8 --cert $S/platform.x509.pem --out "$2" "$tmp"
rm -f "$tmp"
java -jar $T/prebuilts/sdk/tools/linux/lib/apksigner.jar verify --print-certs "$2" | grep -m1 "SHA-256"
