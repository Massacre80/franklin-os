#include <libfdt.h>
#include "merge.h"

#define E_BADRT   (-1001)
#define E_BADOURS (-1002)

/* copy property name from rt node to ours node; absent in rt -> leave ours unchanged */
static int copy_prop(void *d, int dn, const void *s, int sn, const char *name)
{
	int len;
	const void *v = fdt_getprop(s, sn, name, &len);

	if (!v)
		return 0;
	return fdt_setprop(d, dn, name, v, len);
}

static int node_or_create(void *d, const char *parent, const char *name)
{
	int p = fdt_path_offset(d, parent);
	int n;

	if (p < 0)
		return p;
	n = fdt_subnode_offset(d, p, name);
	if (n == -FDT_ERR_NOTFOUND)
		n = fdt_add_subnode(d, p, name);
	return n;
}

int frdtb_merge(void *out, int out_size, const void *rt, const void *ours)
{
	int i, n, r, sn, dn;
	uint64_t a, s;

	if (fdt_check_header(rt))
		return E_BADRT;
	if (fdt_check_header(ours))
		return E_BADOURS;
	r = fdt_open_into(ours, out, out_size);
	if (r)
		return r;

	/* /memreserve/ */
	n = fdt_num_mem_rsv(rt);
	for (i = 0; i < n; i++) {
		r = fdt_get_mem_rsv(rt, i, &a, &s);
		if (r)
			return r;
		r = fdt_add_mem_rsv(out, a, s);
		if (r)
			return r;
	}

	/* /chosen */
	sn = fdt_path_offset(rt, "/chosen");
	if (sn < 0)
		return sn;		/* no bootargs/initrd from U-Boot: refuse */
	dn = node_or_create(out, "/", "chosen");
	if (dn < 0)
		return dn;
	/* no pointer table: the loader runs away from its link address, so no absolute pointers */
#define CHOSEN(name) do { \
		r = copy_prop(out, fdt_path_offset(out, "/chosen"), rt, sn, name); \
		if (r) \
			return r; \
	} while (0)
	CHOSEN("bootargs");
	CHOSEN("linux,initrd-start");
	CHOSEN("linux,initrd-end");
	CHOSEN("kaslr-seed");
	CHOSEN("rng-seed");
#undef CHOSEN

	/* memory node */
	sn = fdt_node_offset_by_prop_value(rt, -1, "device_type", "memory", sizeof("memory"));
	dn = fdt_node_offset_by_prop_value(out, -1, "device_type", "memory", sizeof("memory"));
	if (sn < 0 || dn < 0)
		return sn < 0 ? sn : dn;
	if ((r = copy_prop(out, dn, rt, sn, "reg")))
		return r;
	dn = fdt_node_offset_by_prop_value(out, -1, "device_type", "memory", sizeof("memory"));
	if ((r = copy_prop(out, dn, rt, sn, "linux,usable-memory")))
		return r;

	/* /secmon reserve_mem_size */
	sn = fdt_path_offset(rt, "/secmon");
	dn = fdt_path_offset(out, "/secmon");
	if (sn >= 0 && dn >= 0 && (r = copy_prop(out, dn, rt, sn, "reserve_mem_size")))
		return r;

	/* TEE / secure monitor reservation, sized by U-Boot: mandatory */
	sn = fdt_path_offset(rt, "/reserved-memory/linux,secmon");
	if (sn < 0)
		return sn;
	dn = fdt_path_offset(out, "/reserved-memory/linux,secmon");
	if (dn < 0)
		return dn;
	if ((r = copy_prop(out, dn, rt, sn, "size")))
		return r;
	dn = fdt_path_offset(out, "/reserved-memory/linux,secmon");
	if ((r = copy_prop(out, dn, rt, sn, "alignment")))
		return r;
	dn = fdt_path_offset(out, "/reserved-memory/linux,secmon");
	if ((r = copy_prop(out, dn, rt, sn, "alloc-ranges")))
		return r;

	/* ramoops location */
	sn = fdt_node_offset_by_compatible(rt, -1, "ramoops");
	dn = fdt_node_offset_by_compatible(out, -1, "ramoops");
	if (sn >= 0 && dn >= 0 && (r = copy_prop(out, dn, rt, sn, "reg")))
		return r;

	return fdt_pack(out);
}
