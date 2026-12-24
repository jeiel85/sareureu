package com.jeiel85.sareureu.core

import java.util.Base64

/*
 * A flat glass case, seen from the front, WIDE cells across and TALL cells high. Row 0 is the top.
 * A cell is empty or holds one thing: a grain of sand of one of six colours, a bit of stone, or a bit of water.
 * Time moves in ticks. In a tick every grain that can goes one cell: sand falls, and slides down a slope; water falls, slides, and runs along a level towards the nearest place
 * where it can fall, so that it comes to lie flat; sand sinks through water; stone stays where it was put. The case can be turned upside down, and then everything falls again.
 * There is nothing to win: it is a thing to play with.
 */
const val WIDE = 96
const val TALL = 144
const val EMPTY = 0
/** The colours of sand are the kinds 1..SANDS. */
const val SANDS = 6
const val STONE = 7
const val WATER = 8
/** How many cells water runs along a level in one tick. */
const val RUN = 8

/** What a cell's byte holds: its kind in the low four bits, and one of four shades in the next two (so that sand looks like grains). */
fun kind(cell: Byte) = cell.toInt() and 15
fun shade(cell: Byte) = (cell.toInt() shr 4) and 3

class Glass(saved: String = "") {
    /** Row after row from the top. */
    val cells = ByteArray(WIDE * TALL)
    /** Whether the last tick moved nothing: the glass is at rest until something is put in, taken out or turned. */
    var still = true; private set
    /** How many grains of sand and how many bits of water the last tick moved: how loud the glass is. */
    var sandMoved = 0; private set
    var waterMoved = 0; private set
    private var ticks = 0
    private var dice = 0x2545F4914F6CDD1DL
    private val moved = BooleanArray(WIDE * TALL)

    init {
        // "1;" and then the cells as runs (how many, what), in Base64. Taken only if it is a whole glass of things that can be in one.
        val parts = saved.split(";")
        if (parts.size == 2 && parts[0] == "1") {
            val runs = try { Base64.getDecoder().decode(parts[1]) } catch (e: IllegalArgumentException) { ByteArray(0) }
            val read = ByteArray(WIDE * TALL); var at = 0; var good = runs.isNotEmpty() && runs.size % 2 == 0
            var i = 0
            while (good && i < runs.size) {
                val many = runs[i].toInt() and 255; val what = runs[i + 1]
                if (many == 0 || at + many > read.size || kind(what) > WATER || (what.toInt() and 0xC0) != 0 || (kind(what) == EMPTY && what.toInt() != 0)) good = false
                else { read.fill(what, at, at + many); at += many }
                i += 2
            }
            if (good && at == read.size) { read.copyInto(cells); still = bare }
        }
    }

    fun at(x: Int, y: Int) = kind(cells[y * WIDE + x])
    /** How many cells hold a kind of thing. */
    fun count(kind: Int) = cells.count { kind(it) == kind }
    /** How many cells hold each kind of thing, by kind. */
    fun tally() = IntArray(WATER + 1).also { for (c in cells) it[kind(c)]++ }
    /**
     * Where something poured over a cell comes in: the cell itself if it is empty, otherwise the nearest empty cell straight above the sand and water that lie there,
     * so that a finger on a heap pours onto the heap. Stone is not poured through: under or in it, and outside the glass, the row asked about is given back.
     */
    fun over(x: Int, y: Int): Int {
        if (x !in 0 until WIDE || y !in 0 until TALL) return y
        var up = y
        while (up >= 0 && cells[up * WIDE + x].toInt() != 0) { if (kind(cells[up * WIDE + x]) == STONE) return y; up-- }
        return if (up < 0) y else up
    }
    /** Whether nothing at all is in the glass. */
    val bare get() = cells.all { it.toInt() == 0 }

    private fun roll(): Int { dice = dice * 6364136223846793005L + 1442695040888963407L; return (dice ushr 33).toInt() }

    /**
     * Puts a kind of thing in around a cell, only where the glass is empty. Sand and water come as a loose sprinkle, so that held in one place they pour;
     * stone comes solid. Gives how many cells were filled.
     */
    fun pour(x: Int, y: Int, kind: Int, reach: Int = 2): Int {
        require(kind in 1..WATER)
        var put = 0
        for (dy in -reach..reach) for (dx in -reach..reach) {
            val cx = x + dx; val cy = y + dy
            if (cx !in 0 until WIDE || cy !in 0 until TALL || dx * dx + dy * dy > reach * reach) continue
            val i = cy * WIDE + cx; val r = roll()
            if (cells[i].toInt() != 0 || (kind != STONE && r % 3 != 0)) continue
            cells[i] = (kind or (((r ushr 8) and 3) shl 4)).toByte(); put++
        }
        if (put > 0) still = false
        return put
    }

    /** Takes out whatever is around a cell. Gives how many cells were emptied. */
    fun sweep(x: Int, y: Int, reach: Int = 3): Int {
        var gone = 0
        for (dy in -reach..reach) for (dx in -reach..reach) {
            val cx = x + dx; val cy = y + dy
            if (cx !in 0 until WIDE || cy !in 0 until TALL || dx * dx + dy * dy > reach * reach) continue
            val i = cy * WIDE + cx; if (cells[i].toInt() != 0) { cells[i] = 0; gone++ }
        }
        if (gone > 0) still = false
        return gone
    }

    /** The glass is turned upside down, as a picture frame is turned in the hands: what was at the bottom right is at the top left. */
    fun turn() { cells.reverse(); still = false }
    fun empty() { cells.fill(0); still = true; sandMoved = 0; waterMoved = 0 }

    /** One tick. Gives whether anything moved. */
    fun step(): Boolean {
        moved.fill(false); ticks++
        var any = false; var sand = 0; var water = 0
        // From the bottom row up, so that a grain falls one cell a tick and makes room for the one above it; along a row from the left and from the right by turns, so that nothing drifts to one side.
        for (y in TALL - 1 downTo 0) {
            val fromLeft = (ticks + y) % 2 == 0
            for (n in 0 until WIDE) {
                val x = if (fromLeft) n else WIDE - 1 - n; val i = y * WIDE + x
                if (moved[i]) continue
                val what = kind(cells[i])
                if (what == EMPTY || what == STONE) continue
                val first = if (roll() and 1 == 0) -1 else 1
                if (what == WATER) {
                    // Water falls and runs down a slope. On a level it runs towards the nearest place along its row where it could fall, and into it if that is near enough
                    // for one tick; with none in sight it lies still. (Running only a cell a tick, water under a stream heaped up like syrup and ran over the rim of a basin
                    // that was far from full.)
                    if (y + 1 < TALL && go(i, x, y + 1, false)) { water++; continue }
                    if (y + 1 < TALL && (go(i, x + first, y + 1, false) || go(i, x - first, y + 1, false))) { water++; continue }
                    val one = drop(x, y, first); val other = drop(x, y, -first)
                    val side = if (one == 0 && other == 0) 0 else if (other == 0 || (one != 0 && one <= other)) first else -first
                    val far = if (side == first) one else other
                    if (side != 0 && (if (far <= RUN) go(i, x + side * far, y + 1, false) else go(i, x + side * RUN, y, false))) water++
                } else {
                    // Sand falls, through water too, and slides down a slope.
                    if (y + 1 < TALL && (go(i, x, y + 1, true) || go(i, x + first, y + 1, true) || go(i, x - first, y + 1, true))) sand++
                }
            }
        }
        any = sand + water > 0; sandMoved = sand; waterMoved = water
        still = !any
        return any
    }

    /** How many cells to one side along a row the nearest empty cell with nothing under it is, with only empty cells on the way; 0 if there is none (or the row is the bottom one). */
    private fun drop(x: Int, y: Int, side: Int): Int {
        if (y + 1 >= TALL) return 0
        var cx = x + side; var far = 1
        while (cx in 0 until WIDE && cells[y * WIDE + cx].toInt() == 0) {
            if (cells[(y + 1) * WIDE + cx].toInt() == 0) return far
            cx += side; far++
        }
        return 0
    }

    /** Moves what is at `from` to a cell if that cell is empty, or (for sand) holds water, which then takes the sand's place. */
    private fun go(from: Int, x: Int, y: Int, sinks: Boolean): Boolean {
        if (x !in 0 until WIDE) return false
        val to = y * WIDE + x; val there = kind(cells[to])
        if (there != EMPTY && !(sinks && there == WATER && !moved[to])) return false
        val t = cells[to]; cells[to] = cells[from]; cells[from] = t
        moved[to] = true; if (there == WATER) moved[from] = true
        return true
    }

    /** The glass as it stands, to be written down. */
    val log: String get() {
        val runs = ArrayList<Byte>(); var i = 0
        while (i < cells.size) {
            var many = 1; while (i + many < cells.size && cells[i + many] == cells[i] && many < 255) many++
            runs += many.toByte(); runs += cells[i]; i += many
        }
        return "1;" + Base64.getEncoder().encodeToString(runs.toByteArray())
    }
}
