#!/usr/bin/env python3
"""franklin DTS: size the framebuffer dma-buf heap (heap-fb) for a 2560x1440 UI.

Bug: heap-fb kept Amlogic's "1080p STB androidT size 56M" (1920x1080x4x6, 4M aligned), but the
display now runs 2560x1440 (best available mode). SurfaceFlinger's three client-target buffers
(FramebufferSurface, usage 0x1b00) come from heap-fb: 3 x 14.06 MiB at 1440p, each padded to a
4 MiB-aligned 16 MiB slot. When the mode switches 1080p -> 1440p the old 1080p buffers are still
held while the new ones are allocated; on 2026-12-08 heap-fb held 2 x 1080p + 1 x 1440p (33 MiB)
and the next 1440p buffer failed ("heap-fb: Out of memory", dequeueBuffer -12) on every frame,
so the picture froze until reboot.

Fix: Amlogic's own rule for bigger UIs (t7c an400 boards): 1080p base + WxHx4x3, 4M aligned.
56 MiB + 3 x 16 MiB = 104 MiB (0x6800000). The region is "reusable" CMA, so the memory is still
used for movable pages while the heap does not need it. Pair with
ro.surface_flinger.max_graphics_{width,height}=2560x1440 (vendor.prop) so a 4K TV never asks
for 33 MiB client targets this heap cannot hold.

Usage: patch_heap_fb_1440.py <kernel-5.15 root>   (idempotent)
"""
import pathlib
import sys

OLD = """			/* 1080p STB androidT size 56M */
			size = <0x0 0x3800000>;"""
NEW = """			/* Franklin: 2560x1440 UI. 1080p base 56M + 2560x1440x4x3
			 * (3 x 16M, 4M aligned) = 104M. Room for the old 1080p client
			 * targets while 1440p ones are allocated on a mode switch.
			 */
			size = <0x0 0x6800000>;"""


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    dts = pathlib.Path(sys.argv[1]) / "vendor/amlogic/common_drivers/arch/arm64/boot/dts/amlogic/g12a_s905x2_u212_franklin.dts"
    s = dts.read_text()
    if "Franklin: 2560x1440 UI" in s:
        print("already applied")
        return
    if s.count(OLD) != 1:
        raise SystemExit("refusing: heap-fb size block not found exactly once")
    dts.write_text(s.replace(OLD, NEW))
    print("applied:", dts)


if __name__ == "__main__":
    main()
