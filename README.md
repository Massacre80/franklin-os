# Jio JHSD200 (`franklin`) — AOSP 17 TV + Amlogic 5.15 Kernel Base

Private development repository tracking our clean AOSP 17 TV (`CP4A.261205.010`) + Amlogic GKI `5.15.223` base for the **Jio JHSD200** (`S905X2` / `G12A`, 2 GB RAM, 8 GB eMMC).

## Repository Layout

| Path | Contents |
|---|---|
| `device/jio/franklin/` | AOSP 17 device tree (`aosp_franklin`), `dtbloader`, init scripts, keylayouts, LED feedback daemon, overlays, sepolicy, prebuilt clean 5.15 kernel + DTB |
| `vendor/jio/franklin/` | Device vendor blobs (Mali-G31 `r47p0`, `libchrome_a16` for `c2.amlogic`) |
| `kernel/vendor/jio/franklin-build/` | Kleaf `BUILD.bazel`, `build.config.franklin`, `franklin.fragment`, `modules.bzl` |
| `kernel/dts/` | `g12a_s905x2_u212_franklin.dts` and verbatim stock `partition_mbox_franklin.dtsi` |
| `device/lineage/sepolicy/` | LineageOS sepolicy pieces (libperfmgr, libion) the Amlogic trees include; not in any manifest, so kept here |
| `patches/` | Exact patches against the manifest revisions, applied with `scripts/apply_patches.sh`: `device/amlogic/common`, `device/amlogic/g12-common`, `vendor/amlogic/g12-common` (binary), `frameworks/base`, `frameworks/native`, `frameworks/opt/net/wifi`, `external/wpa_supplicant_8`, `hardware/realtek`, `vendor/gapps_tv` (MindTheGapps AOT profiles), `kernel-5.15/vendor/amlogic/common_drivers` (franklin DTS, HDMI-TX, DRM pipeline, TDM audio) and `kernel-5.15/vendor/amlogic/media-modules` |
| `manifests/` | `franklin.xml` + `kernel-5.15.xml` (local manifests, branch-tracking) and `snapshot-r6.xml` (every project pinned to the commit r6 was built from) |
| `release/boot/` | The r3 boot image flashed with r5/r6 (kernel + DTB loader), and its header |
| `scripts/` | Build, kernel import, DTS generation, and ELF/init audit scripts; `scripts/build/` the falcon build / package / flash scripts; `scripts/apply_patches.sh` |
| `docs/` | Verified hardware reference (`HARDWARE.md` v3), lean roadmap (`PLAN_LEAN.md`), A17 patch notes (`PATCHES_A17.md`), jank fix report (`JANK_FIX_20261204.md`) |

## Rebuilding r6 exactly (nuvio)

What is flashed on the box (r6, 2026-12-09): the super-only ZIP built from this branch plus the r3 boot image in
`release/boot/` (SHA-256 `ceb65068db27decfeab521a88ba978b69c964cdc22378660a4415eb04b2a9215`). The launcher APK in
`device/jio/franklin/FranklinTvUiApps/` is built from github.com/Massacre80/franklin-nuvio-launcher (branch `franklin`).

```
# 1. Sync AOSP 17 + the franklin projects at the exact r6 commits
mkdir aosp17 && cd aosp17
repo init -u https://android.googlesource.com/platform/manifest -b android-17.0.0_r2
cp <this repo>/manifests/snapshot-r6.xml .repo/manifests/franklin-r6.xml
repo init -m franklin-r6.xml && repo sync -c -j8

# 2. Franklin trees (not in any manifest)
cp -r <this repo>/device/jio  device/jio
cp -r <this repo>/device/lineage  device/lineage
cp -r <this repo>/vendor/jio  vendor/jio
cp -r <this repo>/kernel/vendor/jio  kernel/platform/kernel-5.15/vendor/jio
cp <this repo>/scripts/build/*.sh ~/aosp17_work/      # scripts expect ~/aosp17 and ~/aosp17_work
git lfs pull                                          # in this repo first: the APKs are LFS objects

# 3. Patches (also links common_drivers into the kernel tree)
<this repo>/scripts/apply_patches.sh ~/aosp17

# 4. Build super + package the TWRP ZIP (super only)
bash ~/aosp17_work/build_full.sh
bash ~/aosp17_work/package_super_zip.sh <tag>
```

The kernel itself is prebuilt in `device/jio/franklin/prebuilt/kernel/` (r3); to rebuild it run
`scripts/build/build_kernel.sh` (Kleaf, `//vendor/jio/franklin-build:franklin_dist`) and `scripts/import_kernel.sh`.
Flash with `scripts/build/flash_final.sh <zip>`: super only, boot/vbmeta/dtbo/recovery/env hashed before and after,
`/data` formatted. Never flash vbmeta, dtbo, recovery, bootloader or env.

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
