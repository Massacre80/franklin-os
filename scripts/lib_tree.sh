# Shared by apply_patches.sh, export_patches.sh and check_sync.sh. Source it; don't run it.
# Everything here reads scripts/patch_projects.txt, so the three scripts can never disagree.

FRANKLIN_OS=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
PATCH_DIR=$FRANKLIN_OS/patches
PROJECT_MAP=$FRANKLIN_OS/scripts/patch_projects.txt

# Franklin trees that are copied into the AOSP tree as they are: "<path in this repo> <path in the AOSP tree>".
# Only the franklin folders: other devices (ohm) live beside them in device/jio and vendor/jio,
# in their own Soong namespaces and their own repository, and are none of this one's business.
FRANKLIN_TREES="device/jio/franklin:device/jio/franklin device/lineage:device/lineage vendor/jio/franklin:vendor/jio/franklin kernel/vendor/jio:kernel/platform/kernel-5.15/vendor/jio"

# Markers that are not part of any project, created by apply_patches.sh.
#   .find-ignore: Soong skips the directory (Kleaf kernel tree; dopinder needs LOS-only libcrypto_shim).
FIND_IGNORE_DIRS="kernel/platform/kernel-5.15 device/askey/dopinder vendor/askey/dopinder"
KERNEL_LINK=kernel/platform/kernel-5.15/vendor/amlogic/kernel/common_drivers   # -> ../common_drivers

# Untracked files that are expected inside otherwise clean projects ("<project path>:<file>").
EXPECTED_UNTRACKED="device/askey/dopinder:.find-ignore vendor/askey/dopinder:.find-ignore kernel/platform/kernel-5.15/vendor/amlogic/kernel:common_drivers"

snapshot_manifest() {
    awk '$1 == "snapshot" { print $2 }' "$PROJECT_MAP" | sed "s#^#$FRANKLIN_OS/#"
}

# "<patch file> <project path>" lines.
patch_projects() {
    grep -vE '^\s*(#|$|snapshot )' "$PROJECT_MAP"
}

# "<project path> <pinned revision>" for every project in the snapshot manifest.
pinned_projects() {
    python3 -I - "$(snapshot_manifest)" <<'EOF'
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for p in root.iter("project"):
    print(p.get("path") or p.get("name"), p.get("revision"))
EOF
}

pinned_revision() {   # <project path>
    pinned_projects | awk -v p="$1" '$1 == p { print $2 }'
}

# Print the difference between <base> and the working tree of <dir>: edits, local commits and
# untracked (not ignored) files, as a binary-safe patch. Uses a throwaway index, so the project's
# own index, working tree and history are never touched.
project_diff() {   # <project dir> <base revision>
    local dir=$1 base=$2 idx
    idx=$(mktemp)
    # A copy of the real index keeps its stat cache (fast); "add -A" then records the working tree
    # exactly, whatever was or wasn't staged. Without an index, start from HEAD.
    if ! cp "$(git -C "$dir" rev-parse --path-format=absolute --git-path index)" "$idx" 2>/dev/null; then
        GIT_INDEX_FILE=$idx git -C "$dir" read-tree HEAD
    fi
    GIT_INDEX_FILE=$idx git -C "$dir" add -A .
    GIT_INDEX_FILE=$idx git -C "$dir" diff --cached --binary --full-index "$base"
    local rc=$?
    rm -f "$idx"
    return $rc
}
