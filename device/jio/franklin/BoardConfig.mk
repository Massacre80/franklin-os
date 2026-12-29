# SPDX-License-Identifier: Apache-2.0
# Jio JHSD200 "franklin" - AOSP 17 board config
DEVICE_PATH := device/jio/franklin
FRANKLIN_KERNEL_DIR := $(DEVICE_PATH)/prebuilt/kernel

TARGET_BOOTLOADER_BOARD_NAME := franklin
TARGET_AMLOGIC_SOC := g12a

## Common G12 board config (LineageOS g12-common, patched for plain AOSP - see PATCHES_A17.md)
include device/amlogic/g12-common/BoardConfigCommon.mk

## Play certification: Jio's firmware was never Google-certified, so there is no certified ID of its own.
## This is the certified Google TV Streamer ID, used in every partition (same value as device.mk's
## ro.build.fingerprint). It never changes between our ROMs, so PackagePartitions also looks at the
## build date to notice an update (patches/frameworks_base.patch).
BUILD_FINGERPRINT := google/kirkwood/kirkwood:14/UTTK.260317.003/15205007:user/release-keys
## The system partition has its own setting (otherwise ro.system.build.fingerprint keeps the Jio name).
BUILD_SYSTEM_FINGERPRINT := $(BUILD_FINGERPRINT)

## ---------------- SAFETY (never changes on this box) ----------------
## No vbmeta, no dtbo, no recovery, no bootloader images are produced or packaged.
BOARD_AVB_ENABLE := false
BOARD_AVB_MAKE_VBMETA_IMAGE_ARGS :=
BOARD_AVB_RECOVERY_KEY_PATH :=
BOARD_AVB_VBMETA_SYSTEM :=
# TWRP lives in recovery - never built here
TARGET_NO_RECOVERY := true
BOARD_KERNEL_SEPARATED_DTBO :=
# g12 releasetools would write bootloader/dtbo/vbmeta/logo in OTAs -> disabled
TARGET_RELEASETOOLS_EXTENSIONS :=
# TEE off -> no-AVB fstab (param/odm_ext read-only, no tee mount)
TARGET_RECOVERY_FSTAB := device/jio/franklin/init/fstab_no_avb.amlogic
## --------------------------------------------------------------------

## Kernel: Amlogic GKI 5.15 prebuilt (Kleaf), DTB embedded in boot.img (header v2, also as "second", like stock)
BOARD_PREBUILT_DTBIMAGE_DIR := $(FRANKLIN_KERNEL_DIR)/dtb

FRANKLIN_RAMDISK_MODULES := $(strip $(shell cat $(DEVICE_PATH)/ramdisk.modules.load))
FRANKLIN_SYSTEM_DLKM_MODULES := $(notdir $(strip $(shell cat $(FRANKLIN_KERNEL_DIR)/system_dlkm.modules.load)))
BOARD_VENDOR_RAMDISK_KERNEL_MODULES := $(addprefix $(FRANKLIN_KERNEL_DIR)/modules/,$(FRANKLIN_RAMDISK_MODULES))
BOARD_VENDOR_RAMDISK_KERNEL_MODULES_LOAD := $(FRANKLIN_RAMDISK_MODULES)
BOARD_SYSTEM_KERNEL_MODULES := $(addprefix $(FRANKLIN_KERNEL_DIR)/modules/,$(FRANKLIN_SYSTEM_DLKM_MODULES))
BOARD_SYSTEM_KERNEL_MODULES_LOAD := $(FRANKLIN_SYSTEM_DLKM_MODULES)
BOARD_VENDOR_KERNEL_MODULES := $(filter-out $(BOARD_SYSTEM_KERNEL_MODULES),$(sort $(wildcard $(FRANKLIN_KERNEL_DIR)/modules/*.ko)))
BOARD_VENDOR_KERNEL_MODULES_LOAD := $(strip $(shell cat $(DEVICE_PATH)/vendor_dlkm.modules.load))
BOARD_USES_VENDOR_DLKMIMAGE := true
BOARD_USES_SYSTEM_DLKMIMAGE := true

## Partitions - sizes from the stock DTB / on-eMMC MPT of this box
BOARD_SUPER_PARTITION_SIZE := 1837105152
BOARD_AMLOGIC_DYNAMIC_PARTITIONS_SIZE := 1832910848
BOARD_CACHEIMAGE_PARTITION_SIZE := 1174405120
## GApps now BAKED into content (system 691M product 562M system_ext 61M), so headroom
## is modest: images ~751M/~602M/~81M + vendor ~75M = ~1522M, fits group budget 1832910848
BOARD_SYSTEMIMAGE_PARTITION_RESERVED_SIZE := 62914560
BOARD_SYSTEM_EXTIMAGE_PARTITION_RESERVED_SIZE := 20971520
BOARD_PRODUCTIMAGE_PARTITION_RESERVED_SIZE := 41943040

## Properties
TARGET_VENDOR_PROP += $(DEVICE_PATH)/vendor.prop
TARGET_ODM_PROP += $(DEVICE_PATH)/odm.prop

## Wi-Fi (Realtek, as dopinder)
BOARD_WLAN_DEVICE := realtek
BOARD_WPA_SUPPLICANT_DRIVER := NL80211
WPA_SUPPLICANT_VERSION := VER_0_8_X
BOARD_HOSTAPD_PRIVATE_LIB := lib_driver_cmd_rtl
BOARD_WPA_SUPPLICANT_PRIVATE_LIB := lib_driver_cmd_rtl
WIFI_DRIVER_SOCKET_IFACE := wlan0
## Realtek driver_cmd lib lives in the hardware/realtek/wlan Soong namespace: Soong needs the qualified name
BOARD_HOSTAPD_PRIVATE_LIB_SOONG := //hardware/realtek/wlan:lib_driver_cmd_rtl
BOARD_WPA_SUPPLICANT_PRIVATE_LIB_SOONG := //hardware/realtek/wlan:lib_driver_cmd_rtl

## SELinux: franklin vendor additions (te_macros: rw_dir_file used by g12 sepolicy)
BOARD_VENDOR_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/vendor
SYSTEM_EXT_PUBLIC_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/system_ext/public
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy/system_ext/private

## Apps render through Skia Vulkan (HWUI), like SurfaceFlinger's RenderEngine already does.
## Sets ro.hwui.use_vulkan=true in vendor/build.prop (build/make/core/sysprop_config.mk).
## Measured on the box with debug.hwui.renderer=skiavk: Home scroll jank 85% -> 58%
## (p50 73 -> 57 ms), Discover grid 55% -> 41% (p50 61 -> 48 ms); Home, Quick Settings,
## scrims and posters checked visually.
## Known driver limit (Mali-G31 r47p0): PixelCopy readback of a hardware video surface aborts the app
## (VK_ERROR_DEVICE_LOST in Readback::copySurfaceInto). Our apps must not read back video frames;
## the launcher's Live TV freeze check uses player frame counters instead (2026-12-08).
TARGET_USES_VULKAN := true
