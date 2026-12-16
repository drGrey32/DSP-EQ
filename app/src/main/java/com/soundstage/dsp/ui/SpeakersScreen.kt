package com.soundstage.dsp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.soundstage.dsp.ipc.Syu
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.hz
import com.soundstage.dsp.state.ms
import com.soundstage.dsp.state.num
import com.soundstage.dsp.state.signed
import kotlin.math.pow

/** Speaker places in the 600 × 300 top view (front to the left, driver low). Same data as the design. */
private data class Spk(val name: String, val side: Char, val x: Float, val y: Float, val size: Float, val pos: String, val tone: String)
private val SPK = listOf(
    Spk("Front left door", 'L', 262f, 243f, 16f, "front", "mid"), Spk("Front right door", 'R', 262f, 57f, 16f, "front", "mid"),
    Spk("Front left dash", 'L', 238f, 230f, 12f, "front", "treb"), Spk("Front right dash", 'R', 238f, 70f, 12f, "front", "treb"),
    Spk("Rear left door", 'L', 354f, 243f, 16f, "rear", "mid"), Spk("Rear right door", 'R', 354f, 57f, 16f, "rear", "mid"),
    Spk("Subwoofer", 'S', 461f, 150f, 24f, "sub", "bass"))

/** The VA WRX body and cabin (DESIGN.md: 1 unit = 8.84 mm). */
private val BODY = PathParser().parsePathString("M74 64C52 74 42 106 42 150C42 194 52 226 74 236C112 249 170 252 240 252L478 252C528 252 552 246 558 228C563 204 563 96 558 72C552 54 528 48 478 48L240 48C170 48 112 51 74 64Z").toPath()
private val CABIN = PathParser().parsePathString("M206 68 L436 66 C442 66 444 70 444 76 L444 224 C444 230 442 234 436 234 L206 232Z").toPath()
private val WIND = PathParser().parsePathString("M262 58 L198 68 C186 106 186 194 198 232 L262 242Z").toPath()
private val REARGLASS = PathParser().parsePathString("M410 60 L470 74 C478 110 478 190 470 226 L410 240Z").toPath()
/** The 3 fixed widths of the car diagram (ICON-23): 1 unit of the 600-unit drawing is 0.8, 1.0 or 1.2 dp. */
private val CAR_SIZES = listOf(480.dp, 600.dp, 720.dp)
private val SCOOP = PathParser().parsePathString("M150 118 L184 114 L184 186 L150 182Z").toPath()

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.SpeakersScreen(c: Controller, s: UiState) {
    val p = LocalPal.current
    val tab = if (s.amp == "hk" && s.spkTab == 3) 0 else s.spkTab
    // the drawing keeps at least its smallest fixed size: the settings pane gives up width first, so the car never
    // vanishes and the caption never breaks one letter a line at a large font size (review 2026-12-12)
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
    val paneW = (W.wide * fsk()).coerceAtMost(maxWidth - CAR_SIZES.first() - S.section * 2 - 1.dp).coerceAtLeast(W.narrow)
    Row(Modifier.fillMaxSize()) {
        val drawScroll = LocalMemory.current.speakerDrawScroll
        Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = S.related)) {
            // the car is drawn at one of 3 fixed sizes, the largest that fits the well, with a fixed 1.75 dp stroke (ICON-23);
            // at a very large font size the well keeps the smallest size and the column scrolls to the key
            val big = large()
            Column(Modifier.weight(1f).then(if (big) Modifier.verticalScroll(drawScroll) else Modifier)) {
            BoxWithConstraints((if (big) Modifier.height(CAR_SIZES.first() / 2 + S.group) else Modifier.weight(1f)).fillMaxWidth().well(), contentAlignment = Alignment.Center) {
                val w = CAR_SIZES.lastOrNull { it <= maxWidth && it / 2 <= maxHeight } ?: CAR_SIZES.first()
                Canvas(Modifier.width(w).aspectRatio(2f).semantics { contentDescription = "Car with its speakers, the sound image and the delays" }) { car(s, p) }
            }
            // where the header has no room, a message takes the place of this key while it shows; nothing moves (LAYOUT-14,
            // owner 2026-12-13)
            MessageOver(c, s) { Column {
                // the sizes and rings come from a model (1.5 dB a step), not a measurement (DATA-08)
                Txt("Drawing, not a measurement", T.cap, p.muted, modifier = Modifier.padding(top = S.tight))
                // the key uses the diagram's own shapes, so it reads in grayscale too (audit P8); it says what each size means, so
                // a larger mark does not read as a larger speaker (TELL-91; review 2026-12-12); the items wrap whole (A11Y-13)
                val image = s.amp == "hk" && s.hk.known
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = S.related), horizontalArrangement = Arrangement.spacedBy(S.group), verticalArrangement = Arrangement.spacedBy(S.tight)) {
                    listOf('L' to "Left", 'R' to "Right", 'S' to "Sub", 'I' to "Sound image", 'D' to "Delay").filter { it.first != 'I' || image }.forEach { (k, l) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
                            Canvas(Modifier.width(16.dp).aspectRatio(1f)) { keyMark(k, p) }; Txt(l, T.cap, p.text2) }
                    }
                    Txt(SIZE_KEY, T.cap, p.text2)
                    if (image) Txt(RING_KEY, T.cap, p.text2)
                }
            } }
            }
            if (big) MoreBelow(drawScroll)
        }
        Box(Modifier.padding(horizontal = S.section)) { Hairline(vertical = true) }
        Column(Modifier.width(paneW).fillMaxHeight().padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.inset)) {
            // with the HK amp the head-unit sub output does nothing (owner test 2026-12-06): no Sub tab
            val tabs = listOf("Alignment", "High-pass", "HK amp") + if (s.amp == "hk") emptyList() else listOf("Sub")
            Seg(tabs, tab, { c.setTab(Screen.SPEAKERS, it) }, Modifier.fillMaxWidth(), fill = true, name = "Speaker settings", tabs = true)
            // one scroll position per tab, kept while the screen is left (NAV-04)
            ScrollPane(Modifier.weight(1f, fill = false), LocalMemory.current.speakerScroll[tab.coerceIn(0, 3)]) {
                when (tab) {
                    0 -> AlignmentTab(c, s)
                    1 -> HighPassTab(c, s)
                    2 -> HkTab(c, s)
                    else -> {
                        val sp = s.speakers
                        if (sp.subOn == null) ListRow(true) { Column(Modifier.weight(1f)) { Txt("Head-unit sub output"); Txt(NOT_READ_WHY, T.cap, p.muted) }; Status(Mark.NONE, "Not read") }
                        else SwitchRow("Head-unit sub output", sp.subOn, first = true) { c.setSub(on = it) }
                        val on = sp.subOn == true
                        StepperRow("Level", if (sp.subLevel < 0) "Not read" else "${sp.subLevel}", enabled = on && sp.subLevel >= 0, onDec = { c.setSub(level = sp.subLevel - 1) }, onInc = { c.setSub(level = sp.subLevel + 1) })
                        // the head unit gives steps, not Hz: shown as steps (audit P20)
                        StepperRow("Low-pass step", if (sp.subLpf < 0) "Not read" else "${sp.subLpf} of 15", enabled = on && sp.subLpf >= 0, onDec = { c.setSub(lpf = sp.subLpf - 1) }, onInc = { c.setSub(lpf = sp.subLpf + 1) })
                        StepperRow("High-pass step", if (sp.subHpf < 0) "Not read" else "${sp.subHpf} of 15", enabled = on && sp.subHpf >= 0, onDec = { c.setSub(hpf = sp.subHpf - 1) }, onInc = { c.setSub(hpf = sp.subHpf + 1) })
                        Note("The steps are not yet measured in Hz.")
                    }
                }
            }
        }
    }
    }
}

/** The key of the speaker mark size and of the ring size (TELL-91: a size says level or volume, not a speaker size). */
const val SIZE_KEY = "Mark size: level"
const val RING_KEY = "Ring size: HK volume"

/**
 * Where the sound image sits between two speaker lines [a] and [b] (drawing units) when [b] is [db] louder than [a]
 * (fade or balance): the share of the power from [b], so Centre is the middle and each step moves it as a level
 * difference does (review 2026-12-12: Rear 3 must move the rings visibly).
 */
fun imageAt(a: Float, b: Float, db: Double): Float { val share = 1.0 / (1.0 + 10.0.pow(-db / 10)); return (a + (b - a) * share).toFloat() }

@Composable
private fun HighPassTab(c: Controller, s: UiState) {
    val sp = s.speakers
    fun down(v: Int) = (v / 2.0.pow(1 / 6.0)).toInt()
    fun up(v: Int) = (v * 2.0.pow(1 / 6.0)).toInt() + 1
    val hk = s.amp == "hk"
    StepperRow(if (hk) "Head-unit output" else "Front pair", if (sp.hpfFront < 0) "Not read" else hz(sp.hpfFront.toDouble()), first = true, enabled = sp.hpfFront >= 0,
        onDec = { c.setHpf(true, down(sp.hpfFront)) }, onInc = { c.setHpf(true, up(sp.hpfFront)) })
    // HK amp: the head-unit rear outputs are not connected; the amp makes every speaker and the sub from the front pair
    if (hk) {
        sp.lowCutHz?.let { lc -> if (lc > sp.hpfFront) LowCutNote(c, lc) }
        if (sp.hpfFront > 30) Box(Modifier.padding(vertical = S.related)) { Status(Mark.CAUTION, "Also removes the bass below ${hz(sp.hpfFront.toDouble())} from the sub") }
        return
    }
    StepperRow("Rear pair", if (sp.hpfRear < 0) "Not read" else hz(sp.hpfRear.toDouble()), enabled = sp.hpfRear >= 0,
        onDec = { c.setHpf(false, down(sp.hpfRear)) }, onInc = { c.setHpf(false, up(sp.hpfRear)) })
    sp.lowCutHz?.let { lc -> if (lc > maxOf(sp.hpfFront, sp.hpfRear)) LowCutNote(c, lc) }
    CountShown(c, "W17", sp.hpfRear > 60)
    if (sp.hpfRear > 60) Box(Modifier.padding(vertical = S.related)) { Status(Mark.CAUTION, "The rear high-pass removes the bass below ${hz(sp.hpfRear.toDouble())} from the rear pair") }
}

/** A Low cut band in Tune sets the high-pass: said here, with a button to Tune (COPY-30). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LowCutNote(c: Controller, lc: Int) = androidx.compose.foundation.layout.FlowRow(Modifier.padding(vertical = S.related), horizontalArrangement = Arrangement.spacedBy(S.inset), verticalArrangement = Arrangement.spacedBy(S.related)) {
    Box(Modifier.align(Alignment.CenterVertically)) { Status(Mark.CAUTION, "A Low cut band in Tune raises it to ${hz(lc.toDouble())}") }
    Pill("Open Tune") { c.go(Screen.TUNE) }
}

@Composable
private fun HkTab(c: Controller, s: UiState) {
    val hk = s.hk
    when {
        // "HK" in full once on the screen (COPY-02); paths with "then" (COPY-49)
        // a path in the text has a button to the place it names (COPY-30)
        s.amp != "hk" -> Column(Modifier.padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.related)) { Status(Mark.NONE, "No factory Harman Kardon (HK) amp chosen in Car setup, then This car.")
            Pill("Open This car") { c.go(Screen.SYSTEM); c.setTab(Screen.SYSTEM, 0) } }
        // the car protocol says the amp is there: a wait with its time, Read again and an end state (J6)
        !hk.present && s.carProtocol == 439 -> HkWait(c, s)
        !hk.present -> Column(Modifier.padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.related)) { Status(Mark.NONE, "No factory Harman Kardon (HK) amp found. Check Car setup, then This car, then Amplifier.")
            Pill("Open This car") { c.go(Screen.SYSTEM); c.setTab(Screen.SYSTEM, 0) } }
        else -> {
            fun side(v: Int, a: String, b: String) = if (v < 1) "Not read" else if (v == 10) "Centre" else if (v < 10) "$a ${10 - v}" else "$b ${v - 10}"
            fun tone(v: Int) = if (v < 1) "Not read" else if (v == 10) "0" else sgn((v - 10).toDouble(), 0)
            // "Centre" after each centred row, one tap back with Undo (owner 2026-12-13); off at the centre, never hidden, so
            // nothing moves (NAV-43). Volume has no centre: an unseen twin keeps its steppers in line with the rows under it
            // a written value shows "Sent, not confirmed" under it until the amp reads it back, as Tune marks a band (J6, STATE-11)
            // fade: + moves the sound to the front, − to the rear (owner 2026-12-16); the amp counts 1 = front 9 to 19 = rear 9
            fun dir(item: Int) = if (item == Syu.HK_ITEM_FADE) -1 else 1
            @Composable fun row(item: Int, label: String, text: String, first: Boolean = false) =
                StepperRow(label, text, first, enabled = hk.itemKnown(item), onDec = { c.setHk(item, hk.item(item) - dir(item)) }, onInc = { c.setHk(item, hk.item(item) + dir(item)) },
                    valueSub = if (item in s.hkSent) "Sent, not confirmed" else "", explainNotRead = false,
                    trailing = {
                        if (item == Syu.HK_ITEM_VOL) Unseen { Pill("Centre", enabled = false) {} }
                        else Pill("Centre", enabled = hk.itemKnown(item) && hk.item(item) != 10, modifier = Modifier.semantics { contentDescription = "Centre ${label.lowercase()}" }) { c.centreHk(item, label) }
                    })
            row(Syu.HK_ITEM_VOL, "Volume", if (hk.vol < 0) "Not read" else "${hk.vol} of 63", true)
            row(Syu.HK_ITEM_FADE, "Fade", side(hk.fade, "Front", "Rear"))
            row(Syu.HK_ITEM_BAL, "Balance", side(hk.bal, "Left", "Right"))
            row(Syu.HK_ITEM_BASS, "Bass", tone(hk.bass))
            row(Syu.HK_ITEM_MID, "Mid", tone(hk.mid))
            row(Syu.HK_ITEM_TREBLE, "Treble", tone(hk.treble))
            // values late from the amp: one wait block under the rows, naming the HK amp, not the head unit (J6, COPY-10)
            if (!hk.allKnown) HkWait(c, s)
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AlignmentTab(c: Controller, s: UiState) {
    val sp = s.speakers
    val p = LocalPal.current
    // a value that is not read says why (COPY-10)
    if (sp.surround == null) ListRow(true) { Column(Modifier.weight(1f)) { Txt("Surround stage"); Txt(NOT_READ_WHY, T.cap, p.muted) }; Status(Mark.NONE, "Not read") }
    else SwitchRow("Surround stage", sp.surround, first = true) { c.setSurround(it) }
    ListRow { Seg(listOf("Driver seat", "Both seats"), if (sp.seatDriver) 0 else 1, { c.setSeat(it == 0) }, Modifier.weight(1f), fill = true, name = "Listening seat") }
    // the distances set the delays only for the driver seat (audit P7)
    val seat = sp.seatDriver
    // the distinct word first (NAV-14); "Entered" only once the owner changed a distance, before that the defaults are
    // examples (DATA-10, DATA-41); "Used with Driver seat" once, under the first row of the pair (TELL-48)
    val origin = if (sp.distEntered) "Entered" else "Example"
    // what to measure and the limits, once above the pair (J5); the rows are named by it
    Txt(DIST_CAPTION, T.cap, p.muted, modifier = Modifier.padding(top = S.related))
    // one meaning per line: while the rows are off, only the reason, once; while they are on, only Example or Entered
    // (review 2026-12-12); − off at 30 cm, + off at 300 cm; a tap on the value enters it exactly (J5, COMP-27)
    StepperRow("Left distance", "${sp.distL}\u00A0cm", first = true, sub = if (seat) origin else "Used with Driver seat", enabled = seat, valueWidth = 112.dp, reserveSub = true,
        canDec = sp.distL > 30, canInc = sp.distL < 300, editName = "Enter distance", onEdit = { c.dialog(com.soundstage.dsp.state.Dialog.Number('L', 0)) },
        onDec = { c.setDistance(true, sp.distL - 5) }, onInc = { c.setDistance(true, sp.distL + 5) })
    StepperRow("Right distance", "${sp.distR}\u00A0cm", sub = if (seat) origin else null, enabled = seat, valueWidth = 112.dp, reserveSub = true,
        canDec = sp.distR > 30, canInc = sp.distR < 300, editName = "Enter distance", onEdit = { c.dialog(com.soundstage.dsp.state.Dialog.Number('R', 0)) },
        onDec = { c.setDistance(false, sp.distR - 5) }, onInc = { c.setDistance(false, sp.distR + 5) })
    // the delays shown are what the chip reports, not the calculation (audit P2); the target shows when they differ
    val (l, r) = sp.delaySteps()
    @Composable fun delay(label: String, ch: Int, target: Int, m: Modifier) = Column(m) {
        Txt(label, T.cap, p.muted)
        val now = sp.delays[ch]
        // the unit smaller than the value, on its baseline (P16, DATA-02); the sub-value size, so the view keeps to 3 sizes
        // (LAYOUT-09); a held value (link lost) is muted (DATA-18)
        if (now == null) Txt("Not read: the head unit has not sent it yet", T.cap, p.muted)
        else ValueUnit(num(now * 0.08, 2), "ms", T.sub, if (LocalHold.current != null) p.muted else p.text1)
        // the target under the value, its room kept (J5); the cause and the next step are in the line under both delays
        Box { Unseen { Txt("Target ${ms(9.99)}", T.cap.num()) }; if (now != null && now != target) Txt("Target ${ms(target * 0.08)}", T.cap.num(), p.text2) }
    }
    // the two delays on one top line, so the right one does not drop when the left has its target line (review 2026-12-12)
    Hairline()
    Row(Modifier.fillMaxWidth().heightIn(min = S.rowOne).padding(vertical = S.tight), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(S.group)) {
        // with the HK amp each head-unit output feeds the whole side (audit P10)
        delay("Left delay", Syu.CH_FL, l, Modifier.weight(1f)); delay("Right delay", Syu.CH_FR, r, Modifier.weight(1f))
    }
    val idle = sp.surround != true && (l > 0 || r > 0)
    CountShown(c, "W28", idle)
    // one reserved status line of 2 body lines: the cause and the next step (J5, COPY-07); "not read" is not "off" (COPY-10)
    val late = sp.surround == true && listOf(Syu.CH_FL to l, Syu.CH_FR to r).any { (ch, t) -> sp.delays[ch] != null && sp.delays[ch] != t }
    Box(Modifier.heightIn(min = with(androidx.compose.ui.platform.LocalDensity.current) { (T.note.lineHeight * 2).toDp() + S.related })) { when {
        idle && sp.surround == null -> Status(Mark.CAUTION, DELAY_NOT_READ)
        idle -> Status(Mark.CAUTION, DELAY_OFF)
        late -> androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.inset), verticalArrangement = Arrangement.spacedBy(S.tight)) {
            Box(Modifier.align(Alignment.CenterVertically)) { Status(Mark.CAUTION, DELAY_LATE) }; Pill("Send again") { c.resendDelays() } }
    } }
}

/** What the two distances are, with their limits (J5). */
const val DIST_CAPTION = "From the driver’s head to the tweeter, 30 to 300\u00A0cm"
const val DELAY_OFF = "Not applied: the surround stage is off. Turn it on to apply the delays."
const val DELAY_NOT_READ = "Not known if applied: the surround stage is not read yet. Tap Read again in Car setup, Head unit."
const val DELAY_LATE = "The sound chip has not confirmed the target delay. Tap Send again."

/**
 * The HK amp wait (J6, STATE-02): a wait mark and the seconds; "Read again" from 5 s (its room kept from the start); from 15 s
 * the end state with the next step. Read again starts the wait again. The block keeps its 2 text lines.
 */
@Composable
private fun HkWait(c: Controller, s: UiState) {
    val p = LocalPal.current
    val since = if (s.hkAskAt > 0) s.hkAskAt else remember { System.currentTimeMillis() }
    var now by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(since) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    val sec = ((now - since) / 1000).toInt().coerceAtLeast(0)
    Column(Modifier.fillMaxWidth().padding(vertical = S.related).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(S.related)) {
        Box(Modifier.heightIn(min = with(androidx.compose.ui.platform.LocalDensity.current) { (T.note.lineHeight * 2).toDp() })) {
            if (sec < Controller.HK_END_S) Status(Mark.WAIT, "Waiting for the HK amp: $sec\u00A0s")
            else Status(Mark.CAUTION, HK_NO_ANSWER) }
        Box { Unseen { Pill("Read again", enabled = false) {} }
            if (sec >= Controller.HK_READ_AGAIN_S) Pill("Read again") { c.readHkAgain() } }
    }
}
const val HK_NO_ANSWER = "No answer from the HK amp in 15\u00A0s. Check that the car is on. Then tap Read again."

private fun DrawScope.keyMark(k: Char, p: Pal) {
    val c = Offset(size.width / 2, size.height / 2); val h = size.width / 2
    when (k) {
        // the speakers use text colours and shapes: band colours mark EQ bands only, the accent marks selection (DATA-26, COL-25)
        'L' -> drawCircle(p.text1, h * 0.8f, c)
        'R' -> rotate(45f, c) { drawRect(p.text2, Offset(c.x - h * 0.6f, c.y - h * 0.6f), Size(h * 1.2f, h * 1.2f)) }
        'S' -> drawRect(p.muted, Offset(c.x - h * 0.75f, c.y - h * 0.75f), Size(h * 1.5f, h * 1.5f))
        'I' -> drawCircle(p.text1, h * 0.8f, c, style = Stroke(2.dp.toPx()))
        else -> drawCircle(p.text2, h * 0.8f, c, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))))
    }
}

/** The car diagram follows the settings (DESIGN.md decision log, 2026-12-06). */
private fun DrawScope.car(s: UiState, p: Pal) {
    val k = size.width / 600f
    // every stroke is 1.75 dp on screen, whatever the size (ICON-23): its width in drawing units
    val sw = 1.75.dp.toPx() / k
    scale(k, Offset.Zero) {
        drawPath(BODY, p.control); drawPath(BODY, p.muted, style = Stroke(sw))
        drawRect(p.diagPart, Offset(212f, 36f), Size(16f, 13f)); drawRect(p.diagPart, Offset(212f, 251f), Size(16f, 13f))
        drawPath(SCOOP, p.layer); drawPath(CABIN, p.layer); drawPath(CABIN, p.sep, style = Stroke(sw))
        drawRect(p.diagPart, Offset(206f, 68f), Size(20f, 165f))
        drawPath(WIND, p.track.copy(alpha = 0.6f)); drawPath(REARGLASS, p.track.copy(alpha = 0.6f))
        listOf(212f, 336f, 440f).forEach { x -> drawLine(p.sep, Offset(x, 48f), Offset(x, 64f), sw); drawLine(p.sep, Offset(x, 236f), Offset(x, 252f), sw) }
        drawRoundRect(p.diagPart, Offset(226f, 138f), Size(124f, 24f), CornerRadius(8f))
        drawLine(p.text2, Offset(226f, 192f), Offset(246f, 192f), sw)
        drawOval(p.text2, Offset(246f, 171f), Size(12f, 42f), style = Stroke(sw))
        for (y in listOf(79f, 163f)) {
            drawRoundRect(p.diagPart, Offset(291f, y), Size(57f, 59f), CornerRadius(10f)); drawRoundRect(p.muted, Offset(291f, y), Size(57f, 59f), CornerRadius(10f), style = Stroke(sw))
            drawRoundRect(p.diagPart, Offset(348f, y + 2), Size(14f, 55f), CornerRadius(6f)); drawRoundRect(p.diagPart, Offset(356f, y + 15), Size(11f, 28f), CornerRadius(4f))
        }
        drawRoundRect(p.diagPart, Offset(378f, 70f), Size(54f, 160f), CornerRadius(12f)); drawRoundRect(p.muted, Offset(378f, 70f), Size(54f, 160f), CornerRadius(12f), style = Stroke(sw))
        drawRoundRect(p.diagPart, Offset(432f, 72f), Size(12f, 156f), CornerRadius(5f))
        // sound image: fade and balance point, size by HK volume
        val hk = s.hk
        val fadeR = if (hk.fade > 0) hk.fade - 10 else 0; val balR = if (hk.bal > 0) hk.bal - 10 else 0
        // the image between the front doors (x 240) and the rear doors (x 360), the left (y 243) and the right side (y 57),
        // by the level difference that fade and balance make (1.5 dB a step)
        val ix = imageAt(240f, 360f, fadeR * 1.5); val iy = imageAt(243f, 57f, balR * 1.5)
        val volK = 0.6f + (if (hk.vol >= 0) hk.vol else 38) / 63f * 0.8f
        if (s.amp == "hk" && hk.known) listOf(14f to 0.9f, 30f to 0.5f, 48f to 0.25f).forEach { (r, a) -> drawCircle(p.text1.copy(alpha = a), r * volK, Offset(ix, iy), style = Stroke(sw)) }
        drawCircle(p.text1, 5f, Offset(350f, if (s.speakers.seatDriver) 192f else 150f))
        // speakers: size by level (fade, balance, tone), delay rings
        // the rings show what the chip reports, as the list does (second review P2-2)
        val dl = s.speakers.delays[Syu.CH_FL] ?: 0; val dr = s.speakers.delays[Syu.CH_FR] ?: 0
        SPK.forEach { sp ->
            var db = when (sp.tone) { "mid" -> hk.mid; "treb" -> hk.treble; else -> hk.bass }.let { if (it > 0) it - 10.0 else 0.0 }
            if (sp.pos == "front" && fadeR > 0) db -= fadeR * 1.5; if (sp.pos == "rear" && fadeR < 0) db += fadeR * 1.5
            if (sp.side == 'L' && balR > 0) db -= balR * 1.5; if (sp.side == 'R' && balR < 0) db += balR * 1.5
            val sc = 10.0.pow(db / 40).toFloat().coerceIn(0.45f, 1.6f); val a = if (db < -12) 0.45f else 1f
            val half = sp.size * sc / 2
            val col = when (sp.side) { 'L' -> p.text1; 'R' -> p.text2; else -> p.muted }.copy(alpha = a)
            when (sp.side) {
                'L' -> drawCircle(col, half, Offset(sp.x, sp.y))
                'R' -> rotate(45f, Offset(sp.x, sp.y)) { drawRect(col, Offset(sp.x - half * 0.86f, sp.y - half * 0.86f), Size(half * 1.72f, half * 1.72f)) }
                else -> drawRect(col, Offset(sp.x - half, sp.y - half), Size(half * 2, half * 2))
            }
            val ms = when { sp.pos == "front" && sp.side == 'L' -> dl * 0.08f; sp.pos == "front" && sp.side == 'R' -> dr * 0.08f
                sp.pos == "rear" -> (s.speakers.delays[if (sp.side == 'L') Syu.CH_RL else Syu.CH_RR] ?: 0) * 0.08f; else -> 0f }
            if (ms > 0) drawCircle(p.text2.copy(alpha = if (s.speakers.surround == true) 1f else 0.35f), (12f + ms * 20f).coerceAtMost(26f), Offset(sp.x, sp.y),
                style = Stroke(sw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))))
        }
    }
}

