package com.jio.franklin.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.jio.franklin.ui.icons.FranklinSettingsIcons
import com.jio.franklin.ui.motion.FranklinStaggerHost
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinTheme

/**
 * Canonical inline TV sub-page scaffold (Paper `04 · TV Settings` sub-pages & forms).
 *
 * Replaces multi-field popup dialogs with full inline pages:
 * - Consistent [FranklinLayout] margins and [FranklinLayout.SectionGap] vertical rhythm.
 * - Optional [breadcrumb] trail, or [FranklinBarButton] back pill when [showBackButton] is true.
 * - System [BackHandler] wired to [onBack] when provided.
 * - Frame-synchronized initial focus via [FranklinInitialFocusEffect] when [initialFocus] is passed.
 */
@Composable
fun FranklinSubPageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    breadcrumb: String? = null,
    onBack: (() -> Unit)? = null,
    showBackButton: Boolean = false,
    scrollable: Boolean = true,
    contentPadding: PaddingValues = FranklinLayout.screenPadding(topBar = false),
    initialFocus: FocusRequester? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onBack != null) {
        BackHandler(onBack = onBack)
    }
    if (initialFocus != null) {
        FranklinInitialFocusEffect(requester = initialFocus)
    }
    val colors = FranklinTheme.colors
    val typography = FranklinTheme.typography

    FranklinStaggerHost {
        Column(
            modifier = modifier
                .fillMaxSize()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap),
        ) {
            if (showBackButton && onBack != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FranklinBarButton(
                        text = title,
                        leadingIcon = FranklinSettingsIcons.Back,
                        onClick = onBack,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = typography.body,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (!breadcrumb.isNullOrBlank()) {
                        Text(
                            text = breadcrumb,
                            style = typography.body,
                            color = colors.onSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = title,
                        style = typography.headline,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = typography.body,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            content()
        }
    }
}
