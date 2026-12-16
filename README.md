<p align="center">
  <img src="docs/hero.png" alt="Android 17 TV for the Jio JHSD200" width="100%">
</p>

<h1 align="center">Franklin OS — Android 17 TV for the Jio JHSD200</h1>

<p align="center">
  A community AOSP 17 Android TV port for the Jio set-top box (JHSD200, codename <code>franklin</code>),<br>
  with a cinematic Nuvio-based home screen, Live TV, Google Play and a fresh Amlogic 5.15 kernel.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-17%20(API%2037)-3DDC84?logo=android&logoColor=white" alt="Android 17">
  <img src="https://img.shields.io/badge/kernel-Amlogic%20GKI%205.15.223-informational" alt="Kernel 5.15.223">
  <img src="https://img.shields.io/badge/device-JHSD200%20%2F%20franklin-3949AB" alt="Device JHSD200">
  <img src="https://img.shields.io/badge/release-r20-orange" alt="Release r20">
  <img src="https://img.shields.io/badge/status-development-yellow" alt="Development build">
</p>

<p align="center">
  <a href="#download">Download</a> ·
  <a href="#install">Install</a> ·
  <a href="#build-from-source">Build from source</a> ·
  <a href="#no-content-included">No content included</a> ·
  <a href="#status-and-known-limitations">Known limitations</a> ·
  <a href="#credits">Credits</a>
</p>

> [!WARNING]
> **Unofficial development build.** r20 runs daily on our own JHSD200, but it has only been tested on that one box.
> Installing it erases everything on the device. Jio boxes have **no unbrick path** (UART, USB burning and eMMC
> shorting are all locked), so follow the install steps exactly and **never** flash `vbmeta`, `dtbo`, `recovery`,
> `bootloader` or `env`: a wrong write to those bricks the box for good.

---

## A look around

<p align="center">
  <img src="docs/screenshots/home.png" alt="Home screen with Dune: Part Two hero, pinned apps and Continue Watching" width="100%">
  <br><em>Home: a full-bleed hero for what's popular, your pinned apps and Continue Watching.</em>
</p>

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/discover.png" alt="Discover screen with popular movies"><br><em>Discover: browse every catalogue from your addons.</em></td>
    <td width="50%"><img src="docs/screenshots/live-tv.png" alt="Live TV guide with live preview"><br><em>Live TV: a full programme guide with a live preview.</em></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/screenshots/details.png" alt="The Odyssey detail page"><br><em>Details: artwork, progress and one-press Resume.</em></td>
    <td width="50%"><img src="docs/screenshots/stream.png" alt="Starting a 4K HDR stream"><br><em>Playback: 4K, HDR and Dolby Digital 5.1 at a glance.</em></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/screenshots/screensaver.png" alt="Art screensaver with an analog clock"><br><em>Screensaver: each film's artwork gets its own clock design.</em></td>
    <td width="50%"><img src="docs/screenshots/apps.png" alt="Apps screen with Play Store and Settings"><br><em>Apps: Google Play built in, storage at a glance.</em></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/screenshots/display-sound.png" alt="Display and Sound settings"><br><em>Display &amp; Sound: resolution, HDR and frame-rate matching.</em></td>
    <td width="50%"><img src="docs/screenshots/quick-settings.png" alt="Quick Settings panel"><br><em>Quick Settings, redesigned for the TV.</em></td>
  </tr>
</table>

## What's inside

| | |
|---|---|
| **Home screen** | Nuvio-based launcher: Home, Discover, Library, Calendar, Live TV, Sports and Apps, with Stremio-style add-ons (only the metadata add-ons Cinemeta and OpenSubtitles are preinstalled) |
| **Live TV** | Programme guide, live preview, favourites and channel groups for your own IPTV playlist |
| **Screensaver** | "Art and clock": popular films and your Continue Watching, with the subject cut out on the box (U²-Net) and a clock, font and title placement chosen per picture |
| **Google** | Play Store and Google services (MindTheGapps Android TV, minimal: no Google TV launcher or ads) |
| **Settings** | Franklin TV Settings and Quick Settings, remote-pairing setup, on-screen keyboard, voice overlay |
| **Display** | Resolution picker, best-available mode, HDR10 options, content frame-rate matching. On QHD output the UI renders at 1080p while HDMI stays at 1440p |
| **HDMI & audio** | HDMI-CEC, HDMI audio selection, volume and key sounds |
| **Speed** | Every Franklin app is compiled ahead of time at build time (ART speed-profile), so nothing compiles on first boot |
| **Hardware** | Amlogic S905X2 (G12A), Mali-G31, 2 GB RAM, 8 GB eMMC. See [HARDWARE.md](docs/HARDWARE.md) |

## Compared with the stock Jio firmware

| | Stock Jio firmware (`11.3.46`, Sept 2026) | Franklin OS (measured on r6) |
|---|---|---|
| **Android** | 11 (API 30) | 17 (API 37) |
| **Security patch** | 2024-06-01 | 2026-12-05 |
| **Kernel** | Linux 4.9.269 | Amlogic GKI 5.15.223 |
| **CPU clock** | `performance` governor: the cores sit at full clock all the time | `schedutil`: 100 MHz to 1.8 GHz, following the load, so the box runs cooler at idle |
| **Free RAM at idle** | 300–400 MB at most | about 935 MB of 1.9 GB free, plus a 950 MB zram swap |
| **Storage used out of the box** | about 1.2 GB | about 340 MB (of 3.8 GB for apps and data) |
| **Boot time** | not measured | about 32 s; the first boot after a data reset takes about 84 s |
| **Home screen** | Jio's home screen | Nuvio-based, with no ads or sponsored rows |

All numbers are from the same box. Stock versions and CPU settings come from the firmware's own properties and kernel
config; stock RAM and storage are what we saw on it before replacing it. Franklin OS RAM is from `dumpsys meminfo` at
idle and storage from `df` on a fresh install. We didn't time the stock boot, so that cell is left empty.

## No content included

Franklin OS ships **no streams, no add-ons that provide video, no IPTV playlists and no content of any kind**.
It is a clean system and an empty player: you add your own sources.

- The only add-ons installed by default are the official, metadata-only **Cinemeta** (titles, posters and
  artwork) and **OpenSubtitles** (subtitles). Neither provides video.
- Live TV starts with no playlist. It plays the M3U/XMLTV playlists *you* add from a provider you're entitled to use.
- The screensaver shows artwork and titles from Cinemeta's public catalogue and your own Continue Watching.
- The screenshots above come from our own box, with sources we added ourselves. Those sources are not part of the ROM.

We do not provide, link to or endorse sources of pirated content. Use the box only with content you have the
right to watch.

## Download

| File | Size | SHA-256 |
|---|---|---|
| `franklin-aosp17-tv-20261216_r20-super.zip` (system, TWRP installer, writes `super` only) | 854 MiB | `dd6cec9064b8015f6d621d2feb13de68108585511d855be8cd868e3591b31678` |
| `franklin-aosp17-boot-20261209-r3.img` (kernel, paired with r20; unchanged since r6) | 15.2 MiB | `ceb65068db27decfeab521a88ba978b69c964cdc22378660a4415eb04b2a9215` |

**Download from [GitHub Releases → r20](https://github.com/Massacre80/franklin-os/releases/tag/r20).**
The boot image is also in this repository at [`release/boot/`](release/boot/). Use these two files together:
never pair a super ZIP with a boot image from another release.

TWRP for this box is in its own repository: [franklin-twrp](https://github.com/Massacre80/franklin-twrp/releases).

Check the files before flashing:

```sh
sha256sum franklin-aosp17-tv-20261216_r20-super.zip franklin-aosp17-boot-20261209-r3.img
```

## Prerequisites

- **Device:** Jio JHSD200 (`franklin`) only. Do not use these images on another Jio or Amlogic device.
- **Bootloader and recovery:** the bootloader must already be unlocked and [TWRP](https://github.com/Massacre80/franklin-twrp)
  must already be installed. Unlocking is outside this guide; if the bootloader is locked, stop.
- **Host and controls:** a computer with Android Platform Tools (`adb`), a USB data cable, and a USB mouse or keyboard
  for TWRP (the Jio remote does not work there).
- **Files:** use the r20 `super` ZIP and its paired r3 boot image from the same release. Verify both SHA-256 values
  shown above before installing; never mix files from different releases.
- **Data and risk:** back up anything you need first. Installation formats `/data` and permanently erases user data.
  Jio boxes have no unbrick path; do not proceed unless you accept that risk.

## Install

1. **Start TWRP.** Unplug the box, hold the **reset button**, plug it back in and keep holding until TWRP appears.
2. **Format Data.** *Wipe → Format Data*, type `yes`.
3. **Copy the ZIP to the box:**
   ```sh
   adb push franklin-aosp17-tv-20261216_r20-super.zip /sdcard/
   ```
4. **Install the system.** *Install →* `franklin-aosp17-tv-20261216_r20-super.zip` *→ swipe*. The installer checks
   that the box is a `franklin`, verifies `super.img`, and writes **only** the `super` partition.
5. **Install the kernel.** Copy the boot image the same way (`adb push franklin-aosp17-boot-20261209-r3.img /sdcard/`),
   then *Install → Install Image →* `franklin-aosp17-boot-20261209-r3.img` *→ **Boot** partition only → swipe*.
6. **Format Data again.** *Wipe → Format Data*, type `yes`. This removes the ZIP: `/data` must be **empty** on
   first boot, otherwise Android goes straight back to recovery.
7. **Reboot → System.** The first boot takes about a minute and a half, then the remote-pairing setup starts.

TWRP stays installed: hold the reset button at power-on any time to get back to it.

> [!CAUTION]
> Flash only `super` (the ZIP) and `boot` (the image). Never flash `vbmeta`, `dtbo`, `recovery`, `bootloader`,
> `env` or `tee`, and never use a vbmeta from another build: the bootloader enforces Jio's key, and the box has
> no recovery path from a failed write.

## Build from source

Everything r20 was built from is in this branch, so a rebuild uses exactly the same sources (the image itself
differs in a few bytes, such as the build date in `build.prop`): a manifest that pins every project to the exact
commit r20 was built from, the Franklin device and vendor trees, all patches, the prebuilt kernel and the scripts.
The home-screen app is built separately from
[`franklin-nuvio-launcher`](https://github.com/Massacre80/franklin-nuvio-launcher) (branch `franklin`); its
release APK and ART profile are already included in `device/jio/franklin/FranklinTvUiApps/`.

**You need:** a Linux x86-64 machine with several hundred GB free and 32 GB RAM (we build on 30 GB), `repo`, `git-lfs` and Python 3.

```sh
# 0. This repository, with its LFS files (the app APKs)
git clone -b nuvio https://github.com/Massacre80/franklin-os.git && cd franklin-os && git lfs pull && cd ..

# 1. AOSP 17 + the Amlogic / LineageOS / MindTheGapps projects, at the exact r20 commits
mkdir aosp17 && cd aosp17
repo init -u https://android.googlesource.com/platform/manifest -b android-17.0.0_r2
cp ../franklin-os/manifests/snapshot-r20.xml .repo/manifests/franklin-r20.xml
repo init -m franklin-r20.xml && repo sync -c -j8

# 2. The Franklin trees (not part of any manifest)
cp -r ../franklin-os/device/jio            device/jio
cp -r ../franklin-os/device/lineage        device/lineage
cp -r ../franklin-os/vendor/jio            vendor/jio
cp -r ../franklin-os/kernel/vendor/jio     kernel/platform/kernel-5.15/vendor/jio

# 3. The patches (one per project, listed in scripts/patch_projects.txt), the .find-ignore markers and the
#    common_drivers link in the kernel tree. check_sync.sh then confirms the tree is exactly r20.
../franklin-os/scripts/apply_patches.sh "$PWD"
../franklin-os/scripts/check_sync.sh "$PWD"

# 4. Build, then package the super-only TWRP ZIP (run the scripts from the checkout)
../franklin-os/scripts/build/build_full.sh       # checks the tree, lunch aosp_franklin-cp4a-userdebug, then m
../franklin-os/scripts/build/package_super_zip.sh my-build
```

The scripts expect this repository at `~/franklin-os`, the tree at `~/aosp17` and a work folder at `~/aosp17_work`.
The ZIP lands in `~/aosp17_work/release_my-build/`. A first build takes a few hours; after a change, only the changed
parts rebuild (`scripts/build/build_super.sh` rebuilds just `super.img`).

<details>
<summary><b>Changing AOSP code</b></summary>

`patches/` is the only record of what Franklin changes in AOSP projects: one patch per project, listed in
`scripts/patch_projects.txt`, each the full difference from the commit pinned in the snapshot manifest.
Never write or edit a patch by hand:

```sh
# edit files in ~/aosp17, then
~/franklin-os/scripts/export_patches.sh ~/aosp17   # rewrites patches/ from the tree
~/franklin-os/scripts/check_sync.sh ~/aosp17       # must say IN SYNC
# commit and push patches/ (and any change to device/, vendor/ or kernel/ copied into this repository)
```

A project changed for the first time needs a line in `scripts/patch_projects.txt` first; `check_sync.sh` names it.
Both build scripts run `check_sync.sh` before building and refuse to start when the tree and this repository
disagree (`FRANKLIN_ALLOW_UNSYNCED=1` builds anyway, for an experiment). They record the result next to `super.img`
in `super.img.source`, and `package_super_zip.sh` packages a release only from a build of a commit that is on GitHub
(tags ending in `-test` are exempt), so every release can be rebuilt from this branch.
</details>

<details>
<summary><b>Rebuilding the kernel and the boot image</b></summary>

The r3 kernel is prebuilt in `device/jio/franklin/prebuilt/kernel/` (with `SHA256SUMS`), and the matching boot image
is in `release/boot/`. To build the kernel yourself (Kleaf):

```sh
bash ~/aosp17_work/build_kernel.sh              # //vendor/jio/franklin-build:franklin_dist
bash ../franklin-os/scripts/import_kernel.sh    # copies Image, modules and DTB into the device tree
```

The kernel that goes into `boot.img` wraps a small DTB loader around the 5.15 `Image`:
`device/jio/franklin/dtbloader/build.sh <Image.gz> <dtb> <Image-dtbloader.gz>`. The r3 boot image header is in
`release/boot/franklin-aosp17-boot-20261209-r3.header.txt`.
</details>

<details>
<summary><b>Updating the home-screen app</b></summary>

```sh
git clone -b franklin https://github.com/Massacre80/franklin-nuvio-launcher.git && cd franklin-nuvio-launcher
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
JAVA_HOME=<JDK 21> ./gradlew :app:assembleFullRelease
cp app/build/outputs/apk/full/release/app-full-release.apk \
   ../franklin-os/device/jio/franklin/FranklinTvUiApps/FranklinNuvioLauncher.apk
cp app/build/intermediates/combined_art_profile/fullRelease/compileFullReleaseArtProfile/baseline-prof.txt \
   ../franklin-os/device/jio/franklin/FranklinTvUiApps/FranklinNuvioLauncher-prof.txt
```

The ROM build re-signs the APK with the platform key and compiles it ahead of time with that profile.
</details>

## Status and known limitations

- **Tested on one box.** r20 boots and runs daily on a single JHSD200 (`Jio/aosp_franklin/franklin:17/CP4A.261205.010`).
  Other remotes, HDMI sinks and streaming apps have had little testing.
- **SELinux is enforcing.** Security patch level 2026-12-05. `userdebug` build with test keys.
- **`/data` is not encrypted.** File-based encryption is off, as on the stock Jio firmware.
- **Widevine L1 is reported, streaming apps are untested.** The box reports Widevine security level L1, but
  playback in Netflix, Prime Video, Disney+ and other DRM streaming apps has not been verified yet.
- **Earlier builds** reported open items in the automated verifier (kernel / DTB-loader layout checks,
  `LeanbackIME` and `TvSampleLeanbackLauncher` absent, FBE off). They are being worked through.

## Repository layout

| Path | Contents |
|---|---|
| `device/jio/franklin/` | AOSP 17 device tree (`aosp_franklin`), DTB loader, init scripts, keylayouts, LED feedback, overlays, sepolicy, prebuilt 5.15 kernel and DTB, Franklin apps, TWRP installer (`flash-zip/`) |
| `vendor/jio/franklin/` | Device vendor blobs (Mali-G31 `r47p0`, `libchrome_a16` for `c2.amlogic`) |
| `kernel/` | Kleaf build target (`vendor/jio/franklin-build/`) and the franklin DTS |
| `device/lineage/sepolicy/` | LineageOS sepolicy pieces (libperfmgr, libion) the Amlogic trees include |
| `patches/` | Patches against the manifest revisions: Amlogic device and vendor trees, `frameworks/base`, `frameworks/native`, Wi-Fi, `wpa_supplicant`, Realtek Bluetooth, MindTheGapps AOT profiles, kernel `common_drivers` (DTS, HDMI-TX, DRM, TDM audio) and `media-modules` |
| `manifests/` | `snapshot-r20.xml` (every project pinned to r20; `snapshot-r6.xml` for r6), `franklin.xml` and `kernel-5.15.xml` (branch-tracking local manifests) |
| `release/boot/` | The r3 boot image paired with r6 and r20 |
| `scripts/` | `patch_projects.txt`, `apply_patches.sh`, `export_patches.sh`, `check_sync.sh`, `import_kernel.sh`, `build/` (build, package and flash scripts), DTS and audit tools |
| `docs/` | Hardware reference, A17 patch notes, development notes, screenshots |

**Branches:** `nuvio` (this one: Nuvio home screen + MindTheGapps minimal) and `gapps` (Google TV launcher +
MindTheGapps full). Both share the device tree and kernel and differ only in the launcher block of `aosp_franklin.mk`.

## Credits

**Home screen**

- [Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV) by homelessbrian (GPL-3.0): the direct base of the
  Franklin home screen (Live TV guide, Multiview, Sports hub, Calendar and recordings).
- [NuvioTV](https://github.com/NuvioMedia/NuvioTV) by NuvioMedia (GPL-3.0): the original Nuvio TV app that
  Nuvio + IPTV is built on.

**ROM base**

- [Android Open Source Project](https://source.android.com/): Android 17 TV (`android-17.0.0_r2`).
- [LineageOS](https://github.com/LineageOS): the Amlogic G12 device trees
  ([common](https://github.com/LineageOS/android_device_amlogic_common),
  [g12-common](https://github.com/LineageOS/android_device_amlogic_g12-common)) and the
  [Amlogic 5.15 kernel](https://github.com/LineageOS/android_kernel_amlogic_kernel-5.15), with its
  [common drivers](https://github.com/LineageOS/android_kernel_amlogic_common_drivers) and
  [media modules](https://github.com/LineageOS/android_kernel_amlogic_media-modules).
- [TheMuppets](https://github.com/TheMuppets/proprietary_vendor_amlogic_g12-common): Amlogic G12 vendor files.
- [MindTheGapps](https://github.com/MindTheGapps/vendor_gapps_tv): Google apps for Android TV.
- [TWRP](https://twrp.me/): recovery.

**Libraries and assets used by the home screen**

- [AndroidX Media3 / ExoPlayer](https://github.com/androidx/media) and
  [libmpv-android](https://github.com/jarnedemeulemeester/libmpv-android): playback.
- [Coil](https://github.com/coil-kt/coil): images.
- [Haze](https://github.com/chrisbanes/haze): blur effects.
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) and [Silero VAD](https://github.com/snakers4/silero-vad):
  on-device speech for subtitle sync.
- [Comskip](https://github.com/erikkaashoek/Comskip): commercial detection in recordings.
- [tv-logos](https://github.com/tv-logo/tv-logos): channel logos.
- [U²-Net](https://github.com/xuebinqin/U-2-Net) (Apache-2.0) and [LiteRT](https://github.com/google-ai-edge/LiteRT):
  screensaver cut-outs.

**Fonts**

- [Google Sans Flex](https://github.com/googlefonts/googlesans-flex), [Inter](https://github.com/rsms/inter) and
  [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono), all under the SIL Open Font License.

## License and disclaimer

The kernel and its patches are GPL-2.0 and the home-screen app is GPL-3.0. AOSP code keeps its Apache-2.0 license,
and third-party binaries keep their own licenses.

Franklin OS is an unofficial community project with no affiliation to Jio, Google, Amlogic or the Nuvio
projects; their names and marks belong to their owners. It comes with no warranty: you flash at your own risk.
