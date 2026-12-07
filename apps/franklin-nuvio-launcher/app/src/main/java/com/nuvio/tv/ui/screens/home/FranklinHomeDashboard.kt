package com.nuvio.tv.ui.screens.home

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.nuvio.tv.core.apps.AppTileArt
import com.nuvio.tv.core.apps.AppTileVisual
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Carousel
import androidx.tv.material3.CarouselDefaults
import androidx.tv.material3.CarouselState
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.tv.material3.rememberCarouselState
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.LocalHomeScrollToTopTrigger
import com.nuvio.tv.LocalTopBarHasFocus
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.nuvio.tv.core.launcher.WatchNextProgramItem
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.FranklinLauncherIcons
import com.nuvio.tv.ui.components.m3eConnectedButtonShape
import com.nuvio.tv.ui.theme.InterFamily
import com.nuvio.tv.ui.theme.JetBrainsMonoFamily
import com.nuvio.tv.ui.theme.NuvioPrimitives
import java.util.Locale

private val FRANKLIN_HERO_MIN_HEIGHT = 280.dp
private val FRANKLIN_HERO_MAX_HEIGHT = 338.dp

internal fun franklinHomeBringIntoViewDistance(
    offset: Float,
    size: Float,
    topMargin: Float,
    bottomMargin: Float,
): Float {
    return when {
        offset < topMargin -> offset - topMargin
        offset + size > bottomMargin -> offset - topMargin
        else -> 0f
    }
}

internal fun franklinHomeHeroHeight(screenHeightDp: Int): androidx.compose.ui.unit.Dp =
    (screenHeightDp.dp * 0.58f).coerceIn(FRANKLIN_HERO_MIN_HEIGHT, FRANKLIN_HERO_MAX_HEIGHT)

/**
 * Paper `Home · 01 Main Dashboard (M3E)` — 100% Monochrome Graphite TV Launcher UI
 * backed directly by Nuvio's live HomeViewModel, InstalledAppsViewModel, and TvProvider WatchNext.
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FranklinHomeDashboard(
    uiState: HomeUiState,
    watchNextPrograms: List<WatchNextProgramItem>,
    onNavigateToDetail: (id: String, type: String, addonBaseUrl: String) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onLaunchWatchNext: (WatchNextProgramItem) -> Unit,
    onRetryCatalogs: () -> Unit,
    appsViewModel: InstalledAppsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val heroHeight = franklinHomeHeroHeight(LocalConfiguration.current.screenHeightDp)
    val homeApps by appsViewModel.homeApps.collectAsStateWithLifecycle()
    val allApps by appsViewModel.apps.collectAsStateWithLifecycle()
    val pinnedApps = remember(homeApps, allApps) {
        if (homeApps.isNotEmpty()) homeApps else allApps.take(8)
    }

    val heroCandidates = remember(uiState.heroItems, uiState.catalogRows) {
        val base = if (uiState.heroItems.isNotEmpty()) {
            uiState.heroItems
        } else {
            uiState.catalogRows.flatMap { it.items }
        }
        base.distinctBy { it.id }.take(5)
    }

    val heroCarouselState = rememberCarouselState()
    val ambientBackdropUrl = remember { mutableStateOf<String?>(null) }
    var heroHasFocus by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val heroAtTop by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset == 0
        }
    }
    val scope = rememberCoroutineScope()
    val contentFocusRequester = LocalContentFocusRequester.current
    val topBarHasFocus = LocalTopBarHasFocus.current
    val scrollToTopTrigger = LocalHomeScrollToTopTrigger.current

    LaunchedEffect(Unit) {
        if (!topBarHasFocus) {
            repeat(2) { withFrameNanos {} }
            if (!topBarHasFocus) {
                runCatching { contentFocusRequester.requestFocus() }
            }
        }
        withFrameNanos {}
        listState.scrollToItem(0, 0)
    }

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) {
            listState.animateScrollToItem(0, 0)
        }
    }

    val homeBringIntoViewSpec = remember(listState) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                // Keep the Hero + Pinned Apps rock-solid at scroll (0,0) with zero jumping
                // when navigating between Watch Now / Details / Watchlist or visible top rows.
                if (listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0 &&
                    offset >= 0f &&
                    offset + size <= containerSize
                ) {
                    return 0f
                }
                // Leave room for the floating navigation and its row header when focused rows
                // are brought upward; otherwise D-pad scrolling can tuck the header under it.
                return franklinHomeBringIntoViewDistance(
                    offset = offset,
                    size = size,
                    topMargin = containerSize * 0.18f,
                    bottomMargin = containerSize * 0.88f,
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioPrimitives.graphiteSurface)
    ) {
        FranklinHomeAmbientBackdrop(
            backdropUrl = ambientBackdropUrl,
            heroHasFocus = heroHasFocus,
        )

    CompositionLocalProvider(LocalBringIntoViewSpec provides homeBringIntoViewSpec) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 42.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "paper_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
                    .onFocusChanged { state ->
                        val enteringHero = !heroHasFocus && state.hasFocus
                        heroHasFocus = state.hasFocus
                        if (enteringHero) {
                            ambientBackdropUrl.value = null
                            if (listState.firstVisibleItemIndex > 0 ||
                                listState.firstVisibleItemScrollOffset > 0
                            ) {
                                scope.launch { listState.animateScrollToItem(0, 0) }
                            }
                        }
                    }
            ) {
                FranklinHeroBanner(
                    items = heroCandidates,
                    carouselState = heroCarouselState,
                    autoScrollDurationMillis = if (heroAtTop && heroCandidates.size > 1) 8_000L else Long.MAX_VALUE,
                    watchNowFocusRequester = contentFocusRequester,
                    onWatchNow = { hero ->
                        if (hero != null) {
                            onNavigateToDetail(hero.id, hero.apiType, "")
                        } else {
                            onRetryCatalogs()
                        }
                    },
                    onDetails = { hero ->
                        if (hero != null) {
                            onNavigateToDetail(hero.id, hero.apiType, "")
                        } else {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    },
                    onWatchlist = { hero ->
                        if (hero != null) {
                            onNavigateToDetail(hero.id, hero.apiType, "")
                        } else {
                            onRetryCatalogs()
                        }
                    }
                )
            }
        }

        // 2. Paper Pinned Apps Row (60.dp full-width rounded-rectangle Graphite tiles)
        if (pinnedApps.isNotEmpty()) {
            item(key = "paper_pinned_apps") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FranklinRowHeader(
                        title = "Pinned Apps",
                        trailing = "${pinnedApps.size} APPS"
                    )
                    LazyRow(
                        modifier = Modifier.focusRestorer(),
                        contentPadding = PaddingValues(horizontal = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(pinnedApps, key = { it.packageName }) { app ->
                            val visual by produceState<AppTileVisual?>(initialValue = null, key1 = app.packageName) {
                                value = withContext(Dispatchers.IO) {
                                    AppTileArt.loadForegroundAndTint(context, app.packageName)
                                }
                            }
                            FranklinPinnedAppTile(
                                app = app,
                                visual = visual,
                                upFocusRequester = contentFocusRequester,
                                onFocused = { ambientBackdropUrl.value = null },
                                onClick = { appsViewModel.launch(app) }
                            )
                        }
                    }
                }
            }
        }

        // 3. Continue Watching Row (16:9 cards — merges Nuvio + TvProvider WatchNext)
        if (uiState.continueWatchingItems.isNotEmpty() || watchNextPrograms.isNotEmpty()) {
            item(key = "paper_continue_watching") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FranklinRowHeader(
                        title = "Continue Watching",
                        trailing = "Nuvio Sync"
                    )
                    LazyRow(
                        modifier = Modifier.focusRestorer(),
                        contentPadding = PaddingValues(horizontal = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(uiState.continueWatchingItems, key = { item ->
                            when (item) {
                                is ContinueWatchingItem.InProgress -> "cw_${item.progress.contentId}_${item.progress.videoId}"
                                is ContinueWatchingItem.NextUp -> "nu_${item.info.contentId}_${item.info.videoId}"
                            }
                        }) { item ->
                            FranklinContinueWatchingCard(
                                item = item,
                                onFocused = { ambientBackdropUrl.value = it },
                                onClick = { onContinueWatchingClick(item) }
                            )
                        }
                        items(watchNextPrograms, key = { "wn_${it.id}" }) { program ->
                            FranklinWatchNextCard(
                                program = program,
                                onFocused = { ambientBackdropUrl.value = it },
                                onClick = { onLaunchWatchNext(program) }
                            )
                        }
                    }
                }
            }
        }

        // 3b. Live Now / IPTV Row (auto-hides if no IPTV playlist configured)
        item(key = "paper_live_now") {
            com.nuvio.tv.livetv.home.LiveTvHomeRow(
                hideUnlessFocused = false,
                above = false,
                startPadding = 32.dp,
                titleStyle = TextStyle(
                    fontFamily = InterFamily,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NuvioPrimitives.graphitePrimary
                )
            )
        }

        // 4. Live Stremio / Nuvio Catalog Rows (respects Landscape vs Portrait poster preference)
        items(
            items = uiState.catalogRows.filter { it.items.isNotEmpty() },
            key = { "${it.addonId}_${it.apiType}_${it.catalogId}" }
        ) { row ->
            FranklinCatalogRowSection(
                row = row,
                useLandscapePosters = uiState.modernLandscapePostersEnabled,
                posterWidthDp = uiState.posterCardWidthDp,
                cornerRadiusDp = uiState.posterCardCornerRadiusDp,
                onItemFocused = { meta ->
                    ambientBackdropUrl.value = meta.background?.takeIf { it.isNotBlank() } ?: meta.poster
                },
                onItemClick = { meta ->
                    onNavigateToDetail(meta.id, meta.apiType, row.addonBaseUrl)
                }
            )
        }
    }
    }
    }
}

@Composable
private fun FranklinHomeAmbientBackdrop(
    backdropUrl: MutableState<String?>,
    heroHasFocus: Boolean,
) {
    val context = LocalContext.current
    val ambientUrl = if (heroHasFocus) null else backdropUrl.value
    val settledAmbientUrl by produceState<String?>(initialValue = null, ambientUrl) {
        if (!ambientUrl.isNullOrBlank()) delay(120)
        value = ambientUrl
    }
    if (!settledAmbientUrl.isNullOrBlank()) {
        val ambientRequest = remember(context, settledAmbientUrl) {
            ImageRequest.Builder(context)
                .data(settledAmbientUrl)
                .size(640, 360)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .build()
        }
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = ambientRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.22f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .background(
                        Brush.verticalGradient(
                            0.0f to NuvioPrimitives.graphiteSurface.copy(alpha = 0.45f),
                            0.6f to NuvioPrimitives.graphiteSurface.copy(alpha = 0.85f),
                            1.0f to NuvioPrimitives.graphiteSurface
                        )
                    )
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinHeroBanner(
    items: List<MetaPreview>,
    carouselState: CarouselState,
    autoScrollDurationMillis: Long,
    watchNowFocusRequester: FocusRequester,
    onWatchNow: (MetaPreview?) -> Unit,
    onDetails: (MetaPreview?) -> Unit,
    onWatchlist: (MetaPreview?) -> Unit,
) {
    val context = LocalContext.current
    val carouselFocusRequester = remember { FocusRequester() }
    var carouselIndicatorFocused by remember { mutableStateOf(false) }
    var watchlistActionFocused by remember { mutableStateOf(false) }
    var carouselAdvancePending by remember { mutableStateOf(false) }

    LaunchedEffect(carouselState.activeItemIndex) {
        if (carouselAdvancePending) {
            carouselAdvancePending = false
            withFrameNanos {}
            carouselFocusRequester.requestFocus()
        }
    }

    Carousel(
        itemCount = items.size.coerceAtLeast(1),
        modifier = Modifier
            .fillMaxSize()
            .focusProperties {
                right = if (carouselState.activeItemIndex < items.lastIndex) {
                    FocusRequester.Cancel
                } else {
                    FocusRequester.Default
                }
            }
            .onPreviewKeyEvent { event ->
                if (
                    event.type == KeyEventType.KeyDown &&
                    event.key == Key.DirectionRight &&
                    (watchlistActionFocused || carouselIndicatorFocused)
                ) {
                    carouselAdvancePending = true
                }
                false
            },
        carouselState = carouselState,
        autoScrollDurationMillis = autoScrollDurationMillis,
        carouselIndicator = {
            if (items.size > 1) {
                CarouselDefaults.IndicatorRow(
                    itemCount = items.size,
                    activeItemIndex = carouselState.activeItemIndex,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 32.dp, bottom = 14.dp)
                        .background(
                            color = if (carouselIndicatorFocused) {
                                NuvioPrimitives.graphiteContainerHigh
                            } else {
                                Color.Transparent
                            },
                            shape = CircleShape
                        )
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                        .onFocusChanged {
                            carouselIndicatorFocused = it.isFocused
                            if (!it.isFocused) carouselAdvancePending = false
                        }
                        .focusRequester(carouselFocusRequester)
                        .focusable(),
                    spacing = 5.dp
                ) { isActive ->
                    Box(
                        modifier = Modifier
                            .size(width = if (isActive) 18.dp else 5.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(
                                if (isActive) NuvioPrimitives.graphitePrimary
                                else NuvioPrimitives.graphiteMuted
                            )
                    )
                }
            }
        }
    ) { index ->
        val hero = items.getOrNull(index)
        Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NuvioPrimitives.graphiteSurface)
        ) {
            val artUrl = hero?.background?.takeIf { it.isNotBlank() } ?: hero?.poster
            if (!artUrl.isNullOrBlank()) {
                val heroRequest = remember(context, artUrl) {
                    ImageRequest.Builder(context)
                        .data(artUrl)
                        .size(960, 540)
                        .precision(Precision.INEXACT)
                        .allowHardware(true)
                        .build()
                }
                AsyncImage(
                    model = heroRequest,
                    contentDescription = hero?.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

        // Single combined Graphite scrim pass (cuts Mali-G31 overdraw in half)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to NuvioPrimitives.graphiteSurface,
                        0.36f to NuvioPrimitives.graphiteSurface.copy(alpha = 0.86f),
                        0.72f to NuvioPrimitives.graphiteSurface.copy(alpha = 0.24f),
                        1.0f to Color.Transparent
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        1.0f to NuvioPrimitives.graphiteSurface
                    )
                )
        )
        }

        // Hero Content aligned to exact 32.dp left edge, well below 68.dp floating TopNavBar
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 32.dp, end = 32.dp, top = 92.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Metadata row: Type pill + Mono year/genres/rating
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val badgeLabel = when {
                        hero == null -> "AOSP 17 TV"
                        hero.apiType.equals("series", ignoreCase = true) -> "Series"
                        else -> "Movie"
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xCC2B2D36))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            fontFamily = InterFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NuvioPrimitives.graphitePrimary
                        )
                    }

                    // Content Rating / Certification badge (e.g. PG-13, U/A, A, TV-MA, R)
                    hero?.ageRating?.takeIf { it.isNotBlank() }?.let { cert ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0x99191A1E))
                                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(5.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = cert.uppercase(Locale.US),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NuvioPrimitives.graphitePrimary
                            )
                        }
                    }

                    val metaParts = buildList {
                        hero?.releaseInfo?.takeIf { it.isNotBlank() }?.let { add(it.take(4)) }
                        hero?.runtime?.takeIf { it.isNotBlank() }?.let { add(it) }
                        hero?.genres?.take(2)?.takeIf { it.isNotEmpty() }?.let { add(it.joinToString(" · ")) }
                    }
                    Text(
                        text = if (metaParts.isNotEmpty()) metaParts.joinToString(" · ") else "Jio JHSD200 · Monochrome Graphite",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = NuvioPrimitives.graphiteVariant,
                        maxLines = 1
                    )

                    // Real IMDb Rating Badge
                    hero?.imdbRating?.takeIf { it > 0f }?.let { score ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFFF5C518))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "IMDb",
                                    fontFamily = InterFamily,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF121212)
                                )
                            }
                            Text(
                                text = String.format(Locale.US, "%.1f", score),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NuvioPrimitives.graphitePrimary
                            )
                        }
                    }
                }

                // Clearlogo OR crisp Inter Display Title
                val logoUrl = hero?.logo?.takeIf { it.isNotBlank() }
                if (logoUrl != null) {
                    val logoRequest = remember(logoUrl) {
                        ImageRequest.Builder(context)
                            .data(logoUrl)
                            .size(480, 120)
                            .precision(Precision.INEXACT)
                            .allowHardware(true)
                            .build()
                    }
                    AsyncImage(
                        model = logoRequest,
                        contentDescription = hero.name,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .heightIn(max = 52.dp)
                            .widthIn(max = 320.dp)
                    )
                } else {
                    Text(
                        text = hero?.name ?: "Your TV, unified.",
                        fontFamily = InterFamily,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NuvioPrimitives.graphitePrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 460.dp)
                    )
                }

                // 2-line description
                Text(
                    text = hero?.description?.takeIf { it.isNotBlank() }
                        ?: "Launch your streaming apps below, watch Live TV, or configure Stremio addons in Settings.",
                    fontFamily = InterFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFFC4C7D4),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 430.dp)
                )
            }

            // Bottom action row remains the Carousel's entry point for D-pad focus.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FranklinHeroConnectedButton(
                        label = if (hero != null) "Watch Now" else "Refresh",
                        icon = FranklinLauncherIcons.Play,
                        index = 0,
                        count = 3,
                        primary = true,
                        modifier = Modifier
                            .focusRequester(watchNowFocusRequester)
                            .focusProperties {
                                left = if (carouselState.activeItemIndex > 0) {
                                    FocusRequester.Cancel
                                } else {
                                    FocusRequester.Default
                                }
                            },
                        onClick = { onWatchNow(hero) }
                    )
                    FranklinHeroConnectedButton(
                        label = if (hero != null) "Details" else "Settings",
                        icon = FranklinLauncherIcons.Info,
                        index = 1,
                        count = 3,
                        primary = false,
                        onClick = { onDetails(hero) }
                    )
                    FranklinHeroConnectedButton(
                        label = "Watchlist",
                        icon = FranklinLauncherIcons.Bookmark,
                        index = 2,
                        count = 3,
                        primary = false,
                        modifier = Modifier.focusProperties {
                            right = if (carouselState.activeItemIndex < items.lastIndex) {
                                FocusRequester.Cancel
                            } else {
                                carouselFocusRequester
                            }
                        },
                        onFocus = { watchlistActionFocused = it },
                        onClick = { onWatchlist(hero) }
                    )
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinHeroConnectedButton(
    label: String,
    icon: ImageVector,
    index: Int,
    count: Int,
    primary: Boolean,
    onFocus: (Boolean) -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = m3eConnectedButtonShape(index = index, count = count, height = 38.dp, isSelected = false)
    val bg = when {
        focused -> NuvioPrimitives.graphitePrimary
        primary -> Color(0xFF2E303A)
        else -> Color(0xCC22242A)
    }
    val fg = when {
        focused -> NuvioPrimitives.graphiteOnPrimary
        primary -> NuvioPrimitives.graphitePrimary
        else -> NuvioPrimitives.graphiteVariant
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .height(38.dp)
            .onFocusChanged {
                focused = it.isFocused
                onFocus(it.isFocused)
            }
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = bg,
            focusedContainerColor = NuvioPrimitives.graphitePrimary,
            contentColor = fg,
            focusedContentColor = NuvioPrimitives.graphiteOnPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (!primary) Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)), shape = shape) else Border.None,
            focusedBorder = Border(BorderStroke(1.dp, NuvioPrimitives.graphitePrimary), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = fg
            )
            Text(
                text = label,
                fontFamily = InterFamily,
                fontSize = 12.sp,
                fontWeight = if (primary || focused) FontWeight.SemiBold else FontWeight.Medium,
                color = fg
            )
        }
    }
}

@Composable
private fun FranklinRowHeader(
    title: String,
    trailing: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = InterFamily,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = NuvioPrimitives.graphitePrimary,
            style = TextStyle(textMotion = TextMotion.Animated)
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = NuvioPrimitives.graphiteMuted
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinPinnedAppTile(
    app: InstalledApp,
    visual: AppTileVisual?,
    upFocusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(15.dp)
    val tintColor = remember(visual?.tintColor) {
        visual?.tintColor?.let { Color(it) } ?: Color(0xFF23242B)
    }
    val tileGradient = remember(tintColor) {
        Brush.linearGradient(
            colors = listOf(tintColor, Color(0xFF23242B)),
            start = Offset.Zero,
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .focusProperties { up = upFocusRequester }
            .width(156.dp)
            .height(62.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .pointerInput(app.packageName) {
                detectTapGestures(onTap = { onClick() })
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = NuvioPrimitives.graphitePrimary,
            focusedContentColor = NuvioPrimitives.graphitePrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)), shape = shape),
            focusedBorder = Border(BorderStroke(1.5.dp, NuvioPrimitives.graphitePrimary), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(tileGradient, shape)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally)
        ) {
            visual?.foreground?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = app.label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = app.label,
                fontFamily = InterFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = NuvioPrimitives.graphitePrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinContinueWatchingCard(
    item: ContinueWatchingItem,
    onFocused: (String?) -> Unit,
    onClick: () -> Unit,
) {
    val title = when (item) {
        is ContinueWatchingItem.InProgress -> item.progress.name
        is ContinueWatchingItem.NextUp -> item.info.name
    }
    val subtitle = when (item) {
        is ContinueWatchingItem.InProgress -> {
            val s = item.progress.season
            val e = item.progress.episode
            if (s != null && e != null) "S%02d E%02d".format(s, e) else "Movie"
        }
        is ContinueWatchingItem.NextUp -> "S%02d E%02d".format(item.info.season, item.info.episode)
    }
    val art = when (item) {
        is ContinueWatchingItem.InProgress -> item.customLandscapePoster ?: item.episodeThumbnail ?: item.progress.backdrop ?: item.progress.poster
        is ContinueWatchingItem.NextUp -> item.customLandscapePoster ?: item.info.thumbnail ?: item.info.backdrop ?: item.info.poster
    }
    val progressFrac = when (item) {
        is ContinueWatchingItem.InProgress -> {
            if (item.progress.duration > 0L) (item.progress.position.toFloat() / item.progress.duration.toFloat()).coerceIn(0.05f, 1f)
            else 0.15f
        }
        is ContinueWatchingItem.NextUp -> 0.04f
    }
    FranklinLandscapeMediaCard(
        title = title,
        subtitle = subtitle,
        topLeftBadge = "NUVIO",
        imageModel = art,
        progress = progressFrac,
        onFocused = { onFocused(art) },
        onClick = onClick
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinWatchNextCard(
    program: WatchNextProgramItem,
    onFocused: (String?) -> Unit,
    onClick: () -> Unit,
) {
    val frac = if (program.durationMs > 0L) {
        (program.playbackPositionMs.toFloat() / program.durationMs.toFloat()).coerceIn(0.05f, 1f)
    } else 0.1f
    FranklinLandscapeMediaCard(
        title = program.title,
        subtitle = program.subtitle ?: program.appLabel,
        topLeftBadge = program.appLabel.uppercase(Locale.US),
        imageModel = program.thumbnailUri ?: program.posterArtUri,
        progress = frac,
        onFocused = { onFocused(program.thumbnailUri ?: program.posterArtUri) },
        onClick = onClick
    )
}

@Composable
private fun FranklinCatalogRowSection(
    row: CatalogRow,
    useLandscapePosters: Boolean = true,
    posterWidthDp: Int = 126,
    cornerRadiusDp: Int = 12,
    onItemFocused: (MetaPreview) -> Unit,
    onItemClick: (MetaPreview) -> Unit,
) {
    val cleanTitle = remember(row.catalogName) {
        row.catalogName.ifBlank { row.addonName }
    }
    val cardWidth = if (useLandscapePosters) 224.dp else posterWidthDp.coerceIn(112, 160).dp
    val cardHeight = if (useLandscapePosters) 126.dp else (posterWidthDp.coerceIn(112, 160) * 1.5f).dp
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FranklinRowHeader(
            title = cleanTitle,
            trailing = row.apiType.uppercase(Locale.US)
        )
        LazyRow(
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(horizontal = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(row.items.take(18), key = { idx, item -> "${row.catalogId}_${item.id}_$idx" }) { _, item ->
                val ratingBadge = item.imdbRating?.takeIf { it > 0f }?.let {
                    "★ ${String.format(Locale.US, "%.1f", it)}"
                }
                val artwork = if (useLandscapePosters) {
                    item.background?.takeIf { it.isNotBlank() } ?: item.poster
                } else {
                    item.poster?.takeIf { it.isNotBlank() } ?: item.background
                }
                FranklinLandscapeMediaCard(
                    title = item.name,
                    subtitle = item.releaseInfo?.take(4) ?: item.apiType,
                    topLeftBadge = ratingBadge,
                    topRightBadge = item.ageRating?.takeIf { it.isNotBlank() }?.uppercase(Locale.US),
                    imageModel = artwork,
                    progress = null,
                    cardWidth = cardWidth,
                    cardHeight = cardHeight,
                    cornerRadius = cornerRadiusDp.coerceIn(8, 18).dp,
                    onFocused = { onItemFocused(item) },
                    onClick = { onItemClick(item) }
                )
            }
        }
    }
}


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinLandscapeMediaCard(
    title: String,
    subtitle: String,
    topLeftBadge: String?,
    imageModel: Any?,
    progress: Float?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    topRightBadge: String? = null,
    cardWidth: androidx.compose.ui.unit.Dp = 224.dp,
    cardHeight: androidx.compose.ui.unit.Dp = 126.dp,
    cornerRadius: androidx.compose.ui.unit.Dp = 14.dp,
) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius)
    val cardRequest = remember(imageModel, cardWidth, cardHeight) {
        imageModel?.let {
            val reqW = if (cardWidth > cardHeight) 320 else 220
            val reqH = if (cardWidth > cardHeight) 180 else 330
            ImageRequest.Builder(context)
                .data(it)
                .size(reqW, reqH)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .build()
        }
    }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .width(cardWidth)
            .height(cardHeight)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .pointerInput(title) {
                detectTapGestures(onTap = { onClick() })
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NuvioPrimitives.graphiteContainerLow,
            focusedContainerColor = NuvioPrimitives.graphiteContainer,
            contentColor = NuvioPrimitives.graphitePrimary,
            focusedContentColor = NuvioPrimitives.graphitePrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)), shape = shape),
            focusedBorder = Border(BorderStroke(1.dp, NuvioPrimitives.graphitePrimary), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (cardRequest != null) {
                AsyncImage(
                    model = cardRequest,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.45f to Color.Black.copy(alpha = 0.18f),
                            1.0f to Color.Black.copy(alpha = 0.86f)
                        )
                    )
            )
            if (!topLeftBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xB8191A1E))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = topLeftBadge,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = NuvioPrimitives.graphitePrimary
                    )
                }
            }
            if (!topRightBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xC8191A1E))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = topRightBadge,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NuvioPrimitives.graphitePrimary
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = title,
                        fontFamily = InterFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NuvioPrimitives.graphitePrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = subtitle,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.5.sp,
                        color = NuvioPrimitives.graphiteVariant,
                        maxLines = 1
                    )
                }
                if (progress != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(NuvioPrimitives.graphitePrimary)
                        )
                    }
                }
            }
        }
    }
}
