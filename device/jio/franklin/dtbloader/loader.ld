ENTRY(_start)
SECTIONS
{
	. = 0;
	.text : { KEEP(*(.text.start)) *(.text*) }
	.rodata : { *(.rodata*) *(.srodata*) }
	.data : { *(.data*) }
	. = ALIGN(16);
	.bss (NOLOAD) : { __bss_start = .; *(.bss*) *(COMMON) . = ALIGN(16); __bss_end = .; }
	.noinit (NOLOAD) : { *(.noinit*) }
	. = ALIGN(16);
	__end = .;
	/DISCARD/ : { *(.comment) *(.note*) *(.eh_frame*) *(.ARM.*) *(.dynamic) *(.dynsym) *(.dynstr) *(.hash) *(.gnu.hash) *(.interp) }
}
