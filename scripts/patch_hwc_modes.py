#!/usr/bin/env python3
"""Let the Amlogic HWC offer every HDMI mode the kernel validated, not only its TV whitelist.

Target: vendor/amlogic/g12-common/proprietary/vendor/lib/hw/hwcomposer.amlogic.so
(32-bit ARM, Thumb-2; jarvis URO4.260304.092 package).

The kernel's meson DRM connector already lists only modes that both the sink's EDID and the
S905X2 HDMI TX support (/sys/class/drm/card0-HDMI-A-1/modes). The HWC then dropped every
mode whose name is not in a hard-coded TV whitelist, which loses all VESA timings
(kernel names them "...hzV": 2560x1440p60hzV, 1680x1050p60hzV, 1920x1200p60hzV, ...).
A 1440p monitor was therefore driven at 4K30 or 1080p and rescaled by the panel.

Three branch patches, each checked against the original bytes before writing:
  0x96390 RealModeMgr::isSupportModeForCurrentDevice -> return true
  0x96170 RealModeMgr::update(): whitelist test (cbz) -> unconditional b (keep every
          connector mode; map key is a running counter, not the whitelist index)
  0x4fcfc ModePolicy::getSupportedModes(): same inlined whitelist -> unconditional b
          (setActiveConfig looks modes up in this map, so a VESA mode can be applied)

The separate 16:9-only filter is controlled by persist.vendor.filter.non16_9 (default
true in the HWC); franklin's vendor.prop sets it false.

Usage: patch_hwc_modes.py <hwcomposer.amlogic.so> [--check]
"""
import hashlib
import struct
import sys

ORIGINAL_SHA256 = "adacdf3b4076cf9c534bda839546e70728efcea7626d466e20b1251480188021"
# (virtual address, original bytes, patched bytes, what)
PATCHES = [
    (0x96390, "70b590b0", "01207047", "isSupportModeForCurrentDevice: movs r0,#1; bx lr"),
    (0x96170, "98b1", "13e0", "RealModeMgr::update: cbz r0,0x9619a -> b 0x9619a"),
    (0x4FCFC, "78b1", "0fe0", "ModePolicy::getSupportedModes: cbz r0,0x4fd1e -> b 0x4fd1e"),
]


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
    state = []
    for vaddr, old, new, _ in PATCHES:
        off = file_offset(data, vaddr)
        cur = bytes(data[off:off + len(old) // 2])
        state.append("patched" if cur == bytes.fromhex(new) else "original" if cur == bytes.fromhex(old) else "unknown")
    if all(s == "patched" for s in state):
        print("already patched:", hashlib.sha256(data).hexdigest())
        return
    if check_only:
        raise SystemExit(f"not patched: {state}")
    if hashlib.sha256(data).hexdigest() != ORIGINAL_SHA256:
        raise SystemExit("refusing: input is not the known original hwcomposer.amlogic.so")
    for vaddr, old, new, what in PATCHES:
        off = file_offset(data, vaddr)
        data[off:off + len(new) // 2] = bytes.fromhex(new)
        print(f"{vaddr:#07x}  {old} -> {new}  {what}")
    open(path, "wb").write(data)
    print("patched:", hashlib.sha256(data).hexdigest())


if __name__ == "__main__":
    main()
