# Jio JHSD200 (`franklin` / `franklin_bluebank`) — Verified Hardware & Stock Driver Reference

> **Version 3 (2026-12-05)** — Clean rebuild from primary evidence only. Every entry below is verified directly against the **true stock dump** (`/Volumes/My files/jistb/JHSD200_DEC2026/`) or live board measurements. Zero guesswork, zero cross-device contamination.

### Primary Evidence Sources
- **True stock partitions:** `JHSD200_DEC2026/stock_partitions/` (non-A/B, `STB-JHSD200-11.3.46`, Android 11 SDK 30, 4.9.269 kernel, built `2026-09-17`). *(Never use `falcon:~/rom_dump/` — that is a different device.)*
- **True stock DTB:** `JHSD200_DEC2026/derived/boot_true_stock/dtb` (`AML_` v2 pack: `g12a_u212_1gcable` + **`g12a_u212_2g`** — our board, 86,074 B, decompiled via `dtc`).
- **True stock DTBO:** `JHSD200_DEC2026/stock_partitions/dtbo.img` (enables `dummy-battery` + `dummy-charger` only).
- **Live stock capture (2026-12-02):** `JHSD200_DEC2026/live/` (`hardware-inventory.txt`, `boot-and-properties.txt`, `kernel.config`, `lpdump.txt`, `platform-vintf-adb.txt`).
- **Stock vendor manifest:** `JHSD200_DEC2026/reports/BLOB_MANIFEST.tsv` and `derived/boot_true_stock/ramdisk_root/first_stage_ramdisk/fstab.amlogic`.

---

## 1. Identity, Bootloader & Hard Safety Rules

| Field | Value |
|---|---|
| Commercial Model | Jio **JHSD200** (`UHDHybridSTB`) |
| Board / Device Codename | `franklin` / `franklin_bluebank` (OEM/ODM: Bluebank / Droidlogic) |
| Stock `amlogic-dt-id` | `g12a_u212_2g` (`ro.boot.hardwareid=V02`) |
| Stock Firmware | `STB-JHSD200-11.3.46` (`Jio/UHDHybridSTB/franklin:11/11.3.46/20260917:user/release-keys`) |
| Stock Kernel / ABI | Linux `4.9.269` (aarch64, gcc 4.9) + **32-bit userspace** (`armeabi-v7a`, `zygote32`) |
| Bootloader | Jio U-Boot `01.01.260917.222521` — **unlocked (`orange`)** via `env` `lock=10000000` |
| U-Boot `bootm` Kernel Ceiling | `loadaddr=0x3080000`, kernel inflates to `0x1080000` → **max uncompressed payload 33,556,480 B (32.00 MiB)** |

### Hard Safety Rules (Non-Negotiable)
- **NEVER flash or erase:** `bootloader`, `mmcblk0boot0/1`, `vbmeta`, `env`, `tee`, `recovery`, `dtbo`, `param`, `reserved` (`_aml_dtb`), `factory`, `cri_data`, `rsv`, `oem`, `odm_ext`.
- **ONLY flash:** `super` and `boot` (and never run `m otapackage` or `m dist` with Amlogic releasetools).
- UART console, USB burn mode, and eMMC shorting are locked/disabled on JHS units — `vbmeta`/`bootloader` damage is a hard brick.

---

## 2. SoC, CPU & Power Delivery

- **SoC:** Amlogic **S905X2** (G12A family, `cpu-major-id 0x28` rev 0, compatible `"amlogic, cpu-major-id-g12a"`).
- **CPU:** **4× ARM Cortex-A53** (ARMv8-A, implementer `0x41`, part `0xd03`, `r0p4`), single shared cluster (`opp-shared`).
- **Hardware ISA Extensions:** `neon`, `vfpv4`, `idiva`, `idivt`, `lpae`, **`aes`, `pmull`, `sha1`, `sha2`, `crc32`** (ARMv8 crypto extensions active).
- **PMU:** `arm,armv8-pmuv3` wired (usable for `simpleperf` / PGO profiling).
- **CPU Supply (`vddcpu0`):** PWM regulator (`pwmao_d-regulator`, `pwm_AO_cd` ch 1, `max-duty-cycle = 0x4e2`), range **721–1022 mV** (`0xb0068–0xf9830`), `regulator-always-on`.

### Stock CPU OPP Table (`cpu_opp_table0`, `operating-points-v2`)
| OPP | Frequency | Voltage |
|---|---|---|
| `opp00` | 100 MHz | 731 mV (`0xb2778`) |
| `opp01` | 250 MHz | 731 mV |
| `opp02` | 500 MHz | 731 mV |
| `opp03` | 667 MHz | 731 mV |
| `opp04` | 1000 MHz | 731 mV |
| `opp05` | 1200 MHz | 761 mV (`0xb9ca8`) |
| `opp06` | 1398 MHz | 791 mV (`0xc11d8`) |
| `opp07` | 1512 MHz | 831 mV (`0xcae18`) |
| `opp08` | 1608 MHz | 871 mV (`0xd4a58`) |
| `opp09` | 1704 MHz | 921 mV (`0xe0da8`) |
| `opp10` | **1800 MHz** | 981 mV (`0xef808`) |

---

## 3. GPU (ARM Mali-G31 MP2 / Bifrost)

- **Hardware:** **ARM Mali-G31 MP2** (`dvalin`, Bifrost arch `7.0.9 r0p0`, `0x07000903`), MMIO `0xffe40000`, IRQs `160/161/162` (`GPU`/`MMU`/`JOB`).
- **Core Geometry:** Stock DTB declares `sc_mpp = 1`, `num_of_pp = 2` → **1 shader core (`core mask 0x1`) with 2 execution engines (MP2)**. *(This is standard S905X2 Mali-G31 MP2 architecture, not a defective/binned core.)*
- **Graphics APIs (stock):** OpenGL ES 3.2 (`ro.opengles.version=196610`), Vulkan 1.1 (`ro.hardware.vulkan=amlogic`, dEQP 2020-03-01).
- **Stock GPU DVFS Table (`bifrost`):**
  - Defined steps in DTB: 125 MHz (`fclk_div4`), 250 MHz (`fclk_div4`), **285.7 MHz** (`fclk_div7`), **400 MHz** (`fclk_div5`), **500 MHz** (`fclk_div4`), **666.7 MHz** (`fclk_div3`), 800 MHz (`fclk_div2p5`), **846 MHz** (`gp0_pll`, `0x326cef80`).
  - Active `tbl` progression in stock DTB: **285.7 → 400 → 500 → 666.7 → 846 MHz** (`keep_count = 5`, `voltage = 1150` field `0x47e`, `dvfs_period = 50 ms`).
  - *Note for 5.15 kernel:* Current 5.15 DTS lacks a standard `operating-points-v2` table for `mali_kbase r47p0` (`No OPPs found in device tree! Scaling timeouts using 100000 kHz`) — wiring proper OPPs is a Phase 1 kernel priority.

---

## 4. RAM, Reserved Memory & Swap

- **Physical RAM:** **2 GB** (`linux,usable-memory = 0x80000000`), DDR controller `dmc v1.10.2` (`ddr_bandwidth` @ `0xff638000`, `dmc_monitor`), `VDDQ1.5V` rail (DDR3-class; exact DRAM part requires BL2 UART log).
- **Stock Swap (`zram0`):** **640 MB** (`zramsize=671088640` in stock `fstab.amlogic`).

### Stock Reserved Memory / CMA (`g12a_u212_2g` DTB)
| Region | Compatible | Size | Location / Notes |
|---|---|---|---|
| `linux,secmon` | `shared-dma-pool` | 4 MB static → **64 MB runtime** | `0x05000000–0x08ffffff`, `no-map` (expanded by U-Boot for BL32 OP-TEE) |
| `ramoops` | `ramoops` | 1 MB | `0x07400000` (cmdline overrides: record `0x8000`, console `0x4000`) |
| `linux,meson-fb` | `shared-dma-pool` | 8 MB | `0x7f800000`, reusable (boot logo @ `0x3d800000` in bootargs) |
| `linux,ion-dev` | `shared-dma-pool` | 128 MB | reusable |
| `linux,ion-fb` | `amlogic, ion-fb-mem` | 28 MB | reusable |
| `linux,codec_mm_cma` | `shared-dma-pool` | **432 MB** (`0x1b000000`) | reusable (`linux,contiguous-region`) |
| `linux,vdin1_cma` | `shared-dma-pool` | 16 MB | reusable |

---

## 5. Storage — eMMC & Exact Partition Map

- **eMMC Chip:** **SanDisk DG4008** (iNAND, 8 GB class, manufactured 04/2018, manfid `0x45`, fwrev `"73103517"`).
- **Usable Capacity:** **7.28 GiB** (`7,820,083,200 B`, 15,273,600 × 512 B sectors) + `mmcblk0boot0` (4 MB) + `mmcblk0boot1` (4 MB) + `mmcblk0rpmb` (hardware locked).
- **Host Controller:** `sd_emmc_c` (`emmc@ffe07000`, `meson-mmc-g12a`), 8-bit bus, **HS200** (`max-frequency = 200 MHz`), `hw_reset` = periphs GPIO `0x26`, `gpio_dat3` = `0x1d`.
- **NAND / SD slot:** `nand` disabled; no external SD card slot (`sd_emmc_b1/b2/b3` disabled in static stock DTB).

### Exact eMMC Partition Table (Stock MPT — 17 DT partitions + bootloader/reserved/env)
| Partition | Start Sector | Size | DT Mask | Flash Policy |
|---|---:|---:|---|---|
| `bootloader` | 0 | 4 MB | — | **OFF-LIMITS** |
| `reserved` (`_aml_dtb`) | 73,728 | 64 MB | — | **OFF-LIMITS** |
| `cache` | 221,184 | 1120 MB | `0x2` | wipeable |
| `env` | 2,531,328 | 8 MB (64 KB active + CRC32) | — | **OFF-LIMITS** |
| `logo` | 2,564,096 | 8 MB | `0x1` | untouched |
| `recovery` | 2,596,864 | 24 MB | `0x1` | TWRP (user-managed) |
| `misc` | 2,662,400 | 8 MB | `0x1` | untouched |
| `dtbo` | 2,695,168 | 8 MB | `0x1` | **OFF-LIMITS** (enables dummy battery/charger) |
| `cri_data` | 2,727,936 | 8 MB | `0x2` | **OFF-LIMITS** |
| `param` | 2,760,704 | 16 MB | `0x2` | **OFF-LIMITS** (mount `ro,nofail`) |
| `boot` | 2,809,856 | **16 MB** | `0x1` | **FLASHABLE** |
| `rsv` | 2,859,008 | 16 MB | `0x1` | **OFF-LIMITS** |
| `metadata` | 2,908,160 | 16 MB | `0x1` | wipeable on format |
| `vbmeta` | 2,957,312 | 2 MB | `0x1` | **OFF-LIMITS (BRICK RISK)** |
| `tee` | 2,977,792 | 32 MB | `0x1` | **OFF-LIMITS** (stock BL32 + TA storage) |
| `factory` | 3,059,712 | 8 MB | `0x11` | **OFF-LIMITS** (do not mount rw) |
| `oem` | 3,092,480 | 16 MB | `0x1` | **OFF-LIMITS** |
| `odm_ext` | 3,141,632 | 16 MB | `0x1` | **OFF-LIMITS** (mount `ro,nofail`) |
| `super` | 3,190,784 | **1752 MB** (`1,837,105,152 B`) | `0x1` | **FLASHABLE** |
| `data` | 6,795,264 | **4.04 GiB** (`8,478,336` sectors) | `0x4` | **Plaintext on stock** (no FBE flag in stock fstab) |

- **Stock `super` (non-A/B, metadata v10.0, 2 metadata slots):** `system` 1,265.5 MB, `vendor` 203.1 MB, `product` 217.0 MB, `odm` 0.95 MB (total ~1.69 GB).

---

## 6. Verified GPIO, LEDs, Buttons, I2C, UART & IR Map

*(Phandles resolved directly from stock `g12a_u212_2g` DTB: `0x17` = `pinctrl_periphs` (`gpio`), `0x69` = `pinctrl_aobus` (`gpio_ao`).)*

| Function | Controller | Pin / Raw Index | Polarity / Config | Notes |
|---|---|---|---|---|
| **`sys_led`** (main **GREEN** LED) | `gpio_ao` (`0x69`) | **`GPIOAO_11`** (`0x0b`) | Active-LOW (`1`) | Stock default-on; solid while awake |
| **`remote_led`** (secondary **RED** LED) | `gpio` (`0x17`) | **`GPIOZ_9`** (`0x0a`) | Active-LOW (`1`) | Pulses on input; solid RED in standby |
| **BT pairing button** (`bluetooth`) | `gpio_ao` (`0x69`) | **`GPIOAO_3`** (`0x03`) | Active-HIGH (`0`) | `gpio_keypad` keycode `600`, polling 20 ms |
| **Rear reset button** (`mic`/`sys_reset`) | `gpio_ao` (`0x69`) | **`GPIOE_2`** (`0x0e`) | Active-HIGH (`0`) | `gpio_keypad` keycode `248` + `gpioreset` |
| **AV-out audio mute** (`avout_mute`) | `gpio` (`0x17`) | **`GPIOH_5`** (`0x16`) | Active-HIGH (`0`) | `auge_sound` |
| **Speaker mute** (`spk_mute`) | `gpio_ao` (`0x69`) | **`GPIOAO_2`** (`0x02`) | Active-LOW (`1`) | `auge_sound` |
| **WiFi power-on** (`RTL8822CS`) | `gpio` (`0x17`) | **`GPIOX_6`** (`0x48`) | Active-HIGH (`0`) | + `pwm_e` (`wifi_pwm_conf` 32 kHz LPO clock) |
| **WiFi IRQ** (`RTL8822CS`) | `gpio` (`0x17`) | **`GPIOX_7`** (`0x49`) | `GPIO_IRQ_LOW` | `aml_wifi` |
| **BT reset / wake / hostwake** | `gpio` (`0x17`) | **`GPIOX_17 / 18 / 19`** (`0x53/54/55`) | Active-HIGH (`0`) | `bt-dev` |
| **DVB demod reset / ant-power** | `gpio` (`0x17`) | **`GPIOZ_2`** (`0x02`) | Active-HIGH (`0`) | `dvb-mxl248` (`fe0`/`fe1` shared) |

### Buses & Peripherals
- **I2C:**
  - `i2c2` (`0xffd1d000`, 300 kHz): **enabled** (`dvb-extern` reference).
  - `i2c3` (`0xffd1c000`, 200 kHz): **enabled** — carries **MxL248 DVB demod @ `0x63` / `0x60`**. Stock DTB also marks `tlc59116@60` okay (unpopulated on this g12a board; front LED is GPIO-driven); external speaker amps `ad82584f@31`, `tas5707@1b`, and `bl_extern@2c` are **disabled**.
  - `i2c0`, `i2c1`, `i2c_AO`, `i2c_AO_slave`: **disabled**.
- **SPI:** `spicc0` (`0xffd13000`) and `spicc1` (`0xffd15000`): **disabled** (no SPI peripherals).
- **PCIe:** `pcie_A` (`0xfc000000`): **disabled** (no PCIe hardware).
- **UARTs:**
  - `uart_AO` (`ttyS0` @ `0xff803000`, 115200): **enabled** (console).
  - `uart_A` (`ttyS1` @ `0xffd24000`, 128 B FIFO): **enabled** (RTL8822CS Bluetooth HCI).
  - `uart_B`, `uart_C`, `uart_AO_B`: **disabled**.
- **IR:** `meson-remote` RX @ `0xff808040` (**enabled**, NEC protocol); `meson-irblaster@14c` **disabled** (no blaster hardware).
- **ADC Keypad:** `adc_keypad` **disabled** (no ADC buttons).

---

## 7. Network, Wireless & USB

### Ethernet
- **MAC:** `g12a-eth-dwmac` (`snps,dwmac`) @ `0xff3f0000`, IRQ 8 (`eth_cfg` `0xff634540`, `eth_pll` `0xff64c000`, `eth_reset` `0xffd01008`).
- **PHY:** **Amlogic internal 10/100 PHY** (`internal_phy = 1`, `mc_val = 0x4be04`, PHY ID `0x01803301`). **No external Gigabit/Realtek/Maxio PHY chip on board.**

### WiFi & Bluetooth (Combo Chip)
- **Chip:** **Realtek RTL8822CS** (SDIO WiFi 802.11ac 2×2 + UART Bluetooth 5.0), SDIO ID `0x024c:0xc822`.
- **Stock WiFi Driver:** `8822cs.ko` (`rtl88x2cs v5.14.0.2`, `rtw_country_code=IN`, `wlan0` + `p2p0`).
  - *5.15 note:* Cap SDIO bus at **166.67 MHz** (200 MHz SDR104 triggers CMD53 CRC errors on 5.15).
- **Stock BT Stack:** Realtek UART HCI on `ttyS1` (`android.hardware.bluetooth@1.0-service-droidlogic`), firmware `vendor/firmware/rtl8822cs_fw` (75 KB) + `rtl8822cs_config` (92 B).
- **Stock Jio Remotes:** Keylayouts `Vendor_0001_Product_0001.kl` (IR), `Vendor_1d5a_Product_c081.kl`, `Vendor_1d5a_Product_c082.{kl,idc}`, `Vendor_7545_Product_0021.kl`, `Vendor_7545_Product_0180.{kl,idc}`, `Vendor_7545_Product_0190.kl`.

### USB
- **Controllers:** `dwc3@ff500000` (USB 3.0 xHCI host) + `dwc2_a@ff400000`, PHYs `usb2phy@ffe09000` + `usb3phy@ffe09080`.
- **Peripheral Support Policy:** Keep all standard USB HID (mice, keyboards, gamepads) and USB storage filesystems (`exfat`, `vfat`, `ntfs3`).

---

## 8. DVB / Broadcast Tuner (Confirmed Populated)

Live stock `lsmod` (`JHSD200_DEC2026/live/hardware-inventory.txt`) settles which tuner hardware is physically wired:
- **Active Demodulator:** **MaxLinear MxL248** (`dvb-mxl248`, `fe0_demod = "bluebank_mxl248"`, I2C3 `0x63` / `0x60`, reset/ant-power `GPIOZ_2`).
  - Live stock `lsmod`: **`mxl248_fe` — `Used by 2`** (bound to both frontends `fe0`→`ts0`, `fe1`→`ts1`).
  - Unused multi-board modules loaded on stock: `mxl251_fe` (`Used by 0`), `tc6930_fe` (`Used by 0`).
- **Hardware Demux:** `demux` (`amlogic, dvb-demux`, `aml_hardware_dmx.ko`, **`Used by 4`**), serial TS0 (`dvb_s_ts0_pins` AO) + serial TS1 (`dvb_s_ts1_pins` periphs Z).
- **CI / CAM:** **Not present** (`ci.ko` and `cimax-usb.ko` are shipped-unused; no CI DT node).

---

## 9. Video, Display & Audio Pipeline

### Video & Display
- **HDMI TX:** `amhdmitx` (HDMI 2.0b, 4K60, HDR10/HLG/Dolby Vision `amdolby_vision`, `amlvecm`, `hdmitx_hpd` IRQ `0x39`), HDCP 1.4 TX provisioned (`hdcp` unifykey 308 B + `hdcp22_fw_private` 32 B; HDCP 2.2 content keys not provisioned).
- **HDMI-CEC:** `aocec` (`amlogic, aocec-g12a`, `ee_cec`, CEC v5, `arc_port_mask = 0x2`).
- **Analog Video Out:** `cvbsout` + `vdac-g12a` (`576cvbs` supported in bootargs).
- **2D / Composition:** `ge2d-g12a`, `rdma`, `canvas`, `video_composer`, `vout`/`vout2`, `meson_uvm`, `meson_videotunnel`, `multi-di` (deinterlacer), `vdin0`/`vdin1`.
- **Hardware Video Decoders (`vdec` / `vcodec_dec`):** H.264, H.264 MVC, H.265/HEVC, VP9, AV1, AVS2, MAVS, MPEG-1/2, MPEG-4, VC-1, MJPEG.
- **Hardware Encoders:** `amvenc_avc` (H.264), `hevc_enc` (`cnm, HevcEnc`), `jpegenc`.
- **Critical `codec_io` Physical Register Map (needed by 5.15 `dos_register_probe`):**
  - `cbus`: `0xffd00000` (`0x100000`)
  - `dos`: `0xff620000` (`0x10000`)
  - `hiubus`: `0xff63c000` (`0x2000`)
  - `aobus`: `0xff800000` (`0x10000`)
  - `vcbus`: `0xff900000` (`0x40000`)
  - `dmc`: `0xff638000` (`0x2000`)
  - `efuse`: `0xff630000` (`0x2000`)

### Audio (`auge_sound` / `AML-AUGESOUND`)
- **Controller:** `audiobus@0xff642000`, `g12a-audio-clocks`, `g12a-audio-ddr-manager`, `audiolocker`, `aml_snd_iomap`.
- **Internal DAC/Codec:** **`t9015`** (`amlogic, aml_codec_T9015` @ `0xff632000`, `is_auge_used = 1`, `tdmout_index = 1`) + `eqdrc` + `dummy_codec`.
- **Active Outputs:** HDMI audio (`tdmb`/`tdmc` + `spdif_b`), optical S/PDIF (`spdif` + `spdif_b`), analog AV-out (`t9015`, mute `GPIOH_5`), PDM mic & loopback DAI links present in `auge_sound` (7 DAI links total).
- **External Amps:** **None populated** (`ad82584f`, `tas5707` disabled in DTB).

---

## 10. Thermal & Cooling

- **Sensors (`amlogic, r1p1-tsensor`):**
  - `p_tsensor` (`soc_thermal`): `0xff634800` (`0x50`) + `0xff800268` (`0x4`), IRQ `0x23`.
  - `d_tsensor` (`ddr_thermal`): `0xff634c00` (`0x50`) + `0xff800230` (`0x4`), IRQ `0x24`.
- **Trip Points (both zones):**
  - `60 °C` (`0xea60`, passive switch-on, hyst 5 °C)
  - `75 °C` (`0x124f8`, passive control, hyst 5 °C)
  - `85 °C` (`0x14c08`, hot, hyst 5 °C)
  - `110 °C` (`0x1adb0`, critical, hyst 1 °C)
- **Cooling Devices (`meson-cooldev@0`):** `cpufreq_cool0` (min 1000 MHz), `cpucore_cool0` (min 1 core), `gpufreq_cool0` (min 400 MHz), `gpucore_cool0` (min 1 core).

---

## 11. Security, OP-TEE & Provisioning

- **TEE Firmware:** Stock 32 MB `tee` partition holds Jio **BL32 (OP-TEE)** + persistent TA storage mounted at `/mnt/vendor/tee` (`ext4`).
- **Stock Kernel TEE Drivers:** `vendor/lib/optee.ko` (`Used by 12`) + `vendor/lib/optee_armtz.ko` (`Used by 8`), plus `odm/etc/firmware/firmware.le` (134 KB), `tee-supplicant`, `tee_hdcp`, `tee_preload_fw`.
- **Unifykey Table (19 exact DT entries):**
  - **Provisioned (live verified, read-only):** `usid`, `mac`, `deviceid`, `acsdata`, **`hdcp` (308 B)**, **`widevinekeybox` (148 B)**, **`hdcp22_fw_private` (32 B)**.
  - **Defined in DT, NOT provisioned:** `mac_bt`, `mac_wifi`, `hdcp2_tx`, `hdcp2_rx`, `PlayReadykeybox25`, `prpubkeybox`, `prprivkeybox`, `attestationkeybox`, `netflix_mgkid`, `attestationdevidbox`, `oemkey`, `secure_boot_set` (efuse write-only).
- **Widevine L1 Path:** Requires stock `tee` untouched + OP-TEE kernel driver + `/mnt/vendor/tee` mount + `libteec.so` / `liboemcrypto.so` + Widevine DRM HAL. *(No Cast key slot exists on this board.)*

---

## 12. Stock Shipped Drivers & Clean 5.15 Porting Blueprint

Stock `vendor.img` ships **52 `.ko` kernel modules**, of which **only 30 are actually loaded** on live stock (`22` are multi-board bloat).

### A. The 30 Actually-Loaded Stock Kernel Modules → Clean 5.15 Strategy
| Subsystem | Stock 4.9 Module(s) | Live `Used by` | Clean 5.15 Kernel Strategy (No Shims) |
|---|---|---:|---|
| **WiFi** | `8822cs.ko` | 0 (active `wlan0`) | **Source-build** `vendor/amlogic/realtek-drivers/8822cs` (`rtw_country_code=IN`, 166.67 MHz SDIO cap) |
| **GPU** | `mali.ko` (`mali_kbase`) | 12 | **Source-build** `vendor/amlogic/gpu-modules/bifrost` (`r47p0`, `dvalin`) + wire real OPP table in DTS |
| **Video Media Stack (22 modules)** | `media_clock`, `firmware`, `video_framerate_adapter`, `decoder_common`, `stream_input`, `media_sync`, `vpu`, `encoder`, `jpegenc`, `amlogic_fbc_lib`, `amvdec_ports`, `amvdec_{av1,avs2,h264mvc,h265,mavs,mh264,mmjpeg,mmpeg12,mmpeg4,vc1,vp9}` | 1–17 | **Source-build** `vendor/amlogic/media-modules` for 5.15 + fix `cpu_ver_name` / `dos_register_probe` DTS mapping + 5.15 `video_ucode.bin` |
| **DVB / Demux (4 modules)** | `aml_hardware_dmx.ko`, **`mxl248_fe.ko`** *(active)*, `mxl251_fe.ko`, `tc6930_fe.ko` | 4 / **2** / 0 / 0 | Keep `amlogic-dvb-demux` (5.15); port `mxl248` frontend only if cable DVB is needed; **drop** `mxl251`/`tc6930`/`dvb-ci`/`usb-cam` |
| **OP-TEE (2 modules)** | `optee.ko`, `optee_armtz.ko` | 12 / 8 | Evaluate 5.15 `drivers/tee/optee` (or Amlogic 5.15 OP-TEE driver) against untouched stock BL32 for Widevine L1 (Phase 3b) |

### B. The 22 Shipped-Unused Stock `.ko` Modules → **DROP (Do Not Build or Load)**
- **Other WiFi chips (9):** `8723bu.ko`, `8723du.ko`, `8821cu.ko`, `8822bs.ko`, `88x2cu.ko`, `bcmdhd.ko`, `dhd.ko`, `dhdpci.ko`, `wlan_6174.ko`
- **Unused BT/SDIO/DVB-CI/Misc (6):** `aml_sdio.ko`, `rtk_btusb.ko`, `sdio_bt.ko`, `ci.ko`, `cimax-usb.ko`, `vlsicomm.ko`
- **Legacy single-instance VDEC / test (7):** `amvdec_avs.ko`, `amvdec_h264.ko`, `amvdec_mjpeg.ko`, `amvdec_mpeg12.ko`, `amvdec_mpeg4.ko`, `amvdec_real.ko`, `fake_video.ko`

### C. Also Strip from Current 5.15 `modules.bzl` / `vendor_dlkm` (Hardware Not Present on JHSD200)
- **Dead SoC/bus drivers:** `amlogic-pcie.ko`, `amlogic-spi.ko`, `amlogic-jtag.ko`, `amlogic-irblaster.ko`, `amlogic-dvb-ci.ko`, `amlogic-usb-cam.ko`, `amlogic-clk-soc-{s6,s7,s7d}.ko`, `amlogic-pinctrl-soc-{s6,s7,s7d}.ko`, `amlogic-camera.ko`, `snd-aloop.ko`
- **Dead Ethernet PHYs:** `amlogic-realtek.ko`, `amlogic-maxio.ko` *(keep `amlogic-inphy.ko` + `amlogic-mdio-g12a.ko` + `stmmac`/`dwmac-meson*`)*
- **Dead External Audio Codecs (7):** `amlogic-snd-codec-{ad82128,ad82584f,pa1,sy6026l,tas5707,tas5805,tl1}.ko` *(keep only `amlogic-snd-soc.ko`, `amlogic-snd-codec-t9015.ko`, `amlogic-snd-codec-dummy.ko`)*

### D. Stock Proprietary HALs & Configs — Clean Source vs Necessary Closed Blobs
| Component | Stock File(s) | Clean AOSP 17 Target |
|---|---|---|
| **GPU Userspace** | `libGLES_mali.so` (stock = older Bifrost) | Closed blob: LOS `dopinder` Mali-G31 `r47p0` `libGLES_mali.so` (ABI-matched to 5.15 `mali_kbase r47p0`) |
| **Display / HWC** | `composer@2.4-service.droidlogic` (HIDL) | `g12-common` AIDL `vendor.hwcomposer-3` + proper init ordering (retire `bootfix.rc`) |
| **Power HAL** | `android.hardware.power.aidl-service.droidlogic` + `vendor/etc/powerhint.json` | Port stock `powerhint.json` with clean AIDL Power HAL (`libperfmgr` or stock droidlogic AIDL) |
| **Audio HAL** | `audio.primary.amlogic.so` + `audio_policy_configuration.xml` + `mixer_paths.xml` | Build Amlogic/AOSP AIDL audio HAL cleanly from source + stock policy/mixer XMLs (retire `audio_shim`) |
| **Video Codec2** | Stock uses legacy OMX (`libOmxVideo.so`) | `g12-common` `c2.amlogic` blob (closed) + 5.15 `video_ucode.bin` |
| **Bluetooth / WiFi** | `rtl8822cs_fw` + `rtl8822cs_config` + Realtek BT HAL | Source-built `hardware/realtek/{rtkbt,wlan}` + stock/matched `rtl8822cs_fw` |
| **Thermal HAL** | `thermal@2.0-service.droidlogic` + `thermal_info_config.json` | Clean AIDL thermal HAL + board `thermal_info_config.json` + fixed kernel `r1p1-tsensor` & `cpucore` cooling |
| **DRM / Widevine** | `drm@1.3-service.widevine` + `liboemcrypto.so` + `libteec.so` | Widevine APEX / L1 once 5.15 OP-TEE path is verified against stock BL32 |

---

## 13. Only Remaining Unverified Hardware Item
- **Exact DDR chip part number / clock speed** (`VDDQ1.5V` indicates DDR3-class; exact timing/part is printed only by BL2 over UART, which is locked on JHS units). Everything else on the board is now verified from primary evidence.
