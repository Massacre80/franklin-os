#!/bin/bash
# Package super.img as a TWRP zip exactly like the Dec 7 release: the Dec 5 installer from
# device/jio/franklin/flash-zip (META-INF update-binary + updater-script, unchanged), super.img, sha256sums.txt. Super only.
set -euo pipefail
TAG=${1:?usage: package_super_zip.sh <tag>}
O=~/aosp17/out/target/product/franklin; R=~/aosp17_work/release_$TAG; INST=~/aosp17/device/jio/franklin/flash-zip   # the Dec 5 installer, kept in the device tree
Z=$R/franklin-aosp17-tv-$TAG-super.zip
# Only a build of a tree that is exactly a pushed commit of franklin-os can be released
# (build_super.sh records that in super.img.source). Tags ending in -test skip this.
SRC=$O/super.img.source
SHA=$(sha256sum $O/super.img | cut -c1-64)
if ! grep -qx "state=SYNCED" $SRC 2>/dev/null || ! grep -qx "super_sha256=$SHA" $SRC; then
  case $TAG in
    *-test) echo "WARNING: $TAG is a test package: super.img is not a SYNCED build of franklin-os." ;;
    *) echo "REFUSING: super.img is not a SYNCED build of franklin-os:"; cat $SRC 2>/dev/null || echo "  (no $SRC)"
       echo "Build it with build_super.sh from a pushed commit, or use a tag ending in -test."; exit 6 ;;
  esac
fi
rm -rf $R/stage; mkdir -p $R/stage; cd $R/stage
cp -r $INST/META-INF .
ln -s $O/super.img super.img
sha256sum $O/super.img | awk "{print \$1\"  super.img\"}" > sha256sums.txt
rm -f $Z; zip -q -X -6 $Z META-INF/com/google/android/update-binary META-INF/com/google/android/updater-script super.img sha256sums.txt
# safety: exactly one image (super.img), nothing boot/vbmeta/dtbo/recovery/bootloader
n=$(unzip -l $Z | grep -cE "\.img$"); s=$(unzip -l $Z | grep -cE " super\.img$")
[ "$n" = 1 ] && [ "$s" = 1 ] || { echo "SAFETY FAIL: image list"; exit 2; }
unzip -l $Z | grep -iE "vbmeta|dtbo|recovery|bootloader|boot\.img|env" && { echo "SAFETY FAIL: forbidden entry"; exit 3; } || true
[ "$(sha256sum < $INST/META-INF/com/google/android/update-binary)" = "$(unzip -p $Z META-INF/com/google/android/update-binary | sha256sum)" ] || { echo "SAFETY FAIL: installer changed"; exit 4; }
[ "$(unzip -p $Z super.img | sha256sum | cut -c1-64)" = "$(cut -c1-64 $R/stage/sha256sums.txt)" ] || { echo "SAFETY FAIL: super hash"; exit 5; }
unzip -t $Z | tail -1
cp $SRC $R/super.img.source 2>/dev/null || true
cd $R; sha256sum $(basename $Z) > $(basename $Z).sha256
unzip -l $Z; cat $(basename $Z).sha256; echo "super.img sha256: $(cut -c1-64 stage/sha256sums.txt)"
