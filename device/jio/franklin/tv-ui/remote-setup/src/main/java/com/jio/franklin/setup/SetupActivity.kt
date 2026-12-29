package com.jio.franklin.setup

import com.jio.franklin.ui.time.TimeZones
import android.Manifest
import android.accounts.AccountManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import com.jio.franklin.ui.components.setFranklinContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.jio.franklin.ui.bluetooth.FranklinBluetoothController
import com.jio.franklin.ui.theme.FranklinTvTheme
import com.jio.franklin.ui.wifi.FranklinWifiController
import com.jio.franklin.ui.wifi.FranklinWifiUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * First-boot setup wizard. Replaces SetupWraith's UI; Google sign-in still goes through GMS via
 * AccountManager. Finishes the way AOSP Provision does: DEVICE_PROVISIONED, USER_SETUP_COMPLETE,
 * TV_USER_SETUP_COMPLETE, then disables this HOME/SETUP_WIZARD component.
 */
open class SetupActivity : ComponentActivity() {

    /** Debug preview: never checks or writes the provisioning flags. */
    protected open val previewMode: Boolean = false
    protected open val initialStep: SetupStep = SetupStep.RemotePairing

    private lateinit var bluetoothController: FranklinBluetoothController
    protected lateinit var wifiController: FranklinWifiController
    protected val wizardState = MutableStateFlow(SetupWizardUiState())
    private var completed = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { startControllers() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        if (!previewMode && isAlreadyProvisioned()) {
            disableSelfAndExit()
            return
        }

        bluetoothController = FranklinBluetoothController(
            context = this,
            autoPairJioRemote = true,
            hogpOnlyScan = true,
        )
        wifiController = FranklinWifiController(this)

        wizardState.update {
            it.copy(
                step = initialStep,
                currentLanguage = SetupLocales.choiceFor(SetupLocales.currentLocale()),
                locationEnabled = getSystemService(LocationManager::class.java)?.isLocationEnabled ?: false,
                autoTimeEnabled = Settings.Global.getInt(contentResolver, Settings.Global.AUTO_TIME, 1) == 1,
            )
        }
        detectGappsAndAccounts()
        loadLanguages()

        setFranklinContent {
            FranklinTvTheme {
                val wiz by wizardState.collectAsStateWithLifecycle()
                val wifi by wifiController.state.collectAsStateWithLifecycle()
                val bt by bluetoothController.state.collectAsStateWithLifecycle()

                SetupWizardScreen(
                    wizardState = wiz,
                    wifiState = decorateWifi(wifi),
                    btState = bt,
                    onPairRemote = { bluetoothController.pairDevice(it.address, fromActiveAdv = true) },
                    onCancelRemotePair = { bluetoothController.cancelPairing() },
                    onRescanRemote = { bluetoothController.startScan() },
                    onConfirmRemotePair = { bluetoothController.respondToPairingConfirmation(it) },
                    onGoToStep = { next ->
                        val prevStep = wizardState.value.step
                        if (prevStep == SetupStep.RemotePairing && next != SetupStep.RemotePairing) {
                            // Stop BLE scanning before entering Wi-Fi so RTL8822CS 2.4 GHz radio isn't contended.
                            bluetoothController.stopScanning()
                        } else if (next == SetupStep.RemotePairing && prevStep != SetupStep.RemotePairing) {
                            bluetoothController.acknowledgeConnected()
                            bluetoothController.startScan()
                        }
                        if (next == SetupStep.Wifi) {
                            wifiController.setVisible(true)
                            wifiController.ensureEnabledAndScan()
                        } else if (prevStep == SetupStep.Wifi) {
                            wifiController.setVisible(false)
                        }
                        if (next == SetupStep.GoogleSignIn || next == SetupStep.Ready) detectGappsAndAccounts()
                        wizardState.update { it.copy(step = next, regionsFor = null, regions = emptyList()) }
                    },
                    onWifiVisible = { visible ->
                        wifiController.setVisible(visible)
                        if (visible) wifiController.ensureEnabledAndScan()
                    },
                    onSelectLanguage = ::selectLanguage,
                    onCloseRegions = { wizardState.update { it.copy(regionsFor = null, regions = emptyList()) } },
                    onScanWifi = { wifiController.ensureEnabledAndScan() },
                    onConnectWifi = { option, password ->
                        if (option.savedNetworkId >= 0 && password == null) {
                            wifiController.connectSaved(option.ssid, option.savedNetworkId)
                        } else {
                            wifiController.connect(option.ssid, password, option.security, hidden = false)
                        }
                    },
                    onClearWifiFailure = { wifiController.clearFailure(it) },
                    onLaunchGoogleSignIn = { launchGmsGoogleSignIn() },
                    onToggleLocation = ::setLocationEnabled,
                    onToggleAutoTime = { enabled ->
                        // Same setting TvSettings DateTimeFragment writes.
                        runCatching {
                            Settings.Global.putInt(contentResolver, Settings.Global.AUTO_TIME, if (enabled) 1 else 0)
                        }
                        wizardState.update { it.copy(autoTimeEnabled = enabled) }
                    },
                    onFinishSetup = { completeSetupAndExit() },
                )
            }
        }

        val required = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION,
        )
        if (required.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            permissionLauncher.launch(required)
        } else {
            startControllers()
        }
    }

    /** Hook for the debug preview to add sample rows; release returns the live state. */
    protected open fun decorateWifi(state: FranklinWifiUiState): FranklinWifiUiState = state

    private fun startControllers() {
        wifiController.start()
        // The preview never starts remote scanning/auto-pairing unless it opens on that step.
        if (!previewMode || initialStep == SetupStep.RemotePairing) {
            bluetoothController.start(autoScan = true)
        }
    }

    private fun isAlreadyProvisioned(): Boolean {
        val provisioned = Settings.Global.getInt(contentResolver, Settings.Global.DEVICE_PROVISIONED, 0) == 1
        val userDone = Settings.Secure.getInt(contentResolver, USER_SETUP_COMPLETE, 0) == 1
        return provisioned && userDone
    }

    private fun loadLanguages() {
        lifecycleScope.launch {
            val (list, recommended) = withContext(Dispatchers.Default) {
                SetupLocales.languages(applicationContext) to
                    SetupLocales.choiceFor(Locale.forLanguageTag(RECOMMENDED_LOCALE))
            }
            wizardState.update { it.copy(languages = list, recommendedLanguage = recommended) }
        }
    }

    /**
     * TvSettings flow: a language with several regions opens the region list; a language with one
     * region (or a suggested full locale) is applied directly.
     */
    private fun selectLanguage(choice: LanguageChoice) {
        val isRegionRow = wizardState.value.regionsFor != null
        if (isRegionRow || choice.locale.country.isNotEmpty()) {
            applyLanguage(choice)
            return
        }
        lifecycleScope.launch {
            val regions = withContext(Dispatchers.Default) { SetupLocales.regions(applicationContext, choice) }
            if (regions.size > 1) {
                wizardState.update { it.copy(regionsFor = choice, regions = regions) }
            } else {
                applyLanguage(regions.firstOrNull() ?: choice)
            }
        }
    }

    private fun applyLanguage(choice: LanguageChoice) {
        // The wizard moves on at once; the system-wide locale change (a binder call that makes
        // every process reconfigure) runs off the main thread so it cannot stall the transition.
        wizardState.update {
            it.copy(
                // Region rows carry only the country name; keep the full native name.
                currentLanguage = SetupLocales.choiceFor(choice.locale),
                languagePicked = true,
                regionsFor = null,
                regions = emptyList(),
                step = SetupStep.Wifi,
            )
        }
        // A region with a single time zone (India: Asia/Kolkata) sets it straight away; nothing can
        // detect it on this box. Regions with several zones are chosen on the Location & time step.
        val locale = choice.locale
        lifecycleScope.launch(Dispatchers.IO) {
            TimeZones.forCountry(locale.country).singleOrNull()?.let { id ->
                runCatching { TimeZones.set(applicationContext, id) }
                    .onFailure { Log.w(TAG, "setTimeZone failed", it) }
            }
            SetupLocales.apply(applicationContext, locale)
        }
    }

    /** LocationManager.setLocationEnabledForUser (@SystemApi), as TvSettings LocationFragment does. */
    private fun setLocationEnabled(enabled: Boolean) {
        val lm = getSystemService(LocationManager::class.java)
        val ok = runCatching {
            LocationManager::class.java
                .getMethod("setLocationEnabledForUser", Boolean::class.javaPrimitiveType, UserHandle::class.java)
                .invoke(lm, enabled, Process.myUserHandle())
            true
        }.onFailure { Log.w(TAG, "setLocationEnabledForUser failed", it) }.getOrDefault(false)
        if (!ok) {
            @Suppress("DEPRECATION")
            runCatching {
                Settings.Secure.putInt(
                    contentResolver,
                    Settings.Secure.LOCATION_MODE,
                    if (enabled) Settings.Secure.LOCATION_MODE_HIGH_ACCURACY else Settings.Secure.LOCATION_MODE_OFF,
                )
            }
        }
        wizardState.update { it.copy(locationEnabled = lm?.isLocationEnabled ?: enabled) }
    }

    private fun detectGappsAndAccounts() {
        lifecycleScope.launch {
            val (hasGms, googleAccount) = withContext(Dispatchers.IO) {
                val gms = runCatching {
                    packageManager.getPackageInfo("com.google.android.gms", PackageManager.PackageInfoFlags.of(0L))
                    true
                }.getOrDefault(false)
                val acct = runCatching {
                    AccountManager.get(applicationContext).getAccountsByType("com.google").firstOrNull()?.name
                }.getOrNull()
                gms to acct
            }
            wizardState.update { it.copy(gappsAvailable = hasGms, signedInAccount = googleAccount) }
        }
    }

    private fun launchGmsGoogleSignIn() {
        wizardState.update { it.copy(googleSignInBusy = true) }
        runCatching {
            AccountManager.get(this).addAccount(
                "com.google", null, null, null, this,
                { future ->
                    runCatching { future.result }
                    runOnUiThread {
                        wizardState.update { it.copy(googleSignInBusy = false) }
                        detectGappsAndAccounts()
                    }
                },
                null,
            )
        }.onFailure {
            Log.w(TAG, "GMS addAccount failed: ${it.message}")
            wizardState.update { it.copy(googleSignInBusy = false) }
        }
    }

    private fun completeSetupAndExit() {
        if (completed) return
        completed = true
        if (previewMode) {
            finish()
            return
        }
        runCatching {
            Settings.Global.putInt(contentResolver, Settings.Global.DEVICE_PROVISIONED, 1)
            Settings.Secure.putInt(contentResolver, USER_SETUP_COMPLETE, 1)
            Settings.Secure.putInt(contentResolver, TV_USER_SETUP_COMPLETE, 1)
        }.onFailure { Log.e(TAG, "Failed writing setup completion flags", it) }
        disableSelfAndExit()
    }

    private fun disableSelfAndExit() {
        runCatching {
            packageManager.setComponentEnabledSetting(
                ComponentName(this, SetupActivity::class.java),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        val next = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(next) }
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::wifiController.isInitialized) wifiController.destroy()
        if (::bluetoothController.isInitialized) bluetoothController.destroy()
    }

    companion object {
        private const val TAG = "FranklinSetup"
        /** The box is sold in India: English (India) is offered first. */
        private const val RECOMMENDED_LOCALE = "en-IN"
        // Settings.Secure.USER_SETUP_COMPLETE / TV_USER_SETUP_COMPLETE are hidden constants.
        private const val USER_SETUP_COMPLETE = "user_setup_complete"
        private const val TV_USER_SETUP_COMPLETE = "tv_user_setup_complete"
    }
}
