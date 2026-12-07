# SPDX-License-Identifier: Apache-2.0
# Jio JHSD200 "franklin" - AOSP 17 Android TV + MindTheGapps ATV (branch gapps: Google TV launcher)

PRODUCT_IS_ATV := true
$(call inherit-product, device/google/atv/products/atv_base.mk)

# UI sound effects (focus/keypress ticks), as AOSP TV reference products do
$(call inherit-product-if-exists, frameworks/base/data/sounds/AudioTv.mk)

# Official MindTheGapps Android TV (Android 17 cinnamonbun, 32-bit ARM), full variant:
# GMS_VARIANT is left unset (not "minimal"), so arm-vendor.mk installs TVLauncher + TVRecommendations.
# SetupWraithPrebuilt replaces TvProvision; FranklinRemoteSetup hands off cleanly to SetupWraithPrebuilt.
PRODUCT_GMS_CLIENTID_BASE := android-google
$(call inherit-product, vendor/gapps_tv/arm/arm-vendor.mk)

# HOME launcher (branch gapps): Google TVLauncher from MindTheGapps (above). No other HOME app is
# installed (TVLauncher does not override TvSampleLeanbackLauncher, so that is deliberately not added),
# so there is no launcher chooser. (FranklinKeyboard replaces legacy LeanbackIME.)

$(call inherit-product, device/jio/franklin/device.mk)

PRODUCT_NAME := aosp_franklin
PRODUCT_DEVICE := franklin
PRODUCT_BRAND := Jio
PRODUCT_MODEL := JHSD200
PRODUCT_MANUFACTURER := Jio
