/*
 * franklin DTB loader - entry.
 *
 * Jio U-Boot always passes the stock 4.9 device tree from reserved/_aml_dtb, never the one in
 * boot.img. pack.py appends this loader (and the 5.15 DTB) behind the kernel Image and patches the
 * Image's first instruction (code0) into a branch here. U-Boot jumps to the kernel base with
 * x0 = its FDT; we merge U-Boot's runtime values into the 5.15 DTB (merge.c), restore code0 and
 * enter the kernel exactly as U-Boot would have, with x0 = the merged DTB.
 * Runs with MMU and D-cache off (Linux arm64 boot protocol), no libc, own stack.
 */
	.section .text.start, "ax"
	.global _start
_start:
	b	real_start
	.balign 8
	.global ldr_hdr
ldr_hdr:
	.ascii	"FRDTBLDR"		/* +0  magic                                  */
hdr_loader_off:	.quad 0		/* +8  offset of _start from the kernel base  */
hdr_code0:	.quad 0		/* +16 original kernel code0 (low 32 bits)    */
hdr_dtb_off:	.quad 0		/* +24 offset of the 5.15 DTB from the base   */
hdr_dtb_size:	.quad 0		/* +32 size of the 5.15 DTB                   */
hdr_reserved:	.quad 0		/* +40                                        */

real_start:
	mov	x19, x0			/* U-Boot FDT */
	adr	x20, _start
	ldr	x21, hdr_loader_off
	sub	x21, x20, x21		/* x21 = kernel base (U-Boot entry point) */

	adr	x9, ldr_stack_top
	mov	sp, x9

	/* zero .bss (stack and scratch live in .noinit) */
	adr	x9, __bss_start
	adr	x10, __bss_end
1:	cmp	x9, x10
	b.hs	2f
	strb	wzr, [x9], #1
	b	1b
2:
	mov	x0, x19			/* U-Boot FDT       */
	mov	x1, x21			/* kernel base      */
	adr	x2, ldr_hdr		/* header           */
	bl	loader_main		/* -> FDT to pass   */
	mov	x22, x0

	/* put the kernel's first instruction back and make it visible to instruction fetch */
	ldr	x9, hdr_code0
	str	w9, [x21]
	dc	civac, x21
	dsb	sy
	ic	iallu
	dsb	sy
	isb

	mov	x0, x22
	mov	x1, xzr
	mov	x2, xzr
	mov	x3, xzr
	br	x21

	.section .noinit, "aw", %nobits
	.balign 16
	.space	0x8000
ldr_stack_top:
