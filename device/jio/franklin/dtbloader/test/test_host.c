/* host test: run frdtb_merge() on a real U-Boot runtime FDT + our DTB, write the result */
#include <stdio.h>
#include <stdlib.h>
#include <libfdt.h>
#include "merge.h"
static void *rd(const char *p, long *n) { FILE *f = fopen(p, "rb"); fseek(f, 0, SEEK_END); *n = ftell(f); rewind(f);
	void *b = malloc(*n); if (fread(b, 1, *n, f) != (size_t)*n) exit(2); fclose(f); return b; }
int main(int c, char **v) {
	long a, b; void *rt = rd(v[1], &a), *ours = rd(v[2], &b); static char out[512 * 1024];
	int r = frdtb_merge(out, sizeof(out), rt, ours);
	if (r) { printf("merge failed %d (%s)\n", r, r > -1000 ? fdt_strerror(r) : "bad header"); return 1; }
	printf("merged totalsize %u (runtime FDT %u, ours %u) -> %s\n", fdt_totalsize(out), fdt_totalsize(rt), fdt_totalsize(ours),
	       fdt_totalsize(out) <= fdt_totalsize(rt) ? "fits in place" : "TOO BIG");
	FILE *f = fopen(v[3], "wb"); fwrite(out, 1, fdt_totalsize(out), f); fclose(f); return 0; }
