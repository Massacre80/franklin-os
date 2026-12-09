package com.jio.franklin.voice.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** Glow mood per state (spec 02). */
enum class GlowMood { Idle, Listening, Thinking, Answer, Offline }

private val Tetsukon = Color(0xFF17184B)
private val Gunjo = Color(0xFF4C6CB3)
private val Tsuyukusa = Color(0xFF38A1DB)
private val Benihi = Color(0xFFE83929)
private val Haizakura = Color(0xFFE8D3D1)
private val Shironezu = Color(0xFFDCDDDD)
private val Kinari = Color(0xFFFBFAF5)

/** One blob of the bloom, in the 960×540 design frame (dp == px at 320 dpi). */
private class Blob(
    val color: Color, val x: Float, val y: Float, val w: Float, val h: Float, val alpha: Float,
    val rotation: Float = 0f, val screen: Boolean = true, val period: Float, val phase: Float, val core: Boolean = false,
)

private val blobs = listOf(
    Blob(Tetsukon, 120f, 380f, 720f, 220f, 0.55f, screen = false, period = 9f, phase = 0f),
    Blob(Gunjo, 70f, 392f, 400f, 170f, 0.95f, rotation = -8f, period = 7f, phase = 1.1f),
    Blob(Gunjo, 600f, 420f, 300f, 140f, 0.75f, rotation = 9f, period = 8f, phase = 2.3f),
    Blob(Benihi, 330f, 424f, 330f, 120f, 0.70f, period = 6f, phase = 0.6f, core = true),
    Blob(Haizakura, 280f, 404f, 440f, 150f, 0.32f, period = 8.5f, phase = 3.0f),
    Blob(Kinari, 380f, 478f, 240f, 64f, 0.32f, period = 6.5f, phase = 1.7f),
    Blob(Shironezu, 40f, 500f, 880f, 110f, 0.14f, period = 9f, phase = 4.2f),
    Blob(Tsuyukusa, 150f, 440f, 180f, 80f, 0.45f, period = 7.5f, phase = 2.9f),
)

/**
 * The bloom behind the pill. Blobs drift on slow, out-of-phase sine paths (±12 dp, ±6 %),
 * listening blooms 1.35× and the red core follows the mic level; thinking cools the core and
 * drifts blue left → right; offline is the same shapes in greys. Everything animates in the
 * draw phase from one frame clock, so it never recomposes the overlay.
 */
@Composable
fun AssistantGlow(mood: GlowMood, level: State<Float>, motion: Boolean, modifier: Modifier = Modifier) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(motion) {
        if (!motion) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { t = (it - start) / 1_000_000_000f }
    }
    val bloom = remember { Animatable(0f) }
    val core = remember { Animatable(0.75f) }
    val grey = remember { Animatable(0f) }
    val drift = remember { Animatable(0f) }
    LaunchedEffect(mood) {
        val (b, c, g) = when (mood) {
            GlowMood.Idle -> Triple(0.75f, 0.75f, 0f)
            GlowMood.Listening -> Triple(1f, 1f, 0f)
            GlowMood.Thinking -> Triple(0.9f, 0.25f, 0f)
            GlowMood.Answer -> Triple(0.85f, 0.7f, 0f)
            GlowMood.Offline -> Triple(0.75f, 0.6f, 1f)
        }
        coroutineScope {
            launch { bloom.animateTo(b, tween(400)) }
            launch { core.animateTo(c, tween(500)) }
            launch { grey.animateTo(g, tween(500)) }
            launch { drift.animateTo(if (mood == GlowMood.Thinking) 1f else 0f, tween(600)) }
        }
    }

    Canvas(modifier) {
        val unit = size.width / 960f
        val time = t
        val lvl = level.value
        val listening = mood == GlowMood.Listening
        val bloomScale = 1f + (if (listening) 0.35f else 0f) * bloom.value
        val greyAmount = grey.value
        // The whole bloom grows from the pill (centre bottom).
        scale(bloomScale, bloomScale * 0.92f + 0.08f, pivot = Offset(size.width / 2f, size.height - 60f * unit)) {
            blobs.forEach { b ->
                val w = 2f * PI.toFloat() * time / b.period + b.phase
                val dx = 12f * sin(w) + if (b.color == Gunjo || b.color == Tsuyukusa) 60f * drift.value * sin(time * 0.9f + b.phase) else 0f
                val dy = 6f * sin(w * 0.7f + 1f)
                var s = 1f + 0.06f * sin(w * 1.3f)
                var a = b.alpha * bloom.value
                if (b.core) {
                    a *= core.value * (if (listening) 0.6f + 0.3f * lvl / 0.9f else 1f)
                    if (listening) s *= 1f + 0.15f * lvl
                }
                val luminance = 0.3f * b.color.red + 0.59f * b.color.green + 0.11f * b.color.blue
                val c = lerp(b.color, Color(luminance, luminance, luminance), greyAmount)
                val cx = (b.x + b.w / 2f + dx) * unit
                val cy = (b.y + b.h / 2f + dy) * unit
                val rx = b.w / 2f * unit * s * 1.25f
                val ry = b.h / 2f * unit * s * 1.25f
                translate(cx, cy) {
                    rotate(b.rotation, pivot = Offset.Zero) {
                        scale(1f, ry / rx, pivot = Offset.Zero) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0f to c.copy(alpha = a.coerceIn(0f, 1f)),
                                    0.45f to c.copy(alpha = a.coerceIn(0f, 1f) * 0.55f),
                                    1f to c.copy(alpha = 0f),
                                    center = Offset.Zero, radius = rx,
                                ),
                                radius = rx, center = Offset.Zero,
                                blendMode = if (b.screen) BlendMode.Screen else BlendMode.SrcOver,
                            )
                        }
                    }
                }
            }
        }
    }
}
