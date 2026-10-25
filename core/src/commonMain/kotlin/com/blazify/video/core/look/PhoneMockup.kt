package com.blazify.video.core.look

import kotlin.math.max
import kotlin.math.min

/**
 * The phone drawn at the top of Look & feel, measured for the room the page gives it. Every part is a share
 * of its screen's width, so it is the same phone at any size and on every platform: a modern phone's tall
 * shape, a thin even bezel inside a slightly lighter rim, large corners that follow the screen's, and side
 * buttons standing out a little. The app is drawn inside on a screen of a usual phone's size,
 * [canvasWidth] by [canvasHeight], and scaled by [scale] to fill this one, so everything in it keeps its
 * proportions and nothing is cut off, however small or large the phone is drawn.
 *
 * Sizes are in density-independent units: dp on Android, points on the iPhone.
 */
data class PhoneMockup(
    /** How wide the screen inside the bezel is. */
    val screenWidth: Float,
    /** Whether the phone stands beside the choices, on a wide and low screen, rather than above them. */
    val beside: Boolean,
) {
    /** The screen's height, a modern phone's 19.5 to 9. */
    val screenHeight: Float get() = screenWidth * TALL

    /** The lighter band round the phone's edge. */
    val rim: Float get() = screenWidth * RIM

    /** The black band between the rim and the screen, the same all round. */
    val bezel: Float get() = screenWidth * BEZEL

    /** The screen's corner radius; the body's follows it, one bezel and rim further out. */
    val screenCorner: Float get() = screenWidth * CORNER
    val bodyCorner: Float get() = screenCorner + bezel + rim

    /** The phone's body, rim to rim. */
    val bodyWidth: Float get() = screenWidth + 2 * (rim + bezel)
    val bodyHeight: Float get() = screenHeight + 2 * (rim + bezel)

    /** How far the side buttons stand out from the body, on each side. */
    val buttonDepth: Float get() = screenWidth * BUTTON

    /** The room the phone takes across, its side buttons included. */
    val outerWidth: Float get() = bodyWidth + 2 * buttonDepth

    /** The size the app is laid out at inside, a usual phone's, before it is scaled to the screen. */
    val canvasWidth: Float get() = CANVAS_WIDTH
    val canvasHeight: Float get() = CANVAS_WIDTH * TALL

    /** How much the app inside is scaled to fill the screen. */
    val scale: Float get() = screenWidth / CANVAS_WIDTH
}

/**
 * The phone for a page [width] across, inside its margins, whose visible part is [height] tall.
 *
 * On a phone held upright and on a tablet, it stands above the choices: a share of the width, made smaller
 * where the page is short so the whole phone shows with the section tabs and the first choices under it.
 * Only on a very short page does it give up the room for the first choices, and then it still leaves the
 * tabs in view. It never grows past a comfortable size on a tablet. On a wide, low screen, as a phone on its
 * side, it stands beside the choices instead, as tall as the page allows.
 */
fun phoneMockupFor(width: Float, height: Float): PhoneMockup {
    val across = 1 + 2 * (RIM + BEZEL + BUTTON)
    val tall = TALL + 2 * (RIM + BEZEL)
    val beside = width >= BESIDE_FROM && width > height
    val screen = if (beside) {
        min(min((height - BESIDE_MARGIN * 2) / tall, width * BESIDE_SHARE / across), LARGEST)
    } else {
        val withChoices = (height - ROOM_FOR_CHOICES) / tall
        val withTabs = (height - ROOM_FOR_TABS) / tall
        min(min(width * SHARE / across, LARGEST), max(withChoices, min(COMFORTABLE, withTabs)))
    }
    // Never so small it can't be made out, and never wider than the page.
    return PhoneMockup(min(max(screen, SMALLEST), width / across), beside)
}

/** A modern phone's screen, 19.5 tall to 9 wide. */
private const val TALL = 19.5f / 9f

/** The rim, bezel, screen corners and side buttons, each as a share of the screen's width. */
private const val RIM = 0.012f
private const val BEZEL = 0.028f
private const val CORNER = 0.125f
private const val BUTTON = 0.012f

/** The width the app is laid out at inside the phone, a usual phone's. */
private const val CANVAS_WIDTH = 360f

/** The share of the page's width the phone takes when it stands above the choices. */
private const val SHARE = 0.62f

/**
 * The room kept on the page besides the phone: for the line of words over it, the section tabs and the first
 * choices of a section; or, on a very short page, only the words and the tabs.
 */
private const val ROOM_FOR_CHOICES = 236f
private const val ROOM_FOR_TABS = 120f

/** The screen width the phone keeps on a short page before it gives up the room for the first choices. */
private const val COMFORTABLE = 150f

/** The largest and the smallest screen widths drawn. */
private const val LARGEST = 300f
private const val SMALLEST = 72f

/** From how wide a page, when it is wider than tall, the phone stands beside the choices; its share there and its margin above and below. */
private const val BESIDE_FROM = 560f
private const val BESIDE_SHARE = 0.42f
private const val BESIDE_MARGIN = 16f
