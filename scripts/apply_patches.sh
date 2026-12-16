#!/bin/bash
# Apply the franklin patches to a freshly synced AOSP 17 tree (synced to the snapshot manifest
# named in scripts/patch_projects.txt), and create the markers that belong to no project.
# Usage: scripts/apply_patches.sh <aosp tree>     e.g. scripts/apply_patches.sh ~/aosp17
set -euo pipefail
T=$(cd "${1:?usage: apply_patches.sh <aosp tree>}" && pwd)
source "$(dirname "$0")/lib_tree.sh"

while read -r patch dir; do
  echo "== $patch -> $dir"
  git -C "$T/$dir" apply --check "$PATCH_DIR/$patch" && git -C "$T/$dir" apply "$PATCH_DIR/$patch"
done < <(patch_projects)

for d in $FIND_IGNORE_DIRS; do
  [ -d "$T/$d" ] && touch "$T/$d/.find-ignore"
done
# The kernel build expects common_drivers inside the kernel tree as well.
[ -e "$T/$KERNEL_LINK" ] || ln -s ../common_drivers "$T/$KERNEL_LINK"
echo "patches applied"
