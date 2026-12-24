package com.jeiel85.sareureu.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jeiel85.sareureu.R
import com.jeiel85.sareureu.core.EMPTY
import com.jeiel85.sareureu.core.Glass
import com.jeiel85.sareureu.core.SANDS
import com.jeiel85.sareureu.core.STONE
import com.jeiel85.sareureu.core.TALL
import com.jeiel85.sareureu.core.WATER
import com.jeiel85.sareureu.core.WIDE
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    /** The glass is kept here and not by the screen, so that it can be written down the moment the toy is left, whatever the screen is doing then. */
    private lateinit var glass: Glass
    private val kept by lazy { getSharedPreferences("play", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        glass = Glass(kept.getString("glass", "").orEmpty())
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent {
            var on by remember { mutableStateOf(kept.getBoolean("sound", true)) }
            sound.on = on
            MaterialTheme(darkColorScheme(primary = CREAM, onPrimary = GROUND, surface = Color(0xFF263D68), onSurface = CREAM)) {
                Table(glass, sound, on, setSound = { on = !on; kept.edit { putBoolean("sound", on) } }, save = ::keep)
            }
        }
    }
    private fun keep() = kept.edit { putString("glass", glass.log) }
    override fun onPause() { keep(); super.onPause() }
    // The hiss and the trickle go on by themselves once begun, so they are stopped here and not left to a next frame that may never come.
    override fun onStop() { sound.away = true; super.onStop() }
    override fun onStart() { super.onStart(); sound.away = false }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

/** The tools: the six sands, stone and water are the kinds the glass knows (1..8); the broom is no kind of thing. */
private const val BROOM = 9
private val NAMES = listOf("", "산호색 모래", "호박색 모래", "노란 모래", "민트색 모래", "하늘색 모래", "하얀 모래", "돌", "물", "빗자루")
/**
 * Seconds a tick of the glass takes, seconds the glass takes to be turned over, and how many cells apart a moving finger leaves its marks:
 * not more than one, so that the marks of a line of stone touch along their sides and nothing can run through between two of them.
 */
private const val TICK = 1f / 60
private const val TURN = .7f
private const val STRIDE = 1f

/**
 * The whole toy: a glass to pour into, the tools under it (beside it in a wide window), and three things to do: turn it over, empty it, sound on or off.
 * `picked`, `asking`, `turned` and `frozen` are asked for by the previews only: the tool in hand, the question before emptying, a glass partly turned over,
 * and time standing still (a picture of a stream in the air, or of the glass in the middle of its turn).
 */
@Composable
internal fun Table(glass: Glass, sound: Sounds, soundOn: Boolean, setSound: () -> Unit, save: () -> Unit, picked: Int = 1, asking: Boolean = false, turned: Float = 0f, frozen: Boolean = false) {
    val pictures = listOf(R.drawable.jar_coral, R.drawable.jar_amber, R.drawable.jar_yellow, R.drawable.jar_mint, R.drawable.jar_sky, R.drawable.jar_white, R.drawable.pebble, R.drawable.drop, R.drawable.broom)
        .map { ImageBitmap.imageResource(it) }
    var tool by rememberSaveable { mutableIntStateOf(picked) }
    var ask by remember { mutableStateOf(asking) }
    /** How far the glass has been turned, in degrees: 0 while it stands. */
    var angle by remember { mutableFloatStateOf(turned) }
    /** What is in the glass, by kind, as last counted. */
    var held by remember { mutableStateOf(glass.tally()) }
    var touched by remember { mutableStateOf(false) }
    // The glass is not made of things Compose watches: what shows it reads this count first, and every change raises it.
    var frame by remember { mutableIntStateOf(0) }
    /** Whether anything is going on. While nothing is, no frames are asked for at all. */
    var awake by remember { mutableStateOf(true) }
    /** Where each finger is on the canvas; where it was a frame ago, in cells; and the fingers lifted before a frame had seen them (a quick tap still leaves its mark). */
    val hands = remember { HashMap<Long, Offset>() }
    val before = remember { HashMap<Long, Offset>() }
    val gone = remember { HashSet<Long>() }
    /** Where the glass is on the canvas: its left, its top, and the size of a cell. */
    val view = remember { floatArrayOf(0f, 0f, 1f) }
    val dots = remember { IntArray(WIDE * TALL) }
    val bitmap = remember { Bitmap.createBitmap(WIDE, TALL, Bitmap.Config.ARGB_8888).also { paint(glass, dots); it.setPixels(dots, 0, WIDE, 0, 0, WIDE, TALL) } }
    val image = remember { bitmap.asImageBitmap() }
    fun show() { paint(glass, dots); bitmap.setPixels(dots, 0, WIDE, 0, 0, WIDE, TALL); frame++ }
    val bare = held[EMPTY] == WIDE * TALL

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { hands.clear(); gone.clear() }

    // Time: fingers leave their marks, then the glass goes on by as many ticks as the frame took.
    LaunchedEffect(Unit) {
        if (frozen) return@LaunchedEffect
        var last = withFrameNanos { it }; var owed = 0f; var hiss = 0f; var trickle = 0f; var unsaved = false; var counted = 0
        while (true) {
            val now = withFrameNanos { it }; val dt = ((now - last) / 1e9f).coerceIn(0f, .1f); last = now
            var changed = false
            if (angle > 0f) {
                // While it is being turned nothing falls and no finger reaches in; at the end of the turn the things in it are where the turn has brought them.
                // A finger that stays down through the turn begins anew after it; one lifted during it leaves no mark.
                hands.keys.removeAll(gone); gone.clear(); before.clear(); owed = 0f
                val next = angle + dt / TURN * 180f
                if (next >= 180f) { glass.turn(); angle = 0f; changed = true } else angle = next
            } else {
                // Fingers leave their marks once for the ticks that are due, not once a frame: a screen that draws twice as often does not pour twice as much.
                owed += dt; var due = 0
                while (owed >= TICK && due < 3) { owed -= TICK; due++ }
                if (owed >= TICK) owed = 0f
                before.keys.retainAll(hands.keys)
                if (due > 0) for ((id, at) in hands) {
                    val to = Offset((at.x - view[0]) / view[2], (at.y - view[1]) / view[2]); val from = before[id]
                    if (from == null) when (tool) { STONE -> sound.stone(); BROOM -> sound.sweep() }
                    val start = from ?: to; val steps = ceil(max(abs(to.x - start.x), abs(to.y - start.y)) / STRIDE).toInt().coerceIn(1, 200)
                    for (s in 1..steps) {
                        val x = floor(start.x + (to.x - start.x) * s / steps).toInt(); val y = floor(start.y + (to.y - start.y) * s / steps).toInt()
                        val did = when (tool) { BROOM -> glass.sweep(x, y, 3); STONE -> glass.pour(x, y, STONE, 1); else -> glass.pour(x, glass.over(x, y), tool, 2) }
                        if (did > 0) changed = true
                    }
                    before[id] = to
                }
                if (due > 0) { hands.keys.removeAll(gone); gone.clear() }
                repeat(due) { if (glass.step()) changed = true }
            }
            // How loud: by how much is moving, eased so that it swells and dies away.
            val turning = angle > 0f; val ease = (dt * 10f).coerceAtMost(1f)
            hiss += ((if (turning) 0f else sqrt(glass.sandMoved / 1500f).coerceAtMost(1f)) - hiss) * ease
            trickle += ((if (turning) 0f else sqrt(glass.waterMoved / 900f).coerceAtMost(1f)) - trickle) * ease
            sound.flow(hiss, trickle)
            if (changed) { show(); unsaved = true; if (++counted % 12 == 0) held = glass.tally() }
            else if (!turning && hands.isEmpty() && glass.still) {
                // At rest: counted and written down once, and when the last of the sound has died away the toy waits for a finger without asking for frames.
                if (unsaved) { held = glass.tally(); save(); unsaved = false }
                if (hiss < .01f && trickle < .01f) {
                    hiss = 0f; trickle = 0f; sound.flow(0f, 0f); awake = false
                    snapshotFlow { awake }.first { it }
                    last = withFrameNanos { it }; owed = 0f
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(GROUND).safeDrawingPadding()) {
        val wide = maxWidth > maxHeight
        val slot: Dp = if (wide) ((maxHeight - 16.dp) / 4).coerceIn(36.dp, 64.dp) else if (maxHeight < 560.dp) 44.dp else 58.dp
        val jar: @Composable (Int, Modifier) -> Unit = { k, m -> Tool(pictures[k - 1], NAMES[k], tool == k, m) { tool = k } }
        val turn: @Composable (Modifier) -> Unit = { m -> Act(Icons.Outlined.SwapVert, "뒤집기", !bare && angle == 0f, m) { angle = .01f; sound.turn(); awake = true } }
        val empty: @Composable (Modifier) -> Unit = { m -> Act(Icons.Outlined.DeleteOutline, "비우기", !bare && angle == 0f, m) { ask = true } }
        val noise: @Composable (Modifier) -> Unit = { m -> Act(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", true, m, setSound) }
        val pane: @Composable (Modifier) -> Unit = { m ->
            Box(m.padding(6.dp), contentAlignment = Alignment.Center) {
                Canvas(
                    Modifier.fillMaxSize()
                        .semantics { contentDescription = if (bare) "빈 유리" else "유리: 모래 ${(1..SANDS).sumOf { held[it] }}, 돌 ${held[STONE]}, 물 ${held[WATER]}" }
                        .pointerInput(Unit) {
                            // If this stops being asked (the window is laid out anew, upright or on its side, under a finger), no finger is left behind as if still down.
                            try {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        for (c in event.changes) {
                                            val id = c.id.value
                                            // A finger lifted before any frame saw it stays for one frame more, so that a quick tap is not lost.
                                            if (c.pressed) hands[id] = c.position else if (id in before) hands.remove(id) else if (id in hands) gone += id
                                            c.consume()
                                        }
                                        if (hands.isNotEmpty()) { awake = true; touched = true }
                                    }
                                }
                            } finally { hands.clear(); gone.clear() }
                        },
                ) {
                    val rim = 9.dp.toPx()
                    val cell = floor(min((size.width - 2 * rim) / WIDE, (size.height - 2 * rim - rim * .5f) / TALL)).coerceAtLeast(1f)
                    val w = cell * WIDE; val h = cell * TALL; val left = floor((size.width - w) / 2); val top = floor((size.height - h - rim * .5f) / 2)
                    view[0] = left; view[1] = top; view[2] = cell
                    if (frame < 0) return@Canvas  // read, so that this is drawn again whenever the glass has changed
                    // Turned over like a picture frame in the hands: it comes a little towards the eye, which here is smaller, so that its corners stay on the screen.
                    val middle = Offset(left + w / 2, top + h / 2); val small = 1f - .47f * sin(PI.toFloat() * angle / 180f)
                    withTransform({ translate(0f, rim * .5f); rotate(angle, middle); scale(small, small, middle) }) { shadow(left, top, w, h, rim) }
                    withTransform({ rotate(angle, middle); scale(small, small, middle) }) { case(image, left, top, w, h, rim) }
                }
                if (bare && !touched) Text("병을 고르고\n유리 안을 문질러 보세요", color = CREAM.copy(alpha = .5f), fontSize = 15.sp, lineHeight = 23.sp, textAlign = TextAlign.Center)
            }
        }
        if (wide) Row(Modifier.fillMaxSize()) {
            pane(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(slot * 3 + 12.dp).fillMaxHeight().padding(end = 12.dp).selectableGroup(), verticalArrangement = Arrangement.Center) {
                for (row in 0..2) Row(Modifier.height(slot)) { for (k in row * 3 + 1..row * 3 + 3) jar(k, Modifier.weight(1f).fillMaxHeight()) }
                Row(Modifier.height(slot)) { turn(Modifier.weight(1f).fillMaxHeight()); empty(Modifier.weight(1f).fillMaxHeight()); noise(Modifier.weight(1f).fillMaxHeight()) }
            }
        } else Column(Modifier.fillMaxSize()) {
            pane(Modifier.weight(1f).fillMaxWidth())
            Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp).selectableGroup()) {
                Row(Modifier.height(slot)) { for (k in 1..SANDS) jar(k, Modifier.weight(1f).fillMaxHeight()) }
                Row(Modifier.height(slot)) {
                    for (k in STONE..BROOM) jar(k, Modifier.weight(1f).fillMaxHeight())
                    turn(Modifier.weight(1f).fillMaxHeight()); empty(Modifier.weight(1f).fillMaxHeight()); noise(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        if (ask) {
            BackHandler { ask = false }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .5f)).pointerInput(Unit) { detectTapGestures { ask = false } }, contentAlignment = Alignment.Center) {
                Surface(Modifier.padding(28.dp).widthIn(max = 320.dp).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = "유리 비우기" }, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(start = 22.dp, end = 12.dp, top = 20.dp, bottom = 8.dp)) {
                        Text("유리를 비울까요?", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = CREAM)
                        Text("안에 든 것이 모두 없어져요.", fontSize = 14.sp, color = CREAM.copy(alpha = .75f), modifier = Modifier.padding(top = 6.dp))
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                            TextButton({ ask = false }) { Text("그만두기") }
                            TextButton({ ask = false; glass.empty(); show(); held = glass.tally(); touched = false; save(); awake = true }) { Text("비우기") }
                        }
                    }
                }
            }
        }
    }
}

/** A jar, the pebble, the drop or the broom: the one in hand is larger and stands on a soft light. */
@Composable
private fun Tool(image: ImageBitmap, name: String, chosen: Boolean, modifier: Modifier, pick: () -> Unit) {
    val grow by animateFloatAsState(if (chosen) 1f else 0f, label = "chosen")
    Canvas(modifier.clip(RoundedCornerShape(14.dp)).selectable(chosen, role = Role.RadioButton, onClick = pick).semantics { contentDescription = name }) {
        val side = min(size.width, size.height)
        if (grow > 0f) drawCircle(CREAM.copy(alpha = .15f * grow), side * .48f, center)
        picture(image, center, side * (.64f + .2f * grow), alpha = .78f + .22f * grow)
    }
}

@Composable
private fun Act(icon: ImageVector, name: String, enabled: Boolean, modifier: Modifier, act: () -> Unit) =
    Box(modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled, role = Role.Button, onClick = act).semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(26.dp), tint = CREAM.copy(alpha = if (enabled) .9f else .28f))
    }
