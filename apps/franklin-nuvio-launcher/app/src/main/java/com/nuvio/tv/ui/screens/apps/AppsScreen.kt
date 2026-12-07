package com.nuvio.tv.ui.screens.apps

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import com.nuvio.tv.core.apps.AppTileArt
import com.nuvio.tv.core.apps.AppTileVisual
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppTileShape
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.core.apps.InstalledAppsViewModel
import com.nuvio.tv.ui.components.FranklinConnectedFilterGroup
import com.nuvio.tv.ui.components.FranklinConnectedTab
import com.nuvio.tv.ui.components.InstalledAppActionsDialog
import com.nuvio.tv.ui.components.appMoveKeys
import com.nuvio.tv.ui.components.clampedStep
import com.nuvio.tv.ui.components.rememberAppMoveState
import com.nuvio.tv.ui.theme.InterFamily
import com.nuvio.tv.ui.theme.JetBrainsMonoFamily
import com.nuvio.tv.ui.theme.NuvioPrimitives
import java.util.Locale

private enum class AppHubCategory(val id: String, val label: String) {
    ALL("all", "All Apps"),
    STREAMING("streaming", "Streaming"),
    MEDIA("media", "Media & IPTV"),
    SYSTEM("system", "System")
}

private data class StorageSummary(
    val usedGb: Double,
    val totalGb: Double,
    val freeGb: Double,
    val usedFraction: Float
)

/**
 * Franklin Monochrome Graphite M3E Apps Hub:
 * - Full-width TV banner cards (5 columns) with crisp 1.dp focus border
 * - M3E connected category tabs with inline installed counts in JetBrains Mono
 * - Compact 34.dp Settings-style storage bar
 * - NO bottom action bar (long-press opens InstalledAppActionsDialog for full Nuvio app customization)
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppsScreen(
    viewModel: InstalledAppsViewModel = hiltViewModel(),
    topBarInset: Boolean = true
) {
    val context = LocalContext.current
    val apps by viewModel.pageApps.collectAsStateWithLifecycle()
    var selectedCategory by remember { mutableStateOf(AppHubCategory.ALL) }
    var actionsFor by remember { mutableStateOf<InstalledApp?>(null) }
    val move = rememberAppMoveState()
    val gridState = rememberLazyGridState()
    val first = remember { FocusRequester() }
    var refocus by remember { mutableIntStateOf(0) }

    val categorized = remember(apps) {
        apps.associateWith { classifyApp(context, it) }
    }
    val streamingCount = remember(categorized) { categorized.values.count { it == AppHubCategory.STREAMING } }
    val mediaCount = remember(categorized) { categorized.values.count { it == AppHubCategory.MEDIA } }
    val systemCount = remember(categorized) { categorized.values.count { it == AppHubCategory.SYSTEM } }

    val visibleApps = remember(apps, categorized, selectedCategory) {
        if (selectedCategory == AppHubCategory.ALL) apps
        else apps.filter { categorized[it] == selectedCategory }
    }

    val storage = remember { readStorageSummary() }

    val tabs = remember(apps.size, streamingCount, mediaCount, systemCount) {
        listOf(
            FranklinConnectedTab(AppHubCategory.ALL.id, AppHubCategory.ALL.label, apps.size),
            FranklinConnectedTab(AppHubCategory.STREAMING.id, AppHubCategory.STREAMING.label, streamingCount),
            FranklinConnectedTab(AppHubCategory.MEDIA.id, AppHubCategory.MEDIA.label, mediaCount),
            FranklinConnectedTab(AppHubCategory.SYSTEM.id, AppHubCategory.SYSTEM.label, systemCount)
        )
    }

    val topBarHasFocus = com.nuvio.tv.LocalTopBarHasFocus.current
    LaunchedEffect(visibleApps.isNotEmpty()) {
        if (visibleApps.isNotEmpty() && !topBarHasFocus) runCatching { first.requestFocus() }
    }
    LaunchedEffect(refocus) {
        if (refocus == 0) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        runCatching { first.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioPrimitives.graphiteSurface)
            .padding(
                top = if (topBarInset) 74.dp else 24.dp,
                start = 32.dp,
                end = 32.dp,
                bottom = 24.dp
            )
    ) {
        // Filter bar + compact 34.dp Settings-style storage bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FranklinConnectedFilterGroup(
                tabs = tabs,
                selectedId = selectedCategory.id,
                onSelect = { id ->
                    selectedCategory = AppHubCategory.entries.firstOrNull { it.id == id } ?: AppHubCategory.ALL
                },
                height = 34.dp
            )

            CompactStorageBar(storage = storage)
        }

        Spacer(modifier = Modifier.height(18.dp))

        if (visibleApps.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.apps_empty),
                    fontFamily = InterFamily,
                    fontSize = 15.sp,
                    color = NuvioPrimitives.graphiteVariant
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                state = gridState,
                contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .appMoveKeys(
                        state = move,
                        rowSize = { 5 },
                        onStep = { step ->
                            val carried = visibleApps.firstOrNull { it.packageName == move.carrying } ?: return@appMoveKeys
                            val idx = visibleApps.indexOfFirst { it.packageName == carried.packageName }
                            if (idx < 0) return@appMoveKeys
                            val delta = clampedStep(idx, step, visibleApps.lastIndex)
                            if (delta != 0) viewModel.moveOnPage(carried, delta)
                        }
                    )
            ) {
                items(visibleApps, key = { it.packageName }) { app ->
                    val index = visibleApps.indexOfFirst { it.packageName == app.packageName }
                    val isCarried = move.carrying == app.packageName
                    val catLabel = categorized[app]?.label ?: "App"
                    val versionName = remember(app.packageName) { readVersionName(context, app.packageName) }

                    FranklinAppBannerCard(
                        app = app,
                        categoryLabel = catLabel,
                        versionLabel = versionName,
                        loadImage = { viewModel.image(app, AppTileShape.BANNER) },
                        onClick = {
                            if (move.carrying != null) move.drop() else viewModel.launch(app)
                        },
                        onLongClick = { actionsFor = app },
                        modifier = Modifier
                            .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                            .alpha(if (app.hidden && !isCarried) 0.55f else 1f)
                    )
                }
            }
        }
    }

    actionsFor?.let { target ->
        InstalledAppActionsDialog(
            app = target,
            canMove = visibleApps.size > 1,
            onDismiss = { actionsFor = null },
            onOpen = { viewModel.launch(target) },
            onMove = {
                move.pickUp(target.packageName)
                Toast.makeText(context, "Use D-pad to move, OK to drop", Toast.LENGTH_SHORT).show()
            },
            onSetPinned = { viewModel.setPinned(target, it) },
            onRename = { viewModel.rename(target, it) },
            onSetHidden = { viewModel.setHidden(target, it) },
            onSetHiddenOnPage = { hidden ->
                viewModel.setHiddenOnPage(target, hidden)
                refocus++
            },
            onAppInfo = { viewModel.openAppInfo(target) },
            iconChooser = viewModel.iconChooser(target)
        )
    }
}

@Composable
private fun CompactStorageBar(storage: StorageSummary) {
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(NuvioPrimitives.graphiteContainerLow)
            .border(1.dp, Color.White.copy(alpha = 0.04f), RoundedCornerShape(17.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Storage",
            fontFamily = InterFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = NuvioPrimitives.graphiteVariant
        )
        Box(
            modifier = Modifier
                .width(76.dp)
                .height(5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(NuvioPrimitives.graphiteContainerHigh)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(storage.usedFraction)
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(NuvioPrimitives.graphitePrimary)
            )
        }
        Text(
            text = String.format(Locale.US, "%.1f GB free", storage.freeGb),
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = NuvioPrimitives.graphitePrimary
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FranklinAppBannerCard(
    app: InstalledApp,
    categoryLabel: String,
    versionLabel: String?,
    loadImage: suspend () -> android.graphics.Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val visual by produceState<AppTileVisual?>(initialValue = null, app.packageName) {
        value = withContext(Dispatchers.IO) {
            AppTileArt.loadForegroundAndTint(context, app.packageName)
        }
    }
    val shape = RoundedCornerShape(18.dp)
    val tintColor = remember(visual?.tintColor) {
        visual?.tintColor?.let { Color(it) } ?: Color(0xFF23252C)
    }
    val cardGradient = remember(tintColor) {
        Brush.linearGradient(
            colors = listOf(tintColor, Color(0xFF23252C)),
            start = Offset.Zero,
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }

    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.42f)
            .onFocusChanged { focused = it.isFocused }
            .pointerInput(app.packageName) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = { onLongClick() }
                )
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(1.5.dp, NuvioPrimitives.graphitePrimary),
                shape = shape
            )
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(cardGradient, shape)
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top badge row (Pinned indicator)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (app.pinned) {
                    Text(
                        text = "Pinned",
                        fontFamily = InterFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NuvioPrimitives.graphitePrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                } else {
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            // Center borderless icon foreground + label (matching Paper Apps Hub)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                visual?.foreground?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = app.label,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Text(
                    text = app.label,
                    fontFamily = InterFamily,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NuvioPrimitives.graphitePrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Bottom metadata row: category + JetBrains Mono version
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = categoryLabel,
                    fontFamily = InterFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = NuvioPrimitives.graphiteMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!versionLabel.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "v$versionLabel",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.5.sp,
                        color = NuvioPrimitives.graphiteMuted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun classifyApp(context: Context, app: InstalledApp): AppHubCategory {
    val pkg = app.packageName.lowercase(Locale.US)
    if (pkg.contains("netflix") || pkg.contains("youtube") || pkg.contains("hotstar") ||
        pkg.contains("amazon.avod") || pkg.contains("primevideo") || pkg.contains("disney") ||
        pkg.contains("jio") || pkg.contains("sonyliv") || pkg.contains("zee5") ||
        pkg.contains("crunchyroll") || pkg.contains("twitch") || pkg.contains("spotify") ||
        pkg.contains("appletv") || pkg.contains("hbo") || pkg.contains("max")
    ) {
        return AppHubCategory.STREAMING
    }
    if (pkg.contains("kodi") || pkg.contains("vlc") || pkg.contains("plex") ||
        pkg.contains("jellyfin") || pkg.contains("emby") || pkg.contains("stremio") ||
        pkg.contains("tivimate") || pkg.contains("iptv") || pkg.contains("mpv") ||
        pkg.contains("nova") || pkg.contains("mxtech") || pkg.contains("nuvio")
    ) {
        return AppHubCategory.MEDIA
    }
    val isSystem = runCatching {
        val ai = context.packageManager.getApplicationInfo(app.packageName, 0)
        (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    }.getOrDefault(false)
    return if (isSystem || pkg.startsWith("com.android.") || pkg.startsWith("com.google.android.gms") || pkg.contains("vending")) {
        AppHubCategory.SYSTEM
    } else {
        AppHubCategory.STREAMING
    }
}

private fun readVersionName(context: Context, pkg: String): String? = runCatching {
    context.packageManager.getPackageInfo(pkg, 0).versionName
        ?.substringBefore('-')
        ?.take(8)
}.getOrNull()

private fun readStorageSummary(): StorageSummary = runCatching {
    val stat = StatFs(Environment.getDataDirectory().path)
    val totalBytes = stat.totalBytes.coerceAtLeast(1L)
    val freeBytes = stat.availableBytes.coerceAtLeast(0L)
    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
    val gb = 1024.0 * 1024.0 * 1024.0
    StorageSummary(
        usedGb = usedBytes / gb,
        totalGb = totalBytes / gb,
        freeGb = freeBytes / gb,
        usedFraction = (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    )
}.getOrDefault(StorageSummary(0.0, 1.0, 0.0, 0f))
