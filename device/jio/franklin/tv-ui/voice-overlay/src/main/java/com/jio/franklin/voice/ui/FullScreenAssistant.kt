package com.jio.franklin.voice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinInitialFocusEffect
import com.jio.franklin.ui.components.FranklinSkeletonHost
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.voice.engine.AssistantController
import com.jio.franklin.voice.engine.AssistantState
import com.jio.franklin.voice.engine.Phase

private val HistorySingleShape = RoundedCornerShape(14.dp)
private val HistoryTopShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
private val HistoryBottomShape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 14.dp, bottomEnd = 14.dp)
private val HistoryMiddleShape = RoundedCornerShape(6.dp)

/** Spec 05: history 204 wide + 28 gap + 612 content, inside the 58 × 27 safe area. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun FullScreenAssistant(state: AssistantState, controller: AssistantController, level: State<Float>) {
    val c = FranklinTheme.colors
    val answer = (state.phase as? Phase.Answered)?.answer ?: state.history.lastOrNull()
    val first = remember { FocusRequester() }
    val collapse = remember { FocusRequester() }
    // Keyed on the query, not the Answer: each streamed update is a new Answer (and new Tile
    // objects), and must neither pull focus back nor reset the detail bar. The focused tile is
    // followed by key; until one is focused the bar shows the first result.
    var focusedKey by remember(answer?.query) { mutableStateOf<String?>(null) }
    val focusedTile = answer?.tiles?.firstOrNull { it.key == focusedKey } ?: answer?.tiles?.firstOrNull { !it.more }

    FranklinInitialFocusEffect(
        requester = if (answer?.tiles?.isNotEmpty() == true) first else collapse,
        key = answer?.query,
    )

    Row(Modifier.fillMaxSize().padding(horizontal = 58.dp, vertical = 27.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(Modifier.width(204.dp).fillMaxHeight()) {
            Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Orb(offline = !state.online)
                Text("Assistant", style = Spec.text(16, 20, FontWeight.SemiBold), color = c.onSurface)
            }
            Spacer(Modifier.height(28.dp))
            Text("THIS CONVERSATION", style = Spec.Label, color = c.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            LazyColumn(Modifier.focusGroup().focusRestorer(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                itemsIndexed(
                    items = state.history,
                    key = { i, item -> "${i}_${item.historyTitle}" },
                    contentType = { _, _ -> "history_row" },
                ) { i, item ->
                    val current = item === answer
                    val shape = when {
                        state.history.size == 1 -> HistorySingleShape
                        i == 0 -> HistoryTopShape
                        i == state.history.lastIndex -> HistoryBottomShape
                        else -> HistoryMiddleShape
                    }
                    FocusSurface({ controller.showHistory(item) }, shape, if (current) c.surfaceContainerHighest else c.surfaceContainerHigh, Modifier.fillMaxWidth()) { focused ->
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (i == state.history.lastIndex) Box(Modifier.size(6.dp).background(Spec.Red, CircleShape))
                                Text(item.historyTitle, style = Spec.text(14, 18, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                if (i == state.history.lastIndex) "Now" else item.historySubtitle,
                                style = Spec.Meta,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (focused) Spec.OnFocusMuted else c.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Spec.Gap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spec.ConnectedGap)) {
                    FocusSurface({ controller.setExpanded(false) }, connectedShape(0, 2), c.surfaceContainerHigh, Modifier.height(Spec.ChipHeight).focusRequester(collapse)) { focused ->
                        Row(Modifier.fillMaxHeight().padding(start = 16.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(AssistantIcons.Collapse, null, Modifier.size(16.dp), tint = if (focused) c.onPrimary else c.onSurface)
                            Text("Collapse", style = Spec.ChipText)
                        }
                    }
                    FocusSurface({ controller.newChat(); controller.listen() }, connectedShape(1, 2), c.surfaceContainerHigh, Modifier.height(Spec.ChipHeight)) { focused ->
                        Row(Modifier.fillMaxHeight().padding(start = 14.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(AssistantIcons.Plus, null, Modifier.size(16.dp), tint = if (focused) c.onPrimary else c.onSurface)
                            Text("New chat", style = Spec.ChipText)
                        }
                    }
                }
            }
            val thinking = state.phase as? Phase.Thinking
            if (thinking != null) {
                FranklinSkeletonHost {
                    Column(verticalArrangement = Arrangement.spacedBy(Spec.Gap)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Box(Modifier.assistantShared("query").background(Spec.ChipBg, CircleShape).padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(thinking.query, style = Spec.text(15, 20), color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Text(thinking.status, style = Spec.Answer, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            repeat(5) { ResultTileSkeleton(large = true) }
                        }
                    }
                }
            } else if (answer != null) {
                if (answer.query.isNotBlank()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Box(Modifier.assistantShared("query").background(Spec.ChipBg, CircleShape).padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(answer.query, style = Spec.text(15, 20), color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                if (answer.tiles.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                            .focusRestorer(first),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                                    .then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                                large = true,
                            )
                        }
                    }
                    FocusedTileDetailBar(focusedTile)
                }
                if (answer.followUps.isNotEmpty()) ChipGroup(answer.followUps, { controller.perform(it.action) }, container = c.surfaceContainerHigh)
            }
            Spacer(Modifier.weight(1f))
            FullScreenPill(state, controller)
        }
    }
}

@Composable
private fun FullScreenPill(state: AssistantState, controller: AssistantController) {
    val c = FranklinTheme.colors
    Row(
        Modifier
            .assistantShared("pill", remeasure = true)
            .fillMaxWidth()
            .height(Spec.PillHeight)
            .background(Spec.PillBg, CircleShape)
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Orb(!state.online)
        Text(
            if (state.online) "Ask a follow-up" else "Offline · TV commands only",
            style = Spec.Transcript,
            color = c.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        PillButton({ controller.setExpanded(false); controller.listen() }, Modifier.width(52.dp), icon = AssistantIcons.Mic)
    }
}
