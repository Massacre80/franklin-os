#!/usr/bin/env python3
"""Drive a newly connected display at its best mode unless the user pinned one.

Edits frameworks/base/services/core/java/com/android/server/display/LocalDisplayAdapter.java.

Stock behaviour: with no user-preferred mode, the default mode is whatever mode is active when
the display appears (or the composer's system-preferred mode when the preference is cleared).
On Amlogic that is the HWC best-mode policy, which only ranks CEA (TV) timings: a QHD monitor
whose native 2560x1440p60 is a VESA timing came up at 1080p60, and a 4K TV could come up at a
30 Hz mode.

With this change the default mode becomes the best supported mode: largest picture at >= 50 Hz,
then the refresh rate closest to 60 Hz (60 before 59.94 before 50). It is applied when a display
is first seen, when hotplug brings new modes, when the old default disappears, and when the user
clears the preferred mode (Settings > Resolution > Best available). A user-preferred mode still
wins while the connected display supports it. Keep the rule in sync with
SystemTelemetry.bestMode in tv-settings.

Usage: apply_auto_best_mode.py <aosp root>   (idempotent)
"""
import pathlib
import sys

MARK = "Franklin: best available mode"

HELPERS = '''
        // Franklin: best available mode. Largest picture at >= 50 Hz, then the rate closest to
        // 60 Hz. Used as the default mode whenever the user has not pinned one.
        private DisplayModeRecord findBestModeRecordLocked() {
            DisplayModeRecord best = null;
            for (int i = 0; i < mSupportedModes.size(); i++) {
                DisplayModeRecord record = mSupportedModes.valueAt(i);
                Display.Mode mode = record.mMode;
                if (mode.getParentModeId() != INVALID_MODE_ID || mode.getRefreshRate() < 49.5f) {
                    continue;
                }
                if (best == null || isBetterDefaultMode(mode, best.mMode)) {
                    best = record;
                }
            }
            return best;
        }

        private static boolean isBetterDefaultMode(Display.Mode a, Display.Mode b) {
            long areaA = (long) a.getPhysicalWidth() * a.getPhysicalHeight();
            long areaB = (long) b.getPhysicalWidth() * b.getPhysicalHeight();
            if (areaA != areaB) {
                return areaA > areaB;
            }
            return Math.abs(a.getRefreshRate() - 60f) < Math.abs(b.getRefreshRate() - 60f);
        }

        /** Sets the default mode to the best available one; false if there is none. */
        private boolean useBestModeAsDefaultLocked() {
            DisplayModeRecord best = findBestModeRecordLocked();
            if (best == null) {
                return false;
            }
            for (SurfaceControl.DisplayMode sfMode : mSfDisplayModes) {
                if (best.hasMatchingMode(sfMode)) {
                    mDefaultModeId = best.mMode.getModeId();
                    mDefaultModeGroup = sfMode.group;
                    Slog.i(TAG, "Default mode: best available " + best.mMode);
                    return true;
                }
            }
            return false;
        }
'''

DEFAULT_BLOCK_OLD = '''            // For a new display, we need to initialize the default mode ID.
            if (mDefaultModeId == INVALID_MODE_ID) {
                mDefaultModeId = activeRecord.mMode.getModeId();
                mDefaultModeGroup = mActiveSfDisplayMode.group;
                mActiveRenderFrameRate = renderFrameRate;
            } else if (modesAdded && activeModeChanged) {
                Slog.d(TAG, "New display modes are added and the active mode has changed, "
                        + "use active mode as default mode.");
                mDefaultModeId = activeRecord.mMode.getModeId();
                mDefaultModeGroup = mActiveSfDisplayMode.group;
                mActiveRenderFrameRate = renderFrameRate;
            } else if (findSfDisplayModeIdLocked(mDefaultModeId, mDefaultModeGroup) < 0) {
                Slog.w(TAG, "Default display mode no longer available, using currently"
                        + " active mode as default.");
                mDefaultModeId = activeRecord.mMode.getModeId();
                mDefaultModeGroup = mActiveSfDisplayMode.group;
                mActiveRenderFrameRate = renderFrameRate;
            }
'''

DEFAULT_BLOCK_NEW = '''            // For a new display, we need to initialize the default mode ID.
            // Franklin: best available mode replaces "currently active" in all three cases.
            if (mDefaultModeId == INVALID_MODE_ID) {
                mDefaultModeId = activeRecord.mMode.getModeId();
                mDefaultModeGroup = mActiveSfDisplayMode.group;
                mActiveRenderFrameRate = renderFrameRate;
                useBestModeAsDefaultLocked();
            } else if (modesAdded && activeModeChanged) {
                Slog.d(TAG, "New display modes are added and the active mode has changed, "
                        + "use best available mode as default mode.");
                mDefaultModeId = activeRecord.mMode.getModeId();
                mDefaultModeGroup = mActiveSfDisplayMode.group;
                mActiveRenderFrameRate = renderFrameRate;
                useBestModeAsDefaultLocked();
            } else if (findSfDisplayModeIdLocked(mDefaultModeId, mDefaultModeGroup) < 0) {
                Slog.w(TAG, "Default display mode no longer available, using best available"
                        + " mode as default.");
                mDefaultModeId = activeRecord.mMode.getModeId();
                mDefaultModeGroup = mActiveSfDisplayMode.group;
                mActiveRenderFrameRate = renderFrameRate;
                useBestModeAsDefaultLocked();
            }
'''

CLEAR_OLD = '''            if (userPreferredMode == null && mSystemPreferredModeId != INVALID_MODE_ID) {
                mDefaultModeId = mSystemPreferredModeId;
            }
'''

CLEAR_NEW = '''            if (userPreferredMode == null && mSystemPreferredModeId != INVALID_MODE_ID) {
                mDefaultModeId = mSystemPreferredModeId;
            }
            // Franklin: best available mode when the user un-pins the resolution.
            if (userPreferredMode == null) {
                useBestModeAsDefaultLocked();
            }
'''

ANCHOR = '''        private int getPreferredModeId() {'''


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    path = pathlib.Path(sys.argv[1]) / "frameworks/base/services/core/java/com/android/server/display/LocalDisplayAdapter.java"
    src = path.read_text()
    if MARK in src:
        print("already applied")
        return
    for name, old in (("default block", DEFAULT_BLOCK_OLD), ("clear block", CLEAR_OLD), ("anchor", ANCHOR)):
        if src.count(old) != 1:
            raise SystemExit(f"refusing: {name} not found exactly once")
    src = src.replace(DEFAULT_BLOCK_OLD, DEFAULT_BLOCK_NEW)
    src = src.replace(CLEAR_OLD, CLEAR_NEW)
    src = src.replace(ANCHOR, HELPERS.lstrip("\n") + "\n" + ANCHOR)
    path.write_text(src)
    print("applied:", path)


if __name__ == "__main__":
    main()
