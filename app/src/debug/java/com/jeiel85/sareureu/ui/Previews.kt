package com.jeiel85.sareureu.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.jeiel85.sareureu.core.Glass
import com.jeiel85.sareureu.core.SANDS
import com.jeiel85.sareureu.core.STONE
import com.jeiel85.sareureu.core.WATER

/** The screens as pictures, for looking at them without a device: `android preview render` draws each of these. */
@Composable
private fun Screen(glass: () -> Glass, picked: Int = 1, asking: Boolean = false, turned: Float = 0f, frozen: Boolean = false) {
    val sound = remember { object : Sounds { override fun flow(sand: Float, water: Float) {}; override fun stone() {}; override fun sweep() {}; override fun turn() {} } }
    MaterialTheme(darkColorScheme(primary = CREAM, onPrimary = GROUND, surface = Color(0xFF263D68), onSurface = CREAM)) {
        Table(remember { glass() }, sound, true, {}, {}, picked, asking, turned, frozen)
    }
}

private fun Glass.rest() { var t = 0; while (step() && t++ < 20000) Unit }
private fun Glass.line(xs: IntRange, y: Int) { for (x in xs) pour(x, y, STONE, 0) }
private fun Glass.wall(x: Int, ys: IntRange) { for (y in ys) pour(x, y, STONE, 0) }

/** Sand of every colour poured in two places, one after another, so that it lies in bands. */
private fun bands() = Glass().apply {
    repeat(900) { pour(30, 12, 1 + it / 60 % SANDS); pour(68, 12, 1 + (it / 90 + 3) % SANDS); step() }
    rest()
}
/** The bands with more being poured: a stream in the air. */
private fun pouring() = bands().apply { repeat(70) { pour(50, 14, 3); step() } }
/** A shelf, a bowl of stone with water and sand in it, and a heap beside it. */
private fun pond() = Glass().apply {
    line(8..52, 112); wall(8, 82..111); wall(52, 82..111); line(60..88, 66)
    repeat(230) { pour(20, 40, WATER); step() }
    repeat(120) { pour(38, 40, 6); pour(74, 20, 2); step() }
    repeat(160) { pour(74, 90, 4); pour(84, 100, 1); step() }
    rest()
}

@Preview(name = "empty", widthDp = 360, heightDp = 760) @Composable private fun Empty() = Screen({ Glass() })
@Preview(name = "bands", widthDp = 360, heightDp = 760) @Composable private fun Bands() = Screen(::bands, picked = 4)
@Preview(name = "pouring", widthDp = 360, heightDp = 760) @Composable private fun Pouring() = Screen(::pouring, picked = 3, frozen = true)
@Preview(name = "pond", widthDp = 360, heightDp = 760) @Composable private fun Pond() = Screen(::pond, picked = 8)
@Preview(name = "turning", widthDp = 360, heightDp = 760) @Composable private fun Turning() = Screen(::bands, picked = 9, turned = 55f, frozen = true)
@Preview(name = "asking", widthDp = 360, heightDp = 760) @Composable private fun Asking() = Screen(::pond, picked = 7, asking = true)
@Preview(name = "wide", widthDp = 800, heightDp = 380) @Composable private fun Wide() = Screen(::pond, picked = 2)
@Preview(name = "small", widthDp = 320, heightDp = 480) @Composable private fun Small() = Screen(::bands, picked = 6)
