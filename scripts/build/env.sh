# Shared by build_full.sh and build_super.sh. Source it; don't run it. Run the build scripts from
# the franklin-os checkout (they find it from their own path); the AOSP tree is $TREE (~/aosp17).
#
# The environment is fixed on purpose: changing a variable Soong tracks (e.g.
# ALLOW_MISSING_DEPENDENCIES) makes the next build regenerate and rebuild most of the tree instead
# of a few hundred steps. Both scripts use exactly this, so switching between them costs nothing.

TREE=${TREE:-$HOME/aosp17}
PRODUCT_OUT=$TREE/out/target/product/franklin
FRANKLIN_OS=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)

franklin_lunch() {
    unset ALLOW_MISSING_DEPENDENCIES
    export USE_CCACHE=1
    export CCACHE_DIR=$HOME/.ccache_rom
    export _JAVA_OPTIONS=-Xmx8g
    export JAVA_HOME=$TREE/prebuilts/jdk/jdk21/linux-x86
    export ANDROID_JAVA_HOME=$JAVA_HOME
    cd "$TREE" || return 1
    source build/envsetup.sh >/dev/null
    # userdebug for development; build_release.sh sets user.
    lunch aosp_franklin-cp4a-${FRANKLIN_VARIANT:-userdebug} || return 1
    # lunch resets these; set them again.
    export JAVA_HOME=$TREE/prebuilts/jdk/jdk21/linux-x86
    export ANDROID_JAVA_HOME=$JAVA_HOME
}

# Before a build: is $TREE exactly what franklin-os describes? (scripts/check_sync.sh)
# Sets FRANKLIN_STATE and FRANKLIN_COMMIT. Returns 1 if the build must not start.
#   SYNCED      tree == a commit of franklin-os that is on GitHub (releasable)
#   UNCOMMITTED tree == this checkout, but it has uncommitted or unpushed work
#   UNSYNCED    tree != franklin-os; only with FRANKLIN_ALLOW_UNSYNCED=1, never releasable
franklin_check_source() {   # <log file>
    local log=$1
    FRANKLIN_COMMIT=$(git -C "$FRANKLIN_OS" rev-parse HEAD 2>/dev/null)
    echo "=== $(date '+%F %T') checking $TREE against $FRANKLIN_OS ===" | tee -a "$log"
    if "$FRANKLIN_OS/scripts/check_sync.sh" "$TREE" >> "$log" 2>&1; then
        git -C "$FRANKLIN_OS" fetch -q origin 2>/dev/null
        if [ -z "$(git -C "$FRANKLIN_OS" status --porcelain)" ] &&
           [ -n "$(git -C "$FRANKLIN_OS" branch -r --contains "$FRANKLIN_COMMIT" 2>/dev/null)" ]; then
            FRANKLIN_STATE=SYNCED
        else
            FRANKLIN_STATE=UNCOMMITTED
        fi
    else
        FRANKLIN_STATE=UNSYNCED
        grep -E '^(MISMATCH|            )' "$log" | head -30
        if [ "${FRANKLIN_ALLOW_UNSYNCED:-0}" != 1 ]; then
            echo "NOT BUILDING: $TREE is not in sync with $FRANKLIN_OS (details: $log)." >&2
            echo "Export the changes (scripts/export_patches.sh, copy Franklin tree edits), commit, push." >&2
            return 1
        fi
        echo "FRANKLIN_ALLOW_UNSYNCED=1: building anyway. This build cannot be released." | tee -a "$log"
    fi
    echo "source: state=$FRANKLIN_STATE commit=$FRANKLIN_COMMIT" | tee -a "$log"
    rm -f "$PRODUCT_OUT/super.img.source"
}

# After a successful build: record what super.img was built from (package_super_zip.sh reads it).
franklin_record_source() {   # <build stamp>
    local sha
    sha=$(cd "$PRODUCT_OUT" && sha256sum super.img | tee super.img.sha256 | cut -c1-64)
    printf 'state=%s\ncommit=%s\nsuper_sha256=%s\nbuilt=%s\n' \
        "$FRANKLIN_STATE" "$FRANKLIN_COMMIT" "$sha" "$1" | tee "$PRODUCT_OUT/super.img.source"
}
