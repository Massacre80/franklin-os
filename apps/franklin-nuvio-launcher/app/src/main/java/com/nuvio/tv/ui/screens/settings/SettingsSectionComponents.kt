package com.nuvio.tv.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.tv.material3.Icon
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.motion.FranklinMotion
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R

/** Start/end inset of text that lines up with the text of settings rows. */
internal val SettingsRowContentInset = 16.dp

internal enum class SettingsNoteTone { Info, Warning, Danger }

/** How far in the rows an accordion opens start their text (Paper child rows: 36 vs 18). */
internal val SettingsAccordionIndent = 18.dp

/**
 * An accordion inside a [SettingsGroupCard] (Paper `04 · TV Settings` "Up Next"): a header row
 * with a down chevron that turns over when open, and the rows it opens right under it in the
 * same group, their text set in. Closed, the header shows [summary] (e.g. "2 of 3 on"); open, it
 * hides it. The group animates the rows in and out.
 */
@Composable
internal fun SettingsAccordion(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onFocused: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    SettingsAccordionHeader(
        title = title,
        expanded = expanded,
        onToggle = onToggle,
        modifier = modifier,
        subtitle = subtitle,
        summary = summary,
        icon = icon,
        enabled = enabled,
        onFocused = onFocused
    )
    // Opening fades the rows in while the group grows; closing takes them out at once and the
    // group closes up (SettingsGroupCard animates its size), so nothing hangs about half gone.
    AnimatedVisibility(
        visible = expanded,
        enter = fadeIn(FranklinMotion.defaultEffects()),
        exit = ExitTransition.None
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val indent = LocalSettingsRowIndent.current + SettingsAccordionIndent
            CompositionLocalProvider(LocalSettingsRowIndent provides indent) {
                content()
            }
        }
    }
}

/** The header row of a [SettingsAccordion], for lists whose open rows are items of their own. */
@Composable
internal fun SettingsAccordionHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onFocused: () -> Unit = {}
) {
    val colors = FranklinTheme.colors
    val chevronTurn by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = FranklinMotion.defaultSpatial(),
        label = "accordionChevron"
    )
    FranklinSettingRow(
        title = title,
        subtitle = subtitle?.takeIf { it.isNotBlank() },
        value = summary?.takeIf { !expanded && it.isNotBlank() },
        position = settingsRowPosition(),
        onClick = { if (enabled) onToggle() },
        enabled = enabled,
        showChevron = false,
        leadingContent = settingsIndented(
            icon?.let { vector ->
                { focused: Boolean ->
                    Icon(
                        imageVector = vector,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (focused) colors.onPrimary else colors.onSurfaceVariant
                    )
                }
            }
        ),
        trailingContent = { focused ->
            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = null,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = chevronTurn },
                tint = if (focused) colors.onPrimary else colors.onSurfaceMuted
            )
        },
        modifier = modifier
            .settingsRow(enabled, onFocused)
            .semantics {
                if (!enabled) disabled()
                role = Role.Button
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            }
    )
}

/**
 * A section that opens and closes on its own: a [SettingsGroupCard] holding one
 * [SettingsAccordion]. For lists of foldable sections (Layout, Usenet).
 */
@Composable
internal fun SettingsCollapsibleSection(
    title: String,
    description: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    summary: String? = null,
    position: FranklinShapes.GroupPosition = FranklinShapes.GroupPosition.Single,
    content: @Composable ColumnScope.() -> Unit
) {
    // [position]: one of several sections stacked 2dp apart as one connected group.
    SettingsGroupCard(modifier = modifier.fillMaxWidth(), shape = FranklinShapes.groupedRow(position)) {
        SettingsAccordion(
            title = title,
            subtitle = description,
            summary = summary,
            expanded = expanded,
            onToggle = onToggle,
            // Paper accordions have no leading icon; [icon] is kept for callers.
            onFocused = onFocused,
            modifier = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
            content = content
        )
    }
}

/**
 * Left edge of everything a settings page shows outside the row fills: group headings, their
 * descriptions, sub-headings between rows and notes all start here, so they read as one column.
 */
internal val SettingsHeadingInset = 4.dp

/**
 * Start of heading and note text: the headings' edge at the top level; inside an accordion, the
 * text of the rows it opened (row padding 18 + their indent), so a note reads as one of them.
 */
@Composable
private fun settingsTextStart(): androidx.compose.ui.unit.Dp {
    val indent = LocalSettingsRowIndent.current
    return if (indent > 0.dp) 18.dp + indent else SettingsHeadingInset
}

/** Heading of a group or of a part of one: a little larger than the old 11sp label. */
private val SettingsHeadingTitle: TextStyle
    @Composable get() = FranklinTheme.typography.sectionTitle.copy(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    )

/** Heading of a group (top level of a page): one step above the part headings inside it. */
private val SettingsGroupHeadingTitle: TextStyle
    @Composable get() = FranklinTheme.typography.sectionTitle.copy(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    )

/** Description under a heading: right under it, same left edge. */
private val SettingsHeadingDescription: TextStyle
    @Composable get() = FranklinTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp)

/**
 * The one heading of settings (Paper `04 · TV Settings` section label): [title], then
 * [description] 2dp under it on the same left edge, coloured by [tone]. [trailing]: a count or
 * status at the right end.
 */
@Composable
internal fun SettingsHeading(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    tone: SettingsNoteTone = SettingsNoteTone.Info,
    trailing: String? = null,
    /** A group's own heading (larger, primary text) rather than a part inside a group. */
    group: Boolean = false
) {
    val colors = FranklinTheme.colors
    Column(
        // Measured with its outer padding, so the rows round their ends right where they start.
        modifier = Modifier
            .settingsGroupBreak()
            .then(modifier)
            .fillMaxWidth()
            .padding(start = settingsTextStart(), end = SettingsHeadingInset),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = if (group) SettingsGroupHeadingTitle else SettingsHeadingTitle,
                color = if (group) colors.onSurface else colors.focusSurface,
                modifier = Modifier.weight(1f)
            )
            if (!trailing.isNullOrBlank()) {
                Text(text = trailing, style = FranklinTheme.typography.monoTag, color = colors.onSurfaceMuted)
            }
        }
        if (!description.isNullOrBlank()) {
            Text(
                text = description,
                style = SettingsHeadingDescription,
                color = tone.color()
            )
        }
    }
}

@Composable
private fun SettingsNoteTone.color(): Color = when (this) {
    SettingsNoteTone.Info -> FranklinTheme.colors.onSurfaceVariant
    SettingsNoteTone.Warning -> FranklinTheme.colors.warning
    SettingsNoteTone.Danger -> FranklinTheme.colors.error
}

/** A sub-heading between rows of a group: a [SettingsHeading] with room above it. */
@Composable
internal fun SettingsSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    tone: SettingsNoteTone = SettingsNoteTone.Info
) {
    // A warning under the heading is a callout of its own (tinted), not coloured loose text.
    val callout = tone != SettingsNoteTone.Info && !description.isNullOrBlank()
    SettingsHeading(
        title = text,
        description = description.takeUnless { callout },
        modifier = modifier.padding(top = 14.dp, bottom = if (callout) 6.dp else 8.dp)
    )
    if (callout) SettingsNote(text = description.orEmpty(), tone = tone)
}

/** A line of help text under a row or group; [tone] colours warnings and errors. */
@Composable
internal fun SettingsNote(
    text: String,
    modifier: Modifier = Modifier,
    tone: SettingsNoteTone = SettingsNoteTone.Info
) {
    // A callout, not loose text: tinted by [tone] and fully rounded wherever it sits (a note of
    // its own, never half a group row), its text where the rows' text starts.
    val colors = FranklinTheme.colors
    Row(
        modifier = modifier
            .settingsGroupBreak()
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(FranklinShapes.CardRadius))
            .background(
                when (tone) {
                    SettingsNoteTone.Info -> colors.infoSurface
                    SettingsNoteTone.Warning -> colors.warningSurface
                    SettingsNoteTone.Danger -> colors.errorSurface
                }
            )
            .padding(start = 18.dp + LocalSettingsRowIndent.current, end = 18.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = when (tone) {
                SettingsNoteTone.Info -> Icons.Outlined.Info
                SettingsNoteTone.Warning, SettingsNoteTone.Danger -> Icons.Outlined.WarningAmber
            },
            contentDescription = null,
            tint = when (tone) {
                SettingsNoteTone.Info -> colors.info
                SettingsNoteTone.Warning -> colors.warning
                SettingsNoteTone.Danger -> colors.error
            },
            modifier = Modifier
                .padding(top = 1.dp)
                .size(15.dp)
        )
        Text(
            text = text,
            style = SettingsHeadingDescription,
            color = if (tone == SettingsNoteTone.Info) colors.onSurface.copy(alpha = 0.82f) else tone.color()
        )
    }
}

/** "Reset to defaults" and the like: a button on its own. */
@Composable
internal fun SettingsResetButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {}
) {
    FranklinConnectedButton(
        text = text,
        position = FranklinShapes.GroupPosition.Single,
        onClick = onClick,
        leadingIcon = Icons.Default.RestartAlt,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocused() }
    )
}
