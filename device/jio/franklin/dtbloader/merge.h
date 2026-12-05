#ifndef FRANKLIN_DTBLOADER_MERGE_H
#define FRANKLIN_DTBLOADER_MERGE_H
/* Build the boot DTB: start from the 5.15 DTB (ours) and take from U-Boot's runtime FDT (rt) exactly
 * the values Jio U-Boot sets at boot (measured: TWRP /sys/firmware/fdt vs stored _aml_dtb, 2026-12-04):
 *   /memreserve/ entries          (U-Boot FDT block, initramfs)
 *   /chosen: bootargs, linux,initrd-start, linux,initrd-end (+ kaslr-seed, rng-seed if U-Boot sets them)
 *   memory node: reg, linux,usable-memory
 *   /secmon: reserve_mem_size
 *   /reserved-memory/linux,secmon: size, alignment, alloc-ranges   (U-Boot sizes the TEE region)
 *   compatible "ramoops": reg                                       (U-Boot relocates it)
 * Returns 0 and the packed DTB in out, or a negative libfdt/merge error. */
int frdtb_merge(void *out, int out_size, const void *rt, const void *ours);
#endif
