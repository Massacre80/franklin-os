# Franklin OS `tv-settings` — Full Android 17, Performance, Focus, Motion & Orphan Audit Plan

**Target Platform**: Franklin OS (Android 17 / API 37 · Jio JHSD200 · 32-bit `armeabi-v7a` · 2 GB RAM · Mali-G31)  
**Compose Stack**: Compose BOM `2026.11.01` · `tv-material 1.1.0` · Kotlin `2.3.0` · `compileSdk 37` / `minSdk 35` / `targetSdk 37`  
**Standards Verified Against**: Android 17 SDK (`android-37.0/android.jar`), AOSP `TvSettings` / `SettingsLib` / `WifiTrackerLib`, Android for TV Design & Compose Guidelines, Jetpack Compose Performance Guidelines, `FranklinMotion` / `FranklinShapes` / `FranklinFocus`.

---

## Batch 1 — Security, Permissions & Android 17 Internals
- [x] **Manifest & Privapp Permissions**:
  - Add `CHANGE_CONFIGURATION` and `GET_ACCOUNTS_PRIVILEGED` to `AndroidManifest.xml` & `privapp-permissions-franklin-settings.xml`.
  - Sync `privapp-permissions-franklin-settings.xml` with manifest (`MANAGE_DEVICE_ADMINS`, `MANAGE_NOTIFICATION_LISTENERS`, `REMOVE_TASKS`, `READ_FRAME_BUFFER`, `MANAGE_ACTIVITY_TASKS`; remove non-privileged `WRITE_SETTINGS`).
  - Add `Manifest.permission.ACCESS_LOCAL_NETWORK` to `TvSettingsActivity` runtime permission requests and `AppAccess.permissionGroups["nearby"]`.
- [x] **Security PIN Hardening (`SystemTelemetry.kt`)**:
  - Migrate from unsalted SHA-256 in world-readable `Settings.Secure` to per-device random-salted PBKDF2-HMAC-SHA256 in app-private `SharedPreferences` (with seamless one-time migration from legacy `Settings.Secure` hash so existing user PINs keep working, then scrub the world-readable key).
- [x] **Account Removal (`SystemTelemetry.kt`)**:
  - Replace `removeAccountExplicitly()` with `AccountManager.removeAccount(account, activity, callback, handler)` (works for Google & 3rd-party authenticators).
- [x] **`DialCastService.kt` Security, `byebye`, Threading & Cache**:
  - Remove wildcard `Origin` reflection & unconditional `Access-Control-Allow-Private-Network: true`; enforce strict DIAL 2.1 `Host` (loopback / TV LAN IP) and `Origin` allowlist (reject cross-origin web pages from triggering `POST`/`DELETE`).
  - Strip/reject caller-injected `additionalDataUrl=` in `launchDialApp()` so LAN attackers cannot steal YouTube `loungeToken`s.
  - Move `sendSsdpByeBye()`, `rejoinMulticastGroup()`, and startup `NetworkInterface` enumeration off the Main thread (fixing `NetworkOnMainThreadException`), synchronize `MulticastLock` / `ssdpSocket` lifecycle, leave old multicast group on interface switch, `join()` threads + clear `activeApps` on stop, invalidate `cachedFgPackage` on `DELETE`, return `413` on oversized bodies, drain overlong lines in `readLineCrLf()`, use `Os.uname().release`, remove dead `ACTION_STOP` / `ACTION_LOCKED_BOOT_COMPLETED`, replace deprecated `joinGroup(InetAddress)` & `toString(Charset.name())`.
- [x] **`AppAccess.kt` Android 17 Fixes**:
  - Add `ACCESS_LOCAL_NETWORK` to `nearby` group.
  - Change PiP deny mode from `MODE_ERRORED` to AOSP `MODE_IGNORED`.
  - Fix limited photos (`READ_MEDIA_VISUAL_USER_SELECTED` only → `"Allowed (selected)"` / `AllowedForeground` instead of full `Allowed`) and `BODY_SENSORS` without background (no longer says `"Allowed all the time"`).
  - Sync package-mode & uid-mode ops on `uidMode` toggles so stale package-mode never shadows uid-mode.
  - Only write `FLAG_USER_SET` when `grantPerm`/`revokePerm` succeeds.
  - Wire real `IPackageDataObserver` completion callback (with timeout) in `clearCache()` & `clearData()` so App Info reloads fresh sizes after deletion finishes.
  - Guard nullable `NotificationManager`, migrate int-flag `getApplicationInfo` calls to `ApplicationInfoFlags`, standardize `FLAG_SYSTEM or FLAG_UPDATED_SYSTEM_APP`, remove unused fields (`legacy`, `installedAt`, `otherBytes`, `lastUsed`).
- [x] **`Lullaby.kt` & `SystemPower.kt`**:
  - Align `"screensaver_enabled"` default to `1` in both `SystemPower.screensaverAvailable()` and `SystemTelemetry.readSystemPrefs()`.
  - Delay volume restoration in `Lullaby.onAlarm()` (only restore if `goToSleep()` succeeded, after HDMI sleep settles, or restore on next wake/cancel) so there is zero loud audio burst before sleep; check `schedule()` return value on fade steps; use `.apply()` instead of main-thread `.commit()`.
- [x] **`DisplayModeGuard.kt` & `SystemTelemetry.kt` Display/System Fixes**:
  - Replace Activity-capturing callback in singleton `Handler` with `WeakReference`/version token so `DisplayModeGuard` never leaks an `Activity` for 15 s; revert window fallback `preferredDisplayModeId`; handle `<50 Hz`-only displays in `bestMode()`.
  - Fix `setMediaVolumePercent()` & `readDisplay()` `.roundToInt()` instead of `.toInt()` truncation.
  - Fix `setForceRtl()` to update `debug.force_rtl` system property & poke locale config.
  - Replace `widevine by lazy` with retryable cache (don't permanently cache boot failure).
  - Replace `readInstalledApps()` N+1 `getPackageInfo()` loop with single `getInstalledPackages(PackageInfoFlags.of(0L))`.
  - Replace deprecated `PackageManager` int-flag calls across all files with `ResolveInfoFlags` / `ApplicationInfoFlags`; remove dead `LOCATION_MODE` fallback, dead `usb_mass_storage_enabled`, unused `DisplaySnapshot.audioOutputs` & `UsbDeviceItem.deviceName`, and unused imports.
- [x] **`FallbackHome.kt`, `RecentTasks.kt`, `RecentsActivity.kt`, `AudioOutputRouter.kt`**:
  - `FallbackHome`: remove prior `maybeHandOver` callback before re-posting; don't `finish()` if `startActivity()` fails; use `ResolveInfoFlags`.
  - `RecentTasks` / `RecentsActivity`: use `SystemTelemetry.homePackage()` (fixes launcher appearing in Recents), use `UserHandle.getIdentifier()`, skip decoding 768×432 banner when screenshot preview exists, call `Previews.forget()` on close + synchronize `Previews` disk I/O + prune uninstalled app caches, guard double-click in `close`/`closeAll`, offload `open(card)` to `Dispatchers.IO`, remove dead `RecentsActions.dismiss()`.
  - `AudioOutputRouter`: skip initial synchronous `onAudioDevicesAdded` duplicate refresh, use `BluetoothProfile.LE_AUDIO` & `Context.RECEIVER_NOT_EXPORTED`, detect LE Audio via connected proxy / `AudioDeviceInfo` rather than `DEVICE_TYPE_LE` alone (fixes `DEVICE_TYPE_DUAL`), include LE Audio in `queryActiveMediaDevices()` fallback, cache `findMediaStrategy()`, and extract shared `switchBluetoothAudio()` helper used by both `TvSettingsActivity` and `QuickSettingsActivity`.

---

## Batch 2 — Activity Lifecycles, Threading & State Races
- [x] **`TvSettingsActivity.kt`**:
  - Use `enableEdgeToEdge()`.
  - Handle `Settings.ACTION_SETTINGS` and `com.jio.franklin.action.SETTINGS` (reset `paneRequest = null`).
  - Fix cold-launch `ACTION_APPLICATION_DEVELOPMENT_SETTINGS` by checking live `DEVELOPMENT_SETTINGS_ENABLED` directly when routing the intent.
  - Preserve `pendingAdminRequest` cleanly without clobbering on unrelated intents.
  - Offload ALL ~35 synchronous binder/disk/storage callbacks (`ejectExternalVolume`, `setSystemLocale`, `setHdrConversionMode`, `setDefaultAppRole`, `forceStopApp`, `setMediaVolumePercent`, `setDeviceName`, `DialCastService.setEnabled`, etc.) onto `lifecycleScope.launch(Dispatchers.IO)`.
  - Replace broad uncancelled `refreshAllTelemetry()` storms with targeted, cancelable per-domain refresh jobs (`refreshDisplayJob`, `refreshSystemJob`, `refreshStorageJob`, `refreshAppsJob`, `refreshPrivacyJob`, `refreshAccessibilityJob`, `refreshAccountsJob`, `refreshDevJob`) so rapid toggles never race or re-scan all installed apps.
  - Observe `android.media.VOLUME_CHANGED_ACTION` / `STREAM_MUTE_CHANGED_ACTION` so remote volume/mute keys keep UI live.
  - Remove dead `onOpenLanguageSettings` callback.
- [x] **`QuickSettingsActivity.kt`**:
  - Use `enableEdgeToEdge()`.
  - Add `onNewIntent()` to toggle-dismiss Quick Settings cleanly when re-invoked while open.
  - Pause/stop active controller work cleanly in `onStop()` (`wifiController.setVisible(false)`, `bluetoothController.stopScan()`, `bluetoothController.setDiscoverable(false)`) and resume in `onStart()` (zero background scanning/discoverability leak on Home press).
  - Cancelable `refreshTelemetryJob` / `refreshDisplayJob` so concurrent callbacks never overwrite optimistic toggles; stop overwriting optimistic display mode immediately in `selectDisplayMode()`.
  - Observe live hardware volume/mute changes and live Lullaby state changes while open.
  - Offload `setVolume`, `setMuted`, `cycleLullaby`, `startScreensaver`, `sleep`, `restart`, and `DisplayModeGuard.apply` to `Dispatchers.IO`.

---

## Batch 3 — Focus Traps, Navigation & Motion Polish
- [x] **Fix All Focus Traps & Input Bugs**:
  - `TvSettingsScreens.kt`: pass `adjustOnSelect = true` on `DisplaySoundPane` Volume `FranklinSlider` so D-pad Left returns to sidebar.
  - `TvSettingsScreens.kt`: fix sidebar `DirectionRight` category-switch race using `pendingEnterCategory` + `FranklinInitialFocusEffect`.
  - `RecentsScreen.kt`: fix stuck `longClicked[0]` swallowing next OK click (reset on `ACTION_DOWN` `repeatCount == 0` & focus loss, track `pressedDown`, use `isTvSelectKey()`), restore focus to neighbor card on close, add `FranklinInitialFocusEffect`, add draw-phase scrim fade + `FranklinStaggerHost` + `.franklinPressDip()`.
  - `TvSettingsScreens.kt`: fix `AppInfoPage` focusing disabled `"Open"` button; fix Default Apps dialog (replace broken outer-window `FranklinBottomSheet` with scrollable `FranklinSingleChoiceDialog` or inner-focused scrollable sheet); fix `StoragePane` `paneFirstFocusTarget()`; fix `PowerSleepPane` non-scrollable `Column` → `LazyColumn`; fix `AboutPane` setting `buildHint` before PIN succeeds; fix `focusKeys.remove(stack.size)` off-by-one in `AppsPane` & `PrivacySecurityPane`; add focus return on `AccountsPane` & `AccessibilityPane` (and focus active font scale row).
  - `NetworkSettingsPane.kt` & `BluetoothSettingsPane.kt`: fix stale `lastFocusedSsid` / `lastFocusedAddress` return-focus jump when returning from Ethernet/SavedNetworks/AddNetwork/Pairing; add timeout for `joinWifiRequest`; prune `rowFocusBySsid`/`pairedRowFocus`; remove dead outer `BackHandler` around `FranklinDialogOverlay`; handle focus when forgetting the last saved network.
  - `QuickSettingsSheet.kt`: fix unkeyed `remember` initial focus in `RemotesPage` & `AudioOutputPage`; add `.suppressSelectKeyUp()`; allow `Key.Escape` alongside `Key.Back` in transition lock (same in `SettingsPages.kt`).
  - `AppAccessScreens.kt`: stabilize `PermissionGroupApps` row order while on screen so toggling doesn't teleport rows across headers; scroll to off-screen `focusKey` before requesting focus.
- [x] **Motion & Transition Unification**:
  - Migrate `BluetoothSettingsPane.kt` from raw `when (subpage)` onto `SettingsPages(...)` (using `::enumDepth`) with proper `detailDevice` snapshotting while animating out and hoisted `BackHandler`.
  - Hoist all `BackHandler`s above `SettingsPages(...)` in `SystemPane`, `AboutPane`, and `AccessibilityPane`.
  - Animate sidebar dim via draw-phase `graphicsLayer { alpha = ...; compositingStrategy = ModulateAlpha }`.
  - Replace ALL 9 `delay(16/32)` focus hacks and 20+ bare `LaunchedEffect { requestFocus() }` calls with `FranklinInitialFocusEffect` (plus `LazyListState.scrollToItem` for off-screen active items).
  - Ensure `.focusGroup().focusRestorer(...)` is paired on non-lazy/panel containers across all panes.

---

## Batch 4 — Compose Performance, Design Consistency & Orphan Purge
- [x] **Compose Hot-Path Optimizations (Mali-G31 / 2 GB RAM)**:
  - Stabilize `LocalSettingsToast` & `LocalPinGate` lambdas in `TvSettingsRoot`.
  - Remove per-frame `animateColorAsState` composition reads on sidebar items in `TvSettingsScreens.kt` (use `ClickableSurfaceDefaults.colors` instant swap matching `FranklinSettingRow`).
  - Fix `QuickSettingsSheet.kt`: make `fadeInOnArrival` zero-cost when `!arrived` (or `Modifier.Node`), replace 4× `rememberLoadingPulse()` `InfiniteTransition`s with single-clock `FranklinSkeletonHost` + `FranklinSkeletonBox`, convert `TileContent` to `data class`, memoize `remotesTile` & `AudioOutputPage` filtering, fix `dateFormat` locale key.
  - Fix `appIconCache` & `loadAppIcon`: call `drawable.mutate()`, target 64px, cap cache & wire `onTrimMemory`, skip `Dispatchers.IO` coroutine on cache hit, hoist `LocalContext.current` out of lazy items (`FranklinAppListRow`, `AppIconBadge`).
  - Offload main-thread composition work in `TvSettingsScreens.kt` (`assets.locales` sort, `DialCastService.isEnabled`, `accessibilityServiceSummary`).
  - Add missing `key` (61 items) and `contentType` (136+ items) across all `LazyColumn` / `LazyHorizontalGrid` containers.
  - Replace non-suspending `LaunchedEffect`s with `SideEffect` / state callbacks; hoist inline `RoundedCornerShape` / `listOf` allocations.
- [x] **Design System, WCAG & Shared Atoms**:
  - Fix WCAG contrast fail on focused Out-of-Range `"Forget"` (`colors.onPrimary` on `colors.primary`) in `NetworkSettingsPane.kt`.
  - Fix icon-set mixing in `QuickSettingsSheet.kt` (use `quickAccessoryIcon` / consistent `QuickSettingsIcons` across the sheet, remove unused `TextSize`) and `RecentsScreen.kt` (remove raw `Icons.Rounded.PlayArrow`).
  - Extract shared `SettingsAtoms.kt` (`SettingsIconTile`, `SettingsNoteRow`, `SettingsSignalBars`, `SettingsSummaryRow`) eliminating 4 duplicated visual atoms between `NetworkSettingsPane` and `BluetoothSettingsPane`.
  - Replace hand-rolled `FranklinAppListRow` with `FranklinSettingRow`; replace `AppAccessScreens` `switchTrailing` with `FranklinToggleRow`; extract `externalTrailing`.
  - Fix concentric rounding (`FranklinRecentAppCard`, `QuickVolumeRow`, `AppInfoPage`, `RecentsScreen`), hardcoded `"JHSD200"` string, Font Size checkmark consistency, duplicate Audio Output lists, and clickable no-op loading/empty rows.
- [x] **Orphan & Dead Code Removal**:
  - Delete all unused imports, parameters (`onOpenLanguageSettings`, `PrivacySecurityPane.onShowToast`, `SpecialAccessList.onNavigate`, `PermissionGroupApps` 3 params, `SubPage.subtitleIsError`, `RecentsActions.dismiss`), and dead helpers.
