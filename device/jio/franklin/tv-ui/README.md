# Franklin OS TV UI Suite & Motion Architecture

Jetpack Compose for TV (Compose BOM `2026.11.01`, `tv-material 1.1.0`, Kotlin `2.3.0`, API 37) design system and system apps for **Franklin OS** on **Jio JHSD200 (`franklin`)** — Amlogic S905X2 (G12A), Mali-G31 r47p0 Vulkan, 1920×1080 @ 60 Hz, 2 GB RAM, SELinux Enforcing.

## Modules & Consumer Apps

| Module / App | Role |
|---|---|
| `core-ui` | Shared Monochrome Graphite M3E tokens, `FranklinMotion`, `FranklinScroll`, 2D `FranklinSlideIndicator`, `FranklinPosterCard`, `FranklinTextField`, `FranklinSettingsRows`, `FranklinDialog`, `FranklinSideSheet`, Wi-Fi & BT controllers |
| `tv-settings` | Two-panel TV Settings, Quick Settings overlay, Recents (`Home × 2`), DIAL Cast |
| `voice-overlay` | System `VoiceInteractionService` + local/EPG/catalog search overlay |
| `tv-ime` | Custom TV on-screen keyboard + voice dictation |
| `remote-setup` | First-boot BLE remote pairing & setup wizard |
| `franklin-nuvio-launcher` | Home screen (Home, Discover, Library, Calendar, Live TV, Sports, Apps) consuming `core-ui` |
| `franklin-files` | TV File Manager consuming `core-ui` |
| `franklin-browser` | TV Web Browser (Arc-style sidebar + settings rail) consuming `core-ui` |

---

## Non-Negotiable Motion, Scroll & Focus Rules

Every Franklin app and OS overlay follows one unified motion contract calibrated for 60 Hz Mali-G31:

### 1. OS Window / Task Transitions (`overlay/FrameworksResFranklinProduct`)
- **No `showBackdrop`, `backdropColor`, `hasRoundedCorners`, or `zAdjustment` hacks** on task/activity transitions — injecting an opaque backdrop ColorLayer causes mid-transition dark dips and double-zoom flashes on trampoline launches (e.g., YouTube `ShellActivity → MainActivity`) and translucent activities.
- **No fake OS starting splash windows** — keep stock Google TV `STARTING_WINDOW_TYPE_NONE` so apps play their own startup cleanly.
- **Clean depth-fade curves** (aligned with Google TV `LauncherX`):
  - Open: enter `scale 0.94→1.0 (260ms)` + `alpha 0→1 (160ms)`; exit `scale 1.0→1.03 (240ms)` + `alpha 1→0 (180ms)`.
  - Close: enter `scale 1.03→1.0 (240ms)` + `alpha 0→1 (180ms)`; exit `scale 1.0→0.94 (200ms)` + `alpha 1→0 (180ms)`.
  - Overlay `Animation.Translucent` with clean fade-only (never fall back to AOSP phone slides), and never hijack `Animation.Wallpaper`.
- **Apps must never stack `windowContentTransitions` or `overridePendingTransition`** on top of OS task transitions. Every Franklin app (`FranklinFiles`, `FranklinBrowser`, `FranklinTvSettings`) must provide a crisp `#191A1E` + centered vector logo `<layer-list>` `windowBackground` drawable and defer heavy init (e.g., WebView loading, directory scans) until after frame 1 draws so launches feel instant instead of hanging for 800–1200ms.
- **`powerhint.json` `LAUNCH` boost**: lock CPU governor to `performance` (`1.8 GHz`) and Mali-G31 `min_freq=3` (`666 MHz`) for `5000ms` during app cold starts, and hold `INTERACTION` GPU boost (`500 MHz`) for `1500ms`.

### 2. Scrolling (`FranklinScroll` — Single Source of Truth)
- **Root `LocalBringIntoViewSpec`** is `rememberFranklinBringIntoViewSpec()` (`FranklinScroll.StepGlide`: one D-pad step = `500ms` quintic ease-out, picked up mid-glide by the next key press; edge-margin `12%` capped at `56dp`). Never clobber it in `MainActivity` or legacy scroll helpers (`NuvioScrollDefaults`).
- **Horizontal shelves** (`Home` rows, `Pinned Apps`, `Continue Watching`, `Live TV` home rows, `Collections`, `Calendar` agenda, `Sports` rails, `Search` rows, `Details` rows) use `rememberFranklinHorizontalShelfSpec(FranklinLayout.ScreenMarginHorizontal)` (the same `FranklinScroll.StepGlide`, `500ms` quintic ease-out, leading-edge aligned to `38dp`).
- **Never fight `BringIntoViewSpec` with manual `animateScrollToItem` calls** on focus change.
- Every `LazyColumn`, `LazyRow`, and `LazyVerticalGrid` must specify primitive `key`, `contentType`, and `LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f)`.

### 3. 2D Gliding Focus Highlight (`FranklinSlideIndicator`)
- **All sidebars, tab bars, button groups, filter rows, Pinned Apps, and Apps Hub grid** use the shared **2D Draw-phase `FranklinSlideIndicator`** (`left`, `top`, `width`, `height`, `corners` animated with `FranklinMotion.pillSpring()`):
  - TV Settings sidebar, `FranklinFiles` sidebar, `FranklinBrowser` settings rail & `ArcSidebar` tabs.
  - Launcher top bar nav pill & right pill, `FranklinButtonGroup`, `FranklinFilterRow`.
  - `AppsScreen` 5-column grid & `FranklinPinnedAppsRow` (flush `1.0f` focus pill gliding smoothly in 2D across cached resting brand-tint gradients — zero neighbor bleed, zero `animateItem()` detachment).
- **Strict performance invariants:**
  - `rects` stays a plain `HashMap` (never a `SnapshotStateMap` read in Composition — zero 60 Hz parent recompositions during scroll).
  - Scroll correction folds `lastScrollOffset` into `left`/`top` before switching target keys or fading out (zero backward teleportation).
  - Unfocus debounce is `36ms` (>2 frames at 60 Hz) so fast D-pad hops between siblings always glide and never snap.
  - Resting brushes and strokes are cached per item (zero per-frame `DrawScope` allocations).

### 4. Page Transitions, Stagger & Card Focus (`FranklinMotion`)
- **Hero Banner Carousel (`FranklinHeroCarousel` — Apple TV 3.2.0-Verified):** Critically-damped spring slide (`spring(NoBouncy, stiffness = 200f)`, one page position read in the draw phase, no pager), **50% horizontal backdrop parallax** (each backdrop clipped to its page and translated at half the page's speed in `drawWithContent`), **vertical scroll parallax 1/1.5 with fade** (`scrolledAway * height / 1.5f` + `alpha = 1 - scrolledAway²` on the backdrops' layer when scrolling down into shelves), slide-coupled metadata dissolve, top+bottom-left `drawWithCache` scrims, and an animated **progress-pill page indicator** (`Draw`-phase live timer fill) — while keeping focusable hero action buttons mounted outside the pager so D-pad focus never drops.
- **Settings & Sidebar Main Pages:** Directional vertical `FranklinMotion.paneTransition(direction) using null` (fast `90ms` outgoing clear + subtle spatial glide) paired with a **single** `FranklinStaggerHost` per active page (never nested duplicate `FranklinStaggerHost`s, no muddy double-alpha crossfade). Stagger tokens: `StepMs = 36`, `MaxIndex = 7`, `Rise = 14.dp`, `Duration.Base = 250`. For high-density lists/grids (`FranklinFiles`), use an **ultra-quick GPU-only stagger** (`18–22ms` step, `160–180ms` Entrance, `8–10.dp` rise, capped to first `10–12` visible items) keyed on path/storage/sort/view-mode so folder browsing feels crisp and never sluggish.
- **Peer Tab Switches:** `tabEnter(dir)` (`250ms`) + `tabExit(dir)` (`ExitFast = 110ms` to avoid Mali-G31 dual-screen overlap). Always pass `using null` on `AnimatedContent` when layout size must not animate.
- **Media Cards (`FranklinPosterCard`):** Borderless GPU-only `franklinFocusLift` (`1.055f`; focus in `300ms` `Ease.FocusIn`, focus out `500ms` `Ease.FocusOut`, OK held `150ms` `Ease.Press` down to pressed scale `1.0`) with focus-loss press cancellation and `pressedDown` `KeyUp` guard. Downsampled hardware bitmaps with `crossfade(false)` and `>= 8dp` vertical row padding so lifted cards never clip.
- **Zero Composition-Phase Animation Churn:** Never read `by animateColorAsState`, `by animateDpAsState`, or `by animateFloatAsState` in Composition on hot paths (sidebar rows, file rows, scoreboard cards, header pills, guide search). Always defer animated reads to `graphicsLayer { }` / `drawBehind { }` / `Modifier.Node` (`placeWithLayer` allocated only while actively animating, reset cleanly on both `onDetach()` and `onReset()`).
- **Dialogs & Sheets:** Always clear `FLAG_DIM_BEHIND` (`dimAmount = 0f`) inside `SideEffect` so platform dim never double-flashes with Compose scrim alpha. Use GPU `fadeIn`/`scaleIn` on dropdown popups instead of `expandVertically` (which resizes Android `PopupWindow` every frame).

### 5. Component & Live TV Contracts
- **`FranklinTextField` Modifier Contract:** Always attach the caller's `modifier` to the root `Column` (so `Modifier.width(...)` and `RowScope.weight(1f)` work cleanly without inner `fillMaxWidth()` overflow).
- **Live TV Guide (50k+ channel playlists):**
  - Fixed-width `GuideSearchField` (`196.dp`) — zero `animateDpAsState` header relayouts, zero right-edge button overflow, tabs never collapse into `More ▾`.
  - Never show a blank dark screen on `!settingsLoaded` or a false `"No channels in this group"` before `LiveTvUiState.uiReady == true` — show `GuideLoading` immediately until real channels are ready.
  - Never eagerly parse regex/search tokens for all 57k+ channels on `BackgroundWork.channelIndexing` ahead of `buildUi()` (causes multi-second tab stalls and 60+ MB / 180ms GC pauses); compute visible-row metadata lazily via LRU cache and index search tokens on demand.
- **Strict Compose Focus Order Contract (`.focusRestorer().focusGroup()`):** `.focusRestorer()` goes **immediately before the focus target whose children it restores**: `FocusTargetNode.fetchFocusProperties()` walks **left/up** while `FocusRestorerNode.restoreFocusedChild()` walks **right/down**. On a `Row`/`Column`/`Box` that is **`.focusRestorer().focusGroup()`** — NEVER `.focusGroup().focusRestorer()`, which leaks `onEnter`/`onExit` onto every child node and traps D-pad focus in upward bounce-back loops (e.g., `ArcSidebar` bouncing from `New Tab` back up to Favorites and blocking `TODAY · N` tabs & bottom dock). On `LazyColumn`/`LazyRow`/`LazyVerticalGrid` put `.focusRestorer()` directly on the list (it binds to the scrollable's own focus target, no `focusGroup()`), and on a scrolling `Column`/`Row` put it immediately before `.verticalScroll(...)`/`.horizontalScroll(...)`.
- **Franklin Files & Franklin Browser:**
  - `FranklinFiles`: clear stale `rawFiles`/`files` on storage switch, reset sort (`NAME ASC`) on storage-root switch, reset list/grid scroll to `(0, 0)` on path/storage/sort change, keep fixed-width sort arrows so the sliding pill never jitters, apply an ultra-quick GPU-only stagger (`18–22ms` step / `160–180ms` / `8–10.dp` rise) on folder/storage/sort/view switches, and defer initial directory/StatFs I/O past frame 1.
  - `FranklinBrowser`: fix `.focusRestorer().focusGroup()` across `ArcSidebar`, `BrowserSettingsScreen`, dialogs, and overlays so D-pad reaches `TODAY · N` tabs and the bottom utility dock cleanly; block hidden `tabsContainer` WebView focus while on `NewTabStartCanvas`; defer `WebEngineFactory.initialize()` / WebView creation until after frame 1 draws (eliminating the `586ms` main-thread WebView startup block on `NewTabStartCanvas`); animate `ArcSidebar` expand/collapse + overlays/sheets with `FranklinMotion`; and wire 2D `FranklinSlideIndicator` onto both `ArcSidebar` tabs and `BrowserSettingsScreen`.

---

## Build & Stage Order (Sequential Only)

Never run two Gradle R8 release builds concurrently on the Mac host:

1. **System TV UI (`tv-ui`):**
   ```sh
   bash tv-ui/scripts/build_and_stage.sh
   ```
2. **Standalone Franklin Apps (`franklin-files`, `franklin-browser`):** Build release APKs and stage into `FranklinTvUiApps/`.
3. **Launcher (`franklin-nuvio-launcher`):**
   ```sh
   JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./gradlew --console=plain \
     -x lintVitalAnalyzeFullRelease -x lintVitalReportFullRelease -x lintVitalFullRelease \
     :app:assembleFullRelease -Pfranklin.skipVpnNative=true
   ```
   Stage `app-full-release.apk` and `baseline-prof.txt` into `FranklinTvUiApps/FranklinNuvioLauncher.{apk,-prof.txt}`.
4. **Incremental ROM Build on `falcon`:** Always use `~/aosp17_work/build_super.sh` (`aosp_franklin-cp4a-userdebug` + `USE_CCACHE=1`), never raw `lunch trunk_staging`.
5. **Zero-Data-Erase Flash:** Push the super ZIP to `/cache/fl.zip` (verify `/cache >= 950 MB`, `/data >= 1.75 GB`, SHA-256 on device), flash via TWRP, and verify `boot`, `vbmeta`, `dtbo`, `recovery`, and `env` hashes are byte-identical before rebooting.

---

## Engineering Reference Docs

- [Animation, Scroll, Sidebar & Live TV Conflict Fix Plan](docs/animation-motion-conflict-fixes.md) — Line-numbered conflict audit and full fix checklist.
- [Full Reliability, Performance & Voice Assistant Overhaul Plan](docs/franklin-os-full-overhaul-plan.md) — Hardware telemetry, Android 17 permissions/SELinux, voice search overhaul.
- [TV Settings Audit Plan](docs/tv-settings-audit-plan.md) — Two-panel Settings architecture and subpage inventory.
- [Wi-Fi & Bluetooth Stability Plan](docs/wifi-bluetooth-stability-plan.md) — AOSP/ROM radio state machine and edge-case design.
