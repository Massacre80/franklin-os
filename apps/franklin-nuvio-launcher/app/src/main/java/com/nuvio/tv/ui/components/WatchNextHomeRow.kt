package com.nuvio.tv.ui.components

import com.jio.franklin.ui.theme.FranklinTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.launcher.WatchNextProgramItem
import com.nuvio.tv.ui.theme.InterFamily
import com.nuvio.tv.ui.theme.JetBrainsMonoFamily
import com.nuvio.tv.ui.theme.NuvioPrimitives

/**
 * Monochrome Graphite M3E shelf for privileged Android TV TvProvider WatchNext programs
 * (Netflix, JioHotstar, Prime Video, YouTube, Stremio, Plex, etc.) with one-click deep-link launch.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun WatchNextHomeRow(
    programs: List<WatchNextProgramItem>,
    onProgramClick: (WatchNextProgramItem) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Continue Watching · Streaming Apps"
) {
    if (programs.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 48.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                fontFamily = InterFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = FranklinTheme.colors.onSurface,
                style = TextStyle(textMotion = TextMotion.Animated)
            )
            Text(
                text = programs.size.toString(),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = FranklinTheme.colors.onSurfaceMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(FranklinTheme.colors.surfaceContainer)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(programs, key = { "${it.packageName}:${it.id}" }) { item ->
                WatchNextCard(
                    item = item,
                    onClick = { onProgramClick(item) }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WatchNextCard(
    item: WatchNextProgramItem,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(14.dp)

    Surface(
        onClick = onClick,
        modifier = Modifier
            .width(232.dp)
            .height(130.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = cardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = FranklinTheme.colors.surfaceContainer,
            focusedContainerColor = FranklinTheme.colors.surfaceContainerHigh
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f)),
                shape = cardShape
            ),
            focusedBorder = Border(
                border = BorderStroke(1.dp, FranklinTheme.colors.primary),
                shape = cardShape
            )
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (item.artworkUri != null) {
                AsyncImage(
                    model = item.artworkUri,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Graphite gradient scrim for crisp legibility
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to FranklinTheme.colors.surface.copy(alpha = 0.33f),
                            0.45f to FranklinTheme.colors.surface.copy(alpha = 0.09f),
                            1f to FranklinTheme.colors.surface.copy(alpha = 0.91f)
                        )
                    )
            )

            // Source app badge (top-left)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(FranklinTheme.colors.surface.copy(alpha = 0.8f))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = item.appLabel,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = FranklinTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Title, subtitle & progress bar (bottom)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(10.dp)
            ) {
                Text(
                    text = item.title,
                    fontFamily = InterFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FranklinTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(textMotion = TextMotion.Animated)
                )
                if (!item.subtitle.isNullOrBlank()) {
                    Text(
                        text = item.subtitle,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Normal,
                        color = FranklinTheme.colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.progressFraction > 0.01f) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.22f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(item.progressFraction)
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (focused) FranklinTheme.colors.primary
                                    else FranklinTheme.colors.onSurfaceVariant
                                )
                        )
                    }
                }
            }
        }
    }
}
