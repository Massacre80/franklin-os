package com.jio.franklin.ui.icons

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardCapslock
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Key
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Franklin system icon set. Launcher / Home surfaces use [FranklinHugeIcons] (Paper Hugeicons).
 *
 * Official Android 17 Material Symbols Rounded (Expressive filled/rounded) UI icon set
 * shared across Franklin TV Settings, Quick Settings, Setup Wizard, Voice Overlay, and TV Keyboard.
 * R8 strips all unused glyphs at release build time.
 */
object FranklinIcons {
    val Wifi: ImageVector get() = Icons.Rounded.Wifi
    val WifiOff: ImageVector get() = Icons.Rounded.WifiOff
    val Bookmark: ImageVector get() = Icons.Rounded.BookmarkBorder
    val Tv: ImageVector get() = Icons.Rounded.Tv
    val Bluetooth: ImageVector get() = Icons.Rounded.Bluetooth
    val Remote: ImageVector get() = Icons.Rounded.SettingsRemote
    val AppsGrid: ImageVector get() = Icons.Rounded.Apps
    val Storage: ImageVector get() = Icons.Rounded.Storage
    val PowerMoon: ImageVector get() = Icons.Rounded.Bedtime
    val Settings: ImageVector get() = Icons.Rounded.Settings
    val Sliders: ImageVector get() = Icons.Rounded.Tune
    val Info: ImageVector get() = Icons.Rounded.Info
    val ChevronRight: ImageVector get() = Icons.Rounded.ChevronRight
    val ArrowRight: ImageVector get() = Icons.AutoMirrored.Rounded.ArrowForward
    val Check: ImageVector get() = Icons.Rounded.Check
    val CheckCircle: ImageVector get() = Icons.Rounded.CheckCircle
    val Lock: ImageVector get() = Icons.Rounded.Lock
    val Globe: ImageVector get() = Icons.Rounded.Language
    val Shield: ImageVector get() = Icons.Rounded.Shield
    val Headphones: ImageVector get() = Icons.Rounded.Headphones
    val Gamepad: ImageVector get() = Icons.Rounded.SportsEsports
    val Speaker: ImageVector get() = Icons.AutoMirrored.Rounded.VolumeUp
    val Refresh: ImageVector get() = Icons.Rounded.Refresh
    val Power: ImageVector get() = Icons.Rounded.PowerSettingsNew
    val Plus: ImageVector get() = Icons.Rounded.Add
    val Mic: ImageVector get() = Icons.Rounded.Mic
    val Search: ImageVector get() = Icons.Rounded.Search
    val Sparkles: ImageVector get() = Icons.Rounded.AutoAwesome
    val Backspace: ImageVector get() = Icons.AutoMirrored.Rounded.Backspace
    val ArrowLeft: ImageVector get() = Icons.AutoMirrored.Rounded.ArrowBack
    val KeyboardHide: ImageVector get() = Icons.Rounded.KeyboardHide
    val Return: ImageVector get() = Icons.AutoMirrored.Rounded.KeyboardReturn
    val Eye: ImageVector get() = Icons.Rounded.Visibility
    val EyeOff: ImageVector get() = Icons.Rounded.VisibilityOff
    val Close: ImageVector get() = Icons.Rounded.Close
    val Shift: ImageVector get() = Icons.Rounded.KeyboardArrowUp
    val ShiftLock: ImageVector get() = Icons.Rounded.KeyboardCapslock
    val Ethernet: ImageVector get() = Icons.Rounded.SettingsEthernet
    val Usb: ImageVector get() = Icons.Rounded.Usb
    val Account: ImageVector get() = Icons.Rounded.AccountCircle
    val Accessibility: ImageVector get() = Icons.Rounded.AccessibilityNew
    val Home: ImageVector get() = Icons.Rounded.Home

    /** Trailing mark of a row that leaves the current surface (opens another screen or app). */
    val OpenExternal: ImageVector get() = Icons.AutoMirrored.Rounded.OpenInNew

    // Privacy, permissions & special app access
    val Camera: ImageVector get() = Icons.Rounded.PhotoCamera
    val Location: ImageVector get() = Icons.Rounded.LocationOn
    val Notifications: ImageVector get() = Icons.Rounded.Notifications
    val Contacts: ImageVector get() = Icons.Rounded.Contacts
    val Calendar: ImageVector get() = Icons.Rounded.CalendarMonth
    val Phone: ImageVector get() = Icons.Rounded.Phone
    val CallLog: ImageVector get() = Icons.Rounded.PhoneInTalk
    val Sms: ImageVector get() = Icons.Rounded.Sms
    val Photos: ImageVector get() = Icons.Rounded.Image
    val Music: ImageVector get() = Icons.Rounded.MusicNote
    val Folder: ImageVector get() = Icons.Rounded.Folder
    val Activity: ImageVector get() = Icons.AutoMirrored.Rounded.DirectionsRun
    val BodySensors: ImageVector get() = Icons.Rounded.MonitorHeart
    val NearbyDevices: ImageVector get() = Icons.Rounded.Devices
    val Overlay: ImageVector get() = Icons.Rounded.Layers
    val EditSettings: ImageVector get() = Icons.Rounded.EditNote
    val UsageStats: ImageVector get() = Icons.Rounded.QueryStats
    val InstallApps: ImageVector get() = Icons.Rounded.InstallMobile
    val DeviceAdmin: ImageVector get() = Icons.Rounded.AdminPanelSettings
    val PictureInPicture: ImageVector get() = Icons.Rounded.PictureInPictureAlt
    val Alarm: ImageVector get() = Icons.Rounded.Alarm
    val Delete: ImageVector get() = Icons.Rounded.Delete
    val Block: ImageVector get() = Icons.Rounded.Block
    val Key: ImageVector get() = Icons.Rounded.Key
}
