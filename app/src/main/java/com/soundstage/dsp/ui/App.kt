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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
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
    fun shareText(name: String, json: String) = sharePreset(name, json)
}

@Composable
fun AppRoot(c: Controller, s: UiState, host: Host) {
    NightDrive(s.night) {
        val p = LocalPal.current
        // read in the draw phase only: the cabin light redraws at the spectrum rate without recomposing the screens
        val amb = c.ambient.collectAsState()
        Box(Modifier.fillMaxSize().background(p.bg).drawBehind {
            // cabin ambient light that follows the music level (owner decision; DESIGN.md deviations TELL-01/26, audit T8)
            val k = 0.45f + 0.55f * amb.value
            drawRect(Brush.radialGradient(listOf(p.amb1.copy(alpha = p.amb1.alpha * k), Color.Transparent), Offset(0f, 0f), size.maxDimension * 0.6f))
            drawRect(Brush.radialGradient(listOf(p.amb2.copy(alpha = p.amb2.alpha * k), Color.Transparent), Offset(size.width, size.height), size.maxDimension * 0.55f))
        }) {
            if (s.start !is Start.Ready) StartView(c, s.start)
            else {
                // Back goes to Tune first, then leaves the app (audit N5); a dialog has its own Back
                BackHandler(enabled = s.screen != Screen.TUNE && s.dialog == null) { c.go(Screen.TUNE) }
                // the rail sits on the driver's side
                CompositionLocalProvider(LocalLayoutDirection provides if (s.driverRight) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    // while a dialog is open the screens behind it are out of the TalkBack order (audit T16)
                    Row(Modifier.fillMaxSize().then(if (s.dialog != null) Modifier.clearAndSetSemantics {} else Modifier)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Rail(c, s) }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Column(Modifier.weight(1f).padding(top = 12.dp, bottom = 12.dp, end = 16.dp, start = if (s.driverRight) 16.dp else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Header(c, s)
                                when (s.screen) {
                                    Screen.TUNE -> TuneScreen(c, s, host)
                                    Screen.SPEAKERS -> SpeakersScreen(c, s)
                                    Screen.AUTO -> AutoScreen(c, s, host)
                                    Screen.FX -> FxScreen(c, s, host)
                                    Screen.PRESETS -> PresetsScreen(c, s, host)
                                    Screen.SYSTEM -> SystemScreen(c, s)
                                }
                            }
                        }
                    }
                }
            }
            s.dialog?.let { DialogLayer(c, s, it, host) }
        }
    }
}

@Composable
private fun Rail(c: Controller, s: UiState) {
    val p = LocalPal.current
    Column(Modifier.width(96.dp * fsk()).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf(Screen.TUNE to Ic.tune, Screen.SPEAKERS to Ic.speaker, Screen.AUTO to Ic.mic, Screen.FX to Ic.fx, Screen.PRESETS to Ic.presets, Screen.SYSTEM to Ic.system).forEach { (sc, ic) ->
            Tile(sc.title, ic, s.screen == sc) { c.go(sc) }
        }
        Spacer(Modifier.weight(1f))
        // Automatic → Night → Day → Automatic; the tile says which. A hairline sets it apart from the screens (audit N14)
        Box(Modifier.width(56.dp).height(1.dp).background(p.sep))
        Tile(when (s.theme) { ThemeMode.AUTO -> "Automatic"; ThemeMode.NIGHT -> "Night"; ThemeMode.DAY -> "Day" }, if (s.night) Ic.moon else Ic.sun, false, "Theme: ${if (s.theme == ThemeMode.AUTO) "automatic" else s.theme.name.lowercase()}. Change theme") {
            c.setTheme(when (s.theme) { ThemeMode.AUTO -> ThemeMode.NIGHT; ThemeMode.NIGHT -> ThemeMode.DAY; ThemeMode.DAY -> ThemeMode.AUTO }) }
    }
}

@Composable
private fun Tile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, current: Boolean, description: String? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(Modifier.width(88.dp * fsk()).height(76.dp).semantics(mergeDescendants = true) { selected = current; description?.let { contentDescription = it } }.tap(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(Rad.r2)).background(if (current) p.accentFill else Color.Transparent), contentAlignment = Alignment.Center) {
            Icon(icon, if (current) p.onAccent else p.text2)
        }
        Spacer(Modifier.height(4.dp))
        Txt(label, T.cap, if (current) p.text1 else p.text2, W.medium, maxLines = 1)
    }
}

@Composable
private fun Header(c: Controller, s: UiState) {
    val p = LocalPal.current
    val active = s.active
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt(s.screen.title, T.cap, Color.Transparent, modifier = Modifier.width(1.dp).semantics { heading() })   // for screen readers only
        // narrower when Linked/Front/Rear is shown, so the header slot keeps room at font size 1.25 (second review T2-4)
        Row(Modifier.widthIn(max = (if (s.screen == Screen.TUNE && s.amp != "hk") 340.dp else 420.dp) * fsk()).height(48.dp).clip(RoundedCornerShape(Rad.r3)).background(p.s2)
            .semantics(mergeDescendants = true) { contentDescription = "Preset: ${active?.name}" + listOfNotNull(if (s.dirty) "changed" else null,
                when (s.ab) { Ab.BYPASS -> "bypassed"; Ab.B -> "on B"; else -> null }).joinToString("") { ", $it" } + if (s.screen != Screen.PRESETS) ". Open Presets" else "" }
            .then(if (s.screen != Screen.PRESETS) Modifier.tap { c.go(Screen.PRESETS) } else Modifier)
            .padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(active?.name ?: "", T.body, weight = W.medium, maxLines = 1, modifier = Modifier.weight(1f, false))
            // the state words stand apart from the name, which can hold commas (audit N19)
            val state = listOfNotNull(if (s.dirty) "changed" else null, when (s.ab) { Ab.BYPASS -> "bypassed"; Ab.B -> "on B"; else -> null }).joinToString(", ")
            if (state.isNotEmpty()) { Spacer(Modifier.width(12.dp)); Txt(state, T.body, p.text3, maxLines = 1) }
            // the chooser opens the Presets screen: an arrow to a place, not a drop-down mark (audit N15)
            // on Presets the chooser goes nowhere: no arrow, no tap (second review N15)
            if (s.screen != Screen.PRESETS) { Spacer(Modifier.width(12.dp)); Icon(Ic.chevron, p.text3) }
        }
        // header slot: Undo toast, or the lost-link caution (inline at its cause)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            // short texts so they fit next to Linked/Front/Rear at font size 1.25; a caution stays next to an Undo instead of
            // under it (second review T2-4, T14)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    // the retry is the Save button itself (it is on again): no second button in the slot
                    s.saveError != null -> Status(Mark.CAUTION, "Not saved", oneLine = true)
                    s.linkLost -> Status(Mark.CAUTION, "Reconnecting", oneLine = true)
                    s.bHint && s.presetB == null && s.screen != Screen.PRESETS && s.toast == null -> Status(Mark.NONE, "B is empty: see Presets")
                }
                if (s.toast != null) Row(Modifier.height(44.dp).shadow(6.dp, RoundedCornerShape(Rad.r3)).clip(RoundedCornerShape(Rad.r3)).background(p.s3)
                    .padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Txt(s.toast.text, T.cap, weight = W.medium, maxLines = 1)
                    s.toast.undo?.let { u -> Box(Modifier.height(48.dp).semantics { contentDescription = "Undo" }.tap(onClick = u).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        Txt("Undo", T.cap.copy(textDecoration = TextDecoration.Underline), p.text1, W.strong) } }
                }
            }
        }
        if (s.screen == Screen.TUNE && s.amp != "hk") Seg(listOf("Linked", "Front", "Rear"), if (s.linked) 0 else if (s.rear) 2 else 1, { c.setEqBank(it == 0, it == 2) }, name = "EQ mode")
        Seg(listOf("A", "B", "Bypass"), s.ab.ordinal, { c.setAb(Ab.entries[it]) }, name = "Compare A, B or bypass")
        val saved = active != null && !active.readOnly && !s.dirty && s.saveError == null
        // Save stores the EQ, so it is the primary button only on Tune (the other screens apply their settings at once)
        val primaryHere = !saved && s.screen == Screen.TUNE
        Pill(if (saved) "Saved" else "Save", primary = primaryHere, enabled = !saved, modifier = Modifier.widthIn(min = 96.dp)) { if (s.saveError != null && !s.dirty) c.retrySave() else c.save() }
    }
}

@Composable
private fun StartView(c: Controller, st: Start) {
    data class V(val title: String, val lead: String, val rows: List<Pair<String, Pair<Mark, String>>>, val buttons: List<Triple<String, Boolean, () -> Unit>>)
    val ok = Mark.OK; val none = Mark.NONE
    val svc = "Head-unit service" to (ok to "Connected"); val chip6 = "Sound chip" to (ok to "C32107")
    val v = when (st) {
        // no button while reading (audit N21); one name for the chip's EQ: "head-unit EQ" (audit N12)
        is Start.Reading -> V("Reading the sound chip", "The app reads the head-unit EQ before it changes anything. This takes about 2 seconds.",
            listOf(svc, chip6, "Head-unit EQ" to (Mark.WAIT to "Reading: ${st.bands} of ${st.of} bands")), emptyList())
        Start.Read -> V("The app read the head-unit EQ", "The app changed nothing. Tune shows the head-unit EQ as it is now.",
            listOf(svc, chip6, "Head-unit EQ" to (ok to "16 bands")), listOf(Triple("Show the head-unit EQ", true) { c.showCurrentEq() }))
        Start.NoService -> V("The head-unit service is missing", "The app cannot read or change the sound chip, because this head unit has no FYT service. Nothing was changed. Make sure the head unit has its stock FYT software, then try again.",
            listOf("Head-unit service" to (Mark.DANGER to "Not found"), "Sound chip" to (none to "Not checked"), "Head-unit EQ" to (none to "Not checked")), listOf(Triple("Try again", true) { c.retry() }))
        // words first, and no action that cannot help (audit N13)
        is Start.OtherChip -> V("This head unit has a different sound chip", "The app works with the C32107 sound chip only, so it does not write to this one. The head-unit EQ stays as it is. You can close the app.",
            listOf(svc, "Sound chip" to (Mark.CAUTION to "Not the C32107 (reports ${st.id})"), "Head-unit EQ" to (none to "Not read")), emptyList())
        Start.NoReply -> V("The sound chip did not reply", "The head-unit service is connected, but it did not send the head-unit EQ in 5 seconds. Nothing was changed. This is usual in the first seconds after the car starts: try again in a moment.",
            listOf(svc, "Head-unit EQ" to (Mark.CAUTION to "No reply in 5 seconds")), listOf(Triple("Try again", true) { c.retry() }))
        is Start.Updated -> V("The head-unit software changed", "After the update, the head unit uses its own EQ, not your preset. Apply your preset again, or keep the head-unit EQ.",
            // the update is an event, not a good result: no OK mark (audit N20)
            listOf("Head-unit software" to (none to "Changed: ${st.from} to ${st.to}"), svc, chip6,
                "Direct chip access" to (if (st.chipWritable) ok to "Writable" else Mark.CAUTION to "Not writable: exact filters off, 1 dB steps"),
                "Your preset" to (Mark.CAUTION to "Not in the head unit")),
            listOf(Triple("Keep the head-unit EQ", false) { c.keepHeadUnitSettings() }, Triple("Apply “${st.tuneName}”", true) { c.applyTuneAfterUpdate() }))
        Start.Ready -> return
    }
    Box(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.width(760.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt(v.title, T.title, modifier = Modifier.semantics { heading() })
            Txt(v.lead, T.body, LocalPal.current.text2)
            // the label keeps its width; a long value wraps in its own column (second review N2-1)
            Column { v.rows.forEachIndexed { i, (k, m) -> ListRow(i == 0) { Txt(k, T.body, weight = W.medium, modifier = Modifier.width(240.dp * fsk()))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Status(m.first, m.second) } } } }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                v.buttons.forEach { (label, pri, go) -> Pill(label, primary = pri, enabled = st !is Start.Reading, onClick = go) }
            }
        }
    }
}

@Composable
private fun DialogLayer(c: Controller, s: UiState, d: Dialog, host: Host) {
    val p = LocalPal.current
    var text by remember(d) { mutableStateOf(when (d) { is Dialog.Rename -> d.value; is Dialog.SaveAs -> d.value; else -> "" }.take(40)) }
    BackHandler { c.dialog(null) }                                     // Back closes the dialog, not the app
    val qr = remember((d as? Dialog.Qr)?.json) { (d as? Dialog.Qr)?.let { qrBitmap(it.json) } }
    data class D(val title: String, val body: String, val input: Boolean, val buttons: List<Triple<String, Boolean, () -> Unit>>)
    val close = { c.dialog(null) }
    val dd = when (d) {
        is Dialog.Unsaved -> {
            val a = s.active; val t = s.presets.firstOrNull { it.id == d.targetId }
            D("Unsaved changes", "“${a?.name}” has changes that are not saved. Loading “${t?.name}” loses them.", false, listOf(
                Triple("Keep editing", false, close), Triple("Discard changes and load", false) { c.load(d.targetId) },
                if (a?.readOnly == true) Triple("Save as new, then load", true) { c.saveThenLoad(d.targetId) } else Triple("Save, then load", true) { c.saveThenLoad(d.targetId) }))
        }
        is Dialog.Rename -> D("Rename preset", "", true, listOf(Triple("Cancel", false, close), Triple("Rename", true) { c.rename(d.id, text) }))
        is Dialog.SaveAs -> D(if (d.bands != null) "Save the auto-tune result" else "Save as new preset", if (d.toB) "The app saves the result as a new preset and puts it on B." else "The app saves it as a new preset and uses it.", true,
            listOf(Triple("Cancel", false, close), Triple("Save", true) { c.saveAs(text, d.bands, d.toB, d.thenLoad) }))
        Dialog.VolumeCheckWarning -> D("Start the volume check?", "The app plays a low tone at head-unit volumes 12, 20, 28 and 36, then sets your volume back. Stop the engine and close the doors. The radio or Bluetooth source does not come back by itself.", false,
            listOf(Triple("Cancel", false, close), Triple("Start the check", true) { c.startVolumeCheck() }))
        Dialog.SystemCheckWarning -> D("Start the system check?", (if (s.auto.usbMic && s.auto.usbPresent) "Hold the USB microphone at the driver’s head. " else "The app uses the head-unit microphone. Checks 4 and 8 need the USB microphone. ") +
            "The app plays noise and clicks for about 3 minutes and changes the ${if (s.amp == "hk") "HK fade" else "fader"}, sub output, HK balance, delay and one EQ band, then sets them back. The radio or Bluetooth source does not come back by itself.", false,
            listOf(Triple("Cancel", false, close), Triple("Start the check", true) { c.startAcousticCheck() }))
        // head units have no camera: a phone takes the photo, the other unit imports it (audit T17)
        is Dialog.Qr -> D(d.name, "Take a photo of this code with a phone. On the other head unit, open Presets and import the picture with Import QR image.", false,
            listOf(Triple("Close", false, close), Triple("Share as file", true) { host.sharePreset(d.name, d.json); c.dialog(null) }))
    }
    // the scrim is its own layer, out of the TalkBack order; the dialog sits above it (audit T16, N23)
    Box(Modifier.fillMaxSize().background(p.scrim).clearAndSetSemantics {}.clickable(interactionSource = null, indication = null) {})
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.width(520.dp).semantics { paneTitle = dd.title }.shadow(24.dp, RoundedCornerShape(Rad.r4)).clip(RoundedCornerShape(Rad.r4)).background(p.s2).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // focus moves into the dialog (second review T16)
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            androidx.compose.runtime.LaunchedEffect(d) { runCatching { focus.requestFocus() } }
            Txt(dd.title, T.head, modifier = Modifier.focusRequester(focus).focusable().semantics { heading() })
            if (dd.body.isNotEmpty()) Note(dd.body)
            qr?.let { bmp -> androidx.compose.foundation.Image(bmp, "QR code of the preset", Modifier.size(280.dp).align(Alignment.CenterHorizontally)) }
            if (dd.input) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Txt("Name", T.cap, p.text3)
                // shorter text is always accepted (Backspace works even on a long name); longer only up to 40
                BasicTextField(text, { if (it.length <= 40 || it.length < text.length) text = it }, singleLine = true, textStyle = T.body.copy(color = p.text1), cursorBrush = SolidColor(p.accent),
                    modifier = Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(Rad.r1)).background(p.bg).semantics { contentDescription = "Name" }.padding(horizontal = 16.dp, vertical = 16.dp))
            }
            // three buttons do not fit in one row: they stack, the main one last (nearest the thumb)
            val emptyName = dd.input && text.isBlank()
            if (dd.buttons.size > 2) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                dd.buttons.forEach { (label, pri, go) -> Pill(label, primary = pri, enabled = !(pri && emptyName), modifier = Modifier.fillMaxWidth(), onClick = go) }
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                dd.buttons.forEach { (label, pri, go) -> Pill(label, primary = pri, enabled = !(pri && emptyName), onClick = go) }
            }
        }
    }
}
