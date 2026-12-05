# franklin A17 — LEAN SHIP PLAN (2026-12-05)

Direction (user): start very lean. No GApps in base. Strip kernel drivers for hardware the
box DOES NOT HAVE (peripheral drivers for plug-in devices — USB HID incl. gaming, USB
filesystems — stay). Proprietary-first (stock blobs) or improve proprietary drivers.
Optimize speed/clocks/RAM. GApps = optional layer later, done properly.
Debug config initially: SELinux permissive, FBE off (TWRP data access). TEE = Widevine L1
goal. **HARDWARE.md is the hardware source of truth — the box HAS a DVB tuner.**

## Phase 0 — Lean baseline (no GApps)  [super + boot]
- aosp_franklin.mk: remove `inherit vendor/gapps_tv/arm/arm-vendor.mk`; restore AOSP TV
  reference trio per PATCHES_A17 §15: TvProvision, LeanbackIME, TvSampleLeanbackLauncher.
- Remove Phonesky prebuilt module + gms default-permissions copy (GApps companions).
- DEBUG CONFIG (user, initial): SELinux PERMISSIVE (write /sys/fs/selinux/enforce 0 in
  init.franklin.bootfix.rc — U-Boot env bootargs say enforcing and env is off-limits);
  FBE OFF (drop fileencryption= from /data in fstab_no_avb.amlogic -> ramdisk = boot.img;
  /data plaintext so TWRP can access it; format /data once after the change).
  REVERT both before ship.
- KEEP: kernel HDMI-resume fix (boot), CEC patches, jank prop, audio shim, libchrome_a16,
  LED feedback, bootfix rc, video_ucode 5.15 override.
- Rebuild super, flash, verify: boot -> TvProvision -> launcher; WiFi; HDMI audio; CEC;
  FULL sleep/wake test (validates kernel display-resume fix at last).
- Security (debug phase): SELinux permissive + FBE off per user request; stock vbmeta/tee
  untouched. Ship config reverts to enforcing + FBE. Non-GApps base = builds #1/#2 lineage
  (booted, display/WiFi/CEC worked). No saved pre-GApps super exists; rebuild is small/fast.

## Phase 0.5 — Shim retirement triage (user directive 2026-12-05: "do it right, not shit patches")
Rule: keep clean board support; keep shims ONLY until Phase 0 boots cleanly, then
replace them ONE BY ONE with proper fixes, verifying each before moving on.
Kernel baseline is now CLEAN (meson_hdmi.c + codec_mm.c reverted; only franklin DTS +
Makefile board support remain).

| Item | Verdict | Why |
|---|---|---|
| franklin DTS & build target | KEEP | standard AOSP board support |
| 5.15 video firmware | KEEP | required by 5.15 amvdec/media_modules stack |
| LED feedback & CEC patches | KEEP | clean board/HAL fixes (verify: no hardcoded sleeps) |
| Jank prop | KEEP | standard SF/HWUI tuning; verify with dumpsys gfxinfo later |
| Bootfix display hook | FIX PROPERLY | masks an HWC/systemcontrol/DRM init race |
| Audio shim | FIX PROPERLY | brittle across A17 Bionic/AudioFlinger updates |
| libchrome_a16 | FIX IF OPEN-SOURCE | keep only if a closed blob links to it |
| SELinux permissive (early-init) | FIX BEFORE DAILY USE | fine for bring-up; must become enforcing + real sepolicy |

### Replacement procedures (one at a time, in this order)
1. **Bootfix display hook → init ordering / MesonHwc mode-set.**
   Why needed now: SF often starts before systemcontrol finishes EDID read + output
   mode set → blank screen unless poked. Right way: fix service ordering in
   init.amlogic.rc so systemcontrol + HWC3 init cleanly BEFORE surfaceflinger (or do
   the initial mode-set inside MesonHwc), then DELETE the hook.
   Verify: reboot without hook → HDMI locks 1080p59.94 and reaches
   TvSampleLeanbackLauncher unaided.
2. **Audio shim → source-built HAL.**
   Right way: build Amlogic hardware/amlogic/audio (or AOSP AIDL audio HAL) from
   source against AOSP 17 headers; pair with stock audio_policy_configuration.xml +
   mixer_paths.xml. Only closed blobs (e.g. libdolbyms12.so) stay prebuilt.
   Verify: remove shim, reboot, dumpsys media.audio_flinger loads primary HDMI
   output cleanly, audio works.
3. **libchrome_a16 → drop where possible.**
   Right way: readelf -d across /vendor/bin + /vendor/lib* to find who NEEDs it.
   If that binary builds from source in our A17 tree → rebuild against A17 native
   libchrome/libbase and delete the shim. If closed prebuilt (e.g. c2.amlogic) →
   keep as targeted cc_prebuilt_library_shared (standard proper workaround).
   Verify: adb shell "lsof | grep libchrome_a16" — nothing loads it → drop from device.mk.
4. **If kernel regressions show up (clean baseline):**
   - meson_hdmi.c resume: fix power-domain/clock/HPD ordering in franklin DTS or the
     driver's pm_ops resume path — NOT a re-added 125-line workaround.
   - codec_mm.c init_mm: GKI 5.15 intentionally doesn't export init_mm to modules;
     update allocation/mapping to standard 5.15 DMA-BUF/vmalloc/dma_alloc_coherent
     APIs — NOT a re-export shim.
5. **SELinux permissive → enforcing** with real sepolicy fixes for every denial
   (audit2allow from permissive logs), before daily use/ship. FBE back on for ship.

## Phase 1 — HW video decode fix  [boot flash, approved category]
ROOT CAUSE (found 2026-12-05): DT node `cpu_ver_name` (compatible "amlogic, cpu-major-id-g12a",
mesong12a.dtsi:1866) has NO reg property. media-modules dos_register_probe()
(decoder_cpu_ver_info.c:887 -> register.c:336) maps DOS/DMC/SYSCTRL buses from that node's
reg; fails at i=0 -> reg_base[] NULL -> decoder drivers cannot control VDEC hardware ->
h264/vp9 microcode timeout loop (pc 0x427 status 0xf0), "No vdec".
Reference pattern: mesong12b.dtsi:1504 vcodec_dos_dev node:
  reg = <0x0 0xff620000 0x0 0x10000>,   /* dosbus */
        <0x0 0xff638000 0x0 0x2000>;    /* dmcbus */
  + clocks: parser_top/demux/ahbarb0/vdec/clk_{vdec,hcodec,hevc,hevcb}_mux.
Fix: franklin DTS overrides cpu_ver_name with reg (+clocks per g12a clkc IDs); check
SYSCTRL_BUS usage (g12b ships only 2 regs; probe error at i=2 tolerated, first 2 map).
Kernel rebuild -> import -> bootimage -> flash boot. Verify: vdec_status active,
h264+vp9 playback, zero timeout spam. This ALSO fixes setup-wizard black video screens.

## Phase 2 — Kernel strip: remove drivers for ABSENT hardware ONLY  [boot flash]
**Read HARDWARE.md first — the box HAS a DVB tuner (mxl248/mxl251, stock loads the fe
modules). Never assume; check stock DTB status + stock insmod list.**
- REMOVE candidates (verify each against HARDWARE.md + stock insmod list):
  amlogic-clk-soc-s6/s7/s7d (other SoCs), snd-aloop (virtual debug), other-SoC drivers,
  never-loaded multi-board options (wifi chips other than 8822cs, tc6930_fe, ci — verify).
- KEEP: DVB stack (mxl248_fe/mxl251_fe/aml_hardware_dmx/amlogic_fbc_lib), ALL USB HID
  (gaming included), USB filesystems (ntfs3/exfat), ethernet, i2c (tlc59116 LED driver),
  vdin0/1, spdif, encoders, dovi, crypto-ce, amlogic g12a media/drm/clk/wifi/bt.
- franklin.fragment: disable only absent-hardware subsystems.
- Constraint: bootm window margin (currently 1.47 MB under 33,556,480 limit) — strip only helps.
- Verify: boot + lsmod + WiFi/BT/CEC/video/sleep/USB/DVB regression.

## Phase 3 — Proprietary-first + clocks/RAM  [super, maybe boot]
- Audit every AOSP-generic piece that touches HW vs TRUE stock blob (mounted at
  falcon ~/aosp17_work/stock_extract/vendor):
  power HAL: stock = android.hardware.power.aidl-service.droidlogic (AIDL) +
  vendor/etc/powerhint.json + power.rc — PORT these (we currently run AOSP
  power-default). thermal, memtrack (stock memtrack.amlogic.so), gralloc/HWC
  (already stock droidlogic hwcomposer-3 — keep).
- DVFS/OPP: compare g12a CPU/GPU OPP tables vs stock DTB; bifrost dvfs_period=50 already set.
- RAM (2 GB): codec_mm CMA sizing (live CmaTotal ~488 MB, CmaFree ~135 MB at idle —
  measure actual video need), zram (live ~950 MB vs **stock 640 MB** per stock fstab;
  priority -2), lmkd minfree for TV.
- Media stack: keep LOS g12 c2.amlogic decoder blob + libchrome_a16 (proven ABI match);
  firmware = 5.15 media-modules tm2 ucode (baked). Re-test old g12 ucode only if Phase 1
  fix alone does not cure timeouts.

## Phase 3b — TEE userland + Widevine L1 (properly)  [super + boot; NEVER flash tee]
Goal: L1 using the STOCK provisioned widevinekeybox (148 B, confirmed present) + stock
Jio BL32 on the tee partition (untouched). Pieces (all exist in stock vendor dump):
- Kernel: optee driver for 5.15 (TRUE stock kernel = 4.9.269 Amlogic vendor — see
  HARDWARE.md §12; it used out-of-tree optee.ko/optee_armtz.ko from vendor/lib; check
  5.15 mainline drivers/tee/optee vs Amlogic port; /dev/tee + /dev/teepriv).
  Stock mounts /mnt/vendor/tee ext4 for TA storage — replicate in our fstab.
- Vendor: liboemcrypto.so (+ libcasoemcrypto.so), stock drm@1.3-service.widevine + rc
  (LOS dump has them); widevine apex already in g12-common vendor.
- secmem node + tee_hdcp (LOS PATCHES line 189 list) as needed.
- KeyMint/Gatekeeper: start software (current), evaluate stock TEE keymaster later
  (AmlKeymasterMasterKey exists in stock tee — LOS verified).
- Verify: MediaDrm session reports L1 (security level), provisioning intact, Netflix/
  Prime HD test. If Jio BL32 TA incompatibility appears (the original parked risk),
  document exactly which TA call fails — do NOT paper over it.
- HARD RULE: tee/env/vbmeta/recovery/dtbo/bootloader/param/reserved NEVER written.
  Provisioning keys must stay intact.

## Phase 4 — Boot speed + final polish  [boot flash LAST]
- Remove loglevel=7 printk.devkmsg=on (BoardConfig.mk:30) once everything confirmed.
- Module load order/parallelism, bootchart measurement, target: logo->launcher.
- Full regression: sleep/wake/CEC + OTP, video (h264/vp9/4K), WiFi/BT remote, LEDs, audio.

## Phase 5 (OPTIONAL, later) — GApps layer done properly
- MindTheGapps ATV (Baklava/API36, current) as the single source. ONE Play Store:
  Tubesky (its own) — DROP the duplicate Phonesky cluster (caused the priv-app crash saga).
- Setup wizard only after Phase 1 (its BT-pairing screen is a video loop; black = decode bug).
- Trim suite to essentials; verify setup flow end-to-end (network step, BT pairing, sign-in).

## Rules carried over
- NEVER touch vbmeta/env/recovery/dtbo/tee/bootloader. super + boot only.
- Never stop/start vendor.hwcomposer-3. adb root after every reboot. TWRP manual.
- Facts from references (stock dump, LOS PATCHES.md, amlogic reference DTS), not guesses.
