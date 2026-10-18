package com.blazify.video.ui.looks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.blazify.video.core.look.Accent
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.core.look.CardLayout
import com.blazify.video.core.look.ColorSource
import com.blazify.video.core.look.MotionLevel
import com.blazify.video.core.look.ThemeMode
import com.blazify.video.ui.blocks.ChoiceCard
import com.blazify.video.ui.blocks.SAMPLE_VIDEOS
import com.blazify.video.ui.blocks.Segments
import com.blazify.video.ui.blocks.Swatch
import com.blazify.video.ui.blocks.ToggleRow
import com.blazify.video.ui.blocks.VideoFeed
import com.blazify.video.ui.blocks.riseIn
import com.blazify.video.ui.frame.BottomBar
import com.blazify.video.ui.frame.Tab
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes

private enum class Section(val title: String) { Theme("Theme"), Layout("Layout"), Motion("Motion") }

/**
 * The customisation hub: a live preview made of the app's real parts, and the
 * choices under it. Every change is saved at once and shows in the preview and
 * everywhere else in the same moment.
 */
@Composable
fun LookAndFeel(store: AppearanceStore, wallpaperAvailable: Boolean) {
    var section by remember { mutableStateOf(Section.Theme) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(Modifier.riseIn(0), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Look & feel", style = Blazix.type.display)
            Text("Every change shows here and across the app at once.", style = Blazix.type.caption)
        }
        Box(Modifier.fillMaxWidth().riseIn(1), contentAlignment = Alignment.Center) { LivePreview() }
        Segments(
            Section.entries, section, { it.title }, { section = it },
            Modifier.riseIn(2).horizontalScroll(rememberScrollState()),
        )
        AnimatedContent(
            targetState = section,
            transitionSpec = { fadeIn(tween(BlazixMotion.ENTER_MS / 2)).togetherWith(fadeOut(tween(BlazixMotion.QUICK_MS))) },
            label = "section",
        ) { shown ->
            when (shown) {
                Section.Theme -> ThemeChoices(store, wallpaperAvailable)
                Section.Layout -> LayoutChoices(store)
                Section.Motion -> MotionChoices(store)
            }
        }
    }
}

@Composable
private fun ThemeChoices(store: AppearanceStore, wallpaperAvailable: Boolean) {
    val appearance by store.appearance.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading("Mode")
        Segments(ThemeMode.entries, appearance.mode, { it.name }, { mode -> store.update { it.copy(mode = mode) } })

        Box(Modifier.fillMaxWidth().clip(BlazixShapes.card).background(Blazix.colors.surface)) {
            ToggleRow(
                "Pure black",
                "Black backgrounds in dark mode, easy on screens that light each pixel",
                appearance.pureBlack,
                { on -> store.update { it.copy(pureBlack = on) } },
            )
        }

        Heading("Colour comes from")
        val sources = buildList {
            add(Triple(ColorSource.Artwork, "What's playing", "Each video tints the app with its own colour"))
            if (wallpaperAvailable) add(Triple(ColorSource.Wallpaper, "Your wallpaper", "The colours your phone already uses"))
            add(Triple(ColorSource.Accent, "One accent", "Always the colour you pick below"))
        }
        sources.forEach { (source, title, help) ->
            ChoiceCard(title, help, appearance.colorSource == source, { store.update { it.copy(colorSource = source) } }, Modifier.fillMaxWidth())
        }

        Heading("Accent")
        if (appearance.colorSource != ColorSource.Accent) {
            Text("Used whenever nothing else gives a colour.", style = Blazix.type.caption)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Accent.entries.forEach { accent ->
                Swatch(Color(accent.argb), appearance.accent == accent, accent.name, { store.update { it.copy(accent = accent) } })
            }
        }
    }
}

@Composable
private fun LayoutChoices(store: AppearanceStore) {
    val appearance by store.appearance.collectAsState()
    val options = listOf(
        Triple(CardLayout.Large, "Large cards", "One video across the width, picture first"),
        Triple(CardLayout.List, "List", "Picture on the left, more videos on screen"),
        Triple(CardLayout.Grid, "Grid", "Two columns, for browsing quickly"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Lists of videos")
        options.forEach { (layout, title, help) ->
            ChoiceCard(title, help, appearance.cards == layout, { store.update { it.copy(cards = layout) } }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun MotionChoices(store: AppearanceStore) {
    val appearance by store.appearance.collectAsState()
    val options = listOf(
        Triple(MotionLevel.Full, "Full", "Everything glides, rises and responds to touch"),
        Triple(MotionLevel.Reduced, "Reduced", "Soft fades only, nothing slides or grows"),
        Triple(MotionLevel.Off, "Off", "Changes happen at once"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Movement")
        options.forEach { (level, title, help) ->
            ChoiceCard(title, help, appearance.motion == level, { store.update { it.copy(motion = level) } }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = Blazix.type.heading)

/**
 * A small phone showing the real app: the same feed and bottom bar, drawn at
 * full size and scaled down, so it can never drift from what the app shows.
 */
@Composable
private fun LivePreview() {
    val colors = Blazix.colors
    val scale = 0.56f
    Box(
        Modifier
            .size(width = (360 * scale).dp, height = (700 * scale).dp)
            .clip(RoundedCornerShape(26.dp))
            .border(2.dp, colors.line, RoundedCornerShape(26.dp))
            .background(colors.ground),
    ) {
        Column(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize(360.dp, 700.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
                .background(colors.ground),
        ) {
            Row(Modifier.padding(20.dp, 20.dp, 20.dp, 12.dp), verticalAlignment = Alignment.Bottom) {
                Text("blazix", style = Blazix.type.display)
                Box(Modifier.padding(start = 2.dp, bottom = 9.dp).size(8.dp).clip(CircleShape).background(colors.accent))
            }
            VideoFeed(SAMPLE_VIDEOS, onOpen = {}, modifier = Modifier.weight(1f).padding(horizontal = 20.dp))
            BottomBar(selected = Tab.Home, onSelect = {})
        }
    }
}
