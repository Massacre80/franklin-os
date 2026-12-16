#!/bin/bash
# Franklin AOSP 17: build super.img on falcon, the same way every time.
#
#   ~/build_super.sh          build super.img (refuses if a build is already running)
#   ~/build_super.sh status   show whether a build is running and its progress
#
# Only builds. It never flashes, never touches the box, and never writes
# vbmeta / dtbo / boot / recovery / bootloader / env.
#
# The environment below is fixed on purpose: changing any variable Soong tracks
# (e.g. ALLOW_MISSING_DEPENDENCIES) makes the next build regenerate and rebuild
# most of the tree instead of the few hundred steps an incremental build needs.

set -u

TREE=/home/falcon/aosp17
PRODUCT_OUT=$TREE/out/target/product/franklin
LOG_DIR=/home/falcon/build_logs
LOCK=/home/falcon/.franklin_build.lock

build_running() {
    pgrep -x soong_ui >/dev/null || pgrep -x ninja >/dev/null
}

if [ "${1:-}" = "status" ]; then
    if build_running; then
        echo "Build RUNNING"
    else
        echo "No build running"
    fi
    LATEST=$LOG_DIR/latest.log
    if [ -e "$LATEST" ]; then
        echo "Log: $(readlink -f "$LATEST")"
        tail -c 4000 "$LATEST" | tr '\r' '\n' | grep -oE '\[ *[0-9]+% [0-9]+/[0-9]+\]' | tail -1
        grep -aE '#### |BUILD RESULT' "$LATEST" | tail -2
    fi
    ls -la --time-style=+%F_%T "$PRODUCT_OUT/super.img" 2>/dev/null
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

# Run the build in a clean subshell with exactly this environment.
(
    unset ALLOW_MISSING_DEPENDENCIES
    cd "$TREE" || exit 1
    export USE_CCACHE=1
    export CCACHE_DIR=/home/falcon/.ccache_rom
    export _JAVA_OPTIONS=-Xmx8g
    export JAVA_HOME=$TREE/prebuilts/jdk/jdk21/linux-x86
    export ANDROID_JAVA_HOME=$JAVA_HOME
    source build/envsetup.sh >/dev/null
    lunch aosp_franklin-cp4a-userdebug || exit 1
    export JAVA_HOME=$TREE/prebuilts/jdk/jdk21/linux-x86
    export ANDROID_JAVA_HOME=$JAVA_HOME
    echo "=== $(date '+%F %T') building: $TARGET_PRODUCT-$TARGET_BUILD_VARIANT ==="
    m -j16 superimage
) > "$LOG" 2>&1
RC=$?

{
    echo "=== $(date '+%F %T') BUILD RESULT: exit $RC ==="
    if [ $RC -eq 0 ] && [ -f "$PRODUCT_OUT/super.img" ]; then
        ls -la --time-style=+%F_%T "$PRODUCT_OUT/super.img"
        (cd "$PRODUCT_OUT" && sha256sum super.img | tee super.img.sha256)
    fi
} | tee -a "$LOG"
exit $RC
