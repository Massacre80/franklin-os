#!/usr/bin/env python3
"""Generate the JHSD200 franklin DTS for Amlogic 5.15 from:
   - 5.15 reference g12a_s905x2_u212.dts (same board family, same amlogic-dt-id g12a_u212_2g)
   - stock 4.9 DTB of this box (fdt1.dts) for: partition table (verbatim), unifykey list (verbatim),
     LEDs, audio mute GPIOs, keypad. Pin numbers were mapped live via /sys/kernel/debug/pinctrl.
"""
import re, sys
DTSDIR, STOCK, OUT_DTS, OUT_PART = sys.argv[1:5]

# ---------- partition dtsi: stock values, stock order ----------
st = open(STOCK).read()
m = re.search(r'\n\tpartitions \{\n(.*?)\n\t\};\n', st, re.S)
blk = m.group(1)
parts = re.findall(r'\n\t\t([a-z_]+) \{\n\t\t\tpname = "([a-z_]+)";\n\t\t\tsize = <(0x[0-9a-f]+) (0x[0-9a-f]+)>;\n\t\t\tmask = <(0x[0-9a-f]+)>;', blk)
n = int(re.search(r'parts = <(0x[0-9a-f]+)>', blk).group(1), 16)
assert n == 17 and len(parts) == 17, (n, len(parts))
order = [int(x, 16) for x in re.findall(r'part-\d+ = <(0x[0-9a-f]+)>;', blk)]
# phandle order must equal node order (verified: stock part-i phandles ascend with node order)
ph = {}
for node, pname, s1, s2, mask in parts:
    pm = re.search(r'\n\t\t' + node + r' \{\n(?:\t\t\t[^\n]*\n)*?\t\t\tphandle = <(0x[0-9a-f]+)>;', blk)
    ph[int(pm.group(1), 16)] = (node, pname, s1, s2, mask)
seq = [ph[p] for p in order]
lab = lambda nm: 'part_' + nm
o = ['// SPDX-License-Identifier: (GPL-2.0+ OR MIT)',
     '/* JHSD200 franklin: partition table copied VERBATIM from the stock 4.9 DTB of this box',
     ' * (17 parts, same order/size/mask). Must match the on-eMMC MPT. DO NOT EDIT. */',
     '', '#include "firmware_avb_Q.dtsi"', '', '/ {', '\tpartitions: partitions{', '\t\tparts = <%d>;' % n]
for i, (node, pname, s1, s2, mask) in enumerate(seq):
    o.append('\t\tpart-%d = <&%s>;' % (i, lab(node)))
o.append('')
for node, pname, s1, s2, mask in seq:
    o += ['\t\t%s:%s{' % (lab(node), node), '\t\t\tpname = "%s";' % pname,
          '\t\t\tsize = <%s %s>;' % (s1, s2), '\t\t\tmask = <%s>;' % mask, '\t\t};']
o += ['\t};', '};', '']
open(OUT_PART, 'w').write('\n'.join(o))
print('partitions:', ' '.join(p[1] for p in seq))

# ---------- board dts ----------
s = open(DTSDIR + '/g12a_s905x2_u212.dts').read()
def rep(old, new, cnt=1):
    global s
    c = s.count(old)
    assert c == cnt, (c, old[:80])
    s = s.replace(old, new)

rep('#include "partition_mbox_normal_dynamic.dtsi"', '#include "partition_mbox_franklin.dtsi"')
rep('\tamlogic-dt-id = "g12a_u212_2g";', '\tamlogic-dt-id = "g12a_u212_2g"; /* = stock aml_dt of JHSD200 */')

# LEDs: stock has only remote_led (GPIOZ_9, active-low; RED when solid) and sys_led (GPIOAO_11, active-low, green).
# Stock sys_led trigger "timer" -> endless blink on AOSP (18.1 PATCHES 13); keep it solid, franklin_led_feedback drives both.
m = re.search(r'\n\tgpioleds \{\n.*?\n\t\};\n', s, re.S)
assert m and s.count('\tgpioleds {') == 1
s = s.replace(m.group(0), '''
	gpioleds {
		compatible = "gpio-leds";
		status = "okay";

		remote_led {
			label = "remote_led";
			gpios = <&gpio GPIOZ_9 GPIO_ACTIVE_LOW>;
			default-state = "off";
			linux,default-trigger = "rc_feedback";
		};

		sys_led {
			label = "sys_led";
			gpios = <&gpio_ao GPIOAO_11 GPIO_ACTIVE_LOW>;
			default-state = "on";
		};
	};

	/* stock keypad: GPIOAO_3 "bluetooth" (code 600), GPIOE_2 = rear reset button "mic" (code 248) */
	gpio_keypad {
		compatible = "amlogic, gpio_keypad";
		status = "okay";
		scan_period = <20>;
		key_num = <2>;
		key_name = "bluetooth", "mic";
		key_code = <600 248>;
		key-gpios = <&gpio_ao GPIOAO_3 GPIO_ACTIVE_HIGH
			     &gpio_ao GPIOE_2 GPIO_ACTIVE_HIGH>;
		detect_mode = <0>; /* polling */
	};
''')

# Audio: stock avout_mute = GPIOH_5 (active-high), spk_mute = GPIOAO_2 (active-low). Reference has avout_mute on AO_2.
rep('\t\tavout_mute-gpios = <&gpio_ao GPIOAO_2 GPIO_ACTIVE_HIGH>;',
    '\t\tavout_mute-gpios = <&gpio GPIOH_5 GPIO_ACTIVE_HIGH>;\n\t\tspk_mute-gpios = <&gpio_ao GPIOAO_2 GPIO_ACTIVE_LOW>;')

# unifykey: stock list verbatim = reference keys 0..17 + key_18 "acsdata" (normal). No provision KEY_* entries.
rep('\t\tunifykey-num = <31>;', '\t\tunifykey-num = <19>;')
for i in range(19, 31):
    s, c = re.subn(r'\n\t\tunifykey-index-%d\s*= <&keysn_%d>;' % (i, i), '', s)
    assert c == 1, i
    s, c = re.subn(r'\n\t\tkeysn_%d: ?key_%d ?\{\n.*?\n\t\t\};' % (i, i), '', s, flags=re.S)
    assert c == 1, ('node', i)
s, c = re.subn(r'(\n\t\tkeysn_18: ?key_18 ?\{\n)(.*?)(\n\t\t\};)',
               r'\1\t\t\tkey-name = "acsdata";\n\t\t\tkey-device = "normal";\n\t\t\tkey-permit = "read","write","del";\3',
               s, flags=re.S)
assert c == 1
names = re.findall(r'key-name = "([^"]+)"', re.search(r'\n\tunifykey\s*\{.*?\n\t\};', s, re.S).group(0))
stock_names = re.findall(r'key-name = "([^"]+)"', re.search(r'\n\tunifykey \{.*?\n\t\};', st, re.S).group(0))
assert names == stock_names, (names, stock_names)
print('unifykey == stock:', len(names))

# WiFi SDIO (RTL8822CS) on sd_emmc_b2: cap at 166.67 MHz (same chip on 5.15: CMD53 CRC errors at 200 MHz, LineageOS dopinder)
m = re.search(r'\n&sd_emmc_b2 \{\n.*?\n\};\n', s, re.S)
b = m.group(0); assert b.count('max-frequency = <200000000>;') == 1
s = s.replace(b, b.replace('max-frequency = <200000000>;',
    '/* RTL8822CS: CMD53 CRC errors at 200MHz SDR104 on 5.15 (LineageOS dopinder) -> cap ~166.67MHz */\n\tmax-frequency = <166666667>;'))

s = s.replace('// SPDX-License-Identifier: (GPL-2.0+ OR MIT)',
              '// SPDX-License-Identifier: (GPL-2.0+ OR MIT)\n/* Jio JHSD200 "franklin" (S905X2, 2 GB). Base: g12a_s905x2_u212.dts; board deltas from the stock DTB. */', 1)
open(OUT_DTS, 'w').write(s)
print('wrote', OUT_DTS)
