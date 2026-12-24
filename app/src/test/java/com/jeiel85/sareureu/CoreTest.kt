package com.jeiel85.sareureu

import com.jeiel85.sareureu.core.EMPTY
import com.jeiel85.sareureu.core.Glass
import com.jeiel85.sareureu.core.SANDS
import com.jeiel85.sareureu.core.STONE
import com.jeiel85.sareureu.core.TALL
import com.jeiel85.sareureu.core.WATER
import com.jeiel85.sareureu.core.WIDE
import com.jeiel85.sareureu.core.kind
import com.jeiel85.sareureu.core.shade
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    /** Ticks until the glass is at rest; fails if it never comes to rest. */
    private fun settle(g: Glass, limit: Int = 6000): Int { var t = 0; while (g.step()) { t++; assertTrue("comes to rest", t < limit) }; return t }
    private fun counts(g: Glass) = (0..WATER).map { g.count(it) }
    private fun tally(g: Glass) = counts(g)
    /** One cell put exactly, with a reach of nothing: stone always lands, sand and water are sprinkled, so they are asked for until they do. */
    private fun put(g: Glass, x: Int, y: Int, kind: Int) { while (g.at(x, y) == EMPTY) g.pour(x, y, kind, 0) }
    private fun top(g: Glass, x: Int) = (0 until TALL).firstOrNull { g.at(x, it) != EMPTY } ?: TALL

    @Test fun `a grain falls a cell a tick and rests on the bottom`() {
        val g = Glass(); assertTrue(g.bare); assertTrue(g.still); assertFalse(g.step())
        put(g, 40, 10, 3); assertFalse(g.still); assertEquals(3, g.at(40, 10))
        repeat(5) { assertTrue(g.step()) }; assertEquals(3, g.at(40, 15)); assertEquals(EMPTY, g.at(40, 10)); assertEquals(1, g.count(3))
        assertEquals(TALL - 1 - 15, settle(g)); assertEquals(3, g.at(40, TALL - 1)); assertTrue(g.still)
        assertEquals(0, g.sandMoved); assertEquals(1, g.tally()[3]); assertEquals(WIDE * TALL - 1, g.tally()[EMPTY])
        // A second one lands on it, or beside it: never in it.
        put(g, 40, 100, 5); settle(g); assertEquals(1, g.count(5)); assertEquals(1, g.count(3)); assertEquals(3, g.at(40, TALL - 1))
        assertTrue(g.at(40, TALL - 2) == 5 || g.at(39, TALL - 1) == 5 || g.at(41, TALL - 1) == 5)
    }

    @Test fun `sand poured in one place makes a heap that lies still`() {
        val g = Glass(); var poured = 0
        repeat(400) { poured += g.pour(48, 20, 1 + it / 80 % SANDS); g.step() }
        assertTrue(poured > 1200); settle(g)
        assertEquals(poured, (1..SANDS).sumOf { g.count(it) }); assertEquals(0, g.count(WATER)); assertEquals(0, g.count(STONE))
        // At rest every grain has something under it and under it to either side, so no side of the heap is steeper than one in one.
        for (y in 0 until TALL - 1) for (x in 0 until WIDE) if (g.at(x, y) != EMPTY) {
            assertTrue(g.at(x, y + 1) != EMPTY); if (x > 0) assertTrue(g.at(x - 1, y + 1) != EMPTY); if (x < WIDE - 1) assertTrue(g.at(x + 1, y + 1) != EMPTY)
        }
        // It is a heap under where it was poured: highest there, and about as far to the left as to the right.
        val tops = (0 until WIDE).map { top(g, it) }; val peak = tops.indexOf(tops.min()); assertTrue("peak at $peak", peak in 44..52)
        val left = tops.indexOfFirst { it < TALL }; val right = tops.indexOfLast { it < TALL }; assertTrue("from $left to $right", kotlin.math.abs((48 - left) - (right - 48)) <= 6)
        // The colours lie in layers as they came: the first poured is at the bottom of the middle.
        assertEquals(1, g.at(48, TALL - 1)); assertTrue(g.at(48, tops[48]) in 3..5)
        // A finger on the heap pours onto it: what is poured over a cell in the heap comes in just above the heap, and in the air where the finger is.
        assertEquals(tops[48] - 1, g.over(48, TALL - 1)); assertEquals(tops[48] - 1, g.over(48, tops[48])); assertEquals(30, g.over(48, 30)); assertEquals(tops[40] - 1, g.over(40, TALL - 3))
        assertEquals(-3, g.over(48, -3)); assertEquals(50, g.over(-1, 50)); assertEquals(TALL + 2, g.over(5, TALL + 2))
        assertEquals(tally(g), g.tally().toList()); assertEquals(poured, g.tally().drop(1).sum())
        // Grains keep their shade, and there is more than one shade.
        assertTrue((0 until WIDE * TALL).map { shade(g.cells[it]) }.toSet().size > 2)
    }

    @Test fun `stone stays where it is put and holds what falls on it`() {
        val g = Glass()
        for (x in 30..50) put(g, x, 60, STONE)
        assertEquals(21, g.count(STONE)); assertFalse(g.step()); assertTrue(g.still)   // stone alone does not move
        repeat(200) { g.pour(40, 30, 2); g.step() }; settle(g)
        for (x in 30..50) assertEquals(STONE, g.at(x, 60))
        assertTrue(g.at(40, 59) == 2); assertTrue("sand lies on the shelf", (30..50).count { g.at(it, 59) == 2 } >= 15)
        // Stone is not poured through: asked about the shelf itself, the answer is the shelf; asked about the sand on it, the answer is just above that sand.
        assertEquals(60, g.over(40, 60)); assertEquals(g.over(40, 59), (0..59).last { g.at(40, it) == EMPTY })
        // What does not fit on the shelf runs off its ends to the bottom.
        assertTrue((0 until WIDE).any { g.at(it, TALL - 1) == 2 }); assertEquals(EMPTY, g.at(40, 61))
        // Pouring fills only empty cells, and stone comes solid.
        assertEquals(0, g.pour(40, 60, 4, 0)); assertEquals(STONE, g.at(40, 60)); assertEquals(13, Glass().pour(10, 10, STONE, 2)); assertEquals(1, Glass().pour(0, 0, STONE, 0))
        // Near the edge the part outside is left out, and far outside nothing happens.
        assertEquals(6, Glass().pour(0, 0, STONE, 2)); assertEquals(0, Glass().pour(-9, 500, STONE, 2)); assertEquals(0, Glass().sweep(-9, 500))
    }

    @Test fun `water finds its level, and sand sinks through it`() {
        val g = Glass()
        // A basin: a floor with a wall at each end.
        for (x in 20..70) put(g, x, 100, STONE); for (y in 60..99) { put(g, 20, y, STONE); put(g, 70, y, STONE) }
        // The basin holds 49 x 40 cells: what is poured in, water and then sand, is well under that, so that nothing runs over its walls.
        var water = 0; repeat(330) { water += g.pour(30, 40, WATER); g.step() }; assertTrue(g.waterMoved > 0); assertEquals(0, g.sandMoved)
        // Beside the stream (which falls on columns 28 to 32) the water stands only a little higher than at the far wall: it runs level about as fast as it comes.
        assertTrue("beside the stream the top is at ${top(g, 25)}, at the far wall at ${top(g, 69)}", top(g, 69) - top(g, 25) in 0..6)
        settle(g, 20000)
        assertEquals(water, g.count(WATER)); assertTrue("water $water", water in 800..1300)
        // All of it is in the basin, and its top is level to within a cell from wall to wall.
        for (y in 0 until TALL) for (x in 0 until WIDE) if (g.at(x, y) == WATER) assertTrue("water at $x,$y", x in 21..69 && y in 60..99)
        val tops = (21..69).map { top(g, it) }; assertTrue("tops $tops", tops.max() - tops.min() <= 1)
        // Sand dropped in goes to the bottom, and the water it pushed aside lies on top of it.
        var sand = 0; repeat(100) { sand += g.pour(45, 40, 3); g.step() }; settle(g, 20000)
        assertEquals(sand, g.count(3)); assertEquals(water, g.count(WATER)); assertEquals(3, g.at(45, 99)); assertTrue("sand $sand", sand in 300..600)
        for (y in 0 until TALL) for (x in 0 until WIDE) if (g.at(x, y) == WATER || g.at(x, y) == 3) assertTrue("spilled at $x,$y", x in 21..69 && y in 60..99)
        val after = (21..69).map { top(g, it) }; assertTrue("tops with sand under the water $after", after.max() - after.min() <= 1)
        for (x in 21..69) { val column = (60..99).map { g.at(x, it) }; assertTrue("column $x: $column", column.dropWhile { it == EMPTY }.dropWhile { it == WATER }.all { it == 3 }) }
        // A single drop on a flat floor lies still.
        val flat = Glass(); put(flat, 50, TALL - 1, WATER); assertFalse(flat.step())
    }

    @Test fun `turned upside down, everything falls again`() {
        val g = Glass()
        for (x in 10..30) put(g, x, 90, STONE)
        repeat(150) { g.pour(60, 10, 1); g.pour(20, 10, 4); g.step() }; settle(g)
        val before = counts(g); assertTrue(g.at(60, TALL - 1) == 1 && g.at(20, 89) == 4 && g.at(60, 0) == EMPTY)
        assertEquals(0, g.sandMoved + g.waterMoved)
        g.turn(); assertFalse(g.still)
        // What was at the bottom right is at the top left; stone keeps its place in the frame.
        assertEquals(1, g.at(WIDE - 1 - 60, 0)); for (x in 10..30) assertEquals(STONE, g.at(WIDE - 1 - x, TALL - 1 - 90))
        // While it falls the glass tells how much is moving: a lot at first, nothing once at rest.
        var most = 0; repeat(30) { g.step(); most = maxOf(most, g.sandMoved) }; assertTrue("moving at most $most", most > 200); assertEquals(0, g.waterMoved)
        settle(g); assertEquals(before, counts(g)); assertEquals(0, g.sandMoved)
        assertEquals(1, g.at(WIDE - 1 - 60, TALL - 1)); assertEquals(EMPTY, g.at(WIDE - 1 - 60, 0)); for (x in 10..30) assertEquals(STONE, g.at(WIDE - 1 - x, TALL - 1 - 90))
        // Turned twice and left to settle, the same things are in it.
        g.turn(); settle(g); assertEquals(before, counts(g))
    }

    @Test fun `sweeping takes things out, and emptying takes all`() {
        val g = Glass(); for (x in 40..56) put(g, x, 80, STONE); repeat(300) { g.pour(48, 20, 6); g.step() }; settle(g)
        val sand = g.count(6); val gone = g.sweep(48, 79, 3); assertTrue(gone > 10); assertTrue(g.count(STONE) < 17); assertFalse(g.still)
        assertEquals(EMPTY, g.at(48, 79)); assertEquals(EMPTY, g.at(48, 80)); settle(g)
        assertTrue(g.count(6) < sand); assertTrue(g.count(6) > sand - 40)
        // Sand that lay over the gap has run down through it.
        assertTrue((44..52).any { g.at(it, TALL - 1) == 6 })
        g.empty(); assertTrue(g.bare); assertTrue(g.still); assertEquals(WIDE * TALL, g.count(EMPTY))
    }

    @Test fun `the same hands make the same glass, and what is written down brings it back`() {
        fun play(g: Glass) { for (x in 30..60) put(g, x, 70, STONE); repeat(250) { g.pour(40, 5, 1 + it % SANDS); g.pour(55, 8, WATER); g.step() } }
        val a = Glass(); val b = Glass(); play(a); play(b); assertArrayEquals(a.cells, b.cells)
        val back = Glass(a.log); assertArrayEquals(a.cells, back.cells); assertFalse(back.still); assertEquals(a.log, back.log)
        // Read back, it goes on as any glass does and comes to rest with the same things in it.
        val before = counts(back); settle(back, 20000); assertEquals(before, counts(back))
        // An empty glass is a few letters, and a full one of one thing not many more.
        val bare = Glass().log; assertTrue(bare.length < 200); assertTrue(Glass(bare).bare); assertTrue(Glass(bare).still)
        // Nonsense, half a glass, a glass too large, and things that cannot be in one are an empty glass.
        val one = java.util.Base64.getEncoder(); fun runs(vararg b: Int) = "1;" + one.encodeToString(ByteArray(b.size) { b[it].toByte() })
        val whole = IntArray(WIDE * TALL / 128 * 2) { if (it % 2 == 0) 128 else 2 }
        assertEquals(WIDE * TALL, Glass(runs(*whole)).count(2))
        for (bad in listOf("", "x", "2;" + bare.drop(2), "1;***", "1;", runs(5, 1), runs(*whole, 1, 1), runs(*whole.copyOf(whole.size - 2), 128, 9), runs(*whole.copyOf(whole.size - 2), 128, 0x42), runs(*whole.copyOf(whole.size - 2), 128, 0x10), runs(*whole.copyOf(whole.size - 2), 0, 1, 128, 1)))
            assertTrue(bad.take(20), Glass(bad).bare)
    }
}
