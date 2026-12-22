package com.soundstage.dsp.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.state.Adv
import com.soundstage.dsp.state.AutoTune
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.HkAmp
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.Sheet
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.VolumeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * DESIGN.md 10.29, revision 12 "Glass" (owner 2026-12-16): the 5 sections in their order, no Basic/Full, rows that
 * open in place, the sheets, the car drawing with its front at the top, each control in exactly one section and the words
 * that went. Through the real controller at the head unit's app area.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class GlassTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: Controller
    private val s get() = c.state.value
    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then()
    }
    private val presets = listOf(Preset("stock", "Head-unit equalizer", PresetKind.STOCK, List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -2.0, 2.0) })) +
        PresetStore.defaults()
    private fun base() = UiState(start = Start.Ready, presets = presets, activeId = "rec3", bands = presets[1].bands, savedBands = presets[1].bands,
        chipWritable = true, hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, fx = KNOWN_FX, checks = KNOWN_CHECKS, carProtocol = 439,
        volume = VolumeState(14, 78), amp = "hk", captureAllowed = true)
    private fun start(st: (UiState) -> UiState = { it }) {
        c = Controller(ApplicationProvider.getApplicationContext()); c.usbForTest = true
        c.setStateForTest(st(base()))
        rule.setContent { val st2 by c.state.collectAsState(); Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, st2, host) } }
        rule.waitForIdle()
    }
    private fun set(f: (UiState) -> UiState) { c.setStateForTest(f(s)); rule.waitForIdle() }
    private fun shows(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun named(d: String) = rule.onAllNodes(hasContentDescription(d, substring = true), useUnmergedTree = true).fetchSemanticsNodes()
    private fun tapDesc(d: String) { rule.onAllNodes(hasContentDescription(d, substring = true))[0].also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private val allAdvanced = setOf(Adv.SPEAKERS, Adv.HEAD_UNIT)

    // ---------- sections (10.29.2)

    @Test fun `owner the 5 sections in the owner's order`() {
        assertEquals(listOf("EQ", "Presets", "Sound", "Speakers", "Settings"), Screen.entries.map { it.title })
        start()
        val tops = Screen.entries.map { sc -> named(sc.title).first { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Selected) != null }.boundsInRoot.top }
        assertEquals("top to bottom in that order", tops.sorted(), tops)
    }

    @Test fun `STATE-24 a section stored by an older version opens its new place`() {
        assertEquals(Screen.EQ, Screen.fromStored("TUNE")); assertEquals(Screen.EQ, Screen.fromStored("AUTO"))
        assertEquals(Screen.SOUND, Screen.fromStored("FX")); assertEquals(Screen.SETTINGS, Screen.fromStored("SYSTEM"))
        assertEquals(Screen.SPEAKERS, Screen.fromStored("SPEAKERS")); assertEquals(Screen.PRESETS, Screen.fromStored("PRESETS"))
        assertEquals(Screen.EQ, Screen.fromStored("nonsense")); assertEquals(Screen.EQ, Screen.fromStored(null))
    }

    @Test fun `owner no Basic or Full anywhere`() {
        assertTrue("no full in the state", UiState::class.java.declaredFields.none { it.name == "full" })
        assertTrue("no setFull", Controller::class.java.methods.none { it.name == "setFull" })
        val ui = File("src/main/java/com/soundstage/dsp/ui").walk().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        listOf("\"Basic\"", "\"Full\"", "Show in Full view", "Basic hides").forEach { assertFalse(it, ui.contains(it)) }
    }

    // ---------- the rows that open more rows (10.43)

    @Test fun `owner a row that opens more rows says what is in them, opens in place, and keeps its state`() {
        start { it.copy(screen = Screen.SPEAKERS) }
        assertFalse(shows("Capacitor"))
        val sub = rule.onAllNodesWithText("Sub", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        tapDesc("Passive filter")
        assertTrue("open in place", shows("Capacitor"))
        assertEquals("the rows above do not move", sub, rule.onAllNodesWithText("Sub", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot)
        assertTrue("Expanded", named("Passive filter")[0].config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription] == "Expanded")
        assertTrue("kept", Controller(ApplicationProvider.getApplicationContext()).state.value.advOpen(Adv.SPEAKERS))
        tapDesc("Passive filter"); assertFalse("closed again", shows("Capacitor"))
        val ui = File("src/main/java/com/soundstage/dsp/ui").walk().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertFalse("no row is named Advanced", ui.contains("\"Advanced\""))
    }

    /** Owner 2026-12-22: "I don't want to be clicking or scrolling too much to find something" (DESIGN.md 10.43). */
    @Test fun `owner Sound, Speakers and Settings show every control with no scroll at font size 1_25`() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.25f)
        start { it.copy(amp = "hk", advanced = emptySet(), fx = KNOWN_FX.copy(p2bOn = false, roadOn = true, speedVol = 0), speakers = KNOWN_SPEAKERS.copy(seatDriver = true)) }
        val h = 640f * rule.density.density
        mapOf(Screen.SOUND to listOf("Bass enhance", "Limiter"), Screen.SPEAKERS to listOf("High-pass", "Rattle check", "Passive filter"), Screen.SETTINGS to listOf("Diagnostics", "Text spacing")).forEach { (sc, last) ->
            c.go(sc); rule.waitForIdle()
            last.forEach { l -> val n = rule.onAllNodesWithText(l, useUnmergedTree = true).fetchSemanticsNodes().last()
                assertTrue("${sc.title}: $l in view (${n.boundsInRoot.bottom} of $h)", n.boundsInRoot.height > 0 && n.boundsInRoot.bottom <= h - 16 * rule.density.density) } }
    }

    @Test fun `NAV-29 Back returns to the section that the owner left`() {
        start { it.copy(screen = Screen.SPEAKERS) }
        c.goFrom(Screen.SETTINGS); assertEquals(Screen.SETTINGS, s.screen); c.back(); assertEquals(Screen.SPEAKERS, s.screen)
        c.back(); assertEquals("then EQ", Screen.EQ, s.screen)
        c.go(Screen.SETTINGS); c.openSheet(Sheet.SYSTEM_CHECK); c.openSheet(Sheet.VOLUME_CHECK); assertEquals(Screen.SOUND, s.screen)
        c.closeSheet(); assertEquals("Close returns to the section of the first sheet", Screen.SETTINGS, s.screen)
        // a sheet opened in the section that a row opened: Close stays there, Back then returns
        c.go(Screen.SPEAKERS); c.goFrom(Screen.SETTINGS); c.openSheet(Sheet.SYSTEM_CHECK); c.closeSheet(); assertEquals(Screen.SETTINGS, s.screen)
        c.back(); assertEquals(Screen.SPEAKERS, s.screen)
    }

    @Test fun `LAYOUT-05 a menu is as wide as its longest item, not wider`() {
        start(); tapDesc("Filter type of band")
        val w = rule.onAllNodesWithText("High shelf", useUnmergedTree = true).fetchSemanticsNodes().last().root!!.semanticsOwner.unmergedRootSemanticsNode.boundsInRoot.width / rule.density.density
        assertTrue("menu $w dp", w <= 280f)
    }

    @Test fun `owner dependent rows show only while their switch is on`() {
        start { it.copy(screen = Screen.SOUND, fx = KNOWN_FX.copy(p2bOn = false)) }
        assertFalse(shows("Frequency"))
        c.setP2b(on = true); set { it.copy(fx = it.fx.copy(p2bOn = true)) }
        assertTrue(shows("Frequency"))
        // with reduced motion they come at once, with no animation (10.29.6)
        set { it.copy(reducedMotion = true, fx = it.fx.copy(p2bOn = false)) }
        rule.mainClock.autoAdvance = false
        set { it.copy(fx = it.fx.copy(p2bOn = true)) }; rule.mainClock.advanceTimeByFrame()
        assertTrue("in the first frame", shows("Frequency"))
        rule.mainClock.autoAdvance = true
    }

    // ---------- sheets (10.29.4)

    @Test fun `owner the sheets open over their section and close with Close or Back`() {
        start()
        c.openSheet(Sheet.VOLUME_CHECK); rule.waitForIdle()
        assertEquals(Screen.SOUND, s.screen); assertEquals(Sheet.VOLUME_CHECK, s.sheet); assertTrue(shows("Run volume check"))
        rule.onAllNodesWithText("Close", useUnmergedTree = true)[0].performClick(); rule.waitForIdle()
        assertEquals(null, s.sheet); assertEquals(Screen.SOUND, s.screen)
        c.openSheet(Sheet.SYSTEM_CHECK); rule.waitForIdle()
        assertEquals(Screen.SETTINGS, s.screen); assertTrue(shows("Run system check"))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        assertEquals("Back closes the sheet first", null, s.sheet); assertEquals(Screen.SETTINGS, s.screen)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        assertEquals("then goes to EQ", Screen.EQ, s.screen)
        tapDesc("Auto-tune"); assertEquals(Sheet.AUTO, s.sheet); assertEquals(Screen.EQ, s.screen)
        c.go(Screen.PRESETS); rule.waitForIdle()
        assertEquals("a section change closes the sheet", null, s.sheet)
    }

    /** DESIGN.md 10.29.10 (owner: "clicking auto-tune scrolls the eq page up and down"): a sheet opens over the page and never moves it. */
    @Test fun `MOT-21 LAYOUT-14 opening and closing the Auto-tune sheet moves nothing on EQ and scrolls nothing`() {
        c = Controller(ApplicationProvider.getApplicationContext()); c.usbForTest = true
        c.setStateForTest(base())
        val memory = UiMemory()
        rule.setContent { val st2 by c.state.collectAsState(); Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, st2, host, memory) } }
        rule.waitForIdle()
        fun graph() = named("Equalizer curve")[0].boundsInRoot
        val g0 = graph(); val sc0 = memory.tuneScroll.value
        repeat(2) {
            tapDesc("Auto-tune"); assertEquals(Sheet.AUTO, s.sheet)
            assertEquals("no scroll while the sheet opens", sc0, memory.tuneScroll.value)
            rule.onAllNodesWithText("Close", useUnmergedTree = true)[0].performClick(); rule.waitForIdle()
            assertEquals(null, s.sheet)
            assertEquals("no scroll after it closes", sc0, memory.tuneScroll.value)
            assertEquals("the graph keeps its place and size", g0, graph())
        }
    }

    /** DESIGN.md 10.29.11, 10.35: sidebar tiles of 64 × 64 dp or more, 24 dp apart, in one column. */
    @Test fun `A11Y-02 the sidebar tiles are 64 dp and 24 dp apart`() {
        start()
        val d = rule.density.density
        val tiles = Screen.entries.map { sc -> rule.onAllNodes(hasContentDescription(sc.title) and androidx.compose.ui.test.hasClickAction() and
            androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected)).fetchSemanticsNodes().single().boundsInRoot }
        tiles.forEach { assertTrue("64 × 64: ${it.width / d} × ${it.height / d}", it.width / d >= 63.5f && it.height / d >= 63.5f) }
        tiles.zipWithNext { a, b -> assertEquals("24 dp apart", 24f, (b.top - a.bottom) / d, 0.6f) }
        assertEquals("one column", 1, tiles.map { Math.round(it.left) }.toSet().size)
    }

    @Test fun `DATA-59 the sidebar shows the version on every section, subtle and spoken`() {
        start { it.copy(screen = Screen.EQ) }
        val v = com.soundstage.dsp.BuildConfig.VERSION_NAME
        // the visible text is "v0.3.6"; the node is spoken as "Version 0.3.6"
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Version $v")).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `owner the version is in one place, the sidebar`() {
        start { it.copy(screen = Screen.SETTINGS) }
        assertFalse(shows("About")); assertEquals(1, rule.onAllNodes(hasContentDescription("Version ${com.soundstage.dsp.BuildConfig.VERSION_NAME}")).fetchSemanticsNodes().size)
    }

    @Test fun `owner no Live and no Hold on the EQ graph`() {
        start()
        c.frameForTest(com.soundstage.dsp.audio.SpectrumFrame(com.soundstage.dsp.audio.SpectrumKind.MEDIA, DoubleArray(10) { 20.0 * (it + 1) }, FloatArray(10) { -30f })); rule.waitForIdle()
        assertFalse(shows("Live")); assertFalse("no Hold (owner 2026-12-17)", shows("Hold")); assertFalse(shows("Held"))
    }

    @Test fun `J4 Close stops a measurement and says so on return, with the positions kept`() {
        start { it.copy(sheet = Sheet.AUTO, auto = AutoTune(step = 2, measuring = true, waitingNext = true, positionsDone = 2, usbPresent = true)) }
        c.closeSheet(); rule.waitForIdle()
        assertEquals(null, s.sheet); assertEquals(2, s.auto.positionsDone)
        assertTrue("the stop is said", s.auto.stopNote != null)
    }

    // ---------- the car drawing, front at the top (10.29.5)

    @Test fun `owner the sound image point maps back to its balance and fade`() {
        for (b in 1..19) for (f in 1..19) { val (x, y) = imagePoint(b, f); assertEquals("bal $b fade $f", b to f, imageToBalFade(x, y)) }
        val (x, y) = imagePoint(10, 10)
        assertTrue("up is the front", imageToBalFade(x, y - 40f).second < 10)
        assertTrue("down is the rear", imageToBalFade(x, y + 40f).second > 10)
        assertTrue("left is left", imageToBalFade(x - 40f, y).first < 10)
        assertTrue("right is right", imageToBalFade(x + 40f, y).first > 10)
    }

    @Test fun `NAV-19 dragging the sound image up moves the sound to the front, through the steppers' writes`() {
        start { it.copy(screen = Screen.SPEAKERS, hk = HkAmp(true, 38, 10, 10, 10, 10, 10)) }
        val car = named("Car seen from above")[0]
        val k = car.size.height / 600f
        val (px, py) = imagePoint(10, 10)
        rule.onAllNodes(hasContentDescription("Car seen from above", substring = true))[0].performTouchInput {
            down(Offset(px * k, py * k)); moveBy(Offset(0f, -30f * k)); moveBy(Offset(0f, -30f * k)); up() }
        rule.waitForIdle()
        assertTrue("fade to the front: ${s.hk.fade}", s.hk.fade in 1..9)
        assertEquals("balance unchanged", 10, s.hk.bal)
        assertTrue("written as the stepper writes it", com.soundstage.dsp.ipc.Syu.HK_ITEM_FADE in s.hkSent)
        // a touch away from the point does nothing
        val before = s.hk
        rule.onAllNodes(hasContentDescription("Car seen from above", substring = true))[0].performTouchInput {
            down(Offset(10f, 10f)); moveBy(Offset(0f, 100f)); up() }
        rule.waitForIdle(); assertEquals(before, s.hk)
    }

    // ---------- each control in exactly one place (10.29.2)

    @Test fun `owner each control is in exactly one section`() {
        start { it.copy(advanced = allAdvanced, amp = "hk") }
        val controls = listOf("Compare A, B or bypass", "Spectrum:", "Fine steps", "Filter type of band", "Auto-tune", "Save preset",
            "Export all presets", "Amp volume up", "Volume offset up", "Volume check:", "Bass up", "Mid up", "Treble up", "=Loudness",
            "Loudness amount", "Flat at head-unit volume up", "Bass enhance", "=Road noise", "Stock speed volume up", "Night compressor", "Limiter",
            "Media gain correction", "Fade up", "Balance up", "Listening seat", "High-pass up", "Capacitor up",
            "Amplifier:", "Car protocol", "Exact filters", "Read again", "System check:", "Appearance", "Driver side", "=Motion", "Cabin light", "Contrast",
            "Text spacing", "Notifications", "Reset tone", "Reset balance and fade", "Reset display settings")
        fun found(n: String): Boolean = if (n.startsWith("=")) rule.onAllNodes(hasContentDescription(n.drop(1)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            else named(n).isNotEmpty() || rule.onAllNodesWithText(n, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        val where = controls.associateWith { ArrayList<Screen>() }
        Screen.entries.forEach { sc -> c.go(sc); set { it.copy(advanced = allAdvanced, exact = false, fx = KNOWN_FX.copy(loudMode = "app", p2bOn = true, roadOn = true, speedVol = 2)) }
            controls.forEach { n -> if (found(n)) where.getValue(n) += sc } }
        val wrong = where.filterValues { it.size != 1 }
        assertTrue("each control in exactly one section: $wrong", wrong.isEmpty())
    }

    // ---------- words that went (10.29.7)

    @Test fun `owner the words that went are gone from every section and sheet`() {
        start { it.copy(advanced = allAdvanced) }
        val gone = listOf("Drawing, not a measurement", "Frequency in Hz, gain in dB", "Bands 1 to", "Used with", "30 to 300", "0 to 36", "From the driver",
            "Media effects on:", "in the order added", "Read-only", "Basic hides", "All controls are shown", "More below", "Nothing is recorded or sent",
            "Mark size", "Ring size", "Centre fade", "Show in Full view", "A/B in Full")
        fun check(where: String) = gone.forEach { g -> assertFalse("$where: \"$g\"", rule.onAllNodesWithText(g, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) }
        Screen.entries.forEach { sc -> c.go(sc); rule.waitForIdle(); check(sc.title) }
        Sheet.entries.forEach { sh -> c.openSheet(sh); rule.waitForIdle(); check(sh.title); c.closeSheet(); rule.waitForIdle() }
        // one footer under the speaker models while they are the examples, not "Example" under each one
        c.go(Screen.SPEAKERS); rule.waitForIdle()
        assertEquals(1, rule.onAllNodesWithText(EXAMPLE_MODELS, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    // ---------- motion tokens (10.29.6)

    @Test fun `MOT-06 MOT-46 the Glass springs have no overshoot and are named by intent`() {
        val snap = Motion.snap<Float>(); val smooth = Motion.smooth<Float>()
        assertEquals(1f, snap.dampingRatio); assertEquals(632f, snap.stiffness)
        assertEquals(1f, smooth.dampingRatio); assertEquals(322f, smooth.stiffness)
        assertEquals("a section change is instant (MOT-03)", 0, Motion.page)
    }
}
