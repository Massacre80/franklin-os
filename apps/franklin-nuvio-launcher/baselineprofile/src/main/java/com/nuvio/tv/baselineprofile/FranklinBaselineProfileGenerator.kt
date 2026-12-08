package com.nuvio.tv.baselineprofile

import android.content.Intent
import android.util.Log
import android.view.KeyEvent
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.UiDevice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val LOG_TAG = "FranklinBaselineProfile"

/** The box's HOME app and the ROM's system copy: never driven by the profile collection. */
private val PROTECTED_PACKAGES = setOf("com.franklin.tv", "com.franklin.tv.dev")

/** Default app under test: the `benchmark` build type of `:app` (`com.franklin.tv` + `.debug`). */
internal const val FRANKLIN_BENCHMARK_PACKAGE = "com.franklin.tv.debug"

private const val MAIN_ACTIVITY = "com.nuvio.tv.MainActivity"

/**
 * Baseline + Startup Profile of the Franklin launcher (the Home screen of the box), collected
 * with the remote's D-pad only, the way it is used.
 *
 * - [startup] collects the cold start from the HOME intent until Home has settled, with
 *   `includeInStartupProfile = true` (it feeds R8's DEX layout as well as the baseline profile).
 * - [journeys] collects, without the startup flag: Home rows (vertical + horizontal), a detail
 *   page and back, the top tab bar (every tab is built while focus rests on it), the Discover /
 *   Library grids and the Live TV guide.
 *
 * The app under test is an installed, non-debuggable build (default [FRANKLIN_BENCHMARK_PACKAGE],
 * override with `-e androidx.benchmark.targetPackageName <pkg>`). BaselineProfileRule only kills
 * the process and resets its compiled state between iterations; it never clears data. The
 * launcher's own HOME install and the ROM copy are refused anyway, see [PROTECTED_PACKAGES].
 *
 * Run it with `tools/baseline-profile.sh` (installs the two APKs with adb, runs this class with
 * `am instrument`, pulls the profiles, merges them into `app/src/main/generated/baselineProfiles`).
 * Gradle's `connectedAndroidTest` / `generateBaselineProfile` are not used for this generator:
 * they uninstall the APKs they installed when the run ends.
 */
@RunWith(AndroidJUnit4::class)
class FranklinBaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    /** Startup portion: cold start from the HOME intent until Home has settled (startup profile). */
    @Test
    fun startup() {
        val device = uiDevice()
        val packageName = franklinTargetPackage()
        rule.collect(
            packageName = packageName,
            includeInStartupProfile = true,
            maxIterations = 3,
            stableIterations = 2,
        ) {
            startFranklinHome(packageName)
            device.waitForIdle()
            Thread.sleep(HOME_SETTLE_MS)
        }
    }

    /** Journey portion: everything a viewer does after Home is up (baseline profile only). */
    @Test
    fun journeys() {
        val device = uiDevice()
        val packageName = franklinTargetPackage()
        rule.collect(
            packageName = packageName,
            includeInStartupProfile = false,
            maxIterations = 2,
            stableIterations = 2,
        ) {
            startFranklinHome(packageName)
            device.waitForIdle()
            Thread.sleep(HOME_SETTLE_MS)
            runGuarded("home rows") { device.homeRows() }
            runGuarded("detail") { startFranklinHome(packageName); device.detailAndBack() }
            runGuarded("top tabs") { startFranklinHome(packageName); device.topTabs() }
            runGuarded("discover grid") { startFranklinHome(packageName); device.tabGrid(tabIndex = 1) }
            runGuarded("library grid") { startFranklinHome(packageName); device.tabGrid(tabIndex = 2) }
            runGuarded("live tv guide") { startFranklinHome(packageName); device.tabGrid(tabIndex = 3) }
        }
    }

    private fun runGuarded(name: String, block: () -> Unit) {
        try {
            block()
            Log.i(LOG_TAG, "Journey $name done")
        } catch (t: Throwable) {
            Log.w(LOG_TAG, "Journey $name failed: ${t.message}")
        }
    }

    private companion object {
        const val HOME_SETTLE_MS = 4_000L
    }
}

internal fun franklinTargetPackage(): String {
    val requested = instrumentationArg(TARGET_PACKAGE_ARGUMENT, FRANKLIN_BENCHMARK_PACKAGE)!!
    // The plugin's nominal id for :app is the ROM's own package; map it to the benchmark build.
    val packageName = if (requested == "com.franklin.tv") FRANKLIN_BENCHMARK_PACKAGE else requested
    require(packageName !in PROTECTED_PACKAGES) {
        "$packageName holds the box's real Home setup; collect profiles on a separate install"
    }
    Log.i(LOG_TAG, "App under test: $packageName")
    return packageName
}

/** Cold or warm start through the HOME intent, explicit component (the role holder is another app). */
internal fun MacrobenchmarkScope.startFranklinHome(packageName: String) {
    startActivityAndWait(
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setClassName(packageName, MAIN_ACTIVITY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

private fun UiDevice.keys(keyCode: Int, times: Int, delayMs: Long) {
    repeat(times) {
        pressKeyCode(keyCode)
        Thread.sleep(delayMs)
    }
}

/** Hero -> pinned apps -> continue watching -> catalog rows, across each row and back up. */
private fun UiDevice.homeRows() {
    keys(KeyEvent.KEYCODE_DPAD_DOWN, 8, 450)
    keys(KeyEvent.KEYCODE_DPAD_RIGHT, 10, 220)
    keys(KeyEvent.KEYCODE_DPAD_LEFT, 10, 220)
    keys(KeyEvent.KEYCODE_DPAD_DOWN, 4, 450)
    keys(KeyEvent.KEYCODE_DPAD_RIGHT, 10, 220)
    keys(KeyEvent.KEYCODE_DPAD_UP, 12, 400)
    waitForIdle()
}

/** Home -> first catalog row -> open a title -> walk the page -> back. */
private fun UiDevice.detailAndBack() {
    keys(KeyEvent.KEYCODE_DPAD_DOWN, 3, 500)
    keys(KeyEvent.KEYCODE_DPAD_RIGHT, 1, 300)
    pressDPadCenter()
    Thread.sleep(5_000)
    keys(KeyEvent.KEYCODE_DPAD_DOWN, 3, 500)
    keys(KeyEvent.KEYCODE_DPAD_UP, 3, 500)
    pressBack()
    Thread.sleep(2_000)
}

/** Top bar: rest on every tab long enough for its page to be built, then come back. */
private fun UiDevice.topTabs() {
    keys(KeyEvent.KEYCODE_DPAD_UP, 8, 250)
    keys(KeyEvent.KEYCODE_DPAD_RIGHT, 5, 1_400)
    keys(KeyEvent.KEYCODE_DPAD_LEFT, 5, 1_400)
}

/** Opens the tab at [tabIndex] (0 = Home) and scrolls its grid / guide fast both ways. */
private fun UiDevice.tabGrid(tabIndex: Int) {
    keys(KeyEvent.KEYCODE_DPAD_UP, 8, 250)
    keys(KeyEvent.KEYCODE_DPAD_RIGHT, tabIndex, 1_400)
    Thread.sleep(3_000)
    keys(KeyEvent.KEYCODE_DPAD_DOWN, 3, 600)
    keys(KeyEvent.KEYCODE_DPAD_DOWN, 16, 160)
    keys(KeyEvent.KEYCODE_DPAD_RIGHT, 3, 200)
    keys(KeyEvent.KEYCODE_DPAD_UP, 16, 160)
    waitForIdle()
}
