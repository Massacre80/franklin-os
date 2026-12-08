package com.jio.franklin.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Hugeicons stroke-rounded icons of the launcher Settings top bar (Paper `04 · TV Settings`,
 * "Settings Top Bar"), drawn at the same weight as [FranklinHugeIcons]. The bar also uses
 * [FranklinHugeIcons.Play], [FranklinHugeIcons.LiveTv] and [FranklinHugeIcons.Settings].
 */
object FranklinSettingsIcons {

    private fun svgIcon(
        name: String,
        paths: List<String>,
        strokeWidth: Float = 1.9f,
        autoMirror: Boolean = false,
    ): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = autoMirror,
        ).apply {
            paths.forEach { d ->
                addPath(
                    pathData = PathParser().parsePathString(d).toNodes(),
                    fill = null,
                    stroke = SolidColor(Color.White),
                    strokeLineWidth = strokeWidth,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    /** Account (Hugeicons user). */
    val Account: ImageVector by lazy {
        svgIcon(
            name = "Account",
            paths = listOf(
                "M6.578 15.482C5.163 16.324 1.454 18.044 3.713 20.197C4.816 21.248 6.045 22 7.59 22H16.41C17.955 22 19.184 21.248 20.287 20.197C22.546 18.044 18.837 16.324 17.422 15.482C14.105 13.506 9.895 13.506 6.578 15.482Z",
                "M16.5 6.5C16.5 8.985 14.485 11 12 11C9.515 11 7.5 8.985 7.5 6.5C7.5 4.015 9.515 2 12 2C14.485 2 16.5 4.015 16.5 6.5Z",
            ),
        )
    }

    /** Display (Hugeicons computer). */
    val Display: ImageVector by lazy {
        svgIcon(
            name = "Display",
            paths = listOf(
                "M14 2H10C6.229 2 4.343 2 3.172 3.172C2 4.343 2 6.229 2 10V11C2 14.771 2 16.657 3.172 17.828C4.343 19 6.229 19 10 19H14C17.771 19 19.657 19 20.828 17.828C22 16.657 22 14.771 22 11V10C22 6.229 22 4.343 20.828 3.172C19.657 2 17.771 2 14 2Z",
                "M15 22H9M12 19V22",
            ),
        )
    }

    /** Sources (Hugeicons link). */
    val Sources: ImageVector by lazy {
        svgIcon(
            name = "Sources",
            paths = listOf(
                "M9.521 14.479L14.479 9.521M12.73 15.959L10.807 17.882C9.165 19.524 6.502 19.524 4.86 17.882C3.218 16.24 3.218 13.577 4.86 11.935L6.783 10.012M17.217 13.988L19.14 12.065C20.782 10.423 20.782 7.76 19.14 6.118C17.498 4.476 14.835 4.476 13.193 6.118L11.27 8.041",
            ),
        )
    }

    /** Back (chevron pointing to the start). */
    val Back: ImageVector by lazy {
        svgIcon(name = "Back", paths = listOf("M15 6L9 12L15 18"), strokeWidth = 2.2f, autoMirror = true)
    }
}
