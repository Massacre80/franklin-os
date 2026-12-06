package com.jio.franklin.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Hugeicons-inspired 24x24 rounded-stroke vector icons for Franklin TV OS.
 * Pure Compose ImageVectors: zero runtime SVG overhead and crisp at any TV DPI.
 */
object FranklinIcons {

    private fun strokeIcon(
        name: String,
        strokeWidth: Float = 1.6f,
        block: PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }.build()

    val Wifi: ImageVector by lazy {
        strokeIcon("Wifi") {
            moveTo(2f, 8.5f)
            curveTo(8.3f, 3.2f, 15.7f, 3.2f, 22f, 8.5f)
            moveTo(5.5f, 11.5f)
            curveTo(9.5f, 8.2f, 14.7f, 8.2f, 18.5f, 11.5f)
            moveTo(8.5f, 14.5f)
            curveTo(10.5f, 12.6f, 13.5f, 12.6f, 15.5f, 14.5f)
            moveTo(12f, 18.2f)
            lineTo(12.01f, 18.2f)
        }
    }

    val Tv: ImageVector by lazy {
        strokeIcon("Tv") {
            moveTo(4f, 6f)
            horizontalLineTo(20f)
            quadTo(22f, 6f, 22f, 8f)
            verticalLineTo(16f)
            quadTo(22f, 18f, 20f, 18f)
            horizontalLineTo(4f)
            quadTo(2f, 18f, 2f, 16f)
            verticalLineTo(8f)
            quadTo(2f, 6f, 4f, 6f)
            close()
            moveTo(8f, 21f)
            horizontalLineTo(16f)
            moveTo(12f, 18f)
            verticalLineTo(21f)
        }
    }

    val Bluetooth: ImageVector by lazy {
        strokeIcon("Bluetooth") {
            moveTo(7f, 7f)
            lineTo(17f, 17f)
            lineTo(12f, 21.5f)
            verticalLineTo(2.5f)
            lineTo(17f, 7f)
            lineTo(7f, 17f)
        }
    }

    val Remote: ImageVector by lazy {
        strokeIcon("Remote") {
            moveTo(9f, 3f)
            horizontalLineTo(15f)
            quadTo(17f, 3f, 17f, 5f)
            verticalLineTo(19f)
            quadTo(17f, 21f, 15f, 21f)
            horizontalLineTo(9f)
            quadTo(7f, 21f, 7f, 19f)
            verticalLineTo(5f)
            quadTo(7f, 3f, 9f, 3f)
            close()
            moveTo(12f, 9f)
            moveTo(10.5f, 9f)
            arcTo(1.5f, 1.5f, 0f, true, true, 13.5f, 9f)
            arcTo(1.5f, 1.5f, 0f, true, true, 10.5f, 9f)
            moveTo(10.5f, 14f)
            lineTo(10.51f, 14f)
            moveTo(13.5f, 14f)
            lineTo(13.51f, 14f)
            moveTo(12f, 17f)
            verticalLineTo(18.5f)
        }
    }

    val AppsGrid: ImageVector by lazy {
        strokeIcon("AppsGrid") {
            moveTo(4f, 4f)
            horizontalLineTo(10f)
            verticalLineTo(10f)
            horizontalLineTo(4f)
            close()
            moveTo(14f, 4f)
            horizontalLineTo(20f)
            verticalLineTo(10f)
            horizontalLineTo(14f)
            close()
            moveTo(4f, 14f)
            horizontalLineTo(10f)
            verticalLineTo(20f)
            horizontalLineTo(4f)
            close()
            moveTo(14f, 14f)
            horizontalLineTo(20f)
            verticalLineTo(20f)
            horizontalLineTo(14f)
            close()
        }
    }

    val Storage: ImageVector by lazy {
        strokeIcon("Storage") {
            moveTo(4f, 14f)
            horizontalLineTo(20f)
            quadTo(22f, 14f, 22f, 16f)
            verticalLineTo(18f)
            quadTo(22f, 20f, 20f, 20f)
            horizontalLineTo(4f)
            quadTo(2f, 20f, 2f, 18f)
            verticalLineTo(16f)
            quadTo(2f, 14f, 4f, 14f)
            close()
            moveTo(2.5f, 14.5f)
            lineTo(5.5f, 6f)
            quadTo(6f, 4.5f, 7.5f, 4.5f)
            horizontalLineTo(16.5f)
            quadTo(18f, 4.5f, 18.5f, 6f)
            lineTo(21.5f, 14.5f)
            moveTo(6f, 17f)
            lineTo(6.01f, 17f)
            moveTo(9.5f, 17f)
            lineTo(9.51f, 17f)
        }
    }

    val PowerMoon: ImageVector by lazy {
        strokeIcon("PowerMoon") {
            moveTo(20.5f, 14.5f)
            arcTo(8.5f, 8.5f, 0f, true, true, 9.5f, 3.5f)
            arcTo(6.8f, 6.8f, 0f, false, false, 20.5f, 14.5f)
            close()
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            moveTo(12f, 9f)
            arcTo(3f, 3f, 0f, true, true, 12f, 15f)
            arcTo(3f, 3f, 0f, true, true, 12f, 9f)
            moveTo(12f, 2.5f)
            verticalLineTo(5f)
            moveTo(12f, 19f)
            verticalLineTo(21.5f)
            moveTo(2.5f, 12f)
            horizontalLineTo(5f)
            moveTo(19f, 12f)
            horizontalLineTo(21.5f)
            moveTo(5.2f, 5.2f)
            lineTo(7f, 7f)
            moveTo(17f, 17f)
            lineTo(18.8f, 18.8f)
            moveTo(18.8f, 5.2f)
            lineTo(17f, 7f)
            moveTo(7f, 17f)
            lineTo(5.2f, 18.8f)
        }
    }

    val Sliders: ImageVector by lazy {
        strokeIcon("Sliders") {
            moveTo(4f, 6f)
            horizontalLineTo(14f)
            moveTo(18f, 6f)
            horizontalLineTo(20f)
            moveTo(16f, 4f)
            verticalLineTo(8f)
            moveTo(4f, 12f)
            horizontalLineTo(8f)
            moveTo(12f, 12f)
            horizontalLineTo(20f)
            moveTo(10f, 10f)
            verticalLineTo(14f)
            moveTo(4f, 18f)
            horizontalLineTo(15f)
            moveTo(19f, 18f)
            horizontalLineTo(20f)
            moveTo(17f, 16f)
            verticalLineTo(20f)
        }
    }

    val Info: ImageVector by lazy {
        strokeIcon("Info") {
            moveTo(12f, 2.5f)
            arcTo(9.5f, 9.5f, 0f, true, true, 12f, 21.5f)
            arcTo(9.5f, 9.5f, 0f, true, true, 12f, 2.5f)
            moveTo(12f, 11f)
            verticalLineTo(16.5f)
            moveTo(12f, 8f)
            lineTo(12.01f, 8f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight", strokeWidth = 1.8f) {
            moveTo(9f, 6f)
            lineTo(15f, 12f)
            lineTo(9f, 18f)
        }
    }

    val ArrowRight: ImageVector by lazy {
        strokeIcon("ArrowRight", strokeWidth = 1.8f) {
            moveTo(5f, 12f)
            horizontalLineTo(19f)
            moveTo(13.5f, 6.5f)
            lineTo(19f, 12f)
            lineTo(13.5f, 17.5f)
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check", strokeWidth = 2.0f) {
            moveTo(5f, 13f)
            lineTo(9.5f, 17.5f)
            lineTo(19f, 7f)
        }
    }

    val CheckCircle: ImageVector by lazy {
        strokeIcon("CheckCircle") {
            moveTo(12f, 2.5f)
            arcTo(9.5f, 9.5f, 0f, true, true, 12f, 21.5f)
            arcTo(9.5f, 9.5f, 0f, true, true, 12f, 2.5f)
            moveTo(8f, 12.5f)
            lineTo(10.8f, 15.2f)
            lineTo(16.2f, 9.2f)
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("Lock") {
            moveTo(6f, 11f)
            horizontalLineTo(18f)
            quadTo(19.5f, 11f, 19.5f, 12.5f)
            verticalLineTo(19f)
            quadTo(19.5f, 20.5f, 18f, 20.5f)
            horizontalLineTo(6f)
            quadTo(4.5f, 20.5f, 4.5f, 19f)
            verticalLineTo(12.5f)
            quadTo(4.5f, 11f, 6f, 11f)
            close()
            moveTo(8f, 11f)
            verticalLineTo(8f)
            arcTo(4f, 4f, 0f, true, true, 16f, 8f)
            verticalLineTo(11f)
        }
    }

    val Globe: ImageVector by lazy {
        strokeIcon("Globe") {
            moveTo(12f, 2.5f)
            arcTo(9.5f, 9.5f, 0f, true, true, 12f, 21.5f)
            arcTo(9.5f, 9.5f, 0f, true, true, 12f, 2.5f)
            moveTo(2.8f, 12f)
            horizontalLineTo(21.2f)
            moveTo(12f, 2.5f)
            curveTo(15f, 5.5f, 15f, 18.5f, 12f, 21.5f)
            moveTo(12f, 2.5f)
            curveTo(9f, 5.5f, 9f, 18.5f, 12f, 21.5f)
        }
    }

    val Shield: ImageVector by lazy {
        strokeIcon("Shield") {
            moveTo(12f, 3f)
            lineTo(19.5f, 6f)
            verticalLineTo(11.5f)
            curveTo(19.5f, 16.5f, 16.2f, 19.8f, 12f, 21.2f)
            curveTo(7.8f, 19.8f, 4.5f, 16.5f, 4.5f, 11.5f)
            verticalLineTo(6f)
            close()
        }
    }

    val Headphones: ImageVector by lazy {
        strokeIcon("Headphones") {
            moveTo(4f, 14f)
            verticalLineTo(12f)
            arcTo(8f, 8f, 0f, true, true, 20f, 12f)
            verticalLineTo(14f)
            moveTo(4f, 14f)
            horizontalLineTo(6.5f)
            quadTo(7.5f, 14f, 7.5f, 15f)
            verticalLineTo(18.5f)
            quadTo(7.5f, 19.5f, 6.5f, 19.5f)
            horizontalLineTo(5f)
            quadTo(3.5f, 19.5f, 3.5f, 18f)
            verticalLineTo(15f)
            quadTo(3.5f, 14f, 4f, 14f)
            close()
            moveTo(20f, 14f)
            horizontalLineTo(17.5f)
            quadTo(16.5f, 14f, 16.5f, 15f)
            verticalLineTo(18.5f)
            quadTo(16.5f, 19.5f, 17.5f, 19.5f)
            horizontalLineTo(19f)
            quadTo(20.5f, 19.5f, 20.5f, 18f)
            verticalLineTo(15f)
            quadTo(20.5f, 14f, 20f, 14f)
            close()
        }
    }

    val Gamepad: ImageVector by lazy {
        strokeIcon("Gamepad") {
            moveTo(6f, 8f)
            horizontalLineTo(18f)
            quadTo(21f, 8f, 21.5f, 11.5f)
            lineTo(22f, 15.5f)
            quadTo(22f, 18.5f, 19.5f, 18.5f)
            lineTo(16.5f, 16f)
            horizontalLineTo(7.5f)
            lineTo(4.5f, 18.5f)
            quadTo(2f, 18.5f, 2f, 15.5f)
            lineTo(2.5f, 11.5f)
            quadTo(3f, 8f, 6f, 8f)
            close()
            moveTo(7.5f, 11f)
            verticalLineTo(14f)
            moveTo(6f, 12.5f)
            horizontalLineTo(9f)
            moveTo(16f, 11.5f)
            lineTo(16.01f, 11.5f)
            moveTo(18f, 13.5f)
            lineTo(18.01f, 13.5f)
        }
    }

    val Speaker: ImageVector by lazy {
        strokeIcon("Speaker") {
            moveTo(11f, 5f)
            lineTo(6.5f, 9f)
            horizontalLineTo(3.5f)
            verticalLineTo(15f)
            horizontalLineTo(6.5f)
            lineTo(11f, 19f)
            close()
            moveTo(15.5f, 9f)
            curveTo(17f, 10.5f, 17f, 13.5f, 15.5f, 15f)
            moveTo(18.5f, 6.5f)
            curveTo(21.2f, 9.5f, 21.2f, 14.5f, 18.5f, 17.5f)
        }
    }

    val Refresh: ImageVector by lazy {
        strokeIcon("Refresh") {
            moveTo(20f, 11f)
            arcTo(8f, 8f, 0f, true, false, 18f, 17.3f)
            moveTo(20f, 5f)
            verticalLineTo(11f)
            horizontalLineTo(14f)
        }
    }

    val Power: ImageVector by lazy {
        strokeIcon("Power") {
            moveTo(12f, 3f)
            verticalLineTo(11f)
            moveTo(6.8f, 6.2f)
            arcTo(8f, 8f, 0f, true, false, 17.2f, 6.2f)
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("Plus", strokeWidth = 1.8f) {
            moveTo(12f, 5f)
            verticalLineTo(19f)
            moveTo(5f, 12f)
            horizontalLineTo(19f)
        }
    }

    val Mic: ImageVector by lazy {
        strokeIcon("Mic") {
            moveTo(9f, 5f)
            arcTo(3f, 3f, 0f, true, true, 15f, 5f)
            verticalLineTo(11f)
            arcTo(3f, 3f, 0f, true, true, 9f, 11f)
            close()
            moveTo(5.5f, 11f)
            arcTo(6.5f, 6.5f, 0f, false, false, 18.5f, 11f)
            moveTo(12f, 17.5f)
            verticalLineTo(21f)
            moveTo(9f, 21f)
            horizontalLineTo(15f)
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            moveTo(11f, 4f)
            arcTo(7f, 7f, 0f, true, true, 11f, 18f)
            arcTo(7f, 7f, 0f, true, true, 11f, 4f)
            moveTo(16.2f, 16.2f)
            lineTo(20.5f, 20.5f)
        }
    }

    val Sparkles: ImageVector by lazy {
        strokeIcon("Sparkles") {
            moveTo(12f, 3f)
            quadTo(12f, 10f, 19f, 10f)
            quadTo(12f, 10f, 12f, 17f)
            quadTo(12f, 10f, 5f, 10f)
            quadTo(12f, 10f, 12f, 3f)
            close()
            moveTo(18f, 15f)
            quadTo(18f, 18f, 21f, 18f)
            quadTo(18f, 18f, 18f, 21f)
            quadTo(18f, 18f, 15f, 18f)
            quadTo(18f, 18f, 18f, 15f)
            close()
        }
    }

    val Backspace: ImageVector by lazy {
        strokeIcon("Backspace") {
            moveTo(19f, 12f)
            horizontalLineTo(5f)
            moveTo(10.5f, 6.5f)
            lineTo(5f, 12f)
            lineTo(10.5f, 17.5f)
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close", strokeWidth = 1.8f) {
            moveTo(6f, 6f)
            lineTo(18f, 18f)
            moveTo(18f, 6f)
            lineTo(6f, 18f)
        }
    }
}
