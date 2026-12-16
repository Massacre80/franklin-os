#!/bin/bash
# Write patches/ from an AOSP tree: for every project in scripts/patch_projects.txt, the full
# difference between its pinned commit and its working tree (edits, local commits, new files).
# Run this after changing AOSP code, then commit patches/. Never edit a patch by hand.
#
# Usage: scripts/export_patches.sh <aosp tree>     e.g. scripts/export_patches.sh ~/aosp17
#
# A changed project that is not in scripts/patch_projects.txt yet is reported by
# scripts/check_sync.sh; add it to the map, then run this again.
set -euo pipefail
T=$(cd "${1:?usage: export_patches.sh <aosp tree>}" && pwd)
source "$(dirname "$0")/lib_tree.sh"

pins=$(pinned_projects)
while read -r patch dir; do
  base=$(awk -v p="$dir" '$1 == p { print $2 }' <<<"$pins")
  [ -n "$base" ] || { echo "!! $dir is not pinned in $(snapshot_manifest)" >&2; exit 1; }
  tmp=$(mktemp)
  project_diff "$T/$dir" "$base" > "$tmp"
  if [ ! -s "$tmp" ]; then
    echo "!! $dir has no changes from $base: remove it from scripts/patch_projects.txt" >&2
    rm -f "$tmp"; exit 1
  fi
  if cmp -s "$tmp" "$PATCH_DIR/$patch"; then
    echo "unchanged  $patch"
    rm -f "$tmp"
  else
    mv "$tmp" "$PATCH_DIR/$patch"
    echo "WRITTEN    $patch"
  fi
done < <(patch_projects)
echo "Now run scripts/check_sync.sh $T, then commit patches/."
