package com.nuvio.tv.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.focusProperties
import com.jio.franklin.ui.theme.FranklinLayout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.jio.franklin.ui.motion.FranklinMotion
import com.jio.franklin.ui.icons.FranklinHugeIcons
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.components.FranklinSlideIndicatorState
import com.jio.franklin.ui.components.franklinSlideIndicatorHost
import com.jio.franklin.ui.components.franklinSlideItem
import com.jio.franklin.ui.components.rememberFranklinSlideIndicator
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Inset of the tabs/buttons inside each top-bar pill, and their height (pill minus the inset). */
private val TopBarPillInset = 4.dp
private val TopBarItemHeight = FranklinLayout.TopBarHeight - TopBarPillInset * 2
/** The avatar sits this far inside its focus highlight. */
private val TopBarAvatarInset = 2.dp

/** How long focus rests on a tab before its page opens (about one highlight slide). */
private const val TabSwitchDelayMs = 260L

/** A page tab of the top bar. [badge]: a small live dot on its icon (something is recording). */
data class FranklinTopNavDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val badge: Boolean = false
)

/**
 * Moves focus into a [FranklinTopNavBar] from outside it (Back from a page, a page asking for
 * the bar). Focus on a tab works like the remote moving onto it: once it rests there, the bar
 * opens that tab's page.
 */
@Stable
class FranklinTopNavState {
    internal var tabRequesters: Map<String, FocusRequester> = emptyMap()
    internal var entryRoute: String? = null

    /** Focus to the open page's tab (the first tab on a page without one). False if it can't take it yet. */
    fun focusOpenTab(): Boolean = focusTab(entryRoute)

    /** Focus to [route]'s tab. False if there's no such tab or it can't take focus yet. */
    fun focusTab(route: String?): Boolean {
        val requester = route?.let { tabRequesters[it] } ?: return false
        return runCatching { requester.requestFocus() }.getOrDefault(false)
    }
}

@Composable
fun rememberFranklinTopNavState(): FranklinTopNavState = remember { FranklinTopNavState() }

/**
 * The launcher's navigation: a floating Monochrome Graphite M3E top bar, shown on every
 * top-level page.
 * - Left pill: the page tabs ([destinations], in the order set in Settings). It scrolls
 *   sideways when the tabs don't all fit (Android TV tabs guide: "Tabs can scroll
 *   horizontally").
 * - Right status pill: Search, Voice, Quick Settings, divider, Wi-Fi, clock, profile.
 *
 * [currentRoute] is the page whose tab is open; [state] moves focus into the bar from outside.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FranklinTopNavBar(
    destinations: List<FranklinTopNavDestination>,
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    state: FranklinTopNavState,
    onVoiceSearch: () -> Unit = { onNavigate(Screen.Search.route) },
    onQuickSettings: () -> Unit = { onNavigate(Screen.Settings.route) },
    /** The profile in use, shown at the bar's right end; null hides it. */
    profile: FranklinTopBarProfile? = null,
    onProfile: () -> Unit = {},
    onMoveDownToContent: () -> Unit = {},
    onTopBarFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val routes = destinations.map { it.route }
    val tabFocusRequesters = remember(routes) {
        routes.associateWith { FocusRequester() }
    }
    // The open page's tab; on a page without one (Search, Settings) the first tab stands in.
    val openTab = currentRoute?.takeIf { it in tabFocusRequesters }
    val entryRoute = openTab ?: routes.firstOrNull()
    var lockFocusToTopBar by remember { mutableStateOf(false) }
    // The tab that has focus (null while focus is elsewhere), and the last one that had it.
    var focusedRoute by remember { mutableStateOf<String?>(null) }
    var lastFocusedRoute by remember { mutableStateOf<String?>(null) }
    // Focus anywhere in the bar (a tab, or Search / Voice / Quick Settings / profile).
    var barHasFocus by remember { mutableStateOf(false) }

    // Android TV launcher pattern (Google TV top nav): focus and its highlight move at once, but
    // the page only switches once focus rests on a tab. Building a page takes several hundred ms
    // on this box; switching on every key press froze the highlight mid-slide and loaded every
    // page passed through.
    var pendingRoute by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pendingRoute) {
        val route = pendingRoute ?: return@LaunchedEffect
        delay(TabSwitchDelayMs)
        if (currentRoute != route) onNavigate(route)
        pendingRoute = null
    }
    /** Leaves the bar downwards, opening a tab still waiting to switch first. */
    fun moveDown() {
        lockFocusToTopBar = false
        val route = pendingRoute
        pendingRoute = null
        if (route != null && route != currentRoute) {
            onNavigate(route)
            // The new page needs a couple of frames to compose before it can take focus.
            scope.launch {
                androidx.compose.runtime.withFrameNanos {}
                androidx.compose.runtime.withFrameNanos {}
                onMoveDownToContent()
            }
        } else {
            onMoveDownToContent()
        }
    }

    // A newly opened page may grab focus while it mounts; while the user is on the bar, focus
    // goes back to the tab they were on while a switch is still waiting, otherwise to the open
    // page's tab (never to a different one, which would open its page).
    LaunchedEffect(currentRoute, lockFocusToTopBar) {
        if (lockFocusToTopBar && currentRoute != null) {
            repeat(3) {
                androidx.compose.runtime.withFrameNanos {}
                // Only when the mounting page took focus out of the bar: focus that moved on to the
                // status pill (Right from the last tab) stays there.
                if (lockFocusToTopBar && !barHasFocus) {
                    val req = tabFocusRequesters[if (pendingRoute != null) lastFocusedRoute else entryRoute]
                    runCatching { req?.requestFocus() }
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
    val pillBg = FranklinTheme.colors.surfaceContainerLow.copy(alpha = 0.88f) /* Paper nav pill #202127E0 */

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0.0f to FranklinTheme.colors.surface.copy(alpha = 0.32f),
                    0.65f to FranklinTheme.colors.surface.copy(alpha = 0.10f),
                    1.0f to Color.Transparent
                )
            )
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                barHasFocus = state.hasFocus
                onTopBarFocusChanged(state.hasFocus)
                if (!state.hasFocus) {
                    // Only clear lock if user explicitly left top bar (not stolen mid-tab-switch)
                }
            }
            .padding(
                start = FranklinLayout.ScreenMarginHorizontal,
                end = FranklinLayout.ScreenMarginHorizontal,
                top = FranklinLayout.ScreenMarginTop,
                bottom = FranklinLayout.TopBarGap
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left navigation pill (Android TV Material 3 TabRow: switches on focus, D-pad Down enters content).
        // Entering the pill from content always lands on the active destination, never on whichever
        // tab is spatially nearest (Compose focus docs: "Direct focus to the selected item in
        // navigation components").
        val activeTabRequester = entryRoute?.let { tabFocusRequesters[it] } ?: FocusRequester.Default
        SideEffect {
            state.tabRequesters = tabFocusRequesters
            state.entryRoute = entryRoute
        }

        // Shared core-ui sliding highlight (same one as every FranklinButtonGroup): the open tab's
        // highlight and the white focus highlight glide from tab to tab.
        val tabIndicator = rememberFranklinSlideIndicator(selectedColor = FranklinTheme.colors.surfaceContainerHigh)
        Row(
            modifier = Modifier
                // Takes what the status pill leaves; the tabs scroll inside it.
                .weight(1f, fill = false)
                .padding(end = FranklinLayout.TileGap)
                .height(FranklinLayout.TopBarHeight)
                .focusProperties { onEnter = { activeTabRequester.requestFocus() } }
                .focusGroup()
                .clip(CircleShape)
                .background(pillBg)
                .border(1.dp, pillBorder, CircleShape)
                .padding(TopBarPillInset)
                .clip(CircleShape)
                .horizontalScroll(rememberScrollState())
                .franklinSlideIndicatorHost(tabIndicator)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                        moveDown()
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
                val isFocused = focusedRoute == dest.route
                // Only the label colour changes per tab; the highlight behind it is shared.
                val fgColor by animateColorAsState(
                    targetValue = when {
                        isFocused -> FranklinTheme.colors.onPrimary
                        isActive -> FranklinTheme.colors.primary
                        else -> FranklinTheme.colors.onSurfaceVariant
                    },
                    animationSpec = FranklinMotion.fastEffects(),
                    label = "navTabContent"
                )
                Surface(
                    onClick = {
                        pendingRoute = dest.route
                        moveDown()
                    },
                    modifier = Modifier
                        .height(TopBarItemHeight)
                        .franklinSlideItem(
                            state = tabIndicator,
                            selected = isActive,
                            focused = isFocused,
                            restingColor = Color.Transparent,
                            focusColor = FranklinTheme.colors.primary,
                            topStart = TopBarItemHeight / 2
                        )
                        .focusRequester(tabRequester)
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                focusedRoute = dest.route
                                lastFocusedRoute = dest.route
                                lockFocusToTopBar = true
                                // On a page without a tab (Search, Settings), resting on a tab
                                // doesn't leave it: OK opens the tab's page.
                                pendingRoute = dest.route.takeIf { it != currentRoute && openTab != null }
                            } else if (focusedRoute == dest.route) {
                                focusedRoute = null
                            }
                        }
                        .pointerInput(dest.route) {
                            detectTapGestures(onTap = { onNavigate(dest.route) })
                        },
                    shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        pressedContainerColor = Color.Transparent,
                        contentColor = fgColor,
                        focusedContentColor = fgColor,
                        pressedContentColor = fgColor
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
                ) {
                    Row(
                        modifier = Modifier
                            .height(TopBarItemHeight)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box {
                            Icon(
                                imageVector = dest.icon,
                                contentDescription = dest.label,
                                modifier = Modifier.size(14.dp),
                                tint = fgColor
                            )
                            if (dest.badge) {
                                com.jio.franklin.ui.components.FranklinLiveDot(
                                    modifier = Modifier.align(Alignment.TopEnd)
                                )
                            }
                        }
                        // The label slot is always as wide as the SemiBold label, so the weight
                        // change on focus/active never changes the tab's width.
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = dest.label,
                                fontFamily = InterFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.12).sp,
                                color = Color.Transparent,
                                modifier = Modifier.clearAndSetSemantics {}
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
        }

        // Right status pill: Search, Voice, Quick Settings | Wi-Fi + Clock | profile. Launcher
        // settings open from Quick Settings; the profile sits at the end, apart from the page
        // tabs (TV navigation guidelines: profile and settings are actions, not destinations).
        val iconIndicator = rememberFranklinSlideIndicator(selectedColor = FranklinTheme.colors.surfaceContainerHigh)
        Row(
            modifier = Modifier
                .height(FranklinLayout.TopBarHeight)
                .focusGroup()
                .focusRestorer()
                .clip(CircleShape)
                .background(pillBg)
                .border(1.dp, pillBorder, CircleShape)
                // The avatar is a pill item: it sits the same inset from the pill's end as the
                // first icon from its start, so its circle is concentric with the pill.
                .padding(start = TopBarPillInset, end = if (profile != null) TopBarPillInset else 14.dp)
                .franklinSlideIndicatorHost(iconIndicator)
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
                indicator = iconIndicator,
                icon = FranklinHugeIcons.Search,
                contentDescription = "Search",
                active = currentRoute == Screen.Search.route,
                onClick = {
                    lockFocusToTopBar = false
                    onNavigate(Screen.Search.route)
                }
            )
            TopBarIconButton(
                indicator = iconIndicator,
                icon = FranklinHugeIcons.Mic,
                contentDescription = "Voice Search",
                active = false,
                onClick = {
                    lockFocusToTopBar = false
                    onVoiceSearch()
                }
            )
            TopBarIconButton(
                indicator = iconIndicator,
                icon = FranklinHugeIcons.Settings,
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
                imageVector = if (wifiConnected) FranklinHugeIcons.Wifi else Icons.Rounded.WifiOff,
                contentDescription = if (wifiConnected) "Connected" else "Offline",
                modifier = Modifier.size(14.dp),
                tint = FranklinTheme.colors.onSurfaceMuted
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = clockText,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.24.sp,
                color = FranklinTheme.colors.onSurface
            )
            if (profile != null) {
                Spacer(modifier = Modifier.width(10.dp))
                TopBarItemButton(
                    indicator = iconIndicator,
                    contentDescription = profile.name,
                    active = currentRoute == Screen.ManageProfiles.route,
                    onClick = {
                        lockFocusToTopBar = false
                        onProfile()
                    }
                ) {
                    // Focused, the shared white highlight shows as a ring of fill around it.
                    ProfileAvatarCircle(
                        name = profile.name,
                        colorHex = profile.colorHex,
                        size = TopBarItemHeight - TopBarAvatarInset * 2,
                        avatarImageUrl = profile.avatarImageUrl,
                        imageCrossfade = false
                    )
                }
            }
        }
    }
    }
}

/** The profile shown in the top bar: Nuvio's active profile. */
data class FranklinTopBarProfile(
    val name: String,
    val colorHex: String,
    val avatarImageUrl: String?
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBarIconButton(
    indicator: FranklinSlideIndicatorState,
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    TopBarItemButton(indicator, contentDescription, active, onClick) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(14.dp),
            tint = LocalContentColor.current
        )
    }
}

/** A round item of the top bar's right pill: the shared sliding highlight shows its focus. */
@Composable
private fun TopBarItemButton(
    indicator: FranklinSlideIndicatorState,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val fg by animateColorAsState(
        targetValue = when {
            focused -> FranklinTheme.colors.onPrimary
            active -> FranklinTheme.colors.primary
            else -> FranklinTheme.colors.onSurfaceVariant
        },
        animationSpec = FranklinMotion.fastEffects(),
        label = "topBarIconContent"
    )
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .franklinSlideItem(
                state = indicator,
                selected = active,
                focused = focused,
                restingColor = Color.Transparent,
                focusColor = FranklinTheme.colors.primary,
                topStart = TopBarItemHeight / 2
            )
            .size(TopBarItemHeight)
            .pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
            contentColor = fg,
            focusedContentColor = fg,
            pressedContentColor = fg
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f)
    ) {
        Box(
            modifier = Modifier
                .size(TopBarItemHeight)
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center
        ) {
            content()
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
