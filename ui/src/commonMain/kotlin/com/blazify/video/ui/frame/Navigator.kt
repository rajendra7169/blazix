package com.blazify.video.ui.frame

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The five places the bottom bar leads to. */
enum class Tab { Home, Shorts, Explore, Offline, Library }

/** A screen inside a tab. Tabs start at their own root and stack screens on top. */
sealed interface Screen {
    data class Root(val tab: Tab) : Screen

    /** A developer screen showing every building block, while the app is being built. */
    data object BuildingBlocks : Screen

    /** The customisation hub. */
    data object LookAndFeel : Screen
}

/**
 * Where the person is: which tab is showing, and the screens stacked inside
 * each tab. Every tab keeps its own stack, so switching tabs and back returns
 * to where they were, the way people expect from a phone app.
 */
@Stable
class Navigator(start: Tab = Tab.Home) {

    var tab by mutableStateOf(start)
        private set

    private var stacks by mutableStateOf(Tab.entries.associateWith { listOf<Screen>(Screen.Root(it)) })

    val current: Screen get() = stacks.getValue(tab).last()

    val canGoBack: Boolean get() = stacks.getValue(tab).size > 1 || tab != Tab.Home

    /** Opens [tab]. Opening the tab that is already showing returns it to its root. */
    fun select(tab: Tab) {
        if (tab == this.tab) {
            stacks = stacks + (tab to stacks.getValue(tab).take(1))
        }
        this.tab = tab
    }

    fun open(screen: Screen) {
        stacks = stacks + (tab to stacks.getValue(tab) + screen)
    }

    /** One step back: the previous screen in this tab, else Home. False when there is nowhere to go. */
    fun back(): Boolean {
        val stack = stacks.getValue(tab)
        return when {
            stack.size > 1 -> {
                stacks = stacks + (tab to stack.dropLast(1))
                true
            }
            tab != Tab.Home -> {
                tab = Tab.Home
                true
            }
            else -> false
        }
    }
}
