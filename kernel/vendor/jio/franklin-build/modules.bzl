# SPDX-License-Identifier: GPL-2.0
# Jio JHSD200 (franklin, S905X2 / G12A) — verified minimal hardware module list.

TARGET_MODULES = [
    # keep sorted
    "arch/arm64/crypto/sha1-ce.ko",
    "drivers/clk/clk-scmi.ko",
    "drivers/hid/hid-apple.ko",
    "drivers/hid/hid-lg-g15.ko",
    "drivers/hid/hid-logitech-dj.ko",
    "drivers/hid/hid-logitech-hidpp.ko",
    "drivers/hid/hid-logitech.ko",
    "drivers/hid/hid-microsoft.ko",
    "drivers/hid/hid-multitouch.ko",
    "drivers/hid/hid-nintendo.ko",
    "drivers/hid/hid-steam.ko",
    "drivers/i2c/i2c-dev.ko",
    "drivers/leds/leds-gpio.ko",
    "drivers/media/v4l2-core/v4l2-async.ko",
    "drivers/media/v4l2-core/v4l2-fwnode.ko",
    "drivers/net/mdio/mdio-mux.ko",
    "drivers/net/pcs/pcs_xpcs.ko",
    "drivers/regulator/gpio-regulator.ko",
    "net/mac80211/mac80211.ko",
    "net/wireless/cfg80211.ko",
]

COMMON_DRIVERS_MODULES = [
    # keep sorted
    "common_drivers/drivers/crypto/amlogic-crypto-dma.ko",
    "common_drivers/drivers/dvb/demux/amlogic-dvb-demux.ko",
    "common_drivers/drivers/host/amlogic-host.ko",
    "common_drivers/drivers/hwspinlock/amlogic-hwspinlock.ko",
    "common_drivers/drivers/iio/adc/amlogic-adc.ko",
    "common_drivers/drivers/input/amlogic-input.ko",
    "common_drivers/drivers/led/amlogic-led.ko",
    "common_drivers/drivers/memory_ext/aml_smmu.ko",
    "common_drivers/drivers/net/ethernet/stmicro/stmmac/amlogic-phy-debug.ko",
    "common_drivers/drivers/net/ethernet/stmicro/stmmac/dwmac-meson.ko",
    "common_drivers/drivers/net/ethernet/stmicro/stmmac/dwmac-meson8b.ko",
    "common_drivers/drivers/net/ethernet/stmicro/stmmac/stmmac-platform.ko",
    "common_drivers/drivers/net/ethernet/stmicro/stmmac/stmmac.ko",
    "common_drivers/drivers/net/mdio/amlogic-mdio-g12a.ko",
    "common_drivers/drivers/net/phy/amlogic-inphy.ko",
    "common_drivers/drivers/rtc/amlogic-rtc.ko",
    "common_drivers/drivers/seckey/amlogic-seckey.ko",
    "common_drivers/drivers/soc_info/amlogic-socinfo.ko",
    "common_drivers/drivers/thermal/amlogic-thermal.ko",
    "common_drivers/drivers/usb/amlogic-usb.ko",
    "common_drivers/drivers/usb/dwc_otg.ko",
    "common_drivers/drivers/wireless/amlogic-wireless.ko",
    "common_drivers/sound/soc/amlogic/amlogic-snd-soc.ko",
    "common_drivers/sound/soc/codecs/amlogic/amlogic-snd-codec-dummy.ko",
    "common_drivers/sound/soc/codecs/amlogic/amlogic-snd-codec-t9015.ko",
]

MODULES_OUT_REMOVE = [
]

SYSTEM_DLKM_MODULES = [
    "mm/zsmalloc.ko",
    "drivers/block/zram/zram.ko",
    "drivers/net/mii.ko",
    "drivers/net/usb/r8152.ko",
    "drivers/net/usb/usbnet.ko",
    "drivers/net/usb/asix.ko",
    "drivers/net/usb/ax88179_178a.ko",
    "drivers/net/usb/cdc_ether.ko",
    "drivers/net/usb/cdc_ncm.ko",
    "drivers/net/usb/r8153_ecm.ko",
    "lib/crypto/libarc4.ko",
]

GKI_MODULES_REMOVE = [
    "drivers/net/can/dev/can-dev.ko",
    "drivers/net/can/slcan.ko",
    "drivers/net/can/vcan.ko",
    "drivers/net/usb/aqc111.ko",
    "drivers/net/usb/cdc_eem.ko",
    "drivers/net/usb/rtl8150.ko",
    "drivers/usb/serial/ftdi_sio.ko",
    "drivers/usb/serial/usbserial.ko",
    "net/6lowpan/6lowpan.ko",
    "net/6lowpan/nhc_dest.ko",
    "net/6lowpan/nhc_fragment.ko",
    "net/6lowpan/nhc_hop.ko",
    "net/6lowpan/nhc_ipv6.ko",
    "net/6lowpan/nhc_mobility.ko",
    "net/6lowpan/nhc_routing.ko",
    "net/6lowpan/nhc_udp.ko",
    "net/8021q/8021q.ko",
    "net/can/can.ko",
    "net/can/can-bcm.ko",
    "net/can/can-gw.ko",
    "net/can/can-raw.ko",
    "net/ieee802154/6lowpan/ieee802154_6lowpan.ko",
    "net/nfc/nfc.ko",
    "net/rfkill/rfkill.ko",
]
