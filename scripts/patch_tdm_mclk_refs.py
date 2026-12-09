#!/usr/bin/env python3
"""Amlogic auge TDM: a failed capture must not stop the playback clock on the same TDM.

Bug (amlogic-snd-soc.ko, sound/soc/amlogic/auge/tdm.c): aml_tdm_hw_setting_init() takes an mclk
reference on every call (hw_params and prepare both call it) and aml_tdm_hw_setting_free() drops
one whenever the clock is enabled, whether or not this stream took it. On franklin the HDMI
output runs on TDM-B; with the remote's mic path inactive, a VOICE_RECOGNITION AudioRecord
(Google speech services after the assistant) is routed to IN_BUILTIN_MIC = TDM-B capture. Its
hw_params fails (16 kHz mono, "cannot set hw params"), the HAL retries every ~65 ms, and each
failure runs hw_free ("disable mclk for tdm-1"), draining playback's references until the clock
stops: pcm_write gets I/O error, then "cannot prepare channel: Device or resource busy" forever
and no sound plays until the audio HAL restarts. The capture init also re-programmed the shared
mclk for its own rate under the running playback.

Fix:
  - per-direction reference: mclk_on[stream]; init enables once, free disables only if held.
  - a capture does not retime mclk/bclk while playback holds the clock (it uses playback's clock).
  - the hw_free log line becomes pr_debug (it was pr_err on every stream close).

Usage: patch_tdm_mclk_refs.py <kernel-5.15 root>   (idempotent)
"""
import pathlib
import sys

MARK = "Franklin: per-direction mclk reference"

EDITS = [
    ("struct field",
     "\tbool contns_clk;\n\tunsigned int id;\n",
     "\tbool contns_clk;\n"
     "\t/* Franklin: per-direction mclk reference (see aml_tdm_hw_setting_free) */\n"
     "\tbool mclk_on[2];\n"
     "\tunsigned int id;\n"),
    ("init retime guard",
     """	if (p_tdm->symmetric_rate_disable &&
		stream == SNDRV_PCM_STREAM_CAPTURE) {
		pr_debug("%s(), skip clock setting when TDM-[%d] capture\\n", __func__, p_tdm->id);
	} else {""",
     """	if (p_tdm->symmetric_rate_disable &&
		stream == SNDRV_PCM_STREAM_CAPTURE) {
		pr_debug("%s(), skip clock setting when TDM-[%d] capture\\n", __func__, p_tdm->id);
	} else if (stream == SNDRV_PCM_STREAM_CAPTURE &&
		   p_tdm->mclk_on[SNDRV_PCM_STREAM_PLAYBACK]) {
		/* Franklin: never retime the clock under a running playback */
		pr_debug("%s(), TDM-%d playback owns the clock, capture keeps it\\n",
			 __func__, p_tdm->id);
	} else {"""),
    ("init enable",
     """	if (!p_tdm->contns_clk && !IS_ERR(p_tdm->mclk)) {
		pr_debug("%s(), enable mclk for tdm-%d\\n", __func__, p_tdm->id);
		ret = clk_prepare_enable(p_tdm->mclk);
		if (ret) {
			pr_err("Can't enable mclk: %d\\n", ret);
			return ret;
		}
	}""",
     """	if (!p_tdm->contns_clk && !IS_ERR(p_tdm->mclk) &&
	    !p_tdm->mclk_on[stream & 1]) {
		pr_debug("%s(), enable mclk for tdm-%d\\n", __func__, p_tdm->id);
		ret = clk_prepare_enable(p_tdm->mclk);
		if (ret) {
			pr_err("Can't enable mclk: %d\\n", ret);
			return ret;
		}
		p_tdm->mclk_on[stream & 1] = true;
	}"""),
    ("free disable",
     """	if (!p_tdm->contns_clk && !IS_ERR(p_tdm->mclk)) {
		pr_err("%s(), disable mclk for tdm-%d", __func__, p_tdm->id);
		if (__clk_is_enabled(p_tdm->mclk))
			clk_disable_unprepare(p_tdm->mclk);
	}""",
     """	/* Franklin: drop only the reference this direction took; a capture
	 * whose hw_params failed must not stop the playback clock.
	 */
	if (!p_tdm->contns_clk && !IS_ERR(p_tdm->mclk) &&
	    p_tdm->mclk_on[stream & 1]) {
		pr_debug("%s(), disable mclk for tdm-%d\\n", __func__, p_tdm->id);
		clk_disable_unprepare(p_tdm->mclk);
		p_tdm->mclk_on[stream & 1] = false;
	}"""),
]


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    path = pathlib.Path(sys.argv[1]) / "vendor/amlogic/common_drivers/sound/soc/amlogic/auge/tdm.c"
    s = path.read_text()
    if MARK in s:
        print("already applied")
        return
    for name, old, _ in EDITS:
        if s.count(old) != 1:
            raise SystemExit(f"refusing: {name} anchor not found exactly once")
    for _, old, new in EDITS:
        s = s.replace(old, new)
    path.write_text(s)
    print("applied:", path)


if __name__ == "__main__":
    main()
