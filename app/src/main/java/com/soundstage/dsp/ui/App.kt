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
import androidx.compose.ui.semantics.text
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
    /** Writes the backup of all presets to a file the owner chooses (J9). */
    fun exportAllPresets(name: String, json: String) {}
    /** The Android request for notifications, from the Car setup row that names it (PLAT-26, NAV-26). */
    fun askNotificationPermission() {}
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
fun AppRoot(c: Controller, s: UiState, host: Host,
            /** The scroll positions that outlive a screen; a test passes its own to read them (no scroll during a drag, 2026-12-14). */
            memoryForTest: UiMemory? = null) {
    // Contrast "More" (or Android's high contrast) and Text spacing "Wider" are variants of the same tokens (COL-19, A11Y-35)
    NightDrive(s.night, more = s.contrastHigh, spacing = s.textSpacing) {
        val p = LocalPal.current
        // read in the draw phase only: the cabin light redraws at the spectrum rate without recomposing the screens
        val amb = c.ambient.collectAsState()
        val own = remember { UiMemory() }
        val memory = memoryForTest ?: own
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
        }.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)) { CompositionLocalProvider(LocalMemory provides memory, LocalTip provides tip, LocalReduced provides s.reducedMotion) {
            if (s.start !is Start.Ready) StartView(c, s) { host.closeApp() }
            else {
                // Back goes to Tune first, then leaves the app (audit N5); a dialog has its own Back
                BackHandler(enabled = s.screen != Screen.TUNE && s.dialog == null) { c.go(Screen.TUNE) }
                // the rail sits on the driver's side
                CompositionLocalProvider(LocalLayoutDirection provides if (s.driverRight) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    // while a dialog is open the screens behind it are out of the TalkBack order (audit T16)
                    // link lost: every control that writes to the chip is off. No driving lock (owner 2026-12-13): a moving car
                    // changes nothing
                    val hold = if (s.linkLost) Hold("Link lost: reconnecting…") else null
                    CompositionLocalProvider(LocalHold provides hold) {
                    Row(Modifier.fillMaxSize().then(if (s.dialog != null) Modifier.clearAndSetSemantics {} else Modifier)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Rail(c, s) }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            // the one window inset of every screen: 24 dp at the sides, 16 dp above and below (SPACE-06); the
                            // header to the work area 16 dp, twice the 8 dp inside the header (SPACE-03)
                            Column(Modifier.weight(1f).padding(top = S.window.top, bottom = S.window.bottom, end = S.window.side, start = if (s.driverRight) S.window.side else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(S.group)) {
                                Header(c, s)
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
                // the dialog that fades out takes no tap and no Back: a fast second tap cannot run its action again (MOT-25)
                shown?.let { DialogLayer(c, s, it, host, exiting = s.dialog == null) }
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
        // one tap switches Night and Day (PLAT-31); Automatic stays in Car setup, Display and driving (NAV-07)
        Tile(theme, if (s.night) Ic.Rail.moon else Ic.Rail.sun, false,
            "Theme: ${theme.lowercase()}. Switch to ${if (s.night) "day" else "night"}") { c.setTheme(if (s.night) ThemeMode.DAY else ThemeMode.NIGHT) }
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
    // from font size 1.2, and on Tune with Linked/Front/Rear (both views), the chooser takes the room the other controls
    // leave, so nothing in the header is cut (A11Y-13, 10.26). The header row then has no room for a message: the message
    // takes its place in the screen (MessageOver, MessageBeside), never a reserved empty line (owner 2026-12-13, LAYOUT-14)
    val big = headerBig(s, fsk())
    // LAYOUT-06 (2026-12-13): the chooser is never narrower than its longest word, so its name wraps only between words. From
    // font size 1.2, Linked/Front/Rear moves under the spectrum controls (TuneScreen); from font size 1.5 the header has 2
    // rows: the chooser and Revert, then A/B, the view and Save at the end
    val twoRows = fsk() >= 1.5f
    // one step back to the saved curve, next to the word "changed" it acts on (owner 2026-12-13: no Undo presses one by one);
    // it shows only with changes; where the chooser takes the room left (big), Revert keeps its room unseen when there is
    // nothing to revert, so the chooser keeps one width (10.26); on B there is nothing to revert, and its room stays (J3)
    val revertOn = s.dirty && !s.onB
    val revertHere = @Composable { if (revertOn) Pill("Revert", enabled = !s.linkLost, modifier = Modifier.semantics { contentDescription = "Revert to saved" }) { c.revert() }
        else if (big || s.dirty) Unseen { Pill("Revert", enabled = false) {} } }
    val ends = @Composable {
        // A/B/Bypass stays in its place on every screen, so Save never moves (NAV-43)
        // Basic names what it hides on this screen, A/B first (J3, NAV-11); Full shows A, B and Bypass in that place
        // the count keeps the room of A, B and Bypass, so the view switch moves nothing in the header (10.26)
        if (!s.full) Box(contentAlignment = Alignment.CenterEnd) {
            Unseen { Seg(listOf("A", "B", "Bypass"), 0, {}, disabled = setOf(0, 1, 2), name = "") }
            Txt(s.hiddenText(), T.cap, p.text2) }
        else Seg(listOf("A", "B", "Bypass"), s.ab.ordinal, { c.setAb(Ab.entries[it]) }, name = "Compare A, B or bypass")
        // the view switch stays in one place in both views, before Save (NAV-43); it changes no setting of the car
        Seg(listOf("Basic", "Full"), if (s.full) 1 else 0, { c.setFull(it == 1) }, name = "Controls", compact = true)
        val saved = active != null && !active.readOnly && !s.dirty && s.saveError == null
        // a read-only preset with no changes has nothing to save: Save is off and secondary (review 2026-12-13)
        val idleStock = active != null && active.readOnly && !s.dirty && s.saveError == null
        // Save stores the EQ, so it is the primary button only on Tune (the other screens apply their settings at once);
        // "Saving" until the write ends, then "Saved" (STATE-02); on B the B preset plays and has no changes: off (J3)
        val primaryHere = !saved && !idleStock && !s.saving && !s.onB && s.screen == Screen.TUNE
        // Save writes the file, not the chip: it stays on when the link is lost
        CompositionLocalProvider(LocalHold provides null) {
            // the label names its object, so on Speakers or Loudness it cannot read as their settings (owner 2026-12-13; COPY-04)
            Pill(when { s.saving -> "Saving"; saved || s.onB -> "Preset saved"; else -> "Save preset" }, primary = primaryHere, enabled = !saved && !idleStock && !s.saving && !s.onB,
                alts = listOf("Saving", "Save preset", "Preset saved")) { if (s.saveError != null && !s.dirty) c.retrySave() else c.save() } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(S.related)) {
    Row(Modifier.fillMaxWidth().heightIn(min = S.h48), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
        Txt(s.screen.title, T.cap, Color.Transparent, maxLines = 1, modifier = Modifier.width(1.dp).semantics { heading() })   // for screen readers only
        if (big) { PresetChooser(c, s, Modifier.weight(1f)); revertHere() }
        else {
            // one fixed width, so the controls beside it never move when it shows "changed" (NAV-43, owner 2026-12-13); the
            // name wraps to 2 lines (design: 300 dp × the font size)
            PresetChooser(c, s, Modifier.width(300.dp * fsk()))
            revertHere()
            // header slot: the message takes all the room the controls leave (TELL-55); left-aligned, next to the chooser it
            // belongs to (LAYOUT-16)
            MessageSlot(c, s, Modifier.weight(1f))
        }
        if (eqModeInHeader(s, fsk())) EqModeSeg(c, s)
        if (!twoRows) ends()
    }
    if (twoRows) Row(Modifier.fillMaxWidth().heightIn(min = S.h48), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related, Alignment.End)) { ends() }
    }
}

/** Linked/Front/Rear is in the header on Tune without the HK amp below font size 1.2; from 1.2 it is under the spectrum controls (LAYOUT-06). */
fun eqModeInHeader(s: UiState, fsk: Float) = s.screen == Screen.TUNE && s.amp != "hk" && fsk < 1.2f

/** The equalizer mode: the front and rear banks together or one of them (Tune without the HK amp). */
@Composable
fun EqModeSeg(c: Controller, s: UiState) = Seg(listOf("Linked", "Front", "Rear"), if (s.linked) 0 else if (s.rear) 2 else 1, { c.setEqBank(it == 0, it == 2) }, name = "EQ mode")

/** The chooser takes the room left in the header (font size 1.2 and more, or Tune with Linked/Front/Rear): 10.26. */
fun headerBig(s: UiState, fsk: Float) = fsk >= 1.2f || (s.screen == Screen.TUNE && s.amp != "hk")

/**
 * Where the message shows (LAYOUT-14, owner 2026-12-13: no reserved empty line): in the header slot when the header has room
 * ([headerBig] false); else in its place in the screen: Tune the key line above the graph, Speakers the key under the
 * drawing, Auto-tune columns 1 and 2 of the step reasons, Loudness and Car setup the free end of the tab row, Presets the
 * free end of the list heading.
 */
fun messageInScreen(s: UiState, fsk: Float) = headerBig(s, fsk)

/**
 * The message takes the place of [line], an always-present line of the screen, while it shows: [line] keeps its room unseen,
 * so nothing moves; the box is at least 48 dp high, so the message fits (LAYOUT-14). Where the message is in the header, only
 * [line] shows.
 */
@Composable
fun MessageOver(c: Controller, s: UiState, modifier: Modifier = Modifier, line: @Composable () -> Unit) {
    if (!messageInScreen(s, fsk())) { Box(modifier) { line() }; return }
    val on = headerMessage(s, now = System.currentTimeMillis(), unconf = unconfCount(s)) != null
    // one cell: the line and the message, as high as the higher of the two and at least 48 dp, both centred in it
    androidx.compose.ui.layout.Layout({
        // one call site, so the line keeps its state; unseen and out of the TalkBack order while the message shows
        Box(if (on) Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {} else Modifier) { line() }
        MessageSlot(c, s, Modifier.fillMaxWidth())
    }, modifier) { ms, k ->
        val free = k.copy(minWidth = 0, minHeight = 0)
        val l = ms[0].measure(free); val m = ms[1].measure(free.copy(minWidth = l.width.coerceAtMost(k.maxWidth)))
        val w = maxOf(l.width, m.width, k.minWidth).coerceAtMost(k.maxWidth)
        val h = maxOf(l.height, m.height, S.h48.roundToPx(), k.minHeight).coerceAtMost(k.maxHeight)
        layout(w, h) { l.place(0, (h - l.height) / 2); m.place(0, (h - m.height) / 2) }
    }
}

/** The message at the free end of an always-present row of [content] (48 dp: a tab row, a heading): LAYOUT-14. */
@Composable
fun MessageBeside(c: Controller, s: UiState, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = S.h48), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.group)) {
        content()
        if (messageInScreen(s, fsk())) MessageSlot(c, s, Modifier.weight(1f))
    }
}

/** Bands on Tune, A, that the head unit has not confirmed (J2): a message where the message is. */
fun unconfCount(s: UiState) = if (s.screen == Screen.TUNE && s.ab == Ab.A) s.editBands.indices.count { s.unconfKey(it) in s.unconfirmed } else 0

/**
 * The preset chooser: a dropdown of the presets in place (owner 2026-12-12), with a check on the one in use and "Manage
 * presets" at the end, which opens Presets. It names the preset that plays: on B the B preset with "on B" (J3). The name
 * wraps to 2 lines and takes the caption size when it needs 3; it is never cut (LAYOUT-06). A pick loads through
 * [Controller.requestLoad], so the unsaved-changes dialog stays. With the link lost the presets cannot load: the items are
 * off and the menu says why.
 */
@Composable
private fun PresetChooser(c: Controller, s: UiState, m: Modifier) {
    val p = LocalPal.current
    val shown = s.playing
    val name = shown?.name ?: ""
    var open by remember { mutableStateOf(false) }
    val stateWords = listOfNotNull(if (s.dirty && !s.onB) "changed" else null, when { s.ab == Ab.BYPASS -> "bypassed"; s.onB -> "on B"; else -> null })
    val word = when { s.onB -> "on B"; s.dirty -> "changed"; else -> null }
    val me = remember { androidx.compose.ui.focus.FocusRequester() }
    // never narrower than the longest word of the name, the room of a state word and the chevron, so the name wraps only
    // between words (LAYOUT-06, 2026-12-13); the state word's room is kept, so "changed" moves nothing
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val minW = remember(name, dens.fontScale) { with(dens) {
        val longest = name.split(Regex("\\s+")).maxOfOrNull { measurer.measure(it, T.labelMedium).size.width } ?: 0
        val state = listOf("changed", "on B").maxOf { measurer.measure(it, T.label).size.width }
        (longest + state).toDp() + S.group + S.inset * 3 + 24.dp } }
    Box(m.widthIn(min = minW)) {
        Row(Modifier.heightIn(min = S.h48).focusRequester(me).focusRing(Rad.r3).clip(RoundedCornerShape(Rad.r3)).background(if (open) p.selFill else p.control)
            .semantics(mergeDescendants = true) { contentDescription = "Preset: ${name.ifBlank { "this preset" }}" + stateWords.joinToString("") { ", $it" } + ". Choose a preset"
                stateDescription = if (open) "Expanded" else "Collapsed" }
            .tap(ground = Ground.CONTROL) { open = !open }
            .padding(start = S.group, end = S.inset), verticalAlignment = Alignment.CenterVertically) {
            WrapName(name, Modifier.weight(1f))
            // the state words stand apart from the name, which can hold commas (audit N19)
            if (word != null) { Spacer(Modifier.width(S.inset)); Txt(word, T.label, p.muted, maxLines = 1) }
            Spacer(Modifier.width(S.inset)); Icon(Ic.chevronDown, p.muted)
        }
        val (present, alpha) = fadeLayer(open)
        if (present) PresetMenu(c, s, alpha, live = open, close = { open = false }, refocus = { runCatching { me.requestFocus() } })
    }
}

/** A name in 2 lines at the label size, or 3 lines at the caption size; never cut with an ellipsis (LAYOUT-06). */
@Composable
private fun WrapName(name: String, modifier: Modifier) {
    var small by remember(name) { mutableStateOf(false) }
    val st = (if (small) T.capMedium else T.labelMedium).let { it.copy(lineHeight = it.fontSize * 1.15f) }
    androidx.compose.material3.Text(name, modifier, color = LocalPal.current.text1, style = st, maxLines = if (small) 3 else 2, softWrap = true,
        overflow = androidx.compose.ui.text.style.TextOverflow.Clip, onTextLayout = { r -> if (!small && r.hasVisualOverflow) small = true })
}

/**
 * The preset menu: a floating plate with its ring and shadow (SURF-23) that fades in and out over 150 ms (MOT-05); Back,
 * Escape or a tap outside closes it. In Full each row has "Load to B" (J3: B filled in 2 taps); the state of a row is a line
 * under its name. [live] false while it fades out: no tap acts.
 */
@Composable
private fun PresetMenu(c: Controller, s: UiState, alpha: androidx.compose.runtime.State<Float>, live: Boolean, close: () -> Unit, refocus: () -> Unit) {
    val p = LocalPal.current
    val dy = with(androidx.compose.ui.platform.LocalDensity.current) { (S.h48 + S.tight).roundToPx() }
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.ui.window.Popup(offset = androidx.compose.ui.unit.IntOffset(0, dy), onDismissRequest = { if (live) close() },
        properties = androidx.compose.ui.window.PopupProperties(focusable = live, dismissOnBackPress = true, dismissOnClickOutside = true)) {
        Column(Modifier.graphicsLayer { this.alpha = alpha.value }.widthIn(min = 440.dp * fsk(), max = 600.dp * fsk()).heightIn(max = 480.dp).shadow(6.dp, RoundedCornerShape(Rad.r2), clip = false)
            .background(p.float, RoundedCornerShape(Rad.r2)).border(1.dp, p.ring, RoundedCornerShape(Rad.r2))
            .onPreviewKeyEvent { e -> if (e.key == androidx.compose.ui.input.key.Key.Escape) { close(); true } else false }
            .verticalScroll(rememberScrollState()).padding(S.tight).semantics { contentDescription = "Presets" }.selectableGroup()) {
            if (s.linkLost) Box(Modifier.padding(horizontal = S.inset, vertical = S.tight)) { Status(Mark.CAUTION, PRESET_LINK_LOST, oneLine = true) }
            s.presets.forEachIndexed { i, pr ->
                val on = pr.id == s.activeId; val onB = pr.id == s.bId
                val meta = listOfNotNull(if (on) (if (s.dirty) "In use, changed" else "In use") else null, if (onB) "On B" else null).joinToString(", ")
                Row(Modifier.fillMaxWidth().heightIn(min = S.h48).then(if (i == 0) Modifier.focusRequester(first) else Modifier).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1))
                    .semantics(mergeDescendants = true) { selected = on; role = Role.RadioButton; if (s.linkLost) disabled() }
                    .tap(!s.linkLost && live, Role.RadioButton, ground = Ground.RAISED) { close(); c.requestLoad(pr.id) }
                    .padding(start = S.inset), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { if (on) Icon(Ic.check, p.accent, 20.dp) }
                    Column(Modifier.weight(1f).padding(vertical = S.tight), verticalArrangement = Arrangement.spacedBy(S.tight)) {
                        Txt(pr.name.ifBlank { "this preset" }, if (on) T.labelMedium else T.label, if (s.linkLost) p.muted else p.text1)
                        if (meta.isNotEmpty()) Txt(meta, T.cap, p.text2) }
                    // B in 2 taps from any screen (J3): the menu, then "Load to B" of the row; the row on B says so, off
                    if (s.full) { if (onB) Box(Modifier.heightIn(min = S.h48).padding(horizontal = S.inset), contentAlignment = Alignment.Center) { Txt("On B", T.capMedium, p.muted, maxLines = 1) }
                        else LinkBtn("Load to B", enabled = live, lineHeight = S.h48, modifier = Modifier.padding(end = S.tight).semantics { contentDescription = "Load “${pr.name.ifBlank { "this preset" }}” to B" }) {
                            close(); c.loadToB(pr.id); refocus() } }
                }
            }
            Box(Modifier.padding(horizontal = S.inset, vertical = S.tight).fillMaxWidth().height(1.dp).background(p.sep))
            val canRevert = s.dirty && !s.linkLost
            Row(Modifier.fillMaxWidth().heightIn(min = S.h48).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1)).semantics(mergeDescendants = true) { if (!canRevert) disabled() }
                .tap(canRevert && live, ground = Ground.RAISED) { close(); c.revert() }.padding(horizontal = S.inset), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                Spacer(Modifier.size(24.dp)); Txt("Revert to saved", T.label, if (canRevert) p.text1 else p.muted, maxLines = 1)
            }
            Row(Modifier.fillMaxWidth().heightIn(min = S.h48).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1)).semantics(mergeDescendants = true) {}
                .tap(live, ground = Ground.RAISED) { close(); c.go(Screen.PRESETS) }.padding(horizontal = S.inset), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(S.inset)) {
                Spacer(Modifier.size(24.dp)); Txt("Manage presets", T.label, maxLines = 1)
            }
        }
        androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }
}

const val PRESET_LINK_LOST = "Link lost: a preset cannot load now."

/**
 * One header message (TELL-55, STATE-07, STATE-28): [full] text, [short] form when the full text needs more than 2 lines,
 * [say] the spoken text; [caution]: an assertive live region with the caution triangle; [key] changes with a repeat, so a
 * repeat is said again.
 */
data class HeaderMsg(val kind: String, val key: String, val full: String, val short: String, val caution: Boolean, val say: String = full)

/**
 * The message shown now, one at a time, by priority: Link lost, Not saved, bands not confirmed (Tune: J2), B is empty, Back
 * on A, the Undo notice. [unconf]: bands not confirmed on Tune.
 */
fun headerMessage(s: UiState, now: Long = System.currentTimeMillis(), unconf: Int = 0): HeaderMsg? {
    val n = s.saveErrCount.coerceAtLeast(1); val cnt = if (n > 1) " (${n}×)" else ""
    return when {
        s.linkLost -> { val sec = ((now - s.linkLostAt) / 1000).coerceAtLeast(0)
            HeaderMsg("link", "link", (if (sec < 60) "Link lost $sec\u00A0s ago" else "Link lost ${sec / 60}\u00A0min ago") + ": reconnecting…", "Link lost", true, "Link lost: reconnecting") }
        s.saveError != null -> HeaderMsg("save", "save$n", "Not saved$cnt. Tap Save preset to try again.", "Not saved$cnt.", true)
        unconf > 0 -> HeaderMsg("unconf", "unconf$unconf", "$unconf ${if (unconf == 1) "band" else "bands"} not confirmed by the head unit.", "$unconf not confirmed.", true)
        s.bHint && s.presetB == null && s.screen != Screen.PRESETS -> HeaderMsg("bhint", "bhint", "B is empty: no preset is on B.", "B is empty.", false)
        s.bgNote -> HeaderMsg("bg", "bg", "Back on A: the app was in the background.", "Back on A.", false)
        s.toast != null -> HeaderMsg("toast", "t:" + s.toast.text, s.toast.text, toastShort(s.toast.text), false)
        else -> null
    }
}
/** The short form of an Undo notice (TELL-55): "Band deleted", "Preset deleted", "Reverted". */
fun toastShort(t: String) = when { t.startsWith("Deleted band") -> "Band deleted"; t.startsWith("Deleted “") -> "Preset deleted"; t == "Reverted to saved" -> "Reverted"; else -> t }

/**
 * The message slot (in the header, or in its place in the screen): the one message of [headerMessage]. A caution is a status with its triangle in an assertive live region;
 * the others are a floating plate (ring and shadow, SURF-23) in a polite one, with Undo, Open Presets or Send again, and
 * Close as an icon button. The text takes all free room and wraps to 2 lines; when that is not enough it shows its short
 * form, never an ellipsis (LAYOUT-06); the full text is the spoken text. Nothing else moves.
 */
@Composable
private fun MessageSlot(c: Controller, s: UiState, modifier: Modifier) {
    val p = LocalPal.current
    var now by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    if (s.linkLost) androidx.compose.runtime.LaunchedEffect(s.linkLostAt) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    val m = headerMessage(s, now, unconfCount(s))
    if (m == null) { Box(modifier); return }
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        // the region is assertive for a caution, polite for the rest; its text node holds the full spoken text (design .vh)
        val live = Modifier.semantics { liveRegion = if (m.caution) androidx.compose.ui.semantics.LiveRegionMode.Assertive else androidx.compose.ui.semantics.LiveRegionMode.Polite }
        if (m.caution) Row(live, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
            Icon(Ic.caution, p.caution, 20.dp)
            MsgText(m, p.text1, Modifier.weight(1f, false))
            if (m.kind == "unconf") LinkBtn("Send again") { c.warningAccepted("W13"); c.resendUnconfirmed() }
        }
        // a floating layer: its shadow and the 1 px ring (SURF-23); gap 4, padding 0 4 0 12 (design .toast)
        else Row(live.heightIn(min = S.hSeg).shadow(6.dp, RoundedCornerShape(Rad.r3), clip = false).background(p.float, RoundedCornerShape(Rad.r3)).border(1.dp, p.ring, RoundedCornerShape(Rad.r3))
            .padding(start = S.inset, end = S.tight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.tight)) {
            MsgText(m, p.text1, Modifier.weight(1f, false))
            if (m.kind == "toast") s.toast?.undo?.let { u -> Box(Modifier.heightIn(min = S.hSeg).focusRing().clip(RoundedCornerShape(Rad.r1)).semantics { contentDescription = "Undo" }.tap(ground = Ground.RAISED, onClick = u).padding(horizontal = S.related), contentAlignment = Alignment.Center) {
                Txt("Undo", T.capStrong.copy(textDecoration = TextDecoration.Underline), p.text1, maxLines = 1) } }
            // the place named in the text has a button to it (COPY-30)
            if (m.kind == "bhint") LinkBtn("Open Presets", lineHeight = S.hSeg) { c.go(Screen.PRESETS) }
            // no timer: the message stays until Close, the next Undo, a load or a bank change (A11Y-26); Close is an icon
            // button with its name, so the text has the room (COMP-60)
            Box(Modifier.size(S.hSeg).focusRing().clip(RoundedCornerShape(Rad.r1)).semantics { contentDescription = "Close" }.tap(ground = Ground.RAISED) { c.dismissMessage() }, contentAlignment = Alignment.Center) {
                Icon(Ic.close, p.text2, 20.dp) }
        }
    }
}

/**
 * The text of a header message: at most 2 lines; when the full text needs more, the short form (TELL-55, LAYOUT-06). The
 * full text is tried again when the slot grows. Drawn only once it fits, so a cut text never shows.
 */
@Composable
private fun MsgText(m: HeaderMsg, color: Color, modifier: Modifier) {
    var short by remember(m.key) { mutableStateOf(false) }
    var shortAt by remember(m.key) { androidx.compose.runtime.mutableIntStateOf(0) }
    var fits by remember(m.key) { mutableStateOf(false) }
    val st = T.capMedium.let { it.copy(lineHeight = (it.fontSize.value * 1.25f).coerceAtLeast(it.lineHeight.value).let { v -> androidx.compose.ui.unit.TextUnit(v, androidx.compose.ui.unit.TextUnitType.Sp) }) }
    // what is drawn is the full or the short form; what is said is always the full text (TELL-55)
    androidx.compose.material3.Text(if (short) m.short else m.full, modifier.graphicsLayer { alpha = if (fits) 1f else 0f }.clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(m.say) }, color = color, style = st.numIn(m.full),
        maxLines = 2, softWrap = true, overflow = androidx.compose.ui.text.style.TextOverflow.Clip, onTextLayout = { r ->
            val w = r.layoutInput.constraints.maxWidth
            when {
                !short && r.hasVisualOverflow -> { short = true; shortAt = w; fits = false }
                short && w > shortAt + 2 && shortAt > 0 -> { short = false; fits = false }
                else -> fits = true
            } })
}

@Composable
private fun StartView(c: Controller, s: UiState, closeApp: () -> Unit) {
    val st = s.start
    data class V(val title: String, val lead: String, val rows: List<Pair<String, Pair<Mark, String>>>, val buttons: List<Triple<String, Boolean, () -> Unit>>,
                 /** The button marked "Recommended": the safe choice (STATE-29). */
                 val safe: Int = -1)
    val ok = Mark.OK; val none = Mark.NONE
    val svc = "Head-unit service" to (ok to "Connected"); val chip6 = "Sound chip" to (ok to "C32107")
    // the probe of direct chip access as it goes: "Checking" until it answers (J1, J9, TELL-67)
    val probe = "Direct chip access" to when { s.chipWritable -> ok to "Writable"; s.probing -> Mark.WAIT to "Checking"
        else -> Mark.CAUTION to "Not writable: exact filters off, 1\u00A0dB steps" }
    // a failure after "Try again" shows the count (J1): "Not found (2×)"
    val tryX = if (s.startTries > 0) " (${s.startTries + 1}×)" else ""
    // after a failed read the view says what it knows about the software (J9): the row and the sentence come only when the
    // stored version differs
    val sw = s.softwareChanged?.let { (from, to) -> "Head-unit software" to (none to "Changed: $from to $to") }
    val changed = sw != null
    // "Try again" says "Trying again" for at least 600 ms (J1, STATE-02); the button keeps its width (COMP-41)
    val tryAgain = Triple(if (s.retrying) "Trying again" else "Try again", true) { c.retry() }
    val details = Triple("Show the head-unit details", false) { c.showHeadUnitDetails() }
    val v = when (st) {
        // the rows say what is known now, not what will be (DATA-12); titles and leads start with the meaning (COPY-47)
        is Start.Reading -> V("Reading the sound chip", "Nothing changes before the head-unit equalizer is read. This takes about 2\u00A0seconds.",
            listOf("Head-unit service" to (if (st.service) ok to "Connected" else Mark.WAIT to "Connecting"),
                "Sound chip" to (if (st.chip) ok to "C32107" else if (st.service) Mark.WAIT to "Reading" else none to "Not read yet"),
                "Head-unit equalizer" to (if (st.chip) Mark.WAIT to "Reading: ${st.bands} of ${st.of} bands" else none to "Not read yet"),
                if (st.service) probe else "Direct chip access" to (none to "Not checked yet")), emptyList())
        // no button while reading (audit N21); one name for the chip's EQ: "head-unit equalizer" (audit N12); the real count (DATA-15)
        is Start.Read -> V("Head-unit equalizer read", "Nothing was changed. Tune shows the head-unit equalizer as it is now.",
            listOf(svc, chip6, "Head-unit equalizer" to (ok to "${st.bands} bands"), probe), listOf(Triple("Show the head-unit equalizer", true) { c.showCurrentEq() }))
        // titles start with the subject, not "The" (COPY-51); at most 3 sentences (COPY-28)
        Start.NoService -> V("Head-unit service missing", "Without the FYT service, the app cannot read or change the sound chip. Nothing was changed. " +
            if (changed) "The head-unit software may have changed: put the stock FYT software back, then try again." else "Check that the head unit has its stock FYT software.",
            listOfNotNull(sw, "Head-unit service" to (Mark.DANGER to "Not found$tryX"), "Sound chip" to (none to "Not checked"), "Head-unit equalizer" to (none to "Not checked")), listOf(details, tryAgain))
        // "Connecting" ends after 10 s (J1)
        Start.NoConnect -> V("Head-unit service not connected", "The head-unit service did not answer in 10\u00A0seconds. Nothing was changed. " +
            if (changed) "The head-unit software may have changed: try again in a moment." else "Try again in a moment.",
            listOfNotNull(sw, "Head-unit service" to (Mark.CAUTION to "No answer in 10\u00A0s$tryX"), "Sound chip" to (none to "Not checked"), "Head-unit equalizer" to (none to "Not checked")), listOf(details, tryAgain))
        // words first, then the two ways out: read again (after a software change) or close (audit N13; review 2026-12-12:
        // no dead end)
        is Start.OtherChip -> V("Different sound chip in this head unit", "Only the C32107 sound chip is supported, so nothing is written to this one. The head-unit equalizer stays as it is.",
            listOf(svc, "Sound chip" to (Mark.CAUTION to "Not the C32107 (reports ${st.id})$tryX"), "Head-unit equalizer" to (none to "Not read")),
            listOf(tryAgain.copy(second = false), Triple("Close the app", true) { closeApp() }))
        Start.NoReply -> V("Sound chip did not reply", "The head-unit service is connected, but the head-unit equalizer did not come in 5\u00A0seconds. Nothing was changed. " +
            if (changed) "The head-unit software may have changed: try again in a moment." else "Try again in a moment.",
            listOfNotNull(sw, svc, "Head-unit equalizer" to (Mark.CAUTION to "No reply in 5\u00A0seconds$tryX")), listOf(details, tryAgain))
        is Start.Updated -> V("Head-unit software changed", "After the update, the head unit uses its own equalizer, not your preset. Load your preset again, or keep the head-unit equalizer. Both keep your unsaved changes.",
            // the update is an event, not a good result: no OK mark (audit N20); the probe as it goes (J9)
            listOf("Head-unit software" to (none to "Changed: ${st.from} to ${st.to}"), svc, chip6, probe,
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
            Footer { v.buttons.forEachIndexed { i, (label, pri, go) ->
                val busy = label == "Trying again"
                val alt = if (label == "Try again" || busy) "Trying again" else null
                if (i == v.safe) Recommended { m -> Pill(label, primary = pri, enabled = st !is Start.Reading && !busy, modifier = m, alt = alt, onClick = go) }
                else Pill(label, primary = pri, enabled = st !is Start.Reading && !busy, alt = alt, onClick = go) } }
        }
    }
}

/** The range of a number field, said in the dialog and in its message (DATA-03, COMP-26). */
/** The label of the number field (COPY-02: "Width (Q)", the plain word first). */
fun numberLabel(param: Char) = when (param) { 'f' -> "Frequency in Hz"; 'g' -> "Gain in dB"; 'L' -> "Left distance in cm"; 'R' -> "Right distance in cm"; else -> "Width (Q)" }

private fun numberRange(param: Char, type: com.soundstage.dsp.dsp.BandType = com.soundstage.dsp.dsp.BandType.BELL): Pair<ClosedFloatingPointRange<Double>, String> = when (param) {
    'f' -> 20.0..20_000.0 to com.soundstage.dsp.state.hzRange(20.0, 20_000.0)
    'g' -> -12.0..12.0 to "${com.soundstage.dsp.state.db(-12.0)} to ${com.soundstage.dsp.state.db(12.0)}"
    // the distance from the driver's head to the tweeter (J5)
    'L', 'R' -> 30.0..300.0 to "30 to 300\u00A0cm"
    // the width range of the band's type: a notch 2 to 20 (review 2026-12-13, as the design)
    else -> if (type == com.soundstage.dsp.dsp.BandType.NOTCH) 2.0..20.0 to "2.0 to 20" else 0.7..100.0 to "0.70 to 100" }

/**
 * The message under a number field, or null when the text is a number in range (COMP-26): no silent clamp. Also used by the
 * tests.
 */
fun numberProblem(text: String, param: Char, type: com.soundstage.dsp.dsp.BandType = com.soundstage.dsp.dsp.BandType.BELL): String? {
    val (range, words) = numberRange(param, type)
    val v = parseNumber(text.replace(Regex("(?i)\\s*cm$"), "")) ?: return "Enter a number from $words."
    return if (v in range) null else if (param == 'L' || param == 'R') "Not in the range: enter $words." else "Use $words."
}

@Composable
private fun DialogLayer(c: Controller, s: UiState, d: Dialog, host: Host, exiting: Boolean = false) {
    val p = LocalPal.current
    // a number field starts with the value as the app shows it: one decimal and a U+2212 minus for dB (DATA-03, DATA-04)
    val initial = remember(d) { when (d) { is Dialog.Rename -> d.value; is Dialog.SaveAs -> d.value; is Dialog.SpeakerModel -> d.value
        is Dialog.Number -> if (d.param == 'L') "${s.speakers.distL}" else if (d.param == 'R') "${s.speakers.distR}" else s.editBands.getOrNull(d.i)?.let { b -> when (d.param) { 'f' -> "${Math.round(b.freq)}"; 'g' -> com.soundstage.dsp.state.num(b.gain, 1)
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
    // a closing dialog takes no Back (MOT-25)
    BackHandler(enabled = !exiting) { if (named && text != initial && !askDiscard) askDiscard = true else c.dialog(null) }     // Back closes the dialog, not the app
    // the light modules not pure white in Night (COL-37)
    val qr = remember((d as? Dialog.Qr)?.json, p.qrLight) { (d as? Dialog.Qr)?.let { qrBitmap(it.json, light = p.qrLight.toArgbInt(), dark = p.qrDark.toArgbInt()) } }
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
            // one verb for one action: "Save and load" (J9 string review); a read-only preset goes on to the "Save a copy" dialog
            D("Unsaved changes", "“${name(a?.name)}” has changes that are not saved. Loading “${name(t?.name)}” loses them.", false, listOf(
                B("Keep editing", false, safe = true, go = close), B("Discard changes", false) { c.load(d.targetId) },
                B("Save and load", true) { c.saveThenLoad(d.targetId) }))
        }
        // a primary is the title's verb and object, at most 3 words (COPY-04)
        is Dialog.SpeakerModel -> D("Speaker in the ${com.soundstage.dsp.state.SPEAKER_PLACES.firstOrNull { it.first == d.key }?.second?.lowercase() ?: "car"}", "", true,
            listOf(B("Cancel", false, go = close), B("Save model", true) { withName { c.setSpeakerModel(d.key, it) } }))
        is Dialog.Rename -> D("Rename preset", "", true, listOf(B("Cancel", false, go = close), B("Rename preset", true) { withName { c.rename(d.id, it) } }))
        // the body says what will happen, in the future tense (COPY-39); the primary is the title's verb (COPY-04)
        is Dialog.SaveAs -> if (d.bands != null) D("Save the auto-tune result", if (d.toB) "The result will be saved as a new preset and loaded on B. The preset in use will stay on A."
                else "The result will be saved as a new preset and loaded on A.", true,
            listOf(B("Cancel", false, go = close), B("Save result", true) { withName { c.saveAs(it, d.bands, d.toB, d.thenLoad) } }))
            else { val src = s.presets.firstOrNull { it.id == d.srcId }
                D("Save a copy", if (src == null || src.id == s.activeId) "The preset in use, with its changes, will be saved as a new preset. The copy will then be in use."
                    else "“${name(src.name)}” will be saved as a new preset.", true,
                    listOf(B("Cancel", false, go = close), B("Save copy", true) { withName { c.saveAs(it, null, d.toB, d.thenLoad, d.srcId) } })) }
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
            D(when (d.param) { 'f' -> "Enter frequency"; 'g' -> "Enter gain"; 'L' -> "Enter left distance"; 'R' -> "Enter right distance"; else -> "Enter width (Q)" }, numberRange(d.param, bt).second, true,
            listOf(B("Cancel", false, go = close)) +
                // one step back to 0 dB, with band Undo (review 2026-12-13): a secondary button, the one primary stays
                (if (d.param == 'g') listOf(B("Set to 0\u00A0dB", false) { c.setGainZero(d.i) }) else emptyList()) +
                B(when (d.param) { 'f' -> "Set frequency"; 'g' -> "Set gain"; 'L', 'R' -> "Set distance"; else -> "Set width" }, true) {
                val v = parseNumber(text); if (v == null || numberProblem(text, d.param, bt) != null) tried = true else c.setValue(d.i, d.param, v) }) }
        // head units have no camera: a phone takes the photo, the other unit imports it (audit T17)
        is Dialog.Qr -> D(name(d.name), (if (d.changed) "Shares the saved version. Save first to share the changes. " else "") + "Take a photo of this code with a phone. On the other head unit, use Presets, then Import QR image.", false,
            // a real file, name.soundstage.json, through a FileProvider (J8)
            listOf(B("Close", false, go = close), B("Share as file", true) { host.sharePreset(d.name, d.json); c.dialog(null) }))
    }
    // the first focus: the field of an input dialog, else the safe button (Cancel, Keep editing, Close; COMP-09, STATE-46)
    val safeAt = dd.buttons.indexOfFirst { it.safe }.takeIf { it >= 0 } ?: dd.buttons.indexOfFirst { !it.primary }
    val first = remember(d, askDiscard) { androidx.compose.ui.focus.FocusRequester() }
    // the scrim is its own layer, out of the TalkBack order; the dialog sits above it (audit T16, N23)
    Box(Modifier.fillMaxSize().background(p.scrim).clearAndSetSemantics {}.clickable(interactionSource = null, indication = null) {})
    // the dialog that fades out runs no action (MOT-25)
    fun act(go: () -> Unit): () -> Unit = { if (!exiting) go() }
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
            // the QR code left of the text (design: 176 dp); body size, full contrast (TYPE-42)
            val bmp = if (askDiscard) null else qr
            if (bmp != null) Row(horizontalArrangement = Arrangement.spacedBy(S.section), verticalAlignment = Alignment.Top) {
                androidx.compose.foundation.Image(bmp, "QR code of the preset", Modifier.size(176.dp * fsk()).clip(RoundedCornerShape(Rad.r1)))
                Txt(dd.body, T.body, p.text1, modifier = Modifier.weight(1f)) }
            else if (dd.body.isNotEmpty()) Txt(dd.body, T.body, p.text1)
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
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (!exiting) primary?.invoke() }),
                    // the visible label names the field; no description that hides the typed text (A11Y-30); radius 4
                    // = 28 − 24 inside the dialog: concentric (SURF-21); checked when the focus leaves it after a change (COMP-25)
                    modifier = Modifier.fillMaxWidth().heightIn(min = S.h48).focusRequester(first).onFocusChanged { if (!it.isFocused && edited) left = true }
                        .focusRing(4.dp).clip(RoundedCornerShape(4.dp)).background(p.bg).border(1.dp, p.edge, RoundedCornerShape(4.dp)).padding(horizontal = S.group, vertical = S.inset))
            }
            val check = tried || left
            // the field message line: "Required" until there is a problem or the count (COMP-45)
            if (input && !number) when {
                check && text.isBlank() -> Status(Mark.CAUTION, "Name: 1 to 40 characters")
                text.length >= 40 -> Txt("40 of 40 characters", T.cap.num(), p.muted)
                else -> Txt("Required", T.cap, p.muted)
            }
            if (input && number && check) numberProblem(text, (d as Dialog.Number).param, s.editBands.getOrNull(d.i)?.type ?: com.soundstage.dsp.dsp.BandType.BELL)?.let { Status(Mark.CAUTION, it, instruction = true) }
            dd.ask?.let { a -> SwitchRow(a, dontAsk, first = true) { dontAsk = it } }
            // one right-aligned row, the primary last, every button as wide as the widest; it wraps only when it must
            Footer { dd.buttons.forEachIndexed { i, b ->
                val f = if (!input && i == safeAt) Modifier.focusRequester(first) else Modifier
                if (b.safe) Recommended { m -> Pill(b.label, primary = b.primary, modifier = m.then(f), onClick = act(b.go)) } else Pill(b.label, primary = b.primary, modifier = f, onClick = act(b.go)) } }
            }
        }
    }
}

/** A long name cut in the middle of the string. */
@Deprecated("LAYOUT-06: cut in the layout (maxLines = 1, ellipsis) and show the full name on focus or a long press")
fun midCut(n: String, max: Int): String = if (n.length <= max) n else n.take(max / 2 - 1) + "…" + n.takeLast(max - max / 2)
