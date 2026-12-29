#!/bin/bash
# Franklin AOSP 17: the stable release build (user variant), as unsigned target files.
#
#   build_release.sh        check the tree against this repository, then build target_files + otatools
#   Next: sign_release.sh   signs everything with the release keys and makes super.img
#
# Only builds. It never flashes and never touches the box.
set -u
source "$(dirname "$(readlink -f "$0")")/env.sh"
export FRANKLIN_VARIANT=user
LOG_DIR=$HOME/build_logs
exec 9>"$HOME/.franklin_build.lock"
flock -n 9 || { echo "Another Franklin build is running." >&2; exit 1; }
if pgrep -x soong_ui >/dev/null || pgrep -x ninja >/dev/null; then echo "A build is already running in $TREE." >&2; exit 1; fi

mkdir -p "$LOG_DIR"
STAMP=$(date +%Y%m%d_%H%M%S)
LOG=$LOG_DIR/release_$STAMP.log
ln -sfn "$LOG" "$LOG_DIR/latest.log"; : > "$LOG"
franklin_check_source "$LOG" || exit 3
(
    franklin_lunch || exit 1
    [ "$TARGET_BUILD_VARIANT" = user ] || exit 1
    echo "=== $(date '+%F %T') building: $TARGET_PRODUCT-$TARGET_BUILD_VARIANT ==="
    m -j16 target-files-package otatools
) >> "$LOG" 2>&1
RC=$?
{
    echo "=== $(date '+%F %T') BUILD RESULT: exit $RC ==="
    if [ $RC -eq 0 ]; then
        TF=$(ls -t "$PRODUCT_OUT"/obj/PACKAGING/target_files_intermediates/*target_files*.zip | head -1)
        printf 'state=%s\ncommit=%s\nbuilt=%s\ntarget_files=%s\n' "$FRANKLIN_STATE" "$FRANKLIN_COMMIT" "$STAMP" "$TF" | tee "$PRODUCT_OUT/release.source"
    fi
} | tee -a "$LOG"
exit $RC
