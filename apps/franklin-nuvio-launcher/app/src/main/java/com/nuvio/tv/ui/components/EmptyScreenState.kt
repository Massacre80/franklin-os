package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jio.franklin.ui.components.FranklinEmptyState

/**
 * Nuvio's empty-state entry point, kept for its many call sites. It renders the one Franklin
 * design-system empty state ([FranklinEmptyState]) so every screen shows the same thing.
 */
@Composable
fun EmptyScreenState(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    height: Dp = 400.dp
) {
    FranklinEmptyState(
        title = title,
        message = subtitle,
        icon = icon,
        modifier = modifier.fillMaxWidth().height(height),
    )
}
