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
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.UiState
import kotlin.math.log10

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.AutoScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current; val a = s.auto
    // steps
    // a track like the segmented control: 44 dp steps in a 48 dp track (SPACE-01)
    Row(Modifier.fillMaxWidth().background(p.control, RoundedCornerShape(Rad.r3)).padding(horizontal = S.s1, vertical = S.segInset), horizontalArrangement = Arrangement.spacedBy(S.s1)) {
        listOf("Microphone", "Level", "Measure", "Review").forEachIndexed { i, l ->
            val cur = a.step == i; val done = a.step > i
            val open = i <= 2 || a.result != null
            Row(Modifier.weight(1f).heightIn(min = S.hSeg).focusRing(Rad.r3).clip(RoundedCornerShape(Rad.r3)).background(if (cur) p.raised else androidx.compose.ui.graphics.Color.Transparent)
                .semantics(mergeDescendants = true) { selected = cur }
                // steps 2 and 3 use the microphone: ask for it here too, not only from the Next button
                .tap(enabled = open) { if (i in 1..2) host.askMicPermission { c.autoStep(i) } else c.autoStep(i) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(p.raised), contentAlignment = Alignment.Center) {
                    // icons only at 20 and 24 dp (ICON-06)
                    if (done) Icon(Ic.check, p.text1, 20.dp) else Txt("${i + 1}", T.capStrong)
                }
                // local tabs in the caption size, medium (NAV-55)
                Spacer(Modifier.width(S.relatedGap)); Txt(l, T.capMedium.trim(), if (cur) p.text1 else if (done) p.text2 else p.muted)
            }
        }
    }
    // a reserved line, so the steps below do not move when a caution comes (STATE-26, LAYOUT-08)
    Box(Modifier.fillMaxWidth().heightIn(min = S.s6 * fsk())) { a.error?.let { Status(Mark.CAUTION, it) } }
    MicRefused(c, s, host)
    Row(Modifier.weight(1f).fillMaxWidth()) {
        when (a.step) {
            0 -> {
                // each region scrolls when a large font size makes it taller than the pane (A11Y-13)
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = S.s2)) {
                    // what the run takes, before the first choice (A11Y-32)
                    Txt("5 positions, about 4\u00A0minutes. A USB measurement microphone is best.", T.body, p.text2, modifier = Modifier.padding(bottom = S.s2))
                    val usb = a.usbMic && a.usbPresent                  // a disabled radio is never shown chosen (audit P21)
                    // the group is named by its heading (COMP-30)
                    RadioGroup("Choose the microphone") {
                    RadioRow(if (a.usbPresent) "USB measurement microphone" else "USB measurement microphone: not connected", usb, true, a.usbPresent) { c.setMic(true) }
                    RadioRow("Head-unit microphone", !usb, false) { c.setMic(false) } }
                    // the head-unit microphone runs through noise reduction (AUDIT D7): said where it is chosen (audit P4)
                    if (!usb) Box(Modifier.padding(top = S.s2)) { Status(Mark.CAUTION, "Not reliable: this microphone has noise reduction.") }
                    Spacer(Modifier.weight(1f))
                    // the active calibration is named and can be removed; it is used with the USB microphone only (audit P3)
                    // the button goes under the name when they do not fit on one line (A11Y-13)
                    androidx.compose.foundation.layout.FlowRow(verticalArrangement = Arrangement.spacedBy(S.relatedGap), horizontalArrangement = Arrangement.spacedBy(S.s3)) {
                        if (a.calibrationName == null) Pill("Load calibration file") { host.pickCalibrationFile() }
                        // with the head-unit microphone the file is not used: no OK mark (second review P2-8)
                        else { Box(Modifier.align(Alignment.CenterVertically)) { Status(if (usb) Mark.OK else Mark.NONE, "Calibration: ${a.calibrationName}") }; Pill("Remove") { c.removeCalibration() } }
                    }
                    if (a.calibrationName != null && !usb) Note("The calibration file is used with the USB microphone only.")
                }
                Box(Modifier.padding(horizontal = S.panelInset)) { Hairline(true) }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = S.s2)) {
                    RadioGroup("Choose the target curve") { listOf("ref" to "Reference car curve", "flat" to "Flat", "warm" to "Warm").forEachIndexed { i, (k, l) -> RadioRow(l, a.target == k, i == 0) { c.setTarget(k) } } }
                    Spacer(Modifier.weight(1f))
                    // one line before the Android request says why it comes (PLAT-26)
                    if (!s.micGranted && s.micRefusals == 0) Note("The next step asks for the microphone, to measure the sound in the car.")
                    // the primary at the left of its row (LAYOUT-24); the verb names the step (COPY-04)
                    Pill("Set the level", primary = true) { host.askMicPermission { c.autoStep(1) } }
                }
            }
            1 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = S.s2), verticalArrangement = Arrangement.spacedBy(S.s6)) {
                Txt("Set the volume for measurement", T.sub)
                Note("Turn the volume up until the bar is between the marks.")
                Status(Mark.CAUTION, "The radio or Bluetooth source does not come back by itself")
                // the target is drawn as a band (55–77 %); the level bar is narrower than the band (DATA-43)
                Box(Modifier.fillMaxWidth().height(24.dp).semantics { contentDescription = "Measurement level"; stateDescription = if (a.levelPct < 0) "Not measured yet" else "${a.levelPct}\u00A0%, target 55 to 77\u00A0%"
                    progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(a.levelPct.coerceAtLeast(0).toFloat(), 0f..100f) }) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(Rad.r1)).background(p.control).border(1.dp, p.edge, RoundedCornerShape(Rad.r1)))
                    Row(Modifier.fillMaxSize()) { Spacer(Modifier.weight(55f)); Box(Modifier.weight(22f).fillMaxHeight().background(p.track)); Spacer(Modifier.weight(23f)) }
                    // empty before the first read (DATA-07)
                    if (a.levelPct > 0) Box(Modifier.fillMaxWidth(a.levelPct / 100f).height(8.dp).align(Alignment.CenterStart).clip(RoundedCornerShape(4.dp)).background(p.accent))
                }
                // the number and the limits at the marks (DATA-42)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Spacer(Modifier.weight(53f)); Txt("55", T.cap.num(), p.muted); Spacer(Modifier.weight(20f)); Txt("77", T.cap.num(), p.muted); Spacer(Modifier.weight(17f))
                    // live data has a steady dot and the word (DATA-17)
                    if (a.noise && a.levelPct >= 0) { Box(Modifier.size(8.dp).clip(CircleShape).background(p.specEdge)); Spacer(Modifier.width(S.relatedGap)); Txt("Live", T.cap, p.text2, maxLines = 1); Spacer(Modifier.width(S.s3)) }
                    Txt(if (a.levelPct < 0) "—" else "${a.levelPct}\u00A0%", T.head.num()) }
                // shows after 2 s outside the marks, ends after 1 s back inside with a margin (CALM-08)
                if (a.noise && a.levelCaution != 0) Status(Mark.CAUTION, if (a.levelCaution > 0) "Too loud. Turn the volume down." else "Too quiet. Turn the volume up.")
                Spacer(Modifier.weight(1f))
                // the row at the left of the pane (LAYOUT-24), the primary last in it, as in the dialogs (COMP-03); the noise
                // button keeps its width (COMP-41)
                Row(horizontalArrangement = Arrangement.spacedBy(S.relatedGap)) { Pill(if (a.noise) "Stop the noise" else "Play pink noise", alt = "Play pink noise") { c.setNoise(!a.noise) }
                    Pill("Measure", primary = true) { host.askMicPermission { c.autoStep(2) } } }
            }
            2 -> {
                BoxWithConstraints(Modifier.width(440.dp).fillMaxHeight().padding(vertical = S.s2).well()) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cx = size.width / 2; val cy = size.height / 2
                        drawOval(p.control, Offset(cx - 62.dp.toPx(), cy - 76.dp.toPx()), androidx.compose.ui.geometry.Size(124.dp.toPx(), 152.dp.toPx()))
                    }
                    // markers placed from the real size of the well, not from a fixed 440 × 300
                    val w = maxWidth; val h = maxHeight
                    listOf(0.5f to 0.22f, 0.22f to 0.5f, 0.78f to 0.5f, 0.32f to 0.8f, 0.68f to 0.8f).forEachIndexed { i, (x, y) ->
                        val done = a.positionsDone > i; val now = a.measuring && a.positionsDone == i
                        Box(Modifier.padding(start = w * x - S.h48 / 2, top = h * y - S.h48 / 2)) {
                            // the position now: an accent ring, not a fill; the fill is only for the rail tile and the primary (LAYOUT-32)
                            Box(Modifier.size(S.h48).clip(CircleShape).background(if (done) p.text1 else p.raised).then(if (now) Modifier.border(3.dp, p.accent, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                                Txt("${i + 1}", T.bodyStrong, if (done) p.bg else if (now) p.text1 else p.text2)
                            }
                        }
                    }
                }
                Box(Modifier.padding(horizontal = S.panelInset)) { Hairline(true) }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = S.s2), verticalArrangement = Arrangement.spacedBy(S.s4)) {
                    Note("Hold the microphone at each place, at ear height.")
                    // a count in the head size, not a value (TYPE-16)
                    Txt(if (a.positionsDone >= 5) "All 5 measured" else if (a.measuring) "Position ${a.positionsDone + 1} of 5" else "${a.positionsDone} of 5 measured", T.head.num())
                    a.paused?.let { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s3)) { Status(Mark.CAUTION, it); Pill("Measure again") { c.resumeMeasure() } } }
                    Spacer(Modifier.weight(1f))
                    // the driver says when the microphone is in place (STATE-39); a Stop keeps the positions (STATE-05)
                    // the row at the left of the pane (LAYOUT-24), the primary last in it (COMP-03)
                    if (a.measuring && a.waitingNext) Row(horizontalArrangement = Arrangement.spacedBy(S.relatedGap)) {
                        Pill("Stop") { c.stopRun() }; Pill("Measure position ${a.positionsDone + 1}", primary = true) { c.nextPosition() } }
                    else if (a.measuring) Pill("Stop", alt = "Start measurement") { c.stopRun() }
                    else Pill(if (a.positionsDone in 1..4) "Measure position ${a.positionsDone + 1}" else "Start measurement", primary = true) { c.measurePositions() }
                }
            }
            else -> {
                // key with line samples, above the plot so it hides no curve; the corrected curve is a prediction from the
                // EQ model (audit P11, second review P2-4); the items wrap whole at a large font size (A11Y-13)
                Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = S.s2), verticalArrangement = Arrangement.spacedBy(S.s3)) {
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(start = S.axisGutter * fsk()), horizontalArrangement = Arrangement.spacedBy(S.s4), verticalArrangement = Arrangement.spacedBy(S.s1)) {
                    listOf(Triple("Measured", p.muted, true), Triple("Target", p.text2, true), Triple("Predicted after correction", p.text1, false)).forEach { (l, col, dash) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s2)) {
                            Canvas(Modifier.width(24.dp).height(4.dp)) { drawLine(col, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 3f, pathEffect = if (dash) PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) else null) }
                            Txt(l, T.cap, p.text2) } }
                }
                // the value labels in a gutter at the left, the frequency labels in one caption line under the plot
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(start = S.axisGutter * fsk(), bottom = S.s6 * fsk(), top = S.s3)) {
                ResultAxes(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
                // named with its content: the errors and the bands, as a table in words (A11Y-18, DATA-32)
                Box(Modifier.fillMaxSize().well().semantics { contentDescription = resultSummary(a) }) {
                    val f = a.freqs; val m = a.measured; val r = a.result
                    // the signature moment (400 ms): the corrected curve comes in once per result
                    val reveal = remember(r) { Animatable(0f) }
                    // reduced motion: the result shows at once (MOT-08)
                    // 400 ms the first 10 times, then 150 ms (MOT-51)
                    LaunchedEffect(r) { if (s.reducedMotion || r == null) reveal.snapTo(1f) else reveal.animateTo(1f, tween(c.revealMs())) }
                    if (f != null && m != null && r != null) Canvas(Modifier.fillMaxSize()) {
                        val x = { hz: Double -> (log10(hz / 20) / 3).toFloat() * size.width }; val y = { db: Double -> (0.5 - db / 30).toFloat().coerceIn(0f, 1f) * size.height }
                        val mid = f.indices.filter { f[it] in 200.0..2000.0 }; val off = mid.sumOf { m[it] - AutoEq.target(f[it], a.target) } / mid.size
                        fun line(v: (Int) -> Double) = Path().apply { f.indices.forEach { i -> if (i == 0) moveTo(x(f[i]), y(v(i))) else lineTo(x(f[i]), y(v(i))) } }
                        listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0).forEach { hz -> drawLine(p.grid, Offset(x(hz), 0f), Offset(x(hz), size.height), 1f) }
                        listOf(12.0, 6.0, 0.0, -6.0, -12.0).forEach { db -> drawLine(if (db == 0.0) p.gridZero else p.grid, Offset(0f, y(db)), Offset(size.width, y(db)), 1f) }
                        // Measured is the faint line, the prediction the bright one (second review P2-3)
                        // lines of 2 dp or more, at 3:1 or more in both themes (DATA-28, COL-18)
                        drawPath(line { m[it] - off }, p.muted, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 6f))))
                        drawPath(line { AutoEq.target(f[it], a.target) }, p.text2, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f))))
                        drawPath(line { m[it] - off + Eq.curveDb(r, f[it]) }, p.text1, alpha = reveal.value, style = Stroke(3.dp.toPx()))
                    }
                }
                }
                }
                Box(Modifier.padding(horizontal = S.panelInset)) { Hairline(true) }
                Column(Modifier.width(380.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = S.s2), verticalArrangement = Arrangement.spacedBy(S.s3)) {
                    // the value and its smaller unit on one baseline (DATA-02); the difference in words (DATA-49)
                    @Composable fun err(label: String, v: Double, m: Modifier) = Column(m) { Txt(label, T.cap, p.muted)
                        Row { Txt("±%.1f".format(v), T.value.num(), modifier = Modifier.alignByBaseline()); Spacer(Modifier.width(S.s1)); Txt("dB", T.body, p.muted, modifier = Modifier.alignByBaseline()) } }
                    Row { err("Error before", a.errBefore, Modifier.weight(1f)); err("Predicted error after", a.errAfter, Modifier.weight(1f)) }
                    val diff = a.errAfter - a.errBefore
                    Txt(sgn(diff) + "\u00A0dB " + if (diff <= 0) "better" else "worse", T.bodyStrong.num())
                    // what the result is cut to (DATA-16, DATA-13)
                    Note("At most 8 bands and +3\u00A0dB boost, scored from 60\u00A0Hz to 12\u00A0kHz.")
                    if (!a.usbMic) Status(Mark.CAUTION, "Measured with the head-unit microphone: not reliable")
                    Spacer(Modifier.weight(1f))
                    // the row at the left of the pane (LAYOUT-24), the primary last in it (COMP-03)
                    Row(horizontalArrangement = Arrangement.spacedBy(S.relatedGap)) {
                        Pill("Save to B") { c.dialog(Dialog.SaveAs("Auto-tune", a.result, true)) }
                        Pill("Save and use", primary = true) { c.dialog(Dialog.SaveAs("Auto-tune", a.result, false)) } }
                }
            }
        }
    }
}

@Composable
fun ColumnScope.FxScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current; val fx = s.fx
    val tab = s.fxTab
    Seg(listOf("Loudness and bass", "Road noise", "Volume chain", "Media effects"), tab, { c.setTab(Screen.FX, it) }, name = "Processing", tabs = true)
    Row(Modifier.weight(1f).fillMaxWidth()) {
        when (tab) {
            0 -> {
                // each region scrolls when a large font size makes it taller than the pane (A11Y-13)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = S.s2)) {
                    // the chip's own report decides Off or Chip (audit P1); App is the app's loudness with the chip loudness off
                    val loudIdx = when { fx.loudMode == "app" -> 2; fx.chipLoudness == null -> -1; fx.chipLoudness -> 1; else -> 0 }
                    ListRow(true) { Column(Modifier.weight(1f)) { Txt("Loudness"); if (loudIdx < 0) Txt(NOT_READ_WHY, T.cap, p.muted) }
                        Seg(listOf("Off", "Chip", "App"), loudIdx, { c.setLoudMode(listOf("off", "chip", "app")[it]) }, name = "Loudness") }
                    if (fx.loudMode == "app" && fx.chipLoudness == true) Box(Modifier.padding(vertical = S.s2)) { Status(Mark.CAUTION, "The sound chip loudness is also on: the bass rises twice. Choose App again.") }
                    StepperRow("Loudness amount", "${fx.loudAmt}\u00A0%", sub = if (fx.loudMode == "app") null else "Used with Loudness: App", enabled = fx.loudMode == "app", onDec = { c.setLoud(amount = fx.loudAmt - 10) }, onInc = { c.setLoud(amount = fx.loudAmt + 10) })
                    StepperRow("Flat at head-unit volume", "${fx.refVol}", sub = if (fx.loudMode == "app") "Louder than this: no loudness" else "Used with Loudness: App", enabled = fx.loudMode == "app", onDec = { c.setLoud(refVol = fx.refVol - 1) }, onInc = { c.setLoud(refVol = fx.refVol + 1) })
                }
                Box(Modifier.padding(horizontal = S.panelInset)) { Hairline(true) }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = S.s2)) {
                    val freqs = listOf("Full range", "54\u00A0Hz", "68\u00A0Hz", "86\u00A0Hz", "108\u00A0Hz", "134\u00A0Hz", "172\u00A0Hz", "214\u00A0Hz")
                    if (fx.p2bOn == null) ListRow(true) { Column(Modifier.weight(1f)) { Txt("Bass enhance"); Txt(NOT_READ_WHY, T.cap, p.muted) }; Status(Mark.NONE, "Not read") }
                    else SwitchRow("Bass enhance", fx.p2bOn, first = true) { c.setP2b(on = it) }
                    val on = fx.p2bOn == true; val hk = s.amp == "hk"
                    // with the HK amp only the front pair is heard: one gain, no rear row (audit P6)
                    StepperRow(if (hk) "Gain" else "Front gain", if (fx.p2bGainF < 0) "Not read" else "+${fx.p2bGainF}\u00A0dB", sub = if (on) null else "Used with Bass enhance on", enabled = on && fx.p2bGainF >= 0, onDec = { c.setP2b(gainF = fx.p2bGainF - 1) }, onInc = { c.setP2b(gainF = fx.p2bGainF + 1) })
                    if (!hk) StepperRow("Rear gain", if (fx.p2bGainR < 0) "Not read" else "+${fx.p2bGainR}\u00A0dB", enabled = on && fx.p2bGainR >= 0, onDec = { c.setP2b(gainR = fx.p2bGainR - 1) }, onInc = { c.setP2b(gainR = fx.p2bGainR + 1) })
                    StepperRow("Frequency", if (fx.p2bFreq < 0) "Not read" else freqs[fx.p2bFreq.coerceIn(0, 7)], enabled = on && fx.p2bFreq >= 0, onDec = { c.setP2b(freq = fx.p2bFreq - 1) }, onInc = { c.setP2b(freq = fx.p2bFreq + 1) })
                }
            }
            // one region at most 720 dp wide, so a label and its control stay close (audit P22)
            1 -> Column(Modifier.widthIn(max = 720.dp * fsk()).verticalScroll(LocalMemory.current.fxScroll[1]).padding(vertical = S.s2)) {
                // no location: the row offers "Allow location" and the switch stays off; the switch never asks (COMP-31)
                val located = host.locationAllowed()
                SwitchRow("Road-noise compensation", fx.roadOn && located, first = true, enabled = located || fx.roadOn,
                    // one line before the Android request says why it comes; after 2 refusals, Android's app page (PLAT-26)
                    sub = if (located || s.locRefusals > 0) null else ({ Txt("Android asks for the location. Only the speed is used.", T.cap, p.muted) }),
                    extra = if (located) null else ({ if (s.locRefusals >= 2) Pill("Open app settings") { host.openAppSettings() } else Pill("Allow location") { host.askLocationPermission { c.setRoad(on = true) } } })) { c.setRoad(on = it) }
                // a refusal (location or GPS) is shown here, at the switch, also while the switch is off
                if (!fx.roadOn && fx.speedNote != null) Box(Modifier.padding(top = S.s2)) { Status(Mark.CAUTION, fx.speedNote) }
                StepperRow("Boost amount", "${fx.roadAmt}\u00A0%", sub = if (fx.roadOn) null else "Used with Road-noise compensation on", enabled = fx.roadOn, onDec = { c.setRoad(amount = fx.roadAmt - 10) }, onInc = { c.setRoad(amount = fx.roadAmt + 10) })
                StepperRow("Maximum boost", "+${fx.roadMax}\u00A0dB", sub = if (fx.roadOn) null else "Used with Road-noise compensation on", enabled = fx.roadOn, onDec = { c.setRoad(max = fx.roadMax - 1) }, onInc = { c.setRoad(max = fx.roadMax + 1) })
                if (fx.roadOn) Box(Modifier.padding(top = S.s2)) {
                    when {
                        fx.speedNote != null -> Status(Mark.CAUTION, fx.speedNote)
                        fx.speedKmh == null -> Status(Mark.WAIT, "Waiting for the GPS speed")
                        else -> Note("%.0f\u00A0km/h (GPS): +%.1f\u00A0dB below 120\u00A0Hz".format(fx.speedKmh, fx.roadBoost()))
                    }
                }
                // the head unit's own speed volume sits here, next to the caution about it (design; audit P14)
                StepperRow("Stock speed volume", when { fx.speedVol < 0 -> "Not read"; fx.speedVol == 0 -> "Off"; else -> "${fx.speedVol} of 10" }, enabled = fx.speedVol >= 0,
                    onDec = { c.setSpeedVol(fx.speedVol - 1) }, onInc = { c.setSpeedVol(fx.speedVol + 1) })
                if (fx.roadOn && fx.speedVol > 0) Box(Modifier.padding(top = S.s2)) { Status(Mark.CAUTION, "Stock speed volume is also on. The bass rises twice with speed.") }
            }
            2 -> {
                val v = s.vcheck
                Column(Modifier.weight(1f).verticalScroll(LocalMemory.current.fxScroll[2]).padding(vertical = S.s2)) {
                    // the sub line says what is normal; a value below it gets a caution (second review P2-1)
                    val (mv, mmax) = s.volume.media
                    listOf(Triple("Android media stream", "The head-unit service holds it at maximum", if (mv < 0) "Not read" else "$mv of $mmax"),
                        Triple("Head-unit volume", "Steering wheel and quick settings, 0 to 36", if (s.volume.huVol >= 0) "${s.volume.huVol} of 36" else "Not read"),
                        Triple("Volume offset", "Settings, then Sound, then Volume", if (s.volume.offsetUi >= 0) "${s.volume.offsetUi}\u00A0%" else "Not read"),
                        Triple("Harman Kardon (HK) amp volume", "Vehicle app, over CAN, 0 to 63", if (s.hk.vol >= 0) "${s.hk.vol} of 63" else "Not read")).forEachIndexed { i, (l, sub, value) ->
                        ListRow(i == 0) {
                            Box(Modifier.size(28.dp).clip(CircleShape).background(p.raised), contentAlignment = Alignment.Center) { Txt("${i + 1}", T.capStrong) }
                            Column(Modifier.weight(1f)) { Txt(l); Txt(sub, T.cap, p.muted)
                                // a path in Android's settings has a button to it (COPY-30)
                                if (i == 2) TextBtn("Open sound settings") { host.openSoundSettings() } }
                            // the heading size, so the view keeps to 3 text sizes: 15, 18, 22 (LAYOUT-09)
                            Txt(value, T.head.num(), if (value == "Not read" || LocalHold.current?.driving == false) p.muted else p.text1)
                        }
                    }
                    if (mv in 0 until mmax) Box(Modifier.padding(top = S.s2)) { Status(Mark.CAUTION, "The media stream is not at maximum: all app sound is quieter.") }
                }
                Box(Modifier.padding(horizontal = S.panelInset)) { Hairline(true) }
                Column(Modifier.width(440.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = S.s2), verticalArrangement = Arrangement.spacedBy(S.s3)) {
                    Txt("Find where the sound distorts", T.head)
                    if (!v.done && !v.running) Note("Plays a low tone at 4 volumes. About 1\u00A0minute.")
                    Column { (v.rows.ifEmpty { com.soundstage.dsp.state.Controller.VOLS.map { com.soundstage.dsp.state.CheckRow("Volume $it", "Not measured", Mark.NONE) } }).forEachIndexed { i, r ->
                        LabelRow(r.label, i == 0) { Status(r.mark, r.value) } } }
                    v.error?.let { Status(Mark.CAUTION, it) }
                    if (v.done) {
                        // an acoustic test hears the whole chain: it cannot say which stage distorts (audit P12)
                        Note(if (v.clipAbove == null) "No distortion above 3\u00A0% up to volume 36, measured at 4 volumes." else if (v.applied) "Applied. Volume 36 stays below 3\u00A0% distortion (calculated)." else "Distortion goes above 3\u00A0% after volume ${v.clipAbove}.")
                        if (v.sending || v.restoring) Status(Mark.WAIT, "Sending the offset")
                        if (v.sendFailed) { Status(Mark.CAUTION, "The head unit did not confirm the offset. Look in Settings, then Sound, then Volume.")
                            Pill("Open sound settings") { host.openSoundSettings() } }
                        v.sugOffset?.let { Row { Txt("Volume offset", T.cap, p.muted, modifier = Modifier.weight(1f)); Txt("${v.before?.first}\u00A0% to $it\u00A0%", T.capMedium) } }
                    }
                    Spacer(Modifier.weight(1f))
                    // the row at the left of the pane (LAYOUT-24), the primary last in it (COMP-03); without the question, the caution
                    // stays at the button (CALM-10)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(S.s2), verticalAlignment = Alignment.CenterVertically) {
                        when {
                            v.running -> Pill("Stop", alt = "Run the volume check") { c.stopRun() }
                            !v.done -> { Pill("Run the volume check", primary = true) { c.requestVolumeCheck() }
                                if (s.skipVolumeWarning) Status(Mark.CAUTION, "Sound source does not come back", label = true) }
                            v.applied -> { v.before?.first?.takeIf { it >= 0 }?.let { b -> Pill("Restore offset $b\u00A0%" + if (v.beforeAt > 0) " from " + java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(v.beforeAt)) else "") { c.restoreVolume() } } }
                            v.sending || v.restoring -> Unit
                            // a second tap applies: the first one names the value (STATE-51)
                            else -> {
                                if (v.sugOffset != null) { var armed by remember(v.sugOffset) { mutableStateOf(false) }
                                    LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(5000); armed = false } }
                                    Pill("Check again") { c.requestVolumeCheck() }
                                    Pill(if (armed) "Tap again to apply ${v.sugOffset}\u00A0%" else "Apply offset ${v.sugOffset}\u00A0%", primary = true) { if (armed) c.applyVolumeSuggestion() else armed = true } }
                                else Pill("Check again") { c.requestVolumeCheck() } }
                        }
                    }
                }
            }
            else -> Column(Modifier.widthIn(max = 720.dp * fsk()).padding(vertical = S.s2).verticalScroll(LocalMemory.current.fxScroll[3])) {
                if (fx.effectsAvailable == false) Box(Modifier.padding(bottom = S.s2)) { Status(Mark.CAUTION, "Android refused effects on the output: they do nothing on this head unit.") }
                // the whole row is the switch's target (COMP-42)
                val exactOn = s.exact && s.chipWritable
                SwitchRow("Media gain correction", fx.exactMedia && !exactOn, first = true, enabled = !exactOn,
                    sub = if (exactOn) ({ Txt("Not needed: exact filters are on the sound chip", T.cap, p.muted) }) else null) { c.setExactMedia(it) }
                SwitchRow("Limiter at −1 dBFS", fx.limiter) { c.setEffect(limiter = it) }
                SwitchRow("Night compressor", fx.compressor) { c.setEffect(compressor = it) }
            }
        }
    }
}

/** The auto-tune result in words: the errors, then each band as a row of a table (A11Y-18, DATA-32). */
fun resultSummary(a: com.soundstage.dsp.state.AutoTune): String {
    val r = a.result ?: return "Auto-tune result: not measured yet"
    return "Auto-tune result: error before ±%.1f\u00A0dB, predicted error after ±%.1f\u00A0dB. ".format(java.util.Locale.ROOT, a.errBefore, a.errAfter) +
        "${r.size} ${if (r.size == 1) "band" else "bands"}. " + r.mapIndexed { i, b -> bandName(i, b) }.joinToString(". ")
}

/** Axis labels of the auto-tune result, outside the well (the same scale as Tune: 20 Hz–20 kHz, ±15 dB). */
@Composable
private fun ResultAxes(wPx: Float, hPx: Float) {
    val p = LocalPal.current; val d = androidx.compose.ui.platform.LocalDensity.current; val k = fsk()
    listOf(12, 6, 0, -6, -12).forEach { db ->
        val y = ((0.5 - db / 30.0) * hPx).toInt()
        Txt(if (db == 12) "+12\u00A0dB" else if (db == 0) "0" else sgn(db.toDouble(), 0), T.cap.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), p.muted, maxLines = 1,
            modifier = Modifier.width((S.axisGutter - S.s1) * k).offset { androidx.compose.ui.unit.IntOffset(with(d) { -(S.axisGutter * k).roundToPx() }, y - with(d) { (10.dp * k).roundToPx() }) })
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
    if (s.micRefusals == 0) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s3)) {
        Status(Mark.CAUTION, "Microphone not allowed: nothing can be measured.")
        if (s.micRefusals >= 2) Pill("Open app settings") { host.openAppSettings() }
        else Pill("Ask again") { host.askMicPermission { c.micAllowed() } }
    }
}
