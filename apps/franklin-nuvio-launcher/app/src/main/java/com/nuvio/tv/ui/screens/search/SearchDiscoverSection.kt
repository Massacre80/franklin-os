package com.nuvio.tv.ui.screens.search

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import com.jio.franklin.ui.components.FranklinDropdownOption
import com.jio.franklin.ui.components.FranklinFilterDropdown
import com.jio.franklin.ui.components.FranklinPosterAspect
import com.jio.franklin.ui.components.FranklinPosterCard
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.home.HeroBackdropState

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import com.nuvio.tv.ui.util.RtlKeyUtils
import com.nuvio.tv.ui.util.contentTextDirection
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.LocalCardDepthStyle
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.components.nuvioCardDepth
import com.nuvio.tv.domain.model.CardDepthSurface
import com.nuvio.tv.ui.util.dpadVerticalFastScroll
import com.nuvio.tv.ui.util.formatAddonTypeLabel
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DiscoverSection(
    uiState: SearchUiState,
    watchedMovieIds: Set<String> = emptySet(),
    watchedSeriesIds: Set<String> = emptySet(),
    focusResults: Boolean,
    showBuiltInHeader: Boolean = true,
    firstItemFocusRequester: FocusRequester,
    focusedItemIndex: Int,
    shouldRestoreFocusedItem: Boolean,
    blockFilterFocus: Boolean = false,
    onRestoreFocusedItemHandled: () -> Unit,
    onNavigateToDetail: (String, String, String) -> Unit,
    onDiscoverItemFocused: (Int) -> Unit,
    onSelectType: (String) -> Unit,
    onSelectCatalog: (String) -> Unit,
    onSelectGenre: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onItemLongPress: (MetaPreview, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val selectedCatalog = uiState.discoverCatalogs.firstOrNull { it.key == uiState.selectedDiscoverCatalogKey }
    // Addon is a view filter over the catalogs (every catalog carries its addon), so it narrows the
    // Type and Catalog menus without a ViewModel round trip. null = all addons.
    var addonFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val addons = remember(uiState.discoverCatalogs) {
        uiState.discoverCatalogs.distinctBy { it.addonId }.map { it.addonId to it.addonName }
    }
    val scopedCatalogs = uiState.discoverCatalogs.filter { addonFilter == null || it.addonId == addonFilter }
    val filteredCatalogs = scopedCatalogs.filter { it.type == uiState.selectedDiscoverType }
    val genres = selectedCatalog?.genres.orEmpty()
    var expandedPicker by remember { mutableStateOf<String?>(null) }
    val filterFocusRequester = remember { FocusRequester() }
    var gridHasFocus by remember { mutableStateOf(false) }

    androidx.activity.compose.BackHandler(enabled = gridHasFocus) {
        try { filterFocusRequester.requestFocus() } catch (_: Exception) {}
    }

    val localContext = LocalContext.current
    fun localizedTypeLabel(type: String): String = localizedContentType(localContext, type)

    val availableTypes = scopedCatalogs.map { it.type }.distinct()
    val selectedTypeLabel = localizedTypeLabel(uiState.selectedDiscoverType)
    val selectedCatalogLabel = selectedCatalog?.catalogName ?: stringResource(R.string.discover_select_catalog)
    val selectedGenreLabel = uiState.selectedDiscoverGenre?.let { localizedGenreLabel(it) } ?: stringResource(R.string.discover_genre_default)
    val allAddonsLabel = stringResource(R.string.discover_addon_all)
    val pillFocus = Modifier.focusProperties { canFocus = !blockFilterFocus }
    fun toggle(name: String): (Boolean) -> Unit = { open -> expandedPicker = if (open) name else null }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = com.jio.franklin.ui.theme.FranklinLayout.ScreenMarginHorizontal),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showBuiltInHeader) {
            Text(
                text = stringResource(R.string.discover_title),
                style = FranklinTheme.typography.screenTitle,
                color = FranklinTheme.colors.onSurface
            )
        }

        // Paper Discover: one slim row of filter pills, the source summary at the right end.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (addons.isNotEmpty()) {
                FranklinFilterDropdown(
                    label = stringResource(R.string.discover_filter_addon),
                    value = addons.firstOrNull { it.first == addonFilter }?.second ?: allAddonsLabel,
                    options = buildList {
                        add(FranklinDropdownOption(allAddonsLabel, ALL_ADDONS, trailing = uiState.discoverCatalogs.size.toString()))
                        addons.forEach { (id, name) ->
                            add(FranklinDropdownOption(name, id, trailing = uiState.discoverCatalogs.count { it.addonId == id }.toString()))
                        }
                    },
                    selectedValue = addonFilter ?: ALL_ADDONS,
                    expanded = expandedPicker == "addon",
                    onExpandedChange = toggle("addon"),
                    onSelect = { option ->
                        val id = option.value.takeUnless { it == ALL_ADDONS }
                        addonFilter = id
                        if (id != null && selectedCatalog?.addonId != id) {
                            val inAddon = uiState.discoverCatalogs.filter { it.addonId == id }
                            (inAddon.firstOrNull { it.type == uiState.selectedDiscoverType } ?: inAddon.firstOrNull())
                                ?.let { onSelectCatalog(it.key) }
                        }
                    },
                    modifier = pillFocus.focusRequester(filterFocusRequester)
                )
            }
            FranklinFilterDropdown(
                label = stringResource(R.string.discover_filter_type),
                value = selectedTypeLabel,
                options = availableTypes.map { FranklinDropdownOption(localizedTypeLabel(it), it) },
                selectedValue = uiState.selectedDiscoverType,
                expanded = expandedPicker == "type",
                onExpandedChange = toggle("type"),
                onSelect = { option -> onSelectType(option.value) },
                modifier = if (addons.isNotEmpty()) pillFocus else pillFocus.focusRequester(filterFocusRequester)
            )
            FranklinFilterDropdown(
                label = stringResource(R.string.discover_filter_catalog),
                value = selectedCatalogLabel,
                // With several addons, each catalog row names its addon (two "Popular"s are told apart).
                options = filteredCatalogs.map {
                    FranklinDropdownOption(it.catalogName, it.key, trailing = it.addonName.takeIf { addonFilter == null && addons.size > 1 })
                },
                selectedValue = uiState.selectedDiscoverCatalogKey,
                expanded = expandedPicker == "catalog",
                onExpandedChange = toggle("catalog"),
                onSelect = { option -> onSelectCatalog(option.value) },
                modifier = pillFocus
            )
            if (genres.isNotEmpty()) {
                FranklinFilterDropdown(
                    label = stringResource(R.string.discover_filter_genre),
                    value = selectedGenreLabel,
                    options = buildList {
                        add(FranklinDropdownOption(stringResource(R.string.discover_genre_default), DEFAULT_GENRE))
                        addAll(genres.map { FranklinDropdownOption(localizedGenreLabel(it), it) })
                    },
                    selectedValue = uiState.selectedDiscoverGenre ?: DEFAULT_GENRE,
                    expanded = expandedPicker == "genre",
                    onExpandedChange = toggle("genre"),
                    onSelect = { option -> onSelectGenre(option.value.takeUnless { it == DEFAULT_GENRE }) },
                    modifier = pillFocus
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            selectedCatalog?.let { catalog ->
                Text(
                    text = buildAnnotatedString {
                        append(catalog.addonName)
                        if (addons.isNotEmpty()) {
                            withStyle(SpanStyle(color = FranklinTheme.colors.onSurfaceMuted)) {
                                append(" · ")
                                append(pluralStringResource(R.plurals.discover_source_addon_count, addons.size, addons.size))
                            }
                        }
                    },
                    style = FranklinTheme.typography.caption,
                    color = FranklinTheme.colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        when {
            uiState.discoverLoading && uiState.discoverResults.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 28.dp, bottom = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LoadingIndicator()
                }
            }

            uiState.discoverResults.isNotEmpty() -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Paper: catalog name on the left, the focused title's details on the right.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedCatalog?.catalogName.orEmpty(),
                        style = FranklinTheme.typography.sidebarLabel.copy(fontWeight = FontWeight.SemiBold),
                        color = FranklinTheme.colors.onSurface,
                        maxLines = 1
                    )
                    val focusedItem = uiState.discoverResults.getOrNull(focusedItemIndex)?.takeIf { gridHasFocus }
                    if (focusedItem != null) {
                        Text(
                            text = listOfNotNull(focusedItem.name, focusedItem.runtime?.takeIf { it.isNotBlank() })
                                .joinToString(" · "),
                            style = FranklinTheme.typography.caption,
                            color = FranklinTheme.colors.onSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(modifier = Modifier.onFocusChanged { gridHasFocus = it.hasFocus }) {
                DiscoverGrid(
                    items = uiState.discoverResults,
                    watchedMovieIds = watchedMovieIds,
                    watchedSeriesIds = watchedSeriesIds,
                    focusResults = focusResults,
                    firstItemFocusRequester = firstItemFocusRequester,
                    focusedItemIndex = focusedItemIndex,
                    shouldRestoreFocusedItem = shouldRestoreFocusedItem,
                    onRestoreFocusedItemHandled = onRestoreFocusedItemHandled,
                    onItemFocused = onDiscoverItemFocused,
                    pendingCount = uiState.pendingDiscoverResults.size,
                    canLoadMore = uiState.discoverHasMore,
                    isLoadingMore = uiState.discoverLoadingMore,
                    onLoadMore = onLoadMore,
                    onItemClick = { _, item ->
                        HeroBackdropState.update(item.backdropUrl)
                        onNavigateToDetail(
                            item.id,
                            item.apiType,
                            selectedCatalog?.addonBaseUrl ?: ""
                        )
                    },
                    onItemLongPress = { item ->
                        onItemLongPress(item, selectedCatalog?.addonBaseUrl ?: "")
                    },
                    filterKey = "${uiState.selectedDiscoverType}|${uiState.selectedDiscoverCatalogKey}|${uiState.selectedDiscoverGenre}"
                )
                }
                }
            }

            uiState.discoverInitialized && selectedCatalog == null -> {
                EmptyScreenState(
                    title = stringResource(R.string.discover_empty_no_catalog_title),
                    subtitle = stringResource(R.string.discover_empty_no_catalog_subtitle),
                    icon = Icons.Default.Search
                )
            }

            uiState.discoverInitialized && !uiState.discoverLoading && selectedCatalog != null -> {
                EmptyScreenState(
                    title = stringResource(R.string.discover_empty_no_content_title),
                    subtitle = stringResource(R.string.discover_empty_no_content_subtitle),
                    icon = Icons.Default.Search
                )
            }
        }
    }
}

private const val ALL_ADDONS = "__all__"
private const val DEFAULT_GENRE = "__default__"

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun DiscoverGrid(
    items: List<MetaPreview>,
    watchedMovieIds: Set<String> = emptySet(),
    watchedSeriesIds: Set<String> = emptySet(),
    focusResults: Boolean,
    firstItemFocusRequester: FocusRequester,
    focusedItemIndex: Int,
    shouldRestoreFocusedItem: Boolean,
    onRestoreFocusedItemHandled: () -> Unit,
    onItemFocused: (Int) -> Unit,
    pendingCount: Int,
    canLoadMore: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    onItemClick: (Int, MetaPreview) -> Unit,
    onItemLongPress: (MetaPreview) -> Unit = {},
    filterKey: String = ""
) {
    val context = LocalContext.current
    val restoreFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var pendingFocusOnNewItemIndex by remember { mutableStateOf<Int?>(null) }

    // Scroll to top only when the filter combination actually changes (not on initial composition / back navigation).
    var previousFilterKey by remember { mutableStateOf(filterKey) }
    LaunchedEffect(filterKey) {
        if (filterKey != previousFilterKey) {
            gridState.scrollToItem(0, 0)
            previousFilterKey = filterKey
        }
    }
    var localRestoreFocusedItemIndex by remember { mutableStateOf(-1) }
    var localShouldRestoreFocusedItem by remember { mutableStateOf(false) }
    val effectiveFocusedItemIndex = if (localShouldRestoreFocusedItem) {
        localRestoreFocusedItemIndex
    } else {
        focusedItemIndex
    }
    val effectiveShouldRestoreFocusedItem = shouldRestoreFocusedItem || localShouldRestoreFocusedItem
    // The grid items read these through State: focusedItemIndex changes on every D-pad step, and a
    // plain Int captured by the item lambda gave the grid a new item lambda each step, which
    // recomposed every visible tile (24+) instead of none.
    val restoreTargetState = rememberUpdatedState(
        if (effectiveShouldRestoreFocusedItem) effectiveFocusedItemIndex else -1
    )
    val currentOnItemFocused by rememberUpdatedState(onItemFocused)
    val currentOnItemClick by rememberUpdatedState(onItemClick)
    val currentOnItemLongPress by rememberUpdatedState(onItemLongPress)
    val actionType = when {
        pendingCount > 0 -> DiscoverGridAction.ShowMore
        isLoadingMore -> DiscoverGridAction.Loading
        canLoadMore -> DiscoverGridAction.LoadMore
        else -> DiscoverGridAction.None
    }
    val totalCells = items.size + if (actionType != DiscoverGridAction.None) 1 else 0
    val hasActionCell = actionType != DiscoverGridAction.None

    // Tile shape follows the catalog (Stremio posterShape) or the landscape-poster setting:
    // portrait 2:3 in six columns (Paper Discover), landscape 16:9 in four, square in six.
    val globalLandscape = com.nuvio.tv.ui.components.LocalLandscapePosterMode.current
    val gridShape = when {
        globalLandscape -> PosterShape.LANDSCAPE
        else -> items.firstOrNull()?.posterShape ?: PosterShape.POSTER
    }
    val tileAspect = when (gridShape) {
        PosterShape.LANDSCAPE -> FranklinPosterAspect.Landscape
        PosterShape.SQUARE -> FranklinPosterAspect.Square
        PosterShape.POSTER -> FranklinPosterAspect.Portrait
    }
    val columns = if (gridShape == PosterShape.LANDSCAPE) 4 else 6

    LaunchedEffect(effectiveShouldRestoreFocusedItem, effectiveFocusedItemIndex, totalCells) {
        if (!effectiveShouldRestoreFocusedItem) return@LaunchedEffect
        if (effectiveFocusedItemIndex !in 0 until totalCells) {
            if (localShouldRestoreFocusedItem) {
                localShouldRestoreFocusedItem = false
                localRestoreFocusedItemIndex = -1
            } else {
                onRestoreFocusedItemHandled()
            }
            return@LaunchedEffect
        }
        try {
            restoreFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
        repeat(2) { withFrameNanos { } }
        try {
            restoreFocusRequester.requestFocus()
        } catch (_: Exception) {
        }
        if (localShouldRestoreFocusedItem) {
            localShouldRestoreFocusedItem = false
            localRestoreFocusedItemIndex = -1
        } else {
            onRestoreFocusedItemHandled()
        }
    }

    LaunchedEffect(items.size, pendingFocusOnNewItemIndex) {
        val targetIndex = pendingFocusOnNewItemIndex ?: return@LaunchedEffect
        if (items.size <= targetIndex) return@LaunchedEffect
        pendingFocusOnNewItemIndex = null
        localRestoreFocusedItemIndex = targetIndex
        localShouldRestoreFocusedItem = true
    }

    // Infinite scroll: auto-load more when the user scrolls near the end.
    val shouldAutoLoad = canLoadMore && !isLoadingMore && items.isNotEmpty()
    // Watched with snapshotFlow, not read in composition: reading firstVisibleItemIndex here
    // recomposed the whole grid on every row scrolled.
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(items.size, shouldAutoLoad) {
        if (!shouldAutoLoad) return@LaunchedEffect
        val threshold = items.size - 6
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { lastVisible ->
                if (lastVisible >= threshold) currentOnLoadMore()
            }
    }

    // Per-item FocusRequesters for focusRestorer on the grid.
    // Pre-create the requester for the focused item so focusRestorer can use it
    // even before the grid items are composed (first return from navigation).
    val itemFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val focusedItemRequester = remember(focusedItemIndex) {
        itemFocusRequesters.getOrPut(focusedItemIndex) { FocusRequester() }
    }

    // Column the user was navigating in at the moment fast-scroll engaged.
    // Captured on drag-start (see onFastScrollingChanged below) because the
    // originally-focused card will have scrolled out of visibleItemsInfo by
    // the time landing runs — looking it up at landing time is unreliable
    // and was causing focus to jump to a different column after long drags.
    var fastScrollStartColumn by remember { mutableStateOf<Int?>(null) }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(columns),
        modifier = Modifier.fillMaxSize()
            .focusRestorer { focusedItemRequester }
            .dpadVerticalFastScroll(
                scrollableState = gridState,
                onFastScrollingChanged = { active ->
                    // Only snapshot on drag-start. The modifier fires
                    // active=false BEFORE it calls resolveVerticalLanding,
                    // so clearing here would wipe the column right before
                    // landing reads it. Next drag-start will overwrite.
                    if (active) {
                        fastScrollStartColumn = gridState.layoutInfo
                            .visibleItemsInfo
                            .firstOrNull { it.index == focusedItemIndex }
                            ?.column
                    }
                },
                resolveVerticalLanding = { sign ->
                    // Keep the user on the column they were navigating in
                    // so fast-scroll feels like a single vertical strip,
                    // not a teleport to an arbitrary cell in the viewport.
                    // Exclude the action (Load More / Loading) cell up front
                    // — it lives at index == items.size and when items.size
                    // % columns == 0 it lands at column 0 of a brand-new
                    // tail row, which would otherwise hijack every column-0
                    // landing and bounce focus to the last content cell.
                    val contentVisible = gridState.layoutInfo.visibleItemsInfo
                        .filter { it.index < items.size }
                    if (contentVisible.isEmpty()) {
                        null
                    } else {
                        val col = fastScrollStartColumn
                        val sameColumn = if (col != null) {
                            contentVisible.filter { it.column == col }
                        } else {
                            emptyList()
                        }
                        val target = when {
                            sameColumn.isNotEmpty() && sign > 0 -> sameColumn.last()
                            sameColumn.isNotEmpty() && sign < 0 -> sameColumn.first()
                            sign > 0 -> contentVisible.last()
                            else -> contentVisible.first()
                        }
                        val requester = itemFocusRequesters[target.index]
                        runCatching { requester?.requestFocus() }
                        null // Discover uses imperative requestFocus for now
                    }
                }
            ),
        contentPadding = PaddingValues(bottom = NuvioTheme.spacing.xxl),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(
            items = items,
            key = { index, item -> item.id.ifEmpty { "discover_$index" } },
            contentType = { _, _ -> "content_card" }
        ) { index, item ->
            val itemFocusReq = remember(index) { itemFocusRequesters.getOrPut(index) { FocusRequester() } }
            val focusReq = when {
                index == restoreTargetState.value -> restoreFocusRequester
                focusResults && index == 0 -> firstItemFocusRequester
                else -> itemFocusReq
            }
            val watched = run {
                val isSeries = item.apiType.equals("series", ignoreCase = true) || item.apiType.equals("tv", ignoreCase = true)
                if (isSeries) item.id in watchedSeriesIds else item.id in watchedMovieIds
            }
            val imageUrl = if (gridShape == PosterShape.LANDSCAPE) {
                item.landscapePoster ?: item.background ?: item.poster
            } else {
                item.poster
            }
            FranklinPosterCard(
                title = item.name,
                // Paper poster tile: "year · type" under the title, maturity and IMDb chips on top.
                caption = listOfNotNull(
                    item.releaseInfo?.takeIf { it.isNotBlank() },
                    localizedContentType(context, item.apiType).takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                tag = item.ageRating?.takeIf { it.isNotBlank() }?.uppercase(java.util.Locale.ROOT),
                rating = item.imdbRating?.takeIf { it > 0f }?.let { String.format(java.util.Locale.ROOT, "%.1f", it) },
                aspectRatio = tileAspect,
                onClick = { currentOnItemClick(index, item) },
                onLongClick = { currentOnItemLongPress(item) },
                modifier = Modifier
                    .focusRequester(focusReq)
                    .onFocusChanged { if (it.isFocused) currentOnItemFocused(index) },
                badge = if (watched) {
                    { DiscoverWatchedBadge() }
                } else null
            ) {
                // Hardware bitmap (no RenderThread texture upload while the grid scrolls) decoded
                // at tile size (~282x423 px portrait, ~420x236 landscape) instead of the source size.
                val request = remember(imageUrl, gridShape) {
                    ImageRequest.Builder(context)
                        .data(imageUrl)
                        .apply {
                            if (gridShape == PosterShape.LANDSCAPE) size(480, 270) else size(300, 450)
                        }
                        .precision(Precision.INEXACT)
                        .allowHardware(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (hasActionCell) {
            item(
                key = "discover_action",
                contentType = "action_card"
            ) {
                val actionIndex = items.size
                val focusReq = when {
                    effectiveShouldRestoreFocusedItem && actionIndex == effectiveFocusedItemIndex -> restoreFocusRequester
                    focusResults && items.isEmpty() -> firstItemFocusRequester
                    else -> null
                }
                DiscoverActionCard(
                    actionType = actionType,
                    aspectRatio = tileAspect,
                    focusRequester = focusReq,
                    onFocused = { onItemFocused(actionIndex) },
                    onClick = {
                        when (actionType) {
                            DiscoverGridAction.ShowMore -> {
                                pendingFocusOnNewItemIndex = items.size
                                onLoadMore()
                            }
                            DiscoverGridAction.LoadMore -> {
                                pendingFocusOnNewItemIndex = items.size
                                onLoadMore()
                            }
                            DiscoverGridAction.Loading -> Unit
                            DiscoverGridAction.None -> Unit
                        }
                    }
                )
            }
        }
    }
}

private sealed class DiscoverGridAction {
    object None : DiscoverGridAction()
    object ShowMore : DiscoverGridAction()
    object LoadMore : DiscoverGridAction()
    object Loading : DiscoverGridAction()
}

@OptIn(ExperimentalTvMaterial3Api::class)
/** "Watched" mark on a Discover tile. */
@Composable
private fun DiscoverWatchedBadge() {
    Box(
        modifier = Modifier
            .size(20.dp)
            .background(FranklinTheme.colors.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = FranklinHugeIcons.Check,
            contentDescription = null,
            tint = FranklinTheme.colors.onPrimary,
            modifier = Modifier.size(12.dp)
        )
    }
}

/** "Load more" / loading tile at the end of the grid, the same size and focus as a poster. */
@Composable
private fun DiscoverActionCard(
    actionType: DiscoverGridAction,
    aspectRatio: Float,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    val title = when (actionType) {
        DiscoverGridAction.ShowMore -> stringResource(R.string.discover_load_more)
        DiscoverGridAction.LoadMore -> stringResource(R.string.discover_load_more)
        DiscoverGridAction.Loading -> stringResource(R.string.discover_loading)
        DiscoverGridAction.None -> ""
    }
    val endKey = RtlKeyUtils.endDpadKey(
        androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    )
    val colors = FranklinTheme.colors
    androidx.tv.material3.Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .focusProperties { canFocus = actionType != DiscoverGridAction.Loading }
            .onPreviewKeyEvent { event ->
                actionType != DiscoverGridAction.None &&
                    event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN &&
                    event.nativeKeyEvent.keyCode == endKey
            }
            .onFocusChanged { state -> if (state.isFocused) onFocused() }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(FranklinShapes.MediaCard),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = colors.surfaceContainer,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.surfaceContainerHigh,
            focusedContentColor = colors.onSurface,
        ),
        border = androidx.tv.material3.ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.outline)),
            focusedBorder = Border(BorderStroke(2.dp, colors.primary)),
        ),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (actionType == DiscoverGridAction.Loading) {
                LoadingIndicator()
            } else {
                Text(
                    text = title,
                    style = FranklinTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

}
