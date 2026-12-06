package com.soundstage.dsp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.ThemeMode
import com.soundstage.dsp.state.UiState
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

@Composable
fun ColumnScope.PresetsScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    var selId by rememberSaveable { mutableStateOf(s.activeId) }
    val sel = s.presets.firstOrNull { it.id == selId } ?: s.active ?: return
    Row(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt("${s.presets.size} ${if (s.presets.size == 1) "preset" else "presets"}", T.head, modifier = Modifier.weight(1f))
                Pill("Import file") { host.pickPresetFile() }
                Pill("Import QR image") { host.pickQrImage() }
            }
            s.importError?.let { Status(Mark.CAUTION, "Not imported: $it") }
            if (s.bHint && s.presetB == null) Status(Mark.CAUTION, "B is empty: choose a preset, then push Load to B")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(s.presets, key = { it.id }) { pr ->
                    val on = pr.id == sel.id
                    Bordered(on, Modifier.fillMaxWidth().height(56.dp).semantics { selected = on }.tap { selId = pr.id }) {
                        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Txt(pr.name, T.body, weight = W.medium, maxLines = 1)
                            Txt(when { pr.id == s.activeId -> if (s.dirty) ", in use, changed" else ", in use"; pr.readOnly -> ", read-only"; else -> "" }, T.body, p.text3, maxLines = 1, modifier = Modifier.weight(1f))
                            Canvas(Modifier.width(180.dp).height(44.dp)) {
                                val path = Path()
                                (0..90).forEach { i -> val f = 20 * 1000.0.pow(i / 90.0); val x = (log10(f / 20) / 3).toFloat() * size.width
                                    val y = (0.5f - (Eq.curveDb(pr.bands, f) * 1.6 / 30).toFloat()) * size.height; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
                                drawLine(p.gridZero, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
                                drawPath(path, p.text1, style = Stroke(3f))
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
        Column(Modifier.width(440.dp).fillMaxHeight().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val inUse = sel.id == s.activeId
            Txt(sel.name, T.head)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (inUse) (if (s.dirty) "Revert to saved" else "In use") else "Load", enabled = !inUse || s.dirty, modifier = Modifier.weight(1f)) { if (inUse) c.revert() else c.requestLoad(sel.id) }
                Pill(if (s.bId == sel.id) "On B" else "Load to B", enabled = s.bId != sel.id, modifier = Modifier.weight(1f)) { c.loadToB(sel.id) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Rename", enabled = !sel.readOnly, modifier = Modifier.weight(1f)) { c.dialog(Dialog.Rename(sel.id, sel.name)) }
                Pill("Share", modifier = Modifier.weight(1f)) { c.exportJson(sel.id, compact = true)?.let { c.dialog(Dialog.Qr(sel.name, it)) } }
            }
            if (!sel.readOnly && !inUse) Pill("Delete preset") { c.delete(sel.id); selId = s.activeId }
            Spacer(Modifier.weight(1f))
            val saved = s.active?.readOnly == false && !s.dirty
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (saved) "Saved" else "Save", primary = !saved && s.dialog == null, enabled = !saved, modifier = Modifier.weight(1f)) { c.save() }
                Pill("Save as new", modifier = Modifier.weight(1f)) { c.dialog(Dialog.SaveAs((s.active?.name ?: "My tune") + " (copy)")) }
            }
        }
    }
}

@Composable
fun ColumnScope.SystemScreen(c: Controller, s: UiState) {
    val p = LocalPal.current
    val tab = s.sysTab
    Seg(listOf("This car", "Head unit", "System check", "Display"), tab, { c.setTab(Screen.SYSTEM, it) }, name = "System")
    Row(Modifier.weight(1f).fillMaxWidth()) {
        when (tab) {
            0 -> {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    listOf("Front doors" to "JL Audio C1-650x", "Dash" to "Kicker KSC270", "Rear doors" to "JL Audio C1-650x", "Sub" to "Harman Kardon, factory").forEachIndexed { i, (ch, m) ->
                        ListRow(i == 0) { Txt(ch, T.cap, p.text3, modifier = Modifier.width(96.dp)); Txt(m, weight = W.medium, modifier = Modifier.weight(1f)) }
                    }
                    ListRow { Seg(listOf("Head unit", "HK amp", "Other"), listOf("hu", "hk", "ext").indexOf(s.amp), { c.setAmp(listOf("hu", "hk", "ext")[it]) }, Modifier.weight(1f), fill = true, name = "Amplifier") }
                }
                Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
                PassiveFilterPanel(c, s, Modifier.weight(1.5f))
            }
            1 -> {
                Column(Modifier.weight(1f).padding(vertical = 8.dp).verticalScroll(rememberScrollState())) {
                    s.checks.forEachIndexed { i, r -> ListRow(i == 0) { Txt(r.label, weight = W.medium, modifier = Modifier.weight(1f)); Status(r.mark, r.value) } }
                }
                Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
                Column(Modifier.width(420.dp).padding(vertical = 8.dp)) {
                    ListRow(true) { Txt("Exact filters", weight = W.medium, modifier = Modifier.weight(1f)); Toggle(s.exact && s.chipWritable, "Exact filters", enabled = s.chipWritable) { c.setExact(it) } }
                    Spacer(Modifier.weight(1f))
                    Pill("Check again", modifier = Modifier.fillMaxWidth()) { c.runSystemCheck() }
                }
            }
            2 -> {
                Column(Modifier.weight(1f).padding(vertical = 8.dp).verticalScroll(rememberScrollState())) {
                    val rows = s.acoustic.ifEmpty { listOf("Left and right routing", "Head-unit fader", "Head-unit sub output", "HK amp step size", "Volume chain",
                        "Effects on CarPlay and Android Auto", "Delay calibration", "EQ model check").map { com.soundstage.dsp.state.CheckRow(it, "Not checked", Mark.NONE) } }
                    rows.forEachIndexed { i, r -> ListRow(i == 0, 52.dp) {
                        androidx.compose.foundation.layout.Box(Modifier.width(28.dp)) { Txt("${i + 1}", T.cap, p.text3, W.strong) }
                        Txt(r.label, weight = W.medium, modifier = Modifier.weight(1f)); Status(r.mark, r.value) } }
                }
                Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
                Column(Modifier.width(420.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (s.acousticRunning) Pill("Stop", modifier = Modifier.fillMaxWidth()) { c.stopRun() }
                    else Pill(if (s.acoustic.isEmpty()) "Run the system check" else "Check again", primary = true, modifier = Modifier.fillMaxWidth()) { c.dialog(Dialog.SystemCheckWarning) }
                    s.acousticResult?.let { Note(it) }
                }
            }
            else -> Column(Modifier.width(820.dp).padding(vertical = 8.dp)) {
                ListRow(true) { Txt("Theme", modifier = Modifier.weight(1f)); Seg(listOf("Automatic", "Night", "Day"), s.theme.ordinal, { c.setTheme(ThemeMode.entries[it]) }, name = "Theme") }
                ListRow { Txt("Driver side", modifier = Modifier.weight(1f)); Seg(listOf("Left", "Right"), if (s.driverRight) 1 else 0, { c.setDriverRight(it == 1) }, name = "Driver side") }
            }
        }
    }
}

@Composable
private fun PassiveFilterPanel(c: Controller, s: UiState, modifier: Modifier) {
    val p = LocalPal.current
    val m = s.pf[s.pfSel] ?: return
    Column(modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Passive filter", T.head, modifier = Modifier.weight(1f))
            Seg(listOf("Dash KSC270", "Door C1-650x"), if (s.pfSel == "dash") 0 else 1, { c.setPfSel(if (it == 0) "dash" else "door") }, name = "Speaker")
        }
        Canvas(Modifier.fillMaxWidth().height(88.dp).padding(start = 8.dp)) {
            val x = { f: Double -> (log10(f / 20) / 3).toFloat() * size.width }; val y = { db: Double -> ((12 - db.coerceIn(-34.0, 12.0)) / 46).toFloat() * size.height }
            drawLine(p.gridZero, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1f)
            fun line(fn: (Double) -> Double) = Path().apply { (0..140).forEach { i -> val f = 20 * 1000.0.pow(i / 140.0); if (i == 0) moveTo(x(f), y(fn(f))) else lineTo(x(f), y(fn(f))) } }
            m.labelHz?.let { fc -> drawPath(line { f -> -10 * log10(1 + (fc / f).pow(2)) }, p.text3, style = Stroke(2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))) }
            drawPath(line { m.db(it, false) }, p.text3, style = Stroke(2f))
            drawPath(line { m.db(it, true) }, p.text1, style = Stroke(3f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf("Real −3 dB point" to (m.minus3()?.let { "${it.toInt()} Hz" } ?: "None"), "Label value" to (m.labelHz?.let { "${it.toInt()} Hz at 4 Ω" } ?: "No filter"),
                "Phase at 700 Hz" to sgn(m.phaseAt700(), 0) + "°").forEach { (k, v) -> Column { Txt(k, T.cap, p.text3); Txt(v, weight = W.medium) } }
        }
        // all six values visible at once: two columns of three (no hidden rows under a scroll)
        fun r2(v: Double) = (v * 100).roundToLong() / 100.0              // rounds, so 0.1 + 0.2 does not become 0.29
        @Composable fun row(label: String, unit: String, v: Double, d: Int, step: Double, lo: Double, hi: Double, first: Boolean, set: (Double) -> com.soundstage.dsp.dsp.PassiveModel) =
            StepperRow(label, "%.${d}f".format(v) + if (unit.isEmpty()) "" else " $unit", first, small = true, onDec = { c.setPf(set(r2((v - step).coerceIn(lo, hi)))) }, onInc = { c.setPf(set(r2((v + step).coerceIn(lo, hi)))) })
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                row("Capacitor", "µF", m.cUf, 0, 1.0, 0.0, 300.0, true) { m.copy(cUf = it) }
                row("Coil", "mH", m.lMh, 2, 0.05, 0.0, 5.0, false) { m.copy(lMh = it) }
                row("Le", "mH", m.leMh, 2, 0.01, 0.0, 2.0, false) { m.copy(leMh = it) }
            }
            Column(Modifier.weight(1f)) {
                row("Re", "Ω", m.re, 1, 0.1, 1.0, 10.0, true) { m.copy(re = it) }
                row("Fs", "Hz", m.fs, 0, 5.0, 20.0, 2000.0, false) { m.copy(fs = it) }
                row("Qts", "", m.qts, 1, 0.1, 0.2, 4.0, false) { m.copy(qts = it) }
            }
        }
    }
}
