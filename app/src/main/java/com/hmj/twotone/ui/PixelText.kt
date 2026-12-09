package com.hmj.twotone.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A hand-drawn 5×7 pixel font for the clock. '#' is a lit pixel. */
private val GLYPHS: Map<Char, List<String>> = mapOf(
    '0' to listOf(" ### ", "#   #", "#  ##", "# # #", "##  #", "#   #", " ### "),
    '1' to listOf("  #  ", " ##  ", "  #  ", "  #  ", "  #  ", "  #  ", " ### "),
    '2' to listOf(" ### ", "#   #", "    #", "   # ", "  #  ", " #   ", "#####"),
    '3' to listOf("#####", "   # ", "  #  ", "   # ", "    #", "#   #", " ### "),
    '4' to listOf("   # ", "  ## ", " # # ", "#  # ", "#####", "   # ", "   # "),
    '5' to listOf("#####", "#    ", "#### ", "    #", "    #", "#   #", " ### "),
    '6' to listOf("  ## ", " #   ", "#    ", "#### ", "#   #", "#   #", " ### "),
    '7' to listOf("#####", "    #", "   # ", "  #  ", " #   ", " #   ", " #   "),
    '8' to listOf(" ### ", "#   #", "#   #", " ### ", "#   #", "#   #", " ### "),
    '9' to listOf(" ### ", "#   #", "#   #", " ####", "    #", "   # ", " ##  "),
    ':' to listOf(" ", " ", "#", " ", "#", " ", " ")
)

/** Draws [text] in the pixel font, each pixel [cell] wide. */
@Composable
fun PixelText(text: String, modifier: Modifier = Modifier, cell: Dp = 9.dp) {
    val glyphs = text.mapNotNull { GLYPHS[it] }
    val rows = List(7) { r -> glyphs.joinToString(" ") { it[r] } }
    PixelGrid(rows, modifier, cell)
}

/** Draws any grid of '#' pixels. Each pixel has a hairline gap, like an LCD. */
@Composable
fun PixelGrid(rows: List<String>, modifier: Modifier = Modifier, cell: Dp = 3.dp) {
    val pal = LocalPalette.current
    val ink = pal.ink
    val cols = rows.maxOfOrNull { it.length } ?: 0
    val density = androidx.compose.ui.platform.LocalDensity.current
    // 2- and 8-bit draw the same picture finer: each dot is split in four twice (Scale2x), which
    // rounds the steps on curves and diagonals but keeps straight edges straight.
    val times = if (pal.depth > 1) 2 else 0
    val fine = remember(rows, times) { var g = rows.map { it.padEnd(cols) }; repeat(times) { g = scale2x(g) }; g }
    val split = 1 shl times
    // Each dot is a whole number of screen pixels, so edges stay sharp (on E-ink especially).
    val px = with(density) { cell.toPx() / split }.let { kotlin.math.round(it).coerceAtLeast(1f) }
    val side = with(density) { (px * split).toDp() }
    Canvas(modifier.size(side * cols, side * rows.size)) {
        val c = px
        // A one-pixel gap between dots only in 1-bit, where the dots are big enough to show it.
        val gap = if (times == 0 && c >= 6f) 1f else 0f
        fine.forEachIndexed { r, line ->
            line.forEachIndexed { col, ch ->
                if (ch == '#') drawRect(ink, Offset(col * c, r * c), Size(c - gap, c - gap))
            }
        }
    }
}

/** Scale2x (EPX): doubles a pixel picture, filling in corners where two edges meet. */
private fun scale2x(g: List<String>): List<String> {
    val h = g.size; val w = g.firstOrNull()?.length ?: 0
    fun at(x: Int, y: Int): Char = if (y in 0 until h && x in 0 until w) g[y][x] else ' '
    val out = Array(h * 2) { CharArray(w * 2) }
    for (y in 0 until h) for (x in 0 until w) {
        val p = at(x, y); val a = at(x, y - 1); val b = at(x + 1, y); val c = at(x - 1, y); val d = at(x, y + 1)
        var e0 = p; var e1 = p; var e2 = p; var e3 = p
        if (c == a && c != d && a != b) e0 = a
        if (a == b && a != c && b != d) e1 = b
        if (d == c && d != b && c != a) e2 = c
        if (b == d && b != a && d != c) e3 = d
        out[2 * y][2 * x] = e0; out[2 * y][2 * x + 1] = e1
        out[2 * y + 1][2 * x] = e2; out[2 * y + 1][2 * x + 1] = e3
    }
    return out.map { String(it) }
}

/** 9×9 weather pictures, drawn by hand. */
object WeatherIcons {
    val SUN = listOf(
        "    #    ",
        " #     # ",
        "   ###   ",
        "  #####  ",
        "# ##### #",
        "  #####  ",
        "   ###   ",
        " #     # ",
        "    #    "
    )
    val MOON = listOf(
        "   ####  ",
        "  ##     ",
        " ##      ",
        " ##      ",
        " ##      ",
        " ##      ",
        " ##      ",
        "  ##     ",
        "   ####  "
    )
    val PARTLY = listOf(
        "  #      ",
        "#   #    ",
        " ###     ",
        " ## ###  ",
        "# ###### ",
        " ########",
        "#########",
        " ####### ",
        "         "
    )
    val CLOUD = listOf(
        "         ",
        "         ",
        "   ###   ",
        "  #####  ",
        " ####### ",
        "#########",
        "#########",
        " ####### ",
        "         "
    )
    val RAIN = listOf(
        "   ###   ",
        "  #####  ",
        " ####### ",
        "#########",
        " ####### ",
        "         ",
        " #  #  # ",
        "#  #  #  ",
        "         "
    )
    val SNOW = listOf(
        "   ###   ",
        "  #####  ",
        " ####### ",
        "#########",
        " ####### ",
        "         ",
        " # # # # ",
        "         ",
        "# # # #  "
    )
    val FOG = listOf(
        "         ",
        "#######  ",
        "         ",
        "  #######",
        "         ",
        "#######  ",
        "         ",
        "  #######",
        "         "
    )
    val THUNDER = listOf(
        "   ###   ",
        "  #####  ",
        " ####### ",
        "#########",
        " ###  ## ",
        "    #    ",
        "   ##    ",
        "    #    ",
        "   #     "
    )

    fun forSymbol(code: String): List<String> = when {
        "thunder" in code -> THUNDER
        "fog" in code -> FOG
        "snow" in code || "sleet" in code -> SNOW
        "rain" in code -> RAIN
        "night" in code && ("clearsky" in code || "fair" in code) -> MOON
        "partlycloudy" in code || "fair" in code -> PARTLY
        "clearsky" in code -> SUN
        else -> CLOUD
    }
}
