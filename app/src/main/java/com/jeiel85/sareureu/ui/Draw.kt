package com.jeiel85.sareureu.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.jeiel85.sareureu.core.EMPTY
import com.jeiel85.sareureu.core.Glass
import com.jeiel85.sareureu.core.SANDS
import com.jeiel85.sareureu.core.STONE
import com.jeiel85.sareureu.core.WATER
import com.jeiel85.sareureu.core.WIDE
import com.jeiel85.sareureu.core.kind
import com.jeiel85.sareureu.core.shade
import kotlin.math.roundToInt

/** The table the glass stands on, the letters, the wood of the frame and the dark behind the glass. */
val GROUND = Color(0xFF1F3358)
val CREAM = Color(0xFFF3EAD8)
private val WOOD = Color(0xFFC98F55)
private val WOOD_LIGHT = Color(0xFFE2B47C)
private val WOOD_DARK = Color(0xFF8A5A30)
private val BEHIND = listOf(Color(0xFF182A4C), Color(0xFF101C36))

/** The six sands, in the order of their jars. */
val SAND = listOf(0xFFE8615A, 0xFFF2A65A, 0xFFF4D35E, 0xFF6CC5B0, 0xFF6FA8DC, 0xFFF3EAD8).map { it.toInt() }
private const val ROCK = 0xFF8F8B88.toInt()
/** How light each of a grain's four shades is: grains of one sand differ a little, so that a heap looks like grains and not like paint. */
private val LIGHT = floatArrayOf(.84f, .93f, 1f, 1.08f)
private fun lit(colour: Int, by: Float, alpha: Int = 255): Int {
    fun part(shift: Int) = (((colour shr shift) and 255) * by).roundToInt().coerceIn(0, 255)
    return (alpha shl 24) or (part(16) shl 16) or (part(8) shl 8) or part(0)
}
/** The colour of every kind of thing in each of its shades (kind * 4 + shade). Water lets a little of what is behind it through. */
private val COLOURS = IntArray((WATER + 1) * 4) { i ->
    val kind = i / 4; val shade = i % 4
    when (kind) { EMPTY -> 0; in 1..SANDS -> lit(SAND[kind - 1], LIGHT[shade]); STONE -> lit(ROCK, .8f + .09f * shade); else -> lit(0xFF4E9BDC.toInt(), .94f + .04f * shade, 0xD8) }
}
private val SURFACE = lit(0xFF9CCBF0.toInt(), 1f, 0xE8)

/** The glass as a picture of WIDE x TALL dots, one a cell: nothing where it is empty, and the top of water a lighter line. */
fun paint(glass: Glass, into: IntArray) {
    val cells = glass.cells
    for (i in cells.indices) {
        val c = cells[i]; val k = kind(c)
        into[i] = if (k == WATER && i >= WIDE && cells[i - WIDE].toInt() == 0) SURFACE else COLOURS[k * 4 + shade(c)]
    }
}

/** The frame, the dark behind the glass, what is in the glass, and the light on the glass. `rim` is how wide the wood is. */
fun DrawScope.case(image: ImageBitmap, left: Float, top: Float, w: Float, h: Float, rim: Float) {
    val round = CornerRadius(rim * .8f)
    drawRoundRect(WOOD, Offset(left - rim, top - rim), Size(w + 2 * rim, h + 2 * rim), round)
    drawRoundRect(WOOD_LIGHT, Offset(left - rim * .72f, top - rim * .72f), Size(w + rim * 1.44f, h + rim * 1.44f), CornerRadius(rim * .6f), Stroke(rim * .12f))
    drawRect(WOOD_DARK, Offset(left - rim * .16f, top - rim * .16f), Size(w + rim * .32f, h + rim * .32f))
    drawRect(Brush.verticalGradient(BEHIND, top, top + h), Offset(left, top), Size(w, h))
    drawImage(image, dstOffset = IntOffset(left.roundToInt(), top.roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()), filterQuality = FilterQuality.None)
    // Light on the glass: one streak in a top corner and the same in the corner across, so that the glass looks the same standing on its head.
    clipRect(left, top, left + w, top + h) {
        val shine = Color.White.copy(alpha = .05f)
        drawLine(shine, Offset(left + w * .08f, top + h * .26f), Offset(left + w * .4f, top + h * .03f), w * .07f, StrokeCap.Round)
        drawLine(shine, Offset(left + w * .92f, top + h * .74f), Offset(left + w * .6f, top + h * .97f), w * .07f, StrokeCap.Round)
    }
}
/** The shadow the frame throws on the table, a little below it. */
fun DrawScope.shadow(left: Float, top: Float, w: Float, h: Float, rim: Float) =
    drawRoundRect(Color.Black.copy(alpha = .22f), Offset(left - rim, top - rim), Size(w + 2 * rim, h + 2 * rim), CornerRadius(rim * .8f))

/** A picture drawn as large as fits in a square of `side` around a point. */
fun DrawScope.picture(image: ImageBitmap, middle: Offset, side: Float, alpha: Float = 1f) {
    val scale = side / maxOf(image.width, image.height); val w = image.width * scale; val h = image.height * scale
    drawImage(image, dstOffset = IntOffset((middle.x - w / 2).roundToInt(), (middle.y - h / 2).roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()), alpha = alpha)
}
