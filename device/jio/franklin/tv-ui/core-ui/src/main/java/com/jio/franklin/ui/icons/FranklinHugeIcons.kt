package com.jio.franklin.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Franklin Hugeicons stroke-rounded set (Paper: "Icons · Hugeicons stroke rounded").
 * Use for launcher / Home surfaces drawn from the Paper Home artboards (nav, hero actions).
 * System UI (Settings, Setup, IME, Voice) uses [FranklinIcons] (Material Symbols Rounded).
 *
 * Pixel-exact Paper `03 · Home Launcher` Hugeicons 24x24 rounded-stroke vector icon set.
 *
 * Paper renders these 24x24 SVGs at 14px with `vectorEffect="non-scaling-stroke"` and
 * `strokeWidth="1.15"`, which corresponds to `1.15 * (24 / 14.5) ≈ 1.9f` in 24x24 viewport units.
 */
object FranklinHugeIcons {

    private const val PAPER_STROKE = 1.9f

    private fun svgIcon(
        name: String,
        paths: List<String>,
        strokeWidth: Float = PAPER_STROKE
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        paths.forEach { d ->
            addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
    }.build()

    // Exact Paper 9T3-0 Home (Hugeicons home-01)
    val Home: ImageVector by lazy {
        svgIcon(
            name = "Home",
            paths = listOf(
                "M3 11.99V14.5C3 17.8 3 19.45 4.025 20.475C5.05 21.5 6.7 21.5 10 21.5H14C17.3 21.5 18.95 21.5 19.975 20.475C21 19.45 21 17.8 21 14.5V11.99C21 10.308 21 9.468 20.644 8.74C20.288 8.012 19.625 7.496 18.298 6.464L16.298 4.909C14.233 3.303 13.201 2.5 12 2.5C10.799 2.5 9.767 3.303 7.702 4.909L5.702 6.464C4.375 7.496 3.712 8.012 3.356 8.74C3 9.468 3 10.308 3 11.99Z"
            )
        )
    }

    // Exact Paper 9T3-0 Movies / Discover (Hugeicons film-02)
    val Movies: ImageVector by lazy {
        svgIcon(
            name = "Movies",
            paths = listOf(
                "M2.5 12C2.5 7.522 2.5 5.282 3.891 3.891C5.282 2.5 7.522 2.5 12 2.5C16.478 2.5 18.718 2.5 20.109 3.891C21.5 5.282 21.5 7.522 21.5 12C21.5 16.478 21.5 18.718 20.109 20.109C18.718 21.5 16.478 21.5 12 21.5C7.522 21.5 5.282 21.5 3.891 20.109C2.5 18.718 2.5 16.478 2.5 12Z",
                "M2.5 7H21.5",
                "M2.5 17H21.5",
                "M12 17L12 7",
                "M8 7L8 3M16 7L16 3",
                "M8 21L8 17M16 21L16 17"
            )
        )
    }

    // Exact Paper 9T3-0 Shows (Hugeicons tv-01)
    val Shows: ImageVector by lazy {
        svgIcon(
            name = "Shows",
            paths = listOf(
                "M2 14C2 10.229 2 8.343 3.172 7.172C4.343 6 6.229 6 10 6H14C17.771 6 19.657 6 20.828 7.172C22 8.343 22 10.229 22 14C22 17.771 22 19.657 20.828 20.828C19.657 22 17.771 22 14 22H10C6.229 22 4.343 22 3.172 20.828C2 19.657 2 17.771 2 14Z",
                "M9 3L12 6L16 2"
            )
        )
    }

    // Hugeicons bookmark-02 matching Paper stroke & squircle geometry
    val Library: ImageVector by lazy {
        svgIcon(
            name = "Library",
            paths = listOf(
                "M4 17.9808V9.70753C4 6.07416 4 4.25748 5.17157 3.12874C6.34315 2 8.22876 2 12 2C15.7712 2 17.6569 2 18.8284 3.12874C20 4.25748 20 6.07416 20 9.70753V17.9808C20 20.2867 20 21.4396 19.2272 21.8523C17.7305 22.6514 14.9232 19.9852 13.59 19.1824C12.8168 18.7168 12.4302 18.484 12 18.484C11.5698 18.484 11.1832 18.7168 10.41 19.1824C9.0768 19.9852 6.26947 22.6514 4.77285 21.8523C4 21.4396 4 20.2867 4 17.9808Z"
            )
        )
    }

    // Exact Paper 9T3-0 Live TV (Hugeicons live-streaming-02)
    val LiveTv: ImageVector by lazy {
        svgIcon(
            name = "LiveTv",
            paths = listOf(
                "M10 12A2 2 0 1 0 14 12A2 2 0 1 0 10 12Z",
                "M7.5 8C6.5 9 6 10.5 6 12C6 13.5 6.5 15 7.5 16",
                "M4.5 6C3 7.5 2 9.5 2 12C2 14.5 3 16.5 4.5 18",
                "M16.5 16C17.5 15 18 13.5 18 12C18 10.5 17.5 9 16.5 8",
                "M19.5 18C21 16.5 22 14.5 22 12C22 9.5 21 7.5 19.5 6"
            )
        )
    }

    // Hugeicons calendar-03 matching Paper stroke & squircle geometry
    val Calendar: ImageVector by lazy {
        svgIcon(
            name = "Calendar",
            paths = listOf(
                "M18 2V4M6 2V4",
                "M2.5 12.2432C2.5 7.88594 2.5 5.70728 3.75212 4.35364C5.00424 3 7.01949 3 11.05 3H12.95C16.9805 3 18.9958 3 20.2479 4.35364C21.5 5.70728 21.5 7.88594 21.5 12.2432V12.7568C21.5 17.1141 21.5 19.2927 20.2479 20.6464C18.9958 22 16.9805 22 12.95 22H11.05C7.01949 22 5.00424 22 3.75212 20.6464C2.5 19.2927 2.5 17.1141 2.5 12.7568V12.2432Z",
                "M3 8H21"
            )
        )
    }

    // Exact Paper 9T3-0 Apps (Hugeicons dashboard-square-01)
    val Apps: ImageVector by lazy {
        svgIcon(
            name = "Apps",
            paths = listOf(
                "M3.889 9.663C4.393 10 5.096 10 6.5 10C7.904 10 8.607 10 9.111 9.663C9.33 9.517 9.517 9.33 9.663 9.111C10 8.607 10 7.904 10 6.5C10 5.096 10 4.393 9.663 3.889C9.517 3.67 9.33 3.483 9.111 3.337C8.607 3 7.904 3 6.5 3C5.096 3 4.393 3 3.889 3.337C3.67 3.483 3.483 3.67 3.337 3.889C3 4.393 3 5.096 3 6.5C3 7.904 3 8.607 3.337 9.111C3.483 9.33 3.67 9.517 3.889 9.663Z",
                "M14.889 9.663C15.393 10 16.096 10 17.5 10C18.904 10 19.607 10 20.111 9.663C20.329 9.517 20.517 9.33 20.663 9.111C21 8.607 21 7.904 21 6.5C21 5.096 21 4.393 20.663 3.889C20.517 3.67 20.329 3.483 20.111 3.337C19.607 3 18.904 3 17.5 3C16.096 3 15.393 3 14.889 3.337C14.671 3.483 14.483 3.67 14.337 3.889C14 4.393 14 5.096 14 6.5C14 7.904 14 8.607 14.337 9.111C14.483 9.33 14.671 9.517 14.889 9.663Z",
                "M3.889 20.663C4.393 21 5.096 21 6.5 21C7.904 21 8.607 21 9.111 20.663C9.33 20.517 9.517 20.329 9.663 20.111C10 19.607 10 18.904 10 17.5C10 16.096 10 15.393 9.663 14.889C9.517 14.671 9.33 14.483 9.111 14.337C8.607 14 7.904 14 6.5 14C5.096 14 4.393 14 3.889 14.337C3.67 14.483 3.483 14.671 3.337 14.889C3 15.393 3 16.096 3 17.5C3 18.904 3 19.607 3.337 20.111C3.483 20.329 3.67 20.517 3.889 20.663Z",
                "M14.889 20.663C15.393 21 16.096 21 17.5 21C18.904 21 19.607 21 20.111 20.663C20.329 20.517 20.517 20.329 20.663 20.111C21 19.607 21 18.904 21 17.5C21 16.096 21 15.393 20.663 14.889C20.517 14.671 20.329 14.483 20.111 14.337C19.607 14 18.904 14 17.5 14C16.096 14 15.393 14 14.889 14.337C14.671 14.483 14.483 14.671 14.337 14.889C14 15.393 14 16.096 14 17.5C14 18.904 14 19.607 14.337 20.111C14.483 20.329 14.671 20.517 14.889 20.663Z"
            )
        )
    }

    // Top bar page: Sports (trophy, drawn on the same 24dp rounded-stroke grid as the set).
    val Sports: ImageVector by lazy {
        svgIcon(
            name = "Sports",
            paths = listOf(
                "M12 17C10.33 17 8.89 18.27 8.5 20H15.5C15.11 18.27 13.67 17 12 17Z",
                "M12 17V14.5",
                "M7 3.5H17V9C17 11.76 14.76 14 12 14C9.24 14 7 11.76 7 9V3.5Z",
                "M17 5.5H19.5C20.33 5.5 21 6.17 21 7C21 8.93 19.43 10.5 17.5 10.5",
                "M7 5.5H4.5C3.67 5.5 3 6.17 3 7C3 8.93 4.57 10.5 6.5 10.5"
            )
        )
    }

    // Top bar page: On Demand (play in the Movies squircle).
    val OnDemand: ImageVector by lazy {
        svgIcon(
            name = "OnDemand",
            paths = listOf(
                "M2.5 12C2.5 7.522 2.5 5.282 3.891 3.891C5.282 2.5 7.522 2.5 12 2.5C16.478 2.5 18.718 2.5 20.109 3.891C21.5 5.282 21.5 7.522 21.5 12C21.5 16.478 21.5 18.718 20.109 20.109C18.718 21.5 16.478 21.5 12 21.5C7.522 21.5 5.282 21.5 3.891 20.109C2.5 18.718 2.5 16.478 2.5 12Z",
                "M9.5 8.96V15.04C9.5 15.85 10.37 16.36 11.07 15.95L16.27 12.91C16.96 12.51 16.96 11.49 16.27 11.09L11.07 8.05C10.37 7.64 9.5 8.15 9.5 8.96Z"
            )
        )
    }

    // Top bar page: Recordings (record button).
    val Record: ImageVector by lazy {
        svgIcon(
            name = "Record",
            paths = listOf(
                "M2 12A10 10 0 1 0 22 12A10 10 0 1 0 2 12Z",
                "M8.5 12A3.5 3.5 0 1 0 15.5 12A3.5 3.5 0 1 0 8.5 12Z"
            )
        )
    }

    // Top bar page: Downloads (arrow into a tray).
    val Download: ImageVector by lazy {
        svgIcon(
            name = "Download",
            paths = listOf(
                "M12 14.5V3.5",
                "M8.5 11L12 14.5L15.5 11",
                "M20 15.5C20 18.33 19.33 20 16.5 20H7.5C4.67 20 4 18.33 4 15.5"
            )
        )
    }

    // Exact Paper 9T3-0 Search (Hugeicons search-01)
    val Search: ImageVector by lazy {
        svgIcon(
            name = "Search",
            paths = listOf(
                "M17 17L21 21",
                "M19 11C19 6.582 15.418 3 11 3C6.582 3 3 6.582 3 11C3 15.418 6.582 19 11 19C15.418 19 19 15.418 19 11Z"
            )
        )
    }

    // Exact Paper 9T3-0 Mic (Hugeicons mic-01)
    val Mic: ImageVector by lazy {
        svgIcon(
            name = "Mic",
            paths = listOf(
                "M7 6.5C7 4.015 9.015 2 11.5 2C13.985 2 16 4.015 16 6.5V11.5C16 13.985 13.985 16 11.5 16C9.015 16 7 13.985 7 11.5V6.5Z",
                "M11.5 19H11.083C7.573 19 4.577 16.462 4 13M11.5 19H11.917C15.427 19 18.423 16.462 19 13M11.5 19V22"
            )
        )
    }

    // Hugeicons preference-horizontal (Launcher Settings)
    val HubSettings: ImageVector by lazy {
        svgIcon(
            name = "HubSettings",
            paths = listOf(
                "M3 7H10",
                "M16 7H21",
                "M10 7A3 3 0 1 0 16 7A3 3 0 1 0 10 7Z",
                "M3 17H8",
                "M14 17H21",
                "M8 17A3 3 0 1 0 14 17A3 3 0 1 0 8 17Z"
            )
        )
    }

    // Exact Paper 9T3-0 Settings (Hugeicons settings-02)
    val Settings: ImageVector by lazy {
        svgIcon(
            name = "Settings",
            paths = listOf(
                "M15.5 12C15.5 13.933 13.933 15.5 12 15.5C10.067 15.5 8.5 13.933 8.5 12C8.5 10.067 10.067 8.5 12 8.5C13.933 8.5 15.5 10.067 15.5 12Z",
                "M21.011 14.097C21.533 13.956 21.794 13.885 21.897 13.751C22 13.616 22 13.4 22 12.967V11.033C22 10.6 22 10.384 21.897 10.249C21.794 10.115 21.533 10.044 21.011 9.904C19.061 9.378 17.84 7.339 18.343 5.401C18.482 4.868 18.551 4.602 18.485 4.445C18.419 4.289 18.229 4.181 17.85 3.966L16.125 2.987C15.753 2.775 15.567 2.67 15.4 2.692C15.233 2.715 15.044 2.903 14.667 3.279C13.208 4.734 10.794 4.734 9.334 3.279C8.957 2.903 8.769 2.715 8.602 2.692C8.435 2.67 8.249 2.775 7.877 2.987L6.152 3.966C5.773 4.181 5.583 4.289 5.517 4.445C5.451 4.601 5.52 4.868 5.658 5.401C6.161 7.338 4.94 9.378 2.989 9.904C2.467 10.044 2.206 10.115 2.103 10.249C2 10.384 2 10.6 2 11.033V12.967C2 13.4 2 13.616 2.103 13.751C2.206 13.885 2.467 13.956 2.989 14.097C4.939 14.623 6.16 16.662 5.657 18.599C5.518 19.132 5.449 19.398 5.515 19.555C5.581 19.711 5.771 19.819 6.15 20.034L7.875 21.013C8.247 21.225 8.433 21.33 8.6 21.308C8.767 21.285 8.956 21.097 9.333 20.721C10.793 19.264 13.209 19.264 14.669 20.721C15.046 21.097 15.234 21.285 15.401 21.308C15.568 21.33 15.754 21.225 16.127 21.013L17.851 20.034C18.231 19.819 18.42 19.711 18.486 19.555C18.552 19.398 18.483 19.132 18.345 18.599C17.841 16.662 19.061 14.623 21.011 14.097Z"
            )
        )
    }

    // Exact Paper 9T3-0 Wi-Fi (Hugeicons wifi-01)
    val Wifi: ImageVector by lazy {
        svgIcon(
            name = "Wifi",
            paths = listOf(
                "M8.25 14.5C10.25 12.5 13.75 12.5 15.75 14.5",
                "M18.5 11.5C14.732 8.167 9.5 8.167 5.5 11.5",
                "M2 8.5C8.316 3.167 15.684 3.167 22 8.5",
                "M10.5 18A1.5 1.5 0 1 0 13.5 18A1.5 1.5 0 1 0 10.5 18Z"
            )
        )
    }

    val Play: ImageVector by lazy {
        svgIcon(
            name = "Play",
            paths = listOf(
                "M18.8906 12.846C18.5371 14.189 16.8667 15.138 13.5257 17.0361C10.296 18.8709 8.6812 19.7884 7.37983 19.4196C6.8418 19.2671 6.35159 18.9776 5.95624 18.5787C5 17.6139 5 15.7426 5 12C5 8.2574 5 6.3861 5.95624 5.42132C6.35159 5.02245 6.8418 4.73288 7.37983 4.58042C8.6812 4.21165 10.296 5.12907 13.5257 6.96393C16.8667 8.86197 18.5371 9.811 18.8906 11.154C19.0365 11.7084 19.0365 12.2916 18.8906 12.846Z"
            )
        )
    }

    val Info: ImageVector by lazy {
        svgIcon(
            name = "Info",
            paths = listOf(
                "M2 12A10 10 0 1 0 22 12A10 10 0 1 0 2 12Z",
                "M12 16V11.5",
                "M12 8.01172V8"
            )
        )
    }

    val Bookmark: ImageVector by lazy { Library }

    // Paper kit "Filter Pill Dropdowns": chevron of a closed dropdown.
    /** Hugeicons delete-02 (stroke): bin with two lines. */
    val Delete: ImageVector by lazy {
        svgIcon(
            "Delete",
            listOf(
                "M19.5 5.5L18.88 15.525C18.722 18.086 18.643 19.367 18.001 20.288C17.684 20.743 17.276 21.127 16.803 21.416C15.845 22 14.562 22 11.996 22C9.427 22 8.143 22 7.184 21.415C6.71 21.126 6.302 20.741 5.985 20.285C5.344 19.363 5.266 18.08 5.112 15.513L4.5 5.5",
                "M3 5.5H21",
                "M16.056 5.5L15.373 4.092C14.92 3.156 14.693 2.689 14.302 2.397C14.215 2.332 14.123 2.275 14.027 2.225C13.594 2 13.074 2 12.034 2C10.968 2 10.435 2 9.995 2.234C9.897 2.286 9.804 2.346 9.716 2.413C9.321 2.716 9.1 3.201 8.658 4.171L8.053 5.5",
                "M9.5 16.5V10.5",
                "M14.5 16.5V10.5",
            ),
        )
    }

    val ChevronDown: ImageVector by lazy {
        svgIcon(name = "ChevronDown", paths = listOf("M18 9C18 9 13.581 15 12 15C10.419 15 6 9 6 9"), strokeWidth = 1.5f)
    }

    // Paper kit "Exposed Dropdown Menu": check on the chosen option.
    val Check: ImageVector by lazy {
        svgIcon(name = "Check", paths = listOf("M5 14L8.5 17.5L19 6.5"), strokeWidth = 1.8f)
    }

    // Paper "Movies & TV" poster tile: rating star in the top-right chip.
    val Star: ImageVector by lazy {
        svgIcon(
            name = "Star",
            paths = listOf(
                "M12.797 2.905C13.255 3.57 13.948 4.708 14.651 6.045C15.194 7.077 15.466 7.593 15.855 7.87C16.244 8.146 16.812 8.231 17.947 8.401C19.52 8.637 20.681 8.892 21.347 9.055C21.735 9.15 21.998 9.5 21.998 9.9C21.998 10.126 21.913 10.344 21.761 10.511C21.064 11.278 20.349 12.084 19.47 12.961C18.605 13.825 18.172 14.257 18.025 14.726C17.878 15.195 17.983 15.779 18.194 16.947C18.373 17.943 18.557 19.131 18.692 20.422C18.753 21.002 18.292 21.5 17.709 21.5C17.652 21.5 17.597 21.496 17.542 21.482C17.05 21.358 15.919 20.785 14.125 19.724C13.072 19.102 12.546 18.792 11.999 18.792C11.453 18.792 10.927 19.103 9.874 19.724C8.08 20.785 6.95 21.358 6.458 21.482C6.403 21.496 6.348 21.5 6.291 21.5C5.708 21.5 5.247 21.002 5.308 20.422C5.443 19.131 5.627 17.943 5.806 16.947C6.017 15.779 6.122 15.195 5.975 14.726C5.828 14.257 5.395 13.825 4.53 12.961C3.651 12.084 2.936 11.278 2.239 10.511C2.087 10.344 2.002 10.126 2.002 9.9C2.002 9.5 2.265 9.15 2.653 9.055C3.319 8.892 4.48 8.637 6.053 8.401C7.188 8.231 7.756 8.146 8.145 7.87C8.534 7.593 8.806 7.077 9.349 6.045C10.052 4.708 10.745 3.57 11.203 2.905C11.383 2.644 11.683 2.5 12 2.5C12.317 2.5 12.617 2.644 12.797 2.905Z"
            ),
            strokeWidth = 1.8f
        )
    }

    // Paper `16 · Search` Recent chip clock mark (Hugeicons clock-01).
    val Clock: ImageVector by lazy {
        svgIcon(
            name = "Clock",
            paths = listOf(
                "M2 12A10 10 0 1 0 22 12A10 10 0 1 0 2 12Z",
                "M12 7V12L15.5 14"
            )
        )
    }

    // Paper `16 · Search` Clear action button (Hugeicons cancel-01).
    val Close: ImageVector by lazy {
        svgIcon(
            name = "Close",
            paths = listOf(
                "M18 6L6 18",
                "M6 6L18 18"
            )
        )
    }
}
