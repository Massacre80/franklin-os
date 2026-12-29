#!/bin/bash
# Sign the target files of build_release.sh with the release keys, make super.img, check every signature.
#
#   sign_release.sh         result: ~/aosp17_work/signed/<build stamp>/super.img
#
# Keys: ~/.android-certs (apps) and ~/.android-certs/apex (one pair per APEX, made here on first
# use). KEEP A BACKUP: an update signed with other keys can't be installed over this ROM.
# Google's apps keep Google's own signatures (PRESIGNED). Never flashes, never touches the box,
# never writes vbmeta / dtbo / boot / recovery / bootloader / env.
set -euo pipefail
source "$(dirname "$(readlink -f "$0")")/env.sh"
CERTS=$HOME/.android-certs; APEX=$CERTS/apex
SRC=$PRODUCT_OUT/release.source
[ -f "$SRC" ] || { echo "Run build_release.sh first." >&2; exit 1; }
STAMP=$(sed -n 's/^built=//p' "$SRC"); TF=$(sed -n 's/^target_files=//p' "$SRC")
OUT=$HOME/aosp17_work/signed/$STAMP; mkdir -p "$OUT"
cd "$TREE"
export PATH=$TREE/out/host/linux-x86/bin:$TREE/prebuilts/jdk/jdk21/linux-x86/bin:$PATH
SEC=build/make/target/product/security

# 1. A release key pair for every APEX that isn't already signed by its maker.
umask 077; mkdir -p "$APEX"
SUBJ=$(openssl x509 -in "$CERTS/platform.x509.pem" -noout -subject -nameopt compat | sed 's/^subject= *//')
make_cert() {   # <path without extension>: a certificate + private key, unless it is already there
    [ ! -s "$1.pk8" ] || [ ! -s "$1.x509.pem" ] || return 0
    local t; t=$(mktemp); openssl genrsa -out "$t" 4096 2>/dev/null
    openssl req -new -x509 -sha256 -key "$t" -out "$1.x509.pem" -days 10000 -subj "$SUBJ"
    openssl pkcs8 -in "$t" -topk8 -outform DER -out "$1.pk8" -nocrypt; rm -f "$t"
}
ARGS=()
while read -r name; do
    k=$APEX/${name%.*}
    [ -s "$k.pem" ] || { openssl genrsa -out "$k.pem.tmp" 4096 2>/dev/null; mv "$k.pem.tmp" "$k.pem"; }
    make_cert "$k"
    ARGS+=(--extra_apks "$name=$k" --extra_apex_payload_key "$name=$k.pem")
done < <(unzip -p "$TF" META/apexkeys.txt | grep -v 'container_certificate="PRESIGNED"' | sed -n 's/^name="\([^"]*\)".*/\1/p' | sort -u)
echo "APEX keys: $((${#ARGS[@]} / 4))"

# 2. Sign everything, then build the images again from the signed files.
#    Apps inside the APEXes (Bluetooth, Wi-Fi, permissions...) have certificates of their own.
for k in bluetooth nfc; do ARGS+=(-k "$SEC/$k=$CERTS/$k"); done
mkdir -p "$CERTS/modules"
fp() { openssl x509 -in "$1" -outform der | sha256sum; }
while read -r c; do
    # A copy of a standard certificate (Bluetooth's) must get the same release key as the original:
    # SELinux picks the app's domain by that certificate (mac_permissions.xml), or it can't start.
    k=; for s in bluetooth media networkstack nfc platform sdk_sandbox shared; do
        [ "$(fp "$c.x509.pem")" != "$(fp "$SEC/$s.x509.pem")" ] || k=$CERTS/$s
    done
    [ -n "$k" ] || { k=$CERTS/modules/$(basename "$c"); make_cert "$k"; }
    ARGS+=(-k "$c=$k")
done < <(unzip -p "$TF" META/apkcerts.txt | grep -oP ' certificate="\K(packages|frameworks|system)/[^"]*(?=\.x509\.pem")' | grep -viE '(^|/)[^/]*tests?(/|$)|testapp|_test|rangingtestapp' | sort -u)
rm -f "$OUT/signed-target_files.zip" "$OUT/super.img"
sign_target_files_apks -o -d "$CERTS" "${ARGS[@]}" "$TF" "$OUT/signed-target_files.zip"
build_super_image "$OUT/signed-target_files.zip" "$OUT/super.img"
cp "$SRC" "$OUT/source.txt"
(cd "$OUT" && sha256sum super.img | tee super.img.sha256)

# 3. Check the result.
python3 "$FRANKLIN_OS/scripts/build/check_signatures.py" "$OUT/signed-target_files.zip" "$TREE" "$CERTS" "$TF"
