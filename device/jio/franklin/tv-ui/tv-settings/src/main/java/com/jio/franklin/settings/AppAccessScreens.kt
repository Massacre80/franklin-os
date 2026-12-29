package com.jio.franklin.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinDialogOverlay
import com.jio.franklin.ui.components.FranklinInitialFocusEffect
import com.jio.franklin.ui.components.FranklinSettingRow
import com.jio.franklin.ui.components.FranklinToggleRow
import com.jio.franklin.ui.components.FranklinTone
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.motion.franklinEnter
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pages of Privacy → Special app access / App permissions, shared with Apps → App info and the
 * platform `Settings.ACTION_*` deep links. Each page loads its own live data off the main thread.
 */
sealed interface AccessRoute {
    data object SpecialHub : AccessRoute

    /** One special-access list; [packageName] narrows it to one app (deep link from that app). */
    data class Special(val type: SpecialAccessType, val packageName: String? = null) : AccessRoute

    data object PermissionsHub : AccessRoute
    data class PermissionGroup(val groupId: String) : AccessRoute
    data class AppPermissions(val packageName: String) : AccessRoute
}

/** Asks for the security PIN (when one is set) before running a sensitive action. */
internal val LocalPinGate = compositionLocalOf<(reason: String, action: () -> Unit) -> Unit> { { _, action -> action() } }

/** Shows a toast in the Settings shell. */
internal val LocalSettingsToast = compositionLocalOf<(String, FranklinTone) -> Unit> { { _, _ -> } }

private const val ACTION_MANAGE_APP_PERMISSIONS = "android.intent.action.MANAGE_APP_PERMISSIONS"
private const val ACTION_MANAGE_PERMISSION_APPS = "android.intent.action.MANAGE_PERMISSION_APPS"
private const val ACTION_MANAGE_PERMISSIONS = "android.intent.action.MANAGE_PERMISSIONS"
private const val EXTRA_PACKAGE_NAME = "android.intent.extra.PACKAGE_NAME"
private const val EXTRA_PERMISSION_GROUP_NAME = "android.intent.extra.PERMISSION_GROUP_NAME"

private val platformGroupNames = mapOf(
    "location" to "android.permission-group.LOCATION",
    "microphone" to "android.permission-group.MICROPHONE",
    "camera" to "android.permission-group.CAMERA",
    "notifications" to "android.permission-group.NOTIFICATIONS",
    "nearby" to "android.permission-group.NEARBY_DEVICES",
    "visual" to "android.permission-group.READ_MEDIA_VISUAL",
    "aural" to "android.permission-group.READ_MEDIA_AURAL",
    "storage" to "android.permission-group.STORAGE",
    "contacts" to "android.permission-group.CONTACTS",
    "calendar" to "android.permission-group.CALENDAR",
    "phone" to "android.permission-group.PHONE",
    "call_log" to "android.permission-group.CALL_LOG",
    "sms" to "android.permission-group.SMS",
    "activity" to "android.permission-group.ACTIVITY_RECOGNITION",
    "sensors" to "android.permission-group.SENSORS",
)

/**
 * Hands off to the platform PermissionController (the documented UI for runtime permissions:
 * one-time grants, background location, …). Needs GRANT_RUNTIME_PERMISSIONS, which this app holds.
 */
private fun openPermissionController(context: Context, intent: Intent, onToast: (String, FranklinTone) -> Unit) {
    val ok = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
    if (!ok) onToast("Permission manager is not available", FranklinTone.Error)
}

private val AppIconBadgeShape = RoundedCornerShape(FranklinShapes.concentric(FranklinShapes.CardRadius, 12.dp))

private val ConfirmSpecialTypes = setOf(
    SpecialAccessType.DeviceAdmin,
    SpecialAccessType.NotificationAccess,
    SpecialAccessType.AllFiles,
)

@Composable
internal fun AppIconBadge(
    packageName: String,
    size: Dp = 30.dp,
    context: Context = LocalContext.current,
) {
    val cached = appIconCache.get(packageName)
    val bmp by produceState<ImageBitmap?>(initialValue = cached, packageName) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { loadAppIcon(context, packageName) }
        }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(AppIconBadgeShape)
            .background(FranklinTheme.colors.surfaceContainerHigh),
    ) {
        bmp?.let { Image(bitmap = it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
    }
}

/** Loads with [loader] on IO; reloads (keeping the old value on screen) whenever [keys] change. */
@Composable
private fun <T> rememberLoaded(vararg keys: Any?, loader: (Context) -> T): T? {
    val context = LocalContext.current
    val state by produceState<T?>(initialValue = null, *keys) {
        value = withContext(Dispatchers.IO) { loader(context) }
    }
    return state
}

@Composable
internal fun AccessRouteScreen(
    route: AccessRoute,
    onNavigate: (AccessRoute) -> Unit,
    onBack: () -> Unit,
    focusKey: String? = null,
    onFocusKey: (String) -> Unit = {},
) {
    when (route) {
        AccessRoute.SpecialHub -> SpecialAccessHub(onNavigate, onBack, focusKey, onFocusKey)
        is AccessRoute.Special -> SpecialAccessList(route.type, route.packageName, onBack)
        AccessRoute.PermissionsHub -> PermissionsHub(onNavigate, onBack, focusKey, onFocusKey)
        is AccessRoute.PermissionGroup -> PermissionGroupApps(route.groupId, onBack)
        is AccessRoute.AppPermissions -> AppPermissionsPage(route.packageName, onBack)
    }
}

private val ExternalLinkTrailing: @Composable (Boolean) -> Unit = { focused ->
    Icon(
        imageVector = FranklinIcons.OpenExternal,
        contentDescription = null,
        modifier = Modifier.size(15.dp),
        tint = if (focused) FranklinTheme.colors.onPrimary else FranklinTheme.colors.onSurfaceMuted,
    )
}

private fun LazyListScope.sectionLabel(key: String, title: String, trailing: String? = null) {
    item(key = key, contentType = "section_label") {
        val colors = FranklinTheme.colors
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .franklinEnter()
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = FranklinTheme.typography.sectionTitle, color = colors.focusSurface)
            if (trailing != null) Text(trailing, style = FranklinTheme.typography.monoTag, color = colors.onSurfaceMuted)
        }
    }
}

@Composable
private fun LoadingRow(modifier: Modifier = Modifier) {
    SettingsNoteRow(text = "Loading…", icon = FranklinIcons.Info, modifier = modifier)
}

// ------------------------------------------------------------------ Special app access hub

@Composable
private fun SpecialAccessHub(
    onNavigate: (AccessRoute) -> Unit,
    onBack: () -> Unit,
    focusKey: String?,
    onFocusKey: (String) -> Unit,
) {
    val summaries = rememberLoaded(Unit) { AppAccess.loadSpecialAccessSummaries(it) }
    val types = SpecialAccessType.entries
    val restoreIdx = remember(focusKey) {
        focusKey?.let { fk -> types.indexOfFirst { it.name == fk }.takeIf { it >= 0 } }
    }
    val listState = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    val restoreFocus = remember { FocusRequester() }
    LaunchedEffect(restoreIdx, summaries != null) {
        if (restoreIdx != null && summaries != null) {
            listState.scrollToItem(restoreIdx + 1)
        }
    }
    FranklinInitialFocusEffect(
        requester = if (restoreIdx != null && summaries != null) restoreFocus else firstFocus,
        key = (summaries != null) to focusKey,
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.focusGroup().focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
    ) {
        item(key = "header", contentType = "header") {
            Box(Modifier.padding(bottom = 13.dp)) {
                SettingsSubpageHeader(
                    title = "Special app access",
                    subtitle = "Powerful abilities apps can only use with your permission.",
                    onBack = onBack,
                )
            }
        }
        itemsIndexed(types, key = { _, t -> t.name }, contentType = { _, _ -> "access_type" }) { idx, type ->
            val s = summaries?.firstOrNull { it.type == type }
            FranklinSettingRow(
                title = type.title,
                subtitle = type.summary,
                leadingIcon = type.icon,
                value = s?.let { "${it.allowed} of ${it.total} ${type.allowedVerb}" } ?: "…",
                valueMonospace = false,
                position = FranklinShapes.groupPosition(idx, types.size),
                onClick = {
                    onFocusKey(type.name)
                    onNavigate(AccessRoute.Special(type))
                },
                modifier = Modifier
                    .then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier)
                    .then(if (type.name == focusKey) Modifier.focusRequester(restoreFocus) else Modifier),
            )
        }
    }
}

// ------------------------------------------------------------------ one special-access list

@Composable
private fun SpecialAccessList(
    type: SpecialAccessType,
    packageFilter: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val toast = LocalSettingsToast.current
    val pinGate = LocalPinGate.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val loaded = rememberLoaded(type, refresh) { AppAccess.loadSpecialAccess(it, type) }
    val pending = remember(type) { mutableStateMapOf<String, Boolean>() }
    var confirm by remember { mutableStateOf<Pair<AccessAppEntry, Boolean>?>(null) }
    var showAll by remember(packageFilter) { mutableStateOf(packageFilter == null) }
    val entries = remember(loaded, showAll, packageFilter) {
        loaded?.let { list -> if (showAll) list else list.filter { it.packageName == packageFilter } }
    }
    val firstFocus = remember { FocusRequester() }
    FranklinInitialFocusEffect(
        requester = firstFocus,
        key = (entries?.isNotEmpty() == true) to showAll,
        enabled = !entries.isNullOrEmpty(),
    )

    fun apply(entry: AccessAppEntry, allowed: Boolean) {
        pending[entry.key] = allowed
        scope.launch {
            val actual = withContext(Dispatchers.IO) { AppAccess.setSpecialAccess(context, type, entry, allowed) }
            pending.remove(entry.key)
            refresh++
            if (actual == allowed) {
                toast(if (allowed) "${type.title}: allowed for ${entry.label}" else "${type.title}: off for ${entry.label}", FranklinTone.Success)
            } else {
                toast("Couldn't change ${type.title.lowercase()} for ${entry.label}", FranklinTone.Error)
            }
        }
    }

    fun request(entry: AccessAppEntry, allowed: Boolean) {
        when {
            entry.lockedReason != null -> toast(entry.lockedReason, FranklinTone.Info)
            allowed && type in ConfirmSpecialTypes ->
                confirm = entry to true
            !allowed && type == SpecialAccessType.DeviceAdmin -> confirm = entry to false
            allowed && type == SpecialAccessType.InstallUnknown ->
                pinGate("Enter your PIN to let ${entry.label} install apps") { apply(entry, true) }
            else -> apply(entry, allowed)
        }
    }

    LazyColumn(
        modifier = Modifier.focusGroup().focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
    ) {
        item(key = "header", contentType = "header") {
            Box(Modifier.padding(bottom = 13.dp)) {
                SettingsSubpageHeader(
                    title = type.title,
                    subtitle = when {
                        entries == null -> type.summary
                        else -> "${type.summary} · ${loaded?.count { it.allowed } ?: 0} of ${loaded?.size ?: 0} ${type.allowedVerb}"
                    },
                    onBack = onBack,
                )
            }
        }
        when {
            entries == null -> item(key = "loading", contentType = "loading") { LoadingRow() }
            entries.isEmpty() -> item(key = "empty", contentType = "empty") {
                val emptyText = if (packageFilter != null && !showAll) {
                    "This app doesn't request ${type.title.lowercase()}."
                } else {
                    when (type) {
                        SpecialAccessType.DeviceAdmin -> "No device admin apps installed."
                        SpecialAccessType.NotificationAccess -> "No apps request notification access."
                        SpecialAccessType.PictureInPicture -> "No installed apps support picture-in-picture."
                        else -> "No installed apps request ${type.title.lowercase()}."
                    }
                }
                SettingsNoteRow(text = emptyText, icon = type.icon)
            }
            else -> {
                itemsIndexed(entries, key = { _, e -> e.key }, contentType = { _, _ -> "access_app" }) { idx, entry ->
                    val checked = pending[entry.key] ?: entry.allowed
                    FranklinToggleRow(
                        title = entry.label,
                        subtitle = entry.lockedReason ?: entry.detail,
                        checked = checked,
                        leadingContent = { AppIconBadge(entry.packageName, context = context) },
                        position = FranklinShapes.groupPosition(idx, entries.size),
                        onToggle = { request(entry, it) },
                        modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    )
                }
            }
        }
        if (!showAll && loaded != null) {
            item(key = "show_all", contentType = "action") {
                Box(Modifier.padding(top = 13.dp)) {
                    FranklinSettingRow(
                        title = "Show all apps",
                        subtitle = "${loaded.size} apps request ${type.title.lowercase()}",
                        position = FranklinShapes.GroupPosition.Single,
                        onClick = { showAll = true },
                    )
                }
            }
        }
    }

    confirm?.let { (entry, allowing) ->
        val policies = if (type == SpecialAccessType.DeviceAdmin && allowing && entry.component != null) {
            rememberLoaded(entry.key) { AppAccess.deviceAdminPolicies(it, entry.component) }
        } else null
        val (title, body, primary) = when (type) {
            SpecialAccessType.DeviceAdmin -> if (allowing) {
                Triple(
                    "Activate ${entry.label} as device admin?",
                    buildString {
                        append("Activating this admin app will allow it to:")
                        policies?.policies?.forEach { append("\n• ").append(it) }
                        if (policies?.policies.isNullOrEmpty()) append("\n• Use device administration policies")
                        policies?.description?.takeIf { it.isNotBlank() }?.let { append("\n\n").append(it) }
                    },
                    "Activate",
                )
            } else {
                Triple(
                    "Deactivate ${entry.label}?",
                    "${entry.label} will no longer be able to manage this TV. It can then be uninstalled.",
                    "Deactivate",
                )
            }
            SpecialAccessType.NotificationAccess -> Triple(
                "Allow notification access for ${entry.label}?",
                "${entry.label} will be able to read all notifications, including personal information such as contact names " +
                    "and message text, dismiss notifications and use their buttons.",
                "Allow",
            )
            else -> Triple(
                "Allow ${entry.label} to manage all files?",
                "${entry.label} will be able to read, modify and delete all files on shared storage and connected USB drives " +
                    "without asking you.",
                "Allow",
            )
        }
        FranklinDialogOverlay(
            title = title,
            body = body,
            primaryLabel = primary,
            destructive = !allowing,
            onPrimary = {
                confirm = null
                if (type == SpecialAccessType.DeviceAdmin && allowing) {
                    pinGate("Enter your PIN to activate a device admin") { apply(entry, true) }
                } else {
                    apply(entry, allowing)
                }
            },
            secondaryLabel = "Cancel",
            onSecondary = { confirm = null },
        )
    }
}

// ------------------------------------------------------------------ App permissions hub

@Composable
private fun PermissionsHub(
    onNavigate: (AccessRoute) -> Unit,
    onBack: () -> Unit,
    focusKey: String?,
    onFocusKey: (String) -> Unit,
) {
    val context = LocalContext.current
    val toast = LocalSettingsToast.current
    val groups = rememberLoaded(Unit) { AppAccess.loadPermissionGroupSummaries(it) }
    val restoreIdx = remember(groups, focusKey) {
        if (focusKey == null || groups == null) null
        else groups.indexOfFirst { it.group.id == focusKey }.takeIf { it >= 0 }
    }
    val listState = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    val restoreFocus = remember { FocusRequester() }
    LaunchedEffect(restoreIdx) {
        if (restoreIdx != null) listState.scrollToItem(restoreIdx + 1)
    }
    FranklinInitialFocusEffect(
        requester = if (restoreIdx != null) restoreFocus else firstFocus,
        key = (groups != null) to focusKey,
        enabled = !groups.isNullOrEmpty(),
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.focusGroup().focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
    ) {
        item(key = "header", contentType = "header") {
            Box(Modifier.padding(bottom = 13.dp)) {
                SettingsSubpageHeader(
                    title = "App permissions",
                    subtitle = "Which apps can use your microphone, location, nearby devices and more.",
                    onBack = onBack,
                )
            }
        }
        when {
            groups == null -> item(key = "loading", contentType = "loading") { LoadingRow() }
            else -> itemsIndexed(groups, key = { _, g -> g.group.id }, contentType = { _, _ -> "perm_group" }) { idx, g ->
                FranklinSettingRow(
                    title = g.group.label,
                    leadingIcon = g.group.icon,
                    value = "${g.allowed} of ${g.total} apps allowed",
                    position = FranklinShapes.groupPosition(idx, groups.size),
                    onClick = {
                        onFocusKey(g.group.id)
                        onNavigate(AccessRoute.PermissionGroup(g.group.id))
                    },
                    modifier = Modifier
                        .then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier)
                        .then(if (g.group.id == focusKey) Modifier.focusRequester(restoreFocus) else Modifier),
                )
            }
        }
        sectionLabel("more_label", "More")
        item(key = "platform", contentType = "external") {
            FranklinSettingRow(
                title = "Permission manager",
                subtitle = "System permission manager: one-time grants, background location, usage history",
                leadingIcon = FranklinIcons.Key,
                position = FranklinShapes.GroupPosition.Single,
                onClick = { openPermissionController(context, Intent(ACTION_MANAGE_PERMISSIONS), toast) },
                trailingContent = ExternalLinkTrailing,
            )
        }
    }
}

private fun grantLabel(g: AppGroupGrant): String = when (g.state) {
    GrantState.Allowed -> if (g.group.background.isNotEmpty()) "Allowed all the time" else "Allowed"
    GrantState.AllowedForeground -> "Allowed while in use"
    GrantState.AllowedSelected -> "Allowed (selected)"
    GrantState.AskEveryTime -> "Ask every time"
    GrantState.Denied -> "Not allowed"
}

@Composable
private fun PermissionGroupApps(
    groupId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val toast = LocalSettingsToast.current
    val group = AppAccess.groupById(groupId)
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val apps = rememberLoaded(groupId, refresh) { AppAccess.loadGroupApps(it, groupId) }
    val pending = remember(groupId) { mutableStateMapOf<String, Boolean>() }
    // Pin initial sort order while on this page so toggling an app never teleports the focused row.
    val pinnedOrder = remember(groupId) { HashMap<String, Int>() }
    val orderedApps = remember(apps) {
        val list = apps ?: return@remember null
        if (pinnedOrder.isEmpty()) {
            list.sortedWith(
                compareByDescending<AppGroupGrant> { it.granted }
                    .thenBy { it.isSystem }
                    .thenBy { it.label.lowercase() },
            ).forEachIndexed { idx, item -> pinnedOrder[item.packageName] = idx }
        }
        list.sortedBy { pinnedOrder[it.packageName] ?: Int.MAX_VALUE }
    }
    val allowedCount = orderedApps?.count { pending[it.packageName] ?: it.granted } ?: 0
    val firstFocus = remember { FocusRequester() }
    FranklinInitialFocusEffect(
        requester = firstFocus,
        key = orderedApps?.isNotEmpty() == true,
        enabled = !orderedApps.isNullOrEmpty(),
    )

    fun toggle(g: AppGroupGrant) {
        if (g.lockedReason != null) {
            toast(g.lockedReason, FranklinTone.Info)
            return
        }
        val target = !(pending[g.packageName] ?: g.granted)
        pending[g.packageName] = target
        scope.launch {
            val result = withContext(Dispatchers.IO) { AppAccess.setGroupGranted(context, g.packageName, groupId, target) }
            pending.remove(g.packageName)
            refresh++
            if (result != null && result.granted == target) {
                toast("${g.group.label} ${if (target) "allowed" else "not allowed"} for ${g.label}", FranklinTone.Success)
            } else {
                toast("Couldn't change ${g.group.label.lowercase()} for ${g.label}", FranklinTone.Error)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.focusGroup().focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
    ) {
        item(key = "header", contentType = "header") {
            SettingsSubpageHeader(
                title = group?.label ?: "Permission",
                subtitle = orderedApps?.let { "$allowedCount of ${it.size} apps allowed · press OK to allow or deny" } ?: "Loading…",
                onBack = onBack,
            )
        }
        when {
            orderedApps == null -> item(key = "loading", contentType = "loading") {
                Box(Modifier.padding(top = 13.dp)) { LoadingRow() }
            }
            orderedApps.isEmpty() -> item(key = "empty", contentType = "empty") {
                Box(Modifier.padding(top = 13.dp)) {
                    SettingsNoteRow(text = "No apps request this permission.", icon = group?.icon)
                }
            }
            else -> {
                sectionLabel("label_apps", "Apps", "${orderedApps.size} APPS")
                itemsIndexed(orderedApps, key = { _, g -> g.packageName }, contentType = { _, _ -> "perm_app" }) { idx, g ->
                    val checked = pending[g.packageName] ?: g.granted
                    FranklinToggleRow(
                        title = g.label,
                        subtitle = g.lockedReason ?: (grantLabel(g) + if (g.isSystem) " · System app" else ""),
                        checked = checked,
                        leadingContent = { AppIconBadge(g.packageName, context = context) },
                        position = FranklinShapes.groupPosition(idx, orderedApps.size),
                        onToggle = { toggle(g) },
                        modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    )
                }
            }
        }
        sectionLabel("more_label", "More")
        item(key = "platform", contentType = "external") {
            FranklinSettingRow(
                title = "Open in permission manager",
                subtitle = "Background access, one-time grants and per-app usage history",
                leadingIcon = FranklinIcons.Key,
                position = FranklinShapes.GroupPosition.Single,
                onClick = {
                    val intent = Intent(ACTION_MANAGE_PERMISSION_APPS)
                        .putExtra(EXTRA_PERMISSION_GROUP_NAME, platformGroupNames[groupId] ?: groupId)
                    openPermissionController(context, intent, toast)
                },
                trailingContent = ExternalLinkTrailing,
            )
        }
    }
}

// ------------------------------------------------------------------ one app's permissions

@Composable
internal fun AppPermissionsPage(packageName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val toast = LocalSettingsToast.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val label = rememberLoaded(packageName) { AppAccess.installedApp(it, packageName)?.label } ?: packageName
    val groups = rememberLoaded(packageName, refresh) { AppAccess.loadAppGroups(it, packageName) }
    val pending = remember(packageName) { mutableStateMapOf<String, Boolean>() }
    val firstFocus = remember { FocusRequester() }
    FranklinInitialFocusEffect(
        requester = firstFocus,
        key = groups?.isNotEmpty() == true,
        enabled = !groups.isNullOrEmpty(),
    )

    fun toggle(g: AppGroupGrant) {
        if (g.lockedReason != null) {
            toast(g.lockedReason, FranklinTone.Info)
            return
        }
        val target = !(pending[g.group.id] ?: g.granted)
        pending[g.group.id] = target
        scope.launch {
            val result = withContext(Dispatchers.IO) { AppAccess.setGroupGranted(context, packageName, g.group.id, target) }
            pending.remove(g.group.id)
            refresh++
            if (result != null && result.granted == target) {
                toast("${g.group.label} ${if (target) "allowed" else "not allowed"}", FranklinTone.Success)
            } else {
                toast("Couldn't change ${g.group.label.lowercase()}", FranklinTone.Error)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.focusGroup().focusRestorer(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(FranklinShapes.GroupGap),
    ) {
        item(key = "header", contentType = "header") {
            Box(Modifier.padding(bottom = 13.dp)) {
                SettingsSubpageHeader(
                    title = "Permissions",
                    subtitle = groups?.let { gs -> "$label · ${gs.count { pending[it.group.id] ?: it.granted }} of ${gs.size} allowed" } ?: label,
                    onBack = onBack,
                )
            }
        }
        when {
            groups == null -> item(key = "loading", contentType = "loading") { LoadingRow() }
            groups.isEmpty() -> item(key = "empty", contentType = "empty") {
                SettingsNoteRow(text = "$label doesn't ask for any runtime permission.", icon = FranklinIcons.Info)
            }
            else -> itemsIndexed(groups, key = { _, g -> g.group.id }, contentType = { _, _ -> "app_perm" }) { idx, g ->
                val checked = pending[g.group.id] ?: g.granted
                FranklinToggleRow(
                    title = g.group.label,
                    subtitle = g.lockedReason ?: grantLabel(g),
                    checked = checked,
                    leadingIcon = g.group.icon,
                    position = FranklinShapes.groupPosition(idx, groups.size),
                    onToggle = { toggle(g) },
                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
        sectionLabel("more_label", "More")
        item(key = "platform", contentType = "external") {
            FranklinSettingRow(
                title = "Open in permission manager",
                subtitle = "All the time / while in use, one-time grants and more",
                leadingIcon = FranklinIcons.Key,
                position = FranklinShapes.GroupPosition.Single,
                onClick = {
                    openPermissionController(context, Intent(ACTION_MANAGE_APP_PERMISSIONS).putExtra(EXTRA_PACKAGE_NAME, packageName), toast)
                },
                trailingContent = ExternalLinkTrailing,
            )
        }
    }
}
