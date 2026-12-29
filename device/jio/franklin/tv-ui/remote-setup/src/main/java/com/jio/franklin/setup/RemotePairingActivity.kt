package com.jio.franklin.setup

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.jio.franklin.ui.components.setFranklinContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jio.franklin.ui.bluetooth.FranklinBluetoothController
import com.jio.franklin.ui.theme.FranklinTvTheme

/**
 * Standalone BLE remote re-pairing entry (`com.jio.franklin.action.PAIR_REMOTE`).
 * Uses modern ActivityResultContracts (zero deprecated permission APIs).
 */
class RemotePairingActivity : ComponentActivity() {

    private lateinit var bluetoothController: FranklinBluetoothController

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        bluetoothController.start(autoScan = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bluetoothController = FranklinBluetoothController(
            context = this,
            autoPairJioRemote = true,
            hogpOnlyScan = true,
            autoCompleteIfAlreadyConnected = false,
        )

        setFranklinContent {
            FranklinTvTheme {
                val uiState by bluetoothController.state.collectAsStateWithLifecycle()
                RemotePairingScreen(
                    state = uiState,
                    isFirstBoot = false,
                    onPairDevice = { bluetoothController.pairDevice(it.address, fromActiveAdv = true) },
                    onCancelPairing = { bluetoothController.cancelPairing() },
                    onRescan = { bluetoothController.startScan() },
                    onConfirmPairing = { bluetoothController.respondToPairingConfirmation(it) },
                    onContinueOrSkip = { finish() },
                )
            }
        }

        requestBluetoothPermissionsAndStart()
    }

    private fun requestBluetoothPermissionsAndStart() {
        val required = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
        val missing = required.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing) {
            permissionLauncher.launch(required)
        } else {
            bluetoothController.start(autoScan = true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        bluetoothController.destroy()
    }
}
