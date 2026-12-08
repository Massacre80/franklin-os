package com.nuvio.tv.livetv.player

import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer

/**
 * Whether the picture is still moving, told from the player itself: how many frames the video
 * decoder has put out, and the time of the last frame handed to the screen. On some TV chips
 * the picture freezes after one frame when the video moves to another screen (the Sports window
 * to full screen) while the sound goes on; then no new frame comes out although the playing
 * position keeps going.
 *
 * This used to compare tiny copies of the screen (PixelCopy of the video's SurfaceView). Reading
 * back hardware video buffers that way aborts the app on Mali GPUs when the system draws with
 * Vulkan (VK_ERROR_DEVICE_LOST in the copy), so nothing is read back from the screen any more.
 */
internal class LivePictureCheck {
    /** Presentation time of the last frame handed to the screen (playback thread writes it). */
    @Volatile private var lastFrameUs: Long = C.TIME_UNSET
    @Volatile private var framesOut: Long = 0L

    /** From the player's VideoFrameMetadataListener: a frame is about to be shown. */
    fun onFrame(presentationTimeUs: Long) {
        lastFrameUs = presentationTimeUs
        framesOut++
    }

    /** One look at the player: frames out so far and where it's playing. */
    class Sample internal constructor(
        val rendered: Int,
        val framesOut: Long,
        val lastFrameUs: Long,
        val positionMs: Long,
    )

    fun sample(player: ExoPlayer): Sample = Sample(
        rendered = player.videoDecoderCounters?.let { c -> c.ensureUpdated(); c.renderedOutputBufferCount } ?: -1,
        framesOut = framesOut,
        lastFrameUs = lastFrameUs,
        positionMs = player.currentPosition,
    )

    /**
     * Still between two looks: the playing position went on (so it isn't paused or waiting for
     * data), but no new frame came out, by the decoder's count or by the frames handed to the
     * screen.
     */
    fun still(before: Sample, now: Sample): Boolean {
        if (now.positionMs - before.positionMs < MIN_ADVANCE_MS) return false
        val noRendered = now.rendered >= 0 && before.rendered >= 0 && now.rendered == before.rendered
        val noFrames = now.framesOut == before.framesOut ||
            (now.lastFrameUs != C.TIME_UNSET && now.lastFrameUs == before.lastFrameUs)
        return noRendered || noFrames
    }

    private companion object {
        /** How far the position must go on between two looks (they're about a second apart). */
        const val MIN_ADVANCE_MS = 300L
    }
}
