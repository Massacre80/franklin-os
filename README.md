# Jio JHSD200 (`franklin`) — AOSP 17 TV + Amlogic 5.15 Kernel Base

Private development repository tracking our clean AOSP 17 TV (`CP4A.261205.010`) + Amlogic GKI `5.15.223` base for the **Jio JHSD200** (`S905X2` / `G12A`, 2 GB RAM, 8 GB eMMC).

## Repository Layout

| Path | Contents |
|---|---|
| `device/jio/franklin/` | AOSP 17 device tree (`aosp_franklin`), `dtbloader`, init scripts, keylayouts, LED feedback daemon, overlays, sepolicy, prebuilt clean 5.15 kernel + DTB |
| `vendor/jio/franklin/` | Device vendor blobs (Mali-G31 `r47p0`, `libchrome_a16` for `c2.amlogic`) |
| `kernel/vendor/jio/franklin-build/` | Kleaf `BUILD.bazel`, `build.config.franklin`, `franklin.fragment`, `modules.bzl` |
| `kernel/dts/` | `g12a_s905x2_u212_franklin.dts` and verbatim stock `partition_mbox_franklin.dtsi` |
| `patches/` | Exact `git diff` patches against `device/amlogic/common`, `device/amlogic/g12-common`, `frameworks/base`, `frameworks/native`, `frameworks/opt/net/wifi`, `external/wpa_supplicant_8`, `vendor/amlogic/g12-common` (binary, `git apply`), `kernel-5.15/vendor/amlogic/common_drivers` and `kernel-5.15/vendor/amlogic/media-modules` (G12A encoder firmware fix) |
| `scripts/` | Build, kernel import, DTS generation, and ELF/init audit scripts |
| `docs/` | Verified hardware reference (`HARDWARE.md` v3), lean roadmap (`PLAN_LEAN.md`), A17 patch notes (`PATCHES_A17.md`), jank fix report (`JANK_FIX_20261204.md`) |

## Branches
| Branch | HOME launcher | GApps |
|---|---|---|
| `gapps` | Google `TVLauncher` + `TVRecommendations` | MindTheGapps ATV full |
| `nuvio` | `FranklinNuvioLauncher` | MindTheGapps ATV minimal |

Both share the same device tree, kernel, Franklin TV Settings / Quick Settings / Setup Wizard / Keyboard / Voice Overlay and RROs; they differ only in the launcher block of `aosp_franklin.mk`.

### Nuvio launcher source (`nuvio` branch)
`apps/franklin-nuvio-launcher/` is the launcher's Gradle project (`com.franklin.tv`). Signing keystores and
`local.properties` are deliberately not committed (release builds fall back to debug signing; the ROM build
re-signs the APK with the platform key anyway). To update the embedded APK:
```
cd apps/franklin-nuvio-launcher
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties
JAVA_HOME=<JDK 21> ./gradlew :app:assembleFullRelease      # Gradle 8.13 does not run on JDK 25
cp app/build/outputs/apk/full/release/app-full-release.apk \
   ../../device/jio/franklin/FranklinTvUiApps/FranklinNuvioLauncher.apk
```

## Baseline (Phase 0 — 2026-12-05)
- **Clean Amlogic GKI 5.15.223** (no dirty `meson_hdmi.c` / `codec_mm.c` hacks; only franklin DTS + build target).
- **Lean AOSP 17 TV** (no GApps; `TvProvision`, `LeanbackIME`, `TvSampleLeanbackLauncher`).
- **Debug bring-up defaults (to be hardened before release):** SELinux permissive (`init.franklin.bootfix.rc`), `/data` FBE off (unified across ramdisk + vendor fstab, matching stock Jio plaintext).
- **Safety:** Never builds or flashes `vbmeta`, `bootloader`, `env`, `tee`, `recovery`, `dtbo`, `param`, `reserved`, `factory`, `cri_data`, `rsv`, `oem`, or `odm_ext`. Only `boot.img` + super-only TWRP ZIP are ever flashed.

## Next Milestones
1. Verify Phase 0 clean lean boot on device.
2. **Phase 0.5:** Retire remaining shims (`bootfix.rc`, `audio_shim`, audit `libchrome_a16`).
3. **Phase 1 (Kernel/DTS):** Fix `cpu_ver_name` / `dos_register_probe` hardware video decode, wire Mali-G31 MP2 OPPs (285–846 MHz), fix thermal `r1p1-tsensor` & `cpucore` cooling, clean up `g12a-mdio_mux` clock.
4. **Phase 2 (Lean/Production Kernel):** Drop `amlogic_gki.debug`, strip dead non-existent hardware modules, tune CMA/zram, Clang ThinLTO + `-mtune=cortex-a53` + CFI + SELinux enforcing.
