#!/bin/bash
# Apply the franklin patches to a freshly synced AOSP 17 tree (manifests/snapshot-r6.xml).
# Usage: scripts/apply_patches.sh <aosp tree>     e.g. scripts/apply_patches.sh ~/aosp17
set -euo pipefail
T=${1:?usage: apply_patches.sh <aosp tree>}; P=$(cd "$(dirname "$0")/../patches" && pwd)
K=kernel/platform/kernel-5.15/vendor/amlogic
while read -r patch dir; do
  echo "== $patch -> $dir"
  git -C "$T/$dir" apply --check "$P/$patch" && git -C "$T/$dir" apply "$P/$patch"
done <<MAP
device_amlogic_common.patch          device/amlogic/common
device_amlogic_g12-common.patch      device/amlogic/g12-common
vendor_amlogic_g12-common.patch      vendor/amlogic/g12-common
external_wpa_supplicant_8.patch      external/wpa_supplicant_8
frameworks_base.patch                frameworks/base
frameworks_native.patch              frameworks/native
frameworks_opt_net_wifi.patch        frameworks/opt/net/wifi
hardware_realtek.patch               hardware/realtek
vendor_gapps_tv.patch                vendor/gapps_tv
kernel_common_drivers.patch          $K/common_drivers
kernel_media_modules.patch           $K/media-modules
MAP
# The kernel build expects common_drivers inside the kernel tree as well.
[ -e "$T/$K/kernel/common_drivers" ] || ln -s ../common_drivers "$T/$K/kernel/common_drivers"
echo "patches applied"
