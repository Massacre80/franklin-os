"""Execute the packed franklin kernel (loader path) in Unicorn exactly as U-Boot enters it.
Usage: emu_loader.py packed.gz orig_Image.gz runtime.dtb expected_merged.dtb"""
import struct, sys, zlib
from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM, UC_HOOK_CODE, UC_HOOK_MEM_WRITE, UC_HOOK_MEM_READ, UcError
from unicorn.arm64_const import UC_ARM64_REG_X0, UC_ARM64_REG_X1, UC_ARM64_REG_X2, UC_ARM64_REG_X3, UC_ARM64_REG_PC, UC_ARM64_REG_SP

KBASE, FDT = 0x1080000, 0x1ffe7000
gz = lambda p: zlib.decompressobj(31).decompress(open(p, "rb").read())
payload, image = gz(sys.argv[1]), gz(sys.argv[2])
rt, expect = open(sys.argv[3], "rb").read(), open(sys.argv[4], "rb").read()
rt_total = struct.unpack(">I", rt[4:8])[0]

mu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
mu.mem_map(0x1000000, 0x2100000)          # 0x1000000..0x3100000: kernel area + loader run-time memory
mu.mem_map(0x1ffe0000, 0x20000)           # U-Boot FDT block
mu.mem_write(KBASE, payload)
mu.mem_write(FDT, rt)

ldr_off = struct.unpack_from("<Q", payload, struct.unpack_from("<I", payload, 0)[0] * 0 + ((struct.unpack_from("<I", payload, 0)[0] & 0x3ffffff) << 2) + 16)[0]
ldr_start = KBASE + ldr_off
allowed = [(ldr_start, 0x3080000), (FDT, FDT + rt_total), (KBASE, KBASE + 4)]
bad_writes, unaligned, entries, steps = [], [], [0], [0]

def on_write(uc, access, addr, size, value, ud):
    if not any(a <= addr and addr + size <= b for a, b in allowed):
        bad_writes.append((hex(addr), size))
    if size > 1 and addr % size:
        unaligned.append(("W", hex(addr), size))
def on_read(uc, access, addr, size, value, ud):
    if size > 1 and addr % size:
        unaligned.append(("R", hex(addr), size))
def on_code(uc, addr, size, ud):
    steps[0] += 1
    if addr == KBASE:
        entries[0] += 1
        if entries[0] == 2:
            uc.emu_stop()

mu.hook_add(UC_HOOK_MEM_WRITE, on_write)
mu.hook_add(UC_HOOK_MEM_READ, on_read)
mu.hook_add(UC_HOOK_CODE, on_code)
mu.reg_write(UC_ARM64_REG_X0, FDT)
mu.reg_write(UC_ARM64_REG_SP, 0xdead0000)   # unmapped: proves the loader never uses U-Boot's stack
try:
    mu.emu_start(KBASE, 0, count=200_000_000)
except UcError as e:
    print("EMULATION FAULT:", e, "pc", hex(mu.reg_read(UC_ARM64_REG_PC))); sys.exit(1)

x = [mu.reg_read(r) for r in (UC_ARM64_REG_X0, UC_ARM64_REG_X1, UC_ARM64_REG_X2, UC_ARM64_REG_X3)]
out = bytes(mu.mem_read(x[0], len(expect)))
kimg = bytes(mu.mem_read(KBASE, len(image)))
res = {
    "returned to kernel entry": entries[0] == 2,
    "x0 = U-Boot FDT address": x[0] == FDT,
    "x1..x3 = 0": x[1:] == [0, 0, 0],
    "merged DTB == host result": out == expect,
    "kernel Image in memory == original": kimg == image,
    "writes only to allowed ranges": not bad_writes,
    "all accesses naturally aligned": not unaligned,
}
print("instructions executed:", steps[0])
for k, v in res.items():
    print(("PASS " if v else "FAIL ") + k)
if bad_writes: print("  bad writes:", bad_writes[:5])
if unaligned: print("  unaligned:", unaligned[:5])
sys.exit(0 if all(res.values()) else 1)
