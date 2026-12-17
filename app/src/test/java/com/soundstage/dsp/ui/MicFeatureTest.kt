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
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.audio.MicMath
import com.soundstage.dsp.audio.Rta
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.state.AutoTune
import com.soundstage.dsp.state.CalMaker
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.HkAmp
import com.soundstage.dsp.state.Sheet
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.VolumeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** DESIGN.md 10.30: the microphone check and the calibration maker, as pages inside the Auto-tune sheet. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class MicFeatureTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: Controller
    private val s get() = c.state.value
    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then(); override fun pickQrImage() {}
        override fun shareCalibration(name: String, text: String) { shared = name to text }
    }
    private var shared: Pair<String, String>? = null
    private val f = Rta.freqs()
    private fun start(st: (UiState) -> UiState = { it }) {
        c = Controller(ApplicationProvider.getApplicationContext()); c.usbForTest = true
        c.setStateForTest(st(UiState(start = Start.Ready, presets = PresetStore.defaults(), activeId = "rec3", bands = PresetStore.defaults()[0].bands, savedBands = PresetStore.defaults()[0].bands,
            chipWritable = true, hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, fx = KNOWN_FX, checks = KNOWN_CHECKS, volume = VolumeState(14, 78),
            sheet = Sheet.AUTO, auto = AutoTune(usbPresent = true))))
        rule.setContent { val st2 by c.state.collectAsState(); Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, st2, host) } }
        rule.waitForIdle()
    }
    private fun shows(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    // the last match: the page behind a sheet is out of the merged tree, but its texts stay in the unmerged one
    private fun tap(t: String) { rule.onAllNodesWithText(t, useUnmergedTree = true).let { it[it.fetchSemanticsNodes().size - 1] }.also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun tapDesc(d: String) { rule.onAllNodes(hasContentDescription(d, substring = true))[0].also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun waitFor(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000
        while (!ok()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(50); rule.waitForIdle() } }

    @Test fun `the two rows open their pages inside the sheet, and Back returns`() {
        start()
        assertTrue(shows("Check microphone") && shows("Not checked") && shows("Make calibration file"))
        tapDesc("Check microphone"); assertEquals("check", s.autoPage); assertTrue(shows("Run check") && shows("Close the doors. Engine off.") && shows("Noise floor"))
        tap("Back"); assertNull(s.autoPage); assertEquals("still the sheet", Sheet.AUTO, s.sheet)
        tapDesc("Make calibration file"); assertEquals("calibration", s.autoPage); assertTrue(shows("Measure reference") && shows("Load reference file"))
        tap("Back"); assertNull(s.autoPage)
        // Close closes the sheet and its page
        c.openAutoPage("check"); c.closeSheet(); rule.waitForIdle(); assertNull(s.autoPage); assertNull(s.sheet)
    }

    @Test fun `run the check, see the verdict, and keep it over a restart`() {
        start()
        // a voice microphone: quiet room at −95, the test sound at −50 dB per column, steady, no clipping; no calibration
        c.micRecorderForTest = { _, sound -> DoubleArray(f.size) { if (sound) -50.0 else -95.0 } to (if (sound) -12.0 else -60.0) }
        c.openAutoPage("check"); rule.waitForIdle()
        tap("Run check"); waitFor("the run ends") { !s.micCheck.running && s.micCheck.result != null }
        val r = s.micCheck.result!!
        // Robolectric's input has no unprocessed path: the input path is the first problem; without it the verdict is "Good
        // for timing" (no calibration)
        assertEquals(MicMath.FILTERED, r.verdict.second)
        assertEquals(MicMath.GOOD_FOR_TIMING, r.copy(unprocessed = true).verdict.second)
        assertTrue(shows(MicMath.FILTERED) && shows("Check again") && shows("45\u00A0dB under the test sound") && shows("±0.0\u00A0dB"))
        assertEquals(r, Controller(ApplicationProvider.getApplicationContext()).state.value.micCheck.result)
        tap("Back"); assertTrue("the verdict on the step-1 row", shows(MicMath.FILTERED))
        // clipping and a noisy car: the first problem
        c.micRecorderForTest = { _, sound -> DoubleArray(f.size) { if (sound) -50.0 else -75.0 } to (if (sound) 0.0 else -60.0) }
        c.runMicCheck(); waitFor("the second run ends") { !s.micCheck.running && s.micCheck.result!!.at > r.at }
        assertEquals(MicMath.NOISY, s.micCheck.result!!.copy(unprocessed = true).verdict.second)
    }

    @Test fun `make a calibration file, save it as the calibration in use, Undo brings the earlier one back`() {
        start()
        c.micRecorderForTest = { _, sound -> DoubleArray(f.size) { if (sound) -40.0 else -100.0 } to -20.0 }
        c.openAutoPage("calibration"); rule.waitForIdle()
        tap("Measure reference"); waitFor("reference measured") { s.calMaker.step == 1 && !s.calMaker.measuring }
        c.micRecorderForTest = { _, sound -> DoubleArray(f.size) { (if (sound) -46.0 else -100.0) + if (f[it] < 150) -8.0 else 0.0 } to -20.0 }
        rule.waitForIdle(); tap("Measure your microphone"); waitFor("result") { s.calMaker.step == 2 && !s.calMaker.measuring }
        assertTrue(s.calMaker.result != null && s.calMaker.lo == 0 && s.calMaker.hi == f.lastIndex)
        assertTrue("same input name: the caution", shows("Same microphone as the reference?"))
        assertNull(s.auto.calibrationName)
        tap("Save calibration")
        val name = s.auto.calibrationName!!
        assertTrue(name.endsWith(".txt") && name.contains(" from ")); assertTrue(shows("Saved as"))
        tap("Share file"); assertEquals(name, shared?.first); assertTrue(shared!!.second.lines().size > 200)
        tap("Undo"); assertNull("the earlier calibration (none) is back", s.auto.calibrationName)
        // kept over a restart
        assertEquals(2, Controller(ApplicationProvider.getApplicationContext()).state.value.calMaker.step)
    }

    @Test fun `Review says the microphone is not calibrated while no calibration is loaded`() {
        start { it.copy(auto = it.auto.copy(step = 3, freqs = f, measured = DoubleArray(f.size) { -50.0 }, result = PresetStore.defaults()[0].bands, errBefore = 3.0, errAfter = 1.0)) }
        assertTrue(shows(MicMath.NOT_CALIBRATED))
        c.loadCalibration("UMIK-1.txt", (0 until 20).joinToString("\n") { "${20 + it * 1000} 0.0" }); rule.waitForIdle()
        assertFalse(shows(MicMath.NOT_CALIBRATED))
    }

    @Test fun `the reference file does not replace the calibration in use`() {
        start { it.copy(calMaker = CalMaker()) }
        c.setReferenceFile("ref.txt", (0 until 20).joinToString("\n") { "${20 + it * 1000} 1.0" })
        assertEquals("ref.txt", s.calMaker.refFile); assertNull(s.auto.calibrationName)
    }
}
