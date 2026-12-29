# Franklin OS — Complete Animation, Scroll, Sidebar & Focus Conflict Fix Plan

**Date:** 2026-12-28  
**Scope:** OS overlays (`FrameworksResFranklinProduct`, `powerhint.json`), shared `core-ui`, `FranklinNuvioLauncher`, `tv-ui` (`tv-settings`, `voice-overlay`, `tv-ime`, `remote-setup`), `FranklinFiles`, and `FranklinBrowser`.  
**Target Hardware:** Jio JHSD200 (`franklin`, S905X2, Mali-G31 r47p0 Vulkan, 1920×1080 @ 60Hz, 2 GB RAM, AOSP 17).  
**Rule:** Every entry below is code-verified with exact file paths and line numbers — zero guessing.

---

## 1. OS-Wide Window Transitions, App Launch & Power Hints

### 1.1 Fix `FrameworksResFranklinProduct` Task / Activity / Wallpaper Animations
**Files:**
- `overlay/FrameworksResFranklinProduct/res/anim/franklin_task_open_enter.xml`
- `overlay/FrameworksResFranklinProduct/res/anim/franklin_task_open_exit.xml`
- `overlay/FrameworksResFranklinProduct/res/anim/franklin_task_close_enter.xml`
- `overlay/FrameworksResFranklinProduct/res/anim/franklin_task_close_exit.xml`
- `overlay/FrameworksResFranklinProduct/res/values/styles.xml`

**Proven Conflicts:**
1. **`showBackdrop="true"` + `backdropColor="#FF191A1E"` on all 4 anims** injects an opaque `#191A1E` ColorLayer behind transitions, causing a mid-transition dark dip (both windows translucent simultaneously) AND double-zoom opaque flashes on trampoline launches (e.g., YouTube `ShellActivity → MainActivity`) and translucent activities (`ChannelLaunchActivity`). Real Google TV `LauncherX` uses **zero `showBackdrop`**, **zero `backdropColor`**, **zero `hasRoundedCorners`**, and **zero `zAdjustment`**.
2. **`franklin_task_open_exit.xml:27`** stops at `toAlpha="0.4"` (snapping off abruptly at `350ms`); **`franklin_task_close_exit.xml:28-36`** reaches `alpha=0.0` at `200ms` while `<scale>` runs to `240ms` (40ms invisible tail) and `close_enter` runs to `300ms`.
3. **`styles.xml:12-15` (`Animation.Wallpaper`)** hijacks the wallpaper window itself with `zAdjustment="top"` + opaque `#191A1E` backdrop + zoom; **`Animation.Translucent`** is not overlaid at all (falls back to AOSP phone slide-from-right).
4. **`androidprv:hasRoundedCorners="true"`** forces extra Mali-G31 rounded-corner clip shaders on a sharp-cornered TV display.

**Fix:**
- Remove `showBackdrop`, `backdropColor`, `hasRoundedCorners`, and `zAdjustment` from all 4 task/activity transition XMLs.
- Align curves with Google TV `LauncherX` (fast, zero dark dip, clean depth motion):
  - `franklin_task_open_enter.xml`: `scale 0.94→1.0` (`260ms`, `fast_out_extra_slow_in`) + `alpha 0.0→1.0` (`160ms`, `linear_out_slow_in`).
  - `franklin_task_open_exit.xml`: `scale 1.0→1.03` (`240ms`, `fast_out_slow_in`) + `alpha 1.0→0.0` (`180ms`, `fast_out_linear_in`).
  - `franklin_task_close_enter.xml`: `scale 1.03→1.0` (`240ms`, `fast_out_extra_slow_in`) + `alpha 0.0→1.0` (`180ms`, `linear_out_slow_in`).
  - `franklin_task_close_exit.xml`: `scale 1.0→0.94` (`200ms`, `fast_out_slow_in`) + `alpha 1.0→0.0` (`180ms`, `fast_out_linear_in`).
- In `styles.xml`:
  - Remove the hijacked `Animation.Wallpaper` zoom/backdrop override; add clean fade-only `Animation.Translucent` so translucent/trampoline activities never play AOSP phone slides.
  - Keep `wallpaperOpen*`/`wallpaperClose*` clean without `showBackdrop`.

### 1.2 PowerHint `LAUNCH` CPU + GPU Boost (Already Applied on `falcon`)
**File:** `/home/falcon/aosp17/device/amlogic/g12-common/configs/power/powerhint.json`
- **Conflict:** `LAUNCH` only set `TATopAppUclampMin=100` (missing CPU `performance` governor and GPU `666 MHz`), while `INTERACTION` dropped GPU from `500 MHz → 285 MHz` after `1.0s` mid-app-launch (e.g., while YouTube Cobalt compiles shaders).
- **Fix Applied:** Added `LAUNCH → CPUScalingGovernor="performance" (5000ms)` + `LAUNCH → GPUMinFreq="3" (666 MHz, 5000ms)` and extended `INTERACTION → GPUMinFreq="2"` to `1500ms`.

### 1.3 App Window Themes Fighting OS Task Animations
- **`FranklinBrowser`** (`franklin-browser/app/src/main/res/values/themes.xml:3-13`, `AndroidManifest.xml:174`):
  - Remove `windowContentTransitions="true"`, `windowEnterTransition`, and `windowExitTransition` (fighting OS task transitions).
  - Match `windowBackground` (`#FF191A1E`) and set `windowAnimationStyle="@null"` on translucent `ChannelLaunchActivity`.
- **`FranklinFiles`** (`franklin-files/app/src/main/java/me/zhanghai/android/files/settings/SettingsActivity.kt:73`):
  - Remove deprecated `overridePendingTransition(fade_in, fade_out)`.

---

## 2. Shared `core-ui` Motion, 2D Sliding Indicator & Scroll Engine

### 2.1 Fix All 6 Bugs in `FranklinSlideIndicator.kt` (True 2D Draw-Phase Glide — Sidebars, Top Bar, Filter Rows, Apps Hub & Pinned Apps)
**File:** `tv-ui/core-ui/src/main/java/com/jio/franklin/ui/components/FranklinSlideIndicator.kt`

**Proven Bugs:**
1. **60Hz parent recomposition on scroll (`lines 61, 85, 304-314`):** `rects` was a `mutableStateMapOf` mutated by `onPlaced` on every scroll frame and read in Composition inside `rememberFranklinSlideIndicator`.
2. **`scrollCorrection` teleportation (`lines 211-262`):** On rapid focus hop while scrolling or on focus exit (`focusedKey == null`), overwriting/clearing `targetRect` snapped `scrollCorrection` back to `Offset.Zero` without first baking the previous scroll delta into `left`/`top`, teleporting the white pill backward for 1 frame or while fading out.
3. **16ms unfocus debounce < 16.67ms 60Hz frame (`line 322`):** `delay(16L)` raced 1-frame sibling focus hops, causing the pill to start fading and snap to the next item instead of gliding.
4. **Per-frame `Brush.linearGradient` + `List` allocation in `drawBehind` (`lines 118-127`).**
5. **Wasted `Color.Unspecified` animation coroutine** on `selection.moveTo` (`line 309`).
6. **`focusScale` desync / Z-order bleed on `FranklinAppTile`:** Expanding `focusScale = 1.045f` in `drawBehind` desynced from `franklinFocusLift` (curve, timing, press-dip, corners) and bled underneath neighbor foregrounds.

**Fix:**
- Keep `rects` as a plain **`HashMap<Any, Rect>()`** (NEVER snapshot-observed in Composition!). Track only a lightweight `itemSizes = mutableStateMapOf<Any, Size>()` (updated ONLY when an item first appears or actually changes width/height — zero writes during scroll!) plus a `drawVersion` invalidation counter ONLY if needed outside animation.
- In `SlideLayer`:
  - Animate **`left`, `top`, `width`, `height`, and `corners`** with `FranklinMotion.pillSpring()` (full 2D glide for vertical sidebars, horizontal rows, and 2D grids!).
  - Maintain `lastScrollOffset: Offset` so when `moveTo(...)` switches to a new key (or fades out to `null`), it **first folds `lastScrollOffset` into `left.snapTo(left.value + dx)` / `top.snapTo(top.value + dy)`** before animating — **100% eliminating any teleportation** during scroll or exit!
  - Skip `color.animateTo(...)` when `target == Color.Unspecified`.
  - Keep `focusScale = 1.0f` for flush, conflict-free alignment (zero neighbor bleed, zero corner/press-dip desync).
- Raise unfocus debounce from `16L` → **`36L` ms** (~2 frames at 60Hz) so fast D-pad hops between siblings NEVER snap.
- Cache per-item resting `Brush` by `(rect, resting, restingGradientEnd)` in a plain `HashMap` inside `FranklinSlideIndicatorState` (zero per-frame Draw allocations).
- Add a clean `franklinSlideIndicatorHost` + `LocalFranklinSlideIndicator` pattern used identically by:
  - Top bar nav pill & status icons (`FranklinNavPill`, `FranklinTopNavBar`)
  - Button groups & filter rows (`FranklinButtonGroup`, `FranklinFilterRow`)
  - **Every vertical sidebar**: TV Settings (`TvSettingsRoot`), `FranklinFiles` (`FilesSidebar`), `FranklinBrowser` (`BrowserSettingsScreen` rail & `ArcSidebar` tabs)
  - **App grids & rows**: `AppsScreen` (`LazyVerticalGrid`) & `FranklinPinnedAppsRow` (`LazyRow`) — with `FranklinAppTile` using flush `focusedScale = 1.0f` inside a slide host (no conflicting `franklinFocusLift` / `animateItem()` layer detachment!).

### 2.2 Fix `FranklinMotion.kt` Detach Bugs, Layer Allocation & Smooth Settings Stagger/Pane Transitions
**File:** `tv-ui/core-ui/src/main/java/com/jio/franklin/ui/motion/FranklinMotion.kt`

**Proven Bugs & Fixes:**
1. **`FranklinEnterNode` (`lines 293-348`):**
   - On `onDetach()`, reset `progress` to `1f` (via `progress = Animatable(1f)` or state flag) so detached-mid-entrance items can NEVER stick permanently translucent/shifted on reattach.
   - Trigger `invalidatePlacement()` in `onAttach()` when starting entrance so frame 1 is guaranteed hidden before rising in.
   - Tune `Stagger` for unmistakable, crisp TV smoothness on 60Hz Mali-G31: `StepMs = 36`, `MaxIndex = 7`, `Rise = 14.dp`, `Duration.Base = 260`.
2. **`FranklinFocusLiftNode` & `FranklinPressDipNode` (`lines 422-625`):**
   - Reset `scale` (`1f`) and `elevationProgress` (`0f`) on `onDetach()` as well as `onReset()`.
   - Only use `placeWithLayer` when `isFocused || scale.value != 1f || elevationProgress.value > 0.005f` (zero idle graphicsLayer allocation at rest!).
   - In `FranklinFocusLiftNode.restartCollection()`, don't clobber `isFocused` on update if already focused.
3. **`tabExit()` (`lines 207-211`) & `screenPopExit()` (`lines 225-228`):**
   - Fix `tabExit()` to use **`Duration.ExitFast` (`110ms`)** instead of `Duration.Quick` (`200ms`) to eliminate dual-screen overlap on Mali-G31.
   - Align `screenPopExit()` so `fadeOut` and `scaleOut` both finish cleanly at `160ms` (zero invisible tail).
4. **Upgrade `paneTransition(direction: Int = 0)` (`lines 189-192`):**
   - Replace legacy plain crossfade (`fadeIn(200) + fadeOut(100)`) with a **directional spatial pane glide** tuned to pair cleanly with `FranklinStaggerHost` WITHOUT double-alpha muddiness:
     - Incoming pane: crisp `fadeIn(tween(120, Ease.Entrance, delayMillis = 30))` + subtle `slideInVertically(tween(240, Ease.Entrance)) { 18 * dir }` (when `dir != 0`) so the incoming page glides cleanly in the sidebar's travel direction while its staggered sections cascade smoothly into place!
     - Outgoing pane: fast clear `fadeOut(tween(90, Ease.Standard))` + subtle `slideOutVertically(tween(110, Ease.Standard)) { -12 * dir }`.

### 2.3 Fix `FranklinPosterCard.kt`, `FranklinCarousel.kt`, `FranklinDialog.kt`, `FranklinSideSheet.kt`
- **`FranklinPosterCard.kt:145-181`:** Cancel `activePress[0]` and reset `pressedDown[0]` on focus loss (`onFocusChanged { if (!it.isFocused) ... }`) so a card can never stick at `0.955f`.
- **`FranklinCarousel.kt` — Upgrade to Apple TV 3.2.0-Verified Hero Banner Motion (Zero Guesses):**
  - *Decompiled Apple TV 3.2.0 (`com.apple.atve.androidtv.appletv` `MediaShowcaseCollection` / `MediaShowcaseLockup` in `mx5.m`, `e96`, `i6` case 25, `r94` case 18, `wg1`, `k57`, `ypb.R`, `c57`, `yt5` cases 5–6):*
    1. **Critically-damped horizontal slide (`wg1.java` + `d87.java`):** `HorizontalPager.animateScrollToPage` driven by `spring(dampingRatio = 1.0f [NoBouncy], stiffness = 200f)` — smooth cinematic glide with zero bounce and zero hard stop.
    2. **50% horizontal backdrop parallax (`i6.java` case 25 + `e96.java:181`):** Draw-phase `graphicsLayer { translationX = -(((page - currentPage) - currentPageOffsetFraction) * pageWidth) / 2f }` so incoming hero artwork glides at **0.5× the viewport speed** for rich depth instead of a flat card slide or muddy static crossfade.
    3. **Vertical scroll parallax (`r94.java:237-238` + `i6.java:779`):** As the user scrolls down from the hero into the shelves below, the backdrop shifts downward at **66.7% (`scrolledOut * height / 1.5f`)** of scrolled-out distance.
    4. **Viewport-fraction-coupled metadata dissolve (`r94.java:228-236` + `tg3` case 3):** Metadata alpha is coupled directly to the pager's progress (`graphicsLayer { alpha = visibleFraction }`) with subtle directional parallax (`translationX`) — zero detached timer fights and zero layout resizing (`using null`).
    5. **Dual-scrim legibility (`yt5.java` cases 5–6):** Top `160.dp` `Black 20%→0%` linear scrim + bottom-left `700.dp` radial scrim (`Black 60%→0%`) via `drawWithCache` (protects nav bar & title/CTA without muddying the right-side hero subject).
    6. **Live auto-advance progress-pill page indicator (`k57.java` + `ypb.R` + `c57.java`):** Inactive dots (`6–8.dp`) expand smoothly (`300ms`) into an active capsule (`24–26.dp`) containing a **live `0f→1f` progress fill** driven in Draw-phase only by the auto-advance timer (`AutoAdvanceMillis`) — no recompositions per frame!
  - *Franklin TV D-pad preservation + bug fixes:* Keep focusable `actions` (`Watch Now` / `Details`) mounted **outside** the sliding pager so Left/Right paging glides the full Apple TV parallax hero seamlessly without ever dropping or jumping D-pad focus; eliminate the illegal `pages.remove/add` mutation during Composition (`FranklinCarousel.kt:272-276`) and remove the sluggish `700ms / 1.045f` zoom-settle (`HeroSettleFrom`).
- **`FranklinDialog.kt:132-160, 386-432, 513-544`:** Clear `FLAG_DIM_BEHIND` (`dimAmount = 0f`) inside `SideEffect` (matching `FranklinSideSheet`) to eliminate the frame-1 double-dim flash.
- **`FranklinSideSheet.kt:101-110, 202-210`:** Move `dialogWindow` mutations inside `SideEffect`, and add `using null` to `FranklinSideSheetPages`.
- **`FranklinFilterDropdown.kt:249-256`:** Replace `expandVertically`/`shrinkVertically` (which resizes the Android `PopupWindow` every frame on Mali-G31) with GPU-only `fadeIn` + `scaleIn(transformOrigin = TopCenter)` / `fadeOut`.

---

## 3. Settings Main Pages, Smooth Stagger & Gliding Sidebars Everywhere

### 3.1 TV Settings (`tv-ui/tv-settings`)
**Files:** `TvSettingsScreens.kt`, `SettingsPages.kt`, `FranklinSettingsRows.kt`
- **Gliding Sidebar (`TvSettingsScreens.kt:354-460`):** Now powered by the upgraded 2D `FranklinSlideIndicator` (smooth spring vertical glide on both selected pill & white focus fill, zero 60Hz scroll recomposition, zero 16ms snap race). Reduce `SidebarSettleMs` from `140L` → **`90L`** so the right pane responds right as the highlight lands.
- **Smooth Main-Page Transitions & Crisp Stagger (`TvSettingsScreens.kt:483-495`, `SettingsPages.kt:48-58`, `FranklinSettingsRows.kt:55-90`):**
  - Replace `FranklinMotion.paneTransition()` with directional `FranklinMotion.paneTransition(direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1) using null`.
  - Remove the **duplicate nested `FranklinStaggerHost`** conflict: keep `FranklinStaggerHost` cleanly at the active page leaf (`SettingsPages` already creates one for its page; panes without `SettingsPages` like `Power` and `Developer` get one directly) so category switching never double-wraps or double-claims stagger slots.
  - Allow individual rows inside top-level `FranklinSection`s (or up to `MaxIndex = 7` items/sections) to cascade smoothly with `36ms` step + `14dp` rise (GPU layer only, 0 recompositions), so switching between `Network`, `Accounts`, `Display`, `Remotes`, `Apps`, `Storage`, `System`, `About` feels unmistakably fluid and modern instead of a flat legacy crossfade!
- **`QuickSettingsSheet.kt:211-238`:** Keep horizontal sheet slide clean without competing vertical stagger on the very first frame (delay stagger or omit vertical rise on root sheet open), and stop `fadeInOnArrival` from keeping a permanent `graphicsLayer` at rest.
- **`RecentsScreen.kt:242-280` & `RecentsActivity.kt:95-139`:** Emit `PressInteraction` on `RecentTile` (fixing dead `franklinPressDip`) and animate scrim/card exit before calling `finish()`.

### 3.2 Launcher Settings (`franklin-nuvio-launcher/.../SettingsScreen.kt`)
- Add `using null` to `AnimatedContent` (`line 378`) so category switches never animate layout bounds, and wrap section content in `FranklinStaggerHost`.
- Wrap `FranklinNavPill` (`FranklinNavPill.kt:114`) and `FranklinTopNavBar` (`FranklinM3eComponents.kt:283`) items in `key(...)` so `franklinSlideItem` keys stay stable across tab reordering.

### 3.3 `FranklinFiles` (`franklin-files`) — Storage/Sort Reset Bugs, Instant Launch & Smooth Internal Controls
**Files:** `FranklinFilesActivity.kt`, `FranklinFilesViewModel.kt`, `FranklinFilesApp.kt`, `FranklinNetworkAndToolsScreens.kt`, `res/values/themes.xml`

**Live-Verified & Code-Verified Bugs:**
1. **800ms cold-start delay with zero instant launch feedback (`TotalTime: 795ms`):**
   - `Theme.FranklinFiles` only sets flat `#191A1E` `windowBackground` (no branded icon launch drawable), and `FranklinFilesViewModel.init()` runs `defaultInternalPath()`, `StorageVolumeListLiveData`, `bindDirectory()`, and `refreshStorageSpace()` eagerly before frame 1 paints.
2. **Switching storage & sorting does not reset state cleanly (`FranklinFilesViewModel.kt:492-507, 593-610, 710-725`, `FranklinFilesApp.kt:1176, 1228`):**
   - `bindDirectory()` sets `isLoading = true` **without clearing previous `rawFiles`/`files`** → old storage's files remain visible during load instead of resetting cleanly.
   - Switching storage (`Internal ↔ USB ↔ Shortcuts ↔ Network`) keeps stale `sortBy`/`sortOrder` and stale `LazyColumn`/`LazyVerticalGrid` scroll offsets (`firstVisibleItemIndex` stays scrolled down on the new storage!).
   - Changing sort (`Name` / `Date` / `Size`) keeps the list scrolled mid-way down instead of resetting to top, and toggling `trailingText = "↑"/"↓"` changes sort button widths on click.
3. **Half-baked internal controls & jank:**
   - `FilesSidebar` (`lines 530-655`) and `FileListRow` (`lines 1388-1444`) use Composition-phase `by animateColorAsState` (20 recompositions per tap!) and have **no gliding `FranklinSlideIndicator`**.
   - `FileGridTile` (`lines 1558-1575`): dead press-dip + orphan `KeyUp` click bug.
   - No smooth transition on `List ↔ Grid` view toggle, directory changes, or `FilesPage` switches (`AnimatedContent` missing `using null`), and `Multi-Select` action bar snaps height (50dp jump).

**Fixes:**
- **Instant branded launch:** Add crisp `#191A1E` + centered monochrome Files vector `<layer-list>` `windowBackground` in `Theme.FranklinFiles`, and defer initial `bindDirectory`/`refreshStorageSpace` until after frame 1 paints so the UI shell appears immediately with a clean loading/stagger entrance.
- **Clean storage & sort reset:** Clear `rawFiles = emptyList()` & `files = emptyList()` on root/storage switch in `selectSidebarEntry()` / `bindDirectory()`, reset sort to `NAME ASC` when switching storage roots (keeping chosen sort while browsing subfolders within the same storage), and reset `listState` / `gridState` scroll to `(0, 0)` on `currentPath`, `activeSidebarId`, `sortBy`, or `sortOrder` change! Keep sort button widths stable (fixed direction icon slot) so the sliding pill never jitters.
- **Smooth internal controls & ultra-quick Files stagger:** Wire 2D `FranklinSlideIndicator` onto `FilesSidebar`, add `AnimatedContent(... using null)` across `FilesPage` and `List ↔ Grid` switches, remove all Composition-phase `by animateColorAsState` on `FileListRow` / `SidebarNavItem`, fix `FileGridTile` `PressInteraction` + `pressedDown` guard, and use `expandVertically`/`shrinkVertically` on the Multi-Select bar. Add a **crisp, ultra-quick GPU-only `graphicsLayer` stagger** (`stepMs = 18–22ms`, `durationMs = 160–180ms`, `rise = 8–10.dp`, capped to the first `10` visible rows / `12` grid tiles, keyed on `currentPath + activeSidebarId + viewMode + sortKey`, zero Composition recomposition!) so opening folders, switching storage/categories, toggling List↔Grid, and re-sorting cascade cleanly into place without ever feeling slow or sluggish.

### 3.4 `FranklinBrowser` (`franklin-browser`) — 1.2s Cold-Start Delay, Sidebar Focus Trap (Can't Reach Tabs/Dock), Sidebar Snap & Internal Controls
**Files:** `MainActivity.kt`, `TVBro.kt`, `FranklinTvShell.kt`, `FranklinBrowserRoot.kt`, `ArcSidebar.kt`, `BrowserSettingsScreen.kt`, `LibrarySideSheet.kt`, `NewTabStartCanvas.kt`, `QuickCommandBarDialog.kt`, `NativeVideoPlayerOverlay.kt`, `SendFromPhoneScreen.kt`, `res/values/themes.xml`

**Live-Verified & Code-Verified Bugs:**
1. **D-pad focus trapped at `New Tab` — impossible to reach `TODAY · N` tabs or bottom utility dock (`Bookmarks`/`History`/`Downloads`/`Send`/`Settings`) [OS-WIDE COMPOSE FOCUS BUG FOUND!]:**
   - **Live ADB proof on `RFLSBBGD2163813` (`uiautomator dump` after `DPAD_DOWN` × 4):** Pressing `DPAD_DOWN` from `New Tab` (`[16,216][316,312]`) **jumped BACK UPWARDS to Favorite #2 (`[105,130][201,216]`)**, then `DPAD_DOWN` went back to `New Tab`, looping forever!
   - **Exact Compose 1.12.1 root cause (`FocusTargetNode.kt:251` + `FocusRequesterModifierNode.kt:112`):** `fetchFocusProperties()` walks **UP/LEFT** (`visitSelfAndAncestors`), while `FocusRestorerNode.restoreFocusedChild()` walks **DOWN/RIGHT** (`visitSelfAndChildren`). Therefore **`.focusRestorer()` MUST ALWAYS COME BEFORE `.focusGroup()`** (or before `LazyColumn`/`LazyRow`'s internal `ScrollableNode` `FocusTargetModifierNode`)!
   - `ArcSidebar.kt:109-110` wrote **`.focusGroup().focusRestorer()` BACKWARDS** on the outer `Column`! That caused `Column`'s `.focusRestorer()` to leak onto every direct child (`Row 3 Favorites`, `Row 4 New Tab`, `LazyColumn` tabs, `Row 6 Bottom Dock`). When pressing `DPAD_DOWN` from `New Tab` into `LazyColumn`, entering the tab row triggered the leaked `FocusRestorerNode.onEnter` → `visitSelfAndChildren` hit `Row 3 Favorites` FIRST and **stole focus back up to Favorite #2**, cancelling entry into the tabs list and bottom dock!
   - **OS-wide audit:** The exact same backwards `.focusGroup().focusRestorer()` bug exists in **65+ call sites across ALL 4 repos**:
     - `franklin-browser`: `ArcSidebar.kt:110`, `BrowserSettingsScreen.kt:117, 271`, `QuickCommandBarDialog.kt:197`, `NativeVideoPlayerOverlay.kt:225`, `SendFromPhoneScreen.kt:96`.
     - `franklin-files`: `FranklinFilesApp.kt:540, 870, 1006, 1204, 1259`.
     - `tv-ui`: `core-ui` (`FranklinButtons.kt:151`, `FranklinDialog.kt:176, 433, 549`, `FranklinSideSheet.kt:138`, `FranklinActionMenu.kt:176`), `tv-settings` (`TvSettingsScreens.kt`, `BluetoothSettingsPane.kt`, `NetworkSettingsPane.kt`, `AppAccessScreens.kt`), `remote-setup` (`SetupWizardScreen.kt:614`), `voice-overlay` (`AssistantOverlay.kt:484`, `FullScreenAssistant.kt:75, 158`).
     - `franklin-nuvio-launcher`: `AppsScreen.kt:250`, `FranklinM3eComponents.kt:394`, `SearchScreen.kt:1224, 1448, 1603`, `LiveTvSearch.kt:415`, `OnDemandSearch.kt:167`.
   - **Bonus hidden-WebView focus leak (`FranklinBrowserRoot.kt:145`):** While `state.isStartPage == true`, `AndroidView(tabsContainer)` remains focusable underneath `NewTabStartCanvas` (`br_down4.xml` showed `WebView focused="true"` simultaneously!).
2. **1,195ms cold-start delay with zero instant launch feedback (`TotalTime: 1195ms`):**
   - Live logcat proved `WebViewFactory.Loading com.android.webview` + `SandboxedProcessService0` runs **synchronously on the main thread (`586ms`!)** inside `MainActivity.onCreate()` / `loadTabs()` BEFORE frame 1 even paints — even when opening directly onto the pure-Compose `NewTabStartCanvas`!
   - `themes.xml:3-13` sets conflicting `windowContentTransitions="true"` + `@android:transition/fade` (fighting OS task zoom/fade) and mismatched `#FF121316` background with no launch logo drawable.
3. **Snapping & un-animated internal controls:**
   - `ArcSidebar` (`FranklinBrowserRoot.kt:107-118`) snaps `184dp` in 1 frame on expand/collapse; `TODAY · N` open tabs list (`ArcSidebar.kt:329-346`) has no gliding `FranklinSlideIndicator`.
   - `BrowserSettingsScreen.kt:162-212`: left settings rail has no gliding `FranklinSlideIndicator`; right panel switches with raw `when` (no directional `AnimatedContent`, no `FranklinStaggerHost`).
   - `LibrarySideSheet.kt:126-140`, `SendFromPhoneScreen`, `NativeVideoPlayerOverlay`, and `FindInPageFloatingBar` mount/unmount with zero transitions; `CursorDrawerDelegate.kt:495-507` doesn't cancel prior `ValueAnimator`.

**Fixes:**
- **Fix ALL backwards `.focusGroup().focusRestorer()` OS-wide → `.focusRestorer().focusGroup()`** (on `Column`/`Row`/`Box`; on `LazyColumn`/`LazyRow`/`LazyVerticalGrid`, `.focusRestorer()` alone already targets `ScrollableNode`'s internal `FocusTargetModifierNode`, or `.focusRestorer().focusGroup()` if explicitly grouped). In `ArcSidebar.kt`, fix line 109–110 to `.focusRestorer().focusGroup()` so `DPAD_DOWN` traverses cleanly from Top Strip → URL → Favorites → New Tab → `TODAY · N` open tabs → Bottom Utility Dock (`Bookmarks`/`History`/`Downloads`/`Send`/`Settings`) with zero bounce-back! Also toggle `tabsContainer.descendantFocusability = if (state.isStartPage) FOCUS_BLOCK_DESCENDANTS else FOCUS_AFTER_DESCENDANTS`.
- **Instant launch (<400ms first paint):** Add crisp `#191A1E` + centered monochrome Browser globe `<layer-list>` `windowBackground`, remove conflicting `windowContentTransitions` / `windowEnterTransition` / `windowExitTransition`, and **defer `WebEngineFactory.initialize(...)` + WebView inflation until after frame 1 draws** (`decorView.post` / on first real webpage navigation) so `NewTabStartCanvas` paints immediately!
- **Gliding sidebars & smooth internal controls:** Wire 2D `FranklinSlideIndicator` onto `BrowserSettingsScreen` rail AND `ArcSidebar`'s `TODAY · N` tabs list; animate `ArcSidebar` expand/collapse + overlay/sheet transitions (`BrowserSettingsScreen`, `SendFromPhoneScreen`, `LibrarySideSheet`, `FindInPageFloatingBar`, `NativeVideoPlayerOverlay`) with `FranklinMotion` + `FranklinStaggerHost` (`using null`); ensure `NewTabStartCanvas` tiles use smooth `franklinFocusLift`; cancel prior `ValueAnimator` in `CursorDrawerDelegate`.

---

## 4. Launcher Root Scroll & Screen-by-Screen Conflict Fixes

### 4.1 Fix Root `LocalBringIntoViewSpec` Clobber (HIGHEST IMPACT!)
- **`MainActivity.kt:696-713`:** Stop overwriting `NuvioTheme`'s `rememberFranklinBringIntoViewSpec()` with `NuvioScrollDefaults.smoothScrollSpec`!
- **`NuvioScrollDefaults.kt:12-33`:** Replace the broken `spring(0.95f, stiffness = 160f)` + 42% viewport-centering spec with `FranklinScroll.bringIntoViewSpec` (`stiffness = 360f`, `DampingRatioNoBouncy`, edge-margin) so even any legacy caller gets smooth, unified Franklin scrolling!

### 4.2 Remove `animateScrollToItem` vs `BringIntoViewSpec` Scroll Fights
- **`FranklinHomeDashboard.kt:288`:** Keep hero return-to-top strictly inside `homeBringIntoViewSpec` (only fallback `scrollToItem` if `firstVisibleItemIndex > 1` where hero isn't composed yet). Add `contentType` to all static Home `LazyColumn` items (`paper_hero`, `paper_pinned_apps`, `paper_continue_watching`, `paper_live_now`).
- **`FranklinPinnedAppsRow.kt:74, 90, 104, 108`:** Add `cacheWindow` & `contentType`, remove `.animateItem()` detachment conflict with `FranklinSlideIndicator`, and avoid redundant `animateScrollToItem` fight during reorder.
- **`LiveTvHomeRow.kt:306-329`:** Remove the per-focus `listState.animateScrollToItem(...)` that fights `HomeRowScroll`, add `cacheWindow` & `contentType`, and use `rememberFranklinHorizontalShelfSpec`.
- **`CollectionRowSection.kt:154-186` & `HomeLiveRowSection.kt:155-176`:** Use `rememberFranklinHorizontalShelfSpec(FranklinLayout.ScreenMarginHorizontal)` and add `cacheWindow`. Fix `HomeLiveRowSection.kt:260-269` instant `1.04f` snap to use `franklinFocusLift`, and defer `CollectionRowSection.kt:356` `gifAlpha` to `graphicsLayer`.

### 4.3 Fix Screen-by-Screen Hot-Path Composition Animations, Clipping & Legacy Cards
- **Apps (`AppsScreen.kt`, `FranklinAppTile.kt`):** Wire fixed 2D `FranklinSlideIndicator` with `focusScale = 1.0f` (flush white pill gliding smoothly in 2D across the 5-column grid), remove `.animateItem()` layer-desync on tile wrapper, and keep `FranklinAppTile` transparent inside the slide host.
- **Discover (`SearchDiscoverSection.kt:294-319, 583, 714`):** Add `using null` on metadata `AnimatedContent`, remove unnecessary `.animateItem()` on grid posters, and align `DiscoverActionCard` focus style.
- **Library (`GridContentCard.kt:72, 279, 319`):** Default `imageCrossfade = false` (and disable logo crossfade) to stop per-tile alpha blending during Mali-G31 grid scroll, and tighten `LightweightCard` easing/durations to match `FranklinMotion` (`200ms Snappy` / `110ms Fold`).
- **Calendar (`livetv/calendar/CalendarScreen.kt:484, 942-948`):** Add `vertical = 8.dp` `contentPadding` on `AgendaRows` `LazyRow` (fixes top/bottom clipping on `FranklinPosterCard`'s `1.055f` lift!), provide `rememberFranklinHorizontalShelfSpec`, and wrap header filter dropdowns in `FranklinFilterRow`.
- **Sports (`SportsLiveHero.kt:285-294`, `SportsMyTeams.kt:238, 380, 494-502`):** Replace Composition-phase `by animateColorAsState` with direct colors (eliminates 60Hz full-scoreboard recompositions!), add `cacheWindow` + `rememberFranklinHorizontalShelfSpec` on horizontal rails.
- **Live TV (`GuideHeaderMenus.kt:115, 124, 269`, `LiveTvRedesignComponents.kt:157`, `LiveTvGuideScreen.kt:4411`):** Replace `by animateColorAsState` / `by animateDpAsState` (relayouting header every frame!) with fixed-width/direct-color Draw-phase styling, and defer `progress` (`4411`) to `graphicsLayer`.
- **Details (`CastSection.kt:479`, `EpisodesSection.kt:357-368`, `MoreLikeThisSection.kt:171`, `MetaDetailsScreen.kt:559, 769, 3020`):** Set explicit `focusedScale = 1.045f` on `CastMemberItem` (was default `1.1f` clipping in `6dp` padding!), replace `SeasonTab` `by animateColorAsState`, set `imageCrossfade = false` on `MoreLikeThisSection`, add `rememberFranklinHorizontalShelfSpec` + `cacheWindow` to horizontal rows, and remove `by` delegates on `animateFloatAsState` in `MetaDetailsScreen` so reads stay in `graphicsLayer`.
- **Search (`SearchScreen.kt:1444, 1598`, `OnDemandSearch.kt:163`, `LiveTvSearch.kt:411, 590-607`):** Provide `rememberFranklinHorizontalShelfSpec` on all 4 horizontal `LazyRow`s, and add `PressInteraction` + `pressedDown` `KeyUp` guard to `FranklinLiveSearchCard`.
- **Voice Overlay (`AssistantOverlay.kt:228-237, 355-393`):** Stop embedding `searchingMore` and `tiles.size` in `phaseKey` (fixes `AnswerCard` teardown & focus yank while streaming results!), and gate `LevelBars`/`ThinkingCard` loops on `rememberMotionEnabled()`.

### 4.4 Live TV Guide: Overflowing Search Bar, Blank/False-Empty Initial Load & Slow Tab Switch (Live-Captured Proof)
**Files:**
- `tv-ui/core-ui/src/main/java/com/jio/franklin/ui/components/FranklinTextField.kt:330-386`
- `franklin-nuvio-launcher/.../livetv/ui/LiveTvRedesignComponents.kt:148-177`
- `franklin-nuvio-launcher/.../livetv/ui/LiveTvViewModel.kt:170-180, 278-360`
- `franklin-nuvio-launcher/.../livetv/ui/LiveTvGuideScreen.kt:226-230, 1900-1935`

**Proven Root Causes (captured on live box `RFLSBBGD2163813` with 57,483 channels):**
1. **Overflowing Search Bar pushing Multiview / Recordings / Gear off screen & collapsing tabs into `More ▾`:**
   - `GuideSearchField` passes `modifier = modifier.width(width)` with `requireOkToEdit = true` to `FranklinTextField`.
   - `FranklinTextField.kt:330-379` did NOT apply width constraints to its outer `Column` — instead its inner `Row(Modifier.fillMaxWidth())` stretched to **100% of `GuideTabsBar`'s `loose` maxWidth (`884dp`)**, and `Surface(modifier = modifier.weight(1f))` overrode `.width(200.dp)`!
   - Result: `Search channels` exploded to `884dp` wide, pushing the 3 right action buttons off screen AND reporting `tabsBudget = 0px` to `GuideTabsBar`'s `SubcomposeLayout`, collapsing all category tabs into `More ▾`.
2. **Blank screen on tab entry + false `"No channels in this group"` for 2–4 seconds:**
   - `LiveTvGuideScreen.kt:226-230`: while `!settingsLoaded`, renders a completely empty dark `Box` (zero loading state).
   - `LiveTvViewModel.kt:349-360`: `uiState` initializes to empty `LiveTvUiState(channels = emptyList())` while `buildUi()` computes asynchronously on `BackgroundWork.channelIndexing`. Because `LiveTvPreload` already populated `repository.channels` (`hasAnyChannels == true`) and `status.loading == false`, `LiveTvGuideScreen.kt:1925` falsely falls through to `"No channels in this group — Pick another group above."` until `buildUi()` finishes!
3. **Slow Live TV tab switch + 62 MB / 182ms GC storm:**
   - `LiveTvViewModel.kt:278-297`: `channelMeta` uses `SharingStarted.Eagerly` on the **same single-threaded `BackgroundWork.channelIndexing` dispatcher** as `uiState` (`buildUi`), blocking the first guide paint while parsing regex/words/initials for all **57,483 channels** (62 MB heap spike, 182ms GC pause!) even though `channelMeta` is only needed lazily for visible rows & search!
   - `GuideSearchField` (`LiveTvRedesignComponents.kt:157`) also used `animateDpAsState` (`200dp ↔ 240dp`), triggering per-frame `SubcomposeLayout` remeasurement of the entire guide header!

**Fix:**
- **`FranklinTextField.kt` (root Compose contract fix — zero wrapper hacks):**
  - Apply caller's `modifier` strictly to the root `Column(modifier = modifier, ...)` instead of duplicating/burying it inside the inner `Row(Modifier.fillMaxWidth())` / `Surface(modifier.weight(1f))`. That fixes both `Modifier.width(...)` (`GuideSearchField`) AND `RowScope.weight(1f)` (`GuideCategoryTabsPage`) cleanly across every Franklin app.
- **`GuideSearchField` (`LiveTvRedesignComponents.kt:148-177`):**
  - Replace `animateDpAsState` width (`200dp ↔ 240dp`, which forced per-frame `SubcomposeLayout` remeasurement of the entire guide header!) with a crisp fixed `.width(196.dp)` so category tabs + `CH` count + `Multiview` + `Recordings` + `Gear` all fit cleanly with zero overflow and zero relayouts on focus.
- **`LiveTvViewModel.kt` & `LiveTvGuideScreen.kt`:**
  - Add `val uiReady: Boolean = false` to `LiveTvUiState` (set `true` inside `buildUi()`), and show `GuideLoading("Loading guide…")` while `!settingsLoaded || (hasAnyChannels && !ui.uiReady)` — **never** a blank dark screen and **never** a false `"No channels in this group"`!
  - Remove eager 57,483-channel regex parsing (`channelMeta` `SharingStarted.Eagerly` on `BackgroundWork.channelIndexing`) that blocked `buildUi()` and caused the 62 MB / 182ms GC storm; compute per-row badges/languages/initials lazily via a bounded LRU cache for visible rows, and only run search token indexing on demand when a search query is entered.
  - Seed `LiveTvSession` with settings read during `LiveTvPreload` so `!settingsLoaded` resolves immediately (`0ms`) on tab switch.

---

## 5. Build, Flash & Live Verification Plan

1. **Sequential Builds (NEVER concurrent Gradle R8 on Mac):**
   - Build & stage `tv-ui` (`tv-settings`, `remote-setup`, `tv-ime`, `voice-overlay`) via `tv-ui/scripts/build_and_stage.sh`.
   - Build & stage `FranklinFiles` & `FranklinBrowser` into `FranklinTvUiApps/`.
   - Build & stage `FranklinNuvioLauncher` (`:app:assembleFullRelease -Pfranklin.skipVpnNative=true`) into `FranklinTvUiApps/`.
2. **Sync to `falcon` & Incremental ROM Build:**
   - Sync updated `device/jio/franklin/{overlay,FranklinTvUiApps,FranklinRemoteSetup,tv-ui}` to `falcon:~/aosp17/device/jio/franklin/`.
   - Confirm `powerhint.json` in `device/amlogic/g12-common/configs/power/powerhint.json`.
   - Run `FRANKLIN_ALLOW_UNSYNCED=1 ~/aosp17_work/build_super.sh` (clean incremental `aosp_franklin-cp4a-userdebug` build).
3. **Zero-Data-Erase Flash (`/cache/fl.zip`):**
   - Verify `/cache >= 950 MB` and `/data >= 1.75 GB`, verify SHA-256 on device, flash via TWRP, verify all 5 protected partitions (`boot`, `vbmeta`, `dtbo`, `recovery`, `env`) unchanged.
4. **Live Hardware Verification (`RFLSBBGD2163813`):**
   - **Settings**: Record sidebar Up/Down glide (2D white pill gliding smoothly row-to-row) + main-page directional glide + crisp stagger entrance.
   - **Apps Hub & Pinned Apps**: Record 2D sliding white focus pill gliding Left/Right/Up/Down across tiles with zero teleportation and zero scroll jank.
   - **Home Horizontal & Vertical Scroll**: Measure `gfxinfo` + record smooth `HorizontalShelfSpring` (`300f`) & `ScrollSpring` (`360f`) across Popular Movies, Continue Watching, and Pinned Apps.
   - **YouTube & App Launch**: Record cold launch with cleaned OS task transitions (no `#191A1E` double-zoom dark flash) + `LAUNCH` CPU/GPU boost (`powerhint.json`).
   - **FranklinFiles & FranklinBrowser**: Verify gliding sidebars, smooth Settings rail + stagger, zero focus recomposition jank.
   - **Recents (`Home × 2`)**: Confirm intact with smooth press-dip and fade-out exit.
