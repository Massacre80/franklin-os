#!/bin/bash
# Build the franklin DTB loader (bare-metal AArch64, PC-relative, no libc) and pack it with a kernel
# Image and the 5.15 DTB into the gzip kernel that goes into boot.img.
# Usage: build.sh <Image.gz in> <dtb> <Image.gz out>
set -e
HERE=$(cd $(dirname $0) && pwd); T=$(cd $HERE/../../../.. && pwd)
CL=$(ls -d $T/prebuilts/clang/host/linux-x86/clang-r* | sort | tail -1)/bin
O=$T/out/franklin_dtbloader; mkdir -p $O
LIBFDT=$T/external/dtc/libfdt
CFLAGS="--target=aarch64-none-elf -march=armv8-a -mstrict-align -mgeneral-regs-only -mcmodel=tiny -fno-pic -fno-pie
 -ffreestanding -fno-builtin -nostdlibinc -fno-stack-protector -fno-jump-tables -fno-asynchronous-unwind-tables
 -fno-unwind-tables -Os -ffunction-sections -fdata-sections -I$HERE/include -I$LIBFDT"
OBJS=""
for s in $HERE/start.S $HERE/loader.c $HERE/merge.c $HERE/libc.c $LIBFDT/fdt.c $LIBFDT/fdt_ro.c $LIBFDT/fdt_rw.c $LIBFDT/fdt_wip.c; do
  o=$O/$(basename $s).o
  W="-Wall -Werror"; case $s in $LIBFDT/*) W="-w";; esac
  $CL/clang $CFLAGS $W -c $s -o $o; OBJS="$OBJS $o"
done
$CL/ld.lld -T $HERE/loader.ld --gc-sections -static -nostdlib -o $O/loader.elf $OBJS
# position independence: no absolute relocations may exist in the inputs
if $CL/llvm-readelf -r $OBJS | grep -E "R_AARCH64_(ABS64|ABS32|ABS16|MOVW_UABS)" ; then echo "absolute relocation found"; exit 1; fi
$CL/llvm-objcopy -O binary $O/loader.elf $O/loader.bin
END=$($CL/llvm-nm $O/loader.elf | awk '$3=="__end"{print $1}')
python3 -I $HERE/pack.py "$1" "$2" $O/loader.bin $((16#$END)) "$3"
