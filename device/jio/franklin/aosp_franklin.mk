# SPDX-License-Identifier: Apache-2.0
# Jio JHSD200 "franklin" - AOSP 17 Android TV (lean: ATV base only, no GMS, no Jio apps/telemetry)

PRODUCT_IS_ATV := true
$(call inherit-product, device/google/atv/products/atv_base.mk)
# UI sound effects (focus/keypress ticks), as AOSP TV reference products do
$(call inherit-product-if-exists, frameworks/base/data/sounds/AudioTv.mk)
# AOSP 17 TV reference (device/google/atv/products/gsi_tv_base.mk, aosp_tv_arm64.mk): atv_base.mk has no
# provisioning app, keyboard or home screen. First-boot provisioning (system_ext), TV keyboard and the
# AOSP TV launcher (product). Without them: TvSettings FallbackHome (grey screen), device_provisioned=0.
PRODUCT_PACKAGES += \
    LeanbackIME \
    TvProvision \
    TvSampleLeanbackLauncher
# LEAN BASE (PLAN_LEAN Phase 0): NO GApps. AOSP TV reference trio restored (matches
# device/google/atv/products/gsi_tv_base.mk): TvProvision = first-boot provisioning,
# LeanbackIME = TV keyboard, TvSampleLeanbackLauncher = home. GApps becomes an optional
# later layer (Phase 5) done properly with ONE Play Store.
$(call inherit-product, device/jio/franklin/device.mk)

PRODUCT_NAME := aosp_franklin
PRODUCT_DEVICE := franklin
PRODUCT_BRAND := Jio
PRODUCT_MODEL := JHSD200
PRODUCT_MANUFACTURER := Jio
