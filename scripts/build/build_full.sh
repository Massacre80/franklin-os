#!/bin/bash
# AOSP 17 franklin full build: default images only (boot, system/vendor/... -> super). NO otapackage, NO dist.
echo $$ > ~/aosp17_work/build_full.pid
# Same environment and source check as build_super.sh (env.sh): switching scripts must not force a
# full rebuild, and every build records what it was built from.
mkdir -p ~/aosp17_work/logs
source "$(dirname "$(readlink -f "$0")")/env.sh"
STAMP=$(date +%Y%m%d_%H%M%S)
franklin_check_source ~/aosp17_work/logs/check_$STAMP.log || { echo BUILD_RESULT=NOT_IN_SYNC; exit 4; }
franklin_lunch > ~/aosp17_work/logs/lunch.log 2>&1 || { echo BUILD_RESULT=LUNCH_FAIL; exit 1; }
n=0
for j in 38 38 24 16; do
  n=$((n+1))
  echo "=== attempt $n -j$j $(date)"
  m -k -j$j > ~/aosp17_work/logs/build_try$n.log 2>&1   # -k: keep going, report all errors at once
  rc=$?
  tail -5 ~/aosp17_work/logs/build_try$n.log
  echo "=== attempt $n rc=$rc disk=$(df -h ~ | tail -1 | awk "{print \$4}") $(date)"
  if [ $rc -eq 0 ]; then franklin_record_source "$STAMP"; echo BUILD_RESULT=OK; exit 0; fi
  # stop retrying on real compile errors (not OOM/kill)
  if grep -qE "^FAILED:" ~/aosp17_work/logs/build_try$n.log && ! grep -qiE "Killed|signal: killed|exit=137|out of memory|Cannot allocate" ~/aosp17_work/logs/build_try$n.log; then
    echo BUILD_RESULT=COMPILE_ERROR; exit 2
  fi
done
echo BUILD_RESULT=FAILED_AFTER_RETRIES; exit 3
