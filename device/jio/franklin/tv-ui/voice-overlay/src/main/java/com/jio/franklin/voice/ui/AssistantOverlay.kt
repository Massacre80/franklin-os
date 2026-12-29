package com.jio.franklin.voice.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinInitialFocusEffect
import com.jio.franklin.ui.components.FranklinSkeletonHost
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.motion.FranklinStaggerHost
import com.jio.franklin.ui.motion.rememberMotionEnabled
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.voice.engine.Answer
import com.jio.franklin.voice.engine.AssistAction
import com.jio.franklin.voice.engine.AssistantController
import com.jio.franklin.voice.engine.AssistantState
import com.jio.franklin.voice.engine.Chip
import com.jio.franklin.voice.engine.ErrorKind
import com.jio.franklin.voice.engine.Phase
import kotlinx.coroutines.launch
import kotlin.math.sin

private val OverlayScrimBrush = Brush.verticalGradient(
    0f to Color(0x5708090C),
    0.42f to Color(0x6B08090C),
    0.66f to Color(0xDB08090C),
    1f to Color(0xF208090C),
)
private val SpinnerColors = listOf(Color(0xFF4C6CB3), Color(0xFF38A1DB), Color(0xFFE8D3D1), Color(0xFF4C6CB3))
private val LevelBarColors = arrayOf(
    Color(0xFFAFAFB0), Color(0xFFDCDDDD), Color(0xFFE8D3D1), Color(0xFFE83929),
    Color(0xFFE83929), Color(0xFFE8D3D1), Color(0xFFDCDDDD), Color(0xFFAFAFB0),
)
private val LevelBarBaseDp = floatArrayOf(8f, 18f, 26f, 14f, 22f, 12f, 16f, 6f)
private val PillBottomCenterOrigin = TransformOrigin(0.5f, 1f)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AssistantOverlay(controller: AssistantController) {
    val state by controller.state.collectAsState()
    val level = controller.level.collectAsState()
    val motion = rememberMotionEnabled()
    val phase = state.phase

    val mood = when {
        !state.online && phase !is Phase.Listening -> GlowMood.Offline
        phase is Phase.Listening -> GlowMood.Listening
        phase is Phase.Thinking -> GlowMood.Thinking
        phase is Phase.Answered -> GlowMood.Answer
        phase is Phase.Failed && phase.kind == ErrorKind.Offline -> GlowMood.Offline
        else -> GlowMood.Idle
    }

    // M3 Expressive TV spatial spring entrance (strictly Draw-phase graphicsLayer — zero per-frame relayout).
    val enter = remember(state.invocation) { Animatable(if (motion) 0f else 1f) }
    val bloomIn = remember(state.invocation) { Animatable(0f) }
    LaunchedEffect(state.invocation) {
        launch {
            if (motion) enter.animateTo(1f, AssistantMotion.pillSpring())
            else enter.snapTo(1f)
        }
        launch {
            bloomIn.animateTo(1f, tween(if (motion) AssistantMotion.EnterMs + 60 else 120, easing = FranklinMotion.Ease.Standard))
        }
    }
    // Closing: crisp fade + subtle drop on GPU layer, then hide session.
    val exit = remember(state.invocation) { Animatable(0f) }
    LaunchedEffect(state.closing, state.invocation) {
        if (state.closing) {
            exit.animateTo(1f, tween(if (motion) AssistantMotion.ExitMs else 60, easing = FranklinMotion.Ease.Standard))
            controller.finishClose()
        } else if (exit.value != 0f) {
            exit.animateTo(0f, tween(FranklinMotion.Duration.Quick, easing = FranklinMotion.Ease.Entrance))
        }
    }
    val expandedScrim = animateFloatAsState(
        targetValue = if (state.expanded) 1f else 0f,
        animationSpec = tween(AssistantMotion.MorphMs, easing = FranklinMotion.Ease.Standard),
        label = "scrim",
    )

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = 1f - exit.value
                translationY = exit.value * 16.dp.toPx()
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = bloomIn.value }
                .background(OverlayScrimBrush),
        )
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = expandedScrim.value }
                .background(Color(0xD108090C)),
        )
        AssistantGlow(
            mood = mood,
            level = level,
            motion = motion,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = bloomIn.value },
        )

        SharedTransitionLayout {
            AnimatedContent(
                targetState = state.expanded,
                transitionSpec = {
                    fadeIn(tween(FranklinMotion.Duration.Quick, delayMillis = 50, easing = FranklinMotion.Ease.Entrance)) togetherWith
                        // Both views fill the window: there is no size to animate.
                        fadeOut(tween(FranklinMotion.Duration.ExitFast, easing = FranklinMotion.Ease.Standard)) using null
                },
                label = "expand",
            ) { expanded ->
                CompositionLocalProvider(LocalAssistantShared provides AssistantShared(this@SharedTransitionLayout, this@AnimatedContent)) {
                    if (expanded) FullScreenAssistant(state, controller, level)
                    else CompactAssistant(state, controller, level, enterProvider = { enter.value })
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CompactAssistant(
    state: AssistantState,
    controller: AssistantController,
    level: State<Float>,
    enterProvider: () -> Float,
) {
    val phase = state.phase
    val pillFocus = remember { FocusRequester() }
    val cardFocus = remember { FocusRequester() }
    val chipFocus = remember { FocusRequester() }

    val focusTarget = when (phase) {
        is Phase.Answered -> if (phase.answer.tiles.isNotEmpty() || phase.answer.followUps.isNotEmpty()) cardFocus else pillFocus
        is Phase.Failed -> if (phase.kind == ErrorKind.NotHeard) pillFocus else cardFocus
        else -> pillFocus
    }
    FranklinInitialFocusEffect(
        requester = focusTarget,
        key = "${phaseKey(phase)}:${state.invocation}",
    )

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = Spec.PillBottom)
                .width(Spec.PillWidth),
            verticalArrangement = Arrangement.spacedBy(Spec.Gap),
        ) {
            AnimatedContent(
                targetState = state,
                contentKey = { "${phaseKey(it.phase)}:${it.suggestions.size}:${it.tryChips.size}" },
                transitionSpec = {
                    (fadeIn(tween(FranklinMotion.Duration.Quick, delayMillis = 40, easing = FranklinMotion.Ease.Entrance)) +
                        slideInVertically(tween(FranklinMotion.Duration.Base, easing = FranklinMotion.Ease.Entrance)) { it / 10 }) togetherWith
                        // No size animation: the block is bottom-aligned above the bottom-anchored
                        // pill, so its height changing moves nothing on screen. It is as tall as the
                        // taller of the two contents during the swap, then snaps to the new one.
                        fadeOut(tween(FranklinMotion.Duration.ExitFast, easing = FranklinMotion.Ease.Standard)) using null
                },
                contentAlignment = Alignment.BottomStart,
                label = "above",
            ) { shown ->
                val shownPhase = shown.phase
                Box(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = ((enterProvider() - 0.35f) / 0.65f).coerceIn(0f, 1f) },
                ) {
                    when (shownPhase) {
                        Phase.Idle -> if (shown.suggestions.isNotEmpty()) {
                            ChipGroup(shown.suggestions, { controller.perform(it.action) }, firstModifier = Modifier.focusRequester(chipFocus))
                        }
                        is Phase.Listening -> Unit
                        is Phase.Thinking -> ThinkingCard(shownPhase)
                        is Phase.Answered -> FranklinStaggerHost {
                            AnswerCard(
                                answer = shownPhase.answer,
                                controller = controller,
                                firstFocus = cardFocus,
                                expandable = shownPhase.answer.tiles.isNotEmpty() || shown.history.size > 1,
                            )
                        }
                        is Phase.Failed -> when (shownPhase.kind) {
                            ErrorKind.NotHeard -> if (shown.tryChips.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("TRY SAYING", style = Spec.Label, color = FranklinTheme.colors.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp))
                                ChipGroup(shown.tryChips, { controller.perform(it.action) })
                            }
                            else -> ErrorCard(shownPhase, controller, cardFocus)
                        }
                    }
                }
            }
            Pill(state, controller, level, pillFocus, enterProvider)
        }
    }
}

/**
 * Identity of what is shown above the pill. An answer keeps one key while its results stream in
 * (more tiles, "searching more" ending), so the card stays composed and focus stays where it is.
 */
private fun phaseKey(p: Phase): String = when (p) {
    Phase.Idle -> "idle"
    is Phase.Listening -> "listening"
    is Phase.Thinking -> "thinking:${p.query}"
    is Phase.Answered -> "answer:${p.answer.query}"
    is Phase.Failed -> "failed:${p.kind}"
}

@Composable
private fun Pill(
    state: AssistantState,
    controller: AssistantController,
    level: State<Float>,
    focus: FocusRequester,
    enterProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val c = FranklinTheme.colors
    val phase = state.phase
    val offline = !state.online || (phase is Phase.Failed && phase.kind == ErrorKind.Offline)
    Box(
        modifier
            .assistantShared("pill", remeasure = true)
            .graphicsLayer {
                val e = enterProvider().coerceIn(0f, 1.04f)
                scaleX = lerp(0.84f, 1f, e)
                scaleY = lerp(0.88f, 1f, e)
                translationY = (1f - e) * 22.dp.toPx()
                alpha = (e * 2.5f).coerceIn(0f, 1f)
                transformOrigin = PillBottomCenterOrigin
            }
            .fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier
                .width(Spec.PillWidth)
                .height(Spec.PillHeight)
                .clip(CircleShape)
                .background(Spec.PillBg)
                .border(1.dp, Color(0x1EFFFFFF), CircleShape)
                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Orb(offline)
            val text: AnnotatedString = when (phase) {
                Phase.Idle -> AnnotatedString(if (offline) "Offline · TV commands only" else "Ask anything")
                is Phase.Listening -> AnnotatedString(phase.partial.ifBlank { "Listening…" })
                is Phase.Failed -> when (phase.kind) {
                    ErrorKind.NotHeard -> buildAnnotatedString {
                        withStyle(SpanStyle(color = c.onSurface, fontWeight = FontWeight.Medium)) { append("Didn't catch that.") }
                        append(" Press the mic and try again")
                    }
                    ErrorKind.Offline -> AnnotatedString("Offline · TV commands only")
                    else -> AnnotatedString("Ask anything")
                }
                else -> AnnotatedString(if (offline) "Offline · TV commands only" else "Ask a follow-up")
            }
            val strong = phase is Phase.Listening && phase.partial.isNotBlank()
            Text(
                text, style = Spec.Transcript, color = if (strong) c.onSurface else c.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            when (phase) {
                is Phase.Listening -> {
                    LevelBars(level)
                    PillButton({ controller.stop() }, Modifier.focusRequester(focus), label = "Done", stopGlyph = true)
                }
                is Phase.Thinking -> PillButton({ controller.stop() }, Modifier.focusRequester(focus), label = "Stop", stopGlyph = true)
                else -> PillButton({ controller.listen() }, Modifier.focusRequester(focus).width(52.dp), icon = AssistantIcons.Mic)
            }
        }
    }
}

/** Eight bars in the bloom's colours, following the mic level with zero per-frame allocations. */
@Composable
private fun LevelBars(level: State<Float>) {
    var t by remember { mutableFloatStateOf(0f) }
    // The wobble clock stops when the system says not to animate; the bars still follow the level.
    val motion = rememberMotionEnabled()
    LaunchedEffect(motion) {
        if (!motion) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { t = (it - start) / 1e9f }
    }
    Spacer(
        Modifier
            .width(53.dp)
            .height(28.dp)
            .drawWithCache {
                val w = 4.dp.toPx()
                val gap = 3.dp.toPx()
                val minH = 4.dp.toPx()
                val corner = CornerRadius(w / 2f)
                val basePx = FloatArray(LevelBarBaseDp.size) { LevelBarBaseDp[it].dp.toPx() }
                onDrawBehind {
                    val l = level.value
                    val time = t
                    for (i in basePx.indices) {
                        val wobble = 0.75f + 0.25f * sin(time * 7f + i * 1.3f)
                        val height = (basePx[i] * (0.3f + 0.9f * l) * wobble).coerceIn(minH, size.height)
                        drawRoundRect(
                            color = LevelBarColors[i],
                            topLeft = Offset(i * (w + gap), (size.height - height) / 2f),
                            size = Size(w, height),
                            cornerRadius = corner,
                        )
                    }
                }
            },
    )
}

@Composable
private fun ThinkingCard(phase: Phase.Thinking) {
    val c = FranklinTheme.colors
    val infinite = rememberInfiniteTransition(label = "spinner")
    val spin = infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(950, easing = LinearEasing)), label = "spin")
    CardSurface {
        FranklinSkeletonHost {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    "“${phase.query}”",
                    style = Spec.Quote,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.assistantShared("query"),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spacer(
                        Modifier
                            .size(24.dp)
                            .drawWithCache {
                                val brush = Brush.sweepGradient(SpinnerColors)
                                val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                                onDrawBehind {
                                    rotate(spin.value) {
                                        drawArc(brush, 0f, 300f, false, style = stroke)
                                    }
                                }
                            },
                    )
                    Text(
                        phase.status,
                        style = Spec.text(18, 24, tracking = -0.01f),
                        color = c.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(5) { ResultTileSkeleton(large = false) }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun AnswerCard(answer: Answer, controller: AssistantController, firstFocus: FocusRequester, expandable: Boolean) {
    val c = FranklinTheme.colors
    // The card stays composed while results stream in, so the detail bar follows the focused
    // tile by key (the tile objects are replaced by each update), else shows the first result.
    var focusedKey by remember(answer.query) { mutableStateOf<String?>(null) }
    val focusedTile = answer.tiles.firstOrNull { it.key == focusedKey } ?: answer.tiles.firstOrNull { !it.more }
    CardSurface {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (answer.query.isNotBlank()) {
                            Text(
                                "“${answer.query}”",
                                style = Spec.Quote,
                                color = c.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.assistantShared("query").weight(1f, fill = false),
                            )
                        }
                        if (answer.searchingMore) {
                            Text(
                                "Searching movies & shows…",
                                style = Spec.Badge,
                                color = c.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        answer.headline,
                        style = Spec.Answer,
                        color = c.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.assistantShared("headline"),
                    )
                }
                if (expandable) {
                    FocusSurface({ controller.setExpanded(true) }, CircleShape, c.surfaceContainerHigh, Modifier.size(36.dp)) { focused ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(AssistantIcons.Expand, "Full screen", Modifier.size(16.dp), tint = if (focused) c.onPrimary else c.onSurface)
                        }
                    }
                }
            }
            if (answer.tiles.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .focusRestorer(firstFocus),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(
                        items = answer.tiles,
                        key = { _, t -> t.key },
                        contentType = { _, t -> if (t.more) "more" else t.shape.name },
                    ) { i, tile ->
                        ResultTile(
                            tile = tile,
                            onClick = { controller.perform(tile.action) },
                            onFocused = { focusedKey = tile.key },
                            modifier = Modifier
                                .assistantSharedVisible("tile:${tile.key}")
                                .then(if (i == 0) Modifier.focusRequester(firstFocus) else Modifier),
                        )
                    }
                }
                FocusedTileDetailBar(focusedTile)
            }
            if (answer.followUps.isNotEmpty()) {
                ChipGroup(
                    answer.followUps,
                    { controller.perform(it.action) },
                    container = c.surfaceContainerHigh,
                    firstModifier = if (answer.tiles.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun ErrorCard(phase: Phase.Failed, controller: AssistantController, firstFocus: FocusRequester) {
    val c = FranklinTheme.colors
    val (title, body) = when (phase.kind) {
        ErrorKind.Offline -> "You're offline" to "Answers and search need the internet. I can still switch channels, open apps and change the volume."
        ErrorKind.NoMicrophone -> "I can't hear the remote" to "Press the mic button on your remote and speak clearly. Paired remotes are in Bluetooth settings."
        ErrorKind.NoRecognizer -> "Speech isn't available" to "The speech service on this box isn't responding right now."
        ErrorKind.NotHeard -> "" to ""
    }
    CardSurface {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    phase.query?.let { Text("“$it”", style = Spec.Quote, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text(title, style = Spec.text(22, 28, FontWeight.SemiBold, -0.015f), color = c.onSurface)
                    Text(body, style = Spec.text(16, 22), color = c.onSurfaceVariant)
                }
                if (phase.kind == ErrorKind.Offline) {
                    Box(Modifier.size(44.dp).background(c.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(AssistantIcons.WifiOff, null, Modifier.size(20.dp), tint = c.onSurface)
                    }
                }
            }
            val chips = buildList {
                add(Chip("Try again", AssistAction.Listen))
                when (phase.kind) {
                    ErrorKind.Offline -> {
                        add(Chip("Network settings", AssistAction.Ask("open network settings"), external = true))
                        add(Chip("Open Live TV", AssistAction.Ask("open the guide")))
                    }
                    ErrorKind.NoMicrophone -> add(Chip("Bluetooth settings", AssistAction.Ask("open bluetooth settings"), external = true))
                    else -> Unit
                }
            }
            ChipGroup(
                chips,
                { if (it.label == "Try again") controller.retry() else controller.perform(it.action) },
                container = c.surfaceContainerHigh,
                firstModifier = Modifier.focusRequester(firstFocus),
            )
        }
    }
}
