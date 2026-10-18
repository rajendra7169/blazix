package com.blazify.video.ui.frame

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.blazify.video.core.look.AppearanceStore
import com.blazify.video.ui.blocks.BuildingBlocks
import com.blazify.video.ui.blocks.PrimaryButton
import com.blazify.video.ui.looks.LookAndFeel
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion

/**
 * The whole app inside its frame: the screen for the current tab, with the
 * bottom bar under it. Moving between screens fades the old one out while the
 * new one rises in.
 *
 * [devTools] is shown in the Library tab while the engine is being built, so
 * each platform can open its own test screen.
 */
@Composable
fun BlazixApp(
    store: AppearanceStore,
    navigator: Navigator = remember { Navigator() },
    wallpaperAvailable: Boolean = false,
    devTools: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize().background(Blazix.colors.ground)) {
        Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.statusBars)) {
            AnimatedContent(
                targetState = navigator.current,
                transitionSpec = {
                    (fadeIn(tween(BlazixMotion.ENTER_MS / 2)) +
                        slideInVertically(tween(BlazixMotion.ENTER_MS, easing = BlazixMotion.easeOut)) { it / 40 })
                        .togetherWith(fadeOut(tween(BlazixMotion.QUICK_MS)))
                },
                label = "screen",
            ) { screen ->
                when (screen) {
                    is Screen.Root -> TabRoot(screen.tab, navigator, devTools)
                    Screen.BuildingBlocks -> BuildingBlocks()
                    Screen.LookAndFeel -> LookAndFeel(store, wallpaperAvailable)
                }
            }
        }
        BottomBar(selected = navigator.tab, onSelect = navigator::select)
    }
}

/** Each tab's first screen. They fill in step by step as the screens are built. */
@Composable
private fun TabRoot(tab: Tab, navigator: Navigator, devTools: (@Composable () -> Unit)?) {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tab.name, style = Blazix.type.display)
        Text("This screen is built in a later step.", style = Blazix.type.caption)
        if (tab == Tab.Library) {
            PrimaryButton("Look & feel", onClick = { navigator.open(Screen.LookAndFeel) })
            PrimaryButton("See the building blocks", onClick = { navigator.open(Screen.BuildingBlocks) })
            devTools?.invoke()
        }
    }
}
