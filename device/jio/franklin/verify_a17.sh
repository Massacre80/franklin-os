#!/bin/bash
# Post-build verification for AOSP 17 franklin. Read-only; prints PASS/FAIL lines.
T=~/aosp17
O=$T/out/target/product/franklin
K=$T/device/jio/franklin/prebuilt/kernel
H=$T/out/host/linux-x86/bin
P=$(ls -d $T/prebuilts/clang/host/linux-x86/clang-r* | tail -1)/bin
fail=0
ok(){ echo "PASS $*"; }
bad(){ echo "FAIL $*"; fail=$((fail+1)); }

echo "== images present"
ls -la $O/*.img
for f in boot.img super.img system.img vendor.img product.img system_ext.img odm.img vendor_dlkm.img system_dlkm.img; do
  [ -s $O/$f ] && ok "$f exists" || bad "$f missing"
done
for f in vbmeta.img vbmeta_system.img vbmeta_vendor.img dtbo.img recovery.img bootloader.img vendor_boot.img init_boot.img; do
  [ -e $O/$f ] && bad "$f WAS PRODUCED (must not exist / never package)" || ok "no $f"
done

echo "== boot.img header (must equal working 18.1 layout)"
python3 - "$O/boot.img" "$K" <<'EOF'
import struct, sys, hashlib, gzip, os
f, K = sys.argv[1], sys.argv[2]
d = open(f, 'rb').read()
NF = [0]
def ok(c, m):
    print(('PASS ' if c else 'FAIL ') + m)
    NF[0] += 0 if c else 1
ok(d[:8] == b'ANDROID!', 'magic')
ks, ka, rs, ra, ss, sa, ta, ps, hv, osv = struct.unpack_from('<10I', d, 8)
rec_sz, rec_off, hdr_sz = struct.unpack_from('<IQI', d, 1632)
dtb_sz, dtb_addr = struct.unpack_from('<IQ', d, 1648)
print(' kernel %#x@%#x ramdisk %#x@%#x second %#x@%#x tags %#x page %d hv %d dtb %#x@%#x' % (ks, ka, rs, ra, ss, sa, ta, ps, hv, dtb_sz, dtb_addr))
print(' cmdline:', d[64:576].rstrip(b'\0').decode())
ok(hv == 2 and ps == 2048, 'header v2, page 2048')
ok((ka, ra, sa, ta, dtb_addr) == (0x1080000, 0xfff88000, 0xffe88000, 0xfef88100, 0x1f00000), 'load addresses == 18.1 boot.img (dtb addr == stock)')
ok(len(d) <= 16777216, 'size %d <= 16 MiB boot partition' % len(d))
pg = lambda n: (n + ps - 1) // ps * ps
off = ps
kern = d[off:off + ks]; off += pg(ks)
rd = d[off:off + rs]; off += pg(rs)
sec = d[off:off + ss]; off += pg(ss)
off += pg(rec_sz)
dtb = d[off:off + dtb_sz]
img = open(os.path.join(K, 'Image-dtbloader.gz'), 'rb').read()
fdt = open(os.path.join(K, 'dtb', 'g12a_s905x2_u212_franklin.dtb'), 'rb').read()
ok(kern == img, 'kernel == prebuilt Image-dtbloader.gz (sha %s)' % hashlib.sha256(kern).hexdigest()[:12])
ok(dtb == fdt, 'v2 dtb == franklin dtb (%d B)' % len(dtb))
ok(sec == fdt, 'second == franklin dtb (stock layout)')
ok(b'androidboot.selinux=permissive' not in d[64:576] + d[1088:1088 + 1024], 'cmdline selinux enforcing (no permissive)')
open('/tmp/a17_ramdisk.img', 'wb').write(rd)
sys.exit(min(NF[0], 100))
EOF
fail=$((fail+$?))
mkdir -p /tmp/a17_rd && rm -rf /tmp/a17_rd/* && (cd /tmp/a17_rd && (xz -dc /tmp/a17_ramdisk.img 2>/dev/null || lz4 -dc /tmp/a17_ramdisk.img 2>/dev/null || gzip -dc /tmp/a17_ramdisk.img) | cpio -idm --quiet 2>/dev/null)
[ -f /tmp/a17_rd/first_stage_ramdisk/fstab.amlogic ] && ok "ramdisk first_stage_ramdisk/fstab.amlogic" || bad "first-stage fstab missing in ramdisk"
[ -x /tmp/a17_rd/init ] && ok "ramdisk /init" || bad "ramdisk /init missing"
echo " ramdisk modules: $(ls /tmp/a17_rd/lib/modules 2>/dev/null | tr '\n' ' ')"
for m in $(cat $T/device/jio/franklin/ramdisk.modules.load); do [ -f /tmp/a17_rd/lib/modules/$m ] || bad "ramdisk module $m missing"; done
grep -E "param|odm_ext|tee|avb|formattable" /tmp/a17_rd/first_stage_ramdisk/fstab.amlogic

echo "== super layout"
$H/lpdump $O/super.img 2>/dev/null | grep -E "Name|Size|Maximum size|Group" | head -40 || bad "lpdump failed"
SZ=$(stat -c %s $O/super.img); echo " super.img bytes: $SZ"
[ $SZ -le 1837105152 ] && ok "super.img <= super partition" || bad "super.img too large"

echo "== vendor/system content checks"
for f in vendor/lib/egl/libGLES_mali.so vendor/lib/av-types-aidl-cpp.so vendor/lib/libaudioclient_aidl_conversion.so \
         vendor/lib/libamlaudiohal@7.0.so vendor/lib/hw/audio.primary.amlogic.so vendor/lib/firmware/video/video_ucode.bin \
         vendor/etc/init/hw/init.amlogic.target.rc vendor/etc/init/hw/init.amlogic.wifi_buildin.rc vendor/etc/fstab.amlogic \
         vendor/usr/keylayout/Vendor_1d5a_Product_c081.kl vendor/usr/keylayout/Vendor_0001_Product_0001.kl vendor/etc/task_profiles.json \
         vendor/lib/hw/hwcomposer.amlogic.so \
  vendor/bin/hw/android.hardware.power-service.lineage-libperfmgr \
  vendor/etc/powerhint.json vendor/lib/libui_shim.so vendor/lib/libbluetooth_audio_session_aidl_shim.so; do
  [ -e $O/$f ] && ok "$f" || bad "$f missing"
done
for f in vendor/bin/tee_key_inject vendor/bin/hw/android.hardware.security.keymint-service.amlogic; do
  [ -e $O/$f ] && bad "$f present (TEE userland must be excluded)" || ok "no $f"
done
grep -rl "mnt/vendor/factory\|firmware.le" $O/vendor/etc/init/ 2>/dev/null && bad "init writes factory/param" || ok "no factory/param writers in vendor init"
! grep -q "dos_tee_enabled=0" $O/vendor/etc/init/hw/init.amlogic.media.rc && grep -q "insmod /vendor/lib/modules/firmware.ko" $O/vendor/etc/init/hw/init.amlogic.media.rc && ok "firmware.ko TEE load (OP-TEE 2.4)" || bad "firmware.ko still using dos_tee_enabled=0"
echo " vendor_dlkm modules: $(ls $O/vendor_dlkm/lib/modules/*.ko 2>/dev/null | wc -l)  system_dlkm: $(ls $O/system_dlkm/lib/modules/*/*.ko $O/system_dlkm/lib/modules/*.ko 2>/dev/null | wc -l)"
[ -f $O/vendor_dlkm/lib/modules/8822cs.ko ] && ok "8822cs.ko in vendor_dlkm" || bad "8822cs.ko missing"
[ -f $O/vendor_dlkm/lib/modules/mali_kbase.ko ] && ok "mali_kbase.ko in vendor_dlkm" || bad "mali_kbase.ko missing"

[ -L $O/vendor/lib/hw/vulkan.amlogic.so ] && ok "vulkan symlink -> $(readlink $O/vendor/lib/hw/vulkan.amlogic.so)" || bad "vulkan symlink missing"
echo "== audio shim ABI: every blob import from the two shims must be exported by them"
B=$O/vendor/lib/libamlaudiohal@7.0.so
EXP=$( ( $P/llvm-nm -D --defined-only $O/vendor/lib/av-types-aidl-cpp.so; $P/llvm-nm -D --defined-only $O/vendor/lib/libaudioclient_aidl_conversion.so ) | awk '{print $NF}' | sort -u)
for s in _ZTVN7android5media16MicrophoneInfoFwE $($P/llvm-nm -D --undefined-only $B | awk '{print $NF}' | grep "legacy2aidl_audio_microphone_characteristic_t_MicrophoneInfoFw"); do
  echo "$EXP" | grep -qx "$s" && ok "shim exports $s" || bad "shim lacks $s"
done

echo "== HW video decoder: A16 libchrome for the codec2 blob"
DEC=$O/vendor/lib/libcodec2_aml_video_decoder.so
CHR=$O/vendor/lib/libchra16.so
[ -f $CHR ] && ok "vendor/lib/libchra16.so" || bad "libchra16.so missing"
$P/llvm-readelf -d $DEC | grep -q "\[libchra16.so\]" && ok "decoder NEEDED libchra16.so" || bad "decoder NEEDED not renamed"
$P/llvm-readelf -d $DEC | grep -q "\[libchrome.so\]" && bad "decoder still NEEDs libchrome.so" || ok "decoder has no libchrome.so NEEDED"
CEXP=$($P/llvm-nm -D --defined-only $CHR 2>/dev/null | awk '{print $NF}' | sort -u)
miss=0; for s in $($P/llvm-nm -D --undefined-only $DEC | awk '{print $NF}' | grep "4base"); do echo "$CEXP" | grep -qx "$s" || { echo "   missing $s"; miss=$((miss+1)); }; done
[ $miss -eq 0 ] && ok "all decoder base:: imports exported by libchra16.so" || bad "$miss base:: imports unresolved"
grep -c "tunneled-playback" $O/vendor/etc/media_codecs_amlogic_video.xml | xargs -I{} echo " tunneled-playback entries: {}"

echo "== A17-native fixes"
[ -x $O/vendor/bin/franklin_led_feedback ] && ok "franklin_led_feedback" || bad "franklin_led_feedback missing"
grep -q "franklin_led_feedback" $O/vendor/etc/init/franklin_led_feedback.rc 2>/dev/null && ok "led daemon rc" || bad "led daemon rc missing"
grep -q "debug.tracing.screen_state=1" $O/vendor/etc/init/hw/init.amlogic.target.rc && ok "LED sleep/awake triggers" || bad "LED triggers missing"
RRO=$O/vendor/overlay/FrameworksResOverlayFranklin.apk
if [ -f $RRO ]; then RD=$($H/aapt2 dump resources $RRO 2>/dev/null)
  echo "$RD" | grep -A1 "config_cecVolumeControlModeDisabled_default" | grep -q true && echo "$RD" | grep -A1 "config_cecVolumeControlModeEnabled_default" | grep -q false \
    && ok "RRO: CEC volume control default disabled" || bad "RRO values wrong"
else bad "RRO missing"; fi
[ -f $O/product/media/audio/ui/Effect_Tick.ogg ] && ok "UI sounds (AudioTv.mk)" || bad "UI sounds missing"
grep -q "^ro.hdmi.cec_device_types=playback_device" $O/vendor/build.prop && ok "ro.hdmi.cec_device_types" || bad "cec_device_types missing"
grep -q "franklin_led_feedback_exec" $O/vendor/etc/selinux/vendor_file_contexts && ok "led daemon sepolicy label" || bad "led daemon label missing"

echo "== nothing in the image can rewrite recovery (TWRP)"
for f in vendor/bin/applypatch vendor/bin/install-recovery.sh vendor/etc/init/vendor_flash_recovery.rc vendor/recovery-from-boot.p system/bin/install-recovery.sh; do
  [ -e $O/$f ] && bad "$f present (recovery writer)" || ok "no $f"
done
echo "== every vendor/odm ELF NEEDED resolves (vendor namespace paths + LLNDK)"
NA=$(python3 -I ~/aosp17_work/audit_needed.py $O $P/llvm-readelf)
echo "$NA" | sed -n '1,12p' | sed 's/^/ /'
echo "$NA" | grep -q "^unresolved NEEDED libraries: 0$" && ok "all NEEDED libraries resolve" || bad "unresolved NEEDED libraries (see above)"
echo "== vendor init: services/insmods referencing files not in the image (informational)"
python3 -I ~/aosp17_work/audit_rc.py $O | sed 's/^/ /'
echo "== kernel fits Jio U-Boot bootm window"
# U-Boot reads boot.img to loadaddr 0x3080000 (env) and inflates the kernel to 0x1080000:
# the uncompressed Image must end below 0x3080800 (header page) or bootm resets (logo loop).
KSZ=$(python3 -I -c "import struct,zlib,sys;d=open(sys.argv[1],'rb').read();ks,ka=struct.unpack_from('<2I',d,8);ps=struct.unpack_from('<I',d,36)[0];k=d[ps:ps+ks];print(len(zlib.decompressobj(31).decompress(k)),hex(ka))" $O/boot.img)
KU=${KSZ% *}; KA=${KSZ#* }; LIM=$((0x3080800-0x1080000)); MARGIN=$((LIM-KU))
[ "$KA" = "0x1080000" ] && ok "kernel load address $KA" || bad "kernel load address $KA (expected 0x1080000)"
[ $MARGIN -ge 524288 ] && ok "uncompressed kernel $KU bytes, $MARGIN bytes below U-Boot limit $LIM" || bad "uncompressed kernel $KU bytes: margin $MARGIN < 512 KiB (limit $LIM) - box will logo-loop"
echo "== DTB loader in the boot kernel (Jio U-Boot passes the stock 4.9 DTB; the loader swaps in ours)"
KP=$T/device/jio/franklin/prebuilt/kernel; DL=$T/device/jio/franklin/dtbloader
python3 -I - $O/boot.img $KP/Image.gz $KP/dtb/g12a_s905x2_u212_franklin.dtb <<'PY' && ok "boot kernel = Image + 5.15 DTB + loader (branch, header, DTB, Image bytes)" || bad "boot kernel / DTB loader layout"
import struct, sys, zlib
b = open(sys.argv[1], "rb").read(); ks = struct.unpack_from("<I", b, 8)[0]; ps = struct.unpack_from("<I", b, 36)[0]
p = zlib.decompressobj(31).decompress(b[ps:ps + ks]); img = zlib.decompressobj(31).decompress(open(sys.argv[2], "rb").read())
dtb = open(sys.argv[3], "rb").read(); w = struct.unpack_from("<I", p, 0)[0]
assert w >> 26 == 0x05, "code0 is not a branch"; lo = (w & 0x3ffffff) << 2
assert p[lo + 8:lo + 16] == b"FRDTBLDR", "loader magic"
off, code0, doff, dsz = struct.unpack_from("<QQQQ", p, lo + 16)
assert off == lo and code0 == struct.unpack_from("<I", img, 0)[0], "loader header"
assert p[doff:doff + dsz] == dtb, "embedded DTB != prebuilt DTB"
assert p[4:len(img)] == img[4:], "kernel Image bytes differ"
PY
L=$T/external/dtc/libfdt; DT=/tmp/a17_dtbl; mkdir -p $DT
if gcc -O1 -w -I$L -I$DL $DL/test/test_host.c $DL/merge.c $L/fdt.c $L/fdt_ro.c $L/fdt_rw.c $L/fdt_wip.c $L/fdt_strerror.c -o $DT/t 2>/dev/null \
   && $DT/t $DL/test/uboot_runtime_franklin.dtb $KP/dtb/g12a_s905x2_u212_franklin.dtb $DT/merged.dtb | grep -q "fits in place"; then
  ok "merge.c on the real U-Boot runtime FDT: fits in place"
else bad "merge.c host test"; fi
EMU=$HOME/aosp17_work/venv/bin/python
KG=$DT/bootkernel.gz; python3 -I -c "import struct,sys;b=open(sys.argv[1],'rb').read();ks=struct.unpack_from('<I',b,8)[0];ps=struct.unpack_from('<I',b,36)[0];open(sys.argv[2],'wb').write(b[ps:ps+ks])" $O/boot.img $KG
if [ -x $EMU ] && $EMU $DL/test/emu_loader.py $KG $KP/Image.gz $DL/test/uboot_runtime_franklin.dtb $DT/merged.dtb > $DT/emu.log 2>&1; then
  ok "boot kernel executed in Unicorn as U-Boot enters it: $(grep -c ^PASS $DT/emu.log)/7 checks"
else bad "loader emulation (see $DT/emu.log)"; cat $DT/emu.log 2>/dev/null | tail -9; fi
echo "== AOSP TV apps & Stage 4 MindTheGapps ATV Minimal (zero Google ads/launcher)"
for a in LeanbackIME TvSampleLeanbackLauncher; do
  [ -n "$(find $O/system $O/system_ext $O/product -name "$a.apk" 2>/dev/null | head -1)" ] && ok "$a" || bad "$a missing"
done
[ ! -e "$O/system_ext/priv-app/TvProvision/TvProvision.apk" ] && ok "no TvProvision (SetupWraith owns provisioning)" || bad "TvProvision still present alongside SetupWraith!"
[ ! -e "$O/product/priv-app/TVLauncher/TVLauncher.apk" ] && ok "no TVLauncher (zero Google TV launcher bloat)" || bad "TVLauncher bloat present!"
[ ! -e "$O/product/priv-app/TVRecommendations/TVRecommendations.apk" ] && ok "no TVRecommendations (zero Google TV ads)" || bad "TVRecommendations ad bloat present!"
[ ! -e "$O/product/app/Phonesky" ] && [ ! -e "$O/product/priv-app/Phonesky" ] && ok "no duplicate Phonesky (single Play Store: Tubesky)" || bad "duplicate Phonesky present!"
for gf in product/priv-app/Tubesky/Tubesky.apk           product/priv-app/PrebuiltGmsCorePano/PrebuiltGmsCorePano.apk           product/priv-app/SetupWraithPrebuilt/SetupWraithPrebuilt.apk           product/priv-app/AtvRemoteService/AtvRemoteService.apk           product/priv-app/AndroidMediaShell/AndroidMediaShell.apk           system_ext/priv-app/GoogleServicesFramework/GoogleServicesFramework.apk           product/overlay/ATVOverlay.apk           product/etc/permissions/privapp-permissions-google-product.xml           product/etc/permissions/privapp-permissions-atv-product.xml           system_ext/etc/permissions/privapp-permissions-google-system_ext.xml           product/etc/default-permissions/default-atv-permissions.xml           product/etc/sysconfig/google.xml           product/etc/sysconfig/google_atv.xml           product/etc/init/gapps.rc; do
  [ -f "$O/$gf" ] && ok "Stage 4 GApps: $gf" || bad "Stage 4 GApps missing: $gf"
done
echo "== verified boot / encryption"
for fs in $O/vendor/etc/fstab.amlogic /tmp/a17_rd/first_stage_ramdisk/fstab.amlogic; do
  grep -qE "avb|verify|avb_keys|hashtree" $fs && bad "verity/avb flag in $fs" || ok "no avb/verity flags: ${fs#$O/}"
done
cmp -s $O/vendor/etc/fstab.amlogic /tmp/a17_rd/first_stage_ramdisk/fstab.amlogic && ok "ramdisk fstab == vendor fstab" || bad "ramdisk and vendor fstab differ"
for i in boot system system_ext product vendor odm vendor_dlkm system_dlkm; do
  $H/avbtool info_image --image $O/$i.img >/dev/null 2>&1 && bad "$i.img has an AVB footer" || ok "$i.img: no AVB footer"
done
grep -q "fileencryption=aes-256-xts:aes-256-cts:v2" $O/vendor/etc/fstab.amlogic && ok "/data FBE v2" || bad "/data not FBE v2"
echo "== vendor VINTF manifest: zero duplicate HAL instances"
python3 -I - $O << 'PYV' && ok "vendor VINTF has zero duplicate HAL instances" || bad "duplicate VINTF HAL entries (see above)"
import glob, sys, xml.etree.ElementTree as ET
from collections import defaultdict
o = sys.argv[1]
seen = defaultdict(list)
for p in sorted(glob.glob(f"{o}/vendor/etc/vintf/manifest/*.xml")) + [f"{o}/vendor/etc/vintf/manifest.xml"]:
    tree = ET.parse(p)
    for hal in tree.findall(".//hal"):
        name, fmt = hal.findtext("name"), hal.attrib.get("format")
        for fq in hal.findall("fqname"):
            seen[(fmt, name, fq.text)].append(p.split("/")[-1])
        for iface in hal.findall("interface"):
            for inst in iface.findall("instance"):
                seen[(fmt, name, f"{iface.findtext('name')}/{inst.text}")].append(p.split("/")[-1])
dups = {k: v for k, v in seen.items() if len(v) > 1}
for k, v in dups.items():
    print("  DUP VINTF:", k, "->", v)
sys.exit(1 if dups else 0)
PYV
echo "== Stage 2: Vulkan RenderEngine & zero dead modules"
grep -q "^debug.renderengine.backend=skiavkthreaded" $O/system/build.prop && ok "Vulkan RenderEngine (skiavkthreaded)" || bad "Vulkan RenderEngine missing"
for badko in amlogic-irblaster.ko amlogic-pcie.ko amlogic-spi.ko amlogic-jtag.ko amvdec_av1.ko hid-roccat.ko wacom.ko snd-aloop.ko; do
  [ ! -f "$O/vendor_dlkm/lib/modules/$badko" ] || bad "dead module present in vendor_dlkm: $badko"
done
ok "vendor_dlkm free of dead modules"
echo "== Stage 3: OP-TEE 2.4, Widevine L1, 100-step Audio & FranklinRemoteSetup"
for f in vendor/lib/libtee_load_video_fw.so vendor/lib/liboemcrypto.so vendor/lib/libsecmem.so vendor/lib/libamavutils.so vendor/lib/teetz/526fc4fc-7ee6-4a12-96e3-83da9565bce8.ta vendor/lib/teetz/e043cde0-61d0-11e5-9c26-0002a5d5c51b.ta vendor/lib/teetz/2c1a33c0-44cc-11e5-bc3b-0002a5d5c51b.ta vendor/lib/teetz/ff2a4bea-ef6d-11e6-89cc-d4ae52a7b3b3.ta vendor/etc/init/tee-supplicant.rc vendor/etc/init/tee_preload_fw.rc; do
  [ -f "$O/$f" ] && ok "Stage 3: $f" || bad "Stage 3 missing: $f"
done
grep -q "liboemcrypto.so" $O/vendor/etc/linker.config.pb $O/vendor/etc/linker.config.json 2>/dev/null && ok "vendor linker config provides liboemcrypto.so" || bad "vendor linker config missing liboemcrypto.so"
grep -q "/dev/block/tee" $O/vendor/etc/fstab.amlogic && ! grep "/dev/block/tee" $O/vendor/etc/fstab.amlogic | grep -q "formattable" && ok "/dev/block/tee mounted without formattable" || bad "/dev/block/tee fstab missing or has formattable!"
grep -q "^ro.config.media_vol_steps=100" $O/system/build.prop && ok "100 media volume steps" || bad "ro.config.media_vol_steps=100 missing"
grep -q "^ro.config.media_vol_default=80" $O/system/build.prop && ok "default media volume 80/100" || bad "ro.config.media_vol_default=80 missing"
grep -q "<point>60,-700</point>" $O/vendor/etc/default_volume_tables.xml && ok "stock JHSD200 louder volume curve" || bad "default_volume_tables.xml not using louder stock curve"
grep -q "^ro.vendor.platform.support.dts=true" $O/vendor/build.prop && ok "ro.vendor.platform.support.dts=true" || bad "ro.vendor.platform.support.dts not true"
[ -f "$O/system_ext/priv-app/FranklinRemoteSetup/FranklinRemoteSetup.apk" ] && ok "FranklinRemoteSetup.apk" || bad "FranklinRemoteSetup.apk missing"
[ -f "$O/system_ext/etc/permissions/privapp-permissions-franklin-setup.xml" ] && ok "FranklinRemoteSetup privapp permissions" || bad "FranklinRemoteSetup privapp permissions missing"
[ -f "$O/system_ext/etc/default-permissions/default-permissions-franklin-setup.xml" ] && ok "FranklinRemoteSetup default permissions" || bad "FranklinRemoteSetup default permissions missing"
echo "== props"
grep -E "ro.product.vendor.model|ro.build.type|ro.adb.secure|ro.vendor.platform.is.tv" $O/vendor/build.prop $O/system/build.prop 2>/dev/null | head
echo "== RESULT: $fail failure(s)"
