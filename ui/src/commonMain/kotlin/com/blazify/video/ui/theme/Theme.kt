package com.blazify.video.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.look.Appearance
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.core.look.Palette
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.bricolage_grotesque
import com.blazify.video.ui.resources.instrument_sans
import org.jetbrains.compose.resources.Font

/**
 * The colours to draw with, from the shared engine's palette. Every component
 * takes its colours from here, never from a literal, so light, dark, pure
 * black and dynamic colour reach everything at once.
 */
@Immutable
data class BlazixColors(
    val ground: Color,
    val surface: Color,
    val raised: Color,
    val line: Color,
    val bar: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val accent: Color,
    val onAccent: Color,
    val good: Color,
    /** Behind labels on pictures; dark in both modes. */
    val scrim: Color,
    val isDark: Boolean,
) {
    /** Text on a scrim, which is always light because the scrim is always dark. */
    val onScrim: Color get() = ON_SCRIM

    companion object {
        private val ON_SCRIM = Color(0xFFF3EFE8)

        fun of(palette: Palette) = BlazixColors(
            ground = Color(palette.ground), surface = Color(palette.surface), raised = Color(palette.raised),
            line = Color(palette.line), bar = Color(palette.bar), text = Color(palette.text),
            muted = Color(palette.muted), faint = Color(palette.faint), accent = Color(palette.accent),
            onAccent = Color(palette.onAccent), good = Color(palette.good), scrim = Color(palette.scrim),
            isDark = palette.isDark,
        )
    }
}

@Immutable
data class BlazixType(
    /** The two families, for building other styles. */
    val displayFamily: FontFamily,
    val sansFamily: FontFamily,
    /** The wordmark and screen titles. */
    val display: TextStyle,
    /** Section headings. */
    val heading: TextStyle,
    /** Video titles and row titles. */
    val title: TextStyle,
    val body: TextStyle,
    /** Channel names, view counts, small print. */
    val caption: TextStyle,
    val label: TextStyle,
)

object BlazixShapes {
    val card = RoundedCornerShape(18.dp)
    val thumbnail = RoundedCornerShape(16.dp)
    val small = RoundedCornerShape(12.dp)
    val tiny = RoundedCornerShape(4.dp)
    val pill = RoundedCornerShape(percent = 50)
}

/** How things move: short, eased, and the same everywhere. */
object BlazixMotion {
    /** Settles quickly without bouncing, for things arriving on screen. */
    val easeOut = CubicBezierEasing(0.2f, 0.7f, 0.2f, 1f)
    const val QUICK_MS = 160
    const val ENTER_MS = 550
    /** Each item in a list starts this much after the one before it. */
    const val STAGGER_MS = 50
    /** How long colours take to glide to a new theme, such as a new video's artwork. */
    const val RECOLOR_MS = 600
}

private val LocalColors = staticCompositionLocalOf<BlazixColors> { error("BlazixTheme is missing") }
private val LocalType = staticCompositionLocalOf<BlazixType> { error("BlazixTheme is missing") }
internal val LocalAppearance = staticCompositionLocalOf { Appearance() }

object Blazix {
    val colors: BlazixColors @Composable get() = LocalColors.current
    val type: BlazixType @Composable get() = LocalType.current

    /** Every look-and-feel choice, for components with more than one style. */
    val appearance: Appearance @Composable get() = LocalAppearance.current

    /** Whether things may move, and how much. */
    val motion: MotionLevel @Composable get() = LocalAppearance.current.motion
}

/**
 * Bricolage Grotesque for display, Instrument Sans for everything else. Both
 * are variable fonts, so each weight is a setting of one file.
 */
@Composable
private fun blazixType(colors: BlazixColors, scale: Float = 1f): BlazixType {
    fun weight(w: Int) = FontVariation.Settings(FontVariation.weight(w))
    val display = FontFamily(
        Font(Res.font.bricolage_grotesque, FontWeight.Bold, variationSettings = weight(700)),
        Font(Res.font.bricolage_grotesque, FontWeight.Medium, variationSettings = weight(500)),
    )
    val sans = FontFamily(
        Font(Res.font.instrument_sans, FontWeight.Normal, variationSettings = weight(400)),
        Font(Res.font.instrument_sans, FontWeight.Medium, variationSettings = weight(500)),
        Font(Res.font.instrument_sans, FontWeight.SemiBold, variationSettings = weight(600)),
    )
    return BlazixType(
        displayFamily = display,
        sansFamily = sans,
        display = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (28 * scale).sp, letterSpacing = (-0.5).sp, color = colors.text),
        heading = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (20 * scale).sp, color = colors.text),
        title = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = (15 * scale).sp, lineHeight = (20 * scale).sp, color = colors.text),
        body = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = (14 * scale).sp, lineHeight = (20 * scale).sp, color = colors.text),
        caption = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = (12 * scale).sp, lineHeight = (16 * scale).sp, color = colors.muted),
        label = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = (13 * scale).sp, color = colors.text),
    )
}

/** Every colour of [target], gliding to new values instead of jumping. */
@Composable
private fun animated(target: BlazixColors, motion: MotionLevel): BlazixColors {
    val spec = tween<Color>(if (motion == MotionLevel.Off) 0 else BlazixMotion.RECOLOR_MS, easing = BlazixMotion.easeOut)
    @Composable
    fun glide(color: Color) = animateColorAsState(color, spec, label = "recolor").value
    return BlazixColors(
        ground = glide(target.ground), surface = glide(target.surface), raised = glide(target.raised),
        line = glide(target.line), bar = glide(target.bar), text = glide(target.text), muted = glide(target.muted),
        faint = glide(target.faint), accent = glide(target.accent), onAccent = glide(target.onAccent),
        good = glide(target.good), scrim = target.scrim, isDark = target.isDark,
    )
}

/**
 * The theme for everything inside it, built from [appearance]. [artworkSeed]
 * is the colour picked from what is playing and [wallpaperSeed] the system's,
 * when the platform has one; either may be null.
 */
@Composable
fun BlazixTheme(
    appearance: Appearance = Appearance(),
    artworkSeed: Int? = null,
    wallpaperSeed: Int? = null,
    systemIsDark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = remember(appearance, artworkSeed, wallpaperSeed, systemIsDark) {
        appearance.palette(systemIsDark, artworkSeed, wallpaperSeed)
    }
    val colors = animated(BlazixColors.of(palette), appearance.motion)
    val type = blazixType(colors, appearance.text.factor)

    val material = if (colors.isDark) {
        darkColorScheme(
            primary = colors.accent, onPrimary = colors.onAccent, background = colors.ground, onBackground = colors.text,
            surface = colors.surface, onSurface = colors.text, surfaceVariant = colors.raised,
            onSurfaceVariant = colors.muted, outline = colors.line,
        )
    } else {
        lightColorScheme(
            primary = colors.accent, onPrimary = colors.onAccent, background = colors.ground, onBackground = colors.text,
            surface = colors.surface, onSurface = colors.text, surfaceVariant = colors.raised,
            onSurfaceVariant = colors.muted, outline = colors.line,
        )
    }

    // Material's own components (buttons, fields, dialogs) use the same families.
    val base = Typography()
    fun TextStyle.sans() = copy(fontFamily = type.sansFamily)
    fun TextStyle.display() = copy(fontFamily = type.displayFamily)
    val typography = Typography(
        displayLarge = base.displayLarge.display(), displayMedium = base.displayMedium.display(),
        displaySmall = base.displaySmall.display(), headlineLarge = base.headlineLarge.display(),
        headlineMedium = base.headlineMedium.display(), headlineSmall = base.headlineSmall.display(),
        titleLarge = base.titleLarge.display(), titleMedium = base.titleMedium.sans(), titleSmall = base.titleSmall.sans(),
        bodyLarge = base.bodyLarge.sans(), bodyMedium = base.bodyMedium.sans(), bodySmall = base.bodySmall.sans(),
        labelLarge = base.labelLarge.sans(), labelMedium = base.labelMedium.sans(), labelSmall = base.labelSmall.sans(),
    )
    CompositionLocalProvider(LocalColors provides colors, LocalType provides type, LocalAppearance provides appearance) {
        MaterialTheme(colorScheme = material, typography = typography, content = content)
    }
}
