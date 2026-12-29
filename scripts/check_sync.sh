#!/bin/bash
# Check that an AOSP tree is exactly what this repository describes, so a build of it can be
# rebuilt from GitHub:
#   1. every project in scripts/patch_projects.txt = its pinned commit + patches/<file>, byte for byte
#   2. every other project in the snapshot manifest is at its pinned commit, with no changes
#   3. the Franklin trees (device/jio/franklin, device/lineage, vendor/jio/franklin, kernel/vendor/jio) are identical
#   4. the .find-ignore markers and the kernel common_drivers link exist
# Read-only: it never changes the tree.
#
# Usage: scripts/check_sync.sh <aosp tree>        exit 0 = in sync, 1 = not in sync
set -uo pipefail
T=$(cd "${1:?usage: check_sync.sh <aosp tree>}" && pwd)
source "$(dirname "$0")/lib_tree.sh"

fail=0
bad() { echo "MISMATCH  $*"; fail=1; }

pins=$(pinned_projects)
mapped=$(patch_projects | awk '{ print $2 }')

# 1. Patched projects.
while read -r patch dir; do
  base=$(awk -v p="$dir" '$1 == p { print $2 }' <<<"$pins")
  if [ -z "$base" ]; then bad "$dir: not pinned in the snapshot manifest"; continue; fi
  if [ ! -f "$PATCH_DIR/$patch" ]; then bad "$dir: patches/$patch is missing"; continue; fi
  if project_diff "$T/$dir" "$base" | cmp -s - "$PATCH_DIR/$patch"; then
    echo "ok        $dir (patches/$patch)"
  else
    bad "$dir: tree differs from pinned + patches/$patch (run scripts/export_patches.sh $T)"
  fi
done < <(patch_projects)

# 2. Every other project: pinned commit, clean.
check_project() {   # <tree> <path> <pin> <expected untracked list>
  local d=$1/$2 head extra
  [ -d "$d" ] || { echo "MISMATCH  $2: missing"; return; }
  head=$(git -C "$d" rev-parse HEAD 2>/dev/null)
  [ "$head" = "$3" ] || { echo "MISMATCH  $2: at $head, pinned $3"; return; }
  if ! git -C "$d" cat-file -e "HEAD^{commit}" 2>/dev/null; then
    return   # objects pruned locally (some clone-depth=1 prebuilts): only the commit id can be checked
  fi
  extra=$(git -C "$d" status --porcelain --untracked-files=normal 2>&1 | while IFS= read -r line; do
    f=${line#?? }
    case " $4 " in *" $2:$f "*) ;; *) echo "$line" ;; esac
  done)
  [ -z "$extra" ] || echo "MISMATCH  $2: local changes not in patches/ (add it to scripts/patch_projects.txt):
$(sed 's/^/            /' <<<"$extra" | head -10)"
}
export -f check_project
others=$(awk 'NR == FNR { m[$1]; next } !($1 in m)' <(echo "$mapped") <(echo "$pins"))
out=$(xargs -P 8 -L 1 bash -c 'check_project "$0" "$1" "$2" "$3"' "$T" <<<"$(awk -v e="$EXPECTED_UNTRACKED" '{ print $1, $2, "\""e"\"" }' <<<"$others")" 2>&1)
if [ -n "$out" ]; then echo "$out"; fail=1; fi
echo "ok        $(wc -l <<<"$others") other projects at their pinned commits$([ -n "$out" ] && echo ' (except the above)')"

# 3. Franklin trees.
for pair in $FRANKLIN_TREES; do
  src=$FRANKLIN_OS/${pair%%:*}; dst=$T/${pair#*:}
  diffs=$(rsync -rlcn --delete --itemize-changes \
            --exclude build/ --exclude .gradle/ --exclude .kotlin/ --exclude .idea/ --exclude '*.iml' \
            --exclude local.properties --exclude '._*' --exclude .DS_Store \
            "$src/" "$dst/" 2>&1 | grep -v '/$')
  if [ -n "$diffs" ]; then
    bad "${pair#*:} differs from this repository (< = only/newer here, *deleting = only in the tree):"
    sed 's/^/            /' <<<"$diffs" | head -20
  else
    echo "ok        ${pair#*:}"
  fi
done

# 4. Markers.
for d in $FIND_IGNORE_DIRS; do
  [ -e "$T/$d/.find-ignore" ] || bad "$d/.find-ignore is missing (scripts/apply_patches.sh creates it)"
done
[ "$(readlink "$T/$KERNEL_LINK" 2>/dev/null)" = ../common_drivers ] || bad "$KERNEL_LINK -> ../common_drivers is missing"

if [ $fail = 0 ]; then
  echo "IN SYNC: $T matches $(git -C "$FRANKLIN_OS" rev-parse --short HEAD 2>/dev/null) + $(basename "$(snapshot_manifest)")"
else
  echo "NOT IN SYNC: a build of $T could not be rebuilt from this repository."
fi
exit $fail
