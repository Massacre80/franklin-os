package com.jio.franklin.voice.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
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

/**
 * Pre-baked low-resolution bloom layers (320×180 / 240×120), bilinearly upscaled by Mali-G31's
 * hardware texture sampler at near-zero ALU cost (>95% fill-rate reduction vs 8 per-frame
 * radialGradient shaders + BlendMode.Screen passes).
 */
private object GlowTextures {
    private const val W = 320
    private const val H = 180
    private const val UNIT = W / 960f

    val ambient: ImageBitmap by lazy { bakeAmbient(offline = false) }
    val offline: ImageBitmap by lazy { bakeAmbient(offline = true) }
    val redCore: ImageBitmap by lazy { bakeCore() }
    val thinkingWave: ImageBitmap by lazy { bakeThinkingWave() }

    private fun drawBlob(
        scope: androidx.compose.ui.graphics.drawscope.DrawScope,
        color: Color,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        alpha: Float,
        rotation: Float = 0f,
    ) = with(scope) {
        val cx = (x + w / 2f) * UNIT
        val cy = (y + h / 2f) * UNIT
        val rx = (w / 2f) * UNIT * 1.25f
        val ry = (h / 2f) * UNIT * 1.25f
        translate(cx, cy) {
            rotate(rotation, pivot = Offset.Zero) {
                scale(1f, ry / rx, pivot = Offset.Zero) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to color.copy(alpha = alpha),
                            0.45f to color.copy(alpha = alpha * 0.55f),
                            1f to Color.Transparent,
                            center = Offset.Zero,
                            radius = rx,
                        ),
                        radius = rx,
                        center = Offset.Zero,
                    )
                }
            }
        }
    }

    private fun toGrey(c: Color): Color {
        val l = 0.3f * c.red + 0.59f * c.green + 0.11f * c.blue
        return Color(l, l, l, c.alpha)
    }

    private fun bakeAmbient(offline: Boolean): ImageBitmap {
        val bmp = ImageBitmap(W, H)
        fun col(c: Color) = if (offline) toGrey(c) else c
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(W.toFloat(), H.toFloat())) {
            drawBlob(this, col(Tetsukon), 120f, 380f, 720f, 220f, 0.58f)
            drawBlob(this, col(Gunjo), 70f, 392f, 400f, 170f, 0.85f, rotation = -8f)
            drawBlob(this, col(Gunjo), 600f, 420f, 300f, 140f, 0.72f, rotation = 9f)
            drawBlob(this, col(Haizakura), 280f, 404f, 440f, 150f, 0.30f)
            drawBlob(this, col(Kinari), 380f, 478f, 240f, 64f, 0.28f)
            drawBlob(this, col(Shironezu), 40f, 500f, 880f, 110f, 0.14f)
            if (offline) {
                drawBlob(this, col(Benihi), 330f, 424f, 330f, 120f, 0.42f)
            }
        }
        bmp.prepareToDraw()
        return bmp
    }

    private fun bakeCore(): ImageBitmap {
        val bmp = ImageBitmap(W, H)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(W.toFloat(), H.toFloat())) {
            drawBlob(this, Benihi, 315f, 418f, 350f, 130f, 0.72f)
            drawBlob(this, Haizakura, 360f, 444f, 240f, 88f, 0.24f)
        }
        bmp.prepareToDraw()
        return bmp
    }

    private fun bakeThinkingWave(): ImageBitmap {
        val bmp = ImageBitmap(W, H)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(W.toFloat(), H.toFloat())) {
            drawBlob(this, Tsuyukusa, 220f, 424f, 320f, 120f, 0.56f, rotation = -5f)
            drawBlob(this, Gunjo, 420f, 414f, 340f, 135f, 0.54f, rotation = 6f)
        }
        bmp.prepareToDraw()
        return bmp
    }
}

private val BottomCenterPivot = TransformOrigin(0.5f, 0.88f)

/**
 * Hardware-sampled multi-layer ambient bloom behind the pill.
 * Animates strictly via Draw-phase [graphicsLayer] transforms (zero recomposition, zero per-frame
 * Brush/Shader allocations) so Mali-G31 holds 60 fps effortlessly across all assistant moods.
 *
 * Each layer draws exactly one bitmap, so its alpha is modulated onto that draw
 * ([CompositingStrategy.ModulateAlpha]): the same pixels as an offscreen buffer, without four
 * full-screen buffers per frame. The drift clock is a frame-clock loop: it runs only with
 * [motion] and stops with the window (the session's recomposer pauses its frame clock on hide).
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
    val thinking = remember { Animatable(0f) }

    LaunchedEffect(mood) {
        val (b, c, g, th) = when (mood) {
            GlowMood.Idle -> floatArrayOf(0.75f, 0.72f, 0f, 0f)
            GlowMood.Listening -> floatArrayOf(1.0f, 1.0f, 0f, 0f)
            GlowMood.Thinking -> floatArrayOf(0.88f, 0.22f, 0f, 1f)
            GlowMood.Answer -> floatArrayOf(0.82f, 0.65f, 0f, 0f)
            GlowMood.Offline -> floatArrayOf(0.75f, 0.0f, 1f, 0f)
        }
        coroutineScope {
            launch { bloom.animateTo(b, tween(360)) }
            launch { core.animateTo(c, tween(420)) }
            launch { grey.animateTo(g, tween(420)) }
            launch { thinking.animateTo(th, tween(480)) }
        }
    }

    val listening = mood == GlowMood.Listening
    val ambientBmp = remember { GlowTextures.ambient }
    val offlineBmp = remember { GlowTextures.offline }
    val redCoreBmp = remember { GlowTextures.redCore }
    val thinkingBmp = remember { GlowTextures.thinkingWave }

    Box(modifier) {
        // Layer 1: Coloured ambient bloom
        Image(
            bitmap = ambientBmp,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.Low,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val b = bloom.value
                    val g = grey.value
                    val w = 2f * PI.toFloat() * t / 8.5f
                    val listenBoost = if (listening) 0.28f * b else 0f
                    val s = 1f + listenBoost + 0.035f * sin(w)
                    alpha = (b * (1f - g)).coerceIn(0f, 1f)
                    scaleX = s
                    scaleY = s * 0.94f + 0.06f
                    translationX = size.width * 0.012f * sin(w * 0.8f)
                    transformOrigin = BottomCenterPivot
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        )

        // Layer 2: Offline monochrome ambient bloom (cross-faded only when offline)
        Image(
            bitmap = offlineBmp,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.Low,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val g = grey.value
                    alpha = (bloom.value * g).coerceIn(0f, 1f)
                    transformOrigin = BottomCenterPivot
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        )

        // Layer 3: Mic-reactive warm Benihi core
        Image(
            bitmap = redCoreBmp,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.Low,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val lvl = level.value
                    val c = core.value * (1f - grey.value)
                    val w = 2f * PI.toFloat() * t / 6f + 0.6f
                    val s = (1f + 0.05f * sin(w)) * (if (listening) 1.06f + 0.24f * lvl else 1f)
                    alpha = (c * bloom.value * (if (listening) 0.68f + 0.32f * lvl else 0.85f)).coerceIn(0f, 1f)
                    scaleX = s
                    scaleY = s
                    translationX = size.width * 0.015f * sin(w * 0.7f)
                    transformOrigin = BottomCenterPivot
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        )

        // Layer 4: Cool blue Thinking drift wave
        Image(
            bitmap = thinkingBmp,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.Low,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val th = thinking.value * (1f - grey.value)
                    alpha = (th * 0.88f).coerceIn(0f, 1f)
                    if (th > 0.01f) {
                        translationX = size.width * 0.14f * sin(t * 1.4f)
                        val s = 1.04f + 0.05f * sin(t * 1.9f)
                        scaleX = s
                        scaleY = s
                    }
                    transformOrigin = BottomCenterPivot
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        )
    }
}
