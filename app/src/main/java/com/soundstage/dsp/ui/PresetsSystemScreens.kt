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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.ui.semantics.heading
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
    // the list keeps its scroll position while the screen is left (NAV-04)
    val list = LocalMemory.current.presetList
    // an imported preset is selected and scrolled into view (audit N11)
    // an app-made scroll glides in 250 ms, at once with reduced motion (MOT-30)
    androidx.compose.runtime.LaunchedEffect(s.imported) { if (s.imported != null) { selId = s.presets.last().id; list.glideTo(s.presets.lastIndex, s.reducedMotion) } }
    val sel = s.presets.firstOrNull { it.id == selId } ?: s.active ?: return
    Row(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = S.s2), verticalArrangement = Arrangement.spacedBy(S.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s3)) {
                Txt("${s.presets.size} ${if (s.presets.size == 1) "preset" else "presets"}", T.head.num(), modifier = Modifier.weight(1f).semantics { heading() })
                Pill("Import file") { host.pickPresetFile() }
                Pill("Import QR image") { host.pickQrImage() }
            }
            // a reserved line, so the list does not move when a status comes (LAYOUT-08)
            Box(Modifier.fillMaxWidth().heightIn(min = S.s6 * fsk())) { when {
                s.importError != null -> Status(Mark.CAUTION, "Not imported: ${s.importError}")
                s.imported != null -> Status(Mark.OK, "Imported “${s.imported}”" + if (s.importedDup) ", a second copy" else "")
                s.bHint && s.presetB == null -> Status(Mark.NONE, "B is empty. Choose a preset and tap Load to B")
            } }
            LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(S.s1)) {
                items(s.presets, key = { it.id }) { pr ->
                    val on = pr.id == sel.id
                    // only the selected row has a fill (brief: no card fills; second review N2-10)
                    // 64 dp rows while the car moves (A11Y-36)
                    val rowH = if (s.moving) S.h64 else S.h56
                    Bordered(on, Modifier.fillMaxWidth().heightIn(min = rowH).semantics { selected = on }.tap { selId = pr.id }, fill = on) {
                        Row(Modifier.fillMaxWidth().heightIn(min = rowH).padding(horizontal = S.s4), verticalAlignment = Alignment.CenterVertically) {
                            // the state is apart from the name, which can hold commas (audit N19); the name gets the room
                            // first (second review N2-2)
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                // two lines at a very large font size, so the name is not cut (A11Y-13)
                                Txt(pr.name, T.bodyMedium, maxLines = if (large()) 2 else 1, modifier = Modifier.weight(1f, false))
                                Spacer(Modifier.width(S.s3))
                                Txt(when { pr.id == s.activeId -> if (s.dirty) "In use, changed" else "In use"; pr.readOnly -> "Read-only"; else -> "" }, T.cap, p.muted, maxLines = 1)
                            }
                            // the tag keeps 16 dp from the curve (A11Y-13); the curve gives room at a large font size
                            Spacer(Modifier.width(S.groupGap))
                            Canvas(Modifier.width(180.dp / fsk()).height(44.dp)) {
                                val path = Path()
                                (0..90).forEach { i -> val f = 20 * 1000.0.pow(i / 90.0); val x = (log10(f / 20) / 3).toFloat() * size.width
                                    val y = (0.5f - (Eq.curveDb(pr.bands, f) * 1.6 / 30).toFloat()) * size.height; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
                                drawLine(p.gridZero, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
                                drawPath(path, p.text1, style = Stroke(2.dp.toPx()))          // lines at least 2 dp (DATA-28)
                            }
                        }
                    }
                }
                // presets deleted in this session can come back (A11Y-26, STATE-07)
                if (s.trash.isNotEmpty()) item(key = "trash") { Txt("Recently deleted", T.cap, p.muted, modifier = Modifier.padding(top = S.s3, start = S.s4)) }
                items(s.trash, key = { "t" + it.second.id }) { (_, pr) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = S.h56).padding(horizontal = S.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s3)) {
                        Txt(pr.name, T.body, p.text2, maxLines = 1, modifier = Modifier.weight(1f)); Pill("Restore") { c.restore(pr.id) }
                    }
                }
            }
        }
        Box(Modifier.padding(horizontal = S.panelInset)) { Hairline(true) }
        Column(Modifier.width(440.dp).fillMaxHeight().padding(vertical = S.s2), verticalArrangement = Arrangement.spacedBy(S.s2)) {
            val inUse = sel.id == s.activeId
            Txt(sel.name.ifBlank { "this preset" }, T.head)
            Row(horizontalArrangement = Arrangement.spacedBy(S.s2)) {
                // Load is the primary; "In use" is said once, at the row (TELL-37, TELL-48)
                Pill(if (inUse && s.dirty) "Revert to saved" else if (inUse) "Loaded" else "Load", primary = !inUse, enabled = !inUse || s.dirty, modifier = Modifier.weight(1f), whileDriving = !inUse) { if (inUse) c.revert() else c.requestLoad(sel.id) }
                Pill(if (s.bId == sel.id) "On B" else "Load to B", enabled = s.bId != sel.id, modifier = Modifier.weight(1f), whileDriving = true) { c.loadToB(sel.id) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(S.s2)) {
                Pill("Rename", enabled = !sel.readOnly, modifier = Modifier.weight(1f)) { c.dialog(Dialog.Rename(sel.id, sel.name)) }
                Pill("Share", modifier = Modifier.weight(1f)) { c.exportJson(sel.id, compact = true)?.let { c.dialog(Dialog.Qr(sel.name, it)) } }
            }
            // shown always; off with its reason for a read-only or in-use preset (NAV-43); it names the preset (STATE-43); a quiet
            // text button, 16 dp apart from the others (TELL-37)
            Spacer(Modifier.height(S.s2))
            TextBtn("Delete “${midCut(sel.name.ifBlank { "this preset" }, 24)}”", enabled = !sel.readOnly && !inUse) { c.delete(sel.id); selId = s.activeId }
            if (sel.readOnly || inUse) Txt(if (sel.readOnly) "A read-only preset cannot be deleted" else "The preset in use cannot be deleted", T.cap, p.muted)
            Spacer(Modifier.weight(1f))
            // one Save (in the header); the copy acts on the preset in use, and says so (audit N3, N4)
            Hairline()
            Pill("Save a copy of the preset in use", modifier = Modifier.fillMaxWidth()) { c.dialog(Dialog.SaveAs((s.active?.name ?: "My preset") + " (copy)")) }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.SystemScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    val tab = s.sysTab
    Seg(listOf("This car", "Head unit", "System check", "Display"), tab, { c.setTab(Screen.SYSTEM, it) }, name = "System", tabs = true)
    Row(Modifier.weight(1f).fillMaxWidth()) {
        when (tab) {
            0 -> {
                // at a very large font size the two regions share the width equally, so a speaker name keeps whole words (A11Y-13)
                Column(Modifier.weight(1f).padding(vertical = S.s2).verticalScroll(LocalMemory.current.systemScroll[0])) {
                    // entered for this car, not read from it (TELL-12, DATA-10)
                    Txt("Speakers in this car", T.head, modifier = Modifier.semantics { heading() })
                    Txt("Entered, not read from the car", T.cap, p.muted, modifier = Modifier.padding(bottom = S.s2))
                    // each model can be changed: Change opens a name field (DATA-10, TELL-12)
                    com.soundstage.dsp.state.SPEAKER_PLACES.forEachIndexed { i, (k, ch) -> val m = s.speakerModels[k] ?: ""
                        ListRow(i == 0) {
                            // the place over the model, so the model gets the full width and keeps whole words (design; A11Y-13)
                            Column(Modifier.weight(1f)) { Txt(ch, T.cap, p.muted); Txt(m, T.bodyMedium) }
                            TextBtn("Change", modifier = Modifier.semantics { contentDescription = "Change the speaker in the ${ch.lowercase()}" }) { c.dialog(Dialog.SpeakerModel(k, m)) } }
                    }
                    // a label, and options that do not reuse the tab name "Head unit" (audit N6)
                    // "HK" in full once on the screen, at the label, so the segment stays short at a large font size (COPY-44)
                    // three choices: a radio group under its heading (COMP-66, design)
                    Box(Modifier.padding(top = S.s4)) { Column { RadioGroup("Amplifier") {
                        listOf("hu" to "Built-in", "hk" to "Factory Harman Kardon (HK)", "ext" to "Other").forEachIndexed { i, (k, l) -> RadioRow(l, s.amp == k, i == 0) { c.setAmp(k) } } } } }
                }
                Box(Modifier.padding(horizontal = S.panelInset)) { Hairline(true) }
                PassiveFilterPanel(c, s, Modifier.weight(if (large()) 1f else 1.5f))
            }
            // as the design: what the app found on the left, the ways it controls the sound on the right (audit N8)
            1 -> {
                val paths = setOf("Head-unit service", "Direct chip access", "Media effects", "Media spectrum")
                Column(Modifier.weight(1f).padding(vertical = S.s2).verticalScroll(LocalMemory.current.systemScroll[1])) {
                    // the loading line only after 500 ms (STATE-03); normal states are plain text (CALM-31)
                    if (delayedLoading(s.checks.isEmpty())) Status(Mark.WAIT, "Reading the head unit")
                    s.checks.filter { it.label !in paths }.forEachIndexed { i, r -> LabelRow(r.label, i == 0) { StateText(r.mark, r.value) } }
                }
                Box(Modifier.padding(horizontal = S.panelInset)) { Hairline(true) }
                // at a very large font size the two regions share the width equally (A11Y-13)
                Column((if (large()) Modifier.weight(1f) else Modifier.width(420.dp * fsk())).padding(vertical = S.s2)) {
                    Txt("Control paths", T.head, modifier = Modifier.padding(bottom = S.s2).semantics { heading() })
                    s.checks.filter { it.label in paths }.forEach { r -> LabelRow(r.label) { StateText(r.mark, r.value) } }
                    SwitchRow("Exact filters", s.exact && s.chipWritable, enabled = s.chipWritable) { c.setExact(it) }
                    Spacer(Modifier.weight(1f))
                    // "Read again": this tab reads; the System check tab measures (one word per action, audit N12)
                    Pill("Read again", modifier = Modifier.fillMaxWidth()) { c.runSystemCheck() }
                }
            }
            2 -> {
                Column(Modifier.weight(1f).padding(vertical = S.s2).verticalScroll(LocalMemory.current.systemScroll[2])) {
                    // the same names as the run uses (second review N2-9)
                    val rows = s.acoustic.ifEmpty { listOf("Left and right routing", if (s.amp == "hk") "Harman Kardon (HK) amp fade" else "Head-unit fader", "Head-unit sub output", "Step size of the HK amp", "Volume chain",
                        "Effects on CarPlay and Android Auto", "Delay calibration", "EQ model check").map { com.soundstage.dsp.state.CheckRow(it, "Not checked", Mark.NONE) } }
                    rows.forEachIndexed { i, r -> ListRow(i == 0) {
                        androidx.compose.foundation.layout.Box(Modifier.width(28.dp)) { Txt("${i + 1}", T.capStrong, p.muted) }
                        Column(Modifier.weight(1f)) { Txt(r.label, T.bodyMedium)
                            // a value that names a place has a button to it (COPY-30)
                            if (r.value.endsWith("in Processing")) TextBtn("Open Processing") { c.go(Screen.FX); c.setTab(Screen.FX, 2) } }
                        Status(r.mark, r.value) } }
                }
                Box(Modifier.padding(horizontal = S.panelInset)) { Hairline(true) }
                Column(Modifier.width(420.dp).padding(vertical = S.s2).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(S.s3)) {
                    if (s.acousticRunning) Pill("Stop", modifier = Modifier.fillMaxWidth()) { c.stopRun() }
                    else Pill(if (s.acoustic.isEmpty()) "Run the system check" else "Check again", primary = true, modifier = Modifier.fillMaxWidth()) { c.requestSystemCheck() }
                    // without the question, the caution stays at the button (CALM-10)
                    if (!s.acousticRunning && s.skipSystemWarning) Status(Mark.CAUTION, "Sound source does not come back", label = true)
                    // the end of a run: how many pass, and one next step (STATE-20)
                    if (!s.acousticRunning && s.acoustic.isNotEmpty() && s.acoustic.none { it.mark == Mark.WAIT } && s.acousticResult?.startsWith("Measured") == true) {
                        val (head, next) = Controller.checkSummary(s.acoustic)
                        Txt(head, T.head.num()); next?.let { Note(it) }
                    }
                    // before the first run: what the list means (design; audit N24)
                    if (s.acoustic.isEmpty() && !s.acousticRunning) Note("All controls are shown. Some might have no effect in this car.")
                    // a failure is a caution with what to do next, not a grey note (audit N9)
                    // the owner's own Stop is not a fault: a plain note (CALM-03); a failure says cause and next step
                    s.acousticResult?.let { r -> if (r.startsWith("Stopped")) Note(r) else CHECK_NEXT[r]?.let { Status(Mark.CAUTION, "$r. " + if (s.acoustic.all { it.mark == Mark.NONE }) it.replace("check again", "run the check") else it) } ?: Note(r)
                        // the places the next step names have a button each (COPY-30)
                        if (r == BUSY) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.relatedGap), verticalArrangement = Arrangement.spacedBy(S.relatedGap)) {
                            Pill("Open Auto-tune") { c.go(Screen.AUTO) }; Pill("Open Processing") { c.go(Screen.FX); c.setTab(Screen.FX, 2) } } }
                }
            }
            // the display settings change no sound: on when the link is lost or the car moves
            // the rows in one 720 dp column, so a label and its control stay close (SPACE-13)
            else -> androidx.compose.runtime.CompositionLocalProvider(LocalHold provides null) { Column(Modifier.widthIn(max = 720.dp * fsk()).padding(vertical = S.s2).verticalScroll(LocalMemory.current.systemScroll[3])) {
                ListRow(true) { Txt("Theme", modifier = Modifier.weight(1f)); Seg(listOf("Automatic", "Night", "Day"), s.theme.ordinal, { c.setTheme(ThemeMode.entries[it]) }, name = "Theme") }
                ListRow { Txt("Driver side", modifier = Modifier.weight(1f)); Seg(listOf("Left", "Right"), if (s.driverRight) 1 else 0, { c.setDriverRight(it == 1) }, name = "Driver side") }
                // reduced motion in the app, apart from Android's setting (MOT-08)
                ListRow { Txt("Motion", modifier = Modifier.weight(1f)); Seg(listOf("System", "Reduced"), if (s.motionSetting == "reduced") 1 else 0, { c.setMotion(if (it == 1) "reduced" else "system") }, name = "Motion") }
                // a calm screen: the cabin light still and no spectrum (A11Y-34)
                SwitchRow("Calm", s.calm, sub = { Txt("Cabin light still, spectrum off", T.cap, p.muted) }) { c.setCalm(it) }
                // editing is off while the car moves; the speed comes from the GPS (PLAT-30)
                SwitchRow("Lock editing while driving", s.driveLock, sub = s.driveLockNote?.takeIf { s.driveLock }?.let { n -> { Status(Mark.CAUTION, n) } },
                    // after 2 refusals, Android's app page (PLAT-26)
                    extra = if (s.driveLock && s.driveLockNote != null) ({ if (s.locRefusals >= 2) Pill("Open app settings") { host.openAppSettings() } else Pill("Allow location") { host.askLocationPermission { c.driveLockAllowed() } } }) else null) { c.setDriveLock(it) }
                // the notification is set per channel in Android (CALM-20)
                ListRow { Txt("Notification", modifier = Modifier.weight(1f)); Pill("Open notification settings") { host.openNotificationSettings() } }
            } }
        }
    }
}

/** The result of a system check that could not start because another measurement runs. */
private const val BUSY = "Another measurement is running"
private val CHECK_NEXT = mapOf(
    "No signal from the USB microphone" to "Check the cable, then check again",
    "No signal from the head-unit microphone" to "Check again",
    "No microphone signal" to "Check again",
    "Android refused the test sound" to "Close the other audio apps, then check again",
    BUSY to "Stop it in Auto-tune or Processing, then check again",
    "Not during a call" to "End the call, then check again")

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PassiveFilterPanel(c: Controller, s: UiState, modifier: Modifier) {
    val p = LocalPal.current
    val m = s.pf[s.pfSel] ?: return
    // it scrolls, so the last row is never cut at a large font size (A11Y-13); the position is kept (NAV-04)
    Column(modifier.padding(vertical = S.s2).verticalScroll(LocalMemory.current.filterScroll), verticalArrangement = Arrangement.spacedBy(S.relatedGap)) {
        Txt("Passive filter", T.head)
        // the speakers entered in This car, not fixed names (TELL-12, DATA-10)
        Seg(PF_SPEAKERS.map { pfSpeakerLabel(it, s.speakerModels) }, if (s.pfSel == "dash") 0 else 1, { c.setPfSel(PF_SPEAKERS[it]) }, Modifier.fillMaxWidth(), fill = true, name = "Speaker")
        // axes and a key, as the design (audit N7)
        // the value labels sit in a gutter that grows with the font size, so "0 dB" is never cut (A11Y-13); the frequency
        // labels under the plot take one caption line
        val k = fsk(); val gutter = (S.s8 + S.s4) * k
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(88.dp + S.s6 * k).padding(start = gutter)) {
        val wPx = constraints.maxWidth.toFloat(); val gh = with(androidx.compose.ui.platform.LocalDensity.current) { 88.dp.toPx() }
        val d = androidx.compose.ui.platform.LocalDensity.current
        listOf(0.0 to "0\u00A0dB", -30.0 to "−30").forEach { (db, t) -> Txt(t, T.cap.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), p.muted, maxLines = 1,
            modifier = Modifier.width(gutter - S.s1).offset { androidx.compose.ui.unit.IntOffset(with(d) { -gutter.roundToPx() }, (((12 - db) / 46) * gh).toInt() - with(d) { (10.dp * k).roundToPx() }) }) }
        // at a very large font size "20 Hz" needs the room of the 100 label (A11Y-13)
        (if (large()) listOf(20.0, 1000.0, 10_000.0) else listOf(20.0, 100.0, 1000.0, 10_000.0)).forEachIndexed { i, f -> val x = ((log10(f / 20) / 3) * wPx).toInt(); val lw = with(d) { (56.dp * fsk()).roundToPx() }
            Txt(if (i == 0) "20\u00A0Hz" else fmtF(f), T.cap.copy(textAlign = if (i == 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.Center), p.muted, maxLines = 1,
                modifier = Modifier.width(56.dp * fsk()).offset { androidx.compose.ui.unit.IntOffset(if (i == 0) x else x - lw / 2, gh.toInt() + with(d) { 4.dp.roundToPx() }) }) }
        // named with its content (A11Y-18, DATA-32)
        Canvas(Modifier.fillMaxWidth().height(88.dp).well(Rad.r1).semantics { contentDescription = filterSummary(s.pfSel, m, s.speakerModels) }) {
            val x = { f: Double -> (log10(f / 20) / 3).toFloat() * size.width }; val y = { db: Double -> ((12 - db.coerceIn(-34.0, 12.0)) / 46).toFloat() * size.height }
            listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0).forEach { f -> drawLine(p.grid, Offset(x(f), 0f), Offset(x(f), size.height), 1f) }
            drawLine(p.gridZero, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1f)
            fun line(fn: (Double) -> Double) = Path().apply { (0..140).forEach { i -> val f = 20 * 1000.0.pow(i / 140.0); if (i == 0) moveTo(x(f), y(fn(f))) else lineTo(x(f), y(fn(f))) } }
            // the label curve is dotted, 2 dp dots (DATA-29)
            m.labelHz?.let { fc -> drawPath(line { f -> -10 * log10(1 + (fc / f).pow(2)) }, p.text2, style = Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0.01f, 5.dp.toPx())))) }
            // lines at least 2 dp (DATA-28)
            drawPath(line { m.db(it, false) }, p.muted, style = Stroke(2.dp.toPx()))
            drawPath(line { m.db(it, true) }, p.text1, style = Stroke(3.dp.toPx()))
        }
        }
        // the key and the values wrap as whole items at a large font size (A11Y-13)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.s6), verticalArrangement = Arrangement.spacedBy(S.s1)) {
            listOf(Triple("Driver alone", p.muted, false), Triple("With filter", p.text1, false), Triple("Label value", p.text2, true)).forEach { (l, col, dot) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s2)) {
                    Canvas(Modifier.width(24.dp).height(4.dp)) { drawLine(col, Offset(if (dot) 2.dp.toPx() else 0f, size.height / 2), Offset(size.width, size.height / 2), if (dot) 2.dp.toPx() else 3.dp.toPx(),
                        cap = if (dot) androidx.compose.ui.graphics.StrokeCap.Round else androidx.compose.ui.graphics.StrokeCap.Butt, pathEffect = if (dot) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0.01f, 5.dp.toPx())) else null) }
                    Txt(l, T.cap, p.text2) } }
        }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.s6), verticalArrangement = Arrangement.spacedBy(S.s2)) {
            // calculated from example driver values: an estimate, not a measurement (DATA-09, DATA-13)
            // rounded, not cut (DATA-05)
            // a missing value says why (COPY-10)
            listOf("Estimated −3\u00A0dB point" to (m.minus3()?.let { "${kotlin.math.round(it).toInt()}\u00A0Hz" } ?: "None from 20\u00A0Hz to 20\u00A0kHz"), "Label value" to (m.labelHz?.let { "${kotlin.math.round(it).toInt()}\u00A0Hz at 4\u00A0Ω" } ?: "None: the label shows no filter"),
                "Estimated phase at 700\u00A0Hz" to sgn(m.phaseAt700(), 0) + "°").forEach { (l, v) -> Column { Txt(l, T.cap, p.muted); Txt(v, T.bodyMedium.num()) } }
        }
        Txt("Example driver values: change them to your speakers", T.cap, p.muted)
        // all six values visible at once: two columns of three (no hidden rows under a scroll)
        fun r2(v: Double) = (v * 100).roundToLong() / 100.0              // rounds, so 0.1 + 0.2 does not become 0.29
        // the Thiele–Small short names come after their meaning (audit N17, COPY-44)
        @Composable fun row(label: String, unit: String, v: Double, d: Int, step: Double, lo: Double, hi: Double, first: Boolean, long: String? = null, set: (Double) -> com.soundstage.dsp.dsp.PassiveModel) =
            StepperRow(label, "%.${d}f".format(v) + if (unit.isEmpty()) "" else "\u00A0$unit", first, sub = long, small = true, name = long ?: label,
                enabled = true, onDec = { c.setPf(set(r2((v - step).coerceIn(lo, hi)))) }, onInc = { c.setPf(set(r2((v + step).coerceIn(lo, hi)))) })
        @Composable fun left(first: Boolean) {
            row("Capacitor", "µF", m.cUf, 0, 1.0, 0.0, 300.0, first) { m.copy(cUf = it) }
            row("Coil", "mH", m.lMh, 2, 0.05, 0.0, 5.0, false) { m.copy(lMh = it) }
            row("Coil inductance (Le)", "mH", m.leMh, 2, 0.01, 0.0, 2.0, false) { m.copy(leMh = it) }
        }
        @Composable fun right(first: Boolean) {
            row("Coil resistance (Re)", "Ω", m.re, 1, 0.1, 1.0, 10.0, first) { m.copy(re = it) }
            row("Resonance (Fs)", "Hz", m.fs, 0, 5.0, 20.0, 2000.0, false) { m.copy(fs = it) }
            row("Total Q (Qts)", "", m.qts, 1, 0.1, 0.2, 4.0, false) { m.copy(qts = it) }
        }
        // two columns of three; one column at a larger font size, so no label breaks inside a word (A11Y-13, COPY-02)
        if (fsk() > 1f) Column { left(true); right(false) }
        else Row(horizontalArrangement = Arrangement.spacedBy(S.groupGap)) {
            Column(Modifier.weight(1f)) { left(true) }
            Column(Modifier.weight(1f)) { right(true) }
        }
    }
}

/** The passive-filter plot in words (A11Y-18, DATA-32). */
/** The two speakers that have a passive filter: the dash and the front doors (keys of [UiState.pf]). */
val PF_SPEAKERS = listOf("dash", "door")
/** "Dash: <model>" or "Front doors: <model>", with the model entered in System, This car (TELL-12, DATA-10). */
fun pfSpeakerLabel(which: String, models: Map<String, String>): String = pfSpeaker(which, models).let { (place, m) -> if (m == null) place else "$place: $m" }
private fun pfSpeaker(which: String, models: Map<String, String>): Pair<String, String?> {
    val (place, key) = if (which == "dash") "Dash" to "dash" else "Front doors" to "front"
    return place to models[key]?.trim()?.takeIf { it.isNotEmpty() }
}

fun filterSummary(which: String, m: com.soundstage.dsp.dsp.PassiveModel, models: Map<String, String> = emptyMap()): String =
    "Passive filter of the ${pfSpeaker(which, models).let { (place, m) -> place.lowercase() + (m?.let { " ($it)" } ?: "") }}: driver alone and with the filter, 20\u00A0Hz to 20\u00A0kHz. " +
        (m.minus3()?.let { "Estimated −3\u00A0dB point ${kotlin.math.round(it).toInt()}\u00A0Hz" } ?: "No −3\u00A0dB point") +
        (m.labelHz?.let { ", label value ${kotlin.math.round(it).toInt()}\u00A0Hz" } ?: "")

/** Scrolls a list so item [i] is in view: 250 ms ease-in-out, or at once with reduced motion (MOT-30). */
suspend fun androidx.compose.foundation.lazy.LazyListState.glideTo(i: Int, reduced: Boolean) {
    val vis = layoutInfo.visibleItemsInfo
    if (reduced || vis.isEmpty()) { scrollToItem(i); return }
    val step = vis.sumOf { it.size } / vis.size + layoutInfo.mainAxisItemSpacing
    val target = i * step; val now = firstVisibleItemIndex * step + firstVisibleItemScrollOffset
    animateScrollBy((target - now).toFloat(), androidx.compose.animation.core.tween(Motion.scroll, easing = androidx.compose.animation.core.FastOutSlowInEasing))
}
