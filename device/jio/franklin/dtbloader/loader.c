#include <libfdt.h>
#include "merge.h"

#define SCRATCH_SIZE (512 * 1024)
static char scratch[SCRATCH_SIZE] __attribute__((aligned(16), section(".noinit")));

struct ldr_hdr {
	char magic[8];
	uint64_t loader_off, code0, dtb_off, dtb_size, reserved;
};

static void dcache_clean_inval(unsigned long a, unsigned long len)
{
	unsigned long end = a + len;

	for (a &= ~63UL; a < end; a += 64)
		__asm__ volatile("dc civac, %0" : : "r"(a) : "memory");
	__asm__ volatile("dsb sy" : : : "memory");
}

/* returns the FDT the kernel gets: the merged 5.15 DTB, or U-Boot's own if anything is off */
void *loader_main(void *rt, unsigned long base, const struct ldr_hdr *h)
{
	const void *ours = (const void *)(base + h->dtb_off);
	int r, sz;

	if (fdt_check_header(rt) || fdt_check_header(ours))
		return rt;
	r = frdtb_merge(scratch, SCRATCH_SIZE, rt, ours);
	if (r)
		return rt;
	sz = fdt_totalsize(scratch);
	/* write in place of U-Boot's FDT: that block is already reserved (/memreserve/) and mapped
	 * by nobody else; only if ours is not larger */
	if (sz > (int)fdt_totalsize(rt))
		return rt;
	memmove(rt, scratch, sz);
	dcache_clean_inval((unsigned long)rt, sz);
	return rt;
}
