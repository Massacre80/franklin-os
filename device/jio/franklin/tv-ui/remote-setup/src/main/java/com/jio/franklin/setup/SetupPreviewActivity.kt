package com.jio.franklin.setup

/**
 * Preview of the wizard on a provisioned device (not exported; start it as root):
 *   am start -n com.jio.franklin.setup/.SetupPreviewActivity --es step Wifi [--ez sample_states true]
 * `sample_states` appends fake rows showing every inline Wi-Fi status, so they can be checked on
 * screen without touching the real network.
 */
class SetupPreviewActivity : SetupActivity() {
    override val previewMode = true

    override val initialStep: SetupStep
        get() = intent.getStringExtra("step")
            ?.let { name -> SetupStep.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } }
            ?: SetupStep.Language

    override fun decorateWifi(state: WifiUiState): WifiUiState {
        if (!intent.getBooleanExtra("sample_states", false)) return state
        val samples = listOf(
            WifiRowStatus.Connecting,
            WifiRowStatus.Authenticating,
            WifiRowStatus.ObtainingIp,
            WifiRowStatus.CheckingInternet,
            WifiRowStatus.WrongPassword,
            WifiRowStatus.IpFailure,
            WifiRowStatus.Failed,
            WifiRowStatus.NoInternet,
            WifiRowStatus.Saved,
        ).mapIndexed { i, status ->
            WifiOption(
                ssid = "Sample ${i + 1}",
                band = if (i % 2 == 0) "5 GHz" else "2.4 GHz",
                signalLevel = 4 - (i % 5),
                security = WifiSecurity.Psk,
                savedNetworkId = if (status == WifiRowStatus.Saved) 999 else -1,
                status = status,
            )
        }
        return state.copy(networks = state.networks + samples)
    }
}
