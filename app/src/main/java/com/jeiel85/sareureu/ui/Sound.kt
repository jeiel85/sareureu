package com.jeiel85.sareureu.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** What the toy asks to hear. The screen knows only this, so that it can be drawn where nothing can sound (the previews). */
interface Sounds {
    /** How much sand and how much water is moving, each from 0 (none, and silent) to 1: a hiss and a trickle that go on for as long as something moves. */
    fun flow(sand: Float, water: Float)
    /** A bit of stone is set down. */
    fun stone()
    fun sweep()
    /** The glass is turned over. */
    fun turn()
}

/** Sand, water, a pebble, a broom and the turn of the glass, made here instead of shipped as files. */
class Sound(context: Context) : Sounds {
    var on = true
        set(value) { field = value; if (!value) flow(0f, 0f) }
    /** The toy is out of sight: nothing sounds, whatever is asked for, until it is back. */
    var away = false
        set(value) { field = value; if (value) flow(0f, 0f) }
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val dir = context.cacheDir
    @Volatile private var hiss: Int? = null
    @Volatile private var trickle: Int? = null
    @Volatile private var tok: Int? = null
    @Volatile private var brush: Int? = null
    @Volatile private var whoosh: Int? = null
    /** The hiss and the trickle while they play, to make them louder, softer and to stop them by. */
    private var hissing = 0
    private var trickling = 0

    init {
        // Making the waves takes seconds on a slow phone, so the toy starts without waiting for them.
        thread(name = "sound", priority = Thread.MIN_PRIORITY) {
            // Sand: many faint high tones, each a whole number of turns in a second, so that played round and round its end meets its beginning without a click;
            // it flutters a little, a whole number of times too.
            hiss = Random(7).let { random ->
                val tones = List(150) { Pair(random.nextInt(2400, 9000).toDouble(), random.nextDouble(0.0, 2 * PI)) }
                load("hiss-v1", 1.0, whole = true) { t -> tones.sumOf { (pitch, shift) -> sin(2 * PI * pitch * t + shift) } * (1 + .22 * sin(2 * PI * 3 * t) + .12 * sin(2 * PI * 7 * t + 1)) * .011 }
            }
            // Water: small drops one after another, each a short note that rises as it dies. A drop near the end of the two seconds rings on into their beginning.
            trickle = Random(11).let { random ->
                val drops = List(46) { Triple(random.nextDouble(0.0, 2.0), random.nextDouble(520.0, 1700.0), random.nextDouble(.4, 1.0)) }
                load("trickle-v1", 2.0, whole = true) { t ->
                    drops.sumOf { (at, pitch, loud) -> val d = (t - at).mod(2.0); if (d > .25) 0.0 else loud * sin(2 * PI * pitch * (1 + 1.6 * d) * d) * exp(-d / .028) * (d / .002).coerceAtMost(1.0) } * .2
                }
            }
            tok = load("tok-v1", .2) { t -> (sin(2 * PI * 430 * t) * exp(-45 * t) + .5 * sin(2 * PI * 1150 * t) * exp(-70 * t)) * (t / .001).coerceAtMost(1.0) * .6 }
            brush = Random(3).let { random ->
                val tones = List(90) { Pair(random.nextDouble(1500.0, 6500.0), random.nextDouble(0.0, 2 * PI)) }
                load("brush-v1", .28) { t -> tones.sumOf { (pitch, shift) -> sin(2 * PI * pitch * t + shift) } * sin(PI * t / .28).let { it * it } * .016 }
            }
            whoosh = Random(5).let { random ->
                val tones = List(70) { Pair(random.nextDouble(110.0, 520.0), random.nextDouble(0.0, 2 * PI)) }
                load("whoosh-v1", .6) { t -> tones.sumOf { (pitch, shift) -> sin(2 * PI * pitch * t + shift) * 200 / pitch } * sin(PI * t / .6).let { it * it } * .03 }
            }
        }
    }

    override fun flow(sand: Float, water: Float) { hissing = level(hiss, hissing, sand * .32f); trickling = level(trickle, trickling, water * .3f) }
    override fun stone() = play(tok, .5f)
    override fun sweep() = play(brush, .4f)
    override fun turn() = play(whoosh, .5f)
    fun release() = pool.release()

    /** A sound that goes round and round is begun, made as loud as asked, or stopped; gives what is playing now (0: nothing). */
    private fun level(id: Int?, playing: Int, volume: Float): Int {
        if (!on || away || id == null || volume < .004f) { if (playing != 0) pool.stop(playing); return 0 }
        // Above the short sounds, so that a run of those never takes the place of this one, which would then be silent while still counted as playing.
        if (playing == 0) return pool.play(id, volume, volume, 2, -1, 1f)
        pool.setVolume(playing, volume, volume); return playing
    }
    private fun play(id: Int?, volume: Float) { if (on && !away && id != null) pool.play(id, volume, volume, 1, 0, 1f) }

    /** `whole`: the wave is kept to its very end, for a sound that is played round and round; otherwise the last tenth of a second is faded out. */
    private fun load(name: String, seconds: Double, whole: Boolean = false, wave: (Double) -> Double): Int? = try {
        val file = File(dir, "$name.wav"); val n = (RATE * seconds).toInt()
        // Written once and kept; a half-written file from a killed app never gets the final name.
        if (!file.exists()) {
            val part = File.createTempFile(name, ".part", dir)
            DataOutputStream(part.outputStream().buffered()).use { o ->
                fun le(v: Int, bytes: Int) = repeat(bytes) { o.write(v shr (8 * it)) }
                o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
                for (i in 0 until n) le((wave(i / RATE.toDouble()).coerceIn(-1.0, 1.0) * (if (whole) 1.0 else ((n - i) / 2000.0).coerceAtMost(1.0)) * 32000).toInt(), 2)
            }
            if (!part.renameTo(file)) throw IOException("cannot rename $part")
        }
        pool.load(file.path, 1)
    } catch (e: IOException) { Log.w("Sareureu", "no sound: $name could not be written", e); null }

    private companion object { const val RATE = 22050 }
}
