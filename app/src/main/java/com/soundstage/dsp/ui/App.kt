package com.soundstage.dsp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.dialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import com.soundstage.dsp.state.Ab
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.ThemeMode
import com.soundstage.dsp.state.UiState

/** Calls into the activity for things that need it: file pickers, share, the capture consent. */
interface Host {
    fun pickPresetFile()
    fun pickCalibrationFile()
    fun sharePreset(name: String, json: String)
    fun askCapture()
    fun askMicPermission(then: () -> Unit)
    fun askLocationPermission(then: () -> Unit)
    fun pickQrImage()
    /** Android's page for this app (permissions), after 2 refusals (PLAT-26). */
    fun openAppSettings() {}
    fun shareText(name: String, json: String) = sharePreset(name, json)
    /** Android's page for the app's notification channel (CALM-20). */
    fun openNotificationSettings() {}
    /** Android's sound settings, where the head unit keeps the volume offset (COPY-30). */
    fun openSoundSettings() {}
    /** Android allows location for the app now (COMP-31: the road-noise switch never asks for it). */
    fun locationAllowed(): Boolean = true
}

/** UI state that outlives a screen: one scroll position per tab of Speakers, Processing and System, and the Presets list (NAV-04). */
class UiMemory { val speakerScroll = List(4) { androidx.compose.foundation.ScrollState(0) }
    val fxScroll = List(4) { androidx.compose.foundation.ScrollState(0) }
    val systemScroll = List(4) { androidx.compose.foundation.ScrollState(0) }
    /** The passive-filter panel on System, This car. */
    val filterScroll = androidx.compose.foundation.ScrollState(0)
    val presetList = androidx.compose.foundation.lazy.LazyListState() }
val LocalMemory = androidx.compose.runtime.staticCompositionLocalOf { UiMemory() }

@Composable
fun AppRoot(c: Controller, s: UiState, host: Host) {
    NightDrive(s.night) {
        val p = LocalPal.current
        // read in the draw phase only: the cabin light redraws at the spectrum rate without recomposing the screens
        val amb = c.ambient.collectAsState()
        val memory = remember { UiMemory() }
        // focus goes back to the control that opened a dialog when it closes (COMP-09, A11Y-21)
        var opener by remember { mutableStateOf<androidx.compose.ui.focus.FocusRequester?>(null) }
        androidx.compose.runtime.LaunchedEffect(s.dialog == null) {
            if (s.dialog != null) opener = Opener.last
            else { opener?.let { r -> runCatching { r.requestFocus() } }; opener = null }
        }
        // edge to edge: the page and its light run under the system bars; the content keeps to the safe area (PLAT-18)
        Box(Modifier.fillMaxSize().background(p.bg).drawBehind {
            // cabin ambient light that follows the music level (owner decision; DESIGN.md deviations TELL-01/26, audit T8)
            // Calm: the light holds still (A11Y-34)
            val k = 0.45f + 0.55f * (if (s.calm) 0.6f else amb.value)
            // each gradient has a mid stop mixed in OKLab (COL-10)
            drawRect(Brush.radialGradient(oklabStops(p.amb1.copy(alpha = p.amb1.alpha * k), p.amb1.copy(alpha = 0f)), Offset(0f, 0f), size.maxDimension * 0.6f))
            drawRect(Brush.radialGradient(oklabStops(p.amb2.copy(alpha = p.amb2.alpha * k), p.amb2.copy(alpha = 0f)), Offset(size.width, size.height), size.maxDimension * 0.55f))
        }.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)) { CompositionLocalProvider(LocalMemory provides memory) {
            if (s.start !is Start.Ready) StartView(c, s.start)
            else {
                // Back goes to Tune first, then leaves the app (audit N5); a dialog has its own Back
                BackHandler(enabled = s.screen != Screen.TUNE && s.dialog == null) { c.go(Screen.TUNE) }
                // the rail sits on the driver's side
                CompositionLocalProvider(LocalLayoutDirection provides if (s.driverRight) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    // while a dialog is open the screens behind it are out of the TalkBack order (audit T16)
                    // link lost: every control that writes to the chip is off; moving: only A/B, Load, the rail and tabs (PLAT-30)
                    val hold = when { s.linkLost -> Hold("Link lost: reconnecting…", false); s.moving -> Hold("Stop the car to change settings.", true); else -> null }
                    CompositionLocalProvider(LocalHold provides hold) {
                    Row(Modifier.fillMaxSize().then(if (s.dialog != null) Modifier.clearAndSetSemantics {} else Modifier)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Rail(c, s) }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            // 24 dp from the screen edge; 12 dp above and below, as the 640 dp height allows (SPACE-06, DESIGN.md)
                            Column(Modifier.weight(1f).padding(top = S.sectionGap, bottom = S.sectionGap, end = S.panelInset, start = if (s.driverRight) S.panelInset else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(S.sectionGap)) {
                                Header(c, s)
                                if (s.moving && s.screen != Screen.TUNE) Status(Mark.CAUTION, "Stop the car to change settings.")
                                when (s.screen) {
                                    Screen.TUNE -> TuneScreen(c, s, host)
                                    Screen.SPEAKERS -> SpeakersScreen(c, s)
                                    Screen.AUTO -> AutoScreen(c, s, host)
                                    Screen.FX -> FxScreen(c, s, host)
                                    Screen.PRESETS -> PresetsScreen(c, s, host)
                                    Screen.SYSTEM -> SystemScreen(c, s, host)
                                }
                            }
                        }
                    }
                    }
                }
            }
            s.dialog?.let { DialogLayer(c, s, it, host) }
        } }
    }
}

@Composable
private fun Rail(c: Controller, s: UiState) {
    val p = LocalPal.current
    // the rail scrolls when a large font size makes it taller than the screen (A11Y-13)
    Column(Modifier.width(96.dp * fsk()).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = S.s3), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf(Screen.TUNE to Ic.tune, Screen.SPEAKERS to Ic.speaker, Screen.AUTO to Ic.mic, Screen.FX to Ic.fx, Screen.PRESETS to Ic.presets, Screen.SYSTEM to Ic.system).forEach { (sc, ic) ->
            // the owner's names stay; the spoken name says what is inside (COPY-53)
            Tile(sc.title, ic, s.screen == sc, when (sc) { Screen.FX -> "Processing: loudness, road noise, volume"; Screen.SYSTEM -> "System: this car, head unit, checks, display"; else -> null }) { c.go(sc) }
        }
        Spacer(Modifier.height(S.s3))
        // Automatic → Night → Day → Automatic; the tile says which. A hairline sets it apart from the screens (audit N14)
        Box(Modifier.width(56.dp).height(1.dp).background(p.sep))
        // one tap between Night and Day; Automatic is chosen in System, Display (NAV-07, PLAT-31)
        Tile(if (s.night) "Night" else "Day", if (s.night) Ic.moon else Ic.sun, false, "Theme: ${if (s.night) "night" else "day"}. Change to ${if (s.night) "day" else "night"}") {
            c.setTheme(if (s.night) ThemeMode.DAY else ThemeMode.NIGHT) }
    }
}

@Composable
private fun Tile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, current: Boolean, description: String? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(Modifier.width(88.dp * fsk()).heightIn(min = S.h64).padding(vertical = S.s1).focusRing(Rad.r2).semantics(mergeDescendants = true) { selected = current; description?.let { contentDescription = it } }.tap(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(Rad.r2)).background(if (current) p.accentFill else Color.Transparent), contentAlignment = Alignment.Center) {
            Icon(icon, if (current) p.onAccent else p.text2)
        }
        Spacer(Modifier.height(S.s1))
        Txt(label, T.capMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), if (current) p.text1 else p.text2, maxLines = 2)
    }
}

@Composable
private fun Header(c: Controller, s: UiState) {
    val p = LocalPal.current
    val active = s.active
    // at a very large font size the slot (a status or the Undo toast) takes its own line under the header, and the chooser
    // takes the room the other controls leave, so nothing in the header is cut (A11Y-13)
    val big = large()
    Column(verticalArrangement = Arrangement.spacedBy(S.relatedGap)) {
    Row(Modifier.fillMaxWidth().heightIn(min = S.h48), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.relatedGap)) {
        Txt(s.screen.title, T.cap, Color.Transparent, maxLines = 1, modifier = Modifier.width(1.dp).semantics { heading() })   // for screen readers only
        // narrower when Linked/Front/Rear is shown, so the header slot keeps room at font size 1.25 (second review T2-4)
        val chooser = @Composable { m: Modifier -> Row(m.heightIn(min = S.h48).focusRing(Rad.r3).clip(RoundedCornerShape(Rad.r3)).background(p.control)
            .semantics(mergeDescendants = true) { contentDescription = "Preset: ${active?.name ?: "this preset"}" + listOfNotNull(if (s.dirty) "changed" else null,
                when (s.ab) { Ab.BYPASS -> "bypassed"; Ab.B -> "on B"; else -> null }).joinToString("") { ", $it" } + if (s.screen != Screen.PRESETS) ". Open Presets" else "" }
            .then(if (s.screen != Screen.PRESETS) Modifier.tap { c.go(Screen.PRESETS) } else Modifier)
            .padding(start = S.controlInset, end = S.s3), verticalAlignment = Alignment.CenterVertically) {
            Txt(midCut(active?.name ?: "", 34), T.bodyMedium, maxLines = 1, modifier = Modifier.weight(1f, false))
            // the state words stand apart from the name, which can hold commas (audit N19)
            val state = listOfNotNull(if (s.dirty) "changed" else null, when (s.ab) { Ab.BYPASS -> "bypassed"; Ab.B -> "on B"; else -> null }).joinToString(", ")
            if (state.isNotEmpty()) { Spacer(Modifier.width(S.s3)); Txt(state, T.body, p.muted, maxLines = 1) }
            // the chooser opens the Presets screen: an arrow to a place, not a drop-down mark (audit N15)
            // on Presets the chooser goes nowhere: no arrow, no tap (second review N15)
            if (s.screen != Screen.PRESETS) { Spacer(Modifier.width(S.s3)); Icon(Ic.chevron, p.muted) }
        } }
        if (big) Box(Modifier.weight(1f)) { chooser(Modifier) }
        else {
            chooser(Modifier.widthIn(max = (if (s.screen == Screen.TUNE && s.amp != "hk") 340.dp else 420.dp) * fsk()))
            // header slot: Undo toast, or the lost-link caution (inline at its cause); left-aligned, next to the chooser it
            // belongs to (LAYOUT-16)
            HeaderSlot(c, s, Modifier.weight(1f))
        }
        if (s.screen == Screen.TUNE && s.amp != "hk") Seg(listOf("Linked", "Front", "Rear"), if (s.linked) 0 else if (s.rear) 2 else 1, { c.setEqBank(it == 0, it == 2) }, name = "EQ mode")
        // on Tune while driving, the driving panel holds a larger A/B (no second one here)
        if (!(s.moving && s.screen == Screen.TUNE)) Seg(listOf("A", "B", "Bypass"), s.ab.ordinal, { c.setAb(Ab.entries[it]) }, name = "Compare A, B or bypass", whileDriving = true)
        val saved = active != null && !active.readOnly && !s.dirty && s.saveError == null
        // Save stores the EQ, so it is the primary button only on Tune (the other screens apply their settings at once);
        // "Saving" until the write ends, then "Saved" (STATE-02)
        val primaryHere = !saved && !s.saving && s.screen == Screen.TUNE
        // Save writes the file, not the chip: it stays on when the link is lost or the car moves
        CompositionLocalProvider(LocalHold provides null) {
            Pill(when { s.saving -> "Saving"; saved -> "Saved"; else -> "Save" }, primary = primaryHere, enabled = !saved && !s.saving, alt = "Saving") { if (s.saveError != null && !s.dirty) c.retrySave() else c.save() } }
    }
    if (big) HeaderSlot(c, s, Modifier.fillMaxWidth())
    }
}

/** The header slot: the Undo toast, a caution about the link or the save, or the B hint. Nothing when there is none. */
@Composable
private fun HeaderSlot(c: Controller, s: UiState, modifier: Modifier) {
    val p = LocalPal.current
    val bHint = s.bHint && s.presetB == null && s.screen != Screen.PRESETS && s.toast == null
    if (large() && s.saveError == null && !s.linkLost && !bHint && s.toast == null) return
    // a polite live region: TalkBack says "Not saved", "Link lost" and the Undo toast when they come (A11Y-19)
    Box(modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, contentAlignment = Alignment.CenterStart) {
        // short texts so they fit next to Linked/Front/Rear at font size 1.25; a caution stays next to an Undo instead of
        // under it (second review T2-4, T14)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s3)) {
            when {
                // the retry is the Save button itself (it is on again): no second button in the slot
                s.saveError != null -> Status(Mark.CAUTION, "Not saved: tap Save to try again.")
                s.linkLost -> LinkLost(s.linkLostAt)
                // the place named in the text has a button to it (COPY-30)
                bHint -> { Status(Mark.NONE, "B is empty."); Pill("Open Presets", whileDriving = true) { c.go(Screen.PRESETS) } }
            }
            // a floating layer: its shadow and the 1 px ring (SURF-23)
            if (s.toast != null) Row(Modifier.heightIn(min = S.h48).shadow(6.dp, RoundedCornerShape(Rad.r3), clip = false).background(p.raised, RoundedCornerShape(Rad.r3)).border(1.dp, p.text1.copy(alpha = 0.12f), RoundedCornerShape(Rad.r3))
                .padding(start = S.s4, end = S.s1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s3)) {
                Txt(s.toast.text, T.capMedium, maxLines = 1)
                s.toast.undo?.let { u -> Box(Modifier.heightIn(min = S.h48).focusRing().semantics { contentDescription = "Undo" }.tap(onClick = u).padding(horizontal = S.s3), contentAlignment = Alignment.Center) {
                    Txt("Undo", T.capStrong.copy(textDecoration = TextDecoration.Underline), p.text1) } }
                // no timer: the toast stays until Close, the next Undo, a load or a bank change (A11Y-26)
                Box(Modifier.heightIn(min = S.h48).focusRing().semantics { contentDescription = "Close" }.tap { c.dismissToast() }.padding(horizontal = S.s3), contentAlignment = Alignment.Center) {
                    Txt("Close", T.capMedium, p.text2) }
            }
        }
    }
}

@Composable
private fun StartView(c: Controller, st: Start) {
    data class V(val title: String, val lead: String, val rows: List<Pair<String, Pair<Mark, String>>>, val buttons: List<Triple<String, Boolean, () -> Unit>>,
                 /** The button marked "Recommended": the safe choice (STATE-29). */
                 val safe: Int = -1)
    val ok = Mark.OK; val none = Mark.NONE
    val svc = "Head-unit service" to (ok to "Connected"); val chip6 = "Sound chip" to (ok to "C32107")
    val v = when (st) {
        // the rows say what is known now, not what will be (DATA-12); titles and leads start with the meaning (COPY-47)
        is Start.Reading -> V("Reading the sound chip", "Nothing changes before the head-unit EQ is read. This takes about 2\u00A0seconds.",
            listOf("Head-unit service" to (if (st.service) ok to "Connected" else Mark.WAIT to "Connecting"),
                "Sound chip" to (if (st.chip) ok to "C32107" else if (st.service) Mark.WAIT to "Reading" else none to "Not read yet"),
                "Head-unit EQ" to (if (st.chip) Mark.WAIT to "Reading: ${st.bands} of ${st.of} bands" else none to "Not read yet")), emptyList())
        // no button while reading (audit N21); one name for the chip's EQ: "head-unit EQ" (audit N12); the real count (DATA-15)
        is Start.Read -> V("Head-unit EQ read", "Nothing was changed. Tune shows the head-unit EQ as it is now.",
            listOf(svc, chip6, "Head-unit EQ" to (ok to "${st.bands} bands")), listOf(Triple("Show the head-unit EQ", true) { c.showCurrentEq() }))
        // titles start with the subject, not "The" (COPY-51)
        Start.NoService -> V("Head-unit service missing", "Without the FYT service, the sound chip cannot be read or changed. Nothing was changed. Make sure the head unit has its stock FYT software, then try again.",
            listOf("Head-unit service" to (Mark.DANGER to "Not found"), "Sound chip" to (none to "Not checked"), "Head-unit EQ" to (none to "Not checked")), listOf(Triple("Try again", true) { c.retry() }))
        // words first, and no action that cannot help (audit N13)
        is Start.OtherChip -> V("Different sound chip in this head unit", "Only the C32107 sound chip is supported, so nothing is written to this one. The head-unit EQ stays as it is. You can close the app.",
            listOf(svc, "Sound chip" to (Mark.CAUTION to "Not the C32107 (reports ${st.id})"), "Head-unit EQ" to (none to "Not read")), emptyList())
        Start.NoReply -> V("No reply from the sound chip", "The head-unit service is connected, but it did not send the head-unit EQ in 5\u00A0seconds. Nothing was changed. Try again.",
            listOf(svc, "Head-unit EQ" to (Mark.CAUTION to "No reply in 5\u00A0seconds")), listOf(Triple("Try again", true) { c.retry() }))
        is Start.Updated -> V("Head-unit software changed", "After the update, the head unit uses its own EQ, not your preset. Load your preset again, or keep the head-unit EQ.",
            // the update is an event, not a good result: no OK mark (audit N20)
            listOf("Head-unit software" to (none to "Changed: ${st.from} to ${st.to}"), svc, chip6,
                "Direct chip access" to (if (st.chipWritable) ok to "Writable" else Mark.CAUTION to "Not writable: exact filters off, 1\u00A0dB steps"),
                "Your preset" to (Mark.CAUTION to "Not in the head unit")),
            // two equal choices: the app's own is not made louder (ETHIC-04); "Load" for presets (COPY-28)
            // keeping the head-unit EQ changes nothing: it is the safe choice, marked "Recommended" (STATE-29)
            listOf(Triple("Keep the head-unit EQ", false) { c.keepHeadUnitSettings() }, Triple("Load “${st.tuneName.ifBlank { "this preset" }}”", false) { c.applyTuneAfterUpdate() }), safe = 0)
        Start.Ready -> return
    }
    // a quick read shows nothing for its first 500 ms (STATE-03)
    if (st is Start.Reading && !delayedLoading(true)) return
    // it scrolls, so the last row and the buttons are never cut at a large font size (A11Y-13)
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = S.s8, vertical = S.s6), contentAlignment = Alignment.Center) {
        Column(Modifier.width(760.dp), verticalArrangement = Arrangement.spacedBy(S.s3)) {
            Txt(v.title, T.title, modifier = Modifier.semantics { heading() })
            Txt(v.lead, T.body, LocalPal.current.text2)
            // the label keeps its width; a long value wraps in its own column (second review N2-1); normal states are plain
            // text, only an exception has a mark (CALM-31)
            Column { v.rows.forEachIndexed { i, (k, m) -> LabelRow(k, i == 0, labelWidth = 240.dp * fsk()) { StateText(m.first, m.second) } } }
            Footer { v.buttons.forEachIndexed { i, (label, pri, go) -> if (i == v.safe) Recommended { m -> Pill(label, primary = pri, enabled = st !is Start.Reading, modifier = m, onClick = go) }
                else Pill(label, primary = pri, enabled = st !is Start.Reading, onClick = go) } }
        }
    }
}

@Composable
private fun DialogLayer(c: Controller, s: UiState, d: Dialog, host: Host) {
    val p = LocalPal.current
    val initial = remember(d) { when (d) { is Dialog.Rename -> d.value; is Dialog.SaveAs -> d.value; is Dialog.SpeakerModel -> d.value
        is Dialog.Number -> s.editBands.getOrNull(d.i)?.let { b -> when (d.param) { 'f' -> "${b.freq.toInt()}"; 'g' -> "${b.gain}"; else -> "${b.q}" } } ?: ""; else -> "" }.take(40) }
    var text by remember(d) { mutableStateOf(initial) }
    // the primary is pressed with no name, or a number that is not one: said at the field (COMP-25, COPY-08)
    var tried by remember(d) { mutableStateOf(false) }
    // Back on a changed name asks once (COMP-11)
    var askDiscard by remember(d) { mutableStateOf(false) }
    // "Do not ask again for this check" (CALM-10)
    var dontAsk by remember(d) { mutableStateOf(false) }
    val named = d is Dialog.Rename || d is Dialog.SaveAs || d is Dialog.SpeakerModel
    BackHandler { if (named && text != initial && !askDiscard) askDiscard = true else c.dialog(null) }     // Back closes the dialog, not the app
    val qr = remember((d as? Dialog.Qr)?.json) { (d as? Dialog.Qr)?.let { qrBitmap(it.json) } }
    // [safe]: the safe choice of a risk dialog, marked "Recommended" (STATE-29)
    data class B(val label: String, val primary: Boolean, val safe: Boolean = false, val go: () -> Unit)
    data class D(val title: String, val body: String, val input: Boolean, val buttons: List<B>, val ask: String? = null)
    val close = { c.dialog(null) }
    fun name(n: String?) = n?.takeIf { it.isNotBlank() } ?: "this preset"          // never "null" in text (TELL-49)
    val dd = if (askDiscard) D("Discard the name?", "", false, listOf(B("Keep editing", false) { askDiscard = false }, B("Discard", true, go = close)))
    else when (d) {
        is Dialog.Unsaved -> {
            val a = s.active; val t = s.presets.firstOrNull { it.id == d.targetId }
            // one row: secondary first, the primary last (COMP-03, COMP-08)
            D("Unsaved changes", "“${name(a?.name)}” has changes that are not saved. Loading “${name(t?.name)}” loses them.", false, listOf(
                B("Keep editing", false, safe = true, go = close), B("Discard", false) { c.load(d.targetId) },
                B(if (a?.readOnly == true) "Save as new" else "Save and load", true) { c.saveThenLoad(d.targetId) }))
        }
        is Dialog.SpeakerModel -> D("Speaker in the ${com.soundstage.dsp.state.SPEAKER_PLACES.firstOrNull { it.first == d.key }?.second?.lowercase() ?: "car"}", "", true,
            listOf(B("Cancel", false, go = close), B("Save", true) { if (text.isBlank()) tried = true else c.setSpeakerModel(d.key, text) }))
        is Dialog.Rename -> D("Rename preset", "", true, listOf(B("Cancel", false, go = close), B("Rename", true) { if (text.isBlank()) tried = true else c.rename(d.id, text) }))
        is Dialog.SaveAs -> D(if (d.bands != null) "Save the auto-tune result" else "Save as new preset", if (d.toB) "Saved as a new preset and put on B." else "Saved as a new preset and used.", true,
            listOf(B("Cancel", false, go = close), B("Save", true) { if (text.isBlank()) tried = true else c.saveAs(text, d.bands, d.toB, d.thenLoad) }))
        // at most 3 sentences, one instruction each (COPY-52)
        // the consequence first (COPY-60)
        Dialog.VolumeCheckWarning -> D("Start the volume check?", "The radio or Bluetooth source does not come back by itself. " +
            "A low tone plays at head-unit volumes 12, 20, 28 and 36, then the volume goes back to ${if (s.volume.huVol >= 0) s.volume.huVol else "where it was"}. Close the doors, with the engine off.", false,
            listOf(B("Cancel", false, safe = true, go = close), B("Start the check", true) { if (dontAsk) c.setSkipWarning(volume = true); c.startVolumeCheck() }), "Do not ask again for this check")
        Dialog.SystemCheckWarning -> D("Start the system check?", "The radio or Bluetooth source does not come back by itself. " + (if (s.auto.usbMic && s.auto.usbPresent) "Hold the USB microphone at the driver’s head. " else "Checks 4 and 8 need the USB microphone; the head-unit microphone is used. ") +
            // at most 20 words a sentence (COPY-01)
            "Noise and clicks play for about 3\u00A0minutes while 5 settings change, then go back.", false,
            listOf(B("Cancel", false, safe = true, go = close), B("Start the check", true) { if (dontAsk) c.setSkipWarning(volume = false); c.startAcousticCheck() }), "Do not ask again for this check")
        // an exact value for a band (COMP-27)
        is Dialog.Number -> D(when (d.param) { 'f' -> "Enter frequency"; 'g' -> "Enter gain"; else -> "Enter Q" },
            when (d.param) { 'f' -> "20\u00A0Hz to 20000\u00A0Hz"; 'g' -> "−12 to +12\u00A0dB"; else -> "0.7 to 100" }, true,
            listOf(B("Cancel", false, go = close), B("Set", true) { text.replace('−', '-').replace(',', '.').trim().toDoubleOrNull()?.let { v -> c.setValue(d.i, d.param, v) } ?: run { tried = true } }))
        // head units have no camera: a phone takes the photo, the other unit imports it (audit T17)
        is Dialog.Qr -> D(name(d.name), "Take a photo of this code with a phone. On the other head unit, use Presets, then Import QR image.", false,
            listOf(B("Close", false, go = close), B("Share as file", true) { host.sharePreset(d.name, d.json); c.dialog(null) }))
    }
    // the scrim is its own layer, out of the TalkBack order; the dialog sits above it (audit T16, N23)
    Box(Modifier.fillMaxSize().background(p.scrim).clearAndSetSemantics {}.clickable(interactionSource = null, indication = null) {})
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // focus stays inside the dialog (COMP-09, A11Y-21); TalkBack hears a dialog with its title (A11Y-22)
        Column(Modifier.width(520.dp).focusProperties { @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class) exit = { androidx.compose.ui.focus.FocusRequester.Cancel } }.focusGroup().semantics { paneTitle = dd.title; dialog() }.shadow(24.dp, RoundedCornerShape(Rad.r4)).clip(RoundedCornerShape(Rad.r4)).background(p.control)
            .border(1.dp, p.text1.copy(alpha = 0.12f), RoundedCornerShape(Rad.r4)).padding(S.panelInset)) {
            // focus moves into the dialog (second review T16)
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            androidx.compose.runtime.LaunchedEffect(d, askDiscard) { runCatching { focus.requestFocus() } }
            // the title 32 dp from the top (24 + 8) and 12 dp above what follows (SPACE-12)
            // the title shows the focus ring when it has focus (A11Y-03)
            Txt(dd.title, T.head, modifier = Modifier.padding(top = S.s2, bottom = S.s3).focusRequester(focus).focusRing().focusable().semantics { heading() })
            // the content scrolls when a large font size makes it taller than the screen (A11Y-13)
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(S.groupGap)) {
            if (dd.body.isNotEmpty()) Txt(dd.body, T.body, p.text1)         // body size, full contrast (TYPE-42)
            if (!askDiscard) qr?.let { bmp -> androidx.compose.foundation.Image(bmp, "QR code of the preset", Modifier.size(280.dp).align(Alignment.CenterHorizontally)) }
            val number = d is Dialog.Number
            val primary = dd.buttons.lastOrNull { it.primary }?.go
            if (dd.input) Column(verticalArrangement = Arrangement.spacedBy(S.s1)) {
                Txt(if (number) "Value" else "Name", T.cap, p.muted)
                // shorter text is always accepted (Backspace works even on a long name); longer only up to 40
                // no autocorrect on a name, a capital first letter, and Done presses the main button (COMP-49)
                BasicTextField(text, { if (it.length <= 40 || it.length < text.length) { text = it; tried = false } }, singleLine = true, textStyle = T.body.copy(color = p.text1), cursorBrush = SolidColor(p.accent),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = if (number) androidx.compose.ui.text.input.KeyboardCapitalization.None else androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                        autoCorrectEnabled = false, keyboardType = if (number) androidx.compose.ui.text.input.KeyboardType.Decimal else androidx.compose.ui.text.input.KeyboardType.Text,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { primary?.invoke() }),
                    // the visible label "Name" names the field; no description that hides the typed text (A11Y-30); radius 8
                    // inside the 28 dp dialog (SURF-21)
                    modifier = Modifier.fillMaxWidth().heightIn(min = S.h56).clip(RoundedCornerShape(8.dp)).background(p.bg).border(1.dp, p.edge, RoundedCornerShape(8.dp)).padding(horizontal = S.s4, vertical = S.s4))
            }
            if (dd.input && !number) when {
                tried && text.isBlank() -> Status(Mark.CAUTION, "Name: 1 to 40 characters")
                text.length >= 40 -> Txt("40 of 40 characters", T.cap, p.muted)
            }
            if (number && tried) Status(Mark.CAUTION, "Enter a number: ${dd.body}")
            dd.ask?.let { a -> SwitchRow(a, dontAsk, first = true) { dontAsk = it } }
            // one right-aligned row, the primary last, every button as wide as the widest; it wraps only when it must
            Footer { dd.buttons.forEach { b -> if (b.safe) Recommended { m -> Pill(b.label, primary = b.primary, modifier = m, onClick = b.go) } else Pill(b.label, primary = b.primary, onClick = b.go) } }
            }
        }
    }
}

/** "Link lost 12 s ago: reconnecting…", counting (CALM-14, (STATE-18, DATA-07). */
@Composable
private fun LinkLost(at: Long) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(at) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    val sec = ((now - at) / 1000).coerceAtLeast(0)
    Status(Mark.CAUTION, if (sec < 60) "Link lost $sec\u00A0s ago: reconnecting…" else "Link lost ${sec / 60}\u00A0min ago: reconnecting…", oneLine = true)
}

/** A long name is cut in the middle, so the end that tells names apart stays (LAYOUT-06). */
fun midCut(n: String, max: Int): String = if (n.length <= max) n else n.take(max / 2 - 1) + "…" + n.takeLast(max - max / 2)
