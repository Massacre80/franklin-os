# SPDX-License-Identifier: Apache-2.0
# Jio JHSD200 "franklin" - AOSP 17 Android TV + MindTheGapps ATV Minimal (no Google TV ads/launcher)

PRODUCT_IS_ATV := true
$(call inherit-product, device/google/atv/products/atv_base.mk)

# UI sound effects (focus/keypress ticks), as AOSP TV reference products do
$(call inherit-product-if-exists, frameworks/base/data/sounds/AudioTv.mk)

# Official MindTheGapps Android TV Minimal (Android 17 cinnamonbun, 32-bit ARM).
# GMS_VARIANT := minimal explicitly EXCLUDES TVLauncher & TVRecommendations (zero Google TV ads).
# FranklinRemoteSetup is the setup wizard. SetupWraithPrebuilt stays installed only for its add-account
# screen (QR / phone / computer sign-in); its setup and Home entries are disabled via sysconfig
# component-override (FranklinRemoteSetup/franklin-setupwraith-overrides.xml).
GMS_VARIANT := minimal
PRODUCT_GMS_CLIENTID_BASE := android-google
$(call inherit-product, vendor/gapps_tv/arm/arm-vendor.mk)

# HOME launcher (branch nuvio): FranklinNuvioLauncher. It overrides TvSampleLeanbackLauncher,
# so it is the only HOME app. (FranklinKeyboard replaces legacy LeanbackIME.)
PRODUCT_PACKAGES += \
    FranklinNuvioLauncher

$(call inherit-product, device/jio/franklin/device.mk)

PRODUCT_NAME := aosp_franklin
PRODUCT_DEVICE := franklin
PRODUCT_BRAND := Jio
PRODUCT_MODEL := JHSD200
PRODUCT_MANUFACTURER := Jio
