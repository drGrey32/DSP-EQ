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
import com.soundstage.dsp.dsp.Room
import com.soundstage.dsp.dsp.RoomMath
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
import com.soundstage.dsp.state.Adv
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
import kotlin.math.roundToInt

/**
 * Auto-tune in its page sheet (DESIGN.md 10.29.2, 10.29.4): the 4 steps under the sheet's bar; the step's primary is in the
 * bar. Close stops a run (J4: the positions are kept and the stop is said on return).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.AutoSheet(c: Controller, s: UiState, host: Host, live: Boolean) {
    // a page pushed inside the sheet: Back, its title, its primary (DESIGN.md 10.30; no sheet over a sheet)
    when (s.autoPage) { "check" -> { MicCheckPage(c, s, host, live); return }; "calibration" -> { CalMakerPage(c, s, host, live); return } }
    val p = LocalPal.current; val a = s.auto
    val primary: (@Composable () -> Unit)? = when (a.step) {
        // the verb names the step (COPY-04); the microphone is asked for on this tap (NAV-26)
        0 -> ({ Pill("Set the level", primary = true, enabled = !a.micDead && live) { host.askMicPermission { c.micAllowed(); c.autoStep(1) } } })
        // on once the level has been between the marks (review 2026-12-12)
        1 -> ({ Pill("Measure", primary = true, enabled = a.levelOk && !a.micDead && live) { host.askMicPermission { c.autoStep(2) } } })
        // the driver says when the microphone is in place (STATE-39); off while paused (J4)
        2 -> when { a.measuring && a.waitingNext -> ({ Pill("Measure position ${a.positionsDone + 1}", primary = true, enabled = a.paused == null && live) { c.nextPosition() } })
            a.measuring -> null
            else -> ({ Pill(if (a.positionsDone in 1..4) "Measure position ${a.positionsDone + 1}" else "Start measurement", primary = true, enabled = !a.micDead && live) { c.measurePositions() } }) }
        // one verb for one action: "Save and load" (J4); after the save the result says where it went, no second save
        else -> if (a.result != null && a.savedAs == null) ({ Pill("Save and load", primary = true, enabled = live) { c.dialog(Dialog.SaveAs(c.autoName(), a.result, false)) } }) else null
    }
    SheetBar(c, s, "Auto-tune", { if (live) c.closeSheet() }, primary)
    // the steps: a capsule track like the segmented control, 44 dp steps in its 48 dp (SPACE-01)
    Row(Modifier.fillMaxWidth().clip(Capsule).background(p.control).padding(horizontal = S.tight, vertical = S.segInset), horizontalArrangement = Arrangement.spacedBy(S.tight)) {
        listOf("Microphone", "Level", "Measure", "Review").forEachIndexed { i, l ->
            val cur = a.step == i; val done = a.step > i
            // with no microphone that can measure, Level and Measure stay off from the first step (review 2026-12-12); the
            // Measure step obeys the same level gate as the Measure button (J4, NAV-01)
            val open = (i <= 2 || a.result != null) && !(i in 1..2 && a.micDead && a.positionsDone == 0) && (i != 2 || Controller.measureOpen(a))
            Row(Modifier.weight(1f).heightIn(min = S.hSeg).focusRing(S.hSeg / 2).clip(Capsule).background(if (cur) p.selFill else androidx.compose.ui.graphics.Color.Transparent)
                .semantics(mergeDescendants = true) { selected = cur; if (!open) { disabled(); stateDescription = if (i == 2) LEVEL_WHY else REVIEW_WHY } }
                // steps 2 and 3 use the microphone: ask for it here too, not only from the bar's button
                .tap(enabled = open && live, ground = if (cur) Ground.RAISED else Ground.CONTROL) { if (i in 1..2) host.askMicPermission { c.autoStep(i) } else c.autoStep(i) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(if (cur) p.control else p.selFill), contentAlignment = Alignment.Center) {
                    if (done) Icon(Ic.check, p.text1, 20.dp) else Txt("${i + 1}", T.capStrong)
                }
                Spacer(Modifier.width(S.related)); Txt(l, T.capMedium.trim(), if (cur) p.text1 else if (done || open) p.text2 else p.muted)
            }
        }
    }
    Spacer(Modifier.height(S.inset))
    a.error?.let { Box(Modifier.padding(bottom = S.related)) { Status(Mark.CAUTION, it) } }
    MicRefused(c, s, host)
    Row(Modifier.weight(1f).fillMaxWidth().padding(bottom = S.group)) {
        when (a.step) {
            // one decision on the first step: the microphone; the target curve and the calibration file are chosen on Review,
            // where they change the result at once (A11Y-32)
            0 -> Column(Modifier.fillMaxSize().verticalScroll(LocalMemory.current.autoScroll), verticalArrangement = Arrangement.spacedBy(S.section)) {
                // the result of a real check under each microphone (TELL-67)
                androidx.compose.runtime.LaunchedEffect(s.micGranted) { c.refreshMics(); c.checkHeadUnitMic() }
                // what the run takes, under the choice (A11Y-32)
                RadioGroup("Microphone", lead = AUTO_LEAD) {
                    RadioRow("USB measurement microphone", a.usbMic, true, sub = if (a.usbPresent) "Connected" else "Not connected") { c.setMic(true) }
                    RadioRow("Head-unit microphone", !a.usbMic, false, sub = intMicSub(a, s.micGranted)) { c.setMic(false) } }
                // no microphone that can measure: the cause and the fix; the test facts closed in a toggletip (CALM-12)
                if (a.micDead) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                    Box(Modifier.weight(1f, false)) { Status(Mark.CAUTION, micDeadText(a)) }
                    if (!a.usbMic) Toggletip("mic", Msg.MIC_DETAILS, link = "Details") }
                // one line before the Android request says why it comes (PLAT-26); the request comes with Set the level
                // know the microphone before Auto-tune, and calibrate it from a reference (DESIGN.md 10.30)
                Section {
                    val v = s.micCheck.result?.let { r -> "${r.verdict.second}, ${com.soundstage.dsp.state.dayTime(r.at)}" } ?: "Not checked"
                    GroupRow("Check microphone", value = v, chevron = true, name = "Check microphone: $v", onClick = { c.openAutoPage("check") })
                    GroupRow("Make calibration file", value = a.calibrationName ?: "None", chevron = true, name = "Make calibration file: ${a.calibrationName ?: "None"}",
                        onClick = { c.openAutoPage("calibration") })
                }
                // the calibration of the USB microphone can be loaded before the first measurement (J4)
                Calibration(c, s, host)
            }
            1 -> Column(Modifier.fillMaxSize().verticalScroll(LocalMemory.current.autoScroll), verticalArrangement = Arrangement.spacedBy(S.section)) {
                // the consequence, then one instruction per sentence (COPY-01, COPY-60)
                Status(Mark.CAUTION, "The radio or Bluetooth source does not come back by itself. Start it again after the measurement.")
                Note(LEVEL_NOTE)
                // the target is drawn as a band (55–77%); the level bar is narrower than the band (DATA-43); a data meter in
                // text 2, not the accent (COL-01, COL-25)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.tight)) {
                        Box(Modifier.fillMaxWidth().height(24.dp).semantics { contentDescription = "Measurement level"; stateDescription = if (a.levelPct < 0) "Not measured yet" else "${pct(a.levelPct)}, target 55 to ${pct(77)}" + if (a.levelHold) ", held" else ""
                            progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(a.levelPct.coerceAtLeast(0).toFloat(), 0f..100f) }) {
                            Box(Modifier.fillMaxSize().clip(Capsule).background(p.control))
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
                // the noise button keeps its width (COMP-41); Hold pauses the bar, Resume lets it follow again (DATA-54)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                    Pill(if (a.noise) "Stop the noise" else "Play pink noise", alt = "Play pink noise", enabled = live) { c.setNoise(!a.noise) }
                    // Hold is always in the row, off until the noise plays (J4)
                    Pill(if (a.levelHold) "Resume" else "Hold", alt = "Resume", enabled = a.noise && live, modifier = Modifier.semantics { stateDescription = if (a.levelHold) "Held" else "Live" }) { c.setLevelHold(!a.levelHold) }
                }
            }
            2 -> {
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(Rad.r3)).background(p.control)) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cx = size.width / 2; val cy = size.height / 2
                        drawOval(p.selFill, Offset(cx - 62.dp.toPx(), cy - 76.dp.toPx()), androidx.compose.ui.geometry.Size(124.dp.toPx(), 152.dp.toPx()))
                    }
                    // where the oval is in the car: the front above it, the driver's side beside it (J4)
                    Txt("Front", T.cap, p.text2, maxLines = 1, modifier = Modifier.align(Alignment.TopCenter).padding(top = S.related))
                    Txt("Driver side", T.cap, p.text2, maxLines = 1, modifier = Modifier.align(if (s.driverRight) Alignment.CenterEnd else Alignment.CenterStart).padding(start = S.inset, end = S.inset, bottom = (S.h48 + S.section) * 2))   // above position 2 or 3, never under its circle
                    val w = maxWidth; val h = maxHeight
                    listOf(0.5f to 0.22f, 0.22f to 0.5f, 0.78f to 0.5f, 0.32f to 0.8f, 0.68f to 0.8f).forEachIndexed { i, (x, y) ->
                        val done = a.positionsDone > i; val now = a.measuring && a.positionsDone == i
                        Box(Modifier.padding(start = w * x - S.h48 / 2, top = h * y - S.h48 / 2)) {
                            // the position now: an accent ring; a measured position has a tick as well as the fill (review 2026-12-12)
                            Box(Modifier.size(S.h48).clip(CircleShape).background(if (done) p.text1 else p.layer).then(if (now) Modifier.border(3.dp, p.accent, CircleShape) else Modifier)
                                .semantics { contentDescription = "Position ${i + 1}" + if (done) ", measured" else if (now) ", next" else "" }, contentAlignment = Alignment.Center) {
                                if (done) Icon(Ic.check, p.bg, 24.dp) else Txt("${i + 1}", T.bodyStrong, if (now) p.text1 else p.text2)
                            }
                        }
                    }
                }
                Spacer(Modifier.width(S.section))
                Column(Modifier.width(280.dp * fsk()).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(S.group)) {
                    Note(if (a.checking) "Hold the microphone at position\u00A01, at ear height. The app checks a new microphone first." else if (a.verifying) "Keep the microphone at position\u00A05. The test sound plays again with the new EQ on." else "Hold the microphone at each place, at ear height.")
                    // a count in the head size, not a value (TYPE-16), and a bar of the positions (STATE-05)
                    Txt(measureHeading(a.positionsDone, a.measuring, a.waitingNext, a.paused != null, a.verifying, a.checking), T.head.num())
                    ProgressBar(a.positionsDone / 5f, "Positions measured", "${a.positionsDone} of 5 positions")
                    // how steady the position was, and why it is measured again (10.42)
                    if (a.paused == null) a.quality?.let { (mark, text) -> if (mark == Mark.OK) Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
                        Icon(Ic.check, p.text1, 20.dp); Txt(text, T.cap.num()) } else Status(mark, text) }
                    // "Measure again" is off during the call: the call audio never goes into a measurement (J4)
                    a.paused?.let { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) { Status(Mark.CAUTION, it)
                        if (!a.waitingNext) Pill("Measure again", enabled = !s.inCall && live) { c.resumeMeasure() } } }
                    // Close or a section change stopped the run: said on return, with the positions kept (J4)
                    if (!a.measuring) a.stopNote?.let { Status(Mark.NONE, it) }
                    if (!a.measuring && a.micDead) Status(Mark.CAUTION, micDeadText(a))
                    // a Stop keeps the positions (STATE-05)
                    if (a.measuring) Pill("Stop", alt = "Start measurement", enabled = live) { c.stopRun() }
                }
            }
            else -> {
                // the result pane first, at the left (LAYOUT-24): the numbers, their time, the target and the calibration
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(LocalMemory.current.reviewScroll), verticalArrangement = Arrangement.spacedBy(S.inset)) {
                    // one display value per view (TYPE-16): the error after at the value size, the error before at the sub-value size
                    @Composable fun err(label: String, v: Double, m: Modifier, st: androidx.compose.ui.text.TextStyle) = Column(m) { Txt(label, T.cap, p.text2)
                        ValueUnit("±" + num(v, 1), "dB", st) }
                    Row(verticalAlignment = Alignment.Bottom) { err("Error before", a.errBefore, Modifier.weight(1f), T.sub); err(if (a.verified) "Error after" else "Predicted after", a.errAfter, Modifier.weight(1f), T.value) }
                    // when the numbers were measured (TELL-28); the difference in words (DATA-49)
                    Txt(measuredText(a.measuredAt), T.cap.num(), p.text2)
                    Txt(errorChange(a.errAfter - a.errBefore), T.bodyStrong.num())
                    // what the result is cut to (DATA-16, DATA-13)
                    Note((if (a.verified) "Measured again with the EQ on. " else a.verifyNote?.let { "" } ?: "Not measured with this EQ. ") + autoLimits(a))
                    a.verifyNote?.let { Status(Mark.CAUTION, it) }
                    if (a.verifying) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) { Status(Mark.WAIT, a.quality?.takeIf { it.first == Mark.WAIT }?.second ?: "Checking the result"); Pill("Stop", enabled = live) { c.stopRun() } }
                    else if (!a.verified && a.result != null) Pill("Measure the result", enabled = live && !a.micDead && !s.inCall) { host.askMicPermission { c.verifyResult() } }
                    CountShown(c, "W23", !a.usbMic)
                    if (!a.usbMic) Status(Mark.CAUTION, "Measured with the head-unit microphone: not reliable")
                    // the target curve and the calibration file come before the save: they change the result here, at once (A11Y-32, J4)
                    RadioGroup("Target curve") { listOf("ref" to "Reference car curve", "flat" to "Flat", "warm" to "Warm").forEachIndexed { i, (k, l) -> RadioRow(l, a.target == k, i == 0) { c.setTarget(k) } } }
                    Calibration(c, s, host)
                    // left against right needs no calibration: the same microphone hears both sides (10.42)
                    if (a.rightLateMs != null || a.leftLouderDb != null) Section("Left and right") {
                        a.rightLateMs?.let { ms -> GroupRow("Arrival", sub = arrivalText(ms)) { if (a.delaySet) Status(Mark.OK, "Delay set") else if (a.lateOwnMs != null && kotlin.math.abs(ms) >= 0.08) Pill("Set delay", enabled = live) { c.setMeasuredDelay() } } }
                        a.leftLouderDb?.let { GroupRow("Level", value = louderText(it)) } }
                    // after the save the row says where the result went (J4)
                    val saved = a.savedAs
                    if (saved != null) Row(Modifier.heightIn(min = S.h48).semantics(mergeDescendants = true) { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
                        Icon(Ic.check, p.text1, 20.dp); Txt("Saved as “$saved”", T.bodyMedium) }
                    else Pill("Save to B", enabled = live) { c.dialog(Dialog.SaveAs(c.autoName(), a.result, true)) }
                }
                Spacer(Modifier.width(S.section))
                // the value labels in a gutter at the left, the frequency labels in one caption line under the plot; the direct
                // labels in a gutter at the right, beside the line ends: no key (DATA-29, DESIGN.md 10.29.7)
                BoxWithConstraints(Modifier.weight(1.4f).fillMaxHeight().padding(start = S.axisGutter * fsk(), bottom = S.section * fsk(), top = S.inset, end = RESULT_END * fsk())) {
                ResultAxes(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
                val hPx = constraints.maxHeight.toFloat()
                val f = a.freqs; val m = a.measured; val r = a.result
                val off = if (f != null && m != null) f.indices.filter { f[it] in 200.0..2000.0 }.let { mid -> if (mid.isEmpty()) 0.0 else mid.sumOf { m[it] - AutoEq.target(f[it], a.target) } / mid.size } else 0.0
                val shown = a.trusted ?: f?.indices ?: IntRange.EMPTY
                val change = remember(f, r, a.effect) { if (f == null || r == null) DoubleArray(0) else a.effect?.let { e -> val sm = com.soundstage.dsp.audio.MicMath.smooth(f, e, 6.0)
                    // the level of the whole run is no part of the shape: the middle of the change sits on the bands' curve
                    val mid = f.indices.filter { f[it] in 200.0..3000.0 }; val o = mid.map { sm[it] - Eq.curveDb(r, f[it]) }.sorted()[mid.size / 2]; DoubleArray(f.size) { sm[it] - o } } ?: DoubleArray(f.size) { Eq.curveDb(r, f[it]) } }
                fun after(i: Int) = (m?.get(i) ?: 0.0) - off + change[i]
                // named with its content: the errors and the bands, as a table in words (A11Y-18, DATA-32)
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
                        // dotted = before (measured), dashed = target, solid = the prediction (DATA-29)
                        drawPath(line { m[it] - off }, p.muted, style = resultStroke(1))
                        drawPath(line { AutoEq.target(f[it], a.target) }, p.text2, style = resultStroke(2))
                        // only where the microphone is trusted; measured with the EQ on, or the prediction (10.42)
                        drawPath(Path().apply { shown.forEachIndexed { n, i -> if (n == 0) moveTo(x(f[i]), y(after(i))) else lineTo(x(f[i]), y(after(i))) } }, p.text1, alpha = reveal.value, style = Stroke(3.dp.toPx()))
                    }
                }
                // direct labels at the right end of the three lines, so no key is needed to read them (DATA-29)
                if (f != null && m != null && r != null && f.isNotEmpty()) {
                    val d = androidx.compose.ui.platform.LocalDensity.current; val fk = fsk()
                    fun yAt(db: Double) = ((0.5 - db / 30).coerceIn(0.0, 1.0) * hPx).toInt()
                    val last = f.lastIndex
                    val three = listOf("Before" to yAt(m[last] - off), "Target" to yAt(AutoEq.target(f[last], a.target)), "After" to yAt(after(shown.lastOrNull() ?: last))).sortedBy { it.second }
                    // labels never overlap: each moves down by a line when it is close to the one above
                    val gap = with(d) { (22.dp * fsk()).roundToPx() }
                    var prev = Int.MIN_VALUE / 2
                    three.forEach { (l, y0) -> val yy = maxOf(y0, prev + gap); prev = yy
                        Txt(l, if (l == "After") T.capMedium else T.cap, if (l == "After") p.text1 else p.text2, maxLines = 1, modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(constraints.maxWidth + with(d) { S.related.roundToPx() }, (yy - with(d) { (10.dp * fk).roundToPx() }).coerceIn(0, (hPx - with(d) { (20.dp * fk).roundToPx() }).toInt().coerceAtLeast(0))) }
                            .clip(RoundedCornerShape(Rad.r1)).background(p.layer).padding(horizontal = S.tight).clearAndSetSemantics {})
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
    // the file corrects one microphone, not the one that is connected now (10.42)
    else a.calibrationOther?.let { if (a.calibrationName != null) Status(Mark.CAUTION, "Not used: this file belongs to $it.") }
}

/** Before the Android request for the microphone, at the button that brings it (PLAT-26). */
const val AUTO_LEAD = "5 positions, about 4\u00A0minutes. You need a USB microphone."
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
fun measureHeading(done: Int, measuring: Boolean, waiting: Boolean, paused: Boolean = false, checking: Boolean = false, newMic: Boolean = false): String = when {
    newMic -> "Checking the microphone"
    checking -> "Checking the result"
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

/** Where the result corrects and how much (10.42): the range in which the microphone is trusted. */
fun autoLimits(a: com.soundstage.dsp.state.AutoTune): String { val f = a.freqs; val r = a.trusted
    return (if (f != null && r != null) "Corrected from ${com.soundstage.dsp.audio.MicMath.rangeText(f[r.first], f[r.last])}, where the microphone is trusted. " else "") + "8 bands at most, boost at most +3\u00A0dB." }
/** "Left 1.2 ms early": the side that is first at the driver's head (10.42). */
fun arrivalText(rightLateMs: Double) = if (kotlin.math.abs(rightLateMs) < 0.08) "Together" else "${if (rightLateMs > 0) "Left" else "Right"} ${num(kotlin.math.abs(rightLateMs), 1)}\u00A0ms early"
/** "Left 2.1 dB louder". */
fun louderText(leftDb: Double) = if (kotlin.math.abs(leftDb) < 0.5) "Equal" else "${if (leftDb > 0) "Left" else "Right"} ${db(kotlin.math.abs(leftDb), false)} louder"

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

/**
 * Sound (DESIGN.md 10.29.5, 10.35): two columns of inset grouped sections that scroll as one. Column 1: Volume, Tone and Bass
 * enhance. Column 2: Loudness, Road noise and Media effects. Dependent rows show only while their switch or mode is on.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.SoundScreen(c: Controller, s: UiState, host: Host) {
    val two = !large()
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(LocalMemory.current.soundScroll)) {
        if (two) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(S.section)) {
            // Bass enhance beside Tone: the Road noise rows stay in the first view at font size 1.25 (DESIGN.md 10.35, LAYOUT-05)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.section)) { VolumeSection(c, s, host); ToneSection(c, s); BassSection(c, s) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.section)) { LoudnessSection(c, s); RoadSection(c, s, host); MediaSection(c, s) }
        } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(S.section)) {
            VolumeSection(c, s, host); ToneSection(c, s); BassSection(c, s); LoudnessSection(c, s); RoadSection(c, s, host); MediaSection(c, s)
        }
    }
}

/** The state of the volume check in a few words, for its row. */
fun volumeCheckState(v: com.soundstage.dsp.state.VolumeCheck): String = when {
    v.running -> "Running"
    v.done && v.hkApplied -> "Amp volume set"
    v.done && v.applied -> "Offset applied"
    v.done && v.clipAbove != null && v.slow -> "Distorts above ${v.clipAbove}"
    v.done && v.clipAbove != null -> "Clips above ${v.clipAbove}"
    v.done && v.micOverAt != null -> "Measured up to ${v.measuredTo ?: 0}"
    v.done && v.measuredTo == null && v.noisy.isNotEmpty() -> "Too noisy"
    v.done -> "No clipping"
    else -> "Not run"
}

/**
 * Volume: the HK amp volume; the volume offset (in Android's sound settings); the volume check (a sheet); Advanced: the Android
 * media stream and the head-unit volume, the stages before them in the chain (J7).
 */
@Composable
private fun VolumeSection(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    val (mv, mmax) = s.volume.media
    CountShown(c, "W26", mv in 0 until mmax)
    Section("Volume", footer = if (mv in 0 until mmax) ({ Status(Mark.CAUTION, "All app sound is quieter: the media stream is not at maximum.") }) else null) {
        if (s.amp == "hk" && s.hk.present) HkRow(c, s, com.soundstage.dsp.ipc.Syu.HK_ITEM_VOL, "Amp volume", if (s.hk.vol < 0) "Not read" else "${s.hk.vol}")
        // the head unit keeps the offset in Android's sound settings: the row opens them (COPY-30); the value changes with the
        // head unit: a neutral cue on each change (DATA-55)
        val off = if (s.volume.offsetUi >= 0) pct(s.volume.offsetUi) else "Not read"
        GroupRow("Volume offset", chevron = true, name = "Volume offset $off. Open sound settings", onClick = { host.openSoundSettings() }) {
            Txt(off, T.label.num(), if (off == "Not read" || LocalHold.current != null) p.muted else p.text2, cut = false, modifier = Modifier.changeHighlight(off)) }
        GroupRow("Volume check", value = volumeCheckState(s.vcheck), chevron = true, name = "Volume check: ${volumeCheckState(s.vcheck)}", onClick = { c.openSheet(com.soundstage.dsp.state.Sheet.VOLUME_CHECK) })
        Advanced("Volume", s.advOpen(Adv.VOLUME), { c.setAdvanced(Adv.VOLUME, it) }) {
            val media = if (mv < 0) "Not read" else "$mv of $mmax"
            val hu = if (s.volume.huVol >= 0) "${s.volume.huVol} of 36" else "Not read"
            GroupRow("Android media stream") { Txt(media, T.label.num(), p.text2, cut = false, modifier = Modifier.changeHighlight(media)) }
            GroupRow("Head-unit volume") { Txt(hu, T.label.num(), p.text2, cut = false, modifier = Modifier.changeHighlight(hu)) }
        }
    }
}

/** Tone of the HK amp: Bass, Mid and Treble, with one "Reset" (DESIGN.md 10.29.5, 10.29.7). */
@Composable
private fun ToneSection(c: Controller, s: UiState) {
    if (s.amp != "hk") return
    val hk = s.hk
    fun tone(v: Int) = if (v < 1) "Not read" else if (v == 10) "0" else sgn((v - 10).toDouble(), 0)
    val items = listOf(com.soundstage.dsp.ipc.Syu.HK_ITEM_BASS, com.soundstage.dsp.ipc.Syu.HK_ITEM_MID, com.soundstage.dsp.ipc.Syu.HK_ITEM_TREBLE)
    Section("Tone", action = { TextBtn("Reset", enabled = hk.present && items.any { hk.itemKnown(it) && hk.item(it) != 10 }, modifier = Modifier.semantics { contentDescription = "Reset tone" }) { c.resetTone() } }) {
        if (!hk.present) GroupRow("No factory Harman Kardon (HK) amp found", chevron = true, name = "Open Settings", onClick = { c.go(Screen.SETTINGS) })
        else {
            HkRow(c, s, com.soundstage.dsp.ipc.Syu.HK_ITEM_BASS, "Bass", tone(hk.bass))
            HkRow(c, s, com.soundstage.dsp.ipc.Syu.HK_ITEM_MID, "Mid", tone(hk.mid))
            HkRow(c, s, com.soundstage.dsp.ipc.Syu.HK_ITEM_TREBLE, "Treble", tone(hk.treble))
        }
    }
}

/** Loudness: Off, Sound chip or App; the amount only with App; Advanced: where it ends (flat above a head-unit volume). */
@Composable
private fun LoudnessSection(c: Controller, s: UiState) {
    val fx = s.fx
    // the chip's own report decides Off or Chip (audit P1); App is the app's loudness with the chip loudness off
    val loudIdx = when { fx.loudMode == "app" -> 2; fx.chipLoudness == null -> -1; fx.chipLoudness -> 1; else -> 0 }
    val twice = fx.loudMode == "app" && fx.chipLoudness == true
    CountShown(c, "W19", twice)
    Section("Loudness", footer = if (twice) ({ Status(Mark.CAUTION, "The bass rises twice: the sound chip loudness is also on. Choose App again.") }) else null) {
        // the section header names it: the segmented control takes the row (DESIGN.md 10.29.7: no repeated label)
        ControlRow {
            Seg(listOf("Off", "Sound chip", "App"), loudIdx, { c.setLoudMode(listOf("off", "chip", "app")[it]) }, Modifier.weight(1f), fill = true, name = "Loudness") }
        if (loudIdx < 0) GroupRow(NOT_READ_WHY, labelColor = LocalPal.current.text2)
        Reveal(fx.loudMode == "app") { Rows {
            StepperRow("Amount", pct(fx.loudAmt), name = "Loudness amount", onDec = { c.setLoud(amount = fx.loudAmt - 10) }, onInc = { c.setLoud(amount = fx.loudAmt + 10) }) } }
        Advanced("Loudness", s.advOpen(Adv.LOUDNESS), { c.setAdvanced(Adv.LOUDNESS, it) }) {
            StepperRow("Flat above head-unit volume", "${fx.refVol}", enabled = fx.loudMode == "app", name = "Flat at head-unit volume",
                onDec = { c.setLoud(refVol = fx.refVol - 1) }, onInc = { c.setLoud(refVol = fx.refVol + 1) })
        }
    }
}

/** Bass enhance: the switch; the gain and the frequency only while it is on. */
@Composable
private fun BassSection(c: Controller, s: UiState) {
    val fx = s.fx
    val freqs = listOf("Full range", "54\u00A0Hz", "68\u00A0Hz", "86\u00A0Hz", "108\u00A0Hz", "134\u00A0Hz", "172\u00A0Hz", "214\u00A0Hz")
    val hk = s.amp == "hk"
    // the switch row names the section: no header over it (DESIGN.md 10.29.7)
    Section {
        if (fx.p2bOn == null) GroupRow("Bass enhance", sub = NOT_READ_WHY, value = "Not read")
        else SwitchRow("Bass enhance", fx.p2bOn) { c.setP2b(on = it) }
        Reveal(fx.p2bOn == true) { Rows {
            // with the HK amp only the front pair is heard: one gain, no rear row (audit P6); one dB formatter (DATA-03)
            StepperRow(if (hk) "Gain" else "Front gain", if (fx.p2bGainF < 0) "Not read" else com.soundstage.dsp.state.fmtDb(fx.p2bGainF), enabled = fx.p2bGainF >= 0,
                onDec = { c.setP2b(gainF = fx.p2bGainF - 1) }, onInc = { c.setP2b(gainF = fx.p2bGainF + 1) })
            if (!hk) StepperRow("Rear gain", if (fx.p2bGainR < 0) "Not read" else com.soundstage.dsp.state.fmtDb(fx.p2bGainR), enabled = fx.p2bGainR >= 0,
                onDec = { c.setP2b(gainR = fx.p2bGainR - 1) }, onInc = { c.setP2b(gainR = fx.p2bGainR + 1) })
            StepperRow("Frequency", if (fx.p2bFreq < 0) "Not read" else freqs[fx.p2bFreq.coerceIn(0, 7)], enabled = fx.p2bFreq >= 0, valueWidth = 112.dp,
                onDec = { c.setP2b(freq = fx.p2bFreq - 1) }, onInc = { c.setP2b(freq = fx.p2bFreq + 1) })
        } }
    }
}

/**
 * Road noise: the switch (it never asks for location: "Allow location" in the row, COMP-31); the boost rows only while it is
 * on; Advanced: the stock speed volume and the live value with Hold (DATA-54). With the location allowed only while the app
 * is open, a caution says that road noise stops when the app closes, with "Allow all the time" (DESIGN.md 10.33).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RoadSection(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current; val fx = s.fx
    val located = host.locationAllowed()
    CountShown(c, "W20", fx.roadOn && fx.speedVol > 0)
    val notes = listOfNotNull(
        // a refusal (location or GPS) shows also while the switch is off
        fx.speedNote?.let { Mark.CAUTION to it },
        if (fx.roadOn && fx.speedNote == null && fx.speedKmh == null) Mark.WAIT to "Waiting for the GPS speed" else null,
        // the consequence first (COPY-60); counted per appearance (STATE-50)
        if (fx.roadOn && fx.speedVol > 0) Mark.CAUTION to "The bass rises twice with speed: the stock speed volume is also on." else null)
    val bgNo = fx.roadOn && located && !s.bgLocation
    Section(footer = if (notes.isEmpty() && !bgNo) null else ({ Column(verticalArrangement = Arrangement.spacedBy(S.related)) {
        notes.forEach { (m, t) -> Status(m, t) }
        if (bgNo) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
            Status(Mark.CAUTION, BG_LOCATION_NOTE); Pill("Allow all the time") { host.askBackgroundLocation() } }
    } })) {
        SwitchRow("Road-noise compensation", fx.roadOn && located, enabled = located || fx.roadOn,
            // one line before the Android request says why it comes; after 2 refusals, Android's app page (PLAT-26)
            sub = if (located || s.locRefusals > 0) null else ({ Txt("Android asks for the location. Only the speed is used.", T.cap, p.text2) }),
            extra = if (located) null else ({ if (s.locRefusals >= 2) Pill("Open app settings") { host.openAppSettings() } else Pill("Allow location") { host.askLocationPermission { c.setRoad(on = true) } } })) { c.setRoad(on = it) }
        Reveal(fx.roadOn) { Rows {
            StepperRow("Boost amount", pct(fx.roadAmt), sub = if (s.roadMeasAt > 0) "Measured ${com.soundstage.dsp.state.dayMonth(s.roadMeasAt)}" else null, onDec = { c.setRoad(amount = fx.roadAmt - 10) }, onInc = { c.setRoad(amount = fx.roadAmt + 10) })
            StepperRow("Maximum boost", com.soundstage.dsp.state.fmtDb(fx.roadMax), onDec = { c.setRoad(max = fx.roadMax - 1) }, onInc = { c.setRoad(max = fx.roadMax + 1) })
            // the measurement opens as a sheet, as the volume check does (DESIGN.md 10.35)
            GroupRow("Measure road noise", value = roadMeasState(s), chevron = true, name = "Measure road noise: ${roadMeasState(s)}", onClick = { c.openSheet(com.soundstage.dsp.state.Sheet.ROAD_NOISE) })
        } }
        Advanced("Road noise", s.advOpen(Adv.ROAD), { c.setAdvanced(Adv.ROAD, it) }) {
            // the head unit's own speed volume sits here, next to the caution about it (design; audit P14)
            StepperRow("Stock speed volume", when { fx.speedVol < 0 -> "Not read"; fx.speedVol == 0 -> "Off"; else -> "${fx.speedVol} of 10" }, enabled = fx.speedVol >= 0,
                onDec = { c.setSpeedVol(fx.speedVol - 1) }, onInc = { c.setSpeedVol(fx.speedVol + 1) })
            RoadNow(c, s)
        }
    }
}

/** Media effects: the Room pop-up (DESIGN.md 10.41), then the rest under an Advanced row (DESIGN.md 10.29.5). */
@Composable
private fun MediaSection(c: Controller, s: UiState) {
    val fx = s.fx
    val exactOn = s.exact && s.chipWritable
    val room = Room.of(fx.room); val roomOn = room != Room.OFF
    val headroom = RoomMath.headroomDb(room, fx.roomAmt)
    val footer: (@Composable () -> Unit)? = if (fx.effectsAvailable == false || roomOn) ({
        Column(verticalArrangement = Arrangement.spacedBy(S.related)) {
            if (fx.effectsAvailable == false) Status(Mark.CAUTION, "The effects do nothing on this head unit: Android refused them on the output.")
            if (roomOn && fx.roomAvailable == false) Status(Mark.CAUTION, "The room effect does nothing on this head unit: Android refused it on the output.")
            if (roomOn) FooterText("Android apps and CarPlay only: not the radio or Bluetooth music. Navigation prompts and Siri get the echo too.")
            if (roomOn && headroom > 0) FooterText("The music is ${fmtHalf(headroom)}\u00A0dB lower, so the echo does not clip.")
        } }) else null
    Section("Media effects", footer = footer) {
        // 6 options: a pop-up, each with a short sound description (COMP-66)
        val labels = Room.entries.map { it.label }
        GroupRow("Room") {
            PopupButton("Room", labels, Room.entries.indexOf(room), { c.setRoom(key = Room.entries[it].key) }, Modifier.width(popupWidth(labels)),
                subs = Room.entries.withIndex().filter { it.value.sound.isNotEmpty() }.associate { it.index to it.value.sound })
        }
        Advanced("Media effects", s.advOpen(Adv.MEDIA), { c.setAdvanced(Adv.MEDIA, it) }) {
            if (roomOn) {
                StepperRow("Amount", pct(fx.roomAmt), name = "Room amount", onDec = { c.setRoom(amount = fx.roomAmt - 10) }, onInc = { c.setRoom(amount = fx.roomAmt + 10) })
                StepperRow("Size", pct(fx.roomSize), name = "Room size", onDec = { c.setRoom(size = fx.roomSize - 10) }, onInc = { c.setRoom(size = fx.roomSize + 10) })
            }
            // the whole row is the switch's target (COMP-42)
            SwitchRow("Media gain correction", fx.exactMedia && !exactOn, enabled = !exactOn,
                sub = if (exactOn) ({ Txt("Not needed: exact filters are on the sound chip", T.cap, LocalPal.current.text2) }) else null) { c.setExactMedia(it) }
            SwitchRow("Limiter at −1\u00A0dB full scale (dBFS)", fx.limiter) { c.setEffect(limiter = it) }
            SwitchRow("Night compressor", fx.compressor) { c.setEffect(compressor = it) }
        }
    }
}

/** 2 → "2", 2.5 → "2.5". */
private fun fmtHalf(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

/**
 * The volume check in its page sheet (DESIGN.md 10.29.4): the 4 volumes and their result, then each stage of the chain with its
 * fix (J7); the run is the sheet's primary.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.VolumeCheckSheet(c: Controller, s: UiState, host: Host, live: Boolean) {
    val p = LocalPal.current
    val v = s.vcheck
    val clips = v.done && v.clipAbove != null
    SheetBar(c, s, "Volume check", { if (live) c.closeSheet() }, when {
        v.running -> ({ Pill("Stop", alt = "Run volume check", enabled = live) { c.stopRun() } })
        !v.done -> ({ Pill("Run volume check", primary = true, enabled = live) { c.requestVolumeCheck() } })
        // a new measure needs no Restore first (review 2026-12-13)
        else -> ({ Pill("Check again", primary = !clips, enabled = live) { c.requestVolumeCheck() } })
    })
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(LocalMemory.current.volumeCheckScroll).padding(bottom = S.group), verticalArrangement = Arrangement.spacedBy(S.section)) {
        // the USB microphone need first, before any dialog (J7, STATE-43)
        if (!v.done && !v.running) {
            val (t2, eq) = com.soundstage.dsp.audio.VolumeMeasure.secondTone(s.shownBands)
            Note(volumeCheckIntro(t2, eq, s.volume.huVol, if (s.hk.known) s.hk.vol else -1))
        }
        // without the question, the caution stays at the button (CALM-10)
        if (!v.running && !v.done && s.skipVolumeWarning) Status(Mark.CAUTION, "Sound source does not come back", label = true)
        // while it runs: the step, a bar and the minutes left (STATE-05)
        if (v.running) CheckProgress(v.progress, "Volume check progress")
        v.error?.let { Status(Mark.CAUTION, it) }
        // a normal result is plain text; only a caution has its mark (CALM-31)
        Section("Distortion", footer = if (v.done) ({ Txt(volumeResult(v), T.body, p.text1) }) else null) {
            (v.rows.ifEmpty { Controller.VOLS.map { com.soundstage.dsp.state.CheckRow("Volume $it", "", Mark.OK) } }).forEachIndexed { i, r ->
                LabelRow(r.label, i == 0, style = T.label) { StateText(r.mark, r.value) } }
        }
        // the stage that clips (DESIGN.md 10.37): only with the HK amp, after a clip
        if (v.stageRows.isNotEmpty()) Section("Stage that clips") {
            v.stageRows.forEachIndexed { i, r -> LabelRow(r.label, i == 0, style = T.label) { StateText(r.mark, r.value) } }
        }
        if (v.done) {
            if (v.sending || v.restoring) Status(Mark.WAIT, "Sending the offset")
            CountShown(c, "W27", v.sendFailed)
            if (v.sendFailed) { Status(Mark.CAUTION, "The head unit did not confirm the offset. Set it in the Android sound settings.")
                Pill("Open sound settings") { host.openSoundSettings() } }
            // the check heard the whole chain: each stage has its own fix line and action (J7)
            Section("Stages to lower") {
                listOf(1 to "Head-unit volume", 2 to "Volume offset", 3 to "Harman Kardon (HK) amp volume").forEach { (i, l) ->
                    val fix = stageFix(i, v, s)
                    GroupRow(l, sub = fix) {
                        // with the amp volume measured, the offset has no suggestion (DESIGN.md 10.37)
                        if (i == 2 && (v.sugHk == null || v.applied)) ApplyOffset(c, v)
                        if (i == 3 && v.sugHk != null && clips) ApplyHk(c, v)
                        else if (i == 3 && clips) Pill("Open Sound") { c.closeSheet() }
                    }
                }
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
    val narrow = with(d) { wPx.toDp() } < 320.dp * k
    val axis = if (large() || narrow) listOf(20.0, 1000.0, 20_000.0) else listOf(20.0, 100.0, 1000.0, 10_000.0, 20_000.0)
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
    v.hkApplied && v.sugHk != null -> "Applied: the amp volume is ${v.sugHk}. No clipping up to volume 36 (measured)."
    v.applied && v.sugOffset != null -> "Applied: the offset is ${pct(v.sugOffset)}. No clipping up to volume 36 (calculated)."
    v.micOverAt != null -> if (v.measuredTo != null) "The microphone overloads above volume ${v.measuredTo}, so the louder volumes are not measured. Move the microphone away from the speakers, then check again."
        else "The microphone overloads already at volume ${v.micOverAt}. Move the microphone away from the speakers, then check again."
    v.clipAbove == null && v.measuredTo == null && v.noisy.isNotEmpty() -> "Too noisy to measure. Stop the engine and close the doors, then check again."
    v.clipAbove == null -> "No clipping up to volume ${v.measuredTo ?: 36}." + noisyText(v.noisy)
    v.stage == com.soundstage.dsp.state.ClipStage.AMP -> "The amp or the speakers distort first: with the amp volume ${com.soundstage.dsp.state.Controller.HK_TEST_DROP} steps lower, volume ${v.clipAt()} has no clipping. " +
        (v.sugHk?.let { "At amp volume $it, volume 36 has no clipping (measured)." } ?: "Volume 36 clips at every amp volume tried. Apply the offset.")
    v.stage == com.soundstage.dsp.state.ClipStage.HU -> "The head unit clips first, above volume ${v.clipAbove}: with the amp volume ${com.soundstage.dsp.state.Controller.HK_TEST_DROP} steps lower, volume ${v.clipAt()} still clips. Apply the offset."
    v.slow -> "Distortion passes 3% above volume ${v.clipAbove}. It rose slowly, so the cause is probably the speakers or the microphone, not clipping (guessed)."
    else -> "The whole chain clips above volume ${v.clipAbove}. The check cannot tell which stage. Lower one of the stages 2 to 4."
}

/** " Too noisy to measure at volumes 12 and 20." for the volumes the noise hid; empty when none. */
fun noisyText(vols: List<Int>): String = when (vols.size) {
    0 -> ""
    1 -> " Too noisy to measure at volume ${vols[0]}."
    else -> " Too noisy to measure at volumes ${vols.dropLast(1).joinToString(", ")} and ${vols.last()}."
}

/** The text before the run (DESIGN.md 10.34): the microphone, the 2 tones, the 8 volumes, the time, the volume after, and where the microphone goes. */
fun volumeCheckIntro(tone2: Double, fromEq: Boolean, huVol: Int, hkVol: Int = -1): String =
    "Needs the USB microphone. Plays 2 loud tones, 63\u00A0Hz and ${com.soundstage.dsp.state.hz(tone2)}${if (fromEq) " (the largest EQ boost)" else ""}, at the 8 volumes below for about 1\u00A0minute, " +
        "then sets the volume back to ${if (huVol >= 0) "$huVol" else "where it was"}." +
        (if (hkVol >= 0) " After a clip, it plays again with the amp volume lower to find the stage that clips, then sets the amp volume back to $hkVol." else "") +
        " Put the microphone at your head, away from the speakers, and keep the car quiet."

/** The fix line of volume stage [i] (2 head-unit volume, 3 volume offset, 4 HK amp volume) after the check (J7). */
fun stageFix(i: Int, v: com.soundstage.dsp.state.VolumeCheck, s: UiState): String? {
    val clips = v.done && v.clipAbove != null
    return when (i) {
        1 -> if (clips && !v.applied && !v.hkApplied) "Keep it at ${v.clipAbove} or less." else null
        2 -> when {
            v.applied && v.sugOffset != null -> "Applied: no clipping up to volume 36 (calculated)."
            clips && v.sugOffset != null -> "Apply ${pct(v.sugOffset)}: volume 36 becomes as loud as volume ${v.clipAbove} was."
            !v.done -> "Run the volume check first."
            else -> null
        }
        3 -> when {
            v.hkApplied && v.sugHk != null -> "Applied: no clipping up to volume 36 (measured)."
            clips && v.sugHk != null -> "Apply ${v.sugHk}: volume 36 plays with no clipping (measured)."
            clips && v.stage == com.soundstage.dsp.state.ClipStage.HU -> "A lower amp volume does not stop this clipping."
            clips -> "Lower the amp volume in Sound, Volume."
            else -> null
        }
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
        o != null && v.done && v.clipAbove != null && !v.applied && !v.hkApplied -> Pill(if (armed) "Apply offset ${pct(o)}?" else "Apply this offset", alts = alts, primary = true, enabled = !v.sending) {
            if (armed) { c.warningOverridden("W04"); c.applyVolumeSuggestion() } else armed = true }
        else -> Pill("Apply this offset", alts = alts, enabled = false) {}
    }
}

/** Apply the amp volume that the stage test measured (DESIGN.md 10.37): 2 taps as the offset, then Restore with the date. */
@Composable
private fun ApplyHk(c: Controller, v: com.soundstage.dsp.state.VolumeCheck) {
    val h = v.sugHk ?: return
    var armed by remember(h) { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { c.warningShown("W04"); kotlinx.coroutines.delay(5000); armed = false } }
    val restore = v.before?.second?.takeIf { it >= 0 }?.let { b -> "Restore $b" + if (v.beforeAt > 0) " from " + java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(v.beforeAt)) else "" }
    val alts = listOfNotNull("Apply this amp volume", "Set amp volume $h?", restore)
    when {
        v.hkApplied && restore != null -> Pill(restore, alts = alts) { c.restoreHk() }
        !v.applied -> Pill(if (armed) "Set amp volume $h?" else "Apply this amp volume", alts = alts, primary = true) {
            if (armed) { c.warningOverridden("W04"); c.applyHkSuggestion() } else armed = true }
        else -> Pill("Apply this amp volume", alts = alts, enabled = false) {}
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


/**
 * Check microphone (DESIGN.md 10.30.1), a page inside the Auto-tune sheet: the verdict first after a run, one section of
 * facts, one section of 7 tests; "Run check" in the bar ("Check again" after a run). About 25 s, with the car quiet.
 */
@Composable
fun ColumnScope.MicCheckPage(c: Controller, s: UiState, @Suppress("UNUSED_PARAMETER") host: Host, live: Boolean) {
    val m = s.micCheck; val r = m.result
    SheetBar(c, s, "Check microphone", { if (live) c.closeAutoPage() }, when {
        m.running -> ({ Pill("Stop", alt = "Check again", enabled = live) { c.stopRun() } })
        else -> ({ Pill(if (r == null) "Run check" else "Check again", primary = true, enabled = live) { c.runMicCheck() } })
    }, closeLabel = "Back")
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(LocalMemory.current.micCheckScroll).padding(bottom = S.group), verticalArrangement = Arrangement.spacedBy(S.section)) {
        // the verdict: the first thing on the page after a run (10.30.1)
        if (r != null && !m.running) r.verdict.let { (mark, text) -> if (mark == Mark.OK) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
            Icon(Ic.check, LocalPal.current.text1, 24.dp); Txt(text, T.head) } else Status(mark, text, instruction = true) }
        Note("Close the doors. Engine off.")
        if (m.running) CheckProgress(m.progress, "Microphone check progress")
        m.error?.let { Status(Mark.CAUTION, it) }
        val facts = r?.let { com.soundstage.dsp.audio.MicMath.factRows(it.product, it.rates, it.channels, it.unprocessed) }
            ?: m.facts?.let { com.soundstage.dsp.audio.MicMath.factRows(it.product, it.rates, it.channels, it.unprocessed) }
        Section { (facts ?: listOf("Microphone", "Sample rates", "Channels", "Input path").map { com.soundstage.dsp.audio.MicMath.Row(it, "Not read", Mark.NONE) }).forEach { MicRow(it) } }
        val tests = r?.tests(s.auto.calUsed)
            ?: com.soundstage.dsp.audio.MicMath.TESTS.map { com.soundstage.dsp.audio.MicMath.Row(it, "Not checked", Mark.NONE) } +
                (s.auto.calUsed?.let { com.soundstage.dsp.audio.MicMath.Row("Calibration", it, Mark.OK) } ?: com.soundstage.dsp.audio.MicMath.Row("Calibration", "None", Mark.CAUTION, com.soundstage.dsp.audio.MicMath.NOT_CALIBRATED))
        Section("Tests") { tests.forEach { row -> MicRow(row) { if (row.label == "Calibration" && row.mark != Mark.OK) Pill("Make calibration file", enabled = live) { c.openAutoPage("calibration") } } } }
    }
}

/** A row of the microphone check: the label, the value (with its mark when it is not OK) and the words that say what to do. */
@Composable
private fun MicRow(row: com.soundstage.dsp.audio.MicMath.Row, action: (@Composable () -> Unit)? = null) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().heightIn(min = S.rowOne).padding(horizontal = S.group, vertical = S.tight), verticalArrangement = Arrangement.Center) {
        SideOrStack(Modifier.fillMaxWidth().heightIn(min = S.h48 - S.related), { Txt(row.label, T.label) }, {
            if (row.mark == Mark.OK || row.mark == Mark.NONE) Txt(row.value, T.label.numIn(row.value), if (row.mark == Mark.NONE) p.muted else p.text2, cut = false)
            else Status(row.mark, row.value, label = true) })
        if (row.note != null || action != null) Row(Modifier.fillMaxWidth().padding(bottom = S.tight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
            row.note?.let { Txt(it, T.cap, p.text2, modifier = Modifier.weight(1f)) } ?: Spacer(Modifier.weight(1f))
            action?.invoke() }
    }
}

/**
 * Make calibration file (DESIGN.md 10.30.2), a page inside the Auto-tune sheet: 3 steps in one list (the Auto-tune step
 * style): the reference microphone, your microphone, the result. The step's primary is in the bar.
 */
@Composable
fun ColumnScope.CalMakerPage(c: Controller, s: UiState, host: Host, live: Boolean) {
    val p = LocalPal.current; val m = s.calMaker
    SheetBar(c, s, "Make calibration file", { if (live) c.closeAutoPage() }, when {
        m.measuring -> ({ Pill("Stop", alt = "Measure your microphone", enabled = live) { c.stopRun() } })
        m.step == 0 && m.phone -> ({ Pill("Play test sound", primary = !m.played, enabled = live) { c.playForPhone() } })
        m.step == 0 -> ({ Pill("Measure reference", primary = true, enabled = live) { host.askMicPermission { c.measureCal(true) } } })
        m.step == 1 -> ({ Pill("Measure your microphone", primary = true, enabled = live && m.ref != null) { host.askMicPermission { c.measureCal(false) } } })
        m.result != null && m.savedName == null -> ({ Pill("Save calibration", primary = true, enabled = live) { c.saveCalibration() } })
        else -> null
    }, closeLabel = "Back")
    Row(Modifier.fillMaxWidth().clip(Capsule).background(p.control).padding(horizontal = S.tight, vertical = S.segInset), horizontalArrangement = Arrangement.spacedBy(S.tight)) {
        listOf("Reference", "Your microphone", "Result").forEachIndexed { i, l ->
            val cur = m.step == i; val done = m.step > i
            val open = !m.measuring && (i == 0 || (i == 1 && m.ref != null) || (i == 2 && m.result != null))
            Row(Modifier.weight(1f).heightIn(min = S.hSeg).focusRing(S.hSeg / 2).clip(Capsule).background(if (cur) p.selFill else androidx.compose.ui.graphics.Color.Transparent)
                .semantics(mergeDescendants = true) { selected = cur; if (!open) disabled() }.tap(enabled = open && live, ground = if (cur) Ground.RAISED else Ground.CONTROL) { c.calStep(i) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(if (cur) p.control else p.selFill), contentAlignment = Alignment.Center) {
                    if (done) Icon(Ic.check, p.text1, 20.dp) else Txt("${i + 1}", T.capStrong) }
                Spacer(Modifier.width(S.related)); Txt(l, T.capMedium.trim(), if (cur) p.text1 else if (done || open) p.text2 else p.muted, maxLines = 2)
            }
        }
    }
    Spacer(Modifier.height(S.inset))
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(LocalMemory.current.calMakerScroll).padding(bottom = S.group), verticalArrangement = Arrangement.spacedBy(S.section)) {
        m.error?.let { Status(Mark.CAUTION, it) }
        if (m.measuring) Status(Mark.WAIT, if (m.phone && m.step == 0) (if (m.played) "Reading the recording" else "Playing the test sound") else if (m.run == 0) "Measuring the noise" else "Playing the test sound")
        val input = if (s.auto.usbMic) (if (s.auto.usbPresent) (s.micCheck.facts?.product ?: "USB microphone") else "None connected") else "Head-unit microphone"
        when (m.step) {
            0 -> {
                Seg(listOf("Calibrated microphone", "Phone recording"), if (m.phone) 1 else 0, { c.setCalKind(it == 1) }, Modifier.fillMaxWidth(), fill = true, name = "Kind of reference")
                // a phone at the same place is a second opinion for a microphone with no calibration file (10.42)
                if (m.phone) { Note(PHONE_LEAD)
                    Section(footer = { FooterText(PHONE_FORMATS) }) { GroupRow("Phone recording", value = m.refInput?.takeIf { m.ref != null } ?: "Not opened") { Pill("Open recording", enabled = live && !m.measuring) { host.pickReferenceRecording() } } } }
                else { Note("Connect the calibrated microphone and load its calibration file.")
                Section {
                    GroupRow("Input", value = input)
                    GroupRow("Reference file", value = m.refFile ?: "None") { Pill("Load reference file", enabled = live) { host.pickReferenceFile() } }
                } }
            }
            1 -> {
                Note("Put your microphone at the same place. Connect it.")
                Section { GroupRow("Input", value = input); GroupRow("Reference", value = m.refInput ?: "Not measured") }
            }
            else -> {
                val f = m.freqs; val r = m.result
                m.caution?.let { Status(Mark.CAUTION, it) }
                if (f != null && r != null) CalCurve(f, r, m.lo, m.hi, "${m.mineInput ?: "Your microphone"} from ${m.refInput ?: "reference"}")
                if (f != null) (if (m.phone) phoneNote(f, m.lo, m.hi) else com.soundstage.dsp.audio.MicMath.rangeNote(f, if (m.lo >= 0) m.lo..m.hi else null))?.let { FooterText(it) }
                m.savedName?.let { n -> Row(Modifier.semantics(mergeDescendants = true) { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) { Icon(Ic.check, p.text1, 20.dp); Txt("Saved as “$n”", T.bodyMedium) } }
                Pill("Share file", enabled = live && r != null) { c.calFileText()?.let { host.shareCalibration(c.calFileName(), it) } }
            }
        }
    }
}

/**
 * The calibration curve on the EQ graph style (DESIGN.md 10.30.2: no new chart style): the well, the grid, the gain labels at
 * the left (±20 dB), the curve solid inside the valid range and dashed outside it, where the file holds 0 dB.
 */
@Composable
private fun CalCurve(freqs: DoubleArray, curve: DoubleArray, lo: Int, hi: Int, name: String) {
    val p = LocalPal.current; val k = fsk(); val d = androidx.compose.ui.platform.LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(220.dp * k).padding(start = S.axisGutter * k, top = S.inset * k, bottom = S.section * k)) {
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        listOf(20, 10, 0, -10, -20).forEach { db -> val y = ((0.5 - db / 40.0) * hPx).toInt()
            Txt(if (db == 20) "+20\u00A0dB" else if (db == 0) "0" else sgn(db.toDouble(), 0), T.cap.num().copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), p.muted, maxLines = 1,
                modifier = Modifier.width((S.axisGutter - S.related) * k).offset { androidx.compose.ui.unit.IntOffset(with(d) { -(S.axisGutter * k).roundToPx() }, y - with(d) { (10.dp * k).roundToPx() }) }) }
        listOf(20.0, 100.0, 1000.0, 10_000.0, 20_000.0).forEachIndexed { i, f -> val lw = with(d) { (56.dp * k).roundToPx() }; val x = ((log10(f / 20) / 3) * wPx).toInt()
            Txt(if (i == 0) "20\u00A0Hz" else fmtF(f), T.cap.num().copy(textAlign = when (i) { 0 -> androidx.compose.ui.text.style.TextAlign.Start; 4 -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Center }),
                p.muted, maxLines = 1, modifier = Modifier.width(56.dp * k).offset { androidx.compose.ui.unit.IntOffset(when (i) { 0 -> x; 4 -> x - lw; else -> x - lw / 2 }, hPx.toInt() + with(d) { 4.dp.roundToPx() }) }) }
        Canvas(Modifier.fillMaxSize().well().semantics { contentDescription = "Calibration curve, $name: " + (if (lo >= 0) "from ${num(curve.slice(lo..hi).min(), 1)} to ${num(curve.slice(lo..hi).max(), 1)}\u00A0dB" else "no data") }) {
            val x = { f: Double -> (log10(f / 20) / 3).toFloat() * size.width }; val y = { db: Double -> (0.5 - db / 40).toFloat() * size.height }
            listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0).forEach { f -> drawLine(p.grid, Offset(x(f), 0f), Offset(x(f), size.height), 1f) }
            listOf(20.0, 10.0, 0.0, -10.0, -20.0).forEach { db -> drawLine(if (db == 0.0) p.gridZero else p.grid, Offset(0f, y(db)), Offset(size.width, y(db)), 1f) }
            fun path(r: IntRange) = Path().apply { r.forEachIndexed { n, i -> if (n == 0) moveTo(x(freqs[i]), y(curve[i])) else lineTo(x(freqs[i]), y(curve[i])) } }
            if (lo < 0) { drawPath(path(freqs.indices), p.muted, style = resultStroke(2)); return@Canvas }
            if (lo > 0) drawPath(path(0..lo), p.muted, style = resultStroke(2))
            if (hi < freqs.lastIndex) drawPath(path(hi..freqs.lastIndex), p.muted, style = resultStroke(2))
            drawPath(path(lo..hi), p.text1, style = Stroke(3.dp.toPx()))
        }
    }
}

/** The phone as a second microphone (10.42). */
const val PHONE_LEAD = "Put the phone at the driver’s head. Start a recording on the phone. Then play the test sound, and open the recording here."
const val PHONE_FORMATS = "M4A or WAV. In Voice Memos, set the audio quality to Compressed."
fun phoneNote(f: DoubleArray, lo: Int, hi: Int) = (if (lo >= 0) "Trusted from ${com.soundstage.dsp.audio.MicMath.rangeText(f[lo], f[hi])}, where the two microphones agree within 3\u00A0dB. " else "The two microphones agree at no frequency. ") +
    "The phone has no calibration file, so the app corrects half of the difference."

/** Road noise with the location allowed only while the app is open (DESIGN.md 10.33). */
const val BG_LOCATION_NOTE = "Road noise stops when the app closes: the location is allowed only while the app is open."


/** The state of the road-noise measurement for its row on Sound (DESIGN.md 10.35). */
fun roadMeasState(s: UiState): String = when {
    s.roadMeas.running -> "Measuring"
    s.roadMeas.slope != null && s.roadMeasAt > 0 -> "Measured ${com.soundstage.dsp.state.dayMonth(s.roadMeasAt)}"
    s.roadMeas.slope != null -> "Measured"
    s.roadMeas.count > 0 -> "Not finished"
    else -> "Not measured"
}

/** The value of one speed-range row: "Reference", "+5.5 dB", "4 of 10 s" (the wait mark on the range of the speed now), or empty (10.37). */
fun roadRowText(m: com.soundstage.dsp.state.RoadMeas, i: Int): Pair<Mark, String> {
    val rise = com.soundstage.dsp.audio.RoadMeasure.rises(m.levels)[i]
    val secs = m.secs.getOrElse(i) { 0 }
    return when {
        m.levels[i] != null && m.levels.indexOfFirst { it != null } == i -> Mark.OK to "Reference"
        rise != null -> Mark.OK to "+${num(rise, 1)}\u00A0dB"
        m.running && m.recording == i -> Mark.WAIT to "$secs of ${com.soundstage.dsp.audio.RoadMeasure.FILL_S}\u00A0s"
        secs > 0 -> Mark.NONE to "$secs of ${com.soundstage.dsp.audio.RoadMeasure.FILL_S}\u00A0s"
        !m.running && m.count > 0 -> Mark.NONE to "Not measured"
        else -> Mark.OK to ""
    }
}

/** The fit in words: the rise per doubling of speed and the amount that puts back half of it. */
fun roadResult(slope: Double): String =
    "The bass noise rises ${num(slope, 1)}\u00A0dB each time the speed doubles. A boost amount of ${com.soundstage.dsp.audio.RoadMeasure.amount(slope)}% puts back half of that rise."

/**
 * Measure road noise (DESIGN.md 10.35, 10.37): the bass noise in 5 speed ranges, recorded by itself while the car drives as usual; the fit sets
 * the boost amount, with Undo. The measurement goes on when the sheet closes.
 */
@Composable
fun ColumnScope.RoadMeasureSheet(c: Controller, s: UiState, @Suppress("UNUSED_PARAMETER") host: Host, live: Boolean) {
    val p = LocalPal.current
    val m = s.roadMeas; val slope = m.slope
    val sug = slope?.let { com.soundstage.dsp.audio.RoadMeasure.amount(it) }
    val canApply = !m.running && sug != null && sug != s.fx.roadAmt
    SheetBar(c, s, "Measure road noise", { if (live) c.closeSheet() }, when {
        m.running -> ({ Pill("Stop", alt = "Start measuring", enabled = live) { c.stopRoadMeasure() } })
        canApply -> ({ Pill("Set boost to $sug%", primary = true, enabled = live) { c.applyRoadMeasure() } })
        else -> ({ Pill("Start measuring", primary = slope == null, enabled = live) { c.startRoadMeasure() } })
    })
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = S.group), verticalArrangement = Arrangement.spacedBy(S.section)) {
        if (!m.running && m.count == 0) Note(ROAD_MEAS_INTRO)
        m.error?.let { Status(Mark.CAUTION, it) }
        Section("Bass noise, compared with the slowest range", footer = if (slope != null && !m.running) ({ Column(verticalArrangement = Arrangement.spacedBy(S.tight)) {
            Txt(roadResult(slope), T.body, p.text1); Txt("Measured on one road. A rougher road is louder.", T.cap, p.text2) } }) else null) {
            if (m.running) GroupRow("Speed now", value = s.fx.speedKmh?.let { "${it.roundToInt()}\u00A0km/h" } ?: "Waiting for the GPS speed")
            com.soundstage.dsp.audio.RoadMeasure.RANGES.forEachIndexed { i, (lo, hi) ->
                val (mk, t) = roadRowText(m, i)
                LabelRow("$lo–$hi\u00A0km/h", i == 0 && !m.running, style = T.label) { StateText(mk, t) } }
        }
        if (canApply) Pill("Measure again", enabled = live) { c.startRoadMeasure() }
    }
}

const val ROAD_MEAS_INTRO = "Needs the USB microphone and the GPS speed. Drive as usual: the app records each second at a steady speed, 10\u00A0s in each speed range below, in any order. It plays nothing. Put the microphone at your head. Close the windows and turn the fan off."
