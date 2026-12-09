package com.jio.franklin.voice.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The overlay's stroke icons (24-unit grid, 2-unit stroke), from the Paper spec's SVGs. */
object AssistantIcons {
    private fun icon(name: String, vararg paths: String): ImageVector = ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).apply {
        paths.forEach { d ->
            addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    val Mic = icon("Mic", "M12 2a3 3 0 0 1 3 3v6a3 3 0 0 1 -6 0v-6a3 3 0 0 1 3 -3z", "M5 10v1a7 7 0 0 0 14 0v-1", "M12 18v4")
    val Expand = icon("Expand", "M15 3h6v6", "M9 21H3v-6", "M21 3l-7 7", "M3 21l7-7")
    val Collapse = icon("Collapse", "M4 14h6v6", "M20 10h-6V4", "M14 10l7-7", "M3 21l7-7")
    val Plus = icon("Plus", "M12 5v14", "M5 12h14")
    val External = icon("External", "M7 17L17 7", "M8 7h9v9")
    val Arrow = icon("Arrow", "M5 12h14", "M13 6l6 6-6 6")
    val Retry = icon("Retry", "M3 12a9 9 0 1 0 3 -6.7", "M3 4v5h5")
    val WifiOff = icon(
        "WifiOff", "M2 2l20 20", "M8.5 16.5a5 5 0 0 1 7 0", "M2 8.82a15 15 0 0 1 4.17 -2.65",
        "M10.66 5c4.01 -.36 8.14 .9 11.34 3.76", "M16.85 11.25a10 10 0 0 1 2.22 1.68", "M5 13a10 10 0 0 1 5.24 -2.76", "M12 20h.01",
    )
}
