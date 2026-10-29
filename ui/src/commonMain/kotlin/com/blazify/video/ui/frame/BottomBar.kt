package com.blazify.video.ui.frame

import androidx.compose.animation.animateColorAsState
import com.blazify.video.ui.blocks.pointingHand
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blazify.video.core.look.TabLabels
import com.blazify.video.ui.icons.BlazixIcons
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixMotion
import com.blazify.video.ui.theme.BlazixShapes

internal data class TabItem(val tab: Tab, val label: String, val icon: ImageVector)

/** The five tabs, as the bar and the wide window's guide both show them. */
internal val TAB_ITEMS = listOf(
    TabItem(Tab.Home, "Home", BlazixIcons.Home),
    TabItem(Tab.Shorts, "Shorts", BlazixIcons.Shorts),
    TabItem(Tab.Explore, "Explore", BlazixIcons.Explore),
    TabItem(Tab.Offline, "Offline", BlazixIcons.Offline),
    TabItem(Tab.Library, "Library", BlazixIcons.Library),
)

/** The tabs that can never be taken out of the bar. */
val ALWAYS_SHOWN = setOf(Tab.Home, Tab.Library)

/** The five tabs, less any taken out in Look & feel. The chosen one turns ember and grows a soft pill behind its icon. */
@Composable
fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(Blazix.colors.bar)) {
        HorizontalDivider(color = Blazix.colors.raised)
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).height(68.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val hidden = Blazix.appearance.hiddenTabs
            val order = Blazix.appearance.tabsInOrder(TAB_ITEMS.map { it.tab.name })
            TAB_ITEMS.sortedBy { order.indexOf(it.tab.name) }.filter { it.tab.name !in hidden || it.tab in ALWAYS_SHOWN }.forEach { item ->
                TabButton(item, item.tab == selected, Modifier.weight(1f)) { onSelect(item.tab) }
            }
        }
    }
}

@Composable
private fun TabButton(item: TabItem, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = Blazix.colors
    val tint by animateColorAsState(if (chosen) colors.accent else colors.muted, tween(BlazixMotion.QUICK_MS * 2))
    val pill by animateFloatAsState(if (chosen) 1f else 0f, tween(BlazixMotion.ENTER_MS / 2, easing = BlazixMotion.easeOut))
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.92f else 1f, tween(BlazixMotion.QUICK_MS))

    Column(
        modifier
            .height(68.dp)
            .pointingHand()
            .selectable(
                selected = chosen,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = interaction,
                indication = null,
            )
            .scale(press),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .width(56.dp)
                    .height(30.dp)
                    .graphicsLayer {
                        alpha = pill
                        scaleX = 0.6f + 0.4f * pill
                    }
                    .background(colors.accent.copy(alpha = 0.14f), BlazixShapes.pill),
            )
            Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        // The name shows under every tab, under the chosen one only, or nowhere, as the look and feel says.
        val named = when (Blazix.appearance.tabLabels) {
            TabLabels.Always -> true
            TabLabels.Selected -> chosen
            TabLabels.Never -> false
        }
        if (named) {
            Text(
                item.label,
                color = tint,
                fontSize = 11.sp,
                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                fontFamily = Blazix.type.sansFamily,
            )
        }
    }
}
