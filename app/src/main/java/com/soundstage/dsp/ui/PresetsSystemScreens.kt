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
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.ThemeMode
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.Msg
import com.soundstage.dsp.state.hzParts
import com.soundstage.dsp.state.hzRange
import com.soundstage.dsp.state.num
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.PresetsScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    var selId by rememberSaveable { mutableStateOf(s.activeId) }
    // more than 8 presets: a search field above the list (NAV-31, COMP-22)
    var query by rememberSaveable { mutableStateOf("") }
    val many = s.presets.size > PRESET_SEARCH_FROM
    val shownList = if (many && query.isNotBlank()) s.presets.filter { it.name.contains(query.trim(), ignoreCase = true) } else s.presets
    // the list keeps its scroll position while the screen is left (NAV-04)
    val list = LocalMemory.current.presetList
    // an imported preset is selected and scrolled into view (audit N11)
    // an app-made scroll glides in 250 ms, at once with reduced motion (MOT-30)
    androidx.compose.runtime.LaunchedEffect(s.restored) { s.restored?.let { r -> if (s.presets.any { it.id == r.first }) selId = r.first } }
    androidx.compose.runtime.LaunchedEffect(s.imported) { if (s.imported != null) { query = ""; selId = s.presets.last().id; list.glideTo(s.presets.lastIndex, s.reducedMotion) } }
    val sel = s.presets.firstOrNull { it.id == selId } ?: s.active ?: return
    Row(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.inset)) {
            // the heading names the count and the order (COMP-67); filtered, the part shown and the total (DATA-44)
            Box(Modifier.heightIn(min = S.h48), contentAlignment = Alignment.CenterStart) {
                Txt(presetsHeading(shownList.size, s.presets.size, many && query.isNotBlank()), T.head.num(), modifier = Modifier.semantics { heading() }) }
            if (many) Column(verticalArrangement = Arrangement.spacedBy(S.tight)) {
                // the label above the field (COMP-24)
                Txt("Find a preset", T.cap, p.muted)
                androidx.compose.foundation.text.BasicTextField(query, { query = it.take(40) }, singleLine = true, textStyle = T.body.copy(color = p.text1), cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false, imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().heightIn(min = S.h48).focusRing(Rad.r1).clip(androidx.compose.foundation.shape.RoundedCornerShape(Rad.r1)).background(p.bg)
                        .border(1.dp, p.edge, androidx.compose.foundation.shape.RoundedCornerShape(Rad.r1)).semantics { contentDescription = "Find a preset" }.padding(horizontal = S.group, vertical = S.inset))
            }
            // a reserved line, so the list does not move when a status comes (LAYOUT-08)
            Box(Modifier.fillMaxWidth().heightIn(min = S.section * fsk())) { when {
                s.importError != null -> Status(Mark.CAUTION, "Not imported: ${s.importError}")
                // a normal result is plain text, no check mark (CALM-31)
                s.imported != null -> StateText(Mark.OK, "Imported “${s.imported}”" + (if (s.importedDup) ", a second copy" else "") + ".")
                s.exported != null -> StateText(Mark.OK, s.exported)
                // one instruction per sentence (COPY-01)
                s.full && s.bHint && s.presetB == null -> Status(Mark.NONE, "B is empty. Choose a preset. Then tap Load to B.")
            } }
            // no match: what was looked for, and the way back (STATE-44)
            if (many && shownList.isEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.inset), verticalArrangement = Arrangement.spacedBy(S.related)) {
                Txt("No preset name has “${query.trim()}”.", T.body, modifier = Modifier.align(Alignment.CenterVertically)); Pill("Clear the search") { query = "" } }
            LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(S.tight)) {
                items(shownList, key = { it.id }) { pr ->
                    val on = pr.id == sel.id
                    // only the selected row has a fill (brief: no card fills; second review N2-10)
                    // 48 dp rows, 64 dp while the car moves (A11Y-36, COMP-19); the hover step from the page or the selected fill (COL-05)
                    val rowH = if (s.moving) S.rowTwo else S.rowOne
                    Bordered(on, Modifier.fillMaxWidth().heightIn(min = rowH).semantics { selected = on }.tap(ground = if (on) Ground.RAISED else Ground.PAGE) { selId = pr.id }, fill = on) {
                        Row(Modifier.fillMaxWidth().heightIn(min = rowH).padding(horizontal = S.group), verticalAlignment = Alignment.CenterVertically) {
                            // the state is apart from the name, which can hold commas (audit N19); the name gets the room
                            // first (second review N2-2)
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                // two lines at a very large font size, so the name is not cut (A11Y-13)
                                Txt(pr.name, T.bodyMedium, maxLines = if (large()) 2 else 1, modifier = Modifier.weight(1f, false))
                                Spacer(Modifier.width(S.inset))
                                // "On B" too (J3: the preset on B is named in the list)
                                Txt(presetRowState(pr, s), T.cap, p.muted, maxLines = 1)
                            }
                            // the tag keeps 16 dp from the curve (A11Y-13); the curve gives room at a large font size
                            Spacer(Modifier.width(S.group))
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
                if (s.trash.isNotEmpty()) item(key = "trash") { Txt("Recently deleted", T.cap, p.muted, modifier = Modifier.padding(top = S.inset, start = S.group)) }
                items(s.trash, key = { "t" + it.second.id }) { (_, pr) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = S.rowOne).padding(horizontal = S.group), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                        Txt(pr.name, T.body, p.text2, maxLines = 1, modifier = Modifier.weight(1f)); Pill("Restore", modifier = Modifier.semantics { contentDescription = "Restore “${pr.name}”" }) { c.restore(pr.id) }
                    }
                }
            }
            // the file actions in one bar under the list, a hairline above (design .pbar); the backup of every preset (J9)
            Hairline()
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                Pill("Import file") { host.pickPresetFile() }; Pill("Import QR image") { host.pickQrImage() }
                Pill("Export all presets") { val (n, j) = c.exportAllJson(); host.exportAllPresets(n, j) } }
        }
        Box(Modifier.padding(horizontal = S.section)) { Hairline(true) }
        Column(Modifier.width(W.pane).fillMaxHeight().padding(vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
            val inUse = sel.id == s.activeId
            // the name once, in the heading (LAYOUT-13); 2 lines reserved, so the buttons never move between presets; the full
            // name for a screen reader (LAYOUT-06)
            Box(Modifier.heightIn(min = with(androidx.compose.ui.platform.LocalDensity.current) { (T.head.lineHeight * 2).toDp() }), contentAlignment = Alignment.CenterStart) {
                Txt(sel.name.ifBlank { "this preset" }, T.head, maxLines = 2, modifier = Modifier.semantics { heading() }) }
            Row(horizontalArrangement = Arrangement.spacedBy(S.related)) {
                // Load is the primary; "In use" is said once, at the row (TELL-37, TELL-48). The first button always holds its place,
                // so Load to B, Rename and Share never move (NAV-43, owner 2026-12-13): for the preset in use it is Revert to saved,
                // off when nothing changed
                val canAct = !inUse || s.dirty
                Pill(if (inUse) "Revert to saved" else "Load", primary = canAct, enabled = canAct, modifier = Modifier.weight(1f), whileDriving = true) { if (inUse) c.revert() else c.requestLoad(sel.id) }
                if (s.full) Pill(if (s.bId == sel.id) "On B" else "Load to B", enabled = s.bId != sel.id, modifier = Modifier.weight(1f), whileDriving = true) { c.loadToB(sel.id) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(S.related)) {
                // a dialog follows: the label ends with "…" (COPY-26)
                Pill("Rename…", enabled = !sel.readOnly, modifier = Modifier.weight(1f).semantics { contentDescription = "Rename preset" }) { c.dialog(Dialog.Rename(sel.id, sel.name)) }
                Pill("Share", modifier = Modifier.weight(1f)) { c.exportJson(sel.id, compact = true)?.let { c.dialog(Dialog.Qr(sel.name, it, changed = sel.id == s.activeId && s.dirty)) } }
            }
            // one reserved 2-line slot: the read-only note, or the preset made for another car (J8, DATA-08); it still loads
            val other = c.otherCar(sel, s)
            Box(Modifier.heightIn(min = with(androidx.compose.ui.platform.LocalDensity.current) { (T.note.lineHeight * 2).toDp() })) { when {
                other.isNotEmpty() -> Status(Mark.CAUTION, "Made for another car: ${other.joinToString(", ")}. It still loads.")
                sel.readOnly -> Txt("Read-only preset: save a copy to rename it.", T.cap, p.muted)
            } }
            // shown always; off with its reason for a read-only or in-use preset (NAV-43); the name is in the heading, so the
            // button says "Delete preset" and speaks the name (LAYOUT-13, STATE-43); the bordered tier, 16 dp apart from the
            // others (COMP-02, TELL-37)
            Spacer(Modifier.height(S.related))
            // off: the off look of every button (a quiet edge, a muted label) and the reason next to it, on the same line
            // when it fits (COMP-06; review 2026-12-12); the reason keeps its room between presets
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.inset), verticalArrangement = Arrangement.spacedBy(S.tight)) {
                Pill("Delete preset", enabled = !sel.readOnly && !inUse, modifier = Modifier.semantics { contentDescription = "Delete “${sel.name.ifBlank { "this preset" }}”" }) { c.delete(sel.id); selId = s.activeId }
                Box(Modifier.align(Alignment.CenterVertically)) {
                    Unseen { Txt(DELETE_OFF_RO, T.cap, p.text2) }
                    if (sel.readOnly || inUse) Txt(if (sel.readOnly) DELETE_OFF_RO else "Off: the preset in use cannot be deleted", T.cap, p.text2) }
            }
            Spacer(Modifier.weight(1f))
            // one Save (in the header); the copy acts on the selected preset (J9 string review; COPY-26: a dialog follows)
            Hairline()
            Pill("Save a copy…", modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Save a copy of “${sel.name.ifBlank { "this preset" }}”" }) {
                c.dialog(Dialog.SaveAs(c.copyName(sel.name), srcId = sel.id)) }
        }
    }
}

/** From this many presets on, a search field is above the list (NAV-31). */
const val PRESET_SEARCH_FROM = 8
private const val DELETE_OFF_RO = "Off: a read-only preset cannot be deleted"
/** "5 presets, in the order added"; filtered "2 of 12 presets, in the order added" (DATA-44, COMP-67). */
fun presetsHeading(shown: Int, total: Int, filtered: Boolean): String =
    (if (filtered) "$shown of $total presets" else "$total ${if (total == 1) "preset" else "presets"}") + if (total > 1) ", in the order added" else ""
/** The state of a preset row: "In use", "In use, changed", "Read-only", and "On B" (J3). */
fun presetRowState(pr: com.soundstage.dsp.data.Preset, s: UiState): String = listOfNotNull(
    when { pr.id == s.activeId -> if (s.dirty) "In use, changed" else "In use"; pr.readOnly -> "Read-only"; else -> null },
    if (pr.id == s.bId) "On B" else null).joinToString(", ")

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.SystemScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    val tab = s.sysTab
    // the last tab holds driver side, the lock and the notification too: "Display and driving" (NAV-13)
    Seg(listOf("This car", "Head unit", "System check", "Display and driving"), tab, { c.setTab(Screen.SYSTEM, it) }, name = "Car setup", tabs = true)
    Row(Modifier.weight(1f).fillMaxWidth()) {
        when (tab) {
            0 -> {
                // at a very large font size the two regions share the width equally, so a speaker name keeps whole words (A11Y-13)
                ScrollPane(Modifier.weight(1f).padding(vertical = S.related), LocalMemory.current.systemScroll[0]) {
                    // a heading of 2 to 8 words for the whole pane (COPY-52)
                    Txt("Speakers and amplifier", T.head, modifier = Modifier.padding(bottom = S.related).semantics { heading() })
                    // each model can be changed: Change opens a name field; a model is an example until it is changed, then it is
                    // entered, never read from the car (DATA-10, TELL-12)
                    com.soundstage.dsp.state.SPEAKER_PLACES.forEachIndexed { i, (k, ch) -> val m = s.speakerModels[k] ?: ""
                        ListRow(i == 0, minHeight = S.rowTwo) {
                            // the place over the model, so the model gets the full width and keeps whole words (design; A11Y-13)
                            Column(Modifier.weight(1f)) { Txt(ch, T.cap, p.muted); Txt(m, T.bodyMedium)
                                Txt(if (s.modelExample(k)) "Example" else "Entered, not read from the car", T.cap, p.text2) }
                            // the bordered button: a quiet text button is only for toolbars (COMP-02)
                            // a dialog follows: "…" (COPY-26)
                            Pill("Change…", modifier = Modifier.semantics { contentDescription = "Change the speaker in the ${ch.lowercase()}" }) { c.dialog(Dialog.SpeakerModel(k, m)) } }
                    }
                    // a label, and options that do not reuse the tab name "Head unit" (audit N6)
                    // "HK" in full once on the screen, at the label, so the segment stays short at a large font size (COPY-44)
                    // three choices: a radio group under its heading (COMP-66, design)
                    // chosen only by the owner or found by the system check, never from a default (COMP-30); the caption says which
                    // the group label in the caption size under the pane heading (design .rsub), the radios named by it (COMP-30)
                    Column(Modifier.padding(top = S.group), verticalArrangement = Arrangement.spacedBy(S.related)) {
                        Txt("Amplifier", T.capMedium, p.muted)
                        if (s.ampFound) Txt("Found by the system check", T.cap, p.text2) else if (s.ampShown == null) Txt("Choose the amplifier", T.cap, p.text2)
                        Column(Modifier.semantics { contentDescription = "Amplifier" }.selectableGroup()) {
                            listOf("hu" to "Built-in", "hk" to "Factory Harman Kardon (HK)", "ext" to "Other").forEachIndexed { i, (k, l) -> RadioRow(l, s.ampShown == k, i == 0) { c.setAmp(k) } } } }
                }
                Box(Modifier.padding(horizontal = S.section)) { Hairline(true) }
                PassiveFilterPanel(c, s, Modifier.weight(if (large()) 1f else 1.5f))
            }
            // as the design: what the app found on the left, the ways it controls the sound on the right (audit N8)
            1 -> {
                val paths = setOf("Head-unit service", "Direct chip access", "Media effects", "Media spectrum")
                ScrollPane(Modifier.weight(1f).padding(vertical = S.related), LocalMemory.current.systemScroll[1]) {
                    // the loading line only after 500 ms (STATE-03); normal states are plain text (CALM-31)
                    if (delayedLoading(s.checks.isEmpty())) Status(Mark.WAIT, "Reading the head unit")
                    // the value is what the driver reads: body size, full contrast; the label is quieter (review 2026-12-12)
                    s.checks.filter { it.label !in paths }.forEachIndexed { i, r -> LabelRow(r.label, i == 0, style = T.label, labelColor = p.text2) { StateText(r.mark, r.value, large = true) } }
                }
                Box(Modifier.padding(horizontal = S.section)) { Hairline(true) }
                // at a very large font size the two regions share the width equally (A11Y-13)
                Column((if (large()) Modifier.weight(1f) else Modifier.width(W.pane * fsk())).padding(vertical = S.related)) {
                    Txt("Control paths", T.head, modifier = Modifier.padding(bottom = S.related).semantics { heading() })
                    s.checks.filter { it.label in paths }.forEach { r -> LabelRow(r.label, style = T.label, labelColor = p.text2) { StateText(r.mark, r.value, large = true) } }
                    SwitchRow("Exact filters", s.exact && s.chipWritable, enabled = s.chipWritable) { c.setExact(it) }
                    Spacer(Modifier.weight(1f))
                    // "Read again": this tab reads, direct chip access included (J9); the System check tab measures (audit N12)
                    Pill("Read again", modifier = Modifier.fillMaxWidth()) { c.readAgain() }
                }
            }
            2 -> {
                ScrollPane(Modifier.weight(1f).padding(vertical = S.related), LocalMemory.current.systemScroll[2]) {
                    // the same names as the run uses (second review N2-9)
                    val rows = s.acoustic.ifEmpty { listOf("Left and right routing", if (s.amp == "hk") "Harman Kardon (HK) amp fade" else "Head-unit fade", "Head-unit sub output", "Step size of the HK amp", "Volume chain",
                        "Effects on CarPlay and Android Auto", "Delay calibration", "Equalizer model check").map { com.soundstage.dsp.state.CheckRow(it, "Not checked", Mark.NONE) } }
                    val attention = rows.count { it.mark == Mark.CAUTION || it.mark == Mark.DANGER }
                    CountShown(c, "W30", attention > 0)
                    rows.forEachIndexed { i, r -> ListRow(i == 0) {
                        androidx.compose.foundation.layout.Box(Modifier.width(28.dp)) { Txt("${i + 1}", T.capStrong, p.muted) }
                        Column(Modifier.weight(1f)) { Txt(r.label, T.bodyMedium)
                            // a value that names a place has a button to it (COPY-30); the bordered tier (COMP-02)
                            // the volume chain row opens Loudness, Volume chain when it says to, or when the chain clips (J7)
                            if (r.value.endsWith("in Processing") || r.value.endsWith("in Loudness") || (r.label == "Volume chain" && r.mark == Mark.CAUTION))
                                Box(Modifier.padding(top = S.tight)) { Pill("Open Loudness") { c.go(Screen.FX); c.setTab(Screen.FX, 2) } } }
                        // a pass is plain text; only a result that needs attention has its mark (CALM-31)
                        StateText(r.mark, r.value) } }
                    // how often each warning was shown, accepted and overridden, kept on this head unit only (STATE-50)
                    WarningCounts(s.warnings)
                }
                Box(Modifier.padding(horizontal = S.section)) { Hairline(true) }
                ScrollPane(Modifier.width(W.pane).padding(vertical = S.related), LocalMemory.current.systemSide, Arrangement.spacedBy(S.inset)) {
                    // the end of a run: how many pass, and one next step (STATE-20)
                    if (!s.acousticRunning && s.acoustic.isNotEmpty() && s.acoustic.none { it.mark == Mark.WAIT } && s.acousticResult?.startsWith("Measured") == true) {
                        val (head, next) = Controller.checkSummary(s.acoustic)
                        Txt(head, T.head.num()); next?.let { Note(it) }
                    }
                    if (s.acousticRunning) Pill("Stop", modifier = Modifier.fillMaxWidth()) { c.stopRun() }
                    else Pill(if (s.acoustic.isEmpty()) "Run system check" else "Check again", primary = true, modifier = Modifier.fillMaxWidth()) { c.requestSystemCheck() }
                    // while it runs: the step, a bar and the minutes left (STATE-05)
                    if (s.acousticRunning) CheckProgress(s.acousticProgress, "System check progress")
                    // without the question, the caution stays at the button (CALM-10)
                    if (!s.acousticRunning && s.skipSystemWarning) Status(Mark.CAUTION, "Sound source does not come back", label = true)
                    // before the first run: what the list means (design; audit N24)
                    if (s.acoustic.isEmpty() && !s.acousticRunning) Note("All controls are shown. Some might have no effect in this car.")
                    // the owner's own Stop is not a fault: a plain note (CALM-03); the microphone line of a finished run is a note; every
                    // other result is a caution that carries its own next step (COPY-07)
                    s.acousticResult?.let { r ->
                        if (r.startsWith("Stopped after") || r.startsWith("Measured")) Note(r) else Status(Mark.CAUTION, r)
                        // the places the next step names have a button each (COPY-30)
                        if (r == Msg.BUSY) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                            Pill("Open Auto-tune") { c.go(Screen.AUTO) }; Pill("Open Loudness") { c.go(Screen.FX); c.setTab(Screen.FX, 2) } } }
                }
            }
            // the display settings change no sound: on when the link is lost or the car moves
            // the rows in one 720 dp column, so a label and its control stay close (SPACE-13)
            else -> androidx.compose.runtime.CompositionLocalProvider(LocalHold provides null) { ScrollPane(Modifier.widthIn(max = W.form * fsk()).padding(vertical = S.related), LocalMemory.current.systemScroll[3]) {
                // three labelled groups of 3 rows (LAYOUT-31), headings of 2 to 8 words (COPY-52); the order is fixed (COMP-67)
                // the layer setting first (NAV-11), with the controls that Basic hides, by task (NAV-62); each changed setting
                // says so with its default and has its own Reset; an unchanged row keeps both rooms (COMP-28)
                SetGroup("Controls, motion and light", first = true)
                SetRow(true, "Controls", s.full, "Basic", { c.resetSetting("controls") }) { Seg(listOf("Basic", "Full"), if (s.full) 1 else 0, { c.setFull(it == 1) }, name = "Controls") }
                Column(Modifier.padding(top = S.tight, bottom = S.related), verticalArrangement = Arrangement.spacedBy(S.tight)) {
                    Txt(BASIC_HIDES, T.cap, p.muted, modifier = Modifier.semantics { heading() })
                    BASIC_HIDDEN.forEach { (k, v) -> Row(horizontalArrangement = Arrangement.spacedBy(S.group)) {
                        Txt(k, T.capMedium, p.text1, modifier = Modifier.width(140.dp * fsk())); Txt(v, T.cap, p.text2, modifier = Modifier.weight(1f)) } }
                }
                // reduced motion in the app, apart from Android's setting (MOT-08); Off stops every animation (MOT-09)
                val motions = listOf("system", "reduced", "off")
                SetRow(false, "Motion", s.motionSetting != "system", "System", { c.resetSetting("motion") }) {
                    Seg(listOf("System", "Reduced", "Off"), motions.indexOf(s.motionSetting).coerceAtLeast(0), { c.setMotion(motions[it]) }, name = "Motion") }
                // the cabin light follows the music or stays still; the words say what it does (COPY-30, A11Y-34)
                SetRow(false, "Cabin light", s.cabinStill, "Follow music", { c.resetSetting("cabin") }) {
                    Seg(listOf("Follow music", "Still"), if (s.cabinStill) 1 else 0, { c.setCabinLight(it == 1) }, name = "Cabin light") }
                SetGroup("Theme and text")
                SetRow(true, "Theme", s.theme != ThemeMode.AUTO, "Automatic", { c.resetSetting("theme") }) {
                    Seg(listOf("Automatic", "Night", "Day"), s.theme.ordinal, { c.setTheme(ThemeMode.entries[it]) }, name = "Theme") }
                // more contrast: text 2 and the edges one step stronger (COL-19); Standard also follows Android's contrast
                SetRow(false, "Contrast", s.contrastMore, "Standard", { c.resetSetting("contrast") }) {
                    Seg(listOf("Standard", "More"), if (s.contrastMore) 1 else 0, { c.setContrast(it == 1) }, name = "Contrast") }
                // line height and letter spacing in 3 steps; Widest is WCAG 1.4.12 (A11Y-35, A11Y-15)
                SetRow(false, "Text spacing", s.textSpacing != 0, "Normal", { c.resetSetting("spacing") }) {
                    Seg(TEXT_SPACING, s.textSpacing.coerceIn(0, 2), { c.setTextSpacing(it) }, name = "Text spacing") }
                SetGroup("Driving and notification")
                SetRow(true, "Driver side", s.driverRight, "Left", { c.resetSetting("side") }) {
                    Seg(listOf("Left", "Right"), if (s.driverRight) 1 else 0, { c.setDriverRight(it == 1) }, name = "Driver side") }
                // editing is off while the car moves; the speed comes from the GPS (PLAT-30)
                SwitchRow("Lock editing while driving", s.driveLock, sub = { Column {
                        ChangedLine(!s.driveLock, "On")
                        s.driveLockNote?.takeIf { s.driveLock }?.let { n -> Status(Mark.CAUTION, n) } } },
                    // after 2 refusals, Android's app page (PLAT-26)
                    extra = { ResetBtn("Lock editing while driving", !s.driveLock) { c.resetSetting("lock") }
                        if (s.driveLock && s.driveLockNote != null) { if (s.locRefusals >= 2) Pill("Open app settings") { host.openAppSettings() } else Pill("Allow location") { host.askLocationPermission { c.driveLockAllowed() } } } }) { c.setDriveLock(it) }
                // the notification is asked for here, from the row that names it, with its reason (PLAT-26, NAV-26); then set per
                // channel in Android (CALM-20)
                ListRow(minHeight = S.rowTwo) {
                    Column(Modifier.weight(1f)) { Txt("Notification", T.label)
                        Txt((if (s.notif.startsWith("refused")) "Refused. " else "") + "Shows that the app keeps your preset on the head unit.", T.cap, p.text2) }
                    Box(contentAlignment = Alignment.CenterEnd) {
                        Unseen { Pill("Open notification settings", enabled = false) {} }
                        when (s.notif) {
                            "allowed" -> Pill("Open notification settings") { host.openNotificationSettings() }
                            "refused" -> Pill("Ask again") { host.askNotificationPermission() }
                            "refused2" -> Pill("Open app settings") { host.openAppSettings() }
                            else -> Pill("Allow notification") { host.askNotificationPermission() }
                        }
                    }
                }
            } }
        }
    }
}

/** The text spacing steps (A11Y-35). */
val TEXT_SPACING = listOf("Normal", "Wider", "Widest")

/**
 * A Display setting row (COMP-28): the label and, when changed, "Changed. Default: …" under it; a text button "Reset" before
 * the control. An unchanged row keeps the room of both (an invisible twin), so nothing moves when a setting changes.
 */
@Composable
private fun SetRow(first: Boolean, label: String, changed: Boolean, default: String, reset: () -> Unit, control: @Composable () -> Unit) {
    ListRow(first, minHeight = S.rowTwo) {
        Column(Modifier.weight(1f)) { Txt(label, T.label); ChangedLine(changed, default) }
        ResetBtn(label, changed, reset)
        control()
    }
}
@Composable
private fun ChangedLine(changed: Boolean, default: String) = Box {
    Unseen { Txt("Changed. Default: $default", T.cap) }
    if (changed) Txt("Changed. Default: $default", T.cap, LocalPal.current.text2)
}
@Composable
private fun ResetBtn(label: String, changed: Boolean, reset: () -> Unit) = Box {
    Unseen { TextBtn("Reset", enabled = false) {} }
    if (changed) TextBtn("Reset", modifier = Modifier.semantics { contentDescription = "Reset ${label.lowercase()}" }, onClick = reset)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PassiveFilterPanel(c: Controller, s: UiState, modifier: Modifier) {
    val p = LocalPal.current
    val m = s.pf[s.pfSel] ?: return
    // it scrolls, so the last row is never cut at a large font size (A11Y-13); the position is kept (NAV-04)
    ScrollPane(modifier.padding(vertical = S.related), LocalMemory.current.filterScroll, Arrangement.spacedBy(S.related)) {
        Txt("Passive filter", T.head)
        // the speakers entered in This car, not fixed names (TELL-12, DATA-10)
        Seg(PF_SPEAKERS.map { pfSpeakerLabel(it, s.speakerModels) }, if (s.pfSel == "dash") 0 else 1, { c.setPfSel(PF_SPEAKERS[it]) }, Modifier.fillMaxWidth(), fill = true, name = "Speaker")
        // axes and a key, as the design (audit N7)
        // the value labels sit in a gutter that grows with the font size, so "0 dB" is never cut (A11Y-13); the frequency
        // labels under the plot take one caption line
        val k = fsk(); val gutter = (S.loose + S.group) * k
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(88.dp + S.section * k).padding(start = gutter)) {
        val wPx = constraints.maxWidth.toFloat(); val gh = with(androidx.compose.ui.platform.LocalDensity.current) { 88.dp.toPx() }
        val d = androidx.compose.ui.platform.LocalDensity.current
        listOf(0.0 to "0\u00A0dB", -30.0 to "−30").forEach { (db, t) -> Txt(t, T.cap.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), p.muted, maxLines = 1,
            modifier = Modifier.width(gutter - S.tight).offset { androidx.compose.ui.unit.IntOffset(with(d) { -gutter.roundToPx() }, (((12 - db) / 46) * gh).toInt() - with(d) { (10.dp * k).roundToPx() }) }) }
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
            // the label curve is solid, thinner, in text 3, with its direct label (DATA-29; design .l-dot)
            m.labelHz?.let { fc -> drawPath(line { f -> labelDb(fc, f) }, p.muted, style = Stroke(1.5.dp.toPx())) }
            // lines at least 2 dp (DATA-28)
            drawPath(line { m.db(it, false) }, p.muted, style = Stroke(2.dp.toPx()))
            drawPath(line { m.db(it, true) }, p.text1, style = Stroke(3.dp.toPx()))
        }
        // direct labels at the right ends, kept a line apart (DATA-29); not read by a screen reader: the plot has its summary
        val ys = listOfNotNull("With filter" to m.db(18_000.0, true), "Driver alone" to m.db(18_000.0, false), m.labelHz?.let { "Label value" to labelDb(it, 18_000.0) })
            .map { (t, db) -> t to ((12 - db.coerceIn(-34.0, 12.0)) / 46 * gh).toFloat() }.sortedBy { it.second }
        val step = with(d) { (20.dp * k).toPx() }; var last = -step
        ys.forEach { (t, y0) -> val y = maxOf(y0, last + step).coerceAtMost(gh - step / 2); last = y
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) { Txt(t, if (t == "With filter") T.capMedium else T.cap, if (t == "With filter") p.text1 else p.text2, maxLines = 1,
                modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(-S.tight.roundToPx(), (y - step / 2).toInt().coerceAtLeast(0)) }.clip(androidx.compose.foundation.shape.RoundedCornerShape(Rad.r1))
                    .background(p.well).padding(horizontal = S.tight).clearAndSetSemantics {}) } }
        }
        // the key and the values wrap as whole items at a large font size (A11Y-13)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.section), verticalArrangement = Arrangement.spacedBy(S.tight)) {
            listOf(Triple("Driver alone", p.muted, 2.dp), Triple("With filter", p.text1, 3.dp), Triple("Label value", p.muted, 1.5.dp)).forEach { (l, col, w) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
                    Canvas(Modifier.width(24.dp).height(4.dp)) { drawLine(col, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), w.toPx()) }
                    Txt(l, T.cap, p.text2) } }
        }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.section), verticalArrangement = Arrangement.spacedBy(S.related)) {
            // calculated from example driver values: an estimate, not a measurement (DATA-09, DATA-13)
            // rounded, not cut (DATA-05)
            // a missing value says why (COPY-10)
            // a missing value names what is missing (COPY-10); a value and its unit on one baseline (DATA-02)
            listOf("Estimated −3\u00A0dB point" to (m.minus3()?.let { hzParts(it) } ?: ("No −3\u00A0dB point from ${hzRange(20.0, 20_000.0)}" to "")),
                "Label value" to (m.labelHz?.let { hzParts(it).let { (v, u) -> v to "$u at 4\u00A0Ω" } } ?: ("No label value: the label shows no filter" to "")),
                "Estimated phase at 700\u00A0Hz" to (sgn(m.phaseAt700(), 0) to "°")).forEach { (l, vu) -> Column { Txt(l, T.cap, p.muted)
                    if (vu.second.isEmpty()) Txt(vu.first, T.bodyMedium, p.text2) else ValueUnit(vu.first, vu.second, T.bodyMedium) } }
        }
        Txt("Example driver values: change them to your speakers", T.cap, p.muted)
        // all six values visible at once: two columns of three (no hidden rows under a scroll)
        fun r2(v: Double) = (v * 100).roundToLong() / 100.0              // rounds, so 0.1 + 0.2 does not become 0.29
        // the Thiele–Small short names come after their meaning (audit N17, COPY-44)
        @Composable fun row(label: String, unit: String, v: Double, d: Int, step: Double, lo: Double, hi: Double, first: Boolean, long: String? = null, set: (Double) -> com.soundstage.dsp.dsp.PassiveModel) =
            StepperRow(label, num(v, d) + if (unit.isEmpty()) "" else "\u00A0$unit", first, sub = long, small = true, name = long ?: label,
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
        else Row(horizontalArrangement = Arrangement.spacedBy(S.group)) {
            Column(Modifier.weight(1f)) { left(true) }
            Column(Modifier.weight(1f)) { right(true) }
        }
    }
}

/** The first-order curve the label value of a crossover stands for (dB at [f]). */
private fun labelDb(fc: Double, f: Double) = -10 * log10(1 + (fc / f).pow(2))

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

/** The warnings of DESIGN.md 10.10 by ID, in a few words, for the counts table (STATE-50). */
private val WARNING_NAMES = mapOf(
    "W01" to "Unsaved changes", "W02" to "Volume check", "W03" to "System check", "W04" to "Apply offset",
    "W10" to "Link lost", "W11" to "Not saved", "W12" to "Stop the car", "W13" to "Bands not confirmed", "W14" to "Head unit rounds",
    "W15" to "Exact filters off", "W16" to "Front and rear split", "W17" to "Rear high-pass", "W18" to "High-pass over Low cut",
    "W19" to "Loudness twice", "W20" to "Speed volume twice", "W21" to "Bands left out", "W22" to "Microphone not allowed",
    "W23" to "Head-unit microphone", "W24" to "Level", "W25" to "Capture consent", "W26" to "Media stream", "W27" to "Offset not confirmed",
    "W28" to "Surround off", "W29" to "Start view", "W30" to "System check results")

/**
 * The warning counts (STATE-50): per warning, how often it was shown, accepted (the owner changed the setting) and overridden
 * (the owner went on). Kept on this head unit; the app has no network.
 */
@Composable
private fun WarningCounts(w: Map<String, com.soundstage.dsp.state.WarnCount>) {
    val p = LocalPal.current
    Txt("Warning counts", T.head, modifier = Modifier.padding(top = S.section, bottom = S.related).semantics { heading() })
    Txt("Kept on this head unit. Nothing is sent.", T.cap, p.text2, modifier = Modifier.padding(bottom = S.related))
    val shown = w.filterValues { it.shown > 0 }.toSortedMap()
    if (shown.isEmpty()) { Note("No warning shown yet."); return }
    @Composable fun row(first: Boolean, a: String, b: String, c2: String, d: String, st: androidx.compose.ui.text.TextStyle) = ListRow(first, gap = S.inset) {
        Txt(a, st, modifier = Modifier.weight(1f)); listOf(b, c2, d).forEach { v -> Txt(v, st.num().copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), modifier = Modifier.width(112.dp * fsk()), cut = false) } }
    row(true, "Warning", "Shown", "Accepted", "Overridden", T.capMedium)
    shown.forEach { (id, n) -> row(false, "$id ${WARNING_NAMES[id] ?: ""}".trim(), "${n.shown}", "${n.accepted}", "${n.overridden}", T.body) }
}

/** Scrolls a list so item [i] is in view: 250 ms ease-in-out, or at once with reduced motion (MOT-30). */
suspend fun androidx.compose.foundation.lazy.LazyListState.glideTo(i: Int, reduced: Boolean) {
    val vis = layoutInfo.visibleItemsInfo
    if (reduced || vis.isEmpty()) { scrollToItem(i); return }
    val step = vis.sumOf { it.size } / vis.size + layoutInfo.mainAxisItemSpacing
    val target = i * step; val now = firstVisibleItemIndex * step + firstVisibleItemScrollOffset
    animateScrollBy((target - now).toFloat(), androidx.compose.animation.core.tween(Motion.scroll, easing = Motion.easeInOut))
}

/** The label of a group of setting rows (LAYOUT-31): caption size, medium, muted, a heading for screen readers (design .dhead). */
@Composable
private fun SetGroup(title: String, first: Boolean = false) {
    Txt(title, T.capMedium, LocalPal.current.muted, modifier = Modifier.padding(top = if (first) 0.dp else S.section, bottom = S.related).semantics { heading() })
}


/** What Basic hides, by task (NAV-62); the same words as the controls (review 2026-12-12). */
const val BASIC_HIDES = "Basic hides these 10 controls"
val BASIC_HIDDEN = listOf("Compare" to "A, B and Bypass; Load to B; Save to B", "Band shape" to "Filter type, Width (Q), Fine",
    "Spectrum" to "Microphone, Sound chip, Hold", "Sound effects" to "Media effects")
