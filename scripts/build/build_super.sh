#!/bin/bash
# Incremental franklin build: super.img ONLY (system/system_ext/product/vendor/... -> super).
# Same environment as build_full.sh (no ccache/JAVA env) so the build stays incremental.
# Never builds or packages boot/vbmeta/dtbo/recovery/bootloader. Retries on OOM/kill.
LOG=~/aosp17_work/logs/super_$(date +%Y%m%d_%H%M%S); mkdir -p ~/aosp17_work/logs
echo $$ > ~/aosp17_work/build_super.pid
cd ~/aosp17
source build/envsetup.sh >/dev/null
lunch aosp_franklin-cp4a-userdebug > $LOG.lunch 2>&1 || { echo BUILD_RESULT=LUNCH_FAIL; exit 1; }
n=0
for j in 16 16 10; do
  n=$((n+1)); echo "=== attempt $n -j$j $(date)"
  m -k -j$j superimage > $LOG.try$n 2>&1; rc=$?
  tail -3 $LOG.try$n
  echo "=== attempt $n rc=$rc $(date)"
  if [ $rc -eq 0 ]; then ls -la out/target/product/franklin/super.img; echo BUILD_RESULT=OK; exit 0; fi
  if grep -qE "^FAILED:" $LOG.try$n && ! grep -qiE "Killed|signal: killed|exit=137|out of memory|Cannot allocate" $LOG.try$n; then
    grep -E -A12 "^FAILED:" $LOG.try$n | head -60; echo BUILD_RESULT=COMPILE_ERROR; exit 2
  fi
done
echo BUILD_RESULT=FAILED_AFTER_RETRIES; exit 3
