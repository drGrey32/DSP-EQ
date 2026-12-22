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
import com.soundstage.dsp.SimCar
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
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then()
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
        assertTrue(shows("Check microphone") && shows("Not checked") && shows("Calibration file"))
        tapDesc("Check microphone"); assertEquals("check", s.autoPage); assertTrue(shows("Run check") && shows("Close the doors, engine off.")); assertFalse("no empty rows before a run (STATE-16)", shows("Noise floor"))
        tap("Back"); assertNull(s.autoPage); assertEquals("still the sheet", Sheet.AUTO, s.sheet)
        tapDesc("Make calibration file"); assertEquals("calibration", s.autoPage); assertTrue(shows("Measure reference") && shows("Load reference file"))
        tap("Back"); assertNull(s.autoPage)
        // Close closes the sheet and its page
        c.openAutoPage("check"); c.closeSheet(); rule.waitForIdle(); assertNull(s.autoPage); assertNull(s.sheet)
    }

    @Test fun `run the check, see the verdict, and keep it over a restart`() {
        start()
        // a straight voice microphone in a quiet car; no calibration
        c.micRecorderForTest = { _, _ -> DoubleArray(f.size) { -100.0 } to -60.0 }
        c.sweepForTest = { slots, level, _ -> SimCar(noiseDbfs = -78.0).record(slots, level) }
        c.openAutoPage("check"); rule.waitForIdle()
        tap("Run check"); waitFor("the run ends") { !s.micCheck.running && s.micCheck.result != null }
        val r = s.micCheck.result!!
        assertTrue(r.verdict.second, r.verdict.second.startsWith("Trusted from ") && r.verdict.second.endsWith("kHz")); assertTrue(r.trustLo in 150.0..250.0 && r.trustHi in 4000.0..6000.0)
        assertTrue(shows(r.verdict.second) && shows("Check again") && shows("Level steps") && shows("20\u00A0dB down reads 20.0\u00A0dB") && shows("Distortion"))
        assertTrue("kept: ", Controller(ApplicationProvider.getApplicationContext()).also { it.usbForTest = true; it.usbNameForTest = c.usbNameForTest; it.refreshMics() }.state.value.micCheck.result == r)
        tap("Back"); assertTrue("the verdict on the step-1 row", shows(r.verdict.second))
        // a gain control in one input path: the check finds it, tries the other path, and keeps the better one for this microphone
        val first = com.soundstage.dsp.audio.Mic.unprocessed
        c.sweepForTest = { slots, level, _ -> SimCar(noiseDbfs = -78.0, agc = if (com.soundstage.dsp.audio.Mic.unprocessed == first) 0.4 else 0.0).record(slots, level) }
        c.runMicCheck(); waitFor("the second run ends") { !s.micCheck.running && s.micCheck.result!!.at > r.at }
        assertEquals("the other path", !first, s.micCheck.result!!.unprocessed); assertTrue(s.micCheck.result!!.verdict.second.startsWith("Trusted"))
        // both paths change the level: said, with what to do
        val at = s.micCheck.result!!.at
        c.sweepForTest = { slots, level, _ -> SimCar(noiseDbfs = -78.0, agc = 0.4).record(slots, level) }
        c.runMicCheck(); waitFor("the third run ends") { !s.micCheck.running && s.micCheck.result!!.at > at }
        assertEquals(MicMath.CHANGES_LEVEL, s.micCheck.result!!.verdict.second)
    }

    @Test fun `no test sound in the recording is said, not scored`() {
        start(); c.micRecorderForTest = { _, _ -> DoubleArray(f.size) { -100.0 } to -60.0 }; c.sweepForTest = { slots, level, _ -> SimCar(gainDb = -200.0).record(slots, level) }
        c.openAutoPage("check"); c.runMicCheck(); waitFor("the run ends") { !s.micCheck.running && s.micCheck.error != null }
        assertNull(s.micCheck.result); assertTrue(shows("does not hear the test sound"))
    }

    @Test fun `a phone recording is a second opinion for the microphone`() {
        start(); c.usbNameForTest = "LM1"; c.refreshMics(); c.openAutoPage("calibration"); rule.waitForIdle(); tap("Phone recording")
        assertTrue(s.calMaker.phone && shows("Play test sound") && shows("Open recording") && shows("Compressed"))
        c.micRecorderForTest = { _, _ -> DoubleArray(f.size) { -100.0 } to -60.0 }
        val car = listOf(com.soundstage.dsp.dsp.Band(com.soundstage.dsp.dsp.BandType.BELL, 100.0, 8.0, 1.0)); val lift = listOf(com.soundstage.dsp.dsp.Band(com.soundstage.dsp.dsp.BandType.BELL, 7000.0, 5.0, 1.0))
        // a phone with gain control is refused
        c.openPhoneRecording("Bad.m4a") { SimCar(car, car, agc = 0.4).record(com.soundstage.dsp.audio.Sweep.CHECK, com.soundstage.dsp.audio.Sweep.LEVEL_DBFS) }
        waitFor("refused") { !s.calMaker.measuring && s.calMaker.error != null }; assertEquals(com.soundstage.dsp.state.Msg.RECORDING_GAIN, s.calMaker.error); assertEquals(0, s.calMaker.step)
        c.openPhoneRecording("Recording 14.m4a") { SimCar(car, car, noiseDbfs = -78.0, gainDb = -20.0).record(com.soundstage.dsp.audio.Sweep.CHECK, com.soundstage.dsp.audio.Sweep.LEVEL_DBFS) }
        waitFor("read") { !s.calMaker.measuring && s.calMaker.step == 1 }; assertNull(s.calMaker.error)
        c.sweepForTest = { slots, level, _ -> SimCar(car, car, mic = lift, noiseDbfs = -78.0).record(slots, level) }
        c.measureCal(false); waitFor("result") { !s.calMaker.measuring && s.calMaker.step == 2 }
        val m = s.calMaker; assertEquals("half of the 5 dB", 2.5, m.result!![f.indices.minBy { Math.abs(f[it] - 7000) }], 0.4)
        assertTrue("the uncertainty goes with the file: ${f[m.lo]} to ${f[m.hi]}", f[m.lo] < 60 && f[m.hi] in 3500.0..8000.0); rule.waitForIdle(); assertTrue(shows("corrects half of the difference"))
        c.saveCalibration(); rule.waitForIdle(); assertEquals(s.auto.calibrationName, s.auto.calUsed)
        // the file belongs to the microphone it was made for
        c.usbNameForTest = "Other microphone"; c.refreshMics(); rule.waitForIdle(); assertNull(s.auto.calUsed); assertTrue(s.auto.calibrationOther != null)
        c.closeAutoPage(); rule.waitForIdle(); assertTrue(shows("Not used: this file belongs to"))
    }

    @Test fun `make a calibration file, save it as the calibration in use, Undo brings the earlier one back`() {
        start()
        c.micRecorderForTest = { _, _ -> DoubleArray(f.size) { -100.0 } to -20.0 }; c.sweepForTest = { slots, level, _ -> SimCar(noiseDbfs = -90.0).record(slots, level) }
        c.openAutoPage("calibration"); rule.waitForIdle()
        tap("Measure reference"); waitFor("reference measured") { s.calMaker.step == 1 && !s.calMaker.measuring }
        c.sweepForTest = { slots, level, _ -> SimCar(mic = listOf(com.soundstage.dsp.dsp.Band(com.soundstage.dsp.dsp.BandType.LOW_SHELF, 150.0, -8.0, 0.7)), noiseDbfs = -90.0).record(slots, level) }
        rule.waitForIdle(); tap("Measure your microphone"); waitFor("result") { s.calMaker.step == 2 && !s.calMaker.measuring }
        assertTrue(s.calMaker.result != null && s.calMaker.lo <= 4 && s.calMaker.hi >= f.lastIndex - 4); assertEquals(-8.0, s.calMaker.result!![f.indices.first { f[it] > 40 }], 0.5)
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

    @Test fun `Review says where the microphone is trusted, and a calibration widens it`() {
        val quiet = DoubleArray(f.size) { 0.3 }
        start { it.copy(auto = it.auto.copy(step = 3, freqs = f, raw = DoubleArray(f.size) { -50.0 }, measured = DoubleArray(f.size) { -50.0 }, sigma0 = quiet, place = quiet, sigma = com.soundstage.dsp.audio.Trust.total(f, quiet, null),
            effect = DoubleArray(f.size), result = PresetStore.defaults()[0].bands, errBefore = 3.0, errAfter = 1.0)) }
        val t = autoLimits(s.auto)!!; assertTrue(t, Regex("Corrected from (1[89]|20|21)0\u00A0Hz to (4.9|5|5.\\d)\u00A0kHz, where the microphone is trusted\\.").matches(t)); assertTrue(shows(t)); assertTrue(shows("Error after"))
        c.loadCalibration("UMIK-1.txt", (0 until 20).joinToString("\n") { "${20 + it * 1000} 0.0" }); rule.waitForIdle()
        // other bands than the measured ones: a prediction again, with the way to measure it
        assertTrue(shows("Corrected from 20\u00A0Hz to 20\u00A0kHz")); assertTrue(shows("Predicted after") && shows("Measure the result"))
    }

    @Test fun `STATE-07 a removed calibration file comes back with Undo`() {
        start(); c.loadCalibration("UMIK-1.txt", (0 until 20).joinToString("\n") { "${20 + it * 1000} 0.0" }); rule.waitForIdle()
        tapDesc("Remove calibration file"); assertNull(s.auto.calibrationName)
        s.toast!!.undo!!(); assertEquals("UMIK-1.txt", s.auto.calibrationName)
    }

    @Test fun `the reference file does not replace the calibration in use`() {
        start { it.copy(calMaker = CalMaker()) }
        c.setReferenceFile("ref.txt", (0 until 20).joinToString("\n") { "${20 + it * 1000} 1.0" })
        assertEquals("ref.txt", s.calMaker.refFile); assertNull(s.auto.calibrationName)
    }
}
