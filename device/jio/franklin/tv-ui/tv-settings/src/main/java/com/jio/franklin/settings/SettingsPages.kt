package com.jio.franklin.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.motion.FranklinStaggerHost

/** How far a Settings sub-page travels as it steps in (the outgoing page drifts half of it). */
private val SubpageStepDistance = 40.dp

/**
 * The pages of one Settings pane (its main page and the sub-pages it opens). Changing [page]
 * steps between them with the shared page step ([FranklinMotion.pageStep]: translation and
 * alpha only, no size animation): deeper pages ([depth] larger) come in from the end side, going
 * back comes in from the start side. Each page's sections and loose rows then arrive with the
 * staggered entrance. D-pad keys wait while a page is moving, so focus never lands on the page
 * that is leaving; Back still goes through.
 *
 * [content] must draw the page it is given, not the pane's live page state: the outgoing page
 * keeps drawing itself while it leaves.
 */
@Composable
internal fun <S> SettingsPages(
    page: S,
    depth: (S) -> Int,
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable (S) -> Unit,
) {
    val transition = updateTransition(targetState = page, label = label)
    val stepPx = with(LocalDensity.current) { SubpageStepDistance.roundToPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { transition.isRunning && it.key != Key.Back && it.key != Key.Escape },
    ) {
        transition.AnimatedContent(
            transitionSpec = {
                FranklinMotion.pageStep(
                    forward = depth(targetState) >= depth(initialState),
                    distancePx = stepPx,
                ) using null
            },
            contentAlignment = Alignment.TopStart,
        ) { shown ->
            FranklinStaggerHost { content(shown) }
        }
    }
}

/** Depth of an enum page whose main page is its first entry. */
internal fun <E : Enum<E>> enumDepth(page: E): Int = page.ordinal
