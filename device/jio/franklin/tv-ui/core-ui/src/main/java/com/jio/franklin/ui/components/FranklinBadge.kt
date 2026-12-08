package com.jio.franklin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Tone of a [FranklinBadge]:
 * - [Neutral]: plain facts ("Finale", "Watched").
 * - [Accent]: something new ("Premiere", "New").
 * - [Live]: on right now; a red dot before the label.
 * - [Success]: available ("At home").
 */
enum class FranklinBadgeTone { Neutral, Accent, Live, Success }

/**
 * Small status label on media tiles and info lines: 18dp tall, caption SemiBold,
 * sentence case (never all caps). Not focusable.
 */
@Composable
fun FranklinBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: FranklinBadgeTone = FranklinBadgeTone.Neutral,
    /**
     * Concentric with what holds it: by default a badge 8dp inside a media tile
     * (`MediaCardRadius - 8dp`). Pass `FranklinShapes.concentric(containerRadius, inset)` elsewhere.
     */
    shape: Shape = DefaultBadgeShape,
) {
    val c = FranklinTheme.colors
    val (bg, fg) = when (tone) {
        FranklinBadgeTone.Neutral -> c.surfaceContainerHighest to c.onSurface
        FranklinBadgeTone.Accent -> c.secondaryContainer to c.onSecondaryContainer
        FranklinBadgeTone.Live -> c.errorSurface to c.error
        FranklinBadgeTone.Success -> c.successSurface to c.success
    }
    Row(
        modifier = modifier
            .height(18.dp)
            .clip(shape)
            .background(bg)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (tone == FranklinBadgeTone.Live) FranklinLiveDot()
        Text(
            text = text,
            style = FranklinTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
        )
    }
}

/** The live marker on its own (6dp red dot), for dense lines such as calendar cells. */
@Composable
fun FranklinLiveDot(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(FranklinTheme.colors.error),
    )
}

/** Inset of a badge from its tile's edge (FranklinPosterCard's badge row padding). */
private val BadgeInset = 8.dp
private val DefaultBadgeShape = RoundedCornerShape(FranklinShapes.concentric(FranklinShapes.MediaCardRadius, BadgeInset))
