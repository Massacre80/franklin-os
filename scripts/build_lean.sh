#!/bin/bash
# PLAN_LEAN Phase 0: clean kernel (no dirty patches) + lean no-GApps super
echo "=== STAGE 1: CLEAN KERNEL BUILD $(date) ==="
cd ~/aosp17/kernel/platform/kernel-5.15
tools/bazel run --config=local //vendor/jio/franklin-build:franklin_dist -- --dist_dir=$HOME/aosp17_work/kdist_franklin
KRC=$?
echo "KERNEL_BUILD_RC=$KRC"
if [ $KRC -ne 0 ]; then echo "KERNEL_BUILD_FAILED"; exit 1; fi
echo "=== STAGE 2: IMPORT KERNEL $(date) ==="
bash ~/aosp17_work/import_kernel.sh
IRC=$?
echo "IMPORT_RC=$IRC"
if [ $IRC -ne 0 ]; then echo "IMPORT_FAILED"; exit 1; fi
cd ~/aosp17
export USE_CCACHE=1 CCACHE_DIR=/home/falcon/.ccache_rom ALLOW_MISSING_DEPENDENCIES=true _JAVA_OPTIONS=-Xmx8g
export JAVA_HOME=/home/falcon/aosp17/prebuilts/jdk/jdk21/linux-x86 ANDROID_JAVA_HOME=/home/falcon/aosp17/prebuilts/jdk/jdk21/linux-x86
source build/envsetup.sh
lunch aosp_franklin-cp4a-userdebug
echo "=== STAGE 3: BOOTIMAGE (clean kernel + FBE-off fstab) $(date) ==="
m -j16 bootimage
BRC=$?
echo "BOOTIMAGE_RC=$BRC"
if [ $BRC -ne 0 ]; then echo "BOOTIMAGE_FAILED"; exit 1; fi
echo "=== STAGE 4: LEAN SUPER (no GApps) $(date) ==="
m -j16 superimage
SRC=$?
echo "SUPER_BUILD_RC=$SRC"
ls -la out/target/product/franklin/boot.img out/target/product/franklin/super.img
echo "=== LEAN_BUILD_DONE $(date) ==="