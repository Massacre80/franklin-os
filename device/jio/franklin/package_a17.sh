#!/bin/bash
# Package AOSP 17 franklin: (1) TWRP zip that writes ONLY super, (2) separate boot.img. Nothing else.
set -euo pipefail
T=~/aosp17; O=$T/out/target/product/franklin; F=$T/device/jio/franklin
D=$(date +%Y%m%d); REL=~/aosp17_work/release_$D; Z=/tmp/franklin_a17_zip
[ -s $O/super.img ] && [ -s $O/boot.img ] || { echo "ERROR: build outputs missing"; exit 1; }
rm -rf $Z $REL; mkdir -p $Z/META-INF/com/google/android $REL
cp $F/flash-zip/META-INF/com/google/android/update-binary $F/flash-zip/META-INF/com/google/android/updater-script $Z/META-INF/com/google/android/
chmod 755 $Z/META-INF/com/google/android/update-binary
cp $O/super.img $Z/super.img
(cd $Z && sha256sum super.img > sha256sums.txt)
(cd $Z && zip -0 -qr $REL/franklin-aosp17-tv-$D-super.zip META-INF super.img sha256sums.txt)
cp $O/boot.img $REL/franklin-aosp17-boot-$D.img
# safety: the zip must contain exactly one image, super.img
n=$(unzip -l $REL/franklin-aosp17-tv-$D-super.zip | grep -cE "\.img$"); s=$(unzip -l $REL/franklin-aosp17-tv-$D-super.zip | grep -cE " super\.img$")
[ "$n" = 1 ] && [ "$s" = 1 ] || { echo "SAFETY FAIL: zip image list wrong"; exit 2; }
ls $REL | grep -iE "vbmeta|dtbo|recovery|bootloader" && { echo "SAFETY FAIL"; exit 3; } || true
cp $F/PATCHES_A17.md $REL/
(cd $REL && sha256sum *.zip *.img > SHA256SUMS.txt)
rm -rf $Z
echo "== $REL"; ls -la $REL; cat $REL/SHA256SUMS.txt
