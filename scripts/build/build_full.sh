#!/bin/bash
# AOSP 17 franklin full build: default images only (boot, system/vendor/... -> super). NO otapackage, NO dist.
echo $$ > ~/aosp17_work/build_full.pid
cd ~/aosp17
source build/envsetup.sh >/dev/null
lunch aosp_franklin-cp4a-userdebug > ~/aosp17_work/logs/lunch.log 2>&1 || { echo BUILD_RESULT=LUNCH_FAIL; exit 1; }
n=0
for j in 38 38 24 16; do
  n=$((n+1))
  echo "=== attempt $n -j$j $(date)"
  m -k -j$j > ~/aosp17_work/logs/build_try$n.log 2>&1   # -k: keep going, report all errors at once
  rc=$?
  tail -5 ~/aosp17_work/logs/build_try$n.log
  echo "=== attempt $n rc=$rc disk=$(df -h ~ | tail -1 | awk "{print \$4}") $(date)"
  if [ $rc -eq 0 ]; then echo BUILD_RESULT=OK; exit 0; fi
  # stop retrying on real compile errors (not OOM/kill)
  if grep -qE "^FAILED:" ~/aosp17_work/logs/build_try$n.log && ! grep -qiE "Killed|signal: killed|exit=137|out of memory|Cannot allocate" ~/aosp17_work/logs/build_try$n.log; then
    echo BUILD_RESULT=COMPILE_ERROR; exit 2
  fi
done
echo BUILD_RESULT=FAILED_AFTER_RETRIES; exit 3
