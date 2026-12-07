package com.nuvio.tv.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.InterFamily
import com.nuvio.tv.ui.theme.JetBrainsMonoFamily
import com.nuvio.tv.ui.theme.NuvioPrimitives
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * M3E continuous connected button group corner geometry:
 * outer corners = height / 2 (pill), inner corners = 6.dp, 3.dp gap between items.
 * When a middle item is selected/active it smoothly expands to full pill (height / 2).
 */
fun m3eConnectedButtonShape(
    index: Int,
    count: Int,
    height: Dp = 34.dp,
    isSelected: Boolean = false
): Shape {
    val outer = height / 2
    val inner = 6.dp
    if (count <= 1 || isSelected) return RoundedCornerShape(outer)
    val start = if (index == 0) outer else inner
    val end = if (index == count - 1) outer else inner
    return RoundedCornerShape(
        topStart = start,
        bottomStart = start,
        topEnd = end,
        bottomEnd = end
    )
}

data class FranklinConnectedTab(
    val id: String,
    val label: String,
    val count: Int? = null
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FranklinConnectedFilterGroup(
    tabs: List<FranklinConnectedTab>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 34.dp
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = tab.id == selectedId
            var focused by remember { mutableStateOf(false) }
            val shape = m3eConnectedButtonShape(index, tabs.size, height, isSelected = selected)
            val containerColor by animateColorAsState(
                targetValue = when {
                    focused -> NuvioPrimitives.graphitePrimary
                    selected -> NuvioPrimitives.graphiteContainerHigh
                    else -> NuvioPrimitives.graphiteContainerLow
                },
                label = "filterBg"
            )
            val contentColor by animateColorAsState(
                targetValue = when {
                    focused -> NuvioPrimitives.graphiteOnPrimary
                    selected -> NuvioPrimitives.graphitePrimary
                    else -> NuvioPrimitives.graphiteVariant
                },
                label = "filterFg"
            )
            Surface(
                onClick = { onSelect(tab.id) },
                modifier = Modifier
                    .height(height)
                    .onFocusChanged { focused = it.isFocused }
                    .pointerInput(tab.id) {
                        detectTapGestures(onTap = { onSelect(tab.id) })
                    },
                shape = ClickableSurfaceDefaults.shape(shape = shape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = containerColor,
                    focusedContainerColor = NuvioPrimitives.graphitePrimary,
                    contentColor = contentColor,
                    focusedContentColor = NuvioPrimitives.graphiteOnPrimary
                ),
                border = ClickableSurfaceDefaults.border(
                    focusedBorder = Border(
                        border = BorderStroke(1.dp, NuvioPrimitives.graphitePrimary),
                        shape = shape
                    )
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
            ) {
                Row(
                    modifier = Modifier
                        .height(height)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = tab.label,
                        fontFamily = InterFamily,
                        fontSize = 12.sp,
                        fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium,
                        color = contentColor
                    )
                    if (tab.count != null) {
                        Text(
                            text = tab.count.toString(),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (focused) {
                                NuvioPrimitives.graphiteOnPrimary.copy(alpha = 0.72f)
                            } else {
                                NuvioPrimitives.graphiteMuted
                            }
                        )
                    }
                }
            }
        }
    }
}

private data class TopNavDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Floating Monochrome Graphite M3E top navigation bar:
 * - Left pill: Home, Movies, Shows, Live TV, Apps
 * - Right status pill: Search, Mic, Settings, divider, Wi-Fi indicator, JetBrains Mono clock
 * - Subtle 2% white border (Color.White.copy(alpha = 0.02f)) on #E0202127 solid Graphite pill.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FranklinTopNavBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    onVoiceSearch: () -> Unit = { onNavigate(Screen.Search.route) },
    onQuickSettings: () -> Unit = { onNavigate(Screen.Settings.route) },
    onMoveDownToContent: () -> Unit = {},
    onTopBarFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val destinations = remember {
        listOf(
            TopNavDestination(Screen.Home.route, "Home", FranklinLauncherIcons.Home),
            TopNavDestination(Screen.Discover.route, "Discover", FranklinLauncherIcons.Movies),
            TopNavDestination(Screen.Library.route, "Library", FranklinLauncherIcons.Library),
            TopNavDestination(Screen.LiveTv.route, "Live TV", FranklinLauncherIcons.LiveTv),
            TopNavDestination(Screen.Calendar.route, "Calendar", FranklinLauncherIcons.Calendar),
            TopNavDestination(Screen.Apps.route, "Apps", FranklinLauncherIcons.Apps)
        )
    }
    val tabFocusRequesters = remember(destinations) {
        destinations.associate { it.route to FocusRequester() }
    }
    var lockFocusToTopBar by remember { mutableStateOf(false) }

    // Keep focus firmly on the active TopNavBar tab when switching tabs via Left/Right
    // so newly-mounted destination screens cannot steal focus into their body content.
    LaunchedEffect(currentRoute, lockFocusToTopBar) {
        if (lockFocusToTopBar && currentRoute != null) {
            val req = tabFocusRequesters[currentRoute] ?: return@LaunchedEffect
            repeat(3) {
                androidx.compose.runtime.withFrameNanos {}
                if (lockFocusToTopBar) {
                    runCatching { req.requestFocus() }
                }
            }
        }
    }

    var clockText by remember { mutableStateOf(formatClockNow()) }
    var wifiConnected by remember { mutableStateOf(isNetworkConnected(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatClockNow()
            wifiConnected = isNetworkConnected(context)
            delay(15_000L)
        }
    }

    val pillBorder = Color.White.copy(alpha = 0.05f)
    val pillBg = NuvioPrimitives.graphitePillSurface

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0.0f to NuvioPrimitives.graphiteSurface.copy(alpha = 0.32f),
                    0.65f to NuvioPrimitives.graphiteSurface.copy(alpha = 0.10f),
                    1.0f to Color.Transparent
                )
            )
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                onTopBarFocusChanged(state.hasFocus)
                if (!state.hasFocus) {
                    // Only clear lock if user explicitly left top bar (not stolen mid-tab-switch)
                }
            }
            .padding(horizontal = 32.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left navigation pill (Android TV Material 3 TabRow: switches on focus, D-pad Down enters content)
        Row(
            modifier = Modifier
                .focusGroup()
                .focusRestorer()
                .clip(CircleShape)
                .background(pillBg)
                .border(1.dp, pillBorder, CircleShape)
                .padding(4.dp)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                        lockFocusToTopBar = false
                        onMoveDownToContent()
                        true
                    } else {
                        false
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { dest ->
                val isActive = currentRoute == dest.route
                val tabRequester = tabFocusRequesters.getValue(dest.route)
                var isFocused by remember { mutableStateOf(false) }
                val bgColor = when {
                    isFocused -> NuvioPrimitives.graphitePrimary
                    isActive -> NuvioPrimitives.graphiteContainerHigh
                    else -> Color.Transparent
                }
                val fgColor = when {
                    isFocused -> NuvioPrimitives.graphiteOnPrimary
                    isActive -> NuvioPrimitives.graphitePrimary
                    else -> NuvioPrimitives.graphiteVariant
                }
                Surface(
                    onClick = {
                        lockFocusToTopBar = false
                        if (currentRoute != dest.route) onNavigate(dest.route)
                        onMoveDownToContent()
                    },
                    modifier = Modifier
                        .height(32.dp)
                        .focusRequester(tabRequester)
                        .onFocusChanged { state ->
                            isFocused = state.isFocused
                            if (state.isFocused) {
                                lockFocusToTopBar = true
                                if (currentRoute != dest.route) {
                                    onNavigate(dest.route)
                                }
                            }
                        }
                        .pointerInput(dest.route) {
                            detectTapGestures(onTap = { onNavigate(dest.route) })
                        },
                    shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = bgColor,
                        focusedContainerColor = NuvioPrimitives.graphitePrimary,
                        contentColor = fgColor,
                        focusedContentColor = NuvioPrimitives.graphiteOnPrimary
                    ),
                    border = ClickableSurfaceDefaults.border(
                        focusedBorder = Border(
                            border = BorderStroke(1.dp, NuvioPrimitives.graphitePrimary),
                            shape = CircleShape
                        )
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
                ) {
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .padding(horizontal = if (isActive || isFocused) 13.dp else 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = dest.label,
                            modifier = Modifier.size(14.dp),
                            tint = fgColor
                        )
                        Text(
                            text = dest.label,
                            fontFamily = InterFamily,
                            fontSize = 11.5.sp,
                            fontWeight = if (isActive || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                            letterSpacing = (-0.12).sp,
                            color = fgColor
                        )
                    }
                }
            }
        }

        // Right status pill: Search, Voice, Hub Settings, Quick Settings | Wi-Fi + Clock
        Row(
            modifier = Modifier
                .height(40.dp)
                .focusGroup()
                .focusRestorer()
                .clip(CircleShape)
                .background(pillBg)
                .border(1.dp, pillBorder, CircleShape)
                .padding(start = 5.dp, end = 14.dp)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                        lockFocusToTopBar = false
                        onMoveDownToContent()
                        true
                    } else {
                        false
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TopBarIconButton(
                icon = FranklinLauncherIcons.Search,
                contentDescription = "Search",
                active = currentRoute == Screen.Search.route,
                onClick = {
                    lockFocusToTopBar = false
                    onNavigate(Screen.Search.route)
                }
            )
            TopBarIconButton(
                icon = FranklinLauncherIcons.Mic,
                contentDescription = "Voice Search",
                active = false,
                onClick = {
                    lockFocusToTopBar = false
                    onVoiceSearch()
                }
            )
            TopBarIconButton(
                icon = FranklinLauncherIcons.HubSettings,
                contentDescription = "Launcher Settings",
                active = currentRoute == Screen.Settings.route,
                onClick = {
                    lockFocusToTopBar = false
                    onNavigate(Screen.Settings.route)
                }
            )
            TopBarIconButton(
                icon = FranklinLauncherIcons.Settings,
                contentDescription = "Quick Settings",
                active = false,
                onClick = {
                    lockFocusToTopBar = false
                    onQuickSettings()
                }
            )

            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(14.dp)
                    .background(Color.White.copy(alpha = 0.14f))
            )
            Spacer(modifier = Modifier.width(10.dp))

            Icon(
                imageVector = if (wifiConnected) FranklinLauncherIcons.Wifi else Icons.Rounded.WifiOff,
                contentDescription = if (wifiConnected) "Connected" else "Offline",
                modifier = Modifier.size(14.dp),
                tint = NuvioPrimitives.graphiteMuted
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = clockText,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.24.sp,
                color = NuvioPrimitives.graphitePrimary
            )
        }
    }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(30.dp)
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (active) NuvioPrimitives.graphiteContainerHigh else Color.Transparent,
            focusedContainerColor = NuvioPrimitives.graphitePrimary,
            contentColor = if (active) NuvioPrimitives.graphitePrimary else NuvioPrimitives.graphiteVariant,
            focusedContentColor = NuvioPrimitives.graphiteOnPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(1.dp, NuvioPrimitives.graphitePrimary),
                shape = CircleShape
            )
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Box(
            modifier = Modifier.size(30.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(14.dp),
                tint = LocalContentColor.current
            )
        }
    }
}

private fun formatClockNow(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

private fun isNetworkConnected(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(false)
