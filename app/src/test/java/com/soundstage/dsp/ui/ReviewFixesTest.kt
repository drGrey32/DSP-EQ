package com.soundstage.dsp.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.audio.SpectrumKind
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.state.Ab
import com.soundstage.dsp.state.AutoTune
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.HkAmp
import com.soundstage.dsp.state.Msg
import com.soundstage.dsp.state.Screen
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

/**
 * The fixes of the review of 2026-12-13 (owner: "find all the little oversights"): stale Undo, header and row moves, Save on
 * an unchanged read-only preset, 0 dB in one step, new band placement, rear bank changes, words. Each test name holds the rule ID.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class ReviewFixesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: Controller
    private val s get() = c.state.value
    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then()
    }
    private val presets = listOf(Preset("stock", "Head-unit equalizer", PresetKind.STOCK, List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -2.0, 2.0) })) +
        PresetStore.defaults() + Preset("p9", "Second tune", PresetKind.USER, listOf(Band(BandType.HIGH_SHELF, 9000.0, -2.0, 0.7)))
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
    private fun tap(text: String, n: Int = 0) { rule.onAllNodesWithText(text, useUnmergedTree = true)[n].also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun tapDesc(d: String) { rule.onAllNodes(hasContentDescription(d, substring = true))[0].also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun named(d: String) = rule.onAllNodes(hasContentDescription(d, substring = true)).fetchSemanticsNodes()

    private fun box(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
    private fun edit() = set { st -> st.copy(bands = st.bands.mapIndexed { i, b -> if (i == 0) b.copy(gain = b.gain + 1.0) else b }) }

    @Test fun `STATE-07 a band edit ends the header Undo, so it never wipes later edits`() {
        start()
        c.resetTone(); c.resetDisplay(); rule.waitForIdle(); assertTrue(s.toast != null)
        c.step(0, 'g', 1); rule.waitForIdle()
        assertEquals(null, s.toast)
    }

    @Test fun `NAV-43 on EQ with Front and Rear a toast in the toolbar does not move the graph`() {
        start { it.copy(amp = "ext") }
        val before = box("Linked")
        c.resetDisplay(); rule.waitForIdle(); assertTrue(shows("Display reset"))
        assertEquals(before, box("Linked"))
    }

    @Test fun `STATE-26 a caution held during a drag changes only when the drag ends`() {
        var v by mutableStateOf(false); var hold by mutableStateOf(true)
        rule.setContent { Text(if (frozenWhile(v, hold)) "shown" else "hidden") }
        v = true; rule.waitForIdle(); rule.onNodeWithText("hidden").assertExists()
        hold = false; rule.waitForIdle(); rule.onNodeWithText("shown").assertExists()
    }

    @Test fun `COMP-02 Save is off on a read-only preset with no changes, primary after an edit`() {
        start { it.copy(activeId = "stock", bands = presets[0].bands, savedBands = presets[0].bands) }
        assertTrue(shows("Save")); assertTrue(rule.onAllNodes(hasContentDescription("Save preset") and isEnabled()).fetchSemanticsNodes().isEmpty())
        edit()
        assertTrue(rule.onAllNodes(hasContentDescription("Save preset") and isEnabled()).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `STATE-07 Set to 0 dB in the gain entry, in one step with band Undo`() {
        start()
        val undo0 = s.undoCount
        c.dialog(Dialog.Number('g', 0)); rule.waitForIdle()
        tap("Set to 0\u00A0dB")
        assertEquals(0.0, s.editBands[0].gain, 0.0); assertEquals(null, s.dialog); assertEquals(undo0 + 1, s.undoCount)
    }

    @Test fun `NAV-43 Add band puts the new band in the widest free gap and selects it`() {
        start()
        val f = c.freeGapCentre(s.editBands.map { it.freq })
        assertEquals("140 to 900 Hz is the widest gap", Math.round(Math.sqrt(140.0 * 900.0)).toDouble(), f, 0.0)
        c.addBand(); rule.waitForIdle()
        val nb = s.editBands[s.sel]; assertEquals(f, nb.freq, 0.0); assertEquals(0.0, nb.gain, 0.0)
        c.addBand(); rule.waitForIdle()
        assertEquals("then 900 to 3500 Hz, and the new band is selected", Math.round(Math.sqrt(900.0 * 3500.0)).toDouble(), s.editBands[s.sel].freq, 0.0)
    }

    @Test fun `NAV-43 the spectrum source stays in its place while the spectrum is off`() {
        start { it.copy(spectrum = SpectrumKind.CHIP) }
        c.setSpectrum(SpectrumKind.OFF); rule.waitForIdle()
        assertTrue("the source is there", rule.onAllNodes(hasContentDescription("Spectrum:", substring = true)).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `STATE-02 a rear-bank edit and Linked on a split preset are changes`() {
        start { it.copy(amp = "ext") }
        assertFalse(s.dirty)
        c.setEqBank(linked = false, rear = true); rule.waitForIdle()
        assertFalse("a split with the same rear is no change", s.dirty)
        c.step(0, 'g', 1); rule.waitForIdle()
        assertTrue("a rear edit is a change", s.dirty)
        c.save(); rule.waitForIdle(); assertFalse(s.dirty)
        assertTrue(s.active?.rear != null)
        c.setEqBank(linked = true, rear = false); rule.waitForIdle()
        assertTrue("Linked on a preset saved with its own rear is a change", s.dirty)
    }

    @Test fun `STATE-07 Save and use of an auto-tune result asks first when the Tune has changes`() {
        start()
        edit()
        c.saveAs("Auto result", bands = listOf(Band(BandType.BELL, 100.0, 2.0, 1.0))); rule.waitForIdle()
        assertTrue(s.dialog is Dialog.Unsaved)
        assertTrue(s.presets.any { it.name == "Auto result" })
    }

    /** DESIGN.md 10.29.5: the amount shows only with App; the rows under it move with it, on the spring. */
    @Test fun `owner the loudness amount shows only with App`() {
        start { it.copy(screen = Screen.SOUND, fx = it.fx.copy(loudMode = "chip", chipLoudness = true)) }
        assertFalse(shows("Amount"))
        set { it.copy(fx = it.fx.copy(loudMode = "app", chipLoudness = false)) }
        assertTrue(shows("Amount"))
    }

    /** DESIGN.md 10.43: the media effects stand in their section; a switch that does nothing now is not there. */
    @Test fun `owner the media effects show with no extra tap, Media gain correction only while it does something`() {
        start { it.copy(screen = Screen.SOUND, exact = true, chipWritable = true, fx = it.fx.copy(compressor = true)) }
        assertTrue(shows("Night compressor") && shows("Limiter")); assertFalse(shows("Media gain correction"))
        set { it.copy(exact = false) }; assertTrue(shows("Media gain correction"))
    }

    @Test fun `STATE-09 Flat is read-only`() {
        assertTrue(PresetStore.defaults().first { it.id == "flat" }.readOnly)
    }

    @Test fun `TELL-67 Share of the preset in use with changes says it shares the saved version`() {
        start { it.copy(screen = Screen.PRESETS) }
        edit()
        tap("Share")
        assertTrue(shows("Shares the saved version. Save first to share the changes."))
    }

    @Test fun `CALM-29 and N more opens every caution`() {
        // "not confirmed" has its own reserved line now (J2): three cautions in the list
        start { it.copy(chipError = 2.0, dynamicDropped = true, chipWritable = false, exact = true) }
        assertTrue(shows("Show 1 more")); assertFalse(shows("Loudness or road-noise bands left out"))
        tap("Show 1 more")
        assertTrue(shows("Loudness or road-noise bands left out")); assertTrue(shows("Show fewer"))
    }

    @Test fun `NAV-23 the B hint stays until the next action`() {
        start { it }
        c.setAb(Ab.B); rule.waitForIdle(); assertTrue(s.bHint)
        rule.mainClock.advanceTimeBy(6000); Thread.sleep(300); rule.waitForIdle(); assertTrue("no timer", s.bHint)
        c.setAb(Ab.A); rule.waitForIdle(); assertFalse(s.bHint)
    }

    @Test fun `COMP-26 a notch keeps its width range of 2 to 20`() {
        assertTrue(numberProblem("1", 'q', BandType.NOTCH) != null); assertEquals(null, numberProblem("1", 'q', BandType.BELL))
        start { it.copy(bands = listOf(Band(BandType.NOTCH, 1000.0, 0.0, 2.0)), savedBands = it.bands) }
        c.step(0, 'q', -1); rule.waitForIdle()
        assertEquals(2.0, s.editBands[0].q, 0.0)
    }

    @Test fun `STATE-07 Check again stays next to Restore after an applied offset`() {
        start { it.copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.VOLUME_CHECK, vcheck = com.soundstage.dsp.state.VolumeCheck(done = true, applied = true, before = 78 to 100, beforeAt = 1L)) }
        assertTrue(shows("Restore")); assertTrue(shows("Check again"))
    }

    @Test fun `NAV-43 the band switch keeps its place when its word changes`() {
        start()
        val r = rule.onAllNodes(hasContentDescription("Switch band 1"))[0].fetchSemanticsNode().boundsInRoot
        c.toggleBand(0); rule.waitForIdle()
        assertEquals(r, rule.onAllNodes(hasContentDescription("Switch band 1"))[0].fetchSemanticsNode().boundsInRoot)
    }

    @Test fun `STATE-07 Undo of a deleted preset selects it again`() {
        start { it.copy(screen = Screen.PRESETS) }
        tap("Second tune")
        tapDesc("Delete “Second tune”")
        assertTrue(s.presets.none { it.id == "p9" })
        tap("Undo")
        assertEquals("p9", s.restored?.first)
        assertTrue("Rename is on again for the restored preset", rule.onAllNodes(hasText("Rename…") and isEnabled() and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
    }
}
