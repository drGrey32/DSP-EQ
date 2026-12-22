package com.soundstage.dsp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.withTransform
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
import com.soundstage.dsp.state.Adv
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.hz
import com.soundstage.dsp.state.ms
import com.soundstage.dsp.state.num
import com.soundstage.dsp.state.signed
import kotlin.math.pow

/**
 * Speaker places in the 600 × 300 top view as the design draws it (front to the left, the left side low); the screen turns it
 * 90° clockwise, so the front is at the top and the left side at the left (DESIGN.md 10.29.5).
 */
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
/** The 3 fixed heights of the car drawing, front at the top (ICON-23): 1 unit of the 600-unit drawing is 0.8, 1.0 or 1.2 dp. */
private val CAR_SIZES = listOf(480.dp, 600.dp, 720.dp)
private val SCOOP = PathParser().parsePathString("M150 118 L184 114 L184 186 L150 182Z").toPath()


@Composable
fun ColumnScope.SpeakersScreen(c: Controller, s: UiState) {
    // the drawing keeps at least its smallest fixed size: the settings column gives up width first (review 2026-12-12)
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(S.section)) {
        CarDrawing(c, s, Modifier.fillMaxHeight())
        // two columns of inset grouped sections that scroll as one (DESIGN.md 10.29.2, 10.35): each label stays near its value
        // and the speaker models show in the first view (LAYOUT-05); one column at a very large font size (A11Y-13)
        val two = !large()
        PageScroll(LocalMemory.current.speakersScroll, Modifier.weight(1f).fillMaxHeight()) {
            if (two) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(S.section)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.section)) { BalanceFade(c, s); TimeAlignment(c, s); HighPass(c, s); if (s.amp != "hk") SubOutput(c, s) }
                // set once, so after the controls of the sound (LAYOUT-15, SPACE-13; 10.43)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.section)) { SpeakerModels(c, s); RattleRow(c, s) }
            } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(S.section)) {
                BalanceFade(c, s); TimeAlignment(c, s); HighPass(c, s); if (s.amp != "hk") SubOutput(c, s); SpeakerModels(c, s); RattleRow(c, s)
            }
        }
    }
}

/**
 * The car seen from above, front at the top, as tall as the page (DESIGN.md 10.29.5): the speakers (mark size by level), the
 * delays (dashed rings) and the sound image (rings by HK volume). The sound image point can be dragged to set balance (x) and
 * fade (y, up = front): an accelerator on top of the steppers, through the same writes (NAV-19).
 */
@Composable
private fun CarDrawing(c: Controller, s: UiState, modifier: Modifier) {
    val p = LocalPal.current
    val image = s.amp == "hk" && s.hk.known
    val canDrag = image && s.hk.itemKnown(Syu.HK_ITEM_BAL) && s.hk.itemKnown(Syu.HK_ITEM_FADE) && LocalHold.current == null
    BoxWithConstraints(modifier.clip(RoundedCornerShape(Rad.r3)).background(p.layer).padding(S.group), contentAlignment = Alignment.Center) {
        // one of 3 fixed sizes, the largest that fits, with a fixed 1.75 dp stroke (ICON-23)
        val h = CAR_SIZES.lastOrNull { it <= maxHeight && it / 2 <= maxWidth } ?: CAR_SIZES.first()
        val sNow by androidx.compose.runtime.rememberUpdatedState(s)
        Canvas(Modifier.height(h).width(h / 2)
            .semantics { contentDescription = "Car seen from above, front at the top: the speakers, the delays" + if (image) " and the sound image, ${fadeText(s.hk.fade)}, ${balText(s.hk.bal)}" else "" }
            .pointerInput(canDrag) {
                if (!canDrag) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val k = size.height / 600f
                    val (px, py) = imagePoint(sNow.hk.bal, sNow.hk.fade)
                    val dx = down.position.x - px * k; val dy = down.position.y - py * k
                    // the point is taken within 32 dp; any other touch does nothing
                    if (dx * dx + dy * dy > (32.dp.toPx()) * (32.dp.toPx())) return@awaitEachGesture
                    down.consume()
                    // the point moves only after the touch slop, so a tap never changes the balance (MOT-39, 10.43)
                    var far = false
                    fun move(o: Offset) { val (b, f) = imageToBalFade(o.x / k - dx / k, o.y / k - dy / k); c.setBalanceFade(b, f) }
                    drag(down.id) { ch -> ch.consume(); if (!far) far = (ch.position - down.position).getDistance() > viewConfiguration.touchSlop; if (far) move(ch.position) }
                }
            }) { car(s, p) }
    }
}

/** Fade as the steppers say it: "Front 3", "Centre", "Rear 3" (the amp counts 1 = front 9 to 19 = rear 9). */
fun fadeText(v: Int) = if (v < 1) "Not read" else if (v == 10) "Centre" else if (v < 10) "Front ${10 - v}" else "Rear ${v - 10}"
/** Balance: "Left 2", "Centre", "Right 2". */
fun balText(v: Int) = if (v < 1) "Not read" else if (v == 10) "Centre" else if (v < 10) "Left ${10 - v}" else "Right ${v - 10}"

/** Where the sound image is drawn for [bal] and [fade] (amp steps), in units of the turned 300 × 600 drawing: front at the top. */
fun imagePoint(bal: Int, fade: Int): Pair<Float, Float> {
    val fadeR = if (fade > 0) fade - 10 else 0; val balR = if (bal > 0) bal - 10 else 0
    val ix = imageAt(240f, 360f, fadeR * 1.5); val iy = imageAt(243f, 57f, balR * 1.5)
    return (300f - iy) to ix
}

/**
 * The balance and fade (amp steps, 10 the centre) for a sound image point at [x], [y] (units of the turned drawing, front at the
 * top): the inverse of [imagePoint]. Up is the front (fade below 10), right is the right side (balance above 10).
 */
fun imageToBalFade(x: Float, y: Float): Pair<Int, Int> {
    fun steps(a: Float, b: Float, v: Float): Int {
        val share = ((v - a) / (b - a)).toDouble().coerceIn(0.001, 0.999)
        val db = -10 * kotlin.math.log10(1 / share - 1)
        return Math.round(db / 1.5).toInt().coerceIn(-9, 9)
    }
    return (10 + steps(243f, 57f, 300f - x)) to (10 + steps(240f, 360f, y))
}

/** Balance and fade, with one "Reset" for both (DESIGN.md 10.29.5, 10.29.7). */
@Composable
private fun BalanceFade(c: Controller, s: UiState) {
    val hk = s.hk
    when {
        // the row opens the place: no path in the text (COPY-30)
        s.amp != "hk" -> Section("Balance and fade") { GroupRow("No factory Harman Kardon (HK) amp chosen", chevron = true, name = "No factory Harman Kardon (HK) amp chosen. Open Settings", onClick = { c.goFrom(Screen.SETTINGS) }) }
        // the car protocol says the amp is there: a wait with its time, Read again and an end state (J6)
        !hk.present && s.carProtocol == 439 -> Section("Balance and fade") { Box(Modifier.padding(horizontal = S.group)) { HkWait(c, s) } }
        !hk.present -> Section("Balance and fade") { GroupRow("No factory Harman Kardon (HK) amp found", chevron = true, name = "No factory Harman Kardon (HK) amp found. Open Settings", onClick = { c.goFrom(Screen.SETTINGS) }) }
        else -> Section("Balance and fade", action = {
            TextBtn("Reset", enabled = (hk.itemKnown(Syu.HK_ITEM_FADE) && hk.fade != 10) || (hk.itemKnown(Syu.HK_ITEM_BAL) && hk.bal != 10),
                modifier = Modifier.semantics { contentDescription = "Reset balance and fade" }) { c.centreBalanceFade() } }) {
            // fade: + moves the sound to the front, − to the rear (owner 2026-12-16); the amp counts 1 = front 9 to 19 = rear 9
            HkRow(c, s, Syu.HK_ITEM_FADE, "Fade", fadeText(hk.fade), dir = -1)
            HkRow(c, s, Syu.HK_ITEM_BAL, "Balance", balText(hk.bal))
            // values late from the amp: one wait row, naming the HK amp, not the head unit (J6, COPY-10)
            if (!hk.allKnown) Box(Modifier.padding(horizontal = S.group)) { HkWait(c, s) }
        }
    }
}

/** An HK amp stepper row: a written value shows "Sent, not confirmed" until the amp reads it back (J6, STATE-11). */
@Composable
fun HkRow(c: Controller, s: UiState, item: Int, label: String, text: String, dir: Int = 1) {
    val hk = s.hk
    StepperRow(label, text, enabled = hk.itemKnown(item), onDec = { c.setHk(item, hk.item(item) - dir) }, onInc = { c.setHk(item, hk.item(item) + dir) },
        valueSub = if (item in s.hkSent) "Sent, not confirmed" else null, explainNotRead = false, valueWidth = 112.dp)
}

/**
 * Time alignment (DESIGN.md 10.29.5, 10.32, 10.43): the listening seat, then (only for the driver seat, which uses them) the distances,
 * each with the delay that the chip reports. The app turns the chip's surround stage on and off with the seat.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TimeAlignment(c: Controller, s: UiState) {
    val sp = s.speakers
    val (l, r) = sp.delaySteps()
    val idle = sp.surround == null && (l > 0 || r > 0)
    CountShown(c, "W28", idle)
    // the stage off while a delay is wanted counts as not confirmed: the app turns it on again (10.32)
    val late = sp.surround == false && (l > 0 || r > 0) ||
        sp.surround == true && listOf(Syu.CH_FL to l, Syu.CH_FR to r).any { (ch, t) -> sp.delays[ch] != null && sp.delays[ch] != t }
    Section("Time alignment", footer = when {
        // the cause and a button to the place of the next step (J5, COPY-07, COPY-30); "not read" is not "off" (COPY-10)
        idle -> ({ androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.inset), verticalArrangement = Arrangement.spacedBy(S.tight)) {
            Box(Modifier.align(Alignment.CenterVertically)) { Status(Mark.CAUTION, DELAY_NOT_READ) }; Pill("Open Settings") { c.goFrom(Screen.SETTINGS) } } })
        late -> ({ androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.inset), verticalArrangement = Arrangement.spacedBy(S.tight)) {
            Box(Modifier.align(Alignment.CenterVertically)) { Status(Mark.CAUTION, DELAY_LATE) }; Pill("Send again") { c.resendDelays() } } })
        // one line while the distances are examples (DATA-10, DATA-41)
        sp.seatDriver && !sp.distEntered -> ({ FooterText(EXAMPLE_DISTANCES) })
        else -> null
    }) {
        GroupRow("Listening seat") { Seg(listOf("Driver", "Both"), if (sp.seatDriver) 0 else 1, { c.setSeat(it == 0) }, name = "Listening seat") }
        // the distances set the delays only for the driver seat (audit P7): shown only then, each with the delay that the chip
        // reports (audit P2, not the calculation), and the target while they differ (10.43); − off at 30 cm, + off at 300 cm; a tap on the value enters it exactly (J5, COMP-27)
        Reveal(sp.seatDriver) { Rows {
            fun delay(ch: Int, target: Int): String { val now = sp.delays[ch]
                return if (now == null) "Delay not read" else "Delay ${ms(now * 0.08)}" + if (now != target) ", target ${ms(target * 0.08)}" else "" }
            StepperRow("Left distance", "${sp.distL}\u00A0cm", sub = delay(Syu.CH_FL, l), valueWidth = 112.dp,
                canDec = sp.distL > 30, canInc = sp.distL < 300, editName = "Enter distance", onEdit = { c.dialog(com.soundstage.dsp.state.Dialog.Number('L', 0)) },
                onDec = { c.setDistance(true, sp.distL - 5) }, onInc = { c.setDistance(true, sp.distL + 5) })
            StepperRow("Right distance", "${sp.distR}\u00A0cm", sub = delay(Syu.CH_FR, r), valueWidth = 112.dp,
                canDec = sp.distR > 30, canInc = sp.distR < 300, editName = "Enter distance", onEdit = { c.dialog(com.soundstage.dsp.state.Dialog.Number('R', 0)) },
                onDec = { c.setDistance(false, sp.distR - 5) }, onInc = { c.setDistance(false, sp.distR + 5) })
        } }
    }
}

/** Under the distances while they are examples (10.43). */
const val EXAMPLE_DISTANCES = "Example distances: set yours."
const val DELAY_NOT_READ = "Not known if applied: the sound chip is not read yet."
const val DELAY_LATE = "The sound chip has not confirmed the delay."

/** The head-unit high-pass (DESIGN.md 10.29.5); with the HK amp one output, else the front and the rear pair. */
@Composable
private fun HighPass(c: Controller, s: UiState) {
    val sp = s.speakers
    fun down(v: Int) = (v / 2.0.pow(1 / 6.0)).toInt()
    fun up(v: Int) = (v * 2.0.pow(1 / 6.0)).toInt() + 1
    val hk = s.amp == "hk"
    val lc = sp.lowCutHz?.takeIf { it > (if (hk) sp.hpfFront else maxOf(sp.hpfFront, sp.hpfRear)) }
    if (!hk) CountShown(c, "W17", sp.hpfRear > 60)
    val cautions = listOfNotNull(
        // a Low cut band on EQ sets the high-pass: said here, with a button to EQ (COPY-30)
        lc?.let { "A Low cut band in EQ raises it to ${hz(it.toDouble())}" },
        if (hk && sp.hpfFront > 30) "Also removes the bass below ${hz(sp.hpfFront.toDouble())} from the sub" else null,
        if (!hk && sp.hpfRear > 60) "The rear high-pass removes the bass below ${hz(sp.hpfRear.toDouble())} from the rear pair" else null)
    // with the HK amp one row, which names itself: no header over it (10.43)
    Section(if (hk) null else "High-pass", footer = if (cautions.isEmpty()) null else ({ Column(verticalArrangement = Arrangement.spacedBy(S.related)) {
        cautions.forEach { Status(Mark.CAUTION, it) }; if (lc != null) Pill("Open EQ") { c.goFrom(Screen.EQ) } } })) {
        StepperRow(if (hk) "High-pass" else "Front pair", if (sp.hpfFront < 0) "Not read" else hz(sp.hpfFront.toDouble()), enabled = sp.hpfFront >= 0,
            onDec = { c.setHpf(true, down(sp.hpfFront)) }, onInc = { c.setHpf(true, up(sp.hpfFront)) })
        // HK amp: the head-unit rear outputs are not connected; the amp makes every speaker and the sub from the front pair
        if (!hk) StepperRow("Rear pair", if (sp.hpfRear < 0) "Not read" else hz(sp.hpfRear.toDouble()), enabled = sp.hpfRear >= 0,
            onDec = { c.setHpf(false, down(sp.hpfRear)) }, onInc = { c.setHpf(false, up(sp.hpfRear)) })
    }
}

/** The head-unit sub output (without the HK amp: with it the output does nothing, owner test 2026-12-06). */
@Composable
private fun SubOutput(c: Controller, s: UiState) {
    val sp = s.speakers
    val on = sp.subOn == true
    // the head unit gives steps, not Hz: the rows say "step" (audit P20)
    Section("Sub output") {
        if (sp.subOn == null) GroupRow("Head-unit sub output", sub = NOT_READ_WHY, value = "Not read")
        else SwitchRow("Head-unit sub output", sp.subOn) { c.setSub(on = it) }
        Reveal(on) { Rows {
            StepperRow("Level", if (sp.subLevel < 0) "Not read" else "${sp.subLevel}", enabled = sp.subLevel >= 0, onDec = { c.setSub(level = sp.subLevel - 1) }, onInc = { c.setSub(level = sp.subLevel + 1) })
            StepperRow("Low-pass step", if (sp.subLpf < 0) "Not read" else "${sp.subLpf} of 15", enabled = sp.subLpf >= 0, onDec = { c.setSub(lpf = sp.subLpf - 1) }, onInc = { c.setSub(lpf = sp.subLpf + 1) })
            StepperRow("High-pass step", if (sp.subHpf < 0) "Not read" else "${sp.subHpf} of 15", enabled = sp.subHpf >= 0, onDec = { c.setSub(hpf = sp.subHpf - 1) }, onInc = { c.setSub(hpf = sp.subHpf + 1) })
        } }
    }
}

/**
 * The installed speakers (DESIGN.md 10.29.5, 10.35): one row a place with its model and a chevron (a tap enters the model,
 * DATA-10, TELL-12); one footer while the models are the examples; then the row that opens the passive filter (10.43). The header does not repeat
 * the page title.
 */
@Composable
private fun SpeakerModels(c: Controller, s: UiState) {
    val examples = com.soundstage.dsp.state.SPEAKER_PLACES.any { (k, _) -> s.modelExample(k) }
    Section("Installed speakers", footer = if (examples) ({ FooterText(EXAMPLE_MODELS) }) else null) {
        com.soundstage.dsp.state.SPEAKER_PLACES.forEach { (k, place) -> val m = s.speakerModels[k] ?: ""
            GroupRow(place, value = m, chevron = true, name = "$place: $m. Change the speaker", onClick = { c.dialog(com.soundstage.dsp.state.Dialog.SpeakerModel(k, m)) }) }
        MoreRows("Passive filter", s.advOpen(Adv.SPEAKERS), { c.setAdvanced(Adv.SPEAKERS, it) }) { PassiveFilterPanel(c, s) }
    }
}

/** The one footer under the speaker models while they are the examples (DESIGN.md 10.29.5). */
const val EXAMPLE_MODELS = "Example models: tap a speaker to set yours."

/**
 * Where the sound image sits between two speaker lines [a] and [b] (drawing units) when [b] is [db] louder than [a]
 * (fade or balance): the share of the power from [b], so Centre is the middle and each step moves it as a level
 * difference does (review 2026-12-12: Rear 3 must move the rings visibly).
 */
fun imageAt(a: Float, b: Float, db: Double): Float { val share = 1.0 / (1.0 + 10.0.pow(-db / 10)); return (a + (b - a) * share).toFloat() }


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
const val HK_NO_ANSWER = "No answer from the HK amp in 15\u00A0s. Check that the car is on."

/** The car diagram follows the settings (DESIGN.md decision log, 2026-12-06). */
private fun DrawScope.car(s: UiState, p: Pal) {
    val k = size.height / 600f
    // every stroke is 1.75 dp on screen, whatever the size (ICON-23): its width in drawing units
    val sw = 1.75.dp.toPx() / k
    // turned 90° clockwise: the front at the top, the car's left side at the left (DESIGN.md 10.29.5)
    withTransform({ translate(left = size.width); rotate(90f, Offset.Zero); scale(k, k, Offset.Zero) }) {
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
        val volK = 0.6f + (if (hk.vol >= 0) hk.vol else com.soundstage.dsp.state.Controller.HK_VOL_DEFAULT) / 63f * 0.8f
        if (s.amp == "hk" && hk.known) listOf(14f to 0.9f, 30f to 0.5f, 48f to 0.25f).forEach { (r, a) -> drawCircle(p.text1.copy(alpha = a), r * volK, Offset(ix, iy), style = Stroke(sw)) }
        // the listener: the driver's seat (left for left-hand drive, right for right-hand drive) or the middle for both seats
        drawCircle(p.text1, 5f, Offset(350f, if (!s.speakers.seatDriver) 150f else if (s.driverRight) 108f else 192f))
        // speakers: size by level (fade, balance, tone; owner 2026-12-06), delay rings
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
            if (ms > 0) drawCircle(p.text2.copy(alpha = if (s.speakers.surround != null) 1f else 0.35f), (12f + ms * 20f).coerceAtMost(26f), Offset(sp.x, sp.y),
                style = Stroke(sw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))))
        }
    }
}


/** The rattle check (10.45): one row, which names itself, under the installed speakers. */
@Composable
private fun RattleRow(c: Controller, s: UiState) = Section {
    GroupRow("Rattle check", value = rattleState(s.rattle), chevron = true, name = "Rattle check: ${rattleState(s.rattle)}", onClick = { c.openSheet(com.soundstage.dsp.state.Sheet.RATTLE) })
}

/** The state of the rattle check in its row on Speakers. */
fun rattleState(r: com.soundstage.dsp.state.RattleCheck): String = when {
    r.running -> "Measuring"
    r.found == null -> "Not run"
    r.rattles == 0 -> "No rattle"
    r.rattles == 1 -> "1 rattle"
    else -> "${r.rattles} rattles"
}

/**
 * The rattle check in its page sheet (DESIGN.md 10.45): the test volume and the run; then the frequencies that shake a panel, the
 * strongest first, each with a tone to hold while the owner looks for the panel by hand.
 */
@Composable
fun ColumnScope.RattleSheet(c: Controller, s: UiState, live: Boolean) {
    val r = s.rattle; val found = r.found
    SheetBar(c, s, "Rattle check", { if (live) c.closeSheet() }, when {
        r.running -> ({ Pill("Stop", alt = "Run rattle check", enabled = live) { c.stopRun() } })
        found == null -> ({ Pill("Run rattle check", primary = true, enabled = live) { c.startRattleCheck() } })
        else -> ({ Pill("Check again", alt = "Run rattle check", enabled = live) { c.startRattleCheck() } })
    })
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = S.group), verticalArrangement = Arrangement.spacedBy(S.section)) {
        if (found == null && !r.running) { Note(RATTLE_INTRO); Status(Mark.CAUTION, "The radio or Bluetooth source does not come back by itself.") }
        r.error?.let { Status(Mark.CAUTION, it) }
        if (r.running) CheckProgress(r.progress, "Rattle check progress")
        else {
            if (found != null) Txt("${rattleState(r)} at volume ${r.vol}, ${com.soundstage.dsp.state.dayTime(r.at)}.", T.body, LocalPal.current.text1)
            if (!found.isNullOrEmpty()) Section("Strongest first", footer = if (r.rattles > 0) ({ FooterText(RATTLE_FIND) }) else null) {
                found.forEach { f -> val on = r.tone == f; val hz = "${Math.round(f)}\u00A0Hz"
                    // what a steady tone showed (10.46); a rattle needs no word
                    val kind = when (r.kinds[f]) { com.soundstage.dsp.audio.Buzz.REGULAR -> "Probably clipping"; com.soundstage.dsp.audio.Buzz.UNSURE -> "Rattle or clipping"; else -> null }
                    GroupRow(hz, sub = kind) { Pill(if (on) "Stop tone" else "Play tone", alt = "Play tone", enabled = live,
                        modifier = Modifier.semantics { contentDescription = if (on) "Stop the tone at $hz" else "Play the tone at $hz" }) { c.playRattleTone(if (on) null else f) } } }
            }
            if (r.kinds.isNotEmpty()) Pill("Open volume check", enabled = live) { c.openSheet(com.soundstage.dsp.state.Sheet.VOLUME_CHECK) }
            Section { StepperRow("Test volume", if (r.testVol < 0) "Not read" else "${r.testVol}", enabled = r.testVol >= 0 && r.tone == null,
                canDec = r.testVol > Controller.RATTLE_VOL.first, canInc = r.testVol < Controller.RATTLE_VOL.last,
                onDec = { c.setRattleVol(r.testVol - 1) }, onInc = { c.setRattleVol(r.testVol + 1) }) }
        }
    }
}
const val RATTLE_INTRO = "Put the USB microphone at your head. Close the doors, engine off. The bass sweep is loud and takes about 40\u00A0seconds, then the volume goes back."
const val RATTLE_FIND = "Press on the panels while a tone plays. If no panel stops the buzz, it can be a speaker."
