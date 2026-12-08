#!/bin/bash
# Mac -> falcon: sync the franklin device tree (app APKs, ART profiles, build rules) and run the
# incremental super-only build there. The prebuilt kernel stays falcon's copy (never pushed).
# Usage: rom-sync-build.sh [--launcher]   (--launcher: first copy the freshly built release launcher)
set -euo pipefail
R="/Volumes/My files/jistb/JHSD200_DEC2026"; F="$R/franklin-aosp17-base/device/jio/franklin"; L="$R/franklin-nuvio-launcher"
if [ "${1:-}" = "--launcher" ]; then
  cp "$L/app/build/outputs/apk/full/release/app-full-release.apk" "$F/FranklinTvUiApps/FranklinNuvioLauncher.apk"
  cp "$L/app/build/intermediates/combined_art_profile/fullRelease/compileFullReleaseArtProfile/baseline-prof.txt" \
     "$F/FranklinTvUiApps/FranklinNuvioLauncher-prof.txt"
fi
rsync -rc --exclude 'prebuilt/' --exclude 'build/' --exclude '.gradle/' --exclude '.kotlin/' \
  --exclude 'local.properties' --exclude '.DS_Store' "$F/" falcon:aosp17/device/jio/franklin/
ssh falcon 'nohup ~/aosp17_work/build_super.sh > ~/aosp17_work/logs/build_super_latest.out 2>&1 &'
echo "build started on falcon: ~/aosp17_work/logs/build_super_latest.out"
