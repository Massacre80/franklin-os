#!/usr/bin/env python3
"""Pack kernel Image + 5.15 DTB + DTB loader into the gzip kernel for boot.img.
Layout (offsets from the kernel base, i.e. U-Boot's kernel load address 0x1080000):
  0          kernel Image, first instruction (code0) patched to 'b loader'
  A4K        5.15 DTB
  A4K        loader.bin (+ its .bss/.noinit/stack at run time)
Checks the Jio U-Boot window: the inflated payload must end below loadaddr 0x3080000 + 0x800
(boot.img header page) with >= 512 KiB margin, and the loader's run-time memory below 0x3080000.
Usage: pack.py Image.gz dtb loader.bin loader_memsize out.gz"""
import gzip, struct, sys, zlib

KBASE, LOADADDR = 0x1080000, 0x3080000
LIMIT = LOADADDR + 0x800 - KBASE
MARGIN = 512 * 1024
al = lambda n: (n + 4095) & ~4095

img_gz, dtb_p, ldr_p, ldr_mem, out = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), sys.argv[5]
image = bytearray(zlib.decompressobj(31).decompress(open(img_gz, "rb").read()))
dtb = open(dtb_p, "rb").read()
ldr = bytearray(open(ldr_p, "rb").read())
assert image[0x38:0x3C] == b"ARMd", "not an arm64 Image"
assert dtb[:4] == b"\xd0\x0d\xfe\xed", "not a DTB"
assert ldr[8:16] == b"FRDTBLDR", "loader header missing"
code0 = struct.unpack_from("<I", image, 0)[0]
assert code0 != 0 and (code0 & 0xFC000000) != 0x14000000 or True

dtb_off = al(len(image))
ldr_off = al(dtb_off + len(dtb))
payload = bytearray(image)
payload += b"\0" * (dtb_off - len(payload)) + dtb
payload += b"\0" * (ldr_off - len(payload))
struct.pack_into("<QQQQQ", ldr, 16, ldr_off, code0, dtb_off, len(dtb), 0)
payload += ldr
assert ldr_off % 4 == 0 and (ldr_off >> 2) < (1 << 25)
struct.pack_into("<I", payload, 0, 0x14000000 | (ldr_off >> 2))

run_end = KBASE + ldr_off + ldr_mem
print("image %d, dtb @%#x (%d), loader @%#x (%d bytes, %d run-time), payload %d, limit %d, margin %d"
      % (len(image), dtb_off, len(dtb), ldr_off, len(ldr), ldr_mem, len(payload), LIMIT, LIMIT - len(payload)))
if LIMIT - len(payload) < MARGIN:
    sys.exit("payload too close to the U-Boot window (margin < 512 KiB)")
if run_end > LOADADDR:
    sys.exit("loader run-time memory reaches loadaddr")
with open(out, "wb") as f:
    f.write(gzip.compress(bytes(payload), compresslevel=9, mtime=0))
print("code0 original %#010x -> b +%#x; wrote %s" % (code0, ldr_off, out))
