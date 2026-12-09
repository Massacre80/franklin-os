#!/usr/bin/env python3
"""Prefer full-chroma 10-bit (RGB, then 4:4:4) HDMI output on HDR-capable sinks (Amlogic mode policy).

Target: vendor/amlogic/g12-common/proprietary/vendor/lib/libmeson_mode_policy.so
(32-bit ARM; jarvis URO4.260304.092 package).

The policy core picks the HDMI colour format by walking ordered candidate lists (arrays of
string pointers in .data.rel.ro) and taking the first one the sink and the mode support. On a
TV that reports HDR, the lists start with "422,12bit", so the UI went out chroma-subsampled:
soft text and colour fringes. Stock Jio A11 ran 1080p60 at 444,10bit (kernel cmdline
hdmitx=,444,10bit).

Each of the three HDR lists that begin "422,12bit","444,10bit","rgb,10bit" is reordered to
"rgb,10bit","444,10bit","422,12bit":
  * full chroma for the UI (sharp text) and >= 10-bit, which amvecm needs to treat the sink as
    HDR-capable (at 8-bit, hdmitx20 clears hdr_info: cur_hdr_support 0 and HDR10 video stays SDR);
  * RGB first because hdmitx20 only accepts RGB on VESA timings (2560x1440p60hzV, 1680x1050...):
    a YUV attribute there is forced to RGB 8-bit ("VESA only support RGB format"), losing HDR on
    a QHD monitor's native mode. RGB 10-bit is valid on CEA and VESA modes alike;
  * where 10-bit full chroma exceeds the TMDS budget (2160p), the per-mode support check rejects
    rgb,10bit and 444,10bit and the policy falls back to 422,12bit as before.

The words are R_ARM_RELATIVE relocation addends (REL, implicit addend), so swapping the stored
values keeps the relocation records valid.

Verified live (bind mount) on franklin, LG HDR QHD sink, Match content HDR mode:
  1440p60 (VESA): menus SDR rgb,10bit; HDR10 clip -> HDR10-GAMMA_ST2084 rgb,10bit; back to SDR.
  1080p60: rgb,10bit, HDR capable. 2160p30: 422,12bit (bandwidth), HDR capable.

Usage: patch_mode_policy_color.py <libmeson_mode_policy.so> [--check]
"""
import hashlib
import struct
import sys

ORIGINAL_SHA256 = "f3f8aa15bc49cbcde3b5c9d2d6d450750c964c770813626ed4b76cf5b81a2987"
PATCHED_SHA256 = "5f415a73c37392c675e12fe4640b6822b75b8083f7b67edeefd7d324e94bf1a2"
STR_422_12 = 0x2868  # "422,12bit"
STR_444_10 = 0x2878  # "444,10bit"
STR_RGB_10 = 0x1FD0  # "rgb,10bit"
LISTS = (0x824C, 0x83CC, 0x842C)  # vaddr of the leading "422,12bit","444,10bit","rgb,10bit"


def file_offset(data, vaddr):
    phoff = struct.unpack_from("<I", data, 0x1C)[0]
    phentsize, phnum = struct.unpack_from("<HH", data, 0x2A)
    for i in range(phnum):
        p_type, p_offset, p_vaddr, _, p_filesz, _ = struct.unpack_from("<IIIIII", data, phoff + i * phentsize)
        if p_type == 1 and p_vaddr <= vaddr < p_vaddr + p_filesz:
            return p_offset + vaddr - p_vaddr
    raise SystemExit(f"vaddr {vaddr:#x} not in a PT_LOAD segment")


def main():
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    path, check_only = sys.argv[1], "--check" in sys.argv
    data = bytearray(open(path, "rb").read())
    sha = hashlib.sha256(data).hexdigest()
    if sha == PATCHED_SHA256:
        print("already patched:", sha)
        return
    if check_only:
        raise SystemExit(f"not patched: {sha}")
    if sha != ORIGINAL_SHA256:
        raise SystemExit("refusing: input is not the known original libmeson_mode_policy.so")
    for vaddr in LISTS:
        off = file_offset(data, vaddr)
        if struct.unpack_from("<III", data, off) != (STR_422_12, STR_444_10, STR_RGB_10):
            raise SystemExit(f"unexpected list contents at {vaddr:#x}")
        struct.pack_into("<III", data, off, STR_RGB_10, STR_444_10, STR_422_12)
        print(f"{vaddr:#06x}  422,12bit,444,10bit,rgb,10bit -> rgb,10bit,444,10bit,422,12bit")
    sha = hashlib.sha256(data).hexdigest()
    if sha != PATCHED_SHA256:
        raise SystemExit(f"unexpected result {sha}; not written")
    open(path, "wb").write(data)
    print("patched:", sha)


if __name__ == "__main__":
    main()
