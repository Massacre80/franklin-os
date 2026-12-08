package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.core.util.firstGraphemeOrNull

/**
 * A profile's picture: its catalog or custom avatar image, or else its initial on its own colour.
 * Focus is drawn by the caller (FranklinAvatarButton, the top bar item), never here.
 */
@Composable
fun ProfileAvatarCircle(
    name: String,
    colorHex: String,
    modifier: Modifier = Modifier,
    size: Dp = 80.dp,
    avatarImageUrl: String? = null,
    imageCrossfade: Boolean = true
) {
    val colors = FranklinTheme.colors
    val avatarColor = parseProfileColor(colorHex) ?: colors.surfaceContainerHighest
    val initial = name.firstGraphemeOrNull()?.uppercase() ?: "?"
    val context = LocalContext.current
    val imageRequest = remember(context, avatarImageUrl, imageCrossfade) {
        avatarImageUrl?.let {
            ImageRequest.Builder(context)
                .data(it)
                .crossfade(imageCrossfade)
                .build()
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(avatarColor),
        contentAlignment = Alignment.Center
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = name,
                modifier = Modifier.size(size),
                contentScale = ContentScale.Crop
            )
        } else {
            // The initial scales with the avatar (Paper: 34 on an 84dp avatar).
            Text(
                text = initial,
                style = FranklinTheme.typography.displayTitle.copy(
                    fontSize = (size.value * 0.4f).sp,
                    lineHeight = (size.value * 0.48f).sp
                ),
                color = colors.onSurface
            )
        }
    }
}

/** A profile's stored colour ("#RRGGBB"), or null when it isn't a colour. */
fun parseProfileColor(colorHex: String?): Color? =
    colorHex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
