package com.soundstage.dsp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.unit.dp
import com.soundstage.dsp.audio.AutoEq
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.Msg
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.clock
import com.soundstage.dsp.state.db
import com.soundstage.dsp.state.leftText
import com.soundstage.dsp.state.measuredText
import com.soundstage.dsp.state.num
import com.soundstage.dsp.state.pct
import com.soundstage.dsp.state.pctDiff
import com.soundstage.dsp.state.stepText
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.composed
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.liveRegion
import kotlin.math.log10

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.AutoScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current; val a = s.auto
    // steps
    // a track like the segmented control: 44 dp steps in a 48 dp track (SPACE-01)
    Row(Modifier.fillMaxWidth().background(p.control, RoundedCornerShape(Rad.r3)).padding(horizontal = S.tight, vertical = S.segInset), horizontalArrangement = Arrangement.spacedBy(S.tight)) {
        listOf("Microphone", "Level", "Measure", "Review").forEachIndexed { i, l ->
            val cur = a.step == i; val done = a.step > i
            // with no microphone that can measure, Level and Measure stay off from the first step (review 2026-12-12); the
            // Measure tab obeys the same level gate as the Measure button (J4, NAV-01)
            val open = (i <= 2 || a.result != null) && !(i in 1..2 && a.micDead && a.positionsDone == 0) && (i != 2 || Controller.measureOpen(a))
            Row(Modifier.weight(1f).heightIn(min = S.hSeg).focusRing(Rad.r3).clip(RoundedCornerShape(Rad.r3)).background(if (cur) p.selFill else androidx.compose.ui.graphics.Color.Transparent)
                .semantics(mergeDescendants = true) { selected = cur; if (!open) { disabled(); stateDescription = if (i == 2) LEVEL_WHY else REVIEW_WHY } }
                // steps 2 and 3 use the microphone: ask for it here too, not only from the Next button
                .tap(enabled = open, ground = if (cur) Ground.RAISED else Ground.CONTROL) { if (i in 1..2) host.askMicPermission { c.autoStep(i) } else c.autoStep(i) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(p.selFill), contentAlignment = Alignment.Center) {
                    // icons only at 20 and 24 dp (ICON-06)
                    if (done) Icon(Ic.check, p.text1, 20.dp) else Txt("${i + 1}", T.capStrong)
                }
                // local tabs in the caption size, medium (NAV-55)
                Spacer(Modifier.width(S.related)); Txt(l, T.capMedium.trim(), if (cur) p.text1 else if (done) p.text2 else p.muted)
            }
        }
    }
    // a reserved line, so the steps below do not move when a caution comes (STATE-26, LAYOUT-08); the off Review step says why
    // at its end, under the step (COMP-06)
    // the reason sits in the Review step's own column, under it (review 2026-12-12); a caution takes the other three
    // where the header has no room, a message takes columns 1 and 2 (the row is 48 dp high then); a step error keeps them
    // first, and the message shows when the error is gone (LAYOUT-14, owner 2026-12-13)
    val msgHere = messageInScreen(s, fsk())
    Row(Modifier.fillMaxWidth().heightIn(min = if (msgHere) S.h48 else S.section * fsk()).padding(horizontal = S.tight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.tight)) {
        Box(Modifier.weight(2f)) { a.error?.let { Status(Mark.CAUTION, it) } ?: run { if (msgHere) MessageBeside(c, s) {} } }
        // under the Measure step: why it is off (J4, COMP-06); under Review: "Measure first"
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { if (!Controller.measureOpen(a) && !a.micDead) Txt(LEVEL_WHY, T.cap, p.muted, maxLines = 2) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { if (a.result == null) Txt(REVIEW_WHY, T.cap, p.muted, maxLines = 2) }
    }
    MicRefused(c, s, host)
    Row(Modifier.weight(1f).fillMaxWidth()) {
        when (a.step) {
            // one decision on the first step: the microphone; the target curve (Reference by default) and the calibration file are
            // chosen on Review, where they change the result at once (A11Y-32)
            // the primary in the first screen at every font size: under the region that scrolls, never scrolled away (LAYOUT-24,
            // TELL-83)
            0 -> Column(Modifier.widthIn(max = W.form * fsk()).fillMaxHeight()) {
              val sc = rememberScrollState()
              Column(Modifier.weight(1f).verticalScroll(sc).padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                // the result of a real check under each microphone (TELL-67): USB from the Android input devices, the head unit
                // from a 1 s level check (silent on the owner's unit, test 2026-12-12)
                androidx.compose.runtime.LaunchedEffect(s.micGranted) { c.refreshMics(); c.checkHeadUnitMic() }
                // the group is named by its heading (COMP-30); what the run takes under the heading, before the first choice (A11Y-32)
                RadioGroup("Choose the microphone", lead = AUTO_LEAD) {
                RadioRow("USB measurement microphone", a.usbMic, true, sub = if (a.usbPresent) "Connected" else "Not connected") { c.setMic(true) }
                RadioRow("Head-unit microphone", !a.usbMic, false, sub = intMicSub(a, s.micGranted)) { c.setMic(false) } }
                // where the sound goes: a checkable fact at the choice (COPY-61)
                Txt(ANALYSED_HERE, T.cap, p.text2)
                // no microphone that can measure: the cause and the fix; the test facts closed in a toggletip (CALM-12)
                if (a.micDead) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                    Box(Modifier.weight(1f, false)) { Status(Mark.CAUTION, micDeadText(a)) }
                    if (!a.usbMic) Toggletip("mic", Msg.MIC_DETAILS, link = "Details") }
                // one line before the Android request says why it comes (PLAT-26); the request comes with the button below
                if (!s.micGranted && s.micRefusals == 0) Note(MIC_ASK)
                // the calibration of the USB microphone can be loaded before the first measurement (J4)
                Calibration(c, s, host)
              }
              MoreBelow(sc)
              // the primary at the left of its row (LAYOUT-24); the verb names the step (COPY-04)
              Box(Modifier.padding(top = S.related)) { Pill("Set the level", primary = true, enabled = !a.micDead) { host.askMicPermission { c.micAllowed(); c.autoStep(1) } } }
            }
            1 -> Column(Modifier.fillMaxSize()) { val sc = rememberScrollState()
              Column(Modifier.weight(1f).verticalScroll(sc).padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.section)) {
                Txt("Set the volume for measurement", T.sub)
                // the consequence, then one instruction per sentence (COPY-01, COPY-60)
                Status(Mark.CAUTION, "The radio or Bluetooth source does not come back by itself. Start it again after the measurement.")
                // the first step first: start the noise (J4)
                Note(LEVEL_NOTE)
                // the target is drawn as a band (55–77%); the level bar is narrower than the band (DATA-43); a data meter in
                // text 2, not the accent (COL-01, COL-25)
                // the value at the end of the bar, the marks under the band edges they name (review 2026-12-12)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.tight)) {
                Box(Modifier.fillMaxWidth().height(24.dp).semantics { contentDescription = "Measurement level"; stateDescription = if (a.levelPct < 0) "Not measured yet" else "${pct(a.levelPct)}, target 55 to ${pct(77)}" + if (a.levelHold) ", held" else ""
                    progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(a.levelPct.coerceAtLeast(0).toFloat(), 0f..100f) }) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(Rad.r1)).background(p.control).border(1.dp, p.edge, RoundedCornerShape(Rad.r1)))
                    Row(Modifier.fillMaxSize()) { Spacer(Modifier.weight(55f)); Box(Modifier.weight(22f).fillMaxHeight().background(p.track)); Spacer(Modifier.weight(23f)) }
                    // empty before the first read (DATA-07)
                    if (a.levelPct > 0) Box(Modifier.fillMaxWidth(a.levelPct / 100f).height(8.dp).align(Alignment.CenterStart).clip(RoundedCornerShape(4.dp)).background(p.text2))
                }
                // the limits with their unit, each centred under its band edge (DATA-42, DATA-01)
                LevelMarks(listOf(55, 77))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Txt(if (a.levelPct < 0) "—" else pct(a.levelPct), T.head.num(), cut = false)
                    // live data has a steady dot and the word (DATA-17); held data says since when (DATA-54)
                    if (a.noise && a.levelPct >= 0) Row(verticalAlignment = Alignment.CenterVertically) {
                        if (a.levelHold) Txt(if (a.levelHeldAt > 0) "Held at ${clock(a.levelHeldAt)}" else "Held", T.cap.num(), p.text2, maxLines = 1)
                        else { Box(Modifier.size(8.dp).clip(CircleShape).background(p.specEdge)); Spacer(Modifier.width(S.related)); Txt("Live", T.cap, p.text2, maxLines = 1) } }
                }
                }
                // shows after 2 s outside the marks, ends after 1 s back inside with a margin (CALM-08)
                if (a.noise && a.levelCaution != 0) Status(Mark.CAUTION, if (a.levelCaution > 0) "Too loud. Turn the volume down." else "Too quiet. Turn the volume up.")
              }
                MoreBelow(sc)
                // the primary first, at the left of the pane, under the region that scrolls (LAYOUT-24, TELL-83); the noise button
                // keeps its width (COMP-41); Hold pauses the bar, Resume lets it follow again (DATA-54)
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = S.related), horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                    // on once the level has been between the marks (review 2026-12-12); while off, the reason under it, as wide
                    // as the button, its 2 lines reserved (J4, COMP-06)
                    UnderButton({ Pill("Measure", primary = true, enabled = a.levelOk && !a.micDead) { host.askMicPermission { c.autoStep(2) } } }) {
                        Box(Modifier.heightIn(min = with(androidx.compose.ui.platform.LocalDensity.current) { (T.cap.lineHeight * 2).toDp() })) { measureWhy(a)?.let { Txt(it, T.cap, p.muted) } } }
                    Pill(if (a.noise) "Stop the noise" else "Play pink noise", alt = "Play pink noise") { c.setNoise(!a.noise) }
                    // Hold is always in the row, off until the noise plays, so Measure never moves (J4)
                    Pill(if (a.levelHold) "Resume" else "Hold", alt = "Resume", enabled = a.noise, modifier = Modifier.semantics { stateDescription = if (a.levelHold) "Held" else "Live" }) { c.setLevelHold(!a.levelHold) }
                }
            }
            2 -> {
                BoxWithConstraints(Modifier.width(W.pane).fillMaxHeight().padding(vertical = S.related).well()) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cx = size.width / 2; val cy = size.height / 2
                        drawOval(p.control, Offset(cx - 62.dp.toPx(), cy - 76.dp.toPx()), androidx.compose.ui.geometry.Size(124.dp.toPx(), 152.dp.toPx()))
                    }
                    // where the oval is in the car: the front above it, the driver's side beside it (J4)
                    Txt("Front", T.cap, p.text2, maxLines = 1, modifier = Modifier.align(Alignment.TopCenter).padding(top = S.related))
                    Txt("Driver side", T.cap, p.text2, maxLines = 1, modifier = Modifier.align(if (s.driverRight) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = S.inset))
                    // markers placed from the real size of the well, not from a fixed 440 × 300
                    val w = maxWidth; val h = maxHeight
                    listOf(0.5f to 0.22f, 0.22f to 0.5f, 0.78f to 0.5f, 0.32f to 0.8f, 0.68f to 0.8f).forEachIndexed { i, (x, y) ->
                        val done = a.positionsDone > i; val now = a.measuring && a.positionsDone == i
                        Box(Modifier.padding(start = w * x - S.h48 / 2, top = h * y - S.h48 / 2)) {
                            // the position now: an accent ring, not a fill; the fill is only for the rail tile and the primary (LAYOUT-32)
                            // a measured position has a tick as well as the fill (review 2026-12-12: not the fill alone)
                            Box(Modifier.size(S.h48).clip(CircleShape).background(if (done) p.text1 else p.selFill).then(if (now) Modifier.border(3.dp, p.accent, CircleShape) else Modifier)
                                .semantics { contentDescription = "Position ${i + 1}" + if (done) ", measured" else if (now) ", next" else "" }, contentAlignment = Alignment.Center) {
                                if (done) Icon(Ic.check, p.bg, 24.dp) else Txt("${i + 1}", T.bodyStrong, if (now) p.text1 else p.text2)
                            }
                        }
                    }
                }
                Box(Modifier.padding(horizontal = S.section)) { Hairline(true) }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.group)) {
                    Note("Hold the microphone at each place, at ear height.")
                    // a count in the head size, not a value (TYPE-16), and a bar of the positions (STATE-05); "Paused" while a
                    // call or a voice prompt holds the run (J4)
                    Txt(measureHeading(a.positionsDone, a.measuring, a.waitingNext, a.paused != null), T.head.num())
                    ProgressBar(a.positionsDone / 5f, "Positions measured", "${a.positionsDone} of 5 positions")
                    // "Measure again" is off during the call: the call audio never goes into a measurement (J4)
                    a.paused?.let { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) { Status(Mark.CAUTION, it)
                        if (!a.waitingNext) Pill("Measure again", enabled = !s.inCall) { c.resumeMeasure() } } }
                    // a rail tap or Back stopped the run: said on return, with the positions kept (J4)
                    if (!a.measuring) a.stopNote?.let { Status(Mark.NONE, it) }
                    Spacer(Modifier.weight(1f))
                    // the driver says when the microphone is in place (STATE-39); a Stop keeps the positions (STATE-05)
                    // the primary first, at the left of the pane (LAYOUT-24); off while paused (J4)
                    if (a.measuring && a.waitingNext) Row(horizontalArrangement = Arrangement.spacedBy(S.related)) {
                        Pill("Measure position ${a.positionsDone + 1}", primary = true, enabled = a.paused == null) { c.nextPosition() }; Pill("Stop") { c.stopRun() } }
                    else if (a.measuring) Pill("Stop", alt = "Start measurement") { c.stopRun() }
                    else { if (a.micDead) Status(Mark.CAUTION, micDeadText(a))
                        Pill(if (a.positionsDone in 1..4) "Measure position ${a.positionsDone + 1}" else "Start measurement", primary = true, enabled = !a.micDead) { c.measurePositions() } }
                }
            }
            else -> {
                // the result pane first, at the left (design; LAYOUT-24): the numbers, their time, the target and the calibration
                val rsc = LocalMemory.current.reviewScroll
                Column(Modifier.width(W.narrow * fsk()).fillMaxHeight()) {
                Column(Modifier.weight(1f).verticalScroll(rsc).padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.inset)) {
                    // the value and its smaller unit on one baseline (DATA-02); the difference in words (DATA-49)
                    // one display value per view (TYPE-16): the error after at the value size, the error before at the sub-value size
                    @Composable fun err(label: String, v: Double, m: Modifier, st: androidx.compose.ui.text.TextStyle) = Column(m) { Txt(label, T.cap, p.muted)
                        ValueUnit("±" + num(v, 1), "dB", st) }
                    Row(verticalAlignment = Alignment.Bottom) { err("Error before", a.errBefore, Modifier.weight(1f), T.sub); err("Predicted error after", a.errAfter, Modifier.weight(1f), T.value) }
                    // when the numbers were measured (TELL-28)
                    Txt(measuredText(a.measuredAt), T.cap.num(), p.text2)
                    val diff = a.errAfter - a.errBefore
                    Txt(errorChange(diff), T.bodyStrong.num())
                    // what the result is cut to (DATA-16, DATA-13)
                    Note("8 bands at most, boost at most +3 dB, scored 60 Hz to 12 kHz.")
                    CountShown(c, "W23", !a.usbMic)
                    if (!a.usbMic) Status(Mark.CAUTION, "Measured with the head-unit microphone: not reliable")
                    Hairline()
                    // the target curve and the calibration file come before the save: they change the result here, at once (A11Y-32, J4)
                    RadioGroup("Target curve") { listOf("ref" to "Reference car curve", "flat" to "Flat", "warm" to "Warm").forEachIndexed { i, (k, l) -> RadioRow(l, a.target == k, i == 0) { c.setTarget(k) } } }
                    Calibration(c, s, host)
                    // the primary first, at the left of the pane (LAYOUT-24); one verb for one action: "Save and load" (J4); after
                    // the save the row says where the result went, in the same 48 dp row, and offers no second save (J4)
                    Box(Modifier.heightIn(min = S.h48), contentAlignment = Alignment.CenterStart) {
                        val saved = a.savedAs
                        if (saved != null) Row(Modifier.semantics(mergeDescendants = true) { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
                            Icon(Ic.check, p.text1, 20.dp); Txt("Saved as “$saved”", T.bodyMedium) }
                        else androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                            Pill("Save and load", primary = true) { c.dialog(Dialog.SaveAs(c.autoName(), a.result, false)) }
                            if (s.full) Pill("Save to B") { c.dialog(Dialog.SaveAs(c.autoName(), a.result, true)) } }
                    }
                }
                MoreBelow(rsc)
                }
                Box(Modifier.padding(horizontal = S.section)) { Hairline(true) }
                // key with line samples, above the plot so it hides no curve; the corrected curve is a prediction from the
                // equalizer model (audit P11, second review P2-4); the items wrap whole at a large font size (A11Y-13)
                Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.inset)) {
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(start = S.axisGutter * fsk()), horizontalArrangement = Arrangement.spacedBy(S.group), verticalArrangement = Arrangement.spacedBy(S.tight)) {
                    // each swatch has the line's own pattern: dots, long dashes, solid (review 2026-12-12: two looked the same)
                    listOf(Triple("Before (measured)", p.muted, 1), Triple("Target", p.text2, 2), Triple("Predicted after correction", p.text1, 0)).forEach { (l, col, kind) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
                            Canvas(Modifier.width(32.dp).height(4.dp)) { drawLine(col, Offset(if (kind == 1) 2.dp.toPx() else 0f, size.height / 2), Offset(size.width, size.height / 2), resultStroke(kind).width,
                                cap = resultStroke(kind).cap, pathEffect = resultStroke(kind).pathEffect) }
                            Txt(l, T.cap, p.text2) } }
                }
                // the value labels in a gutter at the left, the frequency labels in one caption line under the plot
                // the direct labels sit in a gutter at the right, beside the line ends, not over the lines (review 2026-12-12)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(start = S.axisGutter * fsk(), bottom = S.section * fsk(), top = S.inset, end = RESULT_END * fsk())) {
                ResultAxes(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
                val hPx = constraints.maxHeight.toFloat()
                // named with its content: the errors and the bands, as a table in words (A11Y-18, DATA-32)
                val f = a.freqs; val m = a.measured; val r = a.result
                val off = if (f != null && m != null) f.indices.filter { f[it] in 200.0..2000.0 }.let { mid -> if (mid.isEmpty()) 0.0 else mid.sumOf { m[it] - AutoEq.target(f[it], a.target) } / mid.size } else 0.0
                Box(Modifier.fillMaxSize().well().semantics { contentDescription = resultSummary(a) }) {
                    // the signature moment: the corrected curve comes in once per result, on the ease-out curve (MOT-46)
                    val reveal = remember(r) { Animatable(0f) }
                    // reduced motion: the result shows at once (MOT-08); in full once per session, then the dialog form (MOT-51)
                    LaunchedEffect(r) { if (s.reducedMotion || r == null) reveal.snapTo(1f) else reveal.animateTo(1f, tween(c.revealMs(), easing = Motion.easeOut)) }
                    if (f != null && m != null && r != null) Canvas(Modifier.fillMaxSize()) {
                        val x = { hz: Double -> (log10(hz / 20) / 3).toFloat() * size.width }; val y = { db: Double -> (0.5 - db / 30).toFloat().coerceIn(0f, 1f) * size.height }
                        fun line(v: (Int) -> Double) = Path().apply { f.indices.forEach { i -> if (i == 0) moveTo(x(f[i]), y(v(i))) else lineTo(x(f[i]), y(v(i))) } }
                        listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0).forEach { hz -> drawLine(p.grid, Offset(x(hz), 0f), Offset(x(hz), size.height), 1f) }
                        listOf(12.0, 6.0, 0.0, -6.0, -12.0).forEach { db -> drawLine(if (db == 0.0) p.gridZero else p.grid, Offset(0f, y(db)), Offset(size.width, y(db)), 1f) }
                        // Measured is the faint line, the prediction the bright one (second review P2-3)
                        // lines of 2 dp or more, at 3:1 or more in both themes (DATA-28, COL-18); dotted = before (measured), dashed =
                        // target, solid = the prediction (DATA-29, recorded in DESIGN.md)
                        drawPath(line { m[it] - off }, p.muted, style = resultStroke(1))
                        drawPath(line { AutoEq.target(f[it], a.target) }, p.text2, style = resultStroke(2))
                        drawPath(line { m[it] - off + Eq.curveDb(r, f[it]) }, p.text1, alpha = reveal.value, style = Stroke(3.dp.toPx()))
                    }
                }
                // direct labels at the right end of the two broken lines, so no key is needed to read them (DATA-29), in the gutter at the right of the well
                if (f != null && m != null && r != null && f.isNotEmpty()) {
                    val d = androidx.compose.ui.platform.LocalDensity.current; val fk = fsk()
                    fun yAt(db: Double) = ((0.5 - db / 30).coerceIn(0.0, 1.0) * hPx).toInt()
                    val last = f.lastIndex
                    listOf("Before" to yAt(m[last] - off), "Target" to yAt(AutoEq.target(f[last], a.target))).sortedBy { it.second }.let { two ->
                        // two labels never overlap: the lower one moves down by a line when they are close
                        val gap = with(d) { (22.dp * fsk()).roundToPx() }
                        val ys = listOf(two[0].second, maxOf(two[1].second, two[0].second + gap))
                        two.forEachIndexed { i, (l, _) ->
                            Txt(l, T.cap, p.text2, maxLines = 1, modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(constraints.maxWidth + with(d) { S.related.roundToPx() }, (ys[i] - with(d) { (10.dp * fk).roundToPx() }).coerceIn(0, (hPx - with(d) { (20.dp * fk).roundToPx() }).toInt().coerceAtLeast(0))) }
                                .clip(RoundedCornerShape(Rad.r1)).background(p.well).padding(horizontal = S.tight).clearAndSetSemantics {})
                        }
                    }
                }
                }
                }
            }
        }
    }
}

/** Why the Review step is off before a result (COMP-06): said under the Review step. */
private const val REVIEW_WHY = "Measure first"
/** Why the Measure step is off before the level is right (J4, COMP-06): said under the Measure step. */
const val LEVEL_WHY = "Set the level first"
/** The Level step's instruction, the noise first (J4). */
const val LEVEL_NOTE = "Play pink noise, then turn the volume up until the bar is between the marks."
/** Why Measure is off on the Level step, or null when it is on (J4, COMP-06). */
fun measureWhy(a: com.soundstage.dsp.state.AutoTune): String? = when {
    a.levelOk && !a.micDead -> null
    !a.noise -> "Play pink noise first"
    a.levelPct < 0 -> "No signal from the microphone"
    else -> "Bring the bar between the marks"
}

/** A button and a line under it as wide as the button (J4: the reason under Measure). */
@Composable
private fun UnderButton(button: @Composable () -> Unit, under: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout({ button(); under() }) { ms, c ->
        val b = ms[0].measure(c.copy(minWidth = 0)); val u = ms[1].measure(androidx.compose.ui.unit.Constraints(minWidth = b.width, maxWidth = b.width))
        layout(b.width, b.height + u.height + S.tight.roundToPx()) { b.place(0, 0); u.place(0, b.height + S.tight.roundToPx()) }
    }
}

/**
 * The calibration of the USB measurement microphone (J4): on the Microphone step, before the first measurement, and on
 * Review. The active file is named and can be removed; it is used with the USB microphone only (audit P3).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Calibration(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current; val a = s.auto
    // the button goes under the name when they do not fit on one line (A11Y-13)
    androidx.compose.foundation.layout.FlowRow(verticalArrangement = Arrangement.spacedBy(S.related), horizontalArrangement = Arrangement.spacedBy(S.inset)) {
        if (a.calibrationName == null) Pill("Load calibration file") { host.pickCalibrationFile() }
        // a normal state is plain text, no mark (CALM-31)
        else { Txt("Calibration: ${a.calibrationName}", T.capMedium, if (a.usbMic) p.text1 else p.muted, modifier = Modifier.align(Alignment.CenterVertically)); Pill("Remove") { c.removeCalibration() } }
    }
    if (a.calibrationName != null && !a.usbMic) Note("The calibration file is used with the USB microphone only.")
}

/** Before the Android request for the microphone, at the button that brings it (PLAT-26). */
const val AUTO_LEAD = "5 positions, about 4\u00A0minutes. You need a USB measurement microphone."
/** The cause and the fix when no microphone can measure (DESIGN.md 10.24). */
fun micDeadText(a: com.soundstage.dsp.state.AutoTune) = if (a.usbMic) Msg.MIC_USB_MISSING else Msg.MIC_INT_DEAD
/** The result of the head-unit microphone level check, with its time (TELL-67). */
fun intMicSub(a: com.soundstage.dsp.state.AutoTune, granted: Boolean): String {
    val at = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ENGLISH).format(java.util.Date(a.intCheckedAt))
    return when (a.intSilent) { true -> "No sound in the level check at $at"; false -> "Sound in the level check at $at"
        null -> if (granted) "Checking the level" else "Not checked: the microphone is not allowed yet" }
}
const val MIC_ASK = "Set the level opens the Android request for the microphone. The app uses it to measure the sound in the car."

/**
 * The Measure step's heading: the state the button does not say. Waiting for the driver: "2 of 5 measured" (the button
 * says "Measure position 3"); while a position is measured: "Measuring position 3 of 5" (review 2026-12-12: the heading
 * said "Measuring" while the app waited).
 */
fun measureHeading(done: Int, measuring: Boolean, waiting: Boolean, paused: Boolean = false): String = when {
    done >= 5 -> "All 5 measured"
    paused -> "Paused: $done of 5 measured"
    measuring && !waiting -> "Measuring position ${done + 1} of 5"
    else -> "$done of 5 measured"
}

/** The change of the error in words, without a sign to read the wrong way: "2.1 dB less error" (DATA-49; review 2026-12-12). */
fun errorChange(diff: Double): String = when {
    kotlin.math.abs(diff) < 0.05 -> "No change in error"
    diff < 0 -> "${db(-diff, false)} less error"
    else -> "${db(diff, false)} more error"
}

/** The right gutter of the result plot, for the direct labels at the line ends (DATA-29). */
private val RESULT_END = 72.dp

/**
 * The line of the result plot by kind: 0 the prediction (solid, 3 dp), 1 before (measured; dots: a round cap on a
 * zero-length dash), 2 the target (12 dp dashes). The key draws its swatches with the same strokes (DATA-29).
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.resultStroke(kind: Int): Stroke = when (kind) {
    1 -> Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.01f, 5.dp.toPx())))
    2 -> Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12.dp.toPx() / 2, 6.dp.toPx() / 2)))
    else -> Stroke(3.dp.toPx())
}

/** The marks of the level bar: "55%" and "77%", each centred under its band edge (DATA-42, DATA-01). */
@Composable
private fun LevelMarks(marks: List<Int>) {
    val p = LocalPal.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(S.section * fsk())) {
        val wPx = constraints.maxWidth
        marks.forEach { m -> Txt(pct(m), T.cap.num(), p.muted, maxLines = 1, modifier = Modifier.layout { me, c ->
            val pl = me.measure(c.copy(minWidth = 0)); layout(pl.width, pl.height) { pl.place((wPx * m / 100 - pl.width / 2).coerceIn(0, (wPx - pl.width).coerceAtLeast(0)), 0) } }) }
    }
}

/** A progress bar of [fraction] (0 to 1) in text 2 on the track, with its spoken name and value (STATE-05). */
@Composable
fun ProgressBar(fraction: Float, name: String, value: String) {
    val p = LocalPal.current
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.track)
        .semantics { contentDescription = name; stateDescription = value; progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f) }) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(p.text2))
    }
}

/** A running check: "Step 3 of 8", the bar and "About 2 minutes left", in minutes only (STATE-05). */
@Composable
fun CheckProgress(pr: com.soundstage.dsp.state.Progress?, name: String) {
    if (pr == null) return
    val p = LocalPal.current
    // the minutes are worked out again every 10 s, not at the data rate
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(pr.step) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(10_000) } }
    Column(verticalArrangement = Arrangement.spacedBy(S.tight)) {
        Row(Modifier.fillMaxWidth()) { Txt(stepText(pr), T.capMedium.num(), p.text1, modifier = Modifier.weight(1f)); Txt(leftText(pr, now), T.cap.num(), p.text2) }
        ProgressBar(pr.fraction, name, stepText(pr))
    }
}

/**
 * A live value that the head unit or the GPS changes: a neutral cue (the selected fill) behind it after each change
 * (DATA-55). It holds 1.1 s, then fades with age over 400 ms on ease-out (DATA-40); with reduced motion it holds 1.5 s and
 * goes at once (no cue animation).
 */
fun Modifier.changeHighlight(value: Any?): Modifier = this.composed {
    val p = LocalPal.current; val reduced = LocalReduced.current
    var last by remember { mutableStateOf(value) }
    val a = remember { Animatable(0f) }
    LaunchedEffect(value) { if (value != last) { last = value; a.snapTo(1f)
        if (reduced) { kotlinx.coroutines.delay(1500); a.snapTo(0f) }
        else { kotlinx.coroutines.delay(Motion.cueHold); a.animateTo(0f, tween(Motion.cueFade, easing = Motion.easeOut)) } } }
    Modifier.clip(RoundedCornerShape(Rad.r1)).drawBehind { if (a.value > 0f) drawRect(p.selFill.copy(alpha = a.value)) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.FxScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current; val fx = s.fx
    // Basic hides Media effects (NAV-11): a tab saved in Full shows as Loudness and bass
    val tab = if (!s.full && s.fxTab == Controller.FX_MEDIA_TAB) 0 else s.fxTab
    // where the header has no room, a message takes the free end of the tab row (LAYOUT-14, owner 2026-12-13)
    MessageBeside(c, s) { Seg(listOf("Loudness and bass", "Road noise", "Volume chain", "Media effects").let { if (s.full) it else it.dropLast(1) }, tab, { c.setTab(Screen.FX, it) }, name = "Loudness", tabs = true) }
    // Basic hides the Media effects tab: each effect that is on says so here, with the way to it (review 2026-12-13, J7)
    val exactOnChip = s.exact && s.chipWritable
    val hiddenOn = if (s.full) emptyList() else listOfNotNull(if (fx.exactMedia && !exactOnChip) "Media gain correction" else null, if (fx.limiter) "Limiter" else null,
        if (fx.compressor) "Night compressor" else null)
    if (hiddenOn.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
        Box(Modifier.weight(1f, false)) { Status(Mark.NONE, "Media effects on: ${hiddenOn.joinToString(", ")}.") }
        Pill("Show in Full view") { c.setFull(true); c.setTab(Screen.FX, Controller.FX_MEDIA_TAB) } }
    Row(Modifier.weight(1f).fillMaxWidth()) {
        when (tab) {
            0 -> {
                // each region scrolls when a large font size makes it taller than the pane (A11Y-13)
                ScrollPane(Modifier.weight(1f).padding(vertical = S.related), rememberScrollState()) {
                    // the chip's own report decides Off or Chip (audit P1); App is the app's loudness with the chip loudness off
                    val loudIdx = when { fx.loudMode == "app" -> 2; fx.chipLoudness == null -> -1; fx.chipLoudness -> 1; else -> 0 }
                    ListRow(true) { Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) { Txt("Loudness"); Toggletip("loud", LOUD_TIP, name = "About loudness") }; if (loudIdx < 0) Txt(NOT_READ_WHY, T.cap, p.muted) }
                        Seg(listOf("Off", "Sound chip", "App"), loudIdx, { c.setLoudMode(listOf("off", "chip", "app")[it]) }, name = "Loudness") }
                    // the consequence first (COPY-60); counted per appearance (STATE-50)
                    val twice = fx.loudMode == "app" && fx.chipLoudness == true
                    CountShown(c, "W19", twice)
                    // "Used with …" once, under the first row of the group (TELL-48); its room stays, and the caution comes after
                    // the last row, so no stepper moves when the mode changes (review 2026-12-13)
                    StepperRow("Loudness amount", pct(fx.loudAmt), sub = if (fx.loudMode == "app") null else "Used with Loudness: App", enabled = fx.loudMode == "app", reserveSub = true, onDec = { c.setLoud(amount = fx.loudAmt - 10) }, onInc = { c.setLoud(amount = fx.loudAmt + 10) })
                    StepperRow("Flat at head-unit volume", "${fx.refVol}", sub = "Louder than this: no loudness", enabled = fx.loudMode == "app", onDec = { c.setLoud(refVol = fx.refVol - 1) }, onInc = { c.setLoud(refVol = fx.refVol + 1) })
                    if (twice) Box(Modifier.padding(vertical = S.related)) { Status(Mark.CAUTION, "The bass rises twice: the sound chip loudness is also on. Choose App again.") }
                }
                Box(Modifier.padding(horizontal = S.section)) { Hairline(true) }
                ScrollPane(Modifier.weight(1f).padding(vertical = S.related), rememberScrollState()) {
                    val freqs = listOf("Full range", "54\u00A0Hz", "68\u00A0Hz", "86\u00A0Hz", "108\u00A0Hz", "134\u00A0Hz", "172\u00A0Hz", "214\u00A0Hz")
                    if (fx.p2bOn == null) ListRow(true) { Column(Modifier.weight(1f)) { Txt("Bass enhance"); Txt(NOT_READ_WHY, T.cap, p.muted) }; Status(Mark.NONE, "Not read") }
                    else SwitchRow("Bass enhance", fx.p2bOn, first = true) { c.setP2b(on = it) }
                    val on = fx.p2bOn == true; val hk = s.amp == "hk"
                    // with the HK amp only the front pair is heard: one gain, no rear row (audit P6)
                    // one dB formatter: zero has no sign (DATA-03)
                    StepperRow(if (hk) "Gain" else "Front gain", if (fx.p2bGainF < 0) "Not read" else com.soundstage.dsp.state.fmtDb(fx.p2bGainF), sub = if (on) null else "Used with Bass enhance on", enabled = on && fx.p2bGainF >= 0, reserveSub = true, onDec = { c.setP2b(gainF = fx.p2bGainF - 1) }, onInc = { c.setP2b(gainF = fx.p2bGainF + 1) })
                    if (!hk) StepperRow("Rear gain", if (fx.p2bGainR < 0) "Not read" else com.soundstage.dsp.state.fmtDb(fx.p2bGainR), enabled = on && fx.p2bGainR >= 0, onDec = { c.setP2b(gainR = fx.p2bGainR - 1) }, onInc = { c.setP2b(gainR = fx.p2bGainR + 1) })
                    StepperRow("Frequency", if (fx.p2bFreq < 0) "Not read" else freqs[fx.p2bFreq.coerceIn(0, 7)], enabled = on && fx.p2bFreq >= 0, onDec = { c.setP2b(freq = fx.p2bFreq - 1) }, onInc = { c.setP2b(freq = fx.p2bFreq + 1) })
                }
            }
            // one region at most 720 dp wide, so a label and its control stay close (audit P22)
            1 -> ScrollPane(Modifier.widthIn(max = W.form * fsk()).padding(vertical = S.related), LocalMemory.current.fxScroll[1]) {
                // no location: the row offers "Allow location" and the switch stays off; the switch never asks (COMP-31)
                val located = host.locationAllowed()
                SwitchRow("Road-noise compensation", fx.roadOn && located, first = true, enabled = located || fx.roadOn,
                    // one line before the Android request says why it comes; after 2 refusals, Android's app page (PLAT-26)
                    sub = if (located || s.locRefusals > 0) null else ({ Txt("Android asks for the location. Only the speed is used.", T.cap, p.muted) }),
                    extra = if (located) null else ({ if (s.locRefusals >= 2) Pill("Open app settings") { host.openAppSettings() } else Pill("Allow location") { host.askLocationPermission { c.setRoad(on = true) } } })) { c.setRoad(on = it) }
                // "Used with …" once, under the first row of the group (TELL-48); its room stays (review 2026-12-13)
                StepperRow("Boost amount", pct(fx.roadAmt), sub = if (fx.roadOn) null else "Used with Road-noise compensation on", enabled = fx.roadOn, reserveSub = true, onDec = { c.setRoad(amount = fx.roadAmt - 10) }, onInc = { c.setRoad(amount = fx.roadAmt + 10) })
                StepperRow("Maximum boost", com.soundstage.dsp.state.fmtDb(fx.roadMax), enabled = fx.roadOn, onDec = { c.setRoad(max = fx.roadMax - 1) }, onInc = { c.setRoad(max = fx.roadMax + 1) })
                // the head unit's own speed volume sits here, next to the caution about it (design; audit P14)
                StepperRow("Stock speed volume", when { fx.speedVol < 0 -> "Not read"; fx.speedVol == 0 -> "Off"; else -> "${fx.speedVol} of 10" }, enabled = fx.speedVol >= 0,
                    onDec = { c.setSpeedVol(fx.speedVol - 1) }, onInc = { c.setSpeedVol(fx.speedVol + 1) })
                // the status lines come after the last row, so no stepper moves when the switch changes (review 2026-12-13); a
                // refusal (location or GPS) shows also while the switch is off
                if (!fx.roadOn && fx.speedNote != null) Box(Modifier.padding(top = S.related)) { Status(Mark.CAUTION, fx.speedNote) }
                if (fx.roadOn && fx.speedNote != null) Box(Modifier.padding(top = S.related)) { Status(Mark.CAUTION, fx.speedNote) }
                else if (fx.roadOn && fx.speedKmh == null) Box(Modifier.padding(top = S.related)) { Status(Mark.WAIT, "Waiting for the GPS speed") }
                // the live value in its own row, with Hold (DATA-54): held, it says since when and how many changes it hides
                RoadNow(c, s)
                // the consequence first (COPY-60); counted per appearance (STATE-50)
                CountShown(c, "W20", fx.roadOn && fx.speedVol > 0)
                if (fx.roadOn && fx.speedVol > 0) Box(Modifier.padding(top = S.related)) { Status(Mark.CAUTION, "The bass rises twice with speed: the stock speed volume is also on.") }
            }
            2 -> {
                val v = s.vcheck
                // the check heard the whole chain: after it each stage has its own fix line and action (J7)
                val clips = v.done && v.clipAbove != null
                ScrollPane(Modifier.weight(1f).padding(vertical = S.related), LocalMemory.current.fxScroll[2]) {
                    // the sub line says what is normal; a value below it gets a caution (second review P2-1)
                    val (mv, mmax) = s.volume.media
                    // "the car network (CAN)" in full once (COPY-02); the HK amp volume is set in Speakers, HK amp (J7, COPY-30)
                    listOf(Triple("Android media stream", "Held at maximum by the head-unit service", if (mv < 0) "Not read" else "$mv of $mmax"),
                        Triple("Head-unit volume", "Steering wheel and quick settings, 0 to 36", if (s.volume.huVol >= 0) "${s.volume.huVol} of 36" else "Not read"),
                        Triple("Volume offset", "Settings, then Sound, then Volume", if (s.volume.offsetUi >= 0) pct(s.volume.offsetUi) else "Not read"),
                        Triple("Harman Kardon (HK) amp volume", "Speakers, HK amp, over the car network (CAN), 0 to 63", if (s.hk.vol >= 0) "${s.hk.vol} of 63" else "Not read")).forEachIndexed { i, (l, sub, value) ->
                        ListRow(i == 0) {
                            Box(Modifier.size(28.dp).clip(CircleShape).background(p.selFill), contentAlignment = Alignment.Center) { Txt("${i + 1}", T.capStrong) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.tight)) { Txt(l); Txt(sub, T.cap, p.muted)
                                // one fix line per stage, its room kept (J7)
                                if (i > 0) Box { Unseen { Txt("Apply 100%: volume 36 becomes as loud as volume 36 was.", T.cap) }; stageFix(i, v, s)?.let { Txt(it, T.cap, p.text2) } }
                                // the bordered button: a quiet text button is only for toolbars (COMP-02); a path has a button to it (COPY-30)
                                if (i == 2) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                                    ApplyOffset(c, v); Pill("Open sound settings") { host.openSoundSettings() } }
                                if (i == 3) Pill("Open HK amp") { c.setTab(Screen.SPEAKERS, 2); c.go(Screen.SPEAKERS) } }
                            // the heading size, so the view keeps to 3 text sizes: 15, 18, 22 (LAYOUT-09); the head unit changes these
                            // values: a neutral cue on each change that fades with age (DATA-55, DATA-40); never cut (DATA-45)
                            Txt(value, T.head.num(), if (value == "Not read" || LocalHold.current != null) p.muted else p.text1, cut = false,
                                modifier = Modifier.changeHighlight(value).padding(horizontal = S.tight))
                        }
                    }
                    CountShown(c, "W26", mv in 0 until mmax)
                    if (mv in 0 until mmax) Box(Modifier.padding(top = S.related)) { Status(Mark.CAUTION, "All app sound is quieter: the media stream is not at maximum.") }
                }
                Box(Modifier.padding(horizontal = S.section)) { Hairline(true) }
                Column(Modifier.width(W.pane).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.inset)) {
                    Txt("Find where the sound distorts", T.head)
                    // the USB microphone need first, before any dialog (J7, STATE-43)
                    if (!v.done && !v.running) Note("Needs the USB microphone. Plays a low tone at the 4 volumes below for about 1\u00A0minute, then sets the volume back to " +
                        (if (s.volume.huVol >= 0) "${s.volume.huVol}." else "where it was."))
                    // a normal result is plain text; only a caution has its mark (CALM-31)
                    Column { (v.rows.ifEmpty { com.soundstage.dsp.state.Controller.VOLS.map { com.soundstage.dsp.state.CheckRow("Volume $it", "Not measured", Mark.NONE) } }).forEachIndexed { i, r ->
                        LabelRow(r.label, i == 0) { StateText(r.mark, r.value) } } }
                    // while it runs: the step, a bar and the minutes left (STATE-05)
                    if (v.running) CheckProgress(v.progress, "Volume check progress")
                    v.error?.let { Status(Mark.CAUTION, it) }
                    if (v.done) {
                        // an acoustic test hears the whole chain: it says what it can tell and what it cannot (J7, audit P12)
                        Note(volumeResult(v))
                        if (v.sending || v.restoring) Status(Mark.WAIT, "Sending the offset")
                        CountShown(c, "W27", v.sendFailed)
                        if (v.sendFailed) { Status(Mark.CAUTION, "The head unit did not confirm the offset. Look in Settings, then Sound, then Volume.")
                            Pill("Open sound settings") { host.openSoundSettings() } }
                    }
                    Spacer(Modifier.weight(1f))
                    // the row at the left of the pane, the primary first in it (LAYOUT-24); without the question, the caution
                    // stays at the button (CALM-10)
                    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                        when {
                            v.running -> Pill("Stop", alt = "Run volume check") { c.stopRun() }
                            !v.done -> { Pill("Run volume check", primary = true) { c.requestVolumeCheck() }
                                if (s.skipVolumeWarning) Box(Modifier.align(Alignment.CenterVertically)) { Status(Mark.CAUTION, "Sound source does not come back", label = true) } }
                            // a new measure needs no Restore first (review 2026-12-13)
                            else -> Pill("Check again", primary = !clips) { c.requestVolumeCheck() }
                        }
                    }
                }
            }
            else -> ScrollPane(Modifier.widthIn(max = W.form * fsk()).padding(vertical = S.related), LocalMemory.current.fxScroll[3]) {
                if (fx.effectsAvailable == false) Box(Modifier.padding(bottom = S.related)) { Status(Mark.CAUTION, "The effects do nothing on this head unit: Android refused them on the output.") }
                // the whole row is the switch's target (COMP-42)
                val exactOn = s.exact && s.chipWritable
                SwitchRow("Media gain correction", fx.exactMedia && !exactOn, first = true, enabled = !exactOn,
                    sub = if (exactOn) ({ Txt("Not needed: exact filters are on the sound chip", T.cap, p.muted) }) else null) { c.setExactMedia(it) }
                SwitchRow("Limiter at −1\u00A0dB full scale (dBFS)", fx.limiter) { c.setEffect(limiter = it) }
                SwitchRow("Night compressor", fx.compressor) { c.setEffect(compressor = it) }
            }
        }
    }
}

/** The auto-tune result in words: the errors, then each band as a row of a table (A11Y-18, DATA-32). */
fun resultSummary(a: com.soundstage.dsp.state.AutoTune): String {
    val r = a.result ?: return "Auto-tune result: not measured yet"
    return "Auto-tune result, ${measuredText(a.measuredAt).replaceFirstChar { it.lowercase() }}: error before ±${num(a.errBefore, 1)}\u00A0dB, predicted error after ±${num(a.errAfter, 1)}\u00A0dB. " +
        "${r.size} ${if (r.size == 1) "band" else "bands"}. " + r.mapIndexed { i, b -> bandName(i, b) }.joinToString(". ")
}

/** Axis labels of the auto-tune result, outside the well (the same scale as Tune: 20 Hz–20 kHz, ±15 dB). */
@Composable
private fun ResultAxes(wPx: Float, hPx: Float) {
    val p = LocalPal.current; val d = androidx.compose.ui.platform.LocalDensity.current; val k = fsk()
    listOf(12, 6, 0, -6, -12).forEach { db ->
        val y = ((0.5 - db / 30.0) * hPx).toInt()
        Txt(if (db == 12) "+12\u00A0dB" else if (db == 0) "0" else sgn(db.toDouble(), 0), T.cap.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), p.muted, maxLines = 1,
            modifier = Modifier.width((S.axisGutter - S.tight) * k).offset { androidx.compose.ui.unit.IntOffset(with(d) { -(S.axisGutter * k).roundToPx() }, y - with(d) { (10.dp * k).roundToPx() }) })
    }
    // 10k and 20k are a tenth of the width apart: at a very large font size only 20k is labelled, so no two overlap
    val axis = if (large()) listOf(20.0, 100.0, 1000.0, 20_000.0) else listOf(20.0, 100.0, 1000.0, 10_000.0, 20_000.0)
    axis.forEachIndexed { i, f ->
        val lw = with(d) { (56.dp * fsk()).roundToPx() }; val x = ((log10(f / 20) / 3) * wPx).toInt()
        val left = when (i) { 0 -> x; axis.lastIndex -> x - lw; else -> x - lw / 2 }
        Txt(if (i == 0) "20\u00A0Hz" else fmtF(f), T.cap.copy(textAlign = when (i) { 0 -> androidx.compose.ui.text.style.TextAlign.Start; axis.lastIndex -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Center }),
            p.muted, maxLines = 1, modifier = Modifier.width(56.dp * fsk()).offset { androidx.compose.ui.unit.IntOffset(left, hPx.toInt() + with(d) { 4.dp.roundToPx() }) })
    }
}

/** The microphone was refused: said at the cause, with the way to ask again; after 2 refusals Android's app page (PLAT-26). */
@Composable
fun MicRefused(c: Controller, s: UiState, host: Host) {
    CountShown(c, "W22", s.micRefusals > 0)
    if (s.micRefusals == 0) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
        Status(Mark.CAUTION, "Microphone not allowed: nothing can be measured.")
        if (s.micRefusals >= 2) Pill("Open app settings") { host.openAppSettings() }
        else Pill("Ask again") { host.askMicPermission { c.micAllowed() } }
    }
}

/**
 * The volume check result in 3 sentences at most (J7, TELL-67): the whole chain clips above volume N, the check cannot tell
 * which stage, the stages to lower; after Apply, the new state (calculated).
 */
fun volumeResult(v: com.soundstage.dsp.state.VolumeCheck): String = when {
    v.clipAbove == null -> "No clipping up to volume 36, measured at 4 volumes."
    v.applied && v.sugOffset != null -> "Applied: the offset is ${pct(v.sugOffset)}. No clipping up to volume 36 (calculated)."
    else -> "The whole chain clips above volume ${v.clipAbove}. The check cannot tell which stage. Lower one of the stages 2 to 4."
}

/** The fix line of volume stage [i] (2 head-unit volume, 3 volume offset, 4 HK amp volume) after the check (J7). */
fun stageFix(i: Int, v: com.soundstage.dsp.state.VolumeCheck, s: UiState): String? {
    val clips = v.done && v.clipAbove != null
    return when (i) {
        1 -> if (clips) "Keep it at ${v.clipAbove} or less." else null
        2 -> when {
            v.applied && v.sugOffset != null -> "Applied: no clipping up to volume 36 (calculated)."
            clips && v.sugOffset != null -> "Apply ${pct(v.sugOffset)}: volume 36 becomes as loud as volume ${v.clipAbove} was."
            !v.done -> "Run the volume check first."
            else -> null
        }
        3 -> if (clips) "Lower it in Speakers, HK amp." else null
        else -> null
    }
}

/**
 * Apply the new volume offset (STATE-51): a second tap within 5 s applies, the first one names the value; then Restore. One
 * width for the 3 labels, so nothing beside it moves. Off before the check, with the fix line saying why (COMP-06).
 */
@Composable
private fun ApplyOffset(c: Controller, v: com.soundstage.dsp.state.VolumeCheck) {
    val o = v.sugOffset
    var armed by remember(o) { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { c.warningShown("W04"); kotlinx.coroutines.delay(5000); armed = false } }
    val restore = v.before?.first?.takeIf { it >= 0 }?.let { b -> "Restore ${pct(b)}" + if (v.beforeAt > 0) " from " + java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(v.beforeAt)) else "" }
    val alts = listOfNotNull("Apply this offset", "Apply offset ${pct(o ?: 100)}?", restore)
    when {
        v.applied && restore != null -> Pill(restore, alts = alts, enabled = !v.restoring) { c.restoreVolume() }
        o != null && v.done && v.clipAbove != null && !v.applied -> Pill(if (armed) "Apply offset ${pct(o)}?" else "Apply this offset", alts = alts, primary = true, enabled = !v.sending) {
            if (armed) { c.warningOverridden("W04"); c.applyVolumeSuggestion() } else armed = true }
        else -> Pill("Apply this offset", alts = alts, enabled = false) {}
    }
}

/**
 * Road noise now (DATA-54): the live value "62 km/h, boost +1.6 dB" with "Live", or held with its time and the changes not
 * shown; Hold and Resume keep one width. Off: "Off", Hold off.
 */
@Composable
private fun RoadNow(c: Controller, s: UiState) {
    val p = LocalPal.current; val fx = s.fx
    val live = fx.roadOn && fx.speedKmh != null
    val nowText = if (live) "${num(fx.speedKmh ?: 0.0)}\u00A0km/h, boost ${db(fx.roadBoost())}" else "Off"
    val held = remember(s.roadHeldAt) { nowText }
    ListRow(minHeight = S.rowTwo) {
        Column(Modifier.weight(1f)) { Txt("Now", T.label)
            if (live) Txt(if (s.roadHold) "Held at ${clock(s.roadHeldAt)}" + (if (s.roadHidden > 0) ", ${s.roadHidden} ${if (s.roadHidden == 1) "change" else "changes"} not shown" else "") else "Live", T.cap.num(), p.text2) }
        // the value changes with the GPS: a neutral cue that fades with age (DATA-55, DATA-40)
        Txt(if (s.roadHold && live) held else nowText, T.bodyStrong.num(), if (live) p.text1 else p.muted, cut = false, modifier = Modifier.changeHighlight(if (s.roadHold) held else nowText).padding(horizontal = S.tight))
        Pill(if (s.roadHold) "Resume" else "Hold", alt = "Resume", enabled = live, modifier = Modifier.semantics { stateDescription = if (s.roadHold) "Held" else "Live" }) { c.setRoadHold(!s.roadHold) }
    }
}
