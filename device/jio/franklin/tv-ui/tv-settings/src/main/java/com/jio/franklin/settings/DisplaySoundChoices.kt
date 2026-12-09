package com.jio.franklin.settings

/**
 * One option of a single-choice system setting. [value] is what is stored in Settings;
 * [shortLabel] fits a connected button (Quick Settings), [label] a full row (TV Settings).
 */
data class SettingChoice(
    val value: Int,
    val shortLabel: String,
    val label: String,
    val description: String,
)

/** The options of one setting, plus the value the platform uses when nothing is stored. */
class SettingChoiceSet(
    val defaultValue: Int,
    val options: List<SettingChoice>,
) {
    /** The option for a stored [value]; unknown values read as [defaultValue]. */
    fun choiceFor(value: Int): SettingChoice =
        options.firstOrNull { it.value == value } ?: options.first { it.value == defaultValue }
}

/**
 * Display & Sound options shared by TV Settings and Quick Settings, so both offer the same
 * choices with the same names.
 */
object DisplaySoundChoices {

    /**
     * HDR output, applied through [android.hardware.display.DisplayManager.setHdrConversionMode].
     * Values are [SystemTelemetry.hdrChoiceValue] encodings of (conversion mode, forced type).
     * The Amlogic composer maps Match content to amvecm "follow source" (SDR menus stay SDR,
     * HDR video switches the TV to HDR) and Auto to "follow sink" (menus converted to HDR).
     */
    val hdrConversion = SettingChoiceSet(
        defaultValue = SystemTelemetry.HDR_MATCH_CONTENT,
        options = listOf(
            SettingChoice(SystemTelemetry.HDR_MATCH_CONTENT, "Match content", "Match content", "HDR video plays in HDR; menus and SDR video stay SDR"),
            SettingChoice(SystemTelemetry.HDR_FORCE_HDR10, "HDR10", "Always HDR10", "Everything is sent as HDR10, menus included"),
            SettingChoice(SystemTelemetry.HDR_FORCE_SDR, "SDR", "Always SDR", "HDR video is converted to SDR"),
            SettingChoice(SystemTelemetry.HDR_SYSTEM, "Auto", "Auto (system)", "The box decides; on HDR TVs menus are converted to HDR"),
        ),
    )

    /** `Settings.Secure.match_content_frame_rate`. */
    val matchFrameRate = SettingChoiceSet(
        defaultValue = 1,
        options = listOf(
            SettingChoice(0, "Never", "Never", "Keep a fixed refresh rate"),
            SettingChoice(1, "Seamless", "Seamless", "Match frame rate only when the switch is seamless"),
            SettingChoice(2, "Always", "Always", "Always switch the HDMI refresh rate to match video"),
        ),
    )

    /** `Settings.Global.encoded_surround_output`. */
    val surround = SettingChoiceSet(
        defaultValue = 0,
        options = listOf(
            SettingChoice(0, "Auto", "Auto", "Use the formats your TV or receiver reports over HDMI"),
            SettingChoice(2, "Always", "Always (Passthrough)", "Pass Dolby / DTS bitstreams directly"),
            SettingChoice(1, "Never", "Never (PCM Stereo)", "Decode all audio to 2-channel PCM"),
        ),
    )
}
