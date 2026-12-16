#!/bin/bash
# Franklin AOSP 17: build super.img the same way every time.
#
#   build_super.sh          check the tree against this repository, then build super.img
#   build_super.sh status   show whether a build is running and its progress
#
# Only builds. It never flashes, never touches the box, and never builds or writes
# vbmeta / dtbo / boot / recovery / bootloader / env.
#
# Before building, scripts/check_sync.sh must show that the AOSP tree is exactly
# snapshot manifest + patches/ + the Franklin trees of this repository, so that every build
# can be rebuilt from GitHub. If it isn't, export your changes first:
#     scripts/export_patches.sh ~/aosp17      (AOSP project changes -> patches/)
#     copy Franklin tree changes into this repository, commit, push
# FRANKLIN_ALLOW_UNSYNCED=1 builds anyway, for a quick experiment; package_super_zip.sh then
# refuses to make a release of it.
#
# The result is recorded next to super.img in super.img.source:
#   state=SYNCED      tree == a commit of this repository that is on GitHub (releasable)
#   state=UNCOMMITTED tree == this checkout, but the checkout has uncommitted or unpushed work
#   state=UNSYNCED    tree != this repository (FRANKLIN_ALLOW_UNSYNCED=1)

set -u
source "$(dirname "$(readlink -f "$0")")/env.sh"
LOG_DIR=$HOME/build_logs
LOCK=$HOME/.franklin_build.lock

build_running() {
    pgrep -x soong_ui >/dev/null || pgrep -x ninja >/dev/null
}

if [ "${1:-}" = "status" ]; then
    if build_running; then echo "Build RUNNING"; else echo "No build running"; fi
    LATEST=$LOG_DIR/latest.log
    if [ -e "$LATEST" ]; then
        echo "Log: $(readlink -f "$LATEST")"
        tail -c 4000 "$LATEST" | tr '\r' '\n' | grep -oE '\[ *[0-9]+% [0-9]+/[0-9]+\]' | tail -1
        grep -aE '#### |BUILD RESULT' "$LATEST" | tail -2
    fi
    ls -la --time-style=+%F_%T "$PRODUCT_OUT/super.img" 2>/dev/null
    cat "$PRODUCT_OUT/super.img.source" 2>/dev/null
    exit 0
fi

exec 9>"$LOCK"
if ! flock -n 9; then
    echo "Another build_super.sh is running. Use: $0 status" >&2
    exit 1
fi
if build_running; then
    echo "A soong/ninja build is already running in $TREE. Not starting another." >&2
    exit 1
fi

mkdir -p "$LOG_DIR"
STAMP=$(date +%Y%m%d_%H%M%S)
LOG=$LOG_DIR/super_$STAMP.log
ln -sfn "$LOG" "$LOG_DIR/latest.log"
: > "$LOG"

# 1. Is the tree what this repository says?
franklin_check_source "$LOG" || exit 3

# 2. Build, in a clean subshell with exactly the shared environment.
(
    franklin_lunch || exit 1
    echo "=== $(date '+%F %T') building: $TARGET_PRODUCT-$TARGET_BUILD_VARIANT ==="
    m -j16 superimage
) >> "$LOG" 2>&1
RC=$?

{
    echo "=== $(date '+%F %T') BUILD RESULT: exit $RC ==="
    if [ $RC -eq 0 ] && [ -f "$PRODUCT_OUT/super.img" ]; then
        ls -la --time-style=+%F_%T "$PRODUCT_OUT/super.img"
        franklin_record_source "$STAMP"
    fi
} | tee -a "$LOG"
exit $RC
