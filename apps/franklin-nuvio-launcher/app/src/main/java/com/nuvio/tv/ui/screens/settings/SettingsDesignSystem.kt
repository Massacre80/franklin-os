@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.annotation.RawRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinChip
import com.jio.franklin.ui.components.FranklinChoiceRow
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.components.FranklinDialog
import com.jio.franklin.ui.components.FranklinDialogDefaults
import com.jio.franklin.ui.components.FranklinM3eSwitch
import com.jio.franklin.ui.components.FranklinSection
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.theme.FranklinLayout
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.util.rememberRawSvgPainter

/*
 * Settings building blocks, all drawn by the Franklin design system (tv-ui/core-ui):
 * - a group of rows is a [FranklinSection] (label, rows 2dp apart, 20dp outer corners);
 * - a row is a [FranklinSettingRow] (white fill on focus, no ring, no scale);
 * - a choice list is a [FranklinDialog] of [FranklinChoiceRow]s;
 * - buttons are [FranklinConnectedButton]s in a [FranklinButtonGroup].
 * Content screens use only these, so they pick up the design system without styling of their own.
 */

/**
 * Where the next row sits: inside a [SettingsGroupCard] every row is a middle row and the group
 * clips the outer corners of the first and last; outside one a row stands alone.
 */
private val LocalSettingsRowPosition = staticCompositionLocalOf { FranklinShapes.GroupPosition.Single }

/** The position a settings row takes where it is composed (grouped or on its own). */
@Composable
internal fun settingsRowPosition(): FranklinShapes.GroupPosition = LocalSettingsRowPosition.current

/**
 * How much further in a row's text starts: set by [SettingsAccordion] on the rows it opens
 * (Paper "child rows", text at 36 instead of 18). The row's fill stays full width.
 */
internal val LocalSettingsRowIndent = staticCompositionLocalOf { 0.dp }

/** Gap [FranklinSettingRow] puts between its leading slot and its text. */
private val SettingsRowLeadingGap = 12.dp

/** [leading] behind the row's indent; with no indent, [leading] as it is. */
@Composable
internal fun settingsIndented(leading: (@Composable (Boolean) -> Unit)?): (@Composable (Boolean) -> Unit)? {
    val indent = LocalSettingsRowIndent.current
    if (indent <= 0.dp) return leading
    return { focused ->
        // The row's own gap follows the spacer, so text (or the icon) lands at the indent.
        Spacer(Modifier.width(indent - SettingsRowLeadingGap))
        leading?.invoke(focused)
    }
}

/**
 * Marks a row that holds several options side by side. Without it, moving into the row uses a
 * geometric search and lands on whichever option sits nearest the full width row above, which is
 * the middle one. With it, coming back to the row takes the option last used, and anything else
 * takes [fallbackOption], which callers point at the first option.
 *
 * The fallback has to be named. Left at the default it hands the choice back to the same geometric
 * search, which puts focus in the middle again.
 */
internal fun Modifier.settingsOptionRow(fallbackOption: FocusRequester): Modifier = this
    .focusRestorer(fallbackOption)
    .focusGroup()

internal object SettingsTestTags {
    const val ROW_ICON = "settings_row_icon"
}

internal data class SettingsPickerOption<T>(
    val value: T,
    val title: String,
    val description: String? = null,
    val trailing: String? = null,
    val titleFontFamily: FontFamily? = null,
    /** Drawn before the title, e.g. a colour swatch; gets whether the row has focus. */
    val leading: (@Composable (focused: Boolean) -> Unit)? = null
)

/**
 * A settings page opened as a screen of its own (not inside the Settings tabs): the launcher's
 * screen margins, the page title and description, then [content].
 */
@Composable
internal fun SettingsStandaloneScaffold(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(FranklinLayout.screenPadding(topBar = false)),
        verticalArrangement = Arrangement.spacedBy(FranklinLayout.SectionGap)
    ) {
        SettingsDetailHeader(title = title, subtitle = subtitle)
        content()
    }
}

/**
 * Title of a settings sub-page (a page opened from a row, such as Debrid inside Integrations).
 * A section shown under the Settings tabs has no header: its tab is its title.
 */
@Composable
internal fun SettingsDetailHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = LocalSettingsDetailBack.current
) {
    if (onBack == null) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = FranklinTheme.typography.headline,
                color = FranklinTheme.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = FranklinTheme.typography.body,
                    color = FranklinTheme.colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }
    // A page opened from a row (Paper `04 · TV Settings` sub-page): its title is the back pill,
    // the same button as Settings' own, and the description sits under it on the headings' edge.
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        com.jio.franklin.ui.components.FranklinBarButton(
            text = title,
            leadingIcon = com.jio.franklin.ui.icons.FranklinSettingsIcons.Back,
            onClick = onBack
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = FranklinTheme.typography.body,
                color = FranklinTheme.colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

/** Set by a page that opens sub-pages: where their header's back pill goes. */
internal val LocalSettingsDetailBack = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * A group of settings rows ([FranklinSection]): an optional label and description, then the rows
 * 2dp apart in one grouped list whose outer corners are [FranklinShapes.CardRadius].
 */
@Composable
internal fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    shape: Shape = RoundedCornerShape(FranklinShapes.CardRadius),
    trailing: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    FranklinSection(title = "", modifier = modifier) {
        // The heading is the settings one (SettingsHeading), not FranklinSection's 11sp label,
        // so group titles, their descriptions and sub-headings share one size and left edge.
        if (!title.isNullOrBlank()) {
            // A little air between the heading block and its rows (FranklinSection's 6dp + 4dp).
            SettingsHeading(title = title, description = subtitle, trailing = trailing, group = true, modifier = Modifier.padding(bottom = 4.dp))
        } else if (!subtitle.isNullOrBlank()) {
            SettingsNote(text = subtitle)
        }
        val breaks = remember { SettingsGroupBreaks() }
        val runRadius = with(androidx.compose.ui.platform.LocalDensity.current) { FranklinShapes.CardRadius.toPx() }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .onPlaced { breaks.group = it }
                // A sub-heading or note splits the rows into runs; each run rounds its own ends
                // like a group of its own, so no block is left half rounded.
                .drawWithContent {
                    @Suppress("UNUSED_VARIABLE") val moved = breaks.moved // redraw as marks move
                    val group = breaks.group
                    val spans = if (group == null || !group.isAttached) emptyList() else breaks.marks.values
                        .filter { it.isAttached }
                        .map { mark ->
                            val y = group.localPositionOf(mark, androidx.compose.ui.geometry.Offset.Zero).y
                            y..(y + mark.size.height)
                        }
                        .sortedBy { it.start }
                    if (spans.isEmpty()) {
                        drawContent()
                    } else {
                        val path = androidx.compose.ui.graphics.Path()
                        var top = 0f
                        var roundTop = false
                        val gap = 2.dp.toPx()
                        fun run(end: Float, roundBottom: Boolean) {
                            // Round at the rows themselves, not at the 2dp gaps around a break.
                            val top = if (roundTop) top + gap else top
                            val bottom = if (roundBottom) end - gap else end
                            if (bottom <= top) return
                            val t = if (roundTop) runRadius else 0f
                            val b = if (roundBottom) runRadius else 0f
                            path.addRoundRect(
                                androidx.compose.ui.geometry.RoundRect(
                                    left = 0f, top = top, right = size.width, bottom = bottom,
                                    topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(t),
                                    topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(t),
                                    bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(b),
                                    bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(b)
                                )
                            )
                        }
                        spans.forEach { span ->
                            run(span.start, roundBottom = true)
                            path.addRect(androidx.compose.ui.geometry.Rect(0f, span.start, size.width, span.endInclusive))
                            top = span.endInclusive
                            roundTop = true
                        }
                        run(size.height, roundBottom = false)
                        clipPath(path) { this@drawWithContent.drawContent() }
                    }
                }
                // Rows that come and go (an accordion opening, a switch revealing its options)
                // move the rows under them instead of jumping.
                .animateContentSize(com.jio.franklin.ui.motion.FranklinMotion.defaultSpatial()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            CompositionLocalProvider(
                LocalSettingsRowPosition provides FranklinShapes.GroupPosition.Middle,
                LocalSettingsGroupBreaks provides breaks
            ) {
                content()
            }
        }
    }
}

/** Where a group's sub-headings and notes sit (in the group's own coordinates). */
internal class SettingsGroupBreaks {
    var group: androidx.compose.ui.layout.LayoutCoordinates? = null
    val marks = androidx.compose.runtime.mutableStateMapOf<Any, androidx.compose.ui.layout.LayoutCoordinates>()
    /** Bumped when a mark moves (a list scrolling inside the group), so the group redraws. */
    var moved by androidx.compose.runtime.mutableIntStateOf(0)
    val lastY = HashMap<Any, Float>()
}

internal val LocalSettingsGroupBreaks = staticCompositionLocalOf<SettingsGroupBreaks?> { null }

/**
 * Marks a sub-heading or note inside a [SettingsGroupCard]: the rows before and after it round
 * their ends at it. Outside a group it does nothing.
 */
@Composable
internal fun Modifier.settingsGroupBreak(): Modifier {
    val breaks = LocalSettingsGroupBreaks.current ?: return this
    val key = remember { Any() }
    androidx.compose.runtime.DisposableEffect(breaks, key) { onDispose { breaks.marks.remove(key) } }
    // The group works out where it is when it draws (it may not be placed yet here).
    return this.onPlaced { coords ->
        if (breaks.marks[key] !== coords) breaks.marks[key] = coords
        val group = breaks.group
        if (group != null && group.isAttached && coords.isAttached) {
            val y = group.localPositionOf(coords, androidx.compose.ui.geometry.Offset.Zero).y
            if (breaks.lastY.put(key, y) != y) breaks.moved++
        }
    }
}

/**
 * Shape of a custom row built outside [SettingsActionRow] / [SettingsToggleRow]: its place in the
 * group's connected shape ([FranklinShapes.groupedRow]).
 */
@Composable
internal fun settingsRowShape(): Shape = FranklinShapes.groupedRow(settingsRowPosition())

/** Common modifier of every settings row: focus callback, and no focus while disabled. */
internal fun Modifier.settingsRow(enabled: Boolean, onFocused: () -> Unit): Modifier = this
    .focusProperties { canFocus = enabled }
    .onFocusChanged { if (it.isFocused) onFocused() }

@Composable
private fun SettingsRowIcon(icon: ImageVector, tint: Color, enabled: Boolean) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier
            .size(18.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .testTag(SettingsTestTags.ROW_ICON)
    )
}

/**
 * Leading slot of a row: a vector icon, a raw SVG artwork (e.g. a service logo), or a status icon
 * that belongs to the title (e.g. a warning).
 */
private fun settingsLeading(
    leadingIcon: ImageVector?,
    @RawRes leadingRawIconRes: Int?,
    leadingArtworkSize: Dp,
    titleIcon: ImageVector?,
    titleIconTint: Color,
    enabled: Boolean
): (@Composable (Boolean) -> Unit)? = when {
    leadingRawIconRes != null -> { _ ->
        Image(
            painter = rememberRawSvgPainter(leadingRawIconRes, leadingArtworkSize),
            contentDescription = null,
            modifier = Modifier
                .size(leadingArtworkSize)
                .alpha(if (enabled) 1f else 0.4f),
            contentScale = ContentScale.Fit
        )
    }
    leadingIcon != null -> { focused ->
        val colors = FranklinTheme.colors
        SettingsRowIcon(leadingIcon, if (focused) colors.onPrimary else colors.onSurfaceVariant, enabled)
    }
    titleIcon != null -> { focused ->
        val tint = if (focused) FranklinTheme.colors.onPrimary else titleIconTint
        SettingsRowIcon(titleIcon, tint, enabled)
    }
    else -> null
}

private fun Color.orIfUnspecified(fallback: Color): Color = if (this != Color.Unspecified) this else fallback

/**
 * A settings row that toggles an option ([FranklinSettingRow] with a [FranklinM3eSwitch]).
 * [titleTrailingIcon] marks the option, e.g. a warning, in the row's leading slot.
 */
@Composable
internal fun SettingsToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    enabled: Boolean = true,
    titleTrailingIcon: ImageVector? = null,
    titleTrailingIconTint: Color = Color.Unspecified,
    leadingIcon: ImageVector? = null
) {
    FranklinSettingRow(
        title = title,
        subtitle = subtitle?.takeIf { it.isNotBlank() },
        position = settingsRowPosition(),
        onClick = { if (enabled) onToggle() },
        enabled = enabled,
        showChevron = false,
        leadingContent = settingsIndented(settingsLeading(
            leadingIcon = leadingIcon,
            leadingRawIconRes = null,
            leadingArtworkSize = 18.dp,
            titleIcon = titleTrailingIcon,
            titleIconTint = titleTrailingIconTint.orIfUnspecified(FranklinTheme.colors.warning),
            enabled = enabled
        )),
        trailingContent = { focused ->
            FranklinM3eSwitch(
                checked = checked,
                inverted = focused,
                modifier = Modifier.alpha(if (enabled) 1f else 0.4f)
            )
        },
        modifier = modifier
            .settingsRow(enabled, onFocused)
            .semantics {
                if (!enabled) disabled()
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            }
    )
}

/**
 * A settings row that opens something or shows a value ([FranklinSettingRow]): chevron by
 * default, or [trailingIcon] (e.g. an expand arrow). [valueColor] tints the value, e.g. a status.
 */
@Composable
internal fun SettingsActionRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    enabled: Boolean = true,
    trailingIcon: ImageVector? = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    titleTrailingIcon: ImageVector? = null,
    titleTrailingIconTint: Color = Color.Unspecified,
    leadingIcon: ImageVector? = null,
    @RawRes leadingRawIconRes: Int? = null,
    leadingArtworkSize: Dp = 20.dp,
    valueColor: Color = Color.Unspecified
) {
    val colors = FranklinTheme.colors
    val shownValue = value?.takeIf { it.isNotBlank() }
    val customTrailing = trailingIcon != null && trailingIcon != Icons.AutoMirrored.Filled.KeyboardArrowRight
    val customValue = shownValue != null && valueColor != Color.Unspecified
    FranklinSettingRow(
        title = title,
        subtitle = subtitle?.takeIf { it.isNotBlank() },
        value = shownValue.takeUnless { customValue },
        position = settingsRowPosition(),
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        showChevron = trailingIcon != null,
        leadingContent = settingsIndented(settingsLeading(
            leadingIcon = leadingIcon,
            leadingRawIconRes = leadingRawIconRes,
            leadingArtworkSize = leadingArtworkSize,
            titleIcon = titleTrailingIcon,
            titleIconTint = titleTrailingIconTint.orIfUnspecified(colors.warning),
            enabled = enabled
        )),
        trailingContent = if (customTrailing || customValue) {
            { focused ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (customValue && shownValue != null) {
                        Text(
                            text = shownValue,
                            style = FranklinTheme.typography.body,
                            color = if (focused) colors.onPrimary else valueColor,
                            textAlign = TextAlign.End,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (trailingIcon != null) {
                        Icon(
                            imageVector = trailingIcon,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = if (focused) colors.onPrimary else colors.onSurfaceMuted
                        )
                    }
                }
            }
        } else {
            null
        },
        modifier = modifier
            .settingsRow(enabled, onFocused)
            .semantics {
                if (!enabled) disabled()
                role = Role.Button
            }
    )
}

/**
 * Pick one option from a list: a [FranklinDialog] of [FranklinChoiceRow]s, focus on the current
 * choice. Picking closes nothing by itself; [onOptionSelected] decides.
 */
@Composable
internal fun <T> SettingsSingleChoiceDialog(
    title: String,
    options: List<SettingsPickerOption<T>>,
    selectedValue: T,
    onOptionSelected: (T) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    width: Dp = FranklinDialogDefaults.Width,
    maxHeight: Dp = 320.dp
) {
    val focusRequester = remember { FocusRequester() }
    val focusedIndex = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = focusedIndex)

    LaunchedEffect(focusedIndex) {
        focusRequester.requestFocusAfterFrames()
    }

    FranklinDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        width = width,
        contentInset = 0.dp,
        suppressFirstKeyUp = false
    ) {
        AmbientDialogEffect(onDismiss)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(
                items = options,
                key = { index, option -> "$index-${option.value}" }
            ) { index, option ->
                FranklinChoiceRow(
                    title = option.title,
                    subtitle = option.description,
                    trailingText = option.trailing,
                    selected = option.value == selectedValue,
                    position = FranklinShapes.groupPosition(index, options.size),
                    titleStyle = option.titleFontFamily?.let { FranklinTheme.typography.rowTitle.copy(fontFamily = it) },
                    leadingContent = option.leading,
                    onClick = { onOptionSelected(option.value) },
                    modifier = if (index == focusedIndex) Modifier.focusRequester(focusRequester) else Modifier
                )
            }
        }
    }
}

/**
 * Pick several options: a [FranklinDialog] of checkbox [FranklinChoiceRow]s and Clear / Save
 * buttons. [maxSelections] caps how many can be on at once.
 */
@Composable
internal fun <T> SettingsMultiChoiceDialog(
    title: String,
    options: List<SettingsPickerOption<T>>,
    selectedValues: List<T>,
    onValuesSelected: (List<T>) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    width: Dp = 520.dp,
    maxHeight: Dp = 420.dp,
    maxSelections: Int? = null
) {
    val focusRequester = remember { FocusRequester() }
    val selected = remember(selectedValues) { mutableStateListOf<T>().also { it.addAll(selectedValues) } }
    val firstSelectedIndex = options.indexOfFirst { option -> selectedValues.contains(option.value) }
        .coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = firstSelectedIndex)

    LaunchedEffect(firstSelectedIndex) {
        focusRequester.requestFocusAfterFrames()
    }

    FranklinDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        width = width,
        contentInset = 0.dp,
        suppressFirstKeyUp = false
    ) {
        AmbientDialogEffect(onDismiss)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(
                items = options,
                key = { index, option -> "$index-${option.value}" }
            ) { index, option ->
                val isSelected = selected.contains(option.value)
                FranklinChoiceRow(
                    title = option.title,
                    subtitle = option.description,
                    trailingText = option.trailing,
                    selected = isSelected,
                    multiSelect = true,
                    position = FranklinShapes.groupPosition(index, options.size),
                    titleStyle = option.titleFontFamily?.let { FranklinTheme.typography.rowTitle.copy(fontFamily = it) },
                    onClick = {
                        if (isSelected) {
                            selected.remove(option.value)
                        } else if (maxSelections == null || selected.size < maxSelections) {
                            selected.add(option.value)
                        }
                    },
                    modifier = if (index == firstSelectedIndex) Modifier.focusRequester(focusRequester) else Modifier
                )
            }
        }
        Box(
            modifier = Modifier.padding(
                start = FranklinDialogDefaults.ContentInset,
                end = FranklinDialogDefaults.ContentInset,
                bottom = FranklinDialogDefaults.ContentInset
            )
        ) {
            SettingsDialogActionRow {
                SettingsDialogActionButton(
                    text = stringResource(R.string.action_clear),
                    onClick = { selected.clear() },
                    position = FranklinShapes.GroupPosition.First,
                    modifier = Modifier.weight(1f)
                )
                SettingsDialogActionButton(
                    text = stringResource(R.string.action_save),
                    onClick = { onValuesSelected(options.map { it.value }.filter { selected.contains(it) }) },
                    primary = true,
                    position = FranklinShapes.GroupPosition.Last,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * The buttons at the foot of a dialog: one [FranklinButtonGroup]. Give each
 * [SettingsDialogActionButton] its [FranklinShapes.GroupPosition] so the group reads as one
 * connected control (round outer ends, 6dp inner corners, 3dp gaps).
 */
@Composable
internal fun SettingsDialogActionRow(
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
    content: @Composable RowScope.() -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = horizontalAlignment.toBoxAlignment()) {
        FranklinButtonGroup(content = content)
    }
}

private fun Alignment.Horizontal.toBoxAlignment(): Alignment = when (this) {
    Alignment.Start -> Alignment.CenterStart
    Alignment.CenterHorizontally -> Alignment.Center
    else -> Alignment.CenterEnd
}

/** A dialog button ([FranklinConnectedButton]); [primary] marks the main action as selected. */
@Composable
internal fun SettingsDialogActionButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    position: FranklinShapes.GroupPosition = FranklinShapes.GroupPosition.Single,
    destructive: Boolean = false
) {
    FranklinConnectedButton(
        text = text,
        position = position,
        onClick = onClick,
        selected = primary,
        destructive = destructive,
        enabled = enabled,
        size = FranklinButtonSize.Regular,
        modifier = modifier
    )
}

/** An option chip ([FranklinChip]): a radio option, or a checkbox with [multiSelect]. */
@Composable
internal fun SettingsChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    multiSelect: Boolean = false
) {
    FranklinChip(
        label = label,
        selected = selected,
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { if (it.isFocused) onFocused() }
            .semantics {
                if (multiSelect) {
                    role = Role.Checkbox
                    toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
                } else {
                    role = Role.RadioButton
                    this.selected = selected
                }
            }
    )
}
