package com.soundstage.dsp.ui

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.focus.onFocusChanged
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
    /** Closes the app (the start view for another sound chip). */
    fun closeApp() {}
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
    val presetList = androidx.compose.foundation.lazy.LazyListState()
    /** Tune at a very large font size, where the screen scrolls (A11Y-13). */
    val tuneScroll = androidx.compose.foundation.ScrollState(0)
    /** The Speakers drawing column at a very large font size. */
    val speakerDrawScroll = androidx.compose.foundation.ScrollState(0)
    /** The Car setup panes that scroll: the right pane of System check. */
    val systemSide = androidx.compose.foundation.ScrollState(0)
    /** The Auto-tune Review panes. */
    val reviewScroll = androidx.compose.foundation.ScrollState(0)
    val reviewPlotScroll = androidx.compose.foundation.ScrollState(0) }
val LocalMemory = androidx.compose.runtime.staticCompositionLocalOf { UiMemory() }

@Composable
fun AppRoot(c: Controller, s: UiState, host: Host) {
    // Contrast "More" (or Android's high contrast) and Text spacing "Wider" are variants of the same tokens (COL-19, A11Y-35)
    NightDrive(s.night, more = s.contrastHigh, wide = s.textWide) {
        val p = LocalPal.current
        // read in the draw phase only: the cabin light redraws at the spectrum rate without recomposing the screens
        val amb = c.ambient.collectAsState()
        val memory = remember { UiMemory() }
        val tip = remember { mutableStateOf<String?>(null) }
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
            val k = 0.45f + 0.55f * (if (s.cabinStill) 0.6f else amb.value)
            // each gradient has a mid stop mixed in OKLab (COL-10)
            drawRect(Brush.radialGradient(oklabStops(p.amb1.copy(alpha = p.amb1.alpha * k), p.amb1.copy(alpha = 0f)), Offset(0f, 0f), size.maxDimension * 0.6f))
            drawRect(Brush.radialGradient(oklabStops(p.amb2.copy(alpha = p.amb2.alpha * k), p.amb2.copy(alpha = 0f)), Offset(size.width, size.height), size.maxDimension * 0.55f))
        }.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)) { CompositionLocalProvider(LocalMemory provides memory, LocalTip provides tip) {
            if (s.start !is Start.Ready) StartView(c, s.start) { host.closeApp() }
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
                            // the one window inset of every screen: 24 dp at the sides, 16 dp above and below (SPACE-06); the
                            // header to the work area 16 dp, twice the 8 dp inside the header (SPACE-03)
                            Column(Modifier.weight(1f).padding(top = S.window.top, bottom = S.window.bottom, end = S.window.side, start = if (s.driverRight) S.window.side else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(S.group)) {
                                Header(c, s)
                                if (s.moving && s.screen != Screen.TUNE) Status(Mark.CAUTION, "Stop the car to change settings.", instruction = true)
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
            // a dialog fades in over 200 ms and out over 150 ms (75 %) on the curve tokens; at once with reduced motion
            // (MOT-02, MOT-04, MOT-33, MOT-46); the last dialog stays drawn while it fades out
            var shown by remember { mutableStateOf<Dialog?>(null) }
            if (s.dialog != null && s.dialog != shown) shown = s.dialog
            androidx.compose.animation.AnimatedVisibility(s.dialog != null,
                enter = if (s.reducedMotion) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(Motion.dialog, easing = Motion.easeOut)),
                exit = if (s.reducedMotion) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(Motion.dialogOut, easing = Motion.easeInOut))) {
                shown?.let { DialogLayer(c, s, it, host) }
            }
        } }
    }
}

/** The spoken name of a rail tile says what is inside (COPY-36, NAV-08, NAV-13). */
fun railDescription(sc: Screen, full: Boolean = true): String? = when (sc) {
    Screen.FX -> "${sc.title}: loudness, road noise, volume chain" + if (full) ", media effects" else ""
    Screen.SYSTEM -> "${sc.title}: this car, head unit, system check, display"
    else -> null }

/** The Car setup tab that holds the theme (NAV-07): This car, Head unit, System check, Display. */
const val DISPLAY_TAB = 3

@Composable
private fun Rail(c: Controller, s: UiState) {
    val p = LocalPal.current
    val screens = listOf(Screen.TUNE to Ic.Rail.tune, Screen.SPEAKERS to Ic.Rail.speaker, Screen.AUTO to Ic.Rail.mic, Screen.FX to Ic.Rail.fx, Screen.PRESETS to Ic.Rail.presets, Screen.SYSTEM to Ic.Rail.system)
    val theme = when (s.theme) { ThemeMode.AUTO -> if (s.night) "Night" else "Day"; ThemeMode.NIGHT -> "Night"; ThemeMode.DAY -> "Day" }
    // the rail is as wide as its longest label at the current font size, plus 12 dp at each side (LAYOUT-07); a longer word
    // wraps to a second line rather than widening the rail past 160 dp
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = T.capMedium
    val longest = remember(style, screens.map { it.first.title }, theme) { (screens.map { it.first.title } + theme).maxOf { measurer.measure(it, style).size.width } }
    val railW = (with(androidx.compose.ui.platform.LocalDensity.current) { longest.toDp() } + S.inset * 2).coerceIn(72.dp, 160.dp)
    // the rail scrolls when a large font size makes it taller than the screen (A11Y-13)
    val compact = large()
    Column(Modifier.width(railW).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = if (compact) S.tight else S.inset), horizontalAlignment = Alignment.CenterHorizontally) {
        screens.forEach { (sc, ic) -> Tile(sc.title, ic, s.screen == sc, railDescription(sc, s.full)) { c.go(sc) } }
        Spacer(Modifier.height(if (compact) S.tight else S.inset))
        // a hairline sets the theme apart from the screens (audit N14)
        Box(Modifier.width(56.dp).height(1.dp).background(p.sep))
        // one theme control (NAV-07): the tile shows the current theme and opens Car setup, Display, where Automatic, Night and
        // Day are chosen (PLAT-31)
        Tile(theme, if (s.night) Ic.Rail.moon else Ic.Rail.sun, false,
            "Theme: ${theme.lowercase()}${if (s.theme == ThemeMode.AUTO) ", automatic" else ""}. Open ${Screen.SYSTEM.title}, Display") {
            c.setTab(Screen.SYSTEM, DISPLAY_TAB); c.go(Screen.SYSTEM) }
    }
}

@Composable
private fun Tile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, current: Boolean, description: String? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    // at a very large font size the tile is compact (a 32 dp icon tile, no inner padding), so all 7 tiles fit the 640 dp
    // height and the theme tile is never cut (review 2026-12-12); the tile stays at least 64 dp tall (A11Y-02)
    val compact = large()
    // the label names the screen; a spoken name with what is inside replaces it only where one is given
    Column(Modifier.fillMaxWidth().heightIn(min = S.h64).padding(vertical = if (compact) 1.dp else S.tight).focusRing(Rad.r2).clip(RoundedCornerShape(Rad.r2))
        .semantics(mergeDescendants = true) { selected = current; contentDescription = description ?: label }.tap(ground = Ground.PAGE, onClick = onClick)
        .padding(horizontal = if (compact) S.tight else S.inset, vertical = if (compact) 0.dp else S.tight),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(if (compact) 32.dp else 44.dp).clip(RoundedCornerShape(if (compact) Rad.r1 else Rad.r2)).background(if (current) p.accentFill else Color.Transparent), contentAlignment = Alignment.Center) {
            // 20 dp with a 1.75 dp stroke beside the 15 sp label (ICON-03)
            Icon(icon, if (current) p.onAccent else p.text2, RAIL_ICON)
        }
        if (!compact) Spacer(Modifier.height(S.tight))
        Txt(label, T.capMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = if (compact) T.capMedium.fontSize * 1.15f else T.capMedium.lineHeight),
            if (current) p.text1 else p.text2, maxLines = 2)
    }
}

@Composable
private fun Header(c: Controller, s: UiState) {
    val p = LocalPal.current
    val active = s.active
    // at a very large font size the slot (a status or the Undo toast) takes its own line under the header, and the chooser
    // takes the room the other controls leave, so nothing in the header is cut (A11Y-13)
    // also in Full view on Tune with Linked/Front/Rear: the header row has no room left for the slot (Undo toast)
    // in both views: the view switch then moves nothing (10.26), and Basic with Linked/Front/Rear fits at font size 1.25
    // and from font size 1.25 (the owner's setting) on every screen: the header row has no room left for an Undo toast there
    // (10.26: "Undo" wrapped on Speakers)
    val big = fsk() >= 1.2f || (s.screen == Screen.TUNE && s.amp != "hk")
    Column(verticalArrangement = Arrangement.spacedBy(S.related)) {
    Row(Modifier.fillMaxWidth().heightIn(min = S.h48), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
        Txt(s.screen.title, T.cap, Color.Transparent, maxLines = 1, modifier = Modifier.width(1.dp).semantics { heading() })   // for screen readers only
        // narrower when Linked/Front/Rear is shown, so the header slot keeps room at font size 1.25 (second review T2-4)
        val chooser = @Composable { m: Modifier -> PresetChooser(c, s, m) }
        if (big) Box(Modifier.weight(1f)) { chooser(Modifier) }
        // one step back to the saved curve, next to the word "changed" it acts on (owner 2026-12-13: no Undo presses one by one);
        // it shows only with changes and takes room from the slot, so nothing else moves
        // where the chooser takes the room left (big), Revert keeps its room unseen when there is nothing to revert, so the
        // chooser keeps one width (10.26)
        val revertHere = @Composable { if (s.dirty) Pill("Revert", enabled = !s.linkLost, whileDriving = true, modifier = Modifier.semantics { contentDescription = "Revert to saved" }) { c.revert() }
            else if (big) Unseen { Pill("Revert", enabled = false) {} } }
        if (big) revertHere()
        else {
            // one fixed width, so the controls beside it never move when it shows "changed" (NAV-43, owner 2026-12-13)
            chooser(Modifier.width(340.dp * fsk()))
            revertHere()
            // header slot: Undo toast, or the lost-link caution (inline at its cause); left-aligned, next to the chooser it
            // belongs to (LAYOUT-16)
            HeaderSlot(c, s, Modifier.weight(1f))
        }
        if (s.screen == Screen.TUNE && s.amp != "hk") Seg(listOf("Linked", "Front", "Rear"), if (s.linked) 0 else if (s.rear) 2 else 1, { c.setEqBank(it == 0, it == 2) }, name = "EQ mode")
        // A/B/Bypass stays in its place on every screen, so Save never moves (NAV-43). On Tune while driving it is off, and
        // the driving panel below holds the larger A/B/Bypass; the spoken name gives the reason
        // the driving panel below holds the larger A/B/Bypass: here it keeps its room, unseen and out of the TalkBack order, so
        // Save does not move and A/B shows once (review 2026-12-12)
        val abHeld = s.moving && s.screen == Screen.TUNE
        // Basic shows how many controls it hides on this screen; Full shows A, B and Bypass in that place (NAV-11)
        // the count keeps the room of A, B and Bypass, so the view switch moves nothing in the header (10.26)
        if (!s.full) Box(contentAlignment = Alignment.CenterEnd) {
            Unseen { Seg(listOf("A", "B", "Bypass"), 0, {}, disabled = setOf(0, 1, 2), name = "") }
            val n = s.hiddenCount(); Txt("$n ${if (n == 1) "control" else "controls"} hidden", T.cap, p.text2, maxLines = 1) }
        else Box(if (abHeld) Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {} else Modifier) {
            Seg(listOf("A", "B", "Bypass"), s.ab.ordinal, { c.setAb(Ab.entries[it]) }, name = "Compare A, B or bypass", whileDriving = !abHeld) }
        // the view switch stays in one place in both views, before Save (NAV-43); it changes no setting of the car
        Seg(listOf("Basic", "Full"), if (s.full) 1 else 0, { c.setFull(it == 1) }, name = "Controls", whileDriving = true, compact = true)
        val saved = active != null && !active.readOnly && !s.dirty && s.saveError == null
        // a read-only preset with no changes has nothing to save: Save is off and secondary (review 2026-12-13)
        val idleStock = active != null && active.readOnly && !s.dirty && s.saveError == null
        // Save stores the EQ, so it is the primary button only on Tune (the other screens apply their settings at once);
        // "Saving" until the write ends, then "Saved" (STATE-02)
        val primaryHere = !saved && !idleStock && !s.saving && s.screen == Screen.TUNE
        // Save writes the file, not the chip: it stays on when the link is lost or the car moves
        CompositionLocalProvider(LocalHold provides null) {
            // the label names its object, so on Speakers or Loudness it cannot read as their settings (owner 2026-12-13; COPY-04)
            Pill(when { s.saving -> "Saving"; saved -> "Preset saved"; else -> "Save preset" }, primary = primaryHere, enabled = !saved && !idleStock && !s.saving, alts = listOf("Saving", "Save preset", "Preset saved")) { if (s.saveError != null && !s.dirty) c.retrySave() else c.save() } }
    }
    // the own line is reserved all the time, so a toast or a caution never pushes the graph down (review 2026-12-13)
    if (big) HeaderSlot(c, s, Modifier.fillMaxWidth().heightIn(min = S.h48), ownLine = true)
    }
}

/**
 * The preset chooser: a dropdown of the presets in place (owner 2026-12-12), with a check on the one in use and "Manage
 * presets" at the end, which opens Presets. A pick loads through [Controller.requestLoad], so the unsaved-changes dialog
 * stays. The name is cut in the layout with an ellipsis, never in the string (LAYOUT-06). With the link lost the presets
 * cannot load: the items are off and the menu says why.
 */
@Composable
private fun PresetChooser(c: Controller, s: UiState, m: Modifier) {
    val p = LocalPal.current
    val active = s.active
    val name = active?.name ?: ""
    var open by remember { mutableStateOf(false) }
    val stateWords = listOfNotNull(if (s.dirty) "changed" else null, when (s.ab) { Ab.BYPASS -> "bypassed"; Ab.B -> "on B"; else -> null })
    // only "changed" shows: A, B and Bypass show in their own switch (owner 2026-12-13); a screen reader hears all of it
    Box(m) {
        Row(Modifier.heightIn(min = S.h48).focusRing(Rad.r3).clip(RoundedCornerShape(Rad.r3)).background(if (open) p.raised else p.control)
            .semantics(mergeDescendants = true) { contentDescription = "Preset: ${name.ifBlank { "this preset" }}" + stateWords.joinToString("") { ", $it" } + ". Choose a preset"
                stateDescription = if (open) "Expanded" else "Collapsed" }
            .tap(ground = Ground.CONTROL) { open = !open }
            .padding(start = S.group, end = S.inset), verticalAlignment = Alignment.CenterVertically) {
            Txt(name, T.labelMedium, maxLines = 1, modifier = Modifier.weight(1f))
            // the state words stand apart from the name, which can hold commas (audit N19)
            if (s.dirty) { Spacer(Modifier.width(S.inset)); Txt("changed", T.label, p.muted, maxLines = 1) }
            Spacer(Modifier.width(S.inset)); Icon(Ic.chevronDown, p.muted)
        }
        if (open) PresetMenu(c, s) { open = false }
    }
}

/** The preset menu: a floating plate with its ring and shadow (SURF-23); Back, Escape or a tap outside closes it. */
@Composable
private fun PresetMenu(c: Controller, s: UiState, close: () -> Unit) {
    val p = LocalPal.current
    val dy = with(androidx.compose.ui.platform.LocalDensity.current) { (S.h48 + S.tight).roundToPx() }
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.ui.window.Popup(offset = androidx.compose.ui.unit.IntOffset(0, dy), onDismissRequest = close,
        properties = androidx.compose.ui.window.PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = true)) {
        Column(Modifier.widthIn(min = 360.dp * fsk(), max = 560.dp * fsk()).heightIn(max = 480.dp).shadow(6.dp, RoundedCornerShape(Rad.r2), clip = false)
            .background(p.raised, RoundedCornerShape(Rad.r2)).border(1.dp, p.ring, RoundedCornerShape(Rad.r2))
            .onPreviewKeyEvent { e -> if (e.key == androidx.compose.ui.input.key.Key.Escape) { close(); true } else false }
            .verticalScroll(rememberScrollState()).padding(S.tight).semantics { contentDescription = "Presets" }.selectableGroup()) {
            if (s.linkLost) Box(Modifier.padding(horizontal = S.inset, vertical = S.tight)) { Status(Mark.CAUTION, PRESET_LINK_LOST, oneLine = true) }
            s.presets.forEachIndexed { i, pr ->
                val on = pr.id == s.activeId
                Row(Modifier.fillMaxWidth().heightIn(min = S.h48).then(if (i == 0) Modifier.focusRequester(first) else Modifier).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1))
                    .semantics(mergeDescendants = true) { selected = on; role = Role.RadioButton; if (s.linkLost) disabled() }
                    .tap(!s.linkLost, Role.RadioButton, ground = Ground.RAISED) { close(); c.requestLoad(pr.id) }
                    .padding(horizontal = S.inset), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { if (on) Icon(Ic.check, p.accent, 20.dp) }
                    Txt(pr.name.ifBlank { "this preset" }, if (on) T.labelMedium else T.label, if (s.linkLost) p.muted else p.text1, maxLines = 1, modifier = Modifier.weight(1f, false))
                    if (on) Txt(if (s.dirty) "In use, changed" else "In use", T.cap, p.text2, maxLines = 1)
                }
            }
            Box(Modifier.padding(horizontal = S.inset, vertical = S.tight).fillMaxWidth().height(1.dp).background(p.sep))
            val canRevert = s.dirty && !s.linkLost
            Row(Modifier.fillMaxWidth().heightIn(min = S.h48).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1)).semantics(mergeDescendants = true) { if (!canRevert) disabled() }
                .tap(canRevert, ground = Ground.RAISED) { close(); c.revert() }.padding(horizontal = S.inset), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                Spacer(Modifier.size(24.dp)); Txt("Revert to saved", T.label, if (canRevert) p.text1 else p.muted, maxLines = 1)
            }
            Row(Modifier.fillMaxWidth().heightIn(min = S.h48).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1)).semantics(mergeDescendants = true) {}
                .tap(ground = Ground.RAISED) { close(); c.go(Screen.PRESETS) }.padding(horizontal = S.inset), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                Spacer(Modifier.size(24.dp)); Txt("Manage presets", T.label, maxLines = 1)
            }
        }
        androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }
}

const val PRESET_LINK_LOST = "Link lost: a preset cannot load now."

/** The header slot: the Undo toast, a caution about the link or the save, or the B hint. Nothing when there is none. */
@Composable
private fun HeaderSlot(c: Controller, s: UiState, modifier: Modifier, ownLine: Boolean = false) {
    val p = LocalPal.current
    val bHint = s.bHint && s.presetB == null && s.screen != Screen.PRESETS && s.toast == null
    if (ownLine && s.saveError == null && !s.linkLost && !bHint && s.toast == null) { Box(modifier); return }
    // a polite live region: TalkBack says "Not saved", "Link lost" and the Undo toast when they come (A11Y-19)
    // on its own line, the Save error sits under Save, its cause and its retry (STATE-12)
    Box(modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, contentAlignment = if (ownLine && s.saveError != null && s.toast == null) Alignment.CenterEnd else Alignment.CenterStart) {
        // short texts so they fit next to Linked/Front/Rear at font size 1.25; a caution stays next to an Undo instead of
        // under it (second review T2-4, T14)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
            when {
                // the retry is the Save button itself (it is on again): no second button in the slot
                s.saveError != null -> Status(Mark.CAUTION, "Not saved: tap Save to try again.")
                s.linkLost -> LinkLost(s.linkLostAt)
                // the place named in the text has a button to it (COPY-30)
                bHint -> { Status(Mark.NONE, "B is empty."); Pill("Open Presets", whileDriving = true) { c.go(Screen.PRESETS) } }
            }
            // a floating layer: its shadow and the 1 px ring (SURF-23)
            if (s.toast != null) Row(Modifier.heightIn(min = S.h48).shadow(6.dp, RoundedCornerShape(Rad.r3), clip = false).background(p.raised, RoundedCornerShape(Rad.r3)).border(1.dp, p.ring, RoundedCornerShape(Rad.r3))
                .padding(start = S.group, end = S.tight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                // the text gives way first (cut with an ellipsis), so Undo and Close always show in a narrow slot (10.26)
                Txt(s.toast.text, T.capMedium, maxLines = 1, modifier = Modifier.weight(1f, false))
                s.toast.undo?.let { u -> Box(Modifier.heightIn(min = S.h48).focusRing().clip(RoundedCornerShape(Rad.r1)).semantics { contentDescription = "Undo" }.tap(ground = Ground.RAISED, onClick = u).padding(horizontal = S.inset), contentAlignment = Alignment.Center) {
                    Txt("Undo", T.capStrong.copy(textDecoration = TextDecoration.Underline), p.text1) } }
                // no timer: the toast stays until Close, the next Undo, a load or a bank change (A11Y-26)
                Box(Modifier.heightIn(min = S.h48).focusRing().clip(RoundedCornerShape(Rad.r1)).semantics { contentDescription = "Close" }.tap(ground = Ground.RAISED) { c.dismissToast() }.padding(horizontal = S.inset), contentAlignment = Alignment.Center) {
                    Txt("Close", T.capMedium, p.text2) }
            }
        }
    }
}

@Composable
private fun StartView(c: Controller, st: Start, closeApp: () -> Unit) {
    data class V(val title: String, val lead: String, val rows: List<Pair<String, Pair<Mark, String>>>, val buttons: List<Triple<String, Boolean, () -> Unit>>,
                 /** The button marked "Recommended": the safe choice (STATE-29). */
                 val safe: Int = -1)
    val ok = Mark.OK; val none = Mark.NONE
    val svc = "Head-unit service" to (ok to "Connected"); val chip6 = "Sound chip" to (ok to "C32107")
    val v = when (st) {
        // the rows say what is known now, not what will be (DATA-12); titles and leads start with the meaning (COPY-47)
        is Start.Reading -> V("Reading the sound chip", "Nothing changes before the head-unit equalizer is read. This takes about 2\u00A0seconds.",
            listOf("Head-unit service" to (if (st.service) ok to "Connected" else Mark.WAIT to "Connecting"),
                "Sound chip" to (if (st.chip) ok to "C32107" else if (st.service) Mark.WAIT to "Reading" else none to "Not read yet"),
                "Head-unit equalizer" to (if (st.chip) Mark.WAIT to "Reading: ${st.bands} of ${st.of} bands" else none to "Not read yet")), emptyList())
        // no button while reading (audit N21); one name for the chip's EQ: "head-unit equalizer" (audit N12); the real count (DATA-15)
        is Start.Read -> V("Head-unit equalizer read", "Nothing was changed. Tune shows the head-unit equalizer as it is now.",
            listOf(svc, chip6, "Head-unit equalizer" to (ok to "${st.bands} bands")), listOf(Triple("Show the head-unit equalizer", true) { c.showCurrentEq() }))
        // titles start with the subject, not "The" (COPY-51)
        Start.NoService -> V("Head-unit service missing", "Without the FYT service, the sound chip cannot be read or changed. Nothing was changed. Check that the head unit has its stock FYT software. Then try again.",
            listOf("Head-unit service" to (Mark.DANGER to "Not found"), "Sound chip" to (none to "Not checked"), "Head-unit equalizer" to (none to "Not checked")), listOf(Triple("Try again", true) { c.retry() }))
        // words first, then the two ways out: read again (after a software change) or close (audit N13; review 2026-12-12:
        // no dead end)
        is Start.OtherChip -> V("Different sound chip in this head unit", "Only the C32107 sound chip is supported, so nothing is written to this one. The head-unit equalizer stays as it is.",
            listOf(svc, "Sound chip" to (Mark.CAUTION to "Not the C32107 (reports ${st.id})"), "Head-unit equalizer" to (none to "Not read")),
            listOf(Triple("Try again", false) { c.retry() }, Triple("Close the app", true) { closeApp() }))
        Start.NoReply -> V("No reply from the sound chip", "The head-unit service is connected, but it did not send the head-unit equalizer in 5\u00A0seconds. Nothing was changed. Try again.",
            listOf(svc, "Head-unit equalizer" to (Mark.CAUTION to "No reply in 5\u00A0seconds")), listOf(Triple("Try again", true) { c.retry() }))
        is Start.Updated -> V("Head-unit software changed", "After the update, the head unit uses its own equalizer, not your preset. Load your preset again, or keep the head-unit equalizer.",
            // the update is an event, not a good result: no OK mark (audit N20)
            listOf("Head-unit software" to (none to "Changed: ${st.from} to ${st.to}"), svc, chip6,
                "Direct chip access" to (if (st.chipWritable) ok to "Writable" else Mark.CAUTION to "Not writable: exact filters off, 1\u00A0dB steps"),
                "Your preset" to (Mark.CAUTION to "Not in the head unit")),
            // two equal choices: the app's own is not made louder (ETHIC-04); "Load" for presets (COPY-28)
            // keeping the head-unit equalizer changes nothing: it is the safe choice, marked "Recommended" (STATE-29)
            listOf(Triple("Keep the head-unit equalizer", false) { c.keepHeadUnitSettings() }, Triple("Load “${st.tuneName.ifBlank { "this preset" }}”", false) { c.applyTuneAfterUpdate() }), safe = 0)
        Start.Ready -> return
    }
    // the view shows at once: the title, the lead and the rows are content, not a loading indicator, so nothing waits 500 ms
    // and the first view is never an empty page (TELL-07, STATE-15; review 2026-12-12)
    // it scrolls, so the last row and the buttons are never cut at a large font size (A11Y-13)
    // the same window inset as the screens (SPACE-06); one settings-column width (LAYOUT-05)
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = S.window.side, end = S.window.side, top = S.window.top, bottom = S.window.bottom), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = W.form * fsk()).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(S.inset)) {
            // the title at the heading size: the one display size is for values (TYPE-16, TYPE-33)
            Txt(v.title, T.head, modifier = Modifier.semantics { heading() })
            Txt(v.lead, T.body, LocalPal.current.text2)
            // the label keeps its width; a long value wraps in its own column (second review N2-1); normal states are plain
            // text, only an exception has a mark (CALM-31)
            Column { v.rows.forEachIndexed { i, (k, m) -> LabelRow(k, i == 0, labelWidth = 240.dp * fsk()) { StateText(m.first, m.second) } } }
            Footer { v.buttons.forEachIndexed { i, (label, pri, go) -> if (i == v.safe) Recommended { m -> Pill(label, primary = pri, enabled = st !is Start.Reading, modifier = m, onClick = go) }
                else Pill(label, primary = pri, enabled = st !is Start.Reading, onClick = go) } }
        }
    }
}

/** The range of a number field, said in the dialog and in its message (DATA-03, COMP-26). */
/** The label of the number field (COPY-02: "Width (Q)", the plain word first). */
fun numberLabel(param: Char) = when (param) { 'f' -> "Frequency in Hz"; 'g' -> "Gain in dB"; else -> "Width (Q)" }

private fun numberRange(param: Char, type: com.soundstage.dsp.dsp.BandType = com.soundstage.dsp.dsp.BandType.BELL): Pair<ClosedFloatingPointRange<Double>, String> = when (param) {
    'f' -> 20.0..20_000.0 to com.soundstage.dsp.state.hzRange(20.0, 20_000.0)
    'g' -> -12.0..12.0 to "${com.soundstage.dsp.state.db(-12.0)} to ${com.soundstage.dsp.state.db(12.0)}"
    // the width range of the band's type: a notch 2 to 20 (review 2026-12-13, as the design)
    else -> if (type == com.soundstage.dsp.dsp.BandType.NOTCH) 2.0..20.0 to "2.0 to 20" else 0.7..100.0 to "0.70 to 100" }

/**
 * The message under a number field, or null when the text is a number in range (COMP-26): no silent clamp. Also used by the
 * tests.
 */
fun numberProblem(text: String, param: Char, type: com.soundstage.dsp.dsp.BandType = com.soundstage.dsp.dsp.BandType.BELL): String? {
    val (range, words) = numberRange(param, type)
    val v = parseNumber(text) ?: return "Enter a number from $words."
    return if (v in range) null else "Use $words."
}

@Composable
private fun DialogLayer(c: Controller, s: UiState, d: Dialog, host: Host) {
    val p = LocalPal.current
    // a number field starts with the value as the app shows it: one decimal and a U+2212 minus for dB (DATA-03, DATA-04)
    val initial = remember(d) { when (d) { is Dialog.Rename -> d.value; is Dialog.SaveAs -> d.value; is Dialog.SpeakerModel -> d.value
        is Dialog.Number -> s.editBands.getOrNull(d.i)?.let { b -> when (d.param) { 'f' -> "${Math.round(b.freq)}"; 'g' -> com.soundstage.dsp.state.num(b.gain, 1)
            else -> String.format(java.util.Locale.ROOT, "%.2f", b.q) } } ?: ""; else -> "" }.take(40) }
    var text by remember(d) { mutableStateOf(initial) }
    // the primary is pressed with no name, or a number that is not one: said at the field (COMP-25, COPY-08)
    var tried by remember(d) { mutableStateOf(false) }
    // the field was changed and then left: it is checked then, not only on the primary (COMP-25)
    var edited by remember(d) { mutableStateOf(false) }
    var left by remember(d) { mutableStateOf(false) }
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
    // a name is checked by the primary: an empty one is said at the field
    fun withName(go: (String) -> Unit) { if (text.isBlank()) tried = true else go(text) }
    val dd = if (askDiscard) D("Discard the name?", "", false, listOf(B("Keep editing", false) { askDiscard = false }, B("Discard name", true, go = close)))
    else when (d) {
        is Dialog.Unsaved -> {
            val a = s.active; val t = s.presets.firstOrNull { it.id == d.targetId }
            // one row: secondary first, the primary last (COMP-03, COMP-08)
            D("Unsaved changes", "“${name(a?.name)}” has changes that are not saved. Loading “${name(t?.name)}” loses them.", false, listOf(
                B("Keep editing", false, safe = true, go = close), B("Discard changes", false) { c.load(d.targetId) },
                B(if (a?.readOnly == true) "Save as new" else "Save and load", true) { c.saveThenLoad(d.targetId) }))
        }
        // a primary is the title's verb and object, at most 3 words (COPY-04)
        is Dialog.SpeakerModel -> D("Speaker in the ${com.soundstage.dsp.state.SPEAKER_PLACES.firstOrNull { it.first == d.key }?.second?.lowercase() ?: "car"}", "", true,
            listOf(B("Cancel", false, go = close), B("Save model", true) { withName { c.setSpeakerModel(d.key, it) } }))
        is Dialog.Rename -> D("Rename preset", "", true, listOf(B("Cancel", false, go = close), B("Rename preset", true) { withName { c.rename(d.id, it) } }))
        is Dialog.SaveAs -> D(if (d.bands != null) "Save the auto-tune result" else "Save as new preset", if (d.toB) "Saved as a new preset and put on B." else "Saved as a new preset and used.", true,
            listOf(B("Cancel", false, go = close), B("Save as new", true) { withName { c.saveAs(it, d.bands, d.toB, d.thenLoad) } }))
        // at most 3 sentences, one instruction each (COPY-52)
        // the consequence first (COPY-60)
        Dialog.VolumeCheckWarning -> D("Start the volume check?", "The radio or Bluetooth source does not come back by itself. " +
            "A low tone plays at head-unit volumes 12, 20, 28 and 36, then the volume goes back to ${if (s.volume.huVol >= 0) s.volume.huVol else "where it was"}. Close the doors, with the engine off.", false,
            listOf(B("Cancel", false, safe = true, go = close), B("Start volume check", true) { if (dontAsk) c.setSkipWarning(volume = true); c.startVolumeCheck() }), "Do not ask again for this check")
        Dialog.SystemCheckWarning -> D("Start the system check?", "The radio or Bluetooth source does not come back by itself. " + (if (s.auto.usbMic && s.auto.usbPresent) "Hold the USB microphone at the driver’s head. " else "Checks 4 and 8 need the USB microphone; the head-unit microphone is used. ") +
            // at most 20 words a sentence (COPY-01)
            "Noise and clicks play for about 3\u00A0minutes while 5 settings change, then go back.", false,
            listOf(B("Cancel", false, safe = true, go = close), B("Start system check", true) { if (dontAsk) c.setSkipWarning(volume = false); c.startAcousticCheck() }), "Do not ask again for this check")
        // an exact value for a band (COMP-27); one tolerant parser, and a value out of range is said, not clamped (COMP-26)
        is Dialog.Number -> { val bt = s.editBands.getOrNull(d.i)?.type ?: com.soundstage.dsp.dsp.BandType.BELL
            D(when (d.param) { 'f' -> "Enter frequency"; 'g' -> "Enter gain"; else -> "Enter width (Q)" }, numberRange(d.param, bt).second, true,
            listOf(B("Cancel", false, go = close)) +
                // one step back to 0 dB, with band Undo (review 2026-12-13): a secondary button, the one primary stays
                (if (d.param == 'g') listOf(B("Set to 0\u00A0dB", false) { c.setGainZero(d.i) }) else emptyList()) +
                B(when (d.param) { 'f' -> "Set frequency"; 'g' -> "Set gain"; else -> "Set width" }, true) {
                val v = parseNumber(text); if (v == null || numberProblem(text, d.param, bt) != null) tried = true else c.setValue(d.i, d.param, v) }) }
        // head units have no camera: a phone takes the photo, the other unit imports it (audit T17)
        is Dialog.Qr -> D(name(d.name), (if (d.changed) "Shares the saved version. Save first to share the changes. " else "") + "Take a photo of this code with a phone. On the other head unit, use Presets, then Import QR image.", false,
            listOf(B("Close", false, go = close), B("Share as file", true) { host.sharePreset(d.name, d.json); c.dialog(null) }))
    }
    // the first focus: the field of an input dialog, else the safe button (Cancel, Keep editing, Close; COMP-09, STATE-46)
    val safeAt = dd.buttons.indexOfFirst { it.safe }.takeIf { it >= 0 } ?: dd.buttons.indexOfFirst { !it.primary }
    val first = remember(d, askDiscard) { androidx.compose.ui.focus.FocusRequester() }
    // the scrim is its own layer, out of the TalkBack order; the dialog sits above it (audit T16, N23)
    Box(Modifier.fillMaxSize().background(p.scrim).clearAndSetSemantics {}.clickable(interactionSource = null, indication = null) {})
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // focus stays inside the dialog (COMP-09, A11Y-21); TalkBack hears a dialog with its title (A11Y-22)
        // a footer of 3 buttons gets the form width, so it stays one row (COMP-08; "Discard changes", review 2026-12-13)
        Column(Modifier.widthIn(max = (if (dd.buttons.size >= 3) W.form else W.wide) * fsk()).focusProperties { @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class) exit = { androidx.compose.ui.focus.FocusRequester.Cancel } }.focusGroup().semantics { paneTitle = dd.title; dialog() }.shadow(24.dp, RoundedCornerShape(Rad.r4)).clip(RoundedCornerShape(Rad.r4)).background(p.control)
            .border(1.dp, p.ring, RoundedCornerShape(Rad.r4)).padding(S.section)) {
            androidx.compose.runtime.LaunchedEffect(d, askDiscard) { runCatching { first.requestFocus() } }
            // the title 32 dp from the top (24 + 8) and 12 dp above what follows (SPACE-12)
            Txt(dd.title, T.head, modifier = Modifier.padding(top = S.related, bottom = S.inset).semantics { heading() })
            // the content scrolls when a large font size makes it taller than the screen (A11Y-13)
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(S.group)) {
            if (dd.body.isNotEmpty()) Txt(dd.body, T.body, p.text1)         // body size, full contrast (TYPE-42)
            if (!askDiscard) qr?.let { bmp -> androidx.compose.foundation.Image(bmp, "QR code of the preset", Modifier.size(280.dp).align(Alignment.CenterHorizontally)) }
            val number = d is Dialog.Number
            val primary = dd.buttons.lastOrNull { it.primary }?.go
            val input = dd.input && !askDiscard
            if (input) Column(verticalArrangement = Arrangement.spacedBy(S.tight)) {
                Txt(if (number) numberLabel((d as Dialog.Number).param) else "Name", T.cap, p.muted)
                // shorter text is always accepted (Backspace works even on a long name); longer only up to 40
                // no autocorrect on a name, a capital first letter, and Done presses the main button (COMP-49)
                BasicTextField(text, { if (it.length <= 40 || it.length < text.length) { text = it; tried = false; edited = true; left = false } }, singleLine = true,
                    textStyle = (if (number) T.body.num() else T.body).copy(color = p.text1), cursorBrush = SolidColor(p.accent),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = if (number) androidx.compose.ui.text.input.KeyboardCapitalization.None else androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                        autoCorrectEnabled = false, keyboardType = if (number) androidx.compose.ui.text.input.KeyboardType.Decimal else androidx.compose.ui.text.input.KeyboardType.Text,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { primary?.invoke() }),
                    // the visible label names the field; no description that hides the typed text (A11Y-30); radius 4
                    // = 28 − 24 inside the dialog: concentric (SURF-21); checked when the focus leaves it after a change (COMP-25)
                    modifier = Modifier.fillMaxWidth().heightIn(min = S.h48).focusRequester(first).onFocusChanged { if (!it.isFocused && edited) left = true }
                        .focusRing(4.dp).clip(RoundedCornerShape(4.dp)).background(p.bg).border(1.dp, p.edge, RoundedCornerShape(4.dp)).padding(horizontal = S.group, vertical = S.inset))
            }
            val check = tried || left
            if (input && !number) when {
                check && text.isBlank() -> Status(Mark.CAUTION, "Name: 1 to 40 characters")
                text.length >= 40 -> Txt("40 of 40 characters", T.cap.num(), p.muted)
            }
            if (input && number && check) numberProblem(text, (d as Dialog.Number).param, s.editBands.getOrNull(d.i)?.type ?: com.soundstage.dsp.dsp.BandType.BELL)?.let { Status(Mark.CAUTION, it, instruction = true) }
            dd.ask?.let { a -> SwitchRow(a, dontAsk, first = true) { dontAsk = it } }
            // one right-aligned row, the primary last, every button as wide as the widest; it wraps only when it must
            Footer { dd.buttons.forEachIndexed { i, b ->
                val f = if (!input && i == safeAt) Modifier.focusRequester(first) else Modifier
                if (b.safe) Recommended { m -> Pill(b.label, primary = b.primary, modifier = m.then(f), onClick = b.go) } else Pill(b.label, primary = b.primary, modifier = f, onClick = b.go) } }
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

/** A long name cut in the middle of the string. */
@Deprecated("LAYOUT-06: cut in the layout (maxLines = 1, ellipsis) and show the full name on focus or a long press")
fun midCut(n: String, max: Int): String = if (n.length <= max) n else n.take(max / 2 - 1) + "…" + n.takeLast(max - max / 2)
