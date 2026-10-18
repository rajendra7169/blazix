package com.blazify.video.ui.icons

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Blazix's own line icons, drawn on a 24-unit grid with a 2-unit stroke. The
 * iPhone app draws the same paths, so both look alike. The colour comes from
 * the Icon's tint.
 */
object BlazixIcons {

    val Home = line("M4 11l8-7 8 7v9a1 1 0 0 1-1 1h-4v-6h-6v6H5a1 1 0 0 1-1-1z")
    val Shorts = line("M9 2.5h6a3 3 0 0 1 3 3v13a3 3 0 0 1-3 3H9a3 3 0 0 1-3-3v-13a3 3 0 0 1 3-3z", filled = "M10.5 9.5l4 2.5-4 2.5z")
    val Explore = line("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM15.5 8.5l-2 5-5 2 2-5z")
    val Offline = line("M12 4v11M7 10l5 5 5-5M5 20h14")
    val Library = line("M5 4h4a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM15 4h4a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z")
    val Search = line("M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-3.5-3.5")
    val Back = line("M15 5l-7 7 7 7")
    val Pause = line("M7 5h3v14H7zM14 5h3v14h-3z", strokeless = true)
    val Play = line("M8 5l11 7-11 7z", strokeless = true)

    private fun line(path: String, filled: String? = null, strokeless: Boolean = false): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = PathParser().parsePathString(path).toNodes(),
                fill = if (strokeless) SolidColor(Color.Black) else null,
                stroke = if (strokeless) null else SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .apply {
                if (filled != null) {
                    addPath(pathData = PathParser().parsePathString(filled).toNodes(), fill = SolidColor(Color.Black))
                }
            }
            .build()
}
