package com.hmj.twotone.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp

/**
 * A Dutch canal-side street drawn in big pixels, under a sky that matches
 * the weather: sun or moon and stars, clouds, rain, snow, a thunderbolt, or fog.
 */
private const val W = 96
private const val H = 40
private const val GROUND = 33

// Buildings, drawn by hand. '#' is a dark pixel. Bottom row stands on the ground.
private val STEP_GABLE = listOf(
    "     #     ",
    "    ###    ",
    "    # #    ",
    "   ## ##   ",
    "   #   #   ",
    "  ##   ##  ",
    "  #     #  ",
    " ##     ## ",
    " # ## ## # ",
    " # ## ## # ",
    " #       # ",
    " # ## ## # ",
    " # ## ## # ",
    " #       # ",
    " #  ###  # ",
    " #  # #  # "
)
private val BELL_GABLE = listOf(
    "    ###    ",
    "   #   #   ",
    "   # # #   ",
    "  ##   ##  ",
    " #       # ",
    " # ## ## # ",
    " # ## ## # ",
    " #       # ",
    " # ## ## # ",
    " # ## ## # ",
    " #       # ",
    " #  ###  # ",
    " #  # #  # "
)
private val NECK_GABLE = listOf(
    "   ###   ",
    "   # #   ",
    "   ###   ",
    " ### ### ",
    " #     # ",
    " # # # # ",
    " #     # ",
    " # # # # ",
    " #     # ",
    " # # # # ",
    " #     # ",
    " # ### # ",
    " # # # # "
)
private val TREE = listOf(
    "  ###  ",
    " ##### ",
    "#######",
    "#######",
    " ##### ",
    "  ###  ",
    "   #   ",
    "   #   ",
    "   #   "
)
private val CLOUD = listOf(
    "    ####     ",
    "  ########   ",
    " ########### ",
    "#############"
)
private val CLOUD_SMALL = listOf(
    "  ###   ",
    " ###### ",
    "########"
)

private class Grid {
    val cells = BooleanArray(W * H)
    fun set(x: Int, y: Int) { if (x in 0 until W && y in 0 until H) cells[y * W + x] = true }
    fun clear(x: Int, y: Int) { if (x in 0 until W && y in 0 until H) cells[y * W + x] = false }
    fun get(x: Int, y: Int) = x in 0 until W && y in 0 until H && cells[y * W + x]
    fun stamp(art: List<String>, left: Int, bottom: Int, solid: Boolean = false) {
        val top = bottom - art.size + 1
        art.forEachIndexed { r, line ->
            line.forEachIndexed { c, ch -> if (ch == '#') set(left + c, top + r) }
            if (solid) {
                // fill the inside of the outline so clouds hide what's behind them
                val first = line.indexOf('#'); val last = line.lastIndexOf('#')
                if (first >= 0) for (c in first..last) set(left + c, top + r)
            }
        }
    }
    /** Blank out a shape first (for clouds drawn in front of the sun). */
    fun erase(art: List<String>, left: Int, bottom: Int) {
        val top = bottom - art.size + 1
        art.forEachIndexed { r, line ->
            val first = line.indexOf('#'); val last = line.lastIndexOf('#')
            if (first >= 0) for (c in first - 1..last + 1) clear(left + c, top + r)
        }
    }
}

private fun windmill(g: Grid, cx: Int) {
    val hubY = GROUND - 14
    // Tower: widens towards the ground
    for (y in hubY + 2..GROUND) {
        val half = 1 + (y - hubY - 2) / 4
        g.set(cx - half, y); g.set(cx + half, y)
    }
    for (x in cx - 1..cx + 1) g.set(x, hubY + 1)
    g.set(cx, GROUND - 1); g.set(cx, GROUND - 2)
    // Sails: an X, each arm two pixels wide with a lattice
    for (d in 1..9) {
        g.set(cx + d, hubY - d); g.set(cx - d, hubY + d)
        g.set(cx - d, hubY - d); g.set(cx + d, hubY + d)
        if (d >= 3 && d % 2 == 1) {
            g.set(cx + d + 1, hubY - d); g.set(cx - d - 1, hubY + d)
            g.set(cx - d, hubY - d - 1); g.set(cx + d, hubY + d + 1)
        }
    }
    g.set(cx, hubY)
}

private fun sun(g: Grid, cx: Int, cy: Int) {
    for (y in -3..3) for (x in -3..3) if (x * x + y * y <= 10) g.set(cx + x, cy + y)
    listOf(0 to -6, 0 to 6, -6 to 0, 6 to 0, 4 to 4, -4 to -4, 4 to -4, -4 to 4).forEach { (dx, dy) ->
        g.set(cx + dx, cy + dy)
        g.set(cx + dx - dx.coerceIn(-1, 1), cy + dy - dy.coerceIn(-1, 1))
    }
}

private fun moon(g: Grid, cx: Int, cy: Int) {
    for (y in -4..4) for (x in -4..4) {
        val inMoon = x * x + y * y <= 17
        val bite = (x - 2) * (x - 2) + (y + 1) * (y + 1) <= 12
        if (inMoon && !bite) g.set(cx + x, cy + y)
    }
}

/**
 * [f] is the animation frame (one a second): clouds drift, birds fly across fine days, stars
 * twinkle and creep across clear nights, rain and snow fall. Frame 0 is the still picture.
 */
private fun buildScene(symbol: String, isDay: Boolean, f: Int): Grid {
    val g = Grid()
    val night = !isDay || "night" in symbol
    val clear = "clearsky" in symbol || "fair" in symbol
    val partly = "partlycloudy" in symbol || "fair" in symbol
    val rain = "rain" in symbol || "sleet" in symbol
    val snow = "snow" in symbol || "sleet" in symbol
    val thunder = "thunder" in symbol
    val fog = "fog" in symbol
    val overcast = "cloudy" == symbol.substringBefore('_') || rain || snow || thunder
    /** A position that wanders right across the sky and comes back in on the left. */
    fun drift(x: Int, speed: Int, width: Int): Int {
        val span = W + width
        return ((x + f / speed) % span + span) % span - width
    }

    // Sky: sun or moon, stars on clear nights, birds on fine days
    if (!overcast && !fog) {
        if (night) {
            moon(g, 78, 7)
            val stars = listOf(12 to 4, 26 to 9, 41 to 3, 58 to 6, 66 to 12, 90 to 14, 5 to 13, 33 to 13, 50 to 11, 19 to 2)
            stars.forEachIndexed { i, (x, y) ->
                val sx = drift(x, 8, 0)
                if (sx in 72..84 && y < 13) return@forEachIndexed   // not over the moon
                if ((i + f) % 5 != 0) g.set(sx, y)                 // each star blinks now and then
                if ((i + f / 2) % 7 == 0) { g.set(sx - 1, y); g.set(sx + 1, y); g.set(sx, y - 1); g.set(sx, y + 1) }
            }
        } else {
            sun(g, 78, 8)
            // A ray that turns, so the sun looks alive
            if (f % 2 == 1) listOf(-5 to -2, 5 to 2, -2 to 5, 2 to -5).forEach { (dx, dy) -> g.set(78 + dx, 8 + dy) }
            if (clear) {
                // Two birds crossing, wings up then flat
                listOf(30 to 7, 38 to 5).forEachIndexed { i, (x0, y0) ->
                    val x = drift(x0, 1, 4)
                    val y = y0 + if ((f / 3 + i) % 4 == 0) 1 else 0
                    g.set(x, y)
                    if ((f + i) % 2 == 0) { g.set(x - 1, y - 1); g.set(x + 1, y - 1) } else { g.set(x - 1, y); g.set(x + 1, y) }
                }
            }
        }
    }
    // Clouds, drifting slowly
    if (partly && !overcast) { val x = drift(66, 2, 14); g.erase(CLOUD, x, 12); g.stamp(CLOUD, x, 12, solid = true) }
    if (overcast || fog) {
        g.stamp(CLOUD, drift(6, 3, 14), 7, solid = true)
        g.stamp(CLOUD_SMALL, drift(30, 2, 9), 5, solid = true)
        g.stamp(CLOUD, drift(48, 3, 14), 9, solid = true)
        g.stamp(CLOUD_SMALL, drift(74, 2, 9), 6, solid = true)
    }

    // The street: houses, a tree and a windmill on the far side of the canal
    g.stamp(TREE, 2, GROUND)
    g.stamp(STEP_GABLE, 10, GROUND)
    g.stamp(NECK_GABLE, 21, GROUND)
    g.stamp(BELL_GABLE, 30, GROUND)
    g.stamp(STEP_GABLE, 41, GROUND)
    windmill(g, 64)
    g.stamp(BELL_GABLE, 76, GROUND)
    g.stamp(TREE, 88, GROUND)
    for (x in 0 until W) g.set(x, GROUND)
    // Canal: ripples that move along
    for (y in GROUND + 2 until H step 2) for (x in 0 until W) if ((x + y + f) % 6 < 2) g.set(x, y)

    // Where the rooftops are, so rain and snow fall in front of the sky, not inside houses
    val roof = IntArray(W) { x -> (13 until GROUND).firstOrNull { y -> g.get(x, y) } ?: GROUND }
    fun inSky(x: Int, y: Int) = x in 0 until W && y < roof[x] - 1 && !g.get(x, y)

    // Weather in front of the street, falling
    if (rain) for (y0 in 11 until GROUND step 3) for (x in 0 until W step 5) {
        val y = 11 + (y0 - 11 + f) % (GROUND - 11)
        val xx = x + (y0 / 3) % 5
        if (inSky(xx, y) && inSky(xx - 1, y + 1)) { g.set(xx, y); g.set(xx - 1, y + 1) }
    }
    if (snow && !rain) for (y0 in 11 until GROUND step 4) for (x in 0 until W step 6) {
        val y = 11 + (y0 - 11 + f / 2) % (GROUND - 11)
        val xx = x + (y0 * 3) % 6 + if ((y + x) % 4 < 2) 0 else 1
        if (inSky(xx, y)) g.set(xx, y)
    }
    if (thunder && f % 6 < 2) {
        val bolt = listOf(54 to 10, 53 to 11, 52 to 12, 53 to 12, 54 to 12, 53 to 13, 52 to 14, 51 to 15)
        bolt.forEach { (x, y) -> g.set(x, y) }
    }
    if (fog) for (y in 14 until GROUND step 3) for (x in 0 until W) {
        if (((x + f / 2) / 4 + y) % 2 == 0) { if (g.get(x, y)) g.clear(x, y) else g.set(x, y) }
    }
    return g
}

/**
 * The scene, moving gently when [animate] is on (one frame a second, only while Two Tone is
 * on screen). On E-ink it comes to rest after [E_INK_FRAMES]: every frame there is a screen
 * update, which costs far more than the drawing. Opening the page again starts it again. [fromX]/[cols] show part of it, for a small card.
 */
@Composable
fun WeatherScene(symbol: String, isDay: Boolean, height: Dp, animate: Boolean = WeatherMotion.on, fromX: Int = 0, cols: Int = W) {
    val ink = LocalPalette.current.ink
    var frame by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(animate, com.hmj.twotone.Visible.on) {
        var left = if (isEInkDevice) E_INK_FRAMES else Int.MAX_VALUE
        while (animate && com.hmj.twotone.Visible.on && left-- > 0) { kotlinx.coroutines.delay(1_000); frame++ }
    }
    val grid = remember(symbol, isDay, frame) { buildScene(symbol, isDay, frame) }
    Canvas(Modifier.fillMaxWidth().height(height)) {
        // Whole pixels only, centred, so every square is the same size on E-ink.
        val cell = kotlin.math.floor(minOf(size.width / cols, size.height / H))
        if (cell < 1f) return@Canvas
        val left = kotlin.math.floor((size.width - cell * cols) / 2f)
        val top = kotlin.math.floor((size.height - cell * H) / 2f)
        // Neighbouring squares in a row are drawn as one bar: the same picture in far fewer steps.
        for (y in 0 until H) {
            var x = 0
            while (x < cols) {
                if (!grid.cells[y * W + x + fromX]) { x++; continue }
                val from = x
                while (x < cols && grid.cells[y * W + x + fromX]) x++
                drawRect(ink, Offset(left + from * cell, top + y * cell), Size((x - from) * cell, cell))
            }
        }
    }
}

/** How many seconds the weather picture moves for on E-ink. */
private const val E_INK_FRAMES = 30

/** Whether weather pictures move (settings › weather animation). */
object WeatherMotion { var on by androidx.compose.runtime.mutableStateOf(true) }
