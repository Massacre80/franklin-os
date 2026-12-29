# Franklin OS TV Settings — Wi-Fi & Bluetooth UX, Edge Cases & AOSP Stability Plan

**Target Platform**: Franklin OS (Android 17 TV · Jio JHSD200 · 32-bit `armeabi-v7a` · 2 GB RAM · Realtek **RTL8822CS** `8822cs.ko` single-antenna 2.4/5 GHz Wi-Fi + BT combo radio · `vendor.prop` `bluetooth.device.default_name=JioSTB`)  
**Design Source of Truth**: Paper file `TV UI` — consolidated on page **`04 · TV Settings`** (all Wi-Fi, Bluetooth, Quick Settings & Sound flows side-by-side)  
**Engineering References**:
- AOSP `packages/modules/Wifi` & `WifiTrackerLib` (`BaseWifiTracker`, `WifiPickerTracker`, `SavedNetworkTracker`, `StandardWifiEntry`)
- AOSP `packages/apps/TvSettings` (`NetworkFragment`, `WifiDetailsFragment`, `AddNetworkFragment`, `KnownNetworkState`, `BluetoothDevicePairer`, `A2dpDeviceCriteria`, `InputDeviceCriteria`)
- AOSP `packages/apps/Settings` (`NetworkProviderSettings`, `SavedAccessPointsWifiSettings2`, `WifiNetworkDetailsFragment`)
- AOSP `frameworks/base/packages/SettingsLib` (`CachedBluetoothDevice`, `LocalBluetoothProfileManager`, `BluetoothEventManager`)
- Android for TV Design Guidelines (Dialogs vs. Navigation, Focus System, 10-foot Lists)
- Open-source ROM stability practices (LineageOS / GrapheneOS: worker-thread isolation, `NetworkCallback` over sticky broadcasts, radio contention backoff, strict receiver/callback teardown)

---

## 1. Paper Canvas Organization (Consolidated Flow-Wise on `04 · TV Settings`)

All Settings, Wi-Fi, Bluetooth, Quick Settings, Sound, and Launcher Settings artboards are consolidated on **`04 · TV Settings`** in horizontal flow rows (80 px horizontal gutter, clean vertical separation, zero overlaps):

| Row | Flow | Artboards (Left → Right) |
| :--- | :--- | :--- |
| **1** | System Foundations | `System · 01 Side Sheet` → `System · 02 Two-Panel Settings` → `System · 03 Dialogs & Popups` → `System · 04 TV Keyboard (IME)` |
| **2a** | **Network & Wi-Fi Journey** | `Settings · 07 Network & Internet (Wi-Fi On & Scanning)` → `07b Wi-Fi Off` → `07c Wi-Fi Network Details` → `07e Saved Networks (In & Out of Range)` → `07f Add Hidden Network` |
| **2b** | **Wi-Fi Spec Sheet** | `Settings · 07d Wi-Fi States & Edge Cases` (directly beneath Row 2a) |
| **3a** | **Bluetooth Journey** *(moved from `14 · Bluetooth & Sound`)* | `BT · 01 Remotes & Accessories` → `BT · 02 Device detail` *(with HD Audio + real codec)* → `BT · 03 Pair accessory — scanning` → `BT · 05 Type code` → `BT · 06 PIN` → `BT · 07 Couldn't pair` |
| **3b** | **Bluetooth Spec Sheet** | `BT · 04 States & edge cases` *(updated with Discoverability, Best Audio & Zero-Jank invariants)* |
| **4** | TV Settings Core Panes | `05 Apps` → `09 All Apps` → `06 App Info` → `12 Special App Access` → `13 App Permissions` → `08 System` → `10 Power & Sleep` → `11 Advanced` |
| **5a** | **Quick Settings v3 & Sound** | `Quick Settings v3 · Main` → `QS · 05 Sound (volume row)` → `QS · 06 Sound output page` → `Accessibility` → `Motion` |
| **5b** | Quick Settings v2 Archive | `Quick Settings v2 · Main` → `Network` → `Remotes` → `Display & Sound` |
| **6a–c** | Launcher Settings & Live TV | Launcher v3 (`Player closed` → `Player open` → `Network` → `Submenu`), Launcher v2 below, Live TV Playlists below |

---

## 2. Dialog vs. Internal Subpage Rules (Zero Guesswork)

Derived directly from Android for TV Design Guidelines and AOSP `TvSettings`:

| Surface | When to Use | Wi-Fi Examples | Bluetooth Examples |
| :--- | :--- | :--- | :--- |
| **Main Pane** | Primary browse, master toggle, immediate top actions | `Network & Internet`: Wi-Fi toggle, top `Scanning… / Scan again` + `Add network`, Connected network, Available networks, `Saved networks`, `Ethernet` | `Remotes & Accessories`: Paired list, Bluetooth toggle, `Pair Bluetooth accessory`, `Pair Jio BLE Remote` |
| **Internal Subpage** (`SettingsPages` + `SettingsSubpageHeader`, dimmed sidebar `0.42f`) | Multi-action inspection, multi-field forms, scrollable secondary lists | • `Wi-Fi Details` (Connected: Disconnect + Forget + 4-col Signal/IP; Saved In-Range: Connect + Forget + Signal/Band)<br>• `Saved Networks` (`In Range` vs. `Not in Range`)<br>• `Add Network` (SSID + Security + Password form)<br>• `Ethernet` | • `Device Detail` (Use for TV audio + Connect/Disconnect + Rename + Forget + 4-col Details)<br>• `Pair Bluetooth Accessory` (top Scan bar + Nearby list) |
| **Modal Dialog** (`FranklinDialogOverlay` / `FranklinTextInputDialog`) | Single-field keyboard input or binary destructive confirmation where Back must restore exact list scroll/focus | • Password prompt for discovered secured SSID<br>• `Forget <SSID>?` confirmation (from Details or directly on an **Out-of-Range** saved row where Forget is the only action) | • Pairing code / legacy PIN (`0000`) / `Couldn't pair` retry<br>• `Forget <Device>?` / `Disconnect <Device>?` / `Turn off Bluetooth?`<br>• `Rename` single-field input |
| **Inline Row State** (No dialog) | Transient progress or recoverable connection error on a specific item | • `Connecting…` / `Authenticating…` / `Obtaining IP…` + `Cancel` + spinner<br>• `Check password and try again` + `Try again`<br>• `Connected, no internet` (amber dot) | • `Connecting…` / `Pairing…` + `Cancel` + spinner<br>• `Couldn't connect. Is it on and nearby?` + `Try again`<br>• `Disconnected · Sound is back on TV speakers` (10 s) |

---

## 3. Wi-Fi Edge Cases & Required Behavior

1. **Top-Accessible Scan (Zero Bottom Scrolling)**:
   - `FranklinButtonGroup` (`Scanning…` / `Scan again` + `Add network`) lives directly beneath the `Wi-Fi` toggle row.
   - Auto-scans on pane open, on `TurningOn -> On`, and every `10 s` while visible (AOSP `WifiPickerTracker` interval).
   - Manual `Scan again` press always shows `Scanning…` + `FranklinSpinner` for **at least 2.5 s** (gracefully absorbs Android Wi-Fi scan throttling) and clears on `SCAN_RESULTS_AVAILABLE_ACTION` (after min duration) or `10 s` timeout.
2. **Wi-Fi OFF / Turning Off (Zero Phantom "Scanning")**:
   - Radio state starts as `WifiRadioState.Unknown` until the first worker read completes (fixes `NetworkSnapshot.wifiEnabled = true` cold-start bug).
   - Toggling Wi-Fi off in **both** `TvSettings` and `QuickSettings`:
     - Immediately cancels `scanTimeoutJob`, `minScanFeedbackJob`, and periodic scans.
     - Sets `isScanningWifi = false`, clears `connectingSsid`, clears `availableNetworks` (never shows stale `wm.scanResults`).
     - Collapses action bar + `Available Networks` and renders a single non-focusable `NoteRow` (*"Wi-Fi is turned off. Turn it on to scan and connect to networks."*).
   - `Ethernet` and `Saved networks` remain accessible while Wi-Fi is off.
3. **2+ Previously Connected (Saved) Networks In Range**:
   - Currently connected network lives in `Connected Network` (1 row).
   - Other saved networks **in range** appear **once** at the top of `Available Networks` with subtitle `Saved · <Security> · <Band>` (deduplicated — never listed twice on the main pane!).
   - In **TV Settings**, pressing OK opens `Wi-Fi Details (Saved)` with `Connect` (first focus) and `Forget network` (no clunky popup alert).
   - In **Quick Settings**, pressing OK connects in 1 click for fast sofa switching.
4. **Previously Connected (Saved) Networks NOT in Range**:
   - Excluded from `Available Networks` (AOSP `WifiPickerTracker` rule: no fake signal bars for unreachable networks).
   - Shown in `Saved networks` subpage under a dedicated **`Not in Range`** group with dimmed Wi-Fi-off tile and `Saved · Not in range` subtitle.
   - Pressing OK opens the `Forget <SSID>?` confirmation dialog directly (no useless 1-button subpage).
5. **Wrong Password / Auth / DHCP Failure**:
   - Diagnosed via `WifiConfiguration.NetworkSelectionStatus` (`DISABLED_BY_WRONG_PASSWORD`, `DISABLED_AUTHENTICATION_FAILURE`, `DISABLED_DHCP_FAILURE`, `DISABLED_ASSOCIATION_REJECTION`) + `ActionListener` + `60 s` timeout.
   - Shown inline on the row with red dot (`Check password and try again`) and `Try again` trailing label; pressing OK reopens password dialog.
6. **Stable D-Pad Focus (`FirstSeenOrder`)**:
   - Every network row is keyed by `ssid` and pinned to first-seen rank while the pane is open so RSSI jitter never moves the row under the user's D-pad.
7. **Hidden Network (`+ Add network`)**:
   - Opens internal `Add Network` subpage (`Network name (SSID)`, `Security`: Open / WPA2 / WPA3, conditional `Password`, `Connect` / `Cancel`).
   - Saves with `WifiConfiguration.hiddenSSID = true` and connects via `@SystemApi WifiManager.connect(config, ActionListener)`.

---

## 4. Architecture & Stability Fixes (AOSP / LineageOS / GrapheneOS Hardening)

### A. Unified `FranklinWifiController` (`core-ui/src/main/java/com/jio/franklin/ui/wifi/`)
Replaces the fragmented Wi-Fi logic in `TvSettingsActivity`, `QuickSettingsActivity`, and `SystemTelemetry` with one lifecycle-safe controller (mirroring `FranklinBluetoothController`):

- [x] **Dedicated worker thread (`HandlerThread("FranklinWifiWorker")`)**: All `WifiManager`, `ConnectivityManager`, `getPrivilegedConfiguredNetworks()`, `startScan()`, and `setWifiEnabled()` calls run off the main thread (AOSP `BaseWifiTracker` `mWorkHandler` pattern).
- [x] **Dual `ConnectivityManager.NetworkCallback`**:
  - `TRANSPORT_WIFI` callback with `FLAG_INCLUDE_LOCATION_INFO` → live SSID (unredacted), **Wi-Fi's own** IPv4, gateway, DNS (`LinkProperties` of the Wi-Fi `Network`, fixing the simultaneous Ethernet+Wi-Fi bug where `cm.activeNetwork` showed Ethernet's IP inside Wi-Fi Details!), `NET_CAPABILITY_VALIDATED`, `NET_CAPABILITY_CAPTIVE_PORTAL`, band, link speed, RSSI.
  - `TRANSPORT_ETHERNET` callback → independent live Ethernet status & IPv4/Gateway/DNS even when Wi-Fi is off.
- [x] **Target-SSID Connection Verification (Switching A → B)**:
  - Fixes `TvSettingsActivity.kt` bug where `val connectedNow = net.transportLabel == "Wi-Fi" && net.ipAddress != "—"` immediately reported `"Connected"` for SSID A when trying to join SSID B! Now requires `link.ssid == attempt.ssid && (link.hasIpv4 || link.validated)`.
- [x] **Raw 64-Hex PSK & WEP Key Handling**:
  - Reuse `WifiSetupController`'s `quotedPsk()` (leave 64-hex-digit raw PSKs unquoted) and `quotedWep()` (10/26/58-hex raw keys) instead of blindly wrapping in quotes.
- [x] **Captive Portal Action**:
  - When `NET_CAPABILITY_CAPTIVE_PORTAL` is present, show `"Sign in to network"` inline and offer `ConnectivityManager.startCaptivePortalApp(wifiNetwork)` on click.
- [x] **Explicit `WifiRadioState` (`Unknown`, `Off`, `TurningOn`, `On`, `TurningOff`)**: Driven by `WifiManager.WIFI_STATE_CHANGED_ACTION` (`EXTRA_WIFI_STATE`); toggle disabled during transitional states.
- [x] **Scan State Machine**:
  - `isScanning` strictly gated on `radioState == WifiRadioState.On`.
  - Enforces minimum `2500 ms` visual feedback on manual scan, `10_000 ms` hard timeout, `10_000 ms` periodic refresh only while `visible == true && radioState == On`.
  - Cleanly cancels all timers on `setWifiEnabled(false)`, `onStop()`, and `destroy()`.
- [x] **Unified `SavedNetworkTracker` Partitioning**:
  - Computes `connectedWifi`, `availableNetworks` (in-range saved first, then unsaved, clubbed across 2.4/5/6 GHz), `savedInRange`, and `savedOutOfRange` from one consistent snapshot.
- [x] **Privileged Forget & Disconnect**:
  - Prefer `@SystemApi WifiManager.forget(networkId, ActionListener)` with `removeNetwork(networkId)` fallback.
  - Prefer `@SystemApi WifiManager.disableEphemeralNetwork` / `allowAutojoin(false)` or `disconnect()` cleanly without leaving stuck `isConnecting` state.
- [x] **Strict Teardown**: Unregisters `BroadcastReceiver`, both `NetworkCallback`s, cancels all handler callbacks, and calls `workerThread.quitSafely()` in `destroy()`.

### B. Bluetooth Stability, Discoverability & Audio Polish (`FranklinBluetoothController.kt`, `AudioOutputRouter.kt`, `BluetoothSettingsPane.kt`)
Fixes 13 real bugs & gaps audited against AOSP `SettingsLib` (`CachedBluetoothDevice`, `LocalBluetoothProfileManager`, `BluetoothEventManager`, `AlwaysDiscoverable`), AOSP `TvSettings`, and LineageOS/GrapheneOS:

#### Discoverability & Broadcasting Device Name to Other Devices
- [x] **BT-0 · Broadcast Real Device Name, Discoverability (`AlwaysDiscoverable`) & Inbound Pairing**:
  - Currently `BluetoothSettingsPane` claims `"Visible as ${btState.adapterName}"` while **`BluetoothAdapter.setScanMode(SCAN_MODE_CONNECTABLE_DISCOVERABLE)` is NEVER called anywhere**, AND **`BLUETOOTH_ADVERTISE` is missing** from `tv-settings/src/main/AndroidManifest.xml`, `default-permissions-franklin-settings.xml`, and `TvSettingsActivity` runtime permissions!
  - Furthermore, `FranklinBluetoothController` currently **drops all inbound `ACTION_PAIRING_REQUEST` broadcasts** when `targetDevice == null` — so if a phone/laptop/speaker initiates pairing to the TV, nothing happens!
  - Fix:
    1. Add `android.permission.BLUETOOTH_ADVERTISE` to `AndroidManifest.xml`, `default-permissions-franklin-settings.xml`, and `TvSettingsActivity` permission list.
    2. On entering `Remotes & Accessories` / `Pair Bluetooth accessory`, sync `Settings.Global.DEVICE_NAME` → `adapter.setName(name)` if blank or out of sync, and call privileged `setScanMode(SCAN_MODE_CONNECTABLE_DISCOVERABLE)` (restoring `SCAN_MODE_CONNECTABLE` on exit / `onStop()` / `destroy()`).
    3. Handle **inbound** `ACTION_PAIRING_REQUEST` while discoverable (`targetDevice == null`) by displaying the `PairingConfirmationPrompt` dialog (`Pair <Device>?` with 6-digit passkey / `Pair` / `Cancel`) and aborting the duplicate system dialog.
    4. Register `ACTION_LOCAL_NAME_CHANGED` and `ACTION_SCAN_MODE_CHANGED` so the UI truthfully displays `"Discoverable as <Name>"` vs `"On · <Name>"`.

#### Connection & Pairing Stability
- [x] **BT-1 · Per-device Connect Timeout, Busy Guard & Inline Failure (`CachedBluetoothDevice.isBusy()`)**:
  - Replace bare `connectingAddresses` + silent 12 s timeout with per-address cancellable `ConnectAttempt` (`15 s` timeout matching `BT · 04`).
  - Track `disconnectingAddresses` (`STATE_DISCONNECTING`) to guard against rapid double-click Connect/Disconnect races.
  - On connect timeout or disconnect-during-connect, populate `failedConnectAddresses[addr]` (`"Couldn't connect. Is it on and nearby?"` + `Try again`) for 8 s or until retry.
- [x] **BT-2 · Stop Permanently Blocking Auto-Reconnect on `disconnectDevice()`**:
  - Remove `setConnectionPolicyPrivileged(proxy, device, CONNECTION_POLICY_FORBIDDEN)` fallback inside `disconnectDevice()` (AOSP `CachedBluetoothDevice.disconnect()` only disconnects profiles; `FORBIDDEN` permanently breaks future auto-reconnect when the user turns headphones back on!).
- [x] **BT-3 · Clean State Purge on `forgetDevice()` & External Unbond**:
  - Clear `batteryLevels`, `discoveredNames`, `discoveredClass`, `connectingAddresses`, `disconnectingAddresses`, and `failedConnectAddresses` whenever a device transitions `BOND_BONDED -> BOND_NONE` or `forgetDevice()` is called.
- [x] **BT-4 · Active Audio Drop Detection (`BT · 04` "Dropped by the device")**:
  - When an active A2DP / LE Audio device disconnects unexpectedly (not initiated by user), record a 10 s transient row status (`"Disconnected · Sound is back on TV speakers"`) while keeping focus pinned on that device.
- [x] **BT-5 · Prevent Multi-Profile Collision in `connectProfiles()`**:
  - Stop firing `HID + A2DP + LE_AUDIO` simultaneously when `uuids` are empty: gate by `device.type` (`DEVICE_TYPE_LE` never calls Classic A2DP) and `effectiveClass` (`AUDIO_VIDEO` never calls HID; `PERIPHERAL` never calls A2DP/HFP).
  - Prefer LE Audio *or* A2DP based on advertised/SDP capabilities rather than racing both on single-radio combo hardware.
- [x] **BT-6 · 2.4 GHz Radio Contention Backoff & Easy Discovery (`ACTION_CLASS_CHANGED`)**:
  - Register missing **`BluetoothDevice.ACTION_CLASS_CHANGED`** so accessories whose CoD resolves 200–400 ms after `ACTION_FOUND` appear immediately instead of being filtered out until the next scan!
  - Use `SCAN_MODE_LOW_LATENCY` for the first 10 s of pairing scan, then step down to `SCAN_MODE_BALANCED` for the rest of the 30 s window.
  - Skip Classic inquiry restart cycles while an A2DP sink is actively streaming (`a2dpProxy.isA2dpPlaying(device)`), resuming full inquiry on explicit `Scan again`.
- [x] **BT-7 · `DeadObjectException` / Binder Recovery**:
  - Catch `DeadObjectException` / `RemoteException` around every profile proxy call, clear the dead proxy reference, and re-bind via `bindProxies()` so a Bluetooth stack crash/restart on 32-bit hardware never freezes Settings.

#### Best Audio Quality & Seamless Routing (`AudioOutputRouter.kt` + `FranklinBluetoothController.kt`)
- [x] **BT-8 · Fix `AudioOutputRouter` Alias & LE Audio Type Bugs**:
  - Use `btDev.alias?.ifBlank { btDev.name }` instead of raw `btDev.name` so user-renamed speakers/headphones match everywhere.
  - Detect actual LE Audio vs. A2DP type (`TYPE_BLE_HEADSET` / `TYPE_BLE_SPEAKER` vs. `TYPE_BLUETOOTH_A2DP`) when merging inactive connected BT devices instead of hardcoding `TYPE_BLUETOOTH_A2DP` (which breaks `setPreferredDeviceForStrategy` for LE Audio).
- [x] **BT-9 · Real Negotiated Audio Codec + HD Audio Toggle (`BT · 02`)**:
  - Query `BluetoothA2dp.getCodecStatus(device)` and listen to `BluetoothA2dp.ACTION_CODEC_CONFIG_CHANGED` to show the real active codec (`LDAC`, `aptX HD`, `aptX`, `AAC · Stereo`, `SBC · Stereo`, `LE Audio`) in the 4-column `Details` card instead of generic `"Bluetooth"`.
  - When `isOptionalCodecsSupported(device) == FEATURE_SUPPORTED`, expose an **HD Audio** toggle on `DetailPage` (debounced 2 s to prevent codec storms) using `enableOptionalCodecs` / `disableOptionalCodecs` (exact AOSP `Settings` behavior).
- [x] **BT-10 · Safe `setActiveDevice`, Multiple Audio Sinks & Quick Settings Parity (`QS · 06`)**:
  - Only invoke `setActiveDevice()` after `STATE_CONNECTED` is confirmed on the profile proxy (never mid-handshake).
  - Support switching TV audio smoothly between two simultaneously connected BT headsets/speakers (Device A → `"Connected · Sound on TV"`, Device B → `"Playing TV audio"`) and back to HDMI/Optical/USB without disconnecting either headset.
  - Update `QuickSettingsSheet.kt` (`AudioOutputPage` & `RemotesPage`) to show real codec (`"Bluetooth speaker · AAC"`), inline `"Couldn't connect"` errors on offline paired audio devices, and wire `QuickSettingsActivity` onto the shared `FranklinWifiController` so Quick Settings has zero stuck `SCANNING` / `Turning on…` bugs.

---

## 5. Zero-Jank / Zero-Jump UI Rules (Wi-Fi & Bluetooth)

Every cause of visual jumpiness, focus loss, or frame drops on 32-bit Mali-G31 (JHSD200) is eliminated:

1. **Zero Main-Thread Binder I/O**:
   - Move `FranklinBluetoothController.refreshDeviceLists()` onto a dedicated `HandlerThread("FranklinBtWorker")` (matching `FranklinWifiWorker`), coalescing updates at `250 ms` and emitting `@Immutable` state snapshots to Compose.
2. **Never Wipe Lists on `Scan again`**:
   - Stop calling `discoveredMap.clear()` / `nearbyOrder.clear()` on Bluetooth `Scan again` (and never clear visible Wi-Fi networks on manual Wi-Fi rescan). Track `lastSeenElapsedMs` per item and prune stale entries only after the scan window ends (`> 35 s`) — zero blank-list flash!
3. **Zero Layout-Shifting Progress Bars or Resizing Buttons**:
   - Remove the conditional top `FranklinProgressBar` from `NetworkPane`; connection progress lives inline inside the fixed-height (`56 dp`) network row.
   - Give the `Scanning…` / `Scan again` pill button a fixed `minWidth` (`132 dp`) so toggling labels never shifts the adjacent `Add network` / `Jio Remote guided pair` button.
   - Keep section header trailing badges (`2 FOUND` / `SCANNING`) at a fixed `14 dp` height.
4. **Stable `LazyColumn` Keys, `contentType`, and Focus Anchoring**:
   - Every row is keyed by `ssid` (Wi-Fi) or `address` (Bluetooth), pinned by `FirstSeenOrder` during active sessions, and carries `contentType`.
   - Focus follows the device/SSID via a `FocusRequester` map rather than slot index, and gracefully returns to the parent list if a device/network disappears while its detail subpage is open.
5. **Additional Edge Cases Covered**:
   - **Wi-Fi + Ethernet simultaneous**: Independent `NetworkCallback`s so wired link and Wi-Fi status never overwrite or confuse each other.
   - **Enterprise (802.1X) Wi-Fi**: Clearly labeled `"Enterprise (not supported)"` inline instead of opening a doomed password dialog.
   - **Open / Captive Portal / No Internet**: Open connects with zero dialog; captive portal & no-internet show exact AOSP `WifiTrackerLib` labels (`Sign in to network`, `Connected, no internet`).
   - **Remote Lockout Guard**: Never offer Disconnect for the only connected Bluetooth remote; warn clearly on Forget or turning Bluetooth off.
   - **Lifecycle Hygiene (`onStart` / `onStop` / `onDestroy`)**: Pause periodic Wi-Fi scans and exit `SCAN_MODE_CONNECTABLE_DISCOVERABLE` in `onStop()`; unregister every receiver and `NetworkCallback` and quit worker threads cleanly in `onDestroy()`.
   - **`BluetoothSettingsPane.kt` Lane Alignment**: Wire inline `Couldn't connect` + `Try again` and 10 s drop status into `PairedRow`, and align `NoteRow` (`13 dp` + `30 dp` icon slot) and `AccessoryTile` (`8 dp` concentric radius) 1:1 with the Wi-Fi r19 standard.

---

## 6. Execution Order (When Approved)
1. Build **`FranklinWifiController`** in `core-ui` and wire both `TvSettingsActivity` + `QuickSettingsActivity` (fixing Quick Settings phantom `SCANNING` bug simultaneously).
2. Rebuild **`NetworkPane`** in `TvSettingsScreens.kt` to match all 6 Paper artboards (`07`, `07b`, `07c`, `07d`, `07e`, `07f`) 1:1.
3. Apply **BT-0 through BT-10** and zero-jank worker-thread / no-clear-rescan / `AudioOutputRouter` fixes across `FranklinBluetoothController.kt`, `AudioOutputRouter.kt`, and `BluetoothSettingsPane.kt`.
4. Compile-verify `tv-settings` (and `franklin-nuvio-launcher` Phase 3 edits) once you say go.
