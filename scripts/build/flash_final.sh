#!/bin/bash
# usage: flash_final.sh <super zip>  -- same flow as flash_r2.sh, SUPER ONLY (boot already equals r2, not written).
# Writes nothing else: boot/vbmeta/dtbo/recovery/env are hashed before and after and must be unchanged.
set -euo pipefail
Z="$1"
A="adb ${ADB_SERIAL:+-s $ADB_SERIAL}"   # set ADB_SERIAL if more than one device is connected
ZSHA=$(sha256sum "$Z" | cut -d' ' -f1)
wait_rec() { for i in $(seq 1 60); do $A get-state 2>/dev/null | grep -q recovery && $A shell 'test -e /sbin/twrp -o -e /system/bin/twrp' 2>/dev/null && return 0; sleep 3; done; echo "no recovery"; exit 1; }
hashes() { $A shell 'for p in boot vbmeta dtbo recovery env; do echo "$p $(sha256sum /dev/block/by-name/$p | cut -d" " -f1)"; done'; }
echo "== reboot to recovery"; $A reboot recovery; sleep 20; wait_rec
hashes | tee /tmp/hf_before.txt
$A shell 'ls -l /dev/block/by-name/boot /dev/block/by-name/super'
echo "== format data"; $A shell twrp format data; sleep 3
echo "== push zip"; $A push "$Z" /data/media/0/fl.zip
D=$($A shell sha256sum /data/media/0/fl.zip | cut -d' ' -f1); [ "$D" = "$ZSHA" ] && echo ZIP_SHA_MATCH || { echo "zip sha mismatch"; exit 1; }
echo "== install super"; $A shell twrp install /data/media/0/fl.zip
hashes | tee /tmp/hf_after.txt
diff /tmp/hf_before.txt /tmp/hf_after.txt && echo "boot/vbmeta/dtbo/recovery/env UNCHANGED" || { echo "!!! a protected partition changed - NOT rebooting"; exit 1; }
echo "== format data, reboot"; $A shell twrp format data; sleep 3; $A shell twrp reboot
