#!/usr/bin/env python3
"""HDMI TX (hdmitx20, G12A): drive VESA 2560x1440p60 at 10 bit with the right clock.

Bug: hdmitx_set_clk_() looks the mode up in a per-colour-depth table. The 8-bit table has
VESA entries; the 10-bit table has none, so for VIC 795 (2560x1440p60hzV) at cd:5 it logged
"Not find VIC = 795 for hpll setting" and returned without programming the HPLL. The PLL kept
the previous mode's clock (1080p59.94: 148.35 MHz), so 1440p ran at 148.35e6 / (2720 x 1481)
= 36.8 Hz while Android believed 60 Hz: every app janky, vsync 27 ms.

Fix (three hunks, common_drivers/drivers/media/vout/hdmitx20/hw):
  hw_clk.c      10-bit entry: HPLL 3018750 kHz, od1/od2/od3 1/1/1, VID_PLL_DIV_6p25, vid_clk_div 2
                -> PHY 3018.75 MHz = 10 x 301.875 MHz TMDS; pixel 3018.75/6.25/2 = 241.5 MHz.
  hw_g12a.c     HPLL case 3018750: 24 MHz x (0x7d + 0x19000/2^17) = 3018.75 MHz, low-range
                CNTL3..6 constants as the 2.97..3.45 GHz cases. Exact regardless of frac_rate
                (VESA modes have no 1000/1001 variant).
  hdmi_tx_hw.c  VESA modes above 2.7 Gbps get HDMI_PHYPARA_3G (as 4k30 8 bit, 2.97 Gbps),
                not the default low-rate PHY settings.

Usage: patch_hdmitx_vesa_10bit.py <kernel-5.15 root>   (idempotent)
"""
import pathlib
import sys

MARK = "Franklin: VESA 2560x1440p60 (CVT-RB, 241.5 MHz) at 10 bit"

CLK_ANCHOR = """	{{HDMI_VIC_FAKE,
	  HDMI_VIC_END},
		3450000, 1, 2, 2, VID_PLL_DIV_5, 1, 1, 1, -1},
};

/* For colordepth 12bits */"""

CLK_ENTRY = """	/* Franklin: VESA 2560x1440p60 (CVT-RB, 241.5 MHz) at 10 bit. Without an entry the
	 * lookup failed and the HPLL kept the previous mode's clock (1080p: 148.35 MHz),
	 * so 1440p ran at ~37 Hz. PHY = HPLL/od1/od2 = 3018.75 MHz = 10 x 301.875 MHz TMDS;
	 * pixel = 3018.75 / 6.25 / 2 = 241.5 MHz.
	 */
	{{HDMIV_2560x1440p60hz,
	  HDMI_VIC_END},
		3018750, 1, 1, 1, VID_PLL_DIV_6p25, 2, 1, 1, -1},
"""

PLL_ANCHOR = "\tcase 3197500:\n"

PLL_CASE = """	case 3018750:
		/* Franklin: 2560x1440p60 10 bit. VESA modes have no 1000/1001 variant,
		 * so the rate is exact whatever frac_rate says.
		 */
		hd_write_reg(P_HHI_HDMI_PLL_CNTL0, 0x3b00047d);
		hd_write_reg(P_HHI_HDMI_PLL_CNTL1, 0x00019000);
		hd_write_reg(P_HHI_HDMI_PLL_CNTL2, 0x00000000);
		hd_write_reg(P_HHI_HDMI_PLL_CNTL3, 0x0a691c00);
		hd_write_reg(P_HHI_HDMI_PLL_CNTL4, 0x33771290);
		hd_write_reg(P_HHI_HDMI_PLL_CNTL5, 0x39270000);
		hd_write_reg(P_HHI_HDMI_PLL_CNTL6, 0x50540000);
		hd_set_reg_bits(P_HHI_HDMI_PLL_CNTL0, 0x0, 29, 1);
		WAIT_FOR_PLL_LOCKED(P_HHI_HDMI_PLL_CNTL0);
		HDMITX_INFO("HPLL: 0x%x\\n", hd_read_reg(P_HHI_HDMI_PLL_CNTL0));
		break;
"""

PHY_OLD = """	case HDMI_16_1920x1080p60_16x9:
	case HDMI_31_1920x1080p50_16x9:
	default:
		set_phy_by_mode(HDMI_PHYPARA_DEF);
		break;"""

PHY_NEW = """	case HDMI_16_1920x1080p60_16x9:
	case HDMI_31_1920x1080p50_16x9:
	default:
		/* Franklin: high-rate VESA modes (2560x1440p60 10 bit: 3.02 Gbps) need the
		 * 3G PHY settings, as 4k30 8 bit (2.97 Gbps) uses.
		 */
		if (hdev->tx_comm.fmt_para.vic >= HDMITX_VESA_OFFSET && para->tmds_clk > 270000)
			set_phy_by_mode(HDMI_PHYPARA_3G);
		else
			set_phy_by_mode(HDMI_PHYPARA_DEF);
		break;"""


def edit(path, old, new):
    s = path.read_text()
    if s.count(old) != 1:
        raise SystemExit(f"refusing: anchor not found exactly once in {path.name}")
    path.write_text(s.replace(old, new))


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    hw = pathlib.Path(sys.argv[1]) / "vendor/amlogic/common_drivers/drivers/media/vout/hdmitx20/hw"
    if MARK in (hw / "hw_clk.c").read_text():
        print("already applied")
        return
    edit(hw / "hw_clk.c", CLK_ANCHOR, CLK_ENTRY + CLK_ANCHOR)
    edit(hw / "hw_g12a.c", PLL_ANCHOR, PLL_CASE + PLL_ANCHOR)
    edit(hw / "hdmi_tx_hw.c", PHY_OLD, PHY_NEW)
    print("applied")


if __name__ == "__main__":
    main()
