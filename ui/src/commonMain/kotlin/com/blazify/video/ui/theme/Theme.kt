package com.blazify.video.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.bricolage_grotesque
import com.blazify.video.ui.resources.instrument_sans
import org.jetbrains.compose.resources.Font

/**
 * Blazix's colours. The same values live in the iPhone app's Theme.swift, so
 * both apps look the same; change them together.
 */
@Immutable
data class BlazixColors(
    /** The screen behind everything. */
    val ground: Color = Color(0xFF0A0A0B),
    /** Cards and fields. */
    val surface: Color = Color(0xFF161618),
    /** Things that sit on a card: chips, the mini player. */
    val raised: Color = Color(0xFF1E1E21),
    val line: Color = Color(0xFF2A2A2E),
    val text: Color = Color(0xFFF3EFE8),
    /** Secondary text. Still 7:1 against the ground. */
    val muted: Color = Color(0xFFA39E96),
    val faint: Color = Color(0xFF7C7770),
    /** The one accent: ember. */
    val accent: Color = Color(0xFFFF8A3D),
    /** Text and icons placed on the accent. */
    val onAccent: Color = Color(0xFF1A0E05),
    val good: Color = Color(0xFF4CC38A),
)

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
}

private val LocalColors = staticCompositionLocalOf { BlazixColors() }
private val LocalType = staticCompositionLocalOf<BlazixType> { error("BlazixTheme is missing") }

object Blazix {
    val colors: BlazixColors @Composable get() = LocalColors.current
    val type: BlazixType @Composable get() = LocalType.current
}

/**
 * Bricolage Grotesque for display, Instrument Sans for everything else. Both
 * are variable fonts, so each weight is a setting of one file.
 */
@Composable
private fun blazixType(colors: BlazixColors): BlazixType {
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
        display = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = (-0.5).sp, color = colors.text),
        heading = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = colors.text),
        title = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, color = colors.text),
        body = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, color = colors.text),
        caption = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, color = colors.muted),
        label = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colors.text),
    )
}

@Composable
fun BlazixTheme(colors: BlazixColors = BlazixColors(), content: @Composable () -> Unit) {
    val type = blazixType(colors)
    val material = darkColorScheme(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        background = colors.ground,
        onBackground = colors.text,
        surface = colors.surface,
        onSurface = colors.text,
        surfaceVariant = colors.raised,
        onSurfaceVariant = colors.muted,
        outline = colors.line,
    )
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
    CompositionLocalProvider(LocalColors provides colors, LocalType provides type) {
        MaterialTheme(colorScheme = material, typography = typography, content = content)
    }
}
