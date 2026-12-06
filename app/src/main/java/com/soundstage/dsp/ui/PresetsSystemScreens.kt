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
import com.soundstage.dsp.state.ThemeMode
import com.soundstage.dsp.state.UiState
import kotlin.math.log10
import kotlin.math.pow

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
            }
            s.importError?.let { Status(Mark.CAUTION, "Not imported: $it") }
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
                Pill(if (inUse) (if (s.dirty) "Revert to saved" else "In use") else "Load", enabled = !inUse || s.dirty, modifier = Modifier.weight(1f)) { if (inUse) c.load(sel.id) else c.requestLoad(sel.id) }
                Pill(if (s.bId == sel.id) "On B" else "Load to B", enabled = s.bId != sel.id, modifier = Modifier.weight(1f)) { c.loadToB(sel.id) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Rename", enabled = !sel.readOnly, modifier = Modifier.weight(1f)) { c.dialog(Dialog.Rename(sel.id, sel.name)) }
                Pill("Share", modifier = Modifier.weight(1f)) { c.exportJson(sel.id)?.let { host.sharePreset(sel.name, it) } }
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
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Seg(listOf("Head unit", "Display"), tab, { tab = it }, name = "System")
    Row(Modifier.weight(1f).fillMaxWidth()) {
        if (tab == 0) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp).verticalScroll(rememberScrollState())) {
                s.checks.forEachIndexed { i, r -> ListRow(i == 0) { Txt(r.label, weight = W.medium, modifier = Modifier.weight(1f)); Status(r.mark, r.value) } }
            }
            Box(Modifier.padding(horizontal = 24.dp)) { Hairline(true) }
            Column(Modifier.width(420.dp).padding(vertical = 8.dp)) {
                ListRow(true) { Txt("Exact filters", weight = W.medium, modifier = Modifier.weight(1f)); Toggle(s.exact && s.chipWritable, "Exact filters", enabled = s.chipWritable) { c.setExact(it) } }
                Spacer(Modifier.weight(1f))
                Pill("Check again", modifier = Modifier.fillMaxWidth()) { c.runSystemCheck() }
            }
        } else Column(Modifier.width(820.dp).padding(vertical = 8.dp)) {
            ListRow(true) { Txt("Theme", modifier = Modifier.weight(1f)); Seg(listOf("Automatic", "Night", "Day"), s.theme.ordinal, { c.setTheme(ThemeMode.entries[it]) }, name = "Theme") }
            ListRow { Txt("Driver side", modifier = Modifier.weight(1f)); Seg(listOf("Left", "Right"), if (s.driverRight) 1 else 0, { c.setDriverRight(it == 1) }, name = "Driver side") }
        }
    }
}
