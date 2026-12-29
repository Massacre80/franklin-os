package com.jio.franklin.settings

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.admin.DeviceAdminInfo
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.storage.StorageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.graphics.vector.ImageVector
import com.jio.franklin.ui.icons.FranklinIcons
import java.util.Locale

private const val TAG = "FranklinAppAccess"

/**
 * Real data and controls behind Privacy → Special app access, App permissions, device admin apps,
 * accessibility services and the per-app App info page.
 *
 * Mirrors what AOSP Settings / TvSettings / PermissionController do, with the APIs this
 * platform-signed privileged app holds (see privapp-permissions-franklin-settings.xml):
 *  - app ops (MANAGE_APP_OPS_MODES): overlay, write settings, usage, unknown sources, PiP use
 *    per-package modes; all files and exact alarms use per-uid modes, exactly like AOSP Settings;
 *  - runtime permissions (GRANT/REVOKE_RUNTIME_PERMISSIONS, GET_RUNTIME_PERMISSIONS);
 *  - notification listeners (MANAGE_NOTIFICATION_LISTENERS), device admins (MANAGE_DEVICE_ADMINS);
 *  - storage stats (PACKAGE_USAGE_STATS), cache / data clearing (DELETE_CACHE_FILES,
 *    CLEAR_APP_USER_DATA), enable/disable (CHANGE_COMPONENT_ENABLED_STATE).
 * System and @SystemApi methods are reached by reflection (compileSdk is the public SDK; this
 * app is platform-signed so hidden-API checks do not apply).
 */

/** The special app access types AOSP Settings lists under Special app access. */
enum class SpecialAccessType(
    val title: String,
    val summary: String,
    val icon: ImageVector,
    /** Permission an app must request to be listed (null: listed by other means). */
    val permission: String?,
    val op: String?,
    val uidMode: Boolean = false,
    /** Mode written when the user turns access off (AOSP uses IGNORED only for usage access). */
    val denyMode: Int = AppOpsManager.MODE_ERRORED,
    val allowedVerb: String,
) {
    DeviceAdmin(
        "Device admin apps", "Apps that can lock, wipe or set policies on this TV",
        FranklinIcons.DeviceAdmin, null, null, allowedVerb = "active",
    ),
    Overlay(
        "Display over other apps", "Draw on top of other apps, such as floating players",
        FranklinIcons.Overlay, Manifest.permission.SYSTEM_ALERT_WINDOW, AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
        allowedVerb = "allowed",
    ),
    NotificationAccess(
        "Notification access", "Read all notifications, including personal information",
        FranklinIcons.Notifications, null, null, allowedVerb = "allowed",
    ),
    PictureInPicture(
        "Picture-in-picture", "Keep playing video in a small window over other apps",
        FranklinIcons.PictureInPicture, null, AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
        denyMode = AppOpsManager.MODE_IGNORED, allowedVerb = "allowed",
    ),
    UsageAccess(
        "Usage access", "See which apps you use, how often, and your language and carrier",
        FranklinIcons.UsageStats, Manifest.permission.PACKAGE_USAGE_STATS, AppOpsManager.OPSTR_GET_USAGE_STATS,
        denyMode = AppOpsManager.MODE_IGNORED, allowedVerb = "allowed",
    ),
    WriteSettings(
        "Modify system settings", "Change system settings such as brightness and timeouts",
        FranklinIcons.EditSettings, Manifest.permission.WRITE_SETTINGS, AppOpsManager.OPSTR_WRITE_SETTINGS,
        allowedVerb = "allowed",
    ),
    AllFiles(
        "All files access", "Read, change and delete every file in shared storage and USB drives",
        FranklinIcons.Folder, Manifest.permission.MANAGE_EXTERNAL_STORAGE, "android:manage_external_storage",
        uidMode = true, allowedVerb = "allowed",
    ),
    InstallUnknown(
        "Install unknown apps", "Install APK files from sources other than the Play Store",
        FranklinIcons.InstallApps, Manifest.permission.REQUEST_INSTALL_PACKAGES, "android:request_install_packages",
        allowedVerb = "allowed",
    ),
    ExactAlarms(
        "Alarms & reminders", "Schedule exact alarms, such as recording and programme reminders",
        FranklinIcons.Alarm, Manifest.permission.SCHEDULE_EXACT_ALARM, "android:schedule_exact_alarm",
        uidMode = true, allowedVerb = "allowed",
    ),
}

/** One app (or one component of an app) in a special-access list. */
data class AccessAppEntry(
    val key: String,
    val packageName: String,
    val label: String,
    val detail: String,
    val uid: Int,
    val allowed: Boolean,
    val isSystem: Boolean,
    /** Why the state can't be changed here (device owner, always-allowed, system fixed), or null. */
    val lockedReason: String? = null,
    val component: ComponentName? = null,
)

data class SpecialAccessSummary(val type: SpecialAccessType, val allowed: Int, val total: Int)

/** A platform runtime-permission group as PermissionController shows it. */
data class PermissionGroupDef(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val foreground: List<String>,
    val background: List<String> = emptyList(),
)

enum class GrantState { Allowed, AllowedForeground, AllowedSelected, AskEveryTime, Denied }

data class AppGroupGrant(
    val packageName: String,
    val label: String,
    val uid: Int,
    val isSystem: Boolean,
    val group: PermissionGroupDef,
    val state: GrantState,
    val lockedReason: String?,
) {
    val granted: Boolean get() = state != GrantState.Denied && state != GrantState.AskEveryTime
}

data class PermissionGroupSummary(val group: PermissionGroupDef, val allowed: Int, val total: Int)

data class AppStorageInfo(
    val appBytes: Long = 0L,
    val dataBytes: Long = 0L,
    val cacheBytes: Long = 0L,
) {
    val totalBytes: Long get() = appBytes + dataBytes
}

data class AppDetails(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val targetSdk: Int,
    val isSystem: Boolean,
    val isUpdatedSystem: Boolean,
    val enabled: Boolean,
    val canDisable: Boolean,
    val updatedAt: Long,
    val installerLabel: String?,
    val storage: AppStorageInfo?,
    val grantedGroups: List<String>,
    val requestedGroupCount: Int,
    val notificationsRequested: Boolean,
    val notificationsAllowed: Boolean,
    val notificationsLocked: Boolean,
    val launchIntent: Intent?,
)

data class DeviceStorageBreakdown(
    val totalBytes: Long,
    val freeBytes: Long,
    val appsBytes: Long,
    val cacheBytes: Long,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
}

data class RecentAppItem(val app: InstalledAppItem, val sizeBytes: Long?)

data class DeviceAdminPolicyInfo(val label: String, val policies: List<String>, val description: String?)

object AppAccess {

    private const val OWN_PACKAGE = "com.jio.franklin.settings"

    // PackageManager.FLAG_PERMISSION_* (@SystemApi, values fixed since API 23/29).
    private const val FLAG_USER_SET = 1 shl 0
    private const val FLAG_USER_FIXED = 1 shl 1
    private const val FLAG_POLICY_FIXED = 1 shl 2
    private const val FLAG_REVOKED_COMPAT = 1 shl 3
    private const val FLAG_SYSTEM_FIXED = 1 shl 4
    private const val FLAG_REVIEW_REQUIRED = 1 shl 6
    private const val FLAG_ONE_TIME = 1 shl 16

    // ActivityInfo.FLAG_SUPPORTS_PICTURE_IN_PICTURE (@hide).
    private const val FLAG_SUPPORTS_PIP = 0x400000

    private val pmClass = PackageManager::class.java
    private val intType = Int::class.javaPrimitiveType
    private val boolType = Boolean::class.javaPrimitiveType

    // ---------------------------------------------------------------- shared helpers

    private fun isSystem(ai: ApplicationInfo): Boolean =
        (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0

    /** Core platform uids (system, phone, bluetooth, nfc …) and this app are never listed. */
    private fun listable(ai: ApplicationInfo?): Boolean {
        if (ai == null) return false
        if (ai.packageName == OWN_PACKAGE) return false
        return (ai.uid % 100_000) >= Process.FIRST_APPLICATION_UID
    }

    private fun label(pm: PackageManager, ai: ApplicationInfo): String =
        runCatching { pm.getApplicationLabel(ai).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: ai.packageName

    private fun installedPackages(pm: PackageManager, flags: Int): List<PackageInfo> = runCatching {
        pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
    }.getOrDefault(emptyList())

    private fun sortEntries(list: List<AccessAppEntry>) =
        list.sortedWith(compareBy<AccessAppEntry> { it.isSystem }.thenBy { it.label.lowercase(Locale.ROOT) })

    private fun rawMode(appOps: AppOpsManager?, op: String, uid: Int, pkg: String): Int = runCatching {
        if (appOps == null) return@runCatching AppOpsManager.MODE_DEFAULT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            appOps.checkOpRawNoThrow(op, uid, pkg, null)
        } else {
            @Suppress("DEPRECATION")
            appOps.unsafeCheckOpRawNoThrow(op, uid, pkg)
        }
    }.getOrDefault(AppOpsManager.MODE_DEFAULT)

    private fun setPackageMode(appOps: AppOpsManager, op: String, uid: Int, pkg: String, mode: Int) {
        AppOpsManager::class.java
            .getMethod("setMode", String::class.java, intType, String::class.java, intType)
            .invoke(appOps, op, uid, pkg, mode)
    }

    private fun setUidMode(appOps: AppOpsManager, op: String, uid: Int, mode: Int) {
        AppOpsManager::class.java
            .getMethod("setUidMode", String::class.java, intType, intType)
            .invoke(appOps, op, uid, mode)
    }

    private fun requested(pkg: PackageInfo, perm: String): Boolean = pkg.requestedPermissions?.contains(perm) == true

    private fun grantedAtInstall(pkg: PackageInfo, perm: String): Boolean {
        val idx = pkg.requestedPermissions?.indexOf(perm) ?: -1
        if (idx < 0) return false
        val flags = pkg.requestedPermissionsFlags ?: return false
        return idx < flags.size && (flags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
    }

    // ---------------------------------------------------------------- special app access

    fun loadSpecialAccess(context: Context, type: SpecialAccessType): List<AccessAppEntry> = when (type) {
        SpecialAccessType.DeviceAdmin -> loadDeviceAdmins(context)
        SpecialAccessType.NotificationAccess -> loadNotificationListeners(context)
        SpecialAccessType.PictureInPicture -> loadPipApps(context)
        else -> loadAppOpApps(context, type, installedPackages(context.packageManager, PackageManager.GET_PERMISSIONS))
    }

    fun loadSpecialAccessSummaries(context: Context): List<SpecialAccessSummary> {
        val withPerms = installedPackages(context.packageManager, PackageManager.GET_PERMISSIONS)
        return SpecialAccessType.entries.map { type ->
            val list = when (type) {
                SpecialAccessType.DeviceAdmin -> loadDeviceAdmins(context)
                SpecialAccessType.NotificationAccess -> loadNotificationListeners(context)
                SpecialAccessType.PictureInPicture -> loadPipApps(context)
                else -> loadAppOpApps(context, type, withPerms)
            }
            SpecialAccessSummary(type, list.count { it.allowed }, list.size)
        }
    }

    private fun loadAppOpApps(context: Context, type: SpecialAccessType, pkgs: List<PackageInfo>): List<AccessAppEntry> {
        val pm = context.packageManager
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val perm = type.permission ?: return emptyList()
        val op = type.op ?: return emptyList()
        return sortEntries(pkgs.mapNotNull { pkg ->
            val ai = pkg.applicationInfo
            if (!listable(ai) || ai == null || !requested(pkg, perm)) return@mapNotNull null
            val mode = rawMode(appOps, op, ai.uid, pkg.packageName)
            var locked: String? = null
            val allowed = when (type) {
                // AOSP AppStateInstallAppsBridge: only an explicit ALLOWED lets an app install.
                SpecialAccessType.InstallUnknown -> mode == AppOpsManager.MODE_ALLOWED
                SpecialAccessType.ExactAlarms -> {
                    if (ai.targetSdkVersion < Build.VERSION_CODES.S) return@mapNotNull null
                    if (requested(pkg, "android.permission.USE_EXACT_ALARM")) {
                        locked = "Always allowed (alarm clock or calendar app)"
                        true
                    } else when (mode) {
                        AppOpsManager.MODE_ALLOWED -> true
                        AppOpsManager.MODE_DEFAULT -> ai.targetSdkVersion < Build.VERSION_CODES.TIRAMISU
                        else -> false
                    }
                }
                // Overlay, write settings, usage access, all files: the AOSP bridges fall back to
                // the install-time grant when the op is still at its default.
                else -> when (mode) {
                    AppOpsManager.MODE_DEFAULT -> grantedAtInstall(pkg, perm)
                    AppOpsManager.MODE_ALLOWED, AppOpsManager.MODE_FOREGROUND -> true
                    else -> false
                }
            }
            AccessAppEntry(
                key = pkg.packageName,
                packageName = pkg.packageName,
                label = label(pm, ai),
                detail = if (isSystem(ai)) "System app" else "Installed app",
                uid = ai.uid,
                allowed = allowed,
                isSystem = isSystem(ai),
                lockedReason = locked,
            )
        })
    }

    private fun loadPipApps(context: Context): List<AccessAppEntry> {
        val pm = context.packageManager
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val pkgs = installedPackages(pm, PackageManager.GET_ACTIVITIES)
        return sortEntries(pkgs.mapNotNull { pkg ->
            val ai = pkg.applicationInfo
            if (!listable(ai) || ai == null) return@mapNotNull null
            val supports = pkg.activities.orEmpty().any { act -> supportsPip(act) }
            if (!supports) return@mapNotNull null
            val mode = rawMode(appOps, AppOpsManager.OPSTR_PICTURE_IN_PICTURE, ai.uid, pkg.packageName)
            AccessAppEntry(
                key = pkg.packageName,
                packageName = pkg.packageName,
                label = label(pm, ai),
                detail = if (isSystem(ai)) "System app" else "Installed app",
                uid = ai.uid,
                // PiP defaults to allowed.
                allowed = mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT,
                isSystem = isSystem(ai),
            )
        })
    }

    private fun supportsPip(act: ActivityInfo): Boolean = runCatching {
        ActivityInfo::class.java.getMethod("supportsPictureInPicture").invoke(act) as Boolean
    }.getOrElse { (act.flags and FLAG_SUPPORTS_PIP) != 0 }

    private fun loadNotificationListeners(context: Context): List<AccessAppEntry> {
        val pm = context.packageManager
        val services = runCatching {
            pm.queryIntentServices(
                Intent(NotificationListenerService.SERVICE_INTERFACE),
                PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
            )
        }.getOrDefault(emptyList())
        val enabled = enabledNotificationListeners(context)
        return sortEntries(services.mapNotNull { ri ->
            val si = ri.serviceInfo ?: return@mapNotNull null
            if (si.permission != Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE) return@mapNotNull null
            val ai = si.applicationInfo
            if (!listable(ai)) return@mapNotNull null
            val cn = ComponentName(si.packageName, si.name)
            val serviceLabel = runCatching { ri.loadLabel(pm).toString() }.getOrNull()
            val appLabel = label(pm, ai)
            AccessAppEntry(
                key = cn.flattenToString(),
                packageName = si.packageName,
                label = appLabel,
                detail = serviceLabel?.takeIf { it != appLabel } ?: si.name.substringAfterLast('.'),
                uid = ai.uid,
                allowed = enabled.contains(cn),
                isSystem = isSystem(ai),
                component = cn,
            )
        })
    }

    private fun enabledNotificationListeners(context: Context): Set<ComponentName> {
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        val viaApi = if (nm != null) {
            runCatching {
                @Suppress("UNCHECKED_CAST")
                (nm.javaClass.getMethod("getEnabledNotificationListeners").invoke(nm) as List<ComponentName>).toSet()
            }.getOrNull()
        } else {
            null
        }
        if (viaApi != null) return viaApi
        return runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
                .split(':').mapNotNull { ComponentName.unflattenFromString(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    private fun loadDeviceAdmins(context: Context): List<AccessAppEntry> {
        val pm = context.packageManager
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val receivers = runCatching {
            pm.queryBroadcastReceivers(
                Intent(DeviceAdminReceiver.ACTION_DEVICE_ADMIN_ENABLED),
                PackageManager.ResolveInfoFlags.of(
                    (PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS).toLong(),
                ),
            )
        }.getOrDefault(emptyList())
        val active = runCatching { dpm?.activeAdmins.orEmpty().toSet() }.getOrDefault(emptySet())
        val fromReceivers = receivers.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            if (ai.permission != Manifest.permission.BIND_DEVICE_ADMIN) return@mapNotNull null
            ComponentName(ai.packageName, ai.name) to ri
        }
        // An active admin whose receiver no longer matches the query still has to be shown.
        val components = (fromReceivers.map { it.first } + active).distinct()
        return sortEntries(components.mapNotNull { cn ->
            val ai = runCatching {
                pm.getApplicationInfo(cn.packageName, PackageManager.ApplicationInfoFlags.of(0L))
            }.getOrNull() ?: return@mapNotNull null
            if (ai.packageName == OWN_PACKAGE) return@mapNotNull null
            val ri = fromReceivers.firstOrNull { it.first == cn }?.second
            val desc = runCatching { ri?.let { DeviceAdminInfo(context, it).loadDescription(pm)?.toString() } }.getOrNull()
            val owner = isDeviceOrProfileOwner(dpm, cn.packageName)
            AccessAppEntry(
                key = cn.flattenToString(),
                packageName = cn.packageName,
                label = label(pm, ai),
                detail = desc?.takeIf { it.isNotBlank() } ?: cn.shortClassName,
                uid = ai.uid,
                allowed = active.contains(cn),
                isSystem = isSystem(ai),
                lockedReason = if (owner && active.contains(cn)) "Device owner: remove from the app that manages this TV" else null,
                component = cn,
            )
        })
    }

    private fun isDeviceOrProfileOwner(dpm: DevicePolicyManager?, pkg: String): Boolean = runCatching {
        dpm != null && (dpm.isDeviceOwnerApp(pkg) || dpm.isProfileOwnerApp(pkg))
    }.getOrDefault(false)

    fun deviceAdminPolicies(context: Context, component: ComponentName): DeviceAdminPolicyInfo? = runCatching {
        val pm = context.packageManager
        val ri = pm.queryBroadcastReceivers(
            Intent(DeviceAdminReceiver.ACTION_DEVICE_ADMIN_ENABLED).setComponent(component),
            PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
        ).firstOrNull() ?: return null
        val info = DeviceAdminInfo(context, ri)
        val names = listOf(
            DeviceAdminInfo.USES_POLICY_WIPE_DATA to "Erase all data (factory reset)",
            DeviceAdminInfo.USES_POLICY_RESET_PASSWORD to "Change the screen lock",
            DeviceAdminInfo.USES_POLICY_LIMIT_PASSWORD to "Set password rules",
            DeviceAdminInfo.USES_POLICY_WATCH_LOGIN to "Monitor screen unlock attempts",
            DeviceAdminInfo.USES_POLICY_FORCE_LOCK to "Lock the screen",
            DeviceAdminInfo.USES_POLICY_EXPIRE_PASSWORD to "Set lock-screen password expiration",
            DeviceAdminInfo.USES_ENCRYPTED_STORAGE to "Require stored app data to be encrypted",
            DeviceAdminInfo.USES_POLICY_DISABLE_CAMERA to "Disable cameras",
            DeviceAdminInfo.USES_POLICY_DISABLE_KEYGUARD_FEATURES to "Disable some screen lock features",
        )
        DeviceAdminPolicyInfo(
            label = info.loadLabel(pm).toString(),
            policies = names.filter { (p, _) -> runCatching { info.usesPolicy(p) }.getOrDefault(false) }.map { it.second },
            description = runCatching { info.loadDescription(pm)?.toString() }.getOrNull(),
        )
    }.getOrNull()

    /** Changes one app's special access. Returns the state actually in effect afterwards. */
    fun setSpecialAccess(context: Context, type: SpecialAccessType, entry: AccessAppEntry, allowed: Boolean): Boolean {
        runCatching {
            when (type) {
                SpecialAccessType.DeviceAdmin -> setDeviceAdminActive(context, entry.component ?: return false, allowed)
                SpecialAccessType.NotificationAccess -> setNotificationListenerGranted(context, entry.component ?: return false, allowed)
                else -> {
                    val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
                    val op = type.op ?: return false
                    val mode = if (allowed) AppOpsManager.MODE_ALLOWED else type.denyMode
                    if (type.uidMode) {
                        // Reset any stale package-mode override so uid-mode is always authoritative.
                        runCatching { setPackageMode(appOps, op, entry.uid, entry.packageName, AppOpsManager.MODE_DEFAULT) }
                        setUidMode(appOps, op, entry.uid, mode)
                    } else {
                        setPackageMode(appOps, op, entry.uid, entry.packageName, mode)
                    }
                }
            }
        }
        return loadSpecialAccess(context, type).firstOrNull { it.key == entry.key }?.allowed ?: allowed
    }

    private fun setDeviceAdminActive(context: Context, component: ComponentName, active: Boolean) {
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return
        if (active) {
            DevicePolicyManager::class.java
                .getMethod("setActiveAdmin", ComponentName::class.java, boolType)
                .invoke(dpm, component, false)
        } else {
            // Holders of MANAGE_DEVICE_ADMINS may remove any admin that isn't a device/profile owner.
            dpm.removeActiveAdmin(component)
        }
    }

    private fun setNotificationListenerGranted(context: Context, component: ComponentName, granted: Boolean) {
        val nm = context.getSystemService(android.app.NotificationManager::class.java) ?: return
        val cls = nm.javaClass
        val withUserSet = runCatching {
            cls.getMethod("setNotificationListenerAccessGranted", ComponentName::class.java, boolType, boolType)
                .invoke(nm, component, granted, true)
        }
        if (withUserSet.isFailure) {
            cls.getMethod("setNotificationListenerAccessGranted", ComponentName::class.java, boolType)
                .invoke(nm, component, granted)
        }
    }

    // ---------------------------------------------------------------- runtime permissions

    /** The platform permission groups, with the same membership as PermissionController. */
    val permissionGroups: List<PermissionGroupDef> = listOf(
        PermissionGroupDef(
            "location", "Location", FranklinIcons.Location,
            listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
        ),
        PermissionGroupDef("microphone", "Microphone", FranklinIcons.Mic, listOf(Manifest.permission.RECORD_AUDIO)),
        PermissionGroupDef("camera", "Camera", FranklinIcons.Camera, listOf(Manifest.permission.CAMERA)),
        PermissionGroupDef("notifications", "Notifications", FranklinIcons.Notifications, listOf("android.permission.POST_NOTIFICATIONS")),
        PermissionGroupDef(
            "nearby", "Nearby devices", FranklinIcons.NearbyDevices,
            listOf(
                "android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT",
                "android.permission.BLUETOOTH_ADVERTISE", "android.permission.NEARBY_WIFI_DEVICES",
                "android.permission.ACCESS_LOCAL_NETWORK",
                "android.permission.UWB_RANGING", "android.permission.RANGING",
            ),
        ),
        PermissionGroupDef(
            "visual", "Photos & videos", FranklinIcons.Photos,
            listOf(
                "android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
            ),
        ),
        PermissionGroupDef("aural", "Music & audio", FranklinIcons.Music, listOf("android.permission.READ_MEDIA_AUDIO")),
        PermissionGroupDef(
            "storage", "Files", FranklinIcons.Folder,
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
        ),
        PermissionGroupDef(
            "contacts", "Contacts", FranklinIcons.Contacts,
            listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.GET_ACCOUNTS),
        ),
        PermissionGroupDef(
            "calendar", "Calendar", FranklinIcons.Calendar,
            listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
        ),
        PermissionGroupDef(
            "phone", "Phone", FranklinIcons.Phone,
            listOf(
                Manifest.permission.READ_PHONE_STATE, "android.permission.READ_PHONE_NUMBERS",
                Manifest.permission.CALL_PHONE, "android.permission.ANSWER_PHONE_CALLS",
                Manifest.permission.ADD_VOICEMAIL, Manifest.permission.USE_SIP, "android.permission.ACCEPT_HANDOVER",
            ),
        ),
        PermissionGroupDef(
            "call_log", "Call logs", FranklinIcons.CallLog,
            listOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG, "android.permission.PROCESS_OUTGOING_CALLS"),
        ),
        PermissionGroupDef(
            "sms", "SMS", FranklinIcons.Sms,
            listOf(
                Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS,
                Manifest.permission.RECEIVE_WAP_PUSH, Manifest.permission.RECEIVE_MMS,
            ),
        ),
        PermissionGroupDef("activity", "Physical activity", FranklinIcons.Activity, listOf("android.permission.ACTIVITY_RECOGNITION")),
        PermissionGroupDef(
            "sensors", "Body sensors", FranklinIcons.BodySensors,
            listOf(Manifest.permission.BODY_SENSORS),
            listOf("android.permission.BODY_SENSORS_BACKGROUND"),
        ),
    )

    fun groupById(id: String): PermissionGroupDef? = permissionGroups.firstOrNull { it.id == id }

    private val runtimeCache = HashMap<String, Boolean>()

    /** True when [perm] is a runtime (dangerous) permission on this build. */
    private fun isRuntime(pm: PackageManager, perm: String): Boolean = synchronized(runtimeCache) {
        runtimeCache.getOrPut(perm) {
            runCatching { pm.getPermissionInfo(perm, 0).protection == PermissionInfo.PROTECTION_DANGEROUS }
                .getOrDefault(false)
        }
    }

    private fun permissionFlags(pm: PackageManager, perm: String, pkg: String): Int = runCatching {
        pmClass.getMethod("getPermissionFlags", String::class.java, String::class.java, UserHandle::class.java)
            .invoke(pm, perm, pkg, Process.myUserHandle()) as Int
    }.getOrDefault(0)

    private fun updateFlags(pm: PackageManager, perm: String, pkg: String, mask: Int, values: Int) {
        runCatching {
            pmClass.getMethod(
                "updatePermissionFlags", String::class.java, String::class.java, intType, intType, UserHandle::class.java,
            ).invoke(pm, perm, pkg, mask, values, Process.myUserHandle())
        }
    }

    private fun grantPerm(pm: PackageManager, pkg: String, perm: String) {
        pmClass.getMethod("grantRuntimePermission", String::class.java, String::class.java, UserHandle::class.java)
            .invoke(pm, pkg, perm, Process.myUserHandle())
    }

    private fun revokePerm(pm: PackageManager, pkg: String, perm: String) {
        pmClass.getMethod("revokeRuntimePermission", String::class.java, String::class.java, UserHandle::class.java)
            .invoke(pm, pkg, perm, Process.myUserHandle())
    }

    private fun groupGrant(pm: PackageManager, pkg: PackageInfo, group: PermissionGroupDef): AppGroupGrant? {
        val ai = pkg.applicationInfo ?: return null
        val fg = group.foreground.filter { requested(pkg, it) && isRuntime(pm, it) }
        if (fg.isEmpty()) return null
        val bg = group.background.filter { requested(pkg, it) && isRuntime(pm, it) }
        val legacy = ai.targetSdkVersion < Build.VERSION_CODES.M
        val fgFlags = fg.associateWith { permissionFlags(pm, it, pkg.packageName) }
        fun isGranted(perm: String, flags: Int): Boolean =
            if (legacy) (flags and FLAG_REVOKED_COMPAT) == 0 else grantedAtInstall(pkg, perm)
        val anyFg = fg.any { isGranted(it, fgFlags.getValue(it)) }
        val anyBg = bg.any { isGranted(it, permissionFlags(pm, it, pkg.packageName)) }
        val oneTime = fgFlags.values.any { (it and FLAG_ONE_TIME) != 0 }
        val selectedVisualOnly = group.id == "visual" && anyFg &&
            fg.none {
                (it == "android.permission.READ_MEDIA_IMAGES" || it == "android.permission.READ_MEDIA_VIDEO") &&
                    isGranted(it, fgFlags.getValue(it))
            }
        val state = when {
            anyFg && oneTime -> GrantState.AskEveryTime
            selectedVisualOnly -> GrantState.AllowedSelected
            anyFg && group.background.isNotEmpty() && !anyBg -> GrantState.AllowedForeground
            anyFg -> GrantState.Allowed
            else -> GrantState.Denied
        }
        val allFlags = fgFlags.values.fold(0) { a, b -> a or b }
        val locked = when {
            (allFlags and FLAG_SYSTEM_FIXED) != 0 -> "Required by the system"
            (allFlags and FLAG_POLICY_FIXED) != 0 -> "Managed by device policy"
            else -> null
        }
        return AppGroupGrant(
            packageName = pkg.packageName,
            label = label(pm, ai),
            uid = ai.uid,
            isSystem = isSystem(ai),
            group = group,
            state = state,
            lockedReason = locked,
        )
    }

    fun loadPermissionGroupSummaries(context: Context): List<PermissionGroupSummary> {
        val pm = context.packageManager
        val pkgs = installedPackages(pm, PackageManager.GET_PERMISSIONS).filter { listable(it.applicationInfo) }
        return permissionGroups.mapNotNull { group ->
            val grants = pkgs.mapNotNull { groupGrant(pm, it, group) }
            if (grants.isEmpty()) null else PermissionGroupSummary(group, grants.count { it.granted }, grants.size)
        }
    }

    fun loadGroupApps(context: Context, groupId: String): List<AppGroupGrant> {
        val pm = context.packageManager
        val group = groupById(groupId) ?: return emptyList()
        return installedPackages(pm, PackageManager.GET_PERMISSIONS)
            .filter { listable(it.applicationInfo) }
            .mapNotNull { groupGrant(pm, it, group) }
            .sortedWith(compareBy<AppGroupGrant> { it.isSystem }.thenBy { it.label.lowercase(Locale.ROOT) })
    }

    fun loadAppGroups(context: Context, packageName: String): List<AppGroupGrant> {
        val pm = context.packageManager
        val pkg = runCatching {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        }.getOrNull() ?: return emptyList()
        return permissionGroups.mapNotNull { groupGrant(pm, pkg, it) }
    }

    /**
     * Grants or revokes a whole group for one app the way PermissionController's Allow / Don't
     * allow does: foreground permissions granted (background location stays a separate choice),
     * USER_SET recorded, one-time / review / user-fixed cleared. Returns the resulting state.
     */
    fun setGroupGranted(context: Context, packageName: String, groupId: String, granted: Boolean): AppGroupGrant? {
        val pm = context.packageManager
        val group = groupById(groupId) ?: return null
        val pkg = runCatching {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        }.getOrNull() ?: return null
        val ai = pkg.applicationInfo ?: return null
        val legacy = ai.targetSdkVersion < Build.VERSION_CODES.M
        val fg = group.foreground.filter { requested(pkg, it) && isRuntime(pm, it) }
        val bg = group.background.filter { requested(pkg, it) && isRuntime(pm, it) }
        val targets = if (granted) fg else fg + bg
        targets.forEach { perm ->
            val flags = permissionFlags(pm, perm, packageName)
            if ((flags and (FLAG_SYSTEM_FIXED or FLAG_POLICY_FIXED)) != 0) return@forEach
            val ok = runCatching {
                if (legacy) {
                    updateFlags(pm, perm, packageName, FLAG_REVOKED_COMPAT, if (granted) 0 else FLAG_REVOKED_COMPAT)
                } else if (granted) {
                    grantPerm(pm, packageName, perm)
                } else {
                    revokePerm(pm, packageName, perm)
                }
                true
            }.getOrDefault(false)
            if (ok) {
                updateFlags(
                    pm, perm, packageName,
                    FLAG_USER_SET or FLAG_USER_FIXED or FLAG_ONE_TIME or FLAG_REVIEW_REQUIRED,
                    FLAG_USER_SET,
                )
            }
        }
        return loadAppGroups(context, packageName).firstOrNull { it.group.id == groupId }
    }

    // ---------------------------------------------------------------- app info

    fun loadAppDetails(context: Context, packageName: String): AppDetails? {
        val pm = context.packageManager
        val pkg = runCatching {
            pm.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(
                    (PackageManager.GET_PERMISSIONS or PackageManager.MATCH_DISABLED_COMPONENTS).toLong(),
                ),
            )
        }.getOrNull() ?: return null
        val ai = pkg.applicationInfo ?: return null
        val groups = permissionGroups.mapNotNull { groupGrant(pm, pkg, it) }
        val notif = groups.firstOrNull { it.group.id == "notifications" }
        val installer = runCatching {
            pm.getInstallSourceInfo(packageName).installingPackageName?.let { inst ->
                runCatching {
                    pm.getApplicationLabel(
                        pm.getApplicationInfo(inst, PackageManager.ApplicationInfoFlags.of(0L)),
                    ).toString()
                }.getOrDefault(inst)
            }
        }.getOrNull()
        val enabledSetting = runCatching { pm.getApplicationEnabledSetting(packageName) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val enabled = ai.enabled && enabledSetting != PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER &&
            enabledSetting != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        return AppDetails(
            packageName = packageName,
            label = label(pm, ai),
            versionName = pkg.versionName ?: "—",
            versionCode = pkg.longVersionCode,
            targetSdk = ai.targetSdkVersion,
            isSystem = isSystem(ai),
            isUpdatedSystem = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
            enabled = enabled,
            canDisable = canDisable(context, pkg),
            updatedAt = pkg.lastUpdateTime,
            installerLabel = installer,
            storage = appStorage(context, ai),
            grantedGroups = groups.filter { it.granted }.map { it.group.label },
            requestedGroupCount = groups.size,
            notificationsRequested = notif != null,
            notificationsAllowed = notif?.granted ?: true,
            notificationsLocked = notif?.lockedReason != null,
            launchIntent = SystemTelemetry.launchIntentFor(pm, packageName),
        )
    }

    /** Same rules as AOSP AppButtonsPreferenceController: never core / signed-with-platform / home. */
    private fun canDisable(context: Context, pkg: PackageInfo): Boolean {
        val ai = pkg.applicationInfo ?: return false
        if (!isSystem(ai)) return false
        if (pkg.packageName == OWN_PACKAGE) return false
        if ((ai.flags and ApplicationInfo.FLAG_PERSISTENT) != 0) return false
        if ((ai.uid % 100_000) < Process.FIRST_APPLICATION_UID) return false
        val pm = context.packageManager
        if (runCatching { pm.checkSignatures("android", pkg.packageName) == PackageManager.SIGNATURE_MATCH }.getOrDefault(true)) return false
        val home = SystemTelemetry.homePackage(context)
        if (home == pkg.packageName) return false
        val essential = setOf(
            "com.android.permissioncontroller", "com.android.packageinstaller", "com.android.providers.settings",
            "com.android.providers.media.module", "com.android.webview", "com.google.android.gms",
            "com.google.android.gsf", "com.android.vending", "com.jio.franklin.ime", "com.jio.franklin.setup",
        )
        return pkg.packageName !in essential
    }

    fun appStorage(context: Context, ai: ApplicationInfo): AppStorageInfo? = runCatching {
        val ssm = context.getSystemService(StorageStatsManager::class.java) ?: return null
        val stats = ssm.queryStatsForPackage(ai.storageUuid, ai.packageName, Process.myUserHandle())
        AppStorageInfo(stats.appBytes, stats.dataBytes, stats.cacheBytes)
    }.getOrNull()

    /**
     * Builds a real Binder-backed `android.content.pm.IPackageDataObserver` proxy so asynchronous
     * cache/data deletion completes before returning (prevents stale size reloads in App Info).
     */
    private fun awaitPackageDataOperation(
        invoke: (observerClass: Class<*>, observer: Any) -> Boolean,
    ): Boolean = runCatching {
        val observerClass = Class.forName("android.content.pm.IPackageDataObserver")
        val latch = java.util.concurrent.CountDownLatch(1)
        val result = java.util.concurrent.atomic.AtomicBoolean(false)
        val binder = object : android.os.Binder() {
            override fun onTransact(code: Int, data: android.os.Parcel, reply: android.os.Parcel?, flags: Int): Boolean {
                if (code == FIRST_CALL_TRANSACTION) {
                    data.enforceInterface("android.content.pm.IPackageDataObserver")
                    data.readString() // packageName
                    result.set(data.readInt() != 0)
                    latch.countDown()
                    return true
                }
                return super.onTransact(code, data, reply, flags)
            }
        }
        val observer = java.lang.reflect.Proxy.newProxyInstance(
            observerClass.classLoader,
            arrayOf(observerClass),
        ) { _, method, args ->
            when (method.name) {
                "asBinder" -> binder
                "onRemoveCompleted" -> {
                    result.set((args?.getOrNull(1) as? Boolean) ?: false)
                    latch.countDown()
                    null
                }
                else -> null
            }
        }
        if (!invoke(observerClass, observer)) return@runCatching false
        val completed = latch.await(3_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!completed) {
            Log.w(TAG, "awaitPackageDataOperation timed out after 3000ms")
        }
        completed && result.get()
    }.onFailure { Log.w(TAG, "awaitPackageDataOperation failed", it) }.getOrDefault(false)

    fun clearCache(context: Context, packageName: String): Boolean = awaitPackageDataOperation { observerClass, observer ->
        pmClass.getMethod("deleteApplicationCacheFiles", String::class.java, observerClass)
            .invoke(context.packageManager, packageName, observer)
        true
    }

    fun clearData(context: Context, packageName: String): Boolean = awaitPackageDataOperation { observerClass, observer ->
        val am = context.getSystemService(android.app.ActivityManager::class.java) ?: return@awaitPackageDataOperation false
        android.app.ActivityManager::class.java
            .getMethod("clearApplicationUserData", String::class.java, observerClass)
            .invoke(am, packageName, observer) as? Boolean ?: false
    }

    fun setAppEnabled(context: Context, packageName: String, enabled: Boolean): Boolean = runCatching {
        context.packageManager.setApplicationEnabledSetting(
            packageName,
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            0,
        )
        true
    }.getOrDefault(false)

    fun installedApp(context: Context, packageName: String): InstalledAppItem? {
        val pm = context.packageManager
        val info = runCatching {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong()))
        }.getOrNull() ?: return null
        val ai = info.applicationInfo ?: return null
        return InstalledAppItem(
            packageName = packageName,
            label = label(pm, ai),
            versionName = info.versionName ?: "—",
            isSystem = isSystem(ai),
            launchIntent = SystemTelemetry.launchIntentFor(pm, packageName),
        )
    }

    // ---------------------------------------------------------------- storage & recents

    fun deviceStorage(context: Context): DeviceStorageBreakdown? = runCatching {
        val ssm = context.getSystemService(StorageStatsManager::class.java) ?: return null
        val uuid = StorageManager.UUID_DEFAULT
        val total = ssm.getTotalBytes(uuid)
        val free = ssm.getFreeBytes(uuid)
        val user = ssm.queryStatsForUser(uuid, Process.myUserHandle())
        DeviceStorageBreakdown(
            totalBytes = total,
            freeBytes = free,
            appsBytes = user.appBytes + user.dataBytes,
            cacheBytes = user.cacheBytes,
        )
    }.getOrNull()

    /** Apps the user actually opened, newest first (UsageStatsManager, last 30 days). */
    fun recentApps(context: Context, apps: List<InstalledAppItem>, limit: Int = 3): List<RecentAppItem> = runCatching {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val now = System.currentTimeMillis()
        val stats = usm.queryAndAggregateUsageStats(now - 30L * 24 * 3600 * 1000, now)
        val byPkg = apps.filter { it.launchIntent != null && it.packageName != OWN_PACKAGE }.associateBy { it.packageName }
        val home = SystemTelemetry.homePackage(context)
        stats.values
            .filter { it.lastTimeUsed > 0 && it.packageName != home && byPkg.containsKey(it.packageName) }
            .sortedByDescending { it.lastTimeUsed }
            .take(limit)
            .map { st ->
                val ai = runCatching {
                    context.packageManager.getApplicationInfo(
                        st.packageName,
                        PackageManager.ApplicationInfoFlags.of(0L),
                    )
                }.getOrNull()
                RecentAppItem(byPkg.getValue(st.packageName), ai?.let { appStorage(context, it)?.totalBytes })
            }
    }.getOrDefault(emptyList())

    // ---------------------------------------------------------------- accessibility services

    fun setAccessibilityServiceEnabled(context: Context, serviceId: String, enabled: Boolean): Boolean = runCatching {
        val cr = context.contentResolver
        val cn = ComponentName.unflattenFromString(serviceId) ?: return false
        val current = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').filter { it.isNotBlank() }
            .mapNotNull { ComponentName.unflattenFromString(it) }
            .toMutableSet()
        if (enabled) current.add(cn) else current.remove(cn)
        Settings.Secure.putString(
            cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, current.joinToString(":") { it.flattenToString() },
        )
        Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, if (current.isEmpty()) 0 else 1)
        true
    }.getOrDefault(false)

    fun accessibilityServiceSummary(context: Context, serviceId: String): String? = runCatching {
        val am = context.getSystemService(AccessibilityManager::class.java)
        val info: AccessibilityServiceInfo? = am?.installedAccessibilityServiceList?.firstOrNull { it.id == serviceId }
        info?.loadDescription(context.packageManager)
    }.getOrNull()
}
