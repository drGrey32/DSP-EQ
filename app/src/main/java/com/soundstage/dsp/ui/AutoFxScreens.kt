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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import com.soundstage.dsp.audio.AutoEq
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.UiState
import kotlin.math.log10

@Composable
fun ColumnScope.AutoScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current; val a = s.auto
    // steps
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Rad.r3)).background(p.s2).padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf("Microphone", "Level", "Measure", "Review").forEachIndexed { i, l ->
            val cur = a.step == i; val done = a.step > i
            val open = i <= 2 || a.result != null
            Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(Rad.r3)).background(if (cur) p.s3 else androidx.compose.ui.graphics.Color.Transparent)
                .semantics(mergeDescendants = true) { selected = cur }
                // steps 2 and 3 use the microphone: ask for it here too, not only from the Next button
                .tap(enabled = open) { if (i in 1..2) host.askMicPermission { c.autoStep(i) } else c.autoStep(i) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(p.s3), contentAlignment = Alignment.Center) {
                    if (done) Icon(Ic.check, p.text1, 16.dp) else Txt("${i + 1}", T.cap, weight = W.strong)
                }
                Spacer(Modifier.width(8.dp)); Txt(l, T.body, if (cur) p.text1 else if (done) p.text2 else p.text3, W.medium)
            }
        }
    }
    a.error?.let { Status(Mark.CAUTION, it) }
    Row(Modifier.weight(1f).fillMaxWidth()) {
        when (a.step) {
            0 -> {
                Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp)) {
                    Txt("Microphone", T.head)
                    RadioRow(if (a.usbPresent) "USB measurement microphone" else "USB measurement microphone: not connected", a.usbMic, true, a.usbPresent) { c.setMic(true) }
                    RadioRow("Built-in microphone", !a.usbMic, false) { c.setMic(false) }
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Pill("Load calibration file") { host.pickCalibrationFile() }
                        a.calibrationName?.let { Status(Mark.OK, it) }
                    }
                }
                Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
                Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp)) {
                    Txt("Target curve", T.head)
                    listOf("ref" to "Reference car curve", "flat" to "Flat", "warm" to "Warm").forEachIndexed { i, (k, l) -> RadioRow(l, a.target == k, i == 0) { c.setTarget(k) } }
                    Spacer(Modifier.weight(1f))
                    Pill("Next: set the level", primary = true, modifier = Modifier.align(Alignment.End)) { host.askMicPermission { c.autoStep(1) } }
                }
            }
            1 -> Column(Modifier.fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Txt("Set the volume for measurement", T.sub)
                Note("Turn the volume up until the bar is between the marks. The radio or Bluetooth source does not come back by itself.")
                Box(Modifier.fillMaxWidth().height(20.dp).semantics { contentDescription = "Measurement level ${a.levelPct}" }) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(Rad.r1)).background(p.s3))
                    Box(Modifier.fillMaxWidth(a.levelPct / 100f).fillMaxHeight().clip(RoundedCornerShape(Rad.r1)).background(p.accent))
                    Row(Modifier.fillMaxSize()) { Spacer(Modifier.weight(55f)); Box(Modifier.weight(22f).fillMaxHeight().border(3.dp, p.text1)); Spacer(Modifier.weight(23f)) }
                }
                if (a.noise && a.levelPct > 30 && a.levelPct !in 55..77) Status(Mark.CAUTION, if (a.levelPct > 77) "Too loud. Turn the volume down." else "Too quiet. Turn the volume up.")
                Spacer(Modifier.weight(1f))
                Row { Pill(if (a.noise) "Stop the noise" else "Play pink noise") { c.setNoise(!a.noise) }; Spacer(Modifier.weight(1f)); Pill("Next: measure", primary = true) { host.askMicPermission { c.autoStep(2) } } }
            }
            2 -> {
                BoxWithConstraints(Modifier.width(440.dp).fillMaxHeight().padding(vertical = 8.dp).clip(RoundedCornerShape(Rad.r2)).background(p.well)) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cx = size.width / 2; val cy = size.height / 2
                        drawOval(p.s2, Offset(cx - 62.dp.toPx(), cy - 76.dp.toPx()), androidx.compose.ui.geometry.Size(124.dp.toPx(), 152.dp.toPx()))
                    }
                    // markers placed from the real size of the well, not from a fixed 440 × 300
                    val w = maxWidth; val h = maxHeight
                    listOf(0.5f to 0.22f, 0.22f to 0.5f, 0.78f to 0.5f, 0.32f to 0.8f, 0.68f to 0.8f).forEachIndexed { i, (x, y) ->
                        val done = a.positionsDone > i; val now = a.measuring && a.positionsDone == i
                        Box(Modifier.padding(start = w * x - 24.dp, top = h * y - 24.dp)) {
                            Box(Modifier.size(48.dp).clip(CircleShape).background(if (done) p.text1 else if (now) p.accentFill else p.s3), contentAlignment = Alignment.Center) {
                                Txt("${i + 1}", T.body, if (done) p.bg else if (now) p.onAccent else p.text2, W.strong)
                            }
                        }
                    }
                }
                Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
                Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Note("Hold the microphone at each place, at ear height.")
                    Txt(if (a.positionsDone >= 5) "All 5 measured" else if (a.measuring) "Position ${a.positionsDone + 1} of 5" else "${a.positionsDone} of 5 measured", T.value)
                    a.paused?.let { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Status(Mark.CAUTION, it); Pill("Continue") { c.resumeMeasure() } } }
                    Spacer(Modifier.weight(1f))
                    if (a.measuring) Pill("Stop", modifier = Modifier.align(Alignment.End)) { c.stopRun() }
                    else Pill("Start measurement", primary = true, modifier = Modifier.align(Alignment.End)) { c.measurePositions() }
                }
            }
            else -> {
                Box(Modifier.weight(1f).fillMaxHeight().padding(start = 48.dp, bottom = 28.dp, top = 8.dp).clip(RoundedCornerShape(Rad.r2)).background(p.well)) {
                    val f = a.freqs; val m = a.measured; val r = a.result
                    // the signature moment (400 ms): the corrected curve comes in once per result
                    val reveal = remember(r) { Animatable(0f) }
                    LaunchedEffect(r) { reveal.animateTo(1f, tween(400)) }
                    if (f != null && m != null && r != null) Canvas(Modifier.fillMaxSize()) {
                        val x = { hz: Double -> (log10(hz / 20) / 3).toFloat() * size.width }; val y = { db: Double -> (0.5 - db / 30).toFloat().coerceIn(0f, 1f) * size.height }
                        val mid = f.indices.filter { f[it] in 200.0..2000.0 }; val off = mid.sumOf { m[it] - AutoEq.target(f[it], a.target) } / mid.size
                        fun line(v: (Int) -> Double) = Path().apply { f.indices.forEach { i -> if (i == 0) moveTo(x(f[i]), y(v(i))) else lineTo(x(f[i]), y(v(i))) } }
                        drawPath(line { m[it] - off }, p.bands[6], style = Stroke(2.5f))
                        drawPath(line { AutoEq.target(f[it], a.target) }, p.text3, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f))))
                        drawPath(line { m[it] - off + Eq.curveDb(r, f[it]) }, p.text1, alpha = reveal.value, style = Stroke(3f))
                    }
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Txt("Measured", T.cap, p.bands[6]); Txt("Target", T.cap, p.text3); Txt("After correction", T.cap, p.text1)
                    }
                }
                Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
                Column(Modifier.width(380.dp).fillMaxHeight().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row { Column(Modifier.weight(1f)) { Txt("Error before", T.cap, p.text3); Txt("±%.1f dB".format(a.errBefore), T.value) }
                        Column(Modifier.weight(1f)) { Txt("Error after", T.cap, p.text3); Txt("±%.1f dB".format(a.errAfter), T.value) } }
                    Note("Calculated from the measurement.")
                    Spacer(Modifier.weight(1f))
                    Pill("Save as preset and use it", primary = true, modifier = Modifier.fillMaxWidth()) { c.dialog(Dialog.SaveAs("Auto-tune", a.result, false)) }
                    Pill("Save as preset and load to B", modifier = Modifier.fillMaxWidth()) { c.dialog(Dialog.SaveAs("Auto-tune", a.result, true)) }
                }
            }
        }
    }
}

@Composable
fun ColumnScope.FxScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current; val fx = s.fx
    val tab = s.fxTab
    Seg(listOf("Loudness and bass", "Road noise", "Volume chain", "Media effects"), tab, { c.setTab(Screen.FX, it) }, name = "Processing")
    Row(Modifier.weight(1f).fillMaxWidth()) {
        when (tab) {
            0 -> {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    ListRow(true) { Txt("Loudness", modifier = Modifier.weight(1f)); Seg(listOf("Off", "Chip", "App"), listOf("off", "chip", "app").indexOf(fx.loudMode), { c.setLoudMode(listOf("off", "chip", "app")[it]) }, name = "Loudness") }
                    StepperRow("Amount", "${fx.loudAmt} %", enabled = fx.loudMode == "app", onDec = { c.setLoud(amount = fx.loudAmt - 10) }, onInc = { c.setLoud(amount = fx.loudAmt + 10) })
                    StepperRow("Reference volume", "${fx.refVol}", enabled = fx.loudMode == "app", onDec = { c.setLoud(refVol = fx.refVol - 1) }, onInc = { c.setLoud(refVol = fx.refVol + 1) })
                    StepperRow("Stock speed volume", if (fx.speedVol == 0) "Off" else "${fx.speedVol} of 10", onDec = { c.setSpeedVol(fx.speedVol - 1) }, onInc = { c.setSpeedVol(fx.speedVol + 1) })
                }
                Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    val freqs = listOf("Through", "54 Hz", "68 Hz", "86 Hz", "108 Hz", "134 Hz", "172 Hz", "214 Hz")
                    ListRow(true) { Txt("Bass enhance", modifier = Modifier.weight(1f)); Toggle(fx.p2bOn, "Bass enhance") { c.setP2b(on = it) } }
                    StepperRow("Gain, front", "+${fx.p2bGainF} dB", enabled = fx.p2bOn, onDec = { c.setP2b(gainF = fx.p2bGainF - 1) }, onInc = { c.setP2b(gainF = fx.p2bGainF + 1) })
                    StepperRow("Gain, rear", "+${fx.p2bGainR} dB", enabled = fx.p2bOn, onDec = { c.setP2b(gainR = fx.p2bGainR - 1) }, onInc = { c.setP2b(gainR = fx.p2bGainR + 1) })
                    StepperRow("Frequency", freqs[fx.p2bFreq.coerceIn(0, 7)], enabled = fx.p2bOn, onDec = { c.setP2b(freq = fx.p2bFreq - 1) }, onInc = { c.setP2b(freq = fx.p2bFreq + 1) })
                }
            }
            1 -> Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                ListRow(true) { Txt("Road-noise compensation", modifier = Modifier.weight(1f)); Toggle(fx.roadOn, "Road-noise compensation") { on -> if (on) host.askLocationPermission { c.setRoad(on = true) } else c.setRoad(on = false) } }
                // a refusal (location or GPS) is shown here, at the switch, also while the switch is off
                if (!fx.roadOn && fx.speedNote != null) Box(Modifier.padding(top = 8.dp)) { Status(Mark.CAUTION, fx.speedNote) }
                StepperRow("Amount", "${fx.roadAmt} %", enabled = fx.roadOn, onDec = { c.setRoad(amount = fx.roadAmt - 10) }, onInc = { c.setRoad(amount = fx.roadAmt + 10) })
                StepperRow("Maximum", "+${fx.roadMax} dB", enabled = fx.roadOn, onDec = { c.setRoad(max = fx.roadMax - 1) }, onInc = { c.setRoad(max = fx.roadMax + 1) })
                if (fx.roadOn) Box(Modifier.padding(top = 8.dp)) {
                    when {
                        fx.speedNote != null -> Status(Mark.CAUTION, fx.speedNote)
                        fx.speedKmh == null -> Status(Mark.WAIT, "Waiting for the GPS speed")
                        else -> Note("%.0f km/h (GPS): +%.1f dB below 120 Hz".format(fx.speedKmh, fx.roadBoost()))
                    }
                }
                if (fx.roadOn && fx.speedVol > 0) Box(Modifier.padding(top = 8.dp)) { Status(Mark.CAUTION, "Stock speed volume is also on. The bass rises twice with speed.") }
            }
            2 -> {
                val v = s.vcheck
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    listOf(Triple("Android media stream", "Held at maximum by the head-unit service", "25 of 25"),
                        Triple("Head-unit volume", "Steering wheel and quick settings, 0 to 36", if (s.volume.huVol >= 0) "${s.volume.huVol} of 36" else "Not read"),
                        Triple("Volume offset", "Settings, Sound volume", if (s.volume.offsetUi >= 0) "${s.volume.offsetUi} %" else "Not read"),
                        Triple("HK amp volume", "Vehicle app, over CAN, 0 to 63", if (s.hk.vol >= 0) "${s.hk.vol} of 63" else "Not read")).forEachIndexed { i, (l, sub, value) ->
                        ListRow(i == 0) {
                            Box(Modifier.size(28.dp).clip(CircleShape).background(p.s3), contentAlignment = Alignment.Center) { Txt("${i + 1}", T.cap, weight = W.strong) }
                            Column(Modifier.weight(1f)) { Txt(l); Txt(sub, T.cap, p.text3) }
                            Txt(value, T.sub)
                        }
                    }
                }
                Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
                Column(Modifier.width(440.dp).fillMaxHeight().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Txt("Find the stage that clips", T.head)
                    if (!v.done && !v.running) Note("Plays a low tone at 4 volumes. About 1 minute.")
                    Column { (v.rows.ifEmpty { com.soundstage.dsp.state.Controller.VOLS.map { com.soundstage.dsp.state.CheckRow("Volume $it", "Not measured", Mark.NONE) } }).forEachIndexed { i, r ->
                        ListRow(i == 0, 48.dp) { Txt(r.label, weight = W.medium, modifier = Modifier.weight(1f)); Status(r.mark, r.value) } } }
                    v.error?.let { Status(Mark.CAUTION, it) }
                    if (v.done) {
                        Note(if (v.clipAbove == null) "No stage clips up to volume 36." else if (v.applied) "Applied. Volume 36 stays clean (calculated)." else "The head unit clips above volume ${v.clipAbove}.")
                        v.sugOffset?.let { Row { Txt("Volume offset", T.cap, p.text3, modifier = Modifier.weight(1f)); Txt("${v.before?.first} % to $it %", T.cap, weight = W.medium) } }
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        when {
                            v.running -> Pill("Stop") { c.stopRun() }
                            !v.done -> Pill("Run the volume check", primary = true) { c.dialog(Dialog.VolumeCheckWarning) }
                            v.applied -> { Pill("Applied", enabled = false) {}; v.before?.first?.takeIf { it >= 0 }?.let { b -> Pill("Restore offset $b %") { c.restoreVolume() } } }
                            else -> { Pill("Check again") { c.dialog(Dialog.VolumeCheckWarning) }; if (v.sugOffset != null) Pill("Apply this offset", primary = true) { c.applyVolumeSuggestion() } }
                        }
                    }
                }
            }
            else -> Column(Modifier.weight(1f).padding(vertical = 8.dp).verticalScroll(rememberScrollState())) {
                if (fx.effectsAvailable == false) Box(Modifier.padding(bottom = 8.dp)) { Status(Mark.CAUTION, "Android refused effects on the output: they do nothing on this head unit") }
                ListRow(true) {
                    Column(Modifier.weight(1f)) { Txt("Exact gain for media"); if (s.exact && s.chipWritable) Txt("Not needed: exact filters are on the chip", T.cap, p.text3) }
                    Toggle(fx.exactMedia && !(s.exact && s.chipWritable), "Exact gain for media", enabled = !(s.exact && s.chipWritable)) { c.setExactMedia(it) }
                }
                ListRow { Txt("Limiter at −1 dBFS", modifier = Modifier.weight(1f)); Toggle(fx.limiter, "Limiter at −1 dBFS") { c.setEffect(limiter = it) } }
                ListRow { Txt("Night compressor", modifier = Modifier.weight(1f)); Toggle(fx.compressor, "Night compressor") { c.setEffect(compressor = it) } }
            }
        }
    }
}
