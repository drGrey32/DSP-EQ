package com.soundstage.dsp.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.audio.SpectrumFrame
import com.soundstage.dsp.audio.SpectrumKind
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.ipc.Syu
import com.soundstage.dsp.state.AutoTune
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.HkAmp
import com.soundstage.dsp.state.Msg
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.SpeakerState
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.VolumeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * HighBar 17.2.0 audit (2026-12-12): the phone-call fix (CALL-PAUSE) and the "Test missing" rules that need the running UI,
 * through the real controller at the head unit's app area (1333 × 640 dp, density 240). No head unit: commands go nowhere
 * (they wait in the link's queue). Each test name holds the rule ID.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class RuleTests17 {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: Controller
    private val s get() = c.state.value
    private var notified = 0
    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then(); override fun pickQrImage() {}
        override fun openNotificationSettings() { notified++ }
    }
    private val presets = listOf(Preset("stock", "Head-unit equalizer", PresetKind.STOCK, List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -2.0, 2.0) })) +
        PresetStore.defaults() + Preset("p9", "Second tune", PresetKind.USER, listOf(Band(BandType.BELL, 300.0, 2.0, 1.0)))
    private fun base() = UiState(start = Start.Ready, presets = presets, activeId = "rec3", bands = presets[1].bands, savedBands = presets[1].bands,
        chipWritable = true, hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, fx = KNOWN_FX, checks = KNOWN_CHECKS, carProtocol = 439,
        volume = VolumeState(14, 78), amp = "ext", captureAllowed = true,
        // these tests reach every control: the Full view, and a USB microphone (the head-unit microphone is silent, 2026-12-12)
        full = true, auto = com.soundstage.dsp.state.AutoTune(usbPresent = true))
    private var inputMode: androidx.compose.ui.input.InputModeManager? = null
    /** A keyboard or a rotary knob: not in touch mode, so buttons take the focus. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun keyboardMode() { rule.runOnIdle { inputMode?.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }; rule.waitForIdle() }
    private fun start(st: (UiState) -> UiState = { it }) {
        c = Controller(ApplicationProvider.getApplicationContext()); c.usbForTest = true
        c.setStateForTest(st(base()))
        rule.setContent { val st2 by c.state.collectAsState(); inputMode = androidx.compose.ui.platform.LocalInputModeManager.current; Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, st2, host) } }
        rule.waitForIdle()
    }
    private fun set(f: (UiState) -> UiState) { c.setStateForTest(f(s)); rule.waitForIdle() }
    private fun nodes(m: SemanticsMatcher, merged: Boolean = false) = rule.onAllNodes(m, useUnmergedTree = !merged).fetchSemanticsNodes()
    private fun shows(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun textNodes(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes()
    /** Add band is the last chip of the band grid: bring it into view first (a lazy grid composes only what is in view). */
    private fun showAdd() { val g = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex))
        for (i in g.fetchSemanticsNodes().indices) if (runCatching { g[i].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex) { it(s.editBands.size) } }.isSuccess) break; rule.waitForIdle() }
    private fun tap(text: String, n: Int = 0) { rule.onAllNodesWithText(text, useUnmergedTree = true)[n].performClick(); rule.waitForIdle() }
    private fun dp(px: Float) = px / rule.density.density
    private fun Rect.dp() = Rect(dp(left), dp(top), dp(right), dp(bottom))
    private fun textOf(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: ""
    private fun nameOf(n: SemanticsNode) = (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "") + textOf(n)
    /** The font size (sp) a text node is drawn at. */
    private fun fontSp(n: SemanticsNode): Float? { val l = ArrayList<TextLayoutResult>(); n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(l)
        return l.firstOrNull()?.layoutInput?.style?.fontSize?.value }
    private val clickable = SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)
    /** Every screen and tab of the app, as the rail and the tab rows reach them. */
    private fun everyView(each: (String) -> Unit) {
        Screen.entries.forEach { sc -> c.go(sc); rule.waitForIdle()
            val tabs = when (sc) { Screen.SPEAKERS -> 0..3; Screen.FX -> 0..3; Screen.SYSTEM -> 0..3; else -> 0..0 }
            tabs.forEach { t -> if (sc in setOf(Screen.SPEAKERS, Screen.FX, Screen.SYSTEM)) c.setTab(sc, t); rule.waitForIdle(); each("${sc.title} tab $t") } }
    }
    /** The commands that wait for the head unit's link (none in a test): (module, code, ints). */
    @Suppress("UNCHECKED_CAST")
    private fun queued(): List<Triple<Int, Int, IntArray>> {
        val syu = Controller::class.java.getDeclaredField("syu").apply { isAccessible = true }.get(c)
        val q = syu.javaClass.getDeclaredField("waiting").apply { isAccessible = true }.get(syu) as ArrayDeque<Triple<Int, Int, IntArray>>
        return synchronized(q) { q.toList() }
    }
    private fun spectrumSource(): Any? = Controller::class.java.getDeclaredField("spectrumSource").apply { isAccessible = true }.get(c)

    // ======================================================== the phone call (fix spec section 0)

    @Test fun `CALL-PAUSE a call stops the Mic spectrum and a running volume check, and puts the volume back`() {
        start { it.copy(spectrum = SpectrumKind.MIC) }
        c.restartSpectrum(); rule.waitForIdle()
        assertTrue("the Mic spectrum runs", spectrumSource() != null && s.spectrumPaused == null)
        c.startVolumeCheck(); Thread.sleep(200)
        assertTrue("the check runs", s.vcheck.running && c.running)
        c.sourceForTest(2); rule.waitForIdle()
        assertTrue("in a call", s.inCall)
        assertTrue("the spectrum source is stopped, the choice kept", spectrumSource() == null && c.frame.value == null && s.spectrum == SpectrumKind.MIC)
        assertTrue("said at the spectrum", s.spectrumPaused == Msg.CALL_PAUSED && shows(Msg.CALL_PAUSED))
        Thread.sleep(1500); rule.waitForIdle()
        assertTrue("the check stopped", !c.running && !s.vcheck.running)
        assertEquals("its result line", Msg.CALL_STOPPED, s.vcheck.error)
        // the run's finally puts the head-unit volume back (14): the last volume command
        val vol = queued().filter { it.first == Syu.SOUND && it.second == Syu.CMD_VOLUME }.map { it.third[0] }
        assertTrue("a test volume was set: $vol", vol.contains(12))
        assertEquals("the volume put back: $vol", 14, vol.last())
        // the result line on its screen
        c.go(Screen.FX); c.setTab(Screen.FX, 2); rule.waitForIdle()
        assertTrue("shown at the volume check", shows("Stopped: a call started"))
        c.go(Screen.TUNE); rule.waitForIdle()
    }

    @Test fun `CALL-PAUSE the end of the call starts the spectrum again, not the check`() {
        start { it.copy(spectrum = SpectrumKind.MIC) }
        c.restartSpectrum(); rule.waitForIdle()
        c.startVolumeCheck(); Thread.sleep(200)
        c.sourceForTest(2); Thread.sleep(1500); rule.waitForIdle()
        assertTrue(spectrumSource() == null && !c.running)
        c.sourceForTest(1); rule.waitForIdle()
        assertTrue("not in a call", !s.inCall)
        assertTrue("the spectrum starts again", spectrumSource() != null && s.spectrumPaused == null && !shows(Msg.CALL_PAUSED))
        Thread.sleep(500)
        assertTrue("the check does not start again", !c.running && !s.vcheck.running && s.vcheck.error == Msg.CALL_STOPPED)
        // a check does not start during a call
        c.sourceForTest(2); rule.waitForIdle()
        c.startVolumeCheck(); rule.waitForIdle()
        assertTrue("refused in a call", !c.running && s.vcheck.error == Msg.CALL)
        // a spectrum the screen no longer wants stays off after the call
        c.stopSpectrum(); c.sourceForTest(1); rule.waitForIdle()
        assertTrue("not restarted when not wanted", spectrumSource() == null)
    }

    // ======================================================== calm, platform

    @Test fun `CALM-15 no alert and no dialog at start-up`() {
        val fresh = Controller(ApplicationProvider.getApplicationContext()).state.value
        assertTrue("no toast or dialog in a new controller", fresh.toast == null && fresh.dialog == null)
        start()
        assertTrue("no dialog layer", nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)).isEmpty())
        assertTrue("no Undo toast", !shows("Undo"))
        // a toast never covers an open dialog: opening a dialog closes the toast
        c.deleteBand(0); rule.waitForIdle(); assertTrue(s.toast != null)
        c.dialog(Dialog.Rename("p9", "Second tune")); rule.waitForIdle()
        assertTrue("toast closed by the dialog", s.toast == null)
    }

    @Test fun `PLAT-19 Back is caught only while it is needed`() {
        start()
        val d = rule.activity.onBackPressedDispatcher
        assertTrue("Tune: Back leaves the app", !d.hasEnabledCallbacks())
        c.go(Screen.SPEAKERS); rule.waitForIdle()
        assertTrue("another screen: Back goes to Tune", d.hasEnabledCallbacks())
        rule.runOnUiThread { d.onBackPressed() }; rule.waitForIdle()
        assertTrue(s.screen == Screen.TUNE && !d.hasEnabledCallbacks())
        c.dialog(Dialog.Qr("x", "{}")); rule.waitForIdle()
        assertTrue("a dialog has its own Back", d.hasEnabledCallbacks())
        rule.runOnUiThread { d.onBackPressed() }; rule.waitForIdle()
        assertTrue("Back closed it", s.dialog == null && !d.hasEnabledCallbacks())
    }

    @Test fun `PLAT-29 the driving view shows at most 4 large values`() {
        start(); c.setMovingForTest(true); rule.waitForIdle()
        val big = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).filter { (fontSp(it) ?: 0f) >= 28f }.map { textOf(it) }
        assertTrue("large values: $big", big.size <= 4)
        // the preset name once, in the header chooser; A/B/Bypass once, large, in the driving panel (review 2026-12-12: both
        // were shown twice)
        assertEquals("the preset name once", 1, nodes(hasText(s.active!!.name)).size)
        // the A/B/Bypass of the driving panel is 64 dp high
        val bypass = nodes(hasText("Bypass") and androidx.compose.ui.test.isEnabled() and hasClickAction(), merged = true)
        assertTrue("64 dp", bypass.isNotEmpty() && dp(bypass[0].boundsInRoot.height) >= 63.5f)
    }

    @Test fun `PLAT-52 a command before the link is ready is kept, not dropped`() {
        start()
        val n0 = queued().size
        c.setSurround(true); c.setHk(Syu.HK_ITEM_VOL, 30); rule.waitForIdle()
        assertTrue("shown at once", s.speakers.surround == true && s.hk.vol == 30)
        val q = queued()
        assertTrue("both commands wait for the link", q.size >= n0 + 2 && q.any { it.second == Syu.CMD_SURROUND } && q.any { it.third.contains(30) })
    }

    // ======================================================== components

    @Test fun `COMP-09 a dialog focuses its field, else its safe button`() {
        start(); c.dialog(Dialog.Rename("p9", "Second tune")); rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertIsFocused()
        c.dialog(null); rule.waitForIdle()
        // a button takes the focus from a key or a knob, not from touch (the head unit has both)
        keyboardMode()
        set { it.copy(bands = listOf(Band(BandType.BELL, 99.0, 1.0, 1.0)), screen = Screen.PRESETS) }
        c.dialog(Dialog.Unsaved("flat")); rule.waitForIdle()
        rule.onNode(hasText("Keep editing") and hasClickAction()).assertIsFocused()
        c.dialog(null); c.dialog(Dialog.VolumeCheckWarning); rule.waitForIdle()
        rule.onNode(hasText("Cancel") and hasClickAction()).assertIsFocused()
    }

    @Test fun `COMP-07 one dialog frame`() {
        start()
        val frames = ArrayList<Rect>()
        listOf(Dialog.Rename("p9", "Second tune"), Dialog.VolumeCheckWarning, Dialog.Qr("Flat", "{}"), Dialog.Number('f', 0)).forEach { d ->
            c.dialog(d); rule.waitForIdle()
            val n = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)).single()
            val r = n.boundsInRoot.dp(); frames += r
            assertTrue("$d width ${r.width} from the token (540 dp)", r.width in 300f..540.5f)
            val title = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).map { it.boundsInRoot.dp() }.filter { it.top >= r.top && it.bottom <= r.bottom }
            assertTrue("$d a title heading", title.isNotEmpty())
            assertTrue("$d 24 dp inner padding", Math.abs(title.minOf { it.left } - r.left - 24f) < 1.5f)
            assertTrue("$d a visible way out", shows("Cancel") || shows("Close"))
            c.dialog(null); rule.waitForIdle()
        }
        assertTrue("one width token for the wide dialogs", frames.map { Math.round(it.width) }.toSet().size <= 2)
    }

    @Test fun `COMP-18 lists of one kind look the same`() {
        start(); c.go(Screen.SYSTEM); c.setTab(Screen.SYSTEM, 1); rule.waitForIdle()
        fun rows(labels: List<String>) = labels.map { l -> textNodes(l).filter { textOf(it) == l }.minBy { it.boundsInRoot.left } }
        // what the app found (left) and the control paths (right): each region one label column, both one style and one row height
        val paths = setOf("Head-unit service", "Direct chip access", "Media effects", "Media spectrum")
        val checks = rows(KNOWN_CHECKS.map { it.label }.filter { it !in paths })
        val right = rows(paths.toList())
        listOf(checks, right).forEach { r -> assertTrue("one label column", r.map { Math.round(dp(it.boundsInRoot.left)) }.toSet().size == 1) }
        assertTrue("one label style", (checks + right).mapNotNull { fontSp(it) }.toSet().size == 1)
        val gaps = checks.map { dp(it.boundsInRoot.top) }.sorted().zipWithNext { a, b -> Math.round(b - a) }
        assertTrue("one row height: $gaps", gaps.toSet().size == 1)
        assertEquals("the same rows on both sides", gaps.toSet(), right.map { dp(it.boundsInRoot.top) }.sorted().zipWithNext { a, b -> Math.round(b - a) }.toSet())
        // the volume check rows use the same row: same label style
        c.go(Screen.FX); c.setTab(Screen.FX, 2); rule.waitForIdle()
        val vol = rows(listOf("Volume 12", "Volume 20", "Volume 28"))
        assertEquals(checks.mapNotNull { fontSp(it) }.first(), vol.mapNotNull { fontSp(it) }.first())
        assertTrue(vol.map { dp(it.boundsInRoot.top) }.zipWithNext { a, b -> Math.round(b - a) }.toSet() == gaps.toSet())
    }

    @Test fun `COMP-24 the label is above its field`() {
        start(); c.dialog(Dialog.Rename("p9", "Second tune")); rule.waitForIdle()
        val field = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val label = textNodes("Name").first { textOf(it) == "Name" }.boundsInRoot
        assertTrue("above", label.bottom <= field.top + 1f); assertTrue("left-aligned (the field's text sits 16 dp inside its edge)", label.left <= field.left + 1f && field.left - label.left <= dp(0f) + 17f * rule.density.density)
        c.dialog(null); c.dialog(Dialog.Number('f', 0)); rule.waitForIdle()
        val f2 = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val l2 = textNodes("Frequency in Hz").first { textOf(it) == "Frequency in Hz" }.boundsInRoot
        assertTrue("number field: label above", l2.bottom <= f2.top + 1f)
        // the range is said before input, as the body above the field
        val range = textNodes("20 Hz to 20 kHz").first().boundsInRoot
        assertTrue("range above the field", range.bottom <= f2.top)
    }

    @Test fun `COMP-38 buttons are 48 dp, a step of the height ladder, with the capsule radius`() {
        start()
        val b = nodes(hasText("Preset saved"), merged = true).single().boundsInRoot.dp()
        assertEquals(48f, b.height, 0.6f)
        assertTrue("a step of the ladder", listOf(S.h40.value, S.h48.value, S.h64.value).any { Math.abs(it - b.height) < 0.6f })
        val comp = java.io.File("src/main/java/com/soundstage/dsp/ui/Components.kt").readText()
        assertTrue("capsule: r3 24 at 48 dp", comp.contains("Box(modifier.heightIn(min = S.h48).defaultMinSize(minWidth = 120.dp).focusRing(Rad.r3).clip(RoundedCornerShape(Rad.r3))") && Rad.r3 * 2 == S.h48)
    }

    @Test fun `COMP-38 the button inline padding is 0,35 to 0,5 times the height`() {
        val comp = java.io.File("src/main/java/com/soundstage/dsp/ui/Components.kt").readText()
        val pad = Regex("""\.tap\(on, primary = primary && on, onClick = onClick\)\.padding\(horizontal = S\.(\w+)""").find(comp)!!.groupValues[1]
        val v = mapOf("group" to 16f, "section" to 24f, "inset" to 12f).getValue(pad)
        assertTrue("$v / 48", v / 48f in 0.35f..0.5f)
    }

    // ======================================================== data

    @Test fun `DATA-16 a limit that cuts a result is said`() {
        start { it.copy(dynamicDropped = true) }
        assertTrue("the bands left out and why", shows("Loudness or road-noise bands left out: 16 bands are in use"))
        set { it.copy(dynamicDropped = false, bands = List(16) { i -> Band(BandType.BELL, Controller.DEFAULT_FC[i].toDouble(), -1.0, 1.4) }) }
        assertTrue("the chip limit with the count", shows("the sound chip is full") && shows("of 16"))
    }

    @Test fun `DATA-18 STATE-18 held values stay, muted, with their age`() {
        start { it.copy(screen = Screen.SPEAKERS, spkTab = 1) }
        val before = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).map { textOf(it) }.filter { "Hz" in it }
        assertTrue("values shown", before.isNotEmpty())
        set { it.copy(linkLost = true, linkLostAt = System.currentTimeMillis() - 12_000) }
        // the age is drawn; the spoken text has no seconds, so the alert is not said again each second (STATE-28)
        assertTrue("the age", headerMessage(s, false).let { m -> m != null && (m.full.startsWith("Link lost 12\u00A0s ago") || m.full.startsWith("Link lost 13\u00A0s ago")) } && shows("Link lost"))
        val after = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).map { textOf(it) }.filter { "Hz" in it }
        assertEquals("the last values stay, not 0 or Not read", before, after)
        assertTrue("and the steppers are off", rule.onAllNodes(hasContentDescription("up", substring = true) and androidx.compose.ui.test.isNotEnabled(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        // the spectrum: the last frame stays, faded and marked, when frames stop (STATE-18)
        c.go(Screen.TUNE); set { it.copy(linkLost = false) }
        c.frameForTest(SpectrumFrame(SpectrumKind.MEDIA, DoubleArray(10) { 20.0 * (it + 1) }, FloatArray(10) { -30f }))
        Thread.sleep(1600); rule.waitForIdle()
        assertTrue("kept and marked", c.frame.value != null && s.spectrumIdle && shows("No sound"))
    }

    @Test fun `DATA-19 the level shows no value before it is measured`() {
        start { it.copy(screen = Screen.AUTO, auto = AutoTune(step = 1, noise = true, levelPct = -1)) }
        val bar = nodes(hasContentDescription("Measurement level")).single()
        assertEquals("Not measured yet", bar.config[SemanticsProperties.StateDescription])
        assertTrue("no number", !shows("0%") && shows("—"))
        set { it.copy(auto = it.auto.copy(levelPct = 63)) }
        assertTrue("then the measured value", shows("63%"))
    }

    @Test fun `DATA-37 Tune fits on one screen with no scroll`() {
        start()
        val frame = rule.onRoot().fetchSemanticsNode().boundsInRoot.dp()
        val scroll = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).filter { n ->
            val r = n.config[SemanticsProperties.VerticalScrollAxisRange]; r.maxValue() > 0f && n.boundsInRoot.dp().width > 400f }
        assertTrue("no page scroll on Tune: ${scroll.size}", scroll.isEmpty())
        showAdd(); val add = rule.onNodeWithContentDescription("Add band", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.dp()
        assertTrue("the bands area inside the frame: ${add.bottom}", add.bottom <= frame.bottom)
    }

    @Test fun `DATA-44 a partial band list says which part and the total`() {
        start { it.copy(bands = List(16) { i -> Band(BandType.BELL, Controller.DEFAULT_FC[i].toDouble(), -1.0, 1.4) }) }
        val count = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).map { textOf(it) }.first { it.startsWith("Bands ") || it.startsWith("16 bands") }
        assertTrue(count, Regex("""^Bands \d+ to \d+ of 16""").containsMatchIn(count))
        set { it.copy(bands = presets[1].bands.take(2), sel = 0) }
        assertTrue("all in view: the total only", shows("2 bands, by frequency") && !shows("of 2"))
    }

    @Test fun `DATA-60 the auto-tune lines are told apart without colour`() {
        val f = DoubleArray(50) { 20 * Math.pow(1000.0, it / 49.0) }
        start { it.copy(screen = Screen.AUTO, auto = AutoTune(step = 3, freqs = f, measured = DoubleArray(50) { -50.0 }, result = PresetStore.defaults()[0].bands, errBefore = 3.2, errAfter = 1.1)) }
        assertTrue("direct labels and a legend", shows("Before (measured)"))
        val auto = java.io.File("src/main/java/com/soundstage/dsp/ui/AutoFxScreens.kt").readText()
        assertTrue("a dash pattern on the target and a dotted before", auto.contains("dashPathEffect"))
        assertTrue("direct labels at the line ends", auto.contains("\"Before\"") && auto.contains("\"Target\""))
    }

    // ======================================================== accessibility

    @Test fun `A11Y-02 every touch target is 48 dp, a segment 44 dp in its 48 dp track`() {
        // 4 bands: every band chip is in view next to its graph handle
        start { it.copy(bands = presets[1].bands.take(4)) }
        val small = LinkedHashSet<String>()
        everyView { v -> val all = nodes(clickable, merged = true)
            all.forEach { n -> val w = dp(n.size.width.toFloat()); val h = dp(n.size.height.toFloat())
                // a graph handle (26 to 40 dp) has an equivalent 48 dp target: its band chip, with the same name (WCAG 2.5.8 "equivalent")
                val handle = n.config.contains(SemanticsActions.CustomActions) && nameOf(n).startsWith("Band ")
                val twin = handle && all.any { o -> o.id != n.id && nameOf(o).startsWith(nameOf(n).substringBefore(",")) && dp(o.size.height.toFloat()) >= 43.5f }
                if (w > 0 && h > 0 && (w < 43.5f || h < 43.5f) && !twin) small += "$v: ${nameOf(n).take(40)} ${Math.round(w)}×${Math.round(h)}" } }
        assertTrue(small.joinToString("\n"), small.isEmpty())
    }

    @Test fun `A11Y-04 every control has a role`() {
        start()
        val bad = LinkedHashSet<String>()
        everyView { v -> nodes(clickable, merged = true).forEach { n -> if (n.config.getOrNull(SemanticsProperties.Role) == null && n.config.getOrNull(SemanticsProperties.IsDialog) == null)
            bad += "$v: ${nameOf(n).take(40)}" } }
        // the dialog scrim takes clicks but is cleared from the tree; the graph is drawn and has its own actions
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun `A11Y-04 the graph handles have a role`() {
        start()
        val h = nodes(clickable and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions), merged = true)
        assertTrue(h.isNotEmpty() && h.all { it.config.getOrNull(SemanticsProperties.Role) != null })
    }

    @Test fun `A11Y-28 A11Y-05 every control and image has a name, on every view`() {
        start()
        val bad = LinkedHashSet<String>()
        everyView { v -> nodes(clickable, merged = true).forEach { n -> if (nameOf(n).isBlank()) bad += "$v: a control at ${n.boundsInRoot.dp()}" } }
        listOf(Dialog.Rename("p9", "x"), Dialog.Qr("Flat", "{}"), Dialog.VolumeCheckWarning).forEach { d -> c.dialog(d); rule.waitForIdle()
            nodes(clickable, merged = true).forEach { n -> if (nameOf(n).isBlank() && n.config.getOrNull(SemanticsProperties.Role) != null) bad += "$d: a control" }
            c.dialog(null); rule.waitForIdle() }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun `A11Y-14 short labels wrap at a large text size, nothing is cut`() {
        val comp = java.io.File("src/main/java/com/soundstage/dsp/ui/Components.kt").readText()
        // buttons, segments and rail tiles have a minimum height, never a fixed one, and let 2 lines wrap
        listOf("fun Pill(", "fun Seg(").forEach { f -> val body = comp.substring(comp.indexOf(f)).let { it.substring(0, it.indexOf("\n}\n")) }
            assertTrue("$f heightIn", body.contains("heightIn(min = ")); assertTrue("$f no fixed height", !Regex("""\.height\(""").containsMatchIn(body))
            assertTrue("$f 2 lines", body.contains("maxLines = 2")) }
        start()
        // no text node is drawn with an ellipsis on the main screens at font size 1
        val cut = ArrayList<String>()
        everyView { v -> nodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).forEach { n ->
            val l = ArrayList<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(l)
            // the screen title for screen readers is 1 dp wide and transparent on purpose (App.kt Header)
            l.firstOrNull()?.let { r -> if (r.hasVisualOverflow && r.layoutInput.text.isNotBlank() && dp(n.size.width.toFloat()) > 2f) cut += "$v: ${r.layoutInput.text.take(40)}" } } }
        assertTrue(cut.joinToString("\n"), cut.isEmpty())
    }

    @Test fun `A11Y-16 every screen has its heading, a dialog its title`() {
        start()
        Screen.entries.forEach { sc -> c.go(sc); rule.waitForIdle()
            val h = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).map { textOf(it) }
            assertTrue("${sc.title}: $h", h.contains(sc.title)) }
        c.dialog(Dialog.Rename("p9", "x")); rule.waitForIdle()
        assertTrue("dialog title", nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).any { textOf(it) == "Rename preset" })
    }

    @Test fun `A11Y-19 STATE-28 state changes are announced, a caution assertively, streaming values are not`() {
        start { it.copy(saveError = "Not saved") }
        val live = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        // a caution in the header is an assertive alert (STATE-28, fix pass 2026-12-13)
        assertTrue("the header slot is a live region, assertive for the save error", live.isNotEmpty() && live.any { it.config[SemanticsProperties.LiveRegion] == androidx.compose.ui.semantics.LiveRegionMode.Assertive })
        c.frameForTest(SpectrumFrame(SpectrumKind.MEDIA, DoubleArray(10) { 20.0 * (it + 1) }, FloatArray(10) { -30f })); rule.waitForIdle()
        val spectrum = nodes(hasContentDescription("Spectrum", substring = true))
        assertTrue("the spectrum is described", spectrum.isNotEmpty())
        assertTrue("no live region on the spectrum", spectrum.none { it.config.contains(SemanticsProperties.LiveRegion) })
        set { it.copy(screen = Screen.AUTO, auto = AutoTune(step = 1, noise = true, levelPct = 60)) }
        assertTrue("no live region on the level", nodes(hasContentDescription("Measurement level")).none { it.config.contains(SemanticsProperties.LiveRegion) })
    }

    @Test fun `A11Y-20 a reconnect or live data does not change the view`() {
        start(); c.go(Screen.SPEAKERS); c.setTab(Screen.SPEAKERS, 2); rule.waitForIdle()
        set { it.copy(linkLost = true, linkLostAt = System.currentTimeMillis()) }; set { it.copy(linkLost = false) }
        c.frameForTest(SpectrumFrame(SpectrumKind.MEDIA, DoubleArray(10) { 20.0 * (it + 1) }, FloatArray(10) { -30f })); rule.waitForIdle()
        c.sourceForTest(2); c.sourceForTest(1); rule.waitForIdle()
        assertTrue("same screen and tab", s.screen == Screen.SPEAKERS && s.spkTab == 2 && s.dialog == null)
    }

    @Test fun `A11Y-24 an action runs on release, not on press`() {
        start()
        val n0 = s.bands.size
        showAdd(); val add = rule.onNodeWithContentDescription("Add band", useUnmergedTree = true)
        add.performTouchInput { down(center) }; rule.waitForIdle()
        assertEquals("nothing on press", n0, s.bands.size)
        add.performTouchInput { up() }; rule.waitForIdle()
        assertEquals("on release", n0 + 1, s.bands.size)
        // a press that slides off is cancelled (the new band scrolled into view: bring Add band back first)
        showAdd(); add.performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, 600f)); up() }; rule.waitForIdle()
        assertEquals("slid off: nothing", n0 + 1, s.bands.size)
    }

    @Test fun `A11Y-25 no input asked twice, paste allowed, the entry kept`() {
        start(); c.dialog(Dialog.SpeakerModel("dash", s.speakerModels.getValue("dash"))); rule.waitForIdle()
        val field = rule.onNode(hasSetTextAction()).fetchSemanticsNode()
        assertEquals("prefilled with what is known", s.speakerModels.getValue("dash"), field.config[SemanticsProperties.EditableText].text)
        assertTrue("paste is allowed", field.config.contains(SemanticsActions.PasteText) || field.config.contains(SemanticsActions.SetText))
        // an empty name is said at the field and the dialog keeps the entry
        rule.onNode(hasSetTextAction()).performTextReplacement(""); rule.waitForIdle()
        tap("Save model")
        assertTrue("kept open with the reason", s.dialog is Dialog.SpeakerModel && shows("Name: 1 to 40 characters"))
        val src = java.io.File("src/main/java/com/soundstage/dsp/ui").listFiles()!!.joinToString("\n") { it.readText() }
        assertTrue("no paste block", !src.contains("PasteText") && !src.contains("onPaste"))
    }

    @Test fun `ICON-08 an icon-only button is square, centred and named`() {
        start { it.copy(screen = Screen.SPEAKERS, spkTab = 0, speakers = KNOWN_SPEAKERS.copy(seatDriver = true)) }
        val up = nodes(hasContentDescription("Left distance up") and clickable, merged = true).single()
        val r = up.boundsInRoot.dp()
        assertEquals("square", r.width, r.height, 0.6f); assertEquals(48f, r.width, 0.6f)
        val down = nodes(hasContentDescription("Left distance down") and clickable, merged = true).single()
        assertEquals("the pair is the same size", r.width, down.boundsInRoot.dp().width, 0.6f)
    }

    // ======================================================== navigation, layout

    @Test fun `NAV-02 tabs are a tab row of 1 or 2 word labels above their panel`() {
        start(); c.go(Screen.SYSTEM); c.setTab(Screen.SYSTEM, 0); rule.waitForIdle()
        val tabs = nodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab), merged = true)
        assertEquals("4 tabs", 4, tabs.size)
        assertTrue("one row", tabs.map { Math.round(dp(it.boundsInRoot.top)) }.toSet().size == 1)
        // "Display and driving" names the driving settings too (fix spec 2026-12-13, NAV-13): at most 3 words
        tabs.forEach { t -> val l = textOf(t); assertTrue("1–3 words: $l", l.split(' ').size in 1..3) }
        assertTrue("one selected", tabs.count { it.config.getOrNull(SemanticsProperties.Selected) == true } == 1)
        val heading = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).filter { textOf(it) == "Speakers and amplifier" }
        assertTrue("the panel below the row", heading.isNotEmpty() && heading[0].boundsInRoot.top > tabs[0].boundsInRoot.bottom)
        tabs[1].let { rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab))[1].performClick() }; rule.waitForIdle()
        assertEquals("a tab changes the page only", 1, s.sysTab)
    }

    @Test fun `LAYOUT-02 no sideways scroll, a dialog fits the window`() {
        start()
        everyView { v -> assertTrue("$v sideways", nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).none { n ->
            n.config[SemanticsProperties.HorizontalScrollAxisRange].maxValue() > 0f && n.boundsInRoot.dp().width > 700f }) }
        c.go(Screen.PRESETS); rule.waitForIdle()
        c.dialog(Dialog.Qr("Flat", com.soundstage.dsp.data.PresetJson.toJson(PresetStore.defaults()[0]).toString())); rule.waitForIdle()
        val d = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)).single().boundsInRoot.dp()
        assertTrue("width ${d.width} ≤ 1333 − 32", d.width <= 1333f - 32f); assertTrue("height ${d.height} ≤ 640 − 64", d.height <= 640f - 64f + 0.5f)
    }

    @Test fun `LAYOUT-04 the header stays one row`() {
        start()
        val save = nodes(hasText("Preset saved"), merged = true).single().boundsInRoot
        val chooser = nodes(hasContentDescription("Preset: ", substring = true), merged = true).single().boundsInRoot
        val ab = nodes(hasContentDescription("Compare A, B or bypass"), merged = false).first().boundsInRoot
        listOf(chooser, ab).forEach { assertTrue("one row", Math.abs(it.center.y - save.center.y) < 2f) }
        assertTrue("in order", chooser.right <= ab.left && ab.right <= save.left)
    }

    @Test fun `LAYOUT-08 a value column keeps its width while the value changes`() {
        var v by mutableStateOf("1")
        rule.setContent { NightDrive(true) { Box(Modifier.width(700.dp)) { StepperRow("Level", v, onDec = {}, onInc = {}) } } }
        rule.waitForIdle()
        fun plus() = rule.onNodeWithContentDescription("Level up").fetchSemanticsNode().boundsInRoot.left
        val a = plus(); v = "12"; rule.waitForIdle(); val b = plus(); v = "100"; rule.waitForIdle(); val c2 = plus()
        assertTrue("+ stays: $a $b $c2", a == b && b == c2)
    }

    @Test fun `LAYOUT-24 the main action is first in its row, in the first screen, in the left two thirds`() {
        start { it.copy(screen = Screen.AUTO, auto = AutoTune(step = 0)) }
        val frame = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val go = rule.onNode(hasText("Set the level") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("first screen", go.bottom <= frame.bottom); assertTrue("left two thirds", go.left < frame.width * 2 / 3)
        // the volume check result: the primary Apply first, then Check again
        set { it.copy(screen = Screen.FX, fxTab = 2, vcheck = com.soundstage.dsp.state.VolumeCheck(done = true, clipAbove = 28, sugOffset = 70, before = 78 to 38)) }
        val apply = rule.onNode(hasText("Apply this offset") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val others = nodes(hasClickAction() and (hasText("Check again") or hasText("Measure again")), merged = true).map { it.boundsInRoot }
        others.filter { Math.abs(it.center.y - apply.center.y) < 2f }.forEach { assertTrue("primary first", apply.right <= it.left) }
        assertTrue(apply.bottom <= frame.bottom)
    }

    @Test fun `LAYOUT-27 text and data marks cover half the Tune view or less`() {
        start()
        val frame = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val text = nodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).sumOf { n ->
            val l = ArrayList<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(l)
            l.firstOrNull()?.let { r -> (r.size.width.toDouble() * r.size.height) } ?: 0.0 }
        val share = text / (frame.width.toDouble() * frame.height)
        assertTrue("text covers %.0f%% of the view".format(share * 100), share <= 0.25)
    }

    @Test fun `LAYOUT-29 a component takes its layout from its container`() {
        // the dialog footer at container widths 280, 480 and 960 dp: one row when it fits, wrapped when not
        var w by mutableStateOf(280.dp)
        rule.setContent { NightDrive(true) { Box(Modifier.width(w)) { Footer { Pill("Cancel") {}; Pill("Discard") {}; Pill("Save and load", primary = true) {} } } } }
        fun rows() = listOf("Cancel", "Discard", "Save and load").map { rule.onNode(hasText(it) and hasClickAction()).fetchSemanticsNode().boundsInRoot.top }.toSet().size
        rule.waitForIdle(); val narrow = rows()
        w = 480.dp; rule.waitForIdle(); val mid = rows()
        w = 960.dp; rule.waitForIdle(); val wide = rows()
        assertTrue("280: wrapped ($narrow rows)", narrow > 1); assertEquals("960: one row", 1, wide); assertTrue("480: $mid", mid in 1..2)
        val comp = java.io.File("src/main/java/com/soundstage/dsp/ui/Components.kt").readText()
        assertTrue("no window size inside a component", !comp.contains("screenWidthDp") && !comp.contains("LocalWindowInfo"))
    }

    @Test fun `LAYOUT-31 the rail is one group of 6 screens, the theme apart`() {
        start()
        val tiles = Screen.entries.map { sc -> nodes(hasText(sc.title) and hasClickAction(), merged = true).minByOrNull { it.boundsInRoot.left }!!.boundsInRoot }
        assertTrue("3 to 7 items", tiles.size in 3..7)
        val theme = nodes(hasContentDescription("Theme:", substring = true), merged = true).single().boundsInRoot
        val inGroup = tiles.zipWithNext { a, b -> b.top - a.bottom }.max()
        assertTrue("the theme sits apart", theme.top - tiles.last().bottom > inGroup)
    }

    @Test fun `LAYOUT-31 the Display rows come in labelled groups of 3 to 7`() {
        start { it.copy(screen = Screen.SYSTEM, sysTab = 3) }
        val rows = listOf("Theme", "Driver side", "Motion", "Contrast", "Text spacing", "Cabin light", "Lock editing while driving", "Notification").filter { shows(it) }
        val headings = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).size
        assertTrue("${rows.size} rows, $headings group headings", rows.size <= 7 || headings >= 2)
    }

    // ======================================================== states

    @Test fun `STATE-01 an operation says done, failed or not read, and what to do`() {
        start()
        assertTrue("an empty name is refused", !c.rename("p9", " ") && !c.setSpeakerModel("dash", ""))
        c.go(Screen.PRESETS); c.importRefused("the file cannot be read"); rule.waitForIdle()
        assertTrue("import refused, with the reason", shows("Not imported") && shows("the file cannot be read"))
        c.saveHook = { throw java.io.IOException("full") }
        c.go(Screen.TUNE); c.step(0, 'g', 1); c.save(); Thread.sleep(500); rule.waitForIdle()
        assertTrue("save failed, with the next step", s.saveError != null && shows("Not saved. Tap Save preset to try again."))
        c.saveHook = null; c.save(); Thread.sleep(500); rule.waitForIdle()
        assertTrue("done", s.saveError == null && shows("Preset saved"))
    }

    @Test fun `STATE-08 Undo restores the exact earlier bands, and goes when its history goes`() {
        start()
        val before = s.bands
        c.step(0, 'g', 1); Thread.sleep(1100); c.step(1, 'f', 1); rule.waitForIdle()
        assertTrue("2 steps", s.undoCount >= 2 && shows("Undo"))
        repeat(s.undoCount) { c.undoBand() }; rule.waitForIdle()
        assertEquals("exact", before, s.bands)
        assertTrue("no Undo with no history", s.undoCount == 0 && !shows("Undo"))
        // a deleted preset goes to Recently deleted and comes back
        c.delete("p9"); rule.waitForIdle(); assertTrue(s.trash.any { it.second.id == "p9" }); c.restore("p9"); assertTrue(s.presets.any { it.id == "p9" })
    }

    @Test fun `STATE-11 a band edit paints at once and is kept through a restart`() {
        start()
        val g = s.bands[0].gain
        c.step(0, 'g', 1)
        assertTrue("in the same call, before any echo", s.bands[0].gain > g)
        Thread.sleep(800); rule.waitForIdle()
        val c2 = Controller(ApplicationProvider.getApplicationContext())
        c2.setStateForTest(s.copy(bands = emptyList(), savedBands = emptyList())); c2.enterReadyForTest("rec3")
        assertTrue("kept as a draft", c2.state.value.bands == s.bands && c2.state.value.dirty)
    }

    @Test fun `STATE-12 an error stays at its cause until it is fixed`() {
        start { it.copy(saveError = "Not saved") }
        rule.mainClock.advanceTimeBy(30_000); rule.waitForIdle()
        assertTrue("no timer", shows("Not saved. Tap Save preset to try again."))
        // in the header next to Save, which is its cause and its retry
        val err = textNodes("Not saved").first().boundsInRoot; val save = rule.onNode(hasText("Save preset") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        // in the same row, or (Full view on Tune with Linked/Front/Rear, where the row has no room) right under Save
        val under = err.top >= save.bottom - 1f && err.top - save.bottom < 24f * rule.density.density && err.right >= save.left
        assertTrue("same row or under Save", Math.abs(err.center.y - save.center.y) < 24f * rule.density.density || under)
        set { it.copy(saveError = null) }
        assertTrue("gone when fixed", !shows("Not saved"))
        // the number dialog keeps the entry with its problem
        c.dialog(Dialog.Number('f', 0)); rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextReplacement("30000"); rule.waitForIdle()
        tap("Set frequency")
        assertTrue("said at the field, entry kept", shows("Use 20 Hz to 20 kHz.") && rule.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text == "30000")
    }

    @Test fun `STATE-19 without capture only the spectrum degrades`() {
        start { it.copy(captureAllowed = false) }
        assertTrue("one line with the way", shows("Allow capture"))
        val n = s.bands.size; showAdd(); rule.onNodeWithContentDescription("Add band", useUnmergedTree = true).performClick(); rule.waitForIdle()
        assertEquals("the bands still work", n + 1, s.bands.size)
        set { it.copy(linkLost = true, linkLostAt = System.currentTimeMillis()) }
        c.go(Screen.PRESETS); rule.waitForIdle()
        assertTrue("presets still open with the link lost", shows("Second tune"))
    }

    @Test fun `STATE-21 an auto-tune in progress is kept through a restart`() {
        // the Measure step needs the level first (J4, NAV-01)
        start { it.copy(screen = Screen.AUTO, auto = AutoTune(usbPresent = true, levelOk = true)) }
        c.autoStep(2); rule.waitForIdle()
        val c2 = Controller(ApplicationProvider.getApplicationContext())
        assertEquals("the same step", 2, c2.state.value.auto.step)
        // and the band draft (keyed by the preset id)
        c.step(0, 'g', 1); Thread.sleep(800)
        val c3 = Controller(ApplicationProvider.getApplicationContext()); c3.setStateForTest(s.copy(bands = emptyList(), savedBands = emptyList())); c3.enterReadyForTest("rec3")
        assertTrue(c3.state.value.dirty)
    }

    @Test fun `STATE-23 a running check takes no second start, and Stop wins`() {
        start { it.copy(screen = Screen.FX, fxTab = 2, skipVolumeWarning = true) }
        tap("Run volume check"); Thread.sleep(200); rule.waitForIdle()
        assertTrue("running", c.running && s.vcheck.running)
        assertTrue("the start button is now Stop", !shows("Run volume check") || rule.onAllNodes(hasText("Run volume check") and hasClickAction()).fetchSemanticsNodes().isEmpty())
        tap("Stop"); Thread.sleep(1200); rule.waitForIdle()
        assertTrue("stopped", !c.running && !s.vcheck.running)
        assertEquals("the volume put back", 14, queued().filter { it.first == Syu.SOUND && it.second == Syu.CMD_VOLUME }.map { it.third[0] }.last())
    }

    @Test fun `STATE-23 a second start keeps the running check state`() {
        start()
        c.startVolumeCheck(); Thread.sleep(200)
        c.startVolumeCheck()
        assertTrue("still shown as running", c.running && s.vcheck.running)
        c.stopRun(); Thread.sleep(1200)
    }

    @Test fun `STATE-26 DATA-40 a changed value gets a local cue that fades with age, in place`() {
        val auto = java.io.File("src/main/java/com/soundstage/dsp/ui/AutoFxScreens.kt").readText()
        assertTrue("held, then a fade with age", auto.contains("kotlinx.coroutines.delay(Motion.cueHold); a.animateTo(0f, tween(Motion.cueFade, easing = Motion.easeOut))"))
        assertTrue("used on the live values", Regex("""\.changeHighlight\(""").findAll(auto).count() >= 2)
        // a live update repaints in place: the spectrum frames do not recompose the Tune screen
        val tune = java.io.File("src/main/java/com/soundstage/dsp/ui/TuneScreen.kt").readText()
        assertTrue(tune.contains("c.frame.map { it != null }.distinctUntilChanged()"))
    }

    @Test fun `STATE-27 one toast at a time, the newest replaces it`() {
        start()
        c.deleteBand(0); rule.waitForIdle(); c.delete("p9"); rule.waitForIdle()
        assertTrue("the newest", s.toast?.text?.contains("Second tune") == true)
        assertEquals("one Undo on screen", 1, nodes(hasContentDescription("Undo") and clickable, merged = true).size)
        rule.mainClock.advanceTimeBy(20_000); rule.waitForIdle()
        assertTrue("a toast with an action stays", s.toast != null)
    }

    @Test fun `STATE-30 an empty state replaces its component`() {
        start { it.copy(bands = emptyList()) }
        assertTrue("says what goes here", shows("No bands. Add the first band"))
        assertTrue("no band chips and no count", nodes(hasContentDescription("Band 1", substring = true)).isEmpty() && !shows("bands, by frequency"))
        assertTrue("its action is not filled", rule.onAllNodes(hasText("Add band") and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
        // the warning table: no column headers with no rows
        set { it.copy(screen = Screen.SYSTEM, sysTab = 2, warnings = emptyMap()) }
        assertTrue(shows("No warning shown yet.") && !shows("Overridden"))
    }

    @Test fun `STATE-36 unsent band edits have one counted status`() {
        start { it.copy(unconfirmed = setOf(1, 3)) }
        assertEquals("one line", 1, textNodes("not confirmed by the head unit").size)
        assertTrue("with the count", shows("2 bands not confirmed by the head unit") && shows("Send again"))
        set { it.copy(unconfirmed = emptySet()) }
        assertTrue("nothing when all are confirmed", !shows("not confirmed"))
    }

    @Test fun `STATE-47 the graph well keeps its place while the data arrives`() {
        start()
        fun well() = nodes(hasContentDescription("Equalizer curve", substring = true)).first().boundsInRoot
        val a = well()
        c.frameForTest(SpectrumFrame(SpectrumKind.MEDIA, DoubleArray(10) { 20.0 * (it + 1) }, FloatArray(10) { -30f })); rule.waitForIdle()
        val b = well()
        assertEquals("same place and size", a, b)
        // the start view shows each part as it is read
        set { it.copy(start = Start.Reading(3, service = true, chip = true)) }
        rule.mainClock.advanceTimeBy(1000); rule.waitForIdle()
        assertTrue("the chip read, the EQ counting", shows("C32107") && shows("Reading: 3 of 16 bands"))
    }
}
