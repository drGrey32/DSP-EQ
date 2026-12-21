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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.Adv
import com.soundstage.dsp.state.ThemeMode
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.Msg
import com.soundstage.dsp.state.hzParts
import com.soundstage.dsp.state.hzRange
import com.soundstage.dsp.state.num
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Presets (DESIGN.md 10.29.5). Left: one section with a row for each preset (name, a lock for a read-only preset, the small
 * curve, "In use" or "On B"); above 8 presets a search field (NAV-31). Right: the selected preset: one section of actions and
 * one with "Delete preset". Import and Export all are in the toolbar.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.PresetsScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    var selId by rememberSaveable { mutableStateOf(s.activeId) }
    var query by rememberSaveable { mutableStateOf("") }
    val many = s.presets.size > PRESET_SEARCH_FROM
    val shownList = if (many && query.isNotBlank()) s.presets.filter { it.name.contains(query.trim(), ignoreCase = true) } else s.presets
    // the list keeps its scroll position while the section is left (NAV-04)
    val list = LocalMemory.current.presetList
    // an imported or restored preset is selected and scrolled into view (audit N11); 250 ms, at once with reduced motion (MOT-30)
    androidx.compose.runtime.LaunchedEffect(s.restored) { s.restored?.let { r -> if (s.presets.any { it.id == r.first }) selId = r.first } }
    androidx.compose.runtime.LaunchedEffect(s.imported) { if (s.imported != null) { query = ""; selId = s.presets.last().id; list.glideTo(s.presets.lastIndex, s.reducedMotion) } }
    val sel = s.presets.firstOrNull { it.id == selId } ?: s.active ?: return
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(S.section)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(S.group)) {
            if (many) Column(verticalArrangement = Arrangement.spacedBy(S.tight)) {
                // the label above the field (COMP-24)
                Txt("Find a preset", T.capMedium, p.text2, modifier = Modifier.padding(start = S.group))
                androidx.compose.foundation.text.BasicTextField(query, { query = it.take(40) }, singleLine = true, textStyle = T.body.copy(color = p.text1), cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false, imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().heightIn(min = S.h48).focusRing(Rad.r1).clip(androidx.compose.foundation.shape.RoundedCornerShape(Rad.r1)).background(p.control)
                        .semantics { contentDescription = "Find a preset" }.padding(horizontal = S.group, vertical = S.inset))
            }
            // the result of an import or an export, at its cause (STATE-12); a normal result is plain text (CALM-31)
            when {
                s.importError != null -> Status(Mark.CAUTION, "Not imported: ${s.importError}")
                s.imported != null -> StateText(Mark.OK, "Imported “${s.imported}”" + (if (s.importedDup) ", a second copy" else "") + ".")
                s.exported != null -> StateText(Mark.OK, s.exported)
                s.bHint && s.presetB == null -> Status(Mark.NONE, "B is empty. Choose a preset. Then tap Load to B.")
            }
            // no match: what was looked for, and the way back (STATE-44)
            if (many && shownList.isEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.inset), verticalArrangement = Arrangement.spacedBy(S.related)) {
                Txt("No preset name has “${query.trim()}”.", T.body, modifier = Modifier.align(Alignment.CenterVertically)); Pill("Clear the search") { query = "" } }
            if (shownList.isNotEmpty()) LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(Rad.r3)).background(p.layer)
                .semantics { contentDescription = "Presets" }.selectableGroup(), state = list) {
                itemsIndexed(shownList, key = { _, it -> it.id }) { i, pr ->
                    val on = pr.id == sel.id
                    Column {
                        if (i > 0) Box(Modifier.fillMaxWidth().padding(start = S.group).height(1.dp).background(p.sep))
                        Row(Modifier.fillMaxWidth().heightIn(min = S.rowOne).focusRingInside(Rad.r1).background(if (on) p.selFill else androidx.compose.ui.graphics.Color.Transparent)
                            .semantics(mergeDescendants = true) { selected = on }.tap(ground = if (on) Ground.RAISED else Ground.LAYER) { selId = pr.id }
                            .padding(horizontal = S.group, vertical = S.tight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
                                // two lines at a very large font size, so the name is not cut (A11Y-13)
                                Txt(pr.name, T.label, maxLines = if (large()) 2 else 1, modifier = Modifier.weight(1f, false))
                                // a read-only preset has a lock, not a word (DESIGN.md 10.29.7)
                                if (pr.readOnly) Box(Modifier.semantics { contentDescription = "Read-only" }) { Icon(Ic.lock, p.text2, 20.dp) }
                            }
                            // the state in a slot of a fixed minimum width, so the small curves line up in one column (DESIGN.md 10.35)
                            Box(Modifier.widthIn(min = PRESET_STATE_W * fsk()), contentAlignment = Alignment.CenterEnd) {
                                presetRowState(pr, s).takeIf { it.isNotEmpty() }?.let { Txt(it, T.cap, p.text2, maxLines = 1) } }
                            Canvas(Modifier.width(120.dp / fsk()).height(36.dp)) {
                                val path = Path()
                                (0..90).forEach { k -> val f = 20 * 1000.0.pow(k / 90.0); val x = (log10(f / 20) / 3).toFloat() * size.width
                                    val y = (0.5f - (Eq.curveDb(pr.bands, f) * 1.6 / 30).toFloat()) * size.height; if (k == 0) path.moveTo(x, y) else path.lineTo(x, y) }
                                drawLine(p.gridZero, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
                                drawPath(path, p.text1, style = Stroke(2.dp.toPx()))          // lines at least 2 dp (DATA-28)
                            }
                        }
                    }
                }
            }
            // presets deleted in this session can come back (A11Y-26, STATE-07)
            if (s.trash.isNotEmpty()) Section("Recently deleted") {
                s.trash.forEach { (_, pr) -> GroupRow(pr.name, labelColor = p.text2) { Pill("Restore", modifier = Modifier.semantics { contentDescription = "Restore “${pr.name}”" }) { c.restore(pr.id) } } }
            }
        }
        Column(Modifier.width(W.pane * fsk().coerceAtMost(1.25f)).fillMaxHeight().verticalScroll(LocalMemory.current.presetScroll), verticalArrangement = Arrangement.spacedBy(S.section)) {
            val inUse = sel.id == s.activeId
            // the name once, in the heading (LAYOUT-13); the full name for a screen reader (LAYOUT-06)
            Txt(sel.name.ifBlank { "this preset" }, T.head, maxLines = 3, modifier = Modifier.padding(start = S.group).semantics { heading() })
            Section {
                // the preset in use has no Load row: "In use" says it, and Revert is in the EQ title menu (DESIGN.md 10.35, NAV-07)
                // the preset on B stays on B: no Load to A for it (owner 2026-12-21, 10.40)
                if (!inUse) ActionRow("Load", enabled = s.bId != sel.id) { c.requestLoad(sel.id) }
                // the preset on A cannot go to B: A and B never hold the same preset (10.40)
                ActionRow(if (s.bId == sel.id) "On B" else if (inUse) "On A" else "Load to B", enabled = s.bId != sel.id && !inUse) { c.loadToB(sel.id) }
                ActionRow("Rename…", enabled = !sel.readOnly, name = "Rename preset") { c.dialog(Dialog.Rename(sel.id, sel.name)) }
                ActionRow("Share") { c.exportJson(sel.id, compact = true)?.let { c.dialog(Dialog.Qr(sel.name, it, changed = sel.id == s.activeId && s.dirty)) } }
                ActionRow("Save a copy…", name = "Save a copy of “${sel.name.ifBlank { "this preset" }}”") { c.dialog(Dialog.SaveAs(c.copyName(sel.name), srcId = sel.id)) }
            }
            // a preset made for another car still loads (J8, DATA-08)
            val other = c.otherCar(sel, s)
            if (other.isNotEmpty()) Status(Mark.CAUTION, "Made for another car: ${other.joinToString(", ")}. It still loads.")
            // off for a read-only preset or the preset in use; the name is in the heading, so it speaks the name (LAYOUT-13)
            Section { ActionRow("Delete preset", enabled = !sel.readOnly && !inUse, destructive = true, name = "Delete “${sel.name.ifBlank { "this preset" }}”") { c.delete(sel.id); selId = s.activeId } }
        }
    }
}

/** The minimum width of the state slot of a preset row ("In use", "On B"), times the font size (design `.prow`). */
val PRESET_STATE_W = 64.dp
/** From this many presets on, a search field is above the list (NAV-31). */
const val PRESET_SEARCH_FROM = 8
/** The state of a preset row: "In use", "Edited" and "On B" (J3); a read-only preset has its lock. */
fun presetRowState(pr: com.soundstage.dsp.data.Preset, s: UiState): String = listOfNotNull(
    if (pr.id == s.activeId) (if (s.dirty) "In use, edited" else "In use") else null,
    if (pr.id == s.bId) "On B" else null).joinToString(", ")

/**
 * Settings (DESIGN.md 10.29.5, 10.35): two columns of sections that scroll as one, 13 rows with Advanced closed (NAV-58).
 * Column 1: Car (Amplifier, System check) and Head unit. Column 2: Display and About. The display settings change no sound:
 * on when the link is lost.
 */
@Composable
fun ColumnScope.SettingsScreen(c: Controller, s: UiState, host: Host) {
    val two = !large()
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(LocalMemory.current.settingsScroll)) {
        if (two) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(S.section)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.section)) { CarSection(c, s); HeadUnitSection(c, s, host) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.section)) { DisplaySection(c, s); AboutSection() }
        } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(S.section)) {
            CarSection(c, s); HeadUnitSection(c, s, host); DisplaySection(c, s); AboutSection()
        }
    }
}

/** The amplifier choices: one pop-up button (DESIGN.md 10.29.5); chosen only by the owner or found by the system check (COMP-30). */
val AMP_KEYS = listOf("hu", "hk", "ext")
val AMP_LABELS = listOf("Built-in", "Harman Kardon", "Other")

/**
 * Car (DESIGN.md 10.35): the amplifier (a pop-up button; "Choose the amplifier" only while none is chosen or found) and the
 * system check (one row with its state; it opens the sheet).
 */
@Composable
private fun CarSection(c: Controller, s: UiState) {
    val state = systemCheckState(s)
    val attention = !s.acousticRunning && s.acoustic.any { it.mark == Mark.CAUTION || it.mark == Mark.DANGER }
    Section("Car") {
        GroupRow("Amplifier", sub = if (s.ampShown == null) "Choose the amplifier" else null) {
            PopupButton("Amplifier", AMP_LABELS, AMP_KEYS.indexOf(s.ampShown), { c.setAmp(AMP_KEYS[it]) }, Modifier.width(popupWidth(AMP_LABELS))) }
        // a result that needs attention has its mark and word (COL-24); any other state is plain (CALM-31)
        GroupRow("System check", value = if (attention) null else state, chevron = true, name = "System check: $state",
            onClick = { c.openSheet(com.soundstage.dsp.state.Sheet.SYSTEM_CHECK) }) { if (attention) StateText(Mark.CAUTION, state) }
    }
}

/** The head-unit readouts under Advanced, in this order (DESIGN.md 10.35); the others follow them. */
private val HU_FIRST = listOf("Head-unit service", "Car protocol")

/**
 * Head unit (DESIGN.md 10.29.5, 10.35): Start after ACC on, Exact filters and Notifications; Advanced: Connection, Car
 * protocol, Read again, the other readouts, the chip registers and the warning counts (STATE-50).
 */
@Composable
private fun HeadUnitSection(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    @Composable fun row(r: com.soundstage.dsp.state.CheckRow, label: String = r.label) =
        LabelRow(label, style = T.label, labelColor = p.text1, stacked = r.value.length > 40) { StateText(r.mark, r.value, large = true) }
    Section("Head unit") {
        // the loading line only after 500 ms (STATE-03)
        if (delayedLoading(s.checks.isEmpty())) Box(Modifier.padding(horizontal = S.group, vertical = S.inset)) { Status(Mark.WAIT, "Reading the head unit") }
        s.checks.firstOrNull { it.label == Controller.ROW_ACC }?.let { row(it) }
        SwitchRow("Exact filters", s.exact && s.chipWritable, enabled = s.chipWritable) { c.setExact(it) }
        NotificationRow(s, host)
        Advanced("Head unit", s.advOpen(Adv.HEAD_UNIT), { c.setAdvanced(Adv.HEAD_UNIT, it) }) {
            s.checks.firstOrNull { it.label == "Head-unit service" }?.let { row(it, "Connection") }
            s.checks.firstOrNull { it.label == "Car protocol" }?.let { row(it) } ?: GroupRow("Car protocol", value = "Not read")
            // "Read again": this section reads, direct chip access included (J9); the system check measures (audit N12)
            ActionRow("Read again") { c.readAgain() }
            s.checks.filter { it.label != Controller.ROW_ACC && it.label !in HU_FIRST }.forEach { row(it) }
            RegisterRows(c, s, host)
            // how often each warning was shown, accepted and overridden: diagnostics, not a step of the system check (CALM-01, STATE-50)
            WarningCounts(s.warnings)
        }
    }
}

/** The state of the system check in a few words, for its row. */
fun systemCheckState(s: UiState): String = when {
    s.acousticRunning -> "Running"
    s.acoustic.isEmpty() -> "Not run"
    else -> { val n = s.acoustic.count { it.mark == Mark.CAUTION || it.mark == Mark.DANGER }; if (n == 0) "No problem found" else "$n to check" }
}

/**
 * The display settings and their defaults (one "Reset" for the section, with Undo; DESIGN.md 10.29.7, 10.35). The segmented
 * controls have the 18 sp body size (TYPE-11).
 */
@Composable
private fun DisplaySection(c: Controller, s: UiState) = CompositionLocalProvider(LocalHold provides null) {
    val motions = listOf("system", "reduced", "off")
    val changed = s.theme != ThemeMode.AUTO || s.driverRight || s.motionSetting != "system" || s.cabinStill || s.contrastMore || s.textSpacing != 0
    Section("Display", action = { TextBtn("Reset", enabled = changed, modifier = Modifier.semantics { contentDescription = "Reset display settings" }) {
        // one Reset for the 6 values, with Undo (STATE-07)
        c.resetDisplay() } }) {
        GroupRow("Appearance") { Seg(listOf("Automatic", "Night", "Day"), s.theme.ordinal, { c.setTheme(ThemeMode.entries[it]) }, name = "Appearance") }
        GroupRow("Driver side") { Seg(listOf("Left", "Right"), if (s.driverRight) 1 else 0, { c.setDriverRight(it == 1) }, name = "Driver side") }
        // reduced motion in the app, apart from Android's setting (MOT-08); Off stops every animation (MOT-09)
        GroupRow("Motion") { Seg(listOf("System", "Reduced", "Off"), motions.indexOf(s.motionSetting).coerceAtLeast(0), { c.setMotion(motions[it]) }, name = "Motion") }
        // the cabin light follows the music or stays still; the words say what it does (COPY-30, A11Y-34)
        GroupRow("Cabin light") { Seg(listOf("Follows music", "Still"), if (s.cabinStill) 1 else 0, { c.setCabinLight(it == 1) }, name = "Cabin light") }
        // more contrast: text 2 and the edges one step stronger (COL-19); Standard also follows Android's contrast
        GroupRow("Contrast") { Seg(listOf("Standard", "More"), if (s.contrastMore) 1 else 0, { c.setContrast(it == 1) }, name = "Contrast") }
        // line height and letter spacing in 3 steps; Widest is WCAG 1.4.12 (A11Y-35, A11Y-15)
        GroupRow("Text spacing") { Seg(TEXT_SPACING, s.textSpacing.coerceIn(0, 2), { c.setTextSpacing(it) }, name = "Text spacing") }
    }
}

/** The app's own version name, read from the build (DESIGN.md 10.29.10, DATA-59). */
val APP_VERSION: String = com.soundstage.dsp.BuildConfig.VERSION_NAME

/** About: the version of the app (DESIGN.md 10.29.10), the last section of Settings. */
@Composable
private fun AboutSection() = Section("About") { GroupRow("Version", value = APP_VERSION) }

/** The text spacing steps (A11Y-35). */
val TEXT_SPACING = listOf("Normal", "Wider", "Widest")

/**
 * The notification row (Settings, Head unit): asked for here, from the row that names it, with its reason (PLAT-26, NAV-26);
 * then set in Android (CALM-20).
 */
@Composable
private fun NotificationRow(s: UiState, host: Host) = CompositionLocalProvider(LocalHold provides null) {
    GroupRow("Notifications", sub = (if (s.notif.startsWith("refused")) "Refused. " else "") + "Shows that the app keeps your preset on the head unit.") {
        when (s.notif) {
            "allowed" -> Pill("Open notification settings") { host.openNotificationSettings() }
            "refused" -> Pill("Ask again") { host.askNotificationPermission() }
            "refused2" -> Pill("Open app settings") { host.openAppSettings() }
            else -> Pill("Allow notification") { host.askNotificationPermission() }
        }
    }
}

/**
 * The value a check row of the system check shows: none before the check runs (TELL-48); the running row and the done or
 * failed rows show theirs.
 */
fun checkRowValue(r: com.soundstage.dsp.state.CheckRow): String? = if (r.mark == Mark.NONE && (r.value.isEmpty() || r.value == "Not checked")) null else r.value

/**
 * The system check in its page sheet (DESIGN.md 10.29.4): the 8 checks and their results and the end of a run with one next
 * step (STATE-20). The run is the sheet's primary. The warning counts are in Settings, Head unit, Advanced (10.35).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.SystemCheckSheet(c: Controller, s: UiState, @Suppress("UNUSED_PARAMETER") host: Host, live: Boolean) {
    val p = LocalPal.current
    SheetBar(c, s, "System check", { if (live) c.closeSheet() }, if (s.acousticRunning) ({ Pill("Stop", alt = "Run system check", enabled = live) { c.stopRun() } })
        else ({ Pill(if (s.acoustic.isEmpty()) "Run system check" else "Check again", primary = true, enabled = live) { c.requestSystemCheck() } }))
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(LocalMemory.current.systemCheckScroll).padding(bottom = S.group), verticalArrangement = Arrangement.spacedBy(S.section)) {
        // the end of a run: how many pass, and one next step (STATE-20)
        if (!s.acousticRunning && s.acoustic.isNotEmpty() && s.acoustic.none { it.mark == Mark.WAIT } && s.acousticResult?.startsWith("Measured") == true) {
            val (head, next) = Controller.checkSummary(s.acoustic)
            Column(verticalArrangement = Arrangement.spacedBy(S.related)) { Txt(head, T.head.num()); next?.let { Note(it) } }
        }
        // while it runs: the step, a bar and the minutes left (STATE-05)
        if (s.acousticRunning) CheckProgress(s.acousticProgress, "System check progress")
        // without the question, the caution stays at the button (CALM-10)
        if (!s.acousticRunning && s.skipSystemWarning) Status(Mark.CAUTION, "Sound source does not come back", label = true)
        // the owner's own Stop is not a fault: a plain note (CALM-03); every other result is a caution with its next step (COPY-07)
        s.acousticResult?.let { r ->
            Column(verticalArrangement = Arrangement.spacedBy(S.related)) {
                if (r.startsWith("Stopped after") || r.startsWith("Measured")) Note(r) else Status(Mark.CAUTION, r)
                // the places the next step names have a button each (COPY-30)
                if (r == Msg.BUSY) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                    Pill("Open Auto-tune") { c.openSheet(com.soundstage.dsp.state.Sheet.AUTO) }; Pill("Open volume check") { c.openSheet(com.soundstage.dsp.state.Sheet.VOLUME_CHECK) } }
            }
        }
        // the same names as the run uses (second review N2-9)
        val rows = s.acoustic.ifEmpty { listOf("Left and right routing", if (s.amp == "hk") "Harman Kardon (HK) amp fade" else "Head-unit fade", "Head-unit sub output", "Step size of the HK amp", "Volume chain",
            "Effects on CarPlay and Android Auto", "Delay calibration", "Equalizer model check").map { com.soundstage.dsp.state.CheckRow(it, "", Mark.NONE) } }
        CountShown(c, "W30", rows.any { it.mark == Mark.CAUTION || it.mark == Mark.DANGER })
        Section("Checks") {
            rows.forEachIndexed { i, r -> ListRow(minHeight = S.rowOne) {
                Box(Modifier.width(28.dp)) { Txt("${i + 1}", T.capStrong, p.text2) }
                Column(Modifier.weight(1f)) { Txt(r.label, T.label)
                    // the volume chain row opens the volume check when the chain clips (J7)
                    if (r.value.endsWith("in Processing") || r.value.endsWith("in Loudness") || (r.label == "Volume chain" && r.mark == Mark.CAUTION))
                        Box(Modifier.padding(top = S.tight)) { Pill("Open volume check") { c.openSheet(com.soundstage.dsp.state.Sheet.VOLUME_CHECK) } } }
                // a pass is plain text; only a result that needs attention has its mark (CALM-31); no value before it runs (TELL-48)
                checkRowValue(r)?.let { StateText(r.mark, it) } } }
        }
    }
}

/** The passive filter of a speaker (Speakers, Advanced): the plot, its values and the six driver values, as rows. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PassiveFilterPanel(c: Controller, s: UiState) {
    val p = LocalPal.current
    val m = s.pf[s.pfSel] ?: return
    // the speakers entered in Speakers, not fixed names (TELL-12, DATA-10)
    GroupRow("Passive filter") { Seg(PF_SPEAKERS.map { pfSpeakerLabel(it, s.speakerModels).substringBefore(':') }, if (s.pfSel == "dash") 0 else 1, { c.setPfSel(PF_SPEAKERS[it]) }, name = "Speaker") }
    Column(Modifier.fillMaxWidth().padding(horizontal = S.group, vertical = S.inset), verticalArrangement = Arrangement.spacedBy(S.related)) {
        // the value labels sit in a gutter that grows with the font size, so "0 dB" is never cut (A11Y-13)
        val k = fsk(); val gutter = (S.loose + S.group) * k
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(88.dp + S.section * k).padding(start = gutter)) {
            val wPx = constraints.maxWidth.toFloat(); val gh = with(androidx.compose.ui.platform.LocalDensity.current) { 88.dp.toPx() }
            val d = androidx.compose.ui.platform.LocalDensity.current
            listOf(0.0 to "0\u00A0dB", -30.0 to "−30").forEach { (db, t) -> Txt(t, T.cap.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), p.text2, maxLines = 1,
                modifier = Modifier.width(gutter - S.tight).offset { androidx.compose.ui.unit.IntOffset(with(d) { -gutter.roundToPx() }, (((12 - db) / 46) * gh).toInt() - with(d) { (10.dp * k).roundToPx() }) }) }
            (if (large()) listOf(20.0, 1000.0, 10_000.0) else listOf(20.0, 100.0, 1000.0, 10_000.0)).forEachIndexed { i, f -> val x = ((log10(f / 20) / 3) * wPx).toInt(); val lw = with(d) { (56.dp * fsk()).roundToPx() }
                Txt(if (i == 0) "20\u00A0Hz" else fmtF(f), T.cap.copy(textAlign = if (i == 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.Center), p.text2, maxLines = 1,
                    modifier = Modifier.width(56.dp * fsk()).offset { androidx.compose.ui.unit.IntOffset(if (i == 0) x else x - lw / 2, gh.toInt() + with(d) { 4.dp.roundToPx() }) }) }
            // named with its content (A11Y-18, DATA-32)
            Canvas(Modifier.fillMaxWidth().height(88.dp).well(Rad.r1).semantics { contentDescription = filterSummary(s.pfSel, m, s.speakerModels) }) {
                val x = { f: Double -> (log10(f / 20) / 3).toFloat() * size.width }; val y = { db: Double -> ((12 - db.coerceIn(-34.0, 12.0)) / 46).toFloat() * size.height }
                listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0).forEach { f -> drawLine(p.grid, Offset(x(f), 0f), Offset(x(f), size.height), 1f) }
                drawLine(p.gridZero, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1f)
                fun line(fn: (Double) -> Double) = Path().apply { (0..140).forEach { i -> val f = 20 * 1000.0.pow(i / 140.0); if (i == 0) moveTo(x(f), y(fn(f))) else lineTo(x(f), y(fn(f))) } }
                m.labelHz?.let { fc -> drawPath(line { f -> labelDb(fc, f) }, p.muted, style = Stroke(1.5.dp.toPx())) }
                drawPath(line { m.db(it, false) }, p.muted, style = Stroke(2.dp.toPx()))
                drawPath(line { m.db(it, true) }, p.text1, style = Stroke(3.dp.toPx()))
            }
            // direct labels at the right ends, kept a line apart (DATA-29): no key (DESIGN.md 10.29.7)
            val ys = listOfNotNull("With filter" to m.db(18_000.0, true), "Driver alone" to m.db(18_000.0, false), m.labelHz?.let { "Label value" to labelDb(it, 18_000.0) })
                .map { (t, db) -> t to ((12 - db.coerceIn(-34.0, 12.0)) / 46 * gh).toFloat() }.sortedBy { it.second }
            val step = with(d) { (20.dp * k).toPx() }; var last = -step
            ys.forEach { (t, y0) -> val y = maxOf(y0, last + step).coerceAtMost(gh - step / 2); last = y
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) { Txt(t, if (t == "With filter") T.capMedium else T.cap, if (t == "With filter") p.text1 else p.text2, maxLines = 1,
                    modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(-S.tight.roundToPx(), (y - step / 2).toInt().coerceAtLeast(0)) }.clip(androidx.compose.foundation.shape.RoundedCornerShape(Rad.r1))
                        .background(p.well).padding(horizontal = S.tight).clearAndSetSemantics {}) } }
        }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.section), verticalArrangement = Arrangement.spacedBy(S.related)) {
            // calculated from example driver values: an estimate, not a measurement (DATA-09, DATA-13); a missing value says why (COPY-10)
            listOf("Estimated −3\u00A0dB point" to (m.minus3()?.let { hzParts(it) } ?: ("No −3\u00A0dB point from ${hzRange(20.0, 20_000.0)}" to "")),
                "Label value" to (m.labelHz?.let { hzParts(it).let { (v, u) -> v to "$u at 4\u00A0Ω" } } ?: ("No label value: the label shows no filter" to "")),
                "Estimated phase at 700\u00A0Hz" to (sgn(m.phaseAt700(), 0) to "°")).forEach { (l, vu) -> Column { Txt(l, T.cap, p.text2)
                    if (vu.second.isEmpty()) Txt(vu.first, T.bodyMedium, p.text2) else ValueUnit(vu.first, vu.second, T.bodyMedium) } }
        }
        Txt("Example driver values: change them to your speakers", T.cap, p.text2)
    }
    fun r2(v: Double) = (v * 100).roundToLong() / 100.0              // rounds, so 0.1 + 0.2 does not become 0.29
    // the Thiele–Small short names come after their meaning (audit N17, COPY-44)
    @Composable fun row(label: String, unit: String, v: Double, d: Int, step: Double, lo: Double, hi: Double, set: (Double) -> com.soundstage.dsp.dsp.PassiveModel) =
        StepperRow(label, num(v, d) + if (unit.isEmpty()) "" else "\u00A0$unit", name = label, valueWidth = 112.dp,
            onDec = { c.setPf(set(r2((v - step).coerceIn(lo, hi)))) }, onInc = { c.setPf(set(r2((v + step).coerceIn(lo, hi)))) })
    row("Capacitor", "µF", m.cUf, 0, 1.0, 0.0, 300.0) { m.copy(cUf = it) }
    row("Coil", "mH", m.lMh, 2, 0.05, 0.0, 5.0) { m.copy(lMh = it) }
    row("Coil inductance (Le)", "mH", m.leMh, 2, 0.01, 0.0, 2.0) { m.copy(leMh = it) }
    row("Coil resistance (Re)", "Ω", m.re, 1, 0.1, 1.0, 10.0) { m.copy(re = it) }
    row("Resonance (Fs)", "Hz", m.fs, 0, 5.0, 20.0, 2000.0) { m.copy(fs = it) }
    row("Total Q (Qts)", "", m.qts, 1, 0.1, 0.2, 4.0) { m.copy(qts = it) }
}

/** The first-order curve the label value of a crossover stands for (dB at [f]). */
private fun labelDb(fc: Double, f: Double) = -10 * log10(1 + (fc / f).pow(2))

/** The two speakers that have a passive filter: the dash and the front doors (keys of [UiState.pf]). */
val PF_SPEAKERS = listOf("dash", "door")
/** "Dash: <model>" or "Front doors: <model>", with the model entered in Speakers (TELL-12, DATA-10). */
fun pfSpeakerLabel(which: String, models: Map<String, String>): String = pfSpeaker(which, models).let { (place, m) -> if (m == null) place else "$place: $m" }
private fun pfSpeaker(which: String, models: Map<String, String>): Pair<String, String?> {
    val (place, key) = if (which == "dash") "Dash" to "dash" else "Front doors" to "front"
    return place to models[key]?.trim()?.takeIf { it.isNotEmpty() }
}

/** The passive-filter plot in words (A11Y-18, DATA-32). */
fun filterSummary(which: String, m: com.soundstage.dsp.dsp.PassiveModel, models: Map<String, String> = emptyMap()): String =
    "Passive filter of the ${pfSpeaker(which, models).let { (place, m) -> place.lowercase() + (m?.let { " ($it)" } ?: "") }}: driver alone and with the filter, 20\u00A0Hz to 20\u00A0kHz. " +
        (m.minus3()?.let { "Estimated −3\u00A0dB point ${kotlin.math.round(it).toInt()}\u00A0Hz" } ?: "No −3\u00A0dB point") +
        (m.labelHz?.let { ", label value ${kotlin.math.round(it).toInt()}\u00A0Hz" } ?: "")

/** The warnings of DESIGN.md 10.10 by ID, in a few words, for the counts table (STATE-50). */
private val WARNING_NAMES = mapOf(
    "W01" to "Unsaved changes", "W02" to "Volume check", "W03" to "System check", "W04" to "Apply offset",
    "W10" to "Link lost", "W11" to "Not saved", "W13" to "Bands not confirmed", "W14" to "Head unit rounds",
    "W15" to "Exact filters off", "W16" to "Front and rear split", "W17" to "Rear high-pass", "W18" to "High-pass over Low cut",
    "W19" to "Loudness twice", "W20" to "Speed volume twice", "W21" to "Bands left out", "W22" to "Microphone not allowed",
    "W23" to "Head-unit microphone", "W24" to "Level", "W25" to "Capture consent", "W26" to "Media stream", "W27" to "Offset not confirmed",
    "W28" to "Surround off", "W29" to "Start view", "W30" to "System check results")

/**
 * The warning counts (STATE-50), rows of Settings, Head unit, Advanced (DESIGN.md 10.35): per warning, how often it was shown,
 * accepted (the owner changed the setting) and overridden (the owner went on). Kept on this head unit; the app has no network.
 */
@Composable
private fun WarningCounts(w: Map<String, com.soundstage.dsp.state.WarnCount>) {
    val shown = w.filterValues { it.shown > 0 }.toSortedMap()
    @Composable fun row(a: String, b: String, c2: String, d: String, st: androidx.compose.ui.text.TextStyle) = ListRow(gap = S.inset) {
        Txt(a, st, modifier = Modifier.weight(1f)); listOf(b, c2, d).forEach { v -> Txt(v, st.num().copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), modifier = Modifier.width(104.dp * fsk()), cut = false) } }
    if (shown.isEmpty()) GroupRow("Warning counts", value = "No warning shown yet")
    else { row("Warning", "Shown", "Accepted", "Overridden", T.capMedium)
        shown.forEach { (id, n) -> row("$id ${WARNING_NAMES[id] ?: ""}".trim(), "${n.shown}", "${n.accepted}", "${n.overridden}", T.label) } }
}

/** Scrolls a list so item [i] is in view: 250 ms ease-in-out, or at once with reduced motion (MOT-30). */
suspend fun androidx.compose.foundation.lazy.LazyListState.glideTo(i: Int, reduced: Boolean) {
    val vis = layoutInfo.visibleItemsInfo
    if (reduced || vis.isEmpty()) { scrollToItem(i); return }
    val step = vis.sumOf { it.size } / vis.size + layoutInfo.mainAxisItemSpacing
    val target = i * step; val now = firstVisibleItemIndex * step + firstVisibleItemScrollOffset
    animateScrollBy((target - now).toFloat(), androidx.compose.animation.core.tween(Motion.scroll, easing = Motion.easeInOut))
}


/**
 * The chip register reader (DESIGN.md 10.31): reads the sound chip's registers, shows what changed since the read
 * before, and shares every read of this session as a text file. It only reads.
 */
@Composable
private fun RegisterRows(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    val r = s.regs
    val value = when {
        !s.chipWritable -> null
        r.failed -> "Not read: the chip did not answer"
        r.reads == 0 -> "Not read"
        r.reads == 1 -> "Read 1 at ${com.soundstage.dsp.state.clock(r.lastAt)}"
        else -> "Read ${r.reads} at ${com.soundstage.dsp.state.clock(r.lastAt)}, ${r.changed} changed since read ${r.reads - 1}"
    }
    LabelRow("Chip registers", style = T.label, labelColor = p.text1, stacked = (value?.length ?: 0) > 40) {
        if (value == null) StateText(Mark.CAUTION, "No direct chip access", large = true)
        else if (r.failed) StateText(Mark.CAUTION, value, large = true)
        else Txt(value, T.label, p.text2)
    }
    r.changes.forEach { ch ->
        LabelRow(com.soundstage.dsp.chip.RegisterDump.hex4(ch.reg), style = T.label, labelColor = p.text1) {
            Txt("${com.soundstage.dsp.chip.RegisterDump.hex2(ch.old)} to ${com.soundstage.dsp.chip.RegisterDump.hex2(ch.new)}", T.label, p.text2)
        }
    }
    if (r.changed > r.changes.size) Box(Modifier.padding(horizontal = S.group, vertical = S.inset)) {
        Txt("${r.changes.size} of ${r.changed} shown. The file has all.", T.label, p.text2)
    }
    ActionRow(if (r.reading) "Reading registers" else "Read registers", enabled = s.chipWritable && !r.reading) { c.readRegisters() }
    ActionRow("Share registers", enabled = s.chipWritable && r.reads > 0) { c.registersText()?.let { host.shareRegisters("chip-registers.txt", it) } }
}
