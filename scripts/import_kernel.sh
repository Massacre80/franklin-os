#!/bin/bash
# Import a Kleaf franklin_dist into device/jio/franklin/prebuilt/kernel.
# Wipes old modules so zero orphan .ko files survive, drops non-G12A media modules,
# enforces Jio U-Boot 32 MiB uncompressed Image ceiling, and regenerates Image-dtbloader.gz + SHA256SUMS.
set -e
D=${1:-$HOME/aosp17_work/kdist_franklin}
P=$HOME/aosp17/device/jio/franklin/prebuilt/kernel
[ -f "$D/Image.gz" ] || { echo "no Image.gz in $D"; exit 1; }

# Enforce Jio U-Boot bootm ceiling: loadaddr 0x3080000 - inflate 0x1080000 = 33,556,480 B
IMG_RAW_SIZE=$(gzip -dc "$D/Image.gz" | wc -c)
echo "Uncompressed Image size: $IMG_RAW_SIZE bytes (ceiling: 33556480)"
[ "$IMG_RAW_SIZE" -le 33556480 ] || { echo "FATAL: Image exceeds U-Boot 32 MiB ceiling!"; exit 1; }

cp "$D/Image.gz" "$P/Image.gz"
cp "$D/g12a_s905x2_u212_franklin.dtb" "$P/dtb/"

# Wipe old modules cleanly so zero orphans remain
rm -f "$P/modules"/*.ko

# Non-G12A / debug-only out-of-tree media modules to exclude from vendor_dlkm
is_excluded() {
  case "$1" in
    user_fault.ko|hid-lg-g15.ko|dwmac-meson.ko|amvdec_debug_port.ko|vc8000.ko|*_fb.ko|*_fb_v4l.ko|amvdec_av1*.ko|amvdec_avs3*.ko|amvdec_h266*.ko)
      return 0 ;;
    *) return 1 ;;
  esac
}

for src in $(find "$D" -maxdepth 3 -name '*.ko' | sort); do
  base=$(basename "$src")
  if is_excluded "$base"; then
    echo "skipping non-G12A/debug module: $base"
    continue
  fi
  cp "$src" "$P/modules/$base"
done

for l in modules.load system_dlkm.modules.load; do
  [ -f "$D/$l" ] && cp "$D/$l" "$P/$l"
done

(cd "$P"; sha256sum Image.gz; cd dtb; sha256sum *.dtb; cd ../modules; sha256sum *.ko) > "$P/SHA256SUMS"
bash $HOME/aosp17/device/jio/franklin/dtbloader/build.sh "$P/Image.gz" "$P/dtb/g12a_s905x2_u212_franklin.dtb" "$P/Image-dtbloader.gz"
(cd "$P"; sha256sum Image-dtbloader.gz) >> "$P/SHA256SUMS"
echo "IMPORT_OK: Image.gz=$(stat -c %s $P/Image.gz) B, Image_raw=$IMG_RAW_SIZE B, modules=$(ls $P/modules/*.ko | wc -l)"
