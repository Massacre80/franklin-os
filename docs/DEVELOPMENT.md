# Development notes

Historical notes moved from the README.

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
