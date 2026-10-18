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
    val Close = line("M6 6l12 12M18 6L6 18")
    val Down = line("M6 9l6 6 6-6")
    val Next = line("M6 5l9 7-9 7zM18 5v14", strokeless = false)
    val Previous = line("M18 5l-9 7 9 7zM6 5v14", strokeless = false)
    val Fullscreen = line("M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5")
    val ExitFullscreen = line("M9 4v5H4M20 9h-5V4M15 20v-5h5M4 15h5v5")
    val Captions = line("M4 6h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1zM10 10.5a2 2 0 1 0 0 3M17 10.5a2 2 0 1 0 0 3")
    val ThumbUp = line("M7 11v9H4v-9zM7 11l4-7a2 2 0 0 1 2.7 1.8L13 10h5.5a2 2 0 0 1 2 2.3l-1.2 6A2 2 0 0 1 17.3 20H7")
    val ThumbUpFilled = line("M7 11v9H4v-9zM7 11l4-7a2 2 0 0 1 2.7 1.8L13 10h5.5a2 2 0 0 1 2 2.3l-1.2 6A2 2 0 0 1 17.3 20H7z", strokeless = true)
    val ThumbDown = line("M17 13V4h3v9zM17 13l-4 7a2 2 0 0 1-2.7-1.8L11 14H5.5a2 2 0 0 1-2-2.3l1.2-6A2 2 0 0 1 6.7 4H17")
    val ThumbDownFilled = line("M17 13V4h3v9zM17 13l-4 7a2 2 0 0 1-2.7-1.8L11 14H5.5a2 2 0 0 1-2-2.3l1.2-6A2 2 0 0 1 6.7 4H17z", strokeless = true)
    val Share = line("M14 5l6 6-6 6M20 11H10a6 6 0 0 0-6 6v2")
    val Comment = line("M5 5h14a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H9l-4 3v-3a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z")
    // Eight even teeth around a round hole, drawn to exact angles so it sits true at any size.
    val Settings = line("M10.37 5.19L10.51 2.62A9.5 9.5 0 0 1 13.49 2.62L13.63 5.19A7 7 0 0 1 15.66 6.03L17.58 4.31A9.5 9.5 0 0 1 19.69 6.42L17.97 8.34A7 7 0 0 1 18.81 10.37L21.38 10.51A9.5 9.5 0 0 1 21.38 13.49L18.81 13.63A7 7 0 0 1 17.97 15.66L19.69 17.58A9.5 9.5 0 0 1 17.58 19.69L15.66 17.97A7 7 0 0 1 13.63 18.81L13.49 21.38A9.5 9.5 0 0 1 10.51 21.38L10.37 18.81A7 7 0 0 1 8.34 17.97L6.42 19.69A9.5 9.5 0 0 1 4.31 17.58L6.03 15.66A7 7 0 0 1 5.19 13.63L2.62 13.49A9.5 9.5 0 0 1 2.62 10.51L5.19 10.37A7 7 0 0 1 6.03 8.34L4.31 6.42A9.5 9.5 0 0 1 6.42 4.31L8.34 6.03A7 7 0 0 1 10.37 5.19ZM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z")
    val Tune = line("M4 7h9M17 7h3M15 5v4M4 17h3M11 17h9M9 15v4")
    val Mic = line("M12 3a3 3 0 0 1 3 3v6a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3zM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21")
    val Person = line("M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 20.5a7.5 7.5 0 0 1 15 0")
    val Heart = line("M12 20s-7.5-4.6-7.5-10.2A4.2 4.2 0 0 1 12 7.3a4.2 4.2 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z")
    val HeartFilled = line("M12 20s-7.5-4.6-7.5-10.2A4.2 4.2 0 0 1 12 7.3a4.2 4.2 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z", strokeless = true)
    val Later = line("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 7.5V12l3 2")
    val Save = line("M6.5 4h11v16.5L12 16.8l-5.5 3.7z")
    val SaveFilled = line("M6.5 4h11v16.5L12 16.8l-5.5 3.7z", strokeless = true)
    val History = line("M3.5 12a8.5 8.5 0 1 0 2.5-6M3.5 4v4h4M12 8v4.2l2.8 1.8")
    val Check = line("M5 12.5l4.5 4.5L19 7.5")
    val Forward = line("M9 5l7 7-7 7")
    val Palette = line("M12 3.5a8.5 8.5 0 0 0 0 17c1 0 1.6-.7 1.6-1.5 0-1.1-.9-1.5-.9-2.4 0-.9.8-1.6 1.7-1.6h2.1a4 4 0 0 0 4-4c0-4.3-3.8-7.5-8.5-7.5z", filled = "M7.6 11.2a1.2 1.2 0 1 0 0 .1zM10 7.6a1.2 1.2 0 1 0 0 .1zM14.4 7.6a1.2 1.2 0 1 0 0 .1z")
    val Wrench = line("M14.5 6.5a4 4 0 0 0 5 5l-8 8a2.1 2.1 0 0 1-3-3l8-8a4 4 0 0 0-2-2z")

    val Link = line("M10 14a4.5 4.5 0 0 0 6.36 0l3.18-3.18a4.5 4.5 0 0 0-6.36-6.36l-1.1 1.1M14 10a4.5 4.5 0 0 0-6.36 0l-3.18 3.18a4.5 4.5 0 0 0 6.36 6.36l1.1-1.1")
    val Globe = line("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM3 12h18M12 3a13.5 13.5 0 0 1 0 18M12 3a13.5 13.5 0 0 0 0 18")
    val Calendar = line("M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM4 10h16M8 3v4M16 3v4")
    val Chart = line("M4 20h16M6 16l4-5 3 3 5-7")
    val Bell = line("M6 17v-6a6 6 0 0 1 12 0v6l1.5 2h-15zM10 21h4")
    val Place = line("M12 21s-6.5-6-6.5-11a6.5 6.5 0 0 1 13 0c0 5-6.5 11-6.5 11zM12 8a2 2 0 1 0 0 4 2 2 0 0 0 0-4z")
    val Dot = line("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", strokeless = true)
    val More = line("M9 6l6 6-6 6")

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
