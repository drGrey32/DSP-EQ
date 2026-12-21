package com.soundstage.dsp.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.state.Ab
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.HkAmp
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.SpeakerState
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.VolumeState
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pushes every control of every screen through the real controller (no head unit: commands go nowhere) and checks
 * that the state changes as the label says. Collects all failures, then fails once with the full list.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class ControlsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val fails = ArrayList<String>()
    private lateinit var c: Controller
    private val s get() = c.state.value

    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then(); override fun pickQrImage() {}
        override fun locationAllowed() = located
    }
    /** Android allows location (the Host answer). */
    private var located = true

    private fun check(what: String, ok: Boolean) { if (!ok) fails += what }
    private fun tap(text: String, n: Int = 0) = try { rule.onAllNodesWithText(text, useUnmergedTree = true)[n].also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle(); true }
        catch (e: Throwable) { fails += "cannot push \"$text\": ${e.message?.lineSequence()?.first()}"; false }
    /** Add band is the last chip of the band grid: bring it into view first (a lazy grid composes only what is in view). */
    private fun showAdd() { val g = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex))
        for (i in g.fetchSemanticsNodes().indices) if (runCatching { g[i].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex) { it(s.editBands.size) } }.isSuccess) break; rule.waitForIdle() }
    private fun tapDesc(d: String) = try { rule.onNodeWithContentDescription(d, substring = true, useUnmergedTree = true).also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle(); true }
        catch (e: Throwable) { fails += "cannot push [$d]: ${e.message?.lineSequence()?.first()}"; false }
    /** A sidebar tile, by its spoken name (icons only, DESIGN.md 10.29.10). */
    private fun nav(name: String) = try { rule.onAllNodes(hasContentDescription(name) and androidx.compose.ui.test.hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))[0].performClick(); rule.waitForIdle(); true }
        catch (e: Throwable) { fails += "cannot open section $name: ${e.message?.lineSequence()?.first()}"; false }
    private fun shows(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** The input mode of the content: a test of keyboard focus sets Keyboard, as a key press on the head unit does. */
    private var inputMode: androidx.compose.ui.input.InputModeManager? = null
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun keyboardMode() { rule.runOnIdle { inputMode?.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }; rule.waitForIdle() }

    private fun start() {
        c = Controller(ApplicationProvider.getApplicationContext()); c.usbForTest = true
        val presets = listOf(Preset("stock", "Current head-unit EQ", PresetKind.STOCK, List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -2.0, 2.0) })) + PresetStore.defaults() +
            Preset("p9", "Second tune", PresetKind.USER, listOf(Band(BandType.BELL, 300.0, 2.0, 1.0)))
        c.setStateForTest(UiState(start = Start.Ready, presets = presets, activeId = "rec3", bands = presets[1].bands, savedBands = presets[1].bands,
            chipWritable = true, hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, fx = KNOWN_FX, carProtocol = 439, volume = VolumeState(14, 78), amp = "ext", auto = com.soundstage.dsp.state.AutoTune(usbPresent = true)))   // all controls (Full view); the HK amp mode is checked at the end
        rule.setContent { val st by c.state.collectAsState(); inputMode = androidx.compose.ui.platform.LocalInputModeManager.current; Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, st, host) } }
        rule.waitForIdle()
    }

    @Test fun everyControl() {
        start()
        // ---------- EQ
        val n0 = s.bands.size
        showAdd(); tapDesc("Add band"); check("Add band adds a band", s.bands.size == n0 + 1)
        tapDesc("Delete band"); check("Delete band removes a band", s.bands.size == n0)
        check("Delete band shows Undo", shows("Undo"))
        tap("Undo"); check("Undo restores the band", s.bands.size == n0 + 1)
        c.select(0); rule.waitForIdle()
        val g0 = s.bands[0].gain
        tapDesc("More gain"); check("Gain + raises gain", s.bands[0].gain > g0)
        tapDesc("Less gain"); check("Gain − lowers gain", s.bands[0].gain == g0)
        val f0 = s.bands[0].freq
        tapDesc("Higher frequency"); check("Frequency + raises", s.bands[0].freq > f0)
        val q0 = s.bands[0].q
        tapDesc("Narrower"); check("Q + raises", s.bands[0].q > q0)
        tapDesc("Fine steps"); check("Fine switch", s.fine)
        tapDesc("Band ${s.sel + 1} on"); check("Band on switch turns the band off", !s.editBands[s.sel].on)
        tapDesc("Band ${s.sel + 1} on")
        // the filter type is a pop-up button with its menu (DESIGN.md 10.29.4)
        tapDesc("Filter type of band"); tap("Low shelf"); check("Type Low shelf", s.editBands[s.sel].type == BandType.LOW_SHELF)
        tapDesc("Filter type of band"); tap("Bell"); check("Type Bell", s.editBands[s.sel].type == BandType.BELL)
        tap("Front"); check("EQ Front bank", !s.linked && !s.rear)
        tap("Rear"); check("EQ Rear bank", !s.linked && s.rear)
        tap("Linked"); check("EQ Linked", s.linked)
        tapDesc("Spectrum:"); tap("Off"); check("Spectrum Off", s.spectrum.name == "OFF")
        tapDesc("Spectrum:"); tap("Media"); check("Spectrum Media", s.spectrum.name == "MEDIA")
        tap("Bypass"); check("Bypass", s.ab == Ab.BYPASS); check("Bypass shows Back to A", shows("Back to A"))
        tap("Back to A"); check("Back to A", s.ab == Ab.A)
        tap("B"); check("Empty B says so in the toolbar", s.screen == Screen.EQ && s.bHint && shows("B is empty"))
        check("Save shows Save when changed", shows("Save"))
        tap("A")
        // ---------- Auto-tune: a sheet on EQ
        tap("Auto-tune"); check("Auto-tune opens its sheet", s.sheet == com.soundstage.dsp.state.Sheet.AUTO && s.screen == Screen.EQ)
        tap("Head-unit microphone"); check("Head-unit microphone", !s.auto.usbMic)
        // the result of the level check under the choice; with no permission the check has not run (TELL-67)
        check("Head-unit microphone shows its check result", shows("Not checked: the microphone is not allowed yet"))
        c.setStateForTest(s.copy(auto = s.auto.copy(intSilent = true))); rule.waitForIdle()
        check("a silent head-unit microphone shows its caution and the fix", shows(com.soundstage.dsp.state.Msg.MIC_INT_DEAD) && shows("Details"))
        c.setStateForTest(s.copy(auto = s.auto.copy(intSilent = false))); rule.waitForIdle()
        tap("Set the level"); check("Set the level", s.auto.step == 1)
        // the Measure step opens once the level was right (J4, NAV-01); the step's primary is in the sheet's bar
        c.setStateForTest(s.copy(auto = s.auto.copy(levelOk = true))); rule.waitForIdle()
        tap("Measure"); check("Measure", s.auto.step == 2)
        tap("Microphone"); check("Step back to 1", s.auto.step == 0)
        // the target curve is on Review, once there is a result (A11Y-32)
        val fq = DoubleArray(20) { 20 * Math.pow(1000.0, it / 19.0) }
        c.setStateForTest(s.copy(auto = s.auto.copy(step = 3, freqs = fq, measured = DoubleArray(20) { -50.0 }, result = PresetStore.defaults()[0].bands, errBefore = 3.2, errAfter = 1.1))); rule.waitForIdle()
        tap("Flat", rule.onAllNodesWithText("Flat", useUnmergedTree = true).fetchSemanticsNodes().size - 1); check("Target Flat", s.auto.target == "flat")
        tap("Close"); check("Close closes the sheet", s.sheet == null)
        // ---------- Presets
        nav("Presets"); check("Sidebar Presets", s.screen == Screen.PRESETS)
        tap("Second tune"); tap("Load to B"); check("Load to B", s.bId == "p9"); check("Load to B becomes On B", shows("On B"))
        nav("EQ"); tap("B"); check("B with a preset", s.ab == Ab.B); tap("A"); nav("Presets"); tap("Second tune")
        tap("Rename…"); check("Rename opens a dialog", s.dialog != null)
        try { rule.onAllNodes(hasSetTextAction())[0].performTextReplacement("Renamed tune"); rule.waitForIdle() } catch (e: Throwable) { fails += "rename input: ${e.message?.lineSequence()?.first()}" }
        tap("Rename preset", rule.onAllNodesWithText("Rename preset", useUnmergedTree = true).fetchSemanticsNodes().size - 1); check("Rename renames", s.presets.any { it.name == "Renamed tune" })
        tapDesc("Delete “Renamed tune”"); check("Delete preset", s.presets.none { it.id == "p9" }); tap("Undo"); check("Undo restores the preset", s.presets.any { it.id == "p9" })
        tap("Flat"); tap("Load"); check("Load with unsaved changes asks first", s.dialog != null)
        tap("Discard changes"); check("Discard and load", s.activeId == "flat")
        tap("Save a copy…"); check("Save a copy opens a dialog", s.dialog != null); tap("Cancel"); check("Cancel closes the dialog", s.dialog == null)
        tap("Share"); check("Share shows the QR dialog", s.dialog != null); tap("Close")
        tap("Import"); check("Import opens its menu", shows("QR image")); tap("File")
        // ---------- Speakers
        nav("Speakers"); check("Sidebar Speakers", s.screen == Screen.SPEAKERS)
        tap("Driver"); check("Driver seat", s.speakers.seatDriver); check("Driver seat turns the surround stage on", s.speakers.surround == true)
        val dl = s.speakers.distL; tapDesc("Left distance up"); check("Left distance +", s.speakers.distL == dl + 5)
        val hf = s.speakers.hpfFront; tapDesc("Front pair up"); check("Front high-pass +", s.speakers.hpfFront > hf)
        tapDesc("Head-unit sub output"); check("Sub output switch", s.speakers.subOn == true)
        tapDesc("Level up"); check("Sub level +", s.speakers.subLevel == 1)
        tapDesc("Installed speakers, advanced"); check("Speakers Advanced opens", s.advOpen(com.soundstage.dsp.state.Adv.SPEAKERS))
        tap("Front doors", rule.onAllNodesWithText("Front doors", useUnmergedTree = true).fetchSemanticsNodes().size - 1); check("Passive filter speaker", s.pfSel == "door")
        val cap = s.pf["door"]!!.cUf; tapDesc("Capacitor up"); check("Capacitor +", s.pf["door"]!!.cUf == cap + 1)
        // ---------- Sound
        nav("Sound"); check("Sidebar Sound", s.screen == Screen.SOUND)
        tap("App"); check("Loudness App", s.fx.loudMode == "app")
        val la = s.fx.loudAmt; tapDesc("Loudness amount up"); check("Loudness amount +", s.fx.loudAmt == la + 10)
        tapDesc("Bass enhance"); check("Bass enhance switch", s.fx.p2bOn == true)
        tapDesc("Road noise, advanced"); tapDesc("Stock speed volume up"); check("Stock speed volume + (Road noise, Advanced)", s.fx.speedVol == 1)
        org.robolectric.Shadows.shadowOf(rule.activity.application).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        tapDesc("Road-noise compensation"); check("Road noise switch", s.fx.roadOn)
        tapDesc("Volume check:"); check("Volume check opens its sheet", s.sheet == com.soundstage.dsp.state.Sheet.VOLUME_CHECK && shows("Run volume check"))
        // the check needs the USB microphone: chosen here, so the warning dialog comes (J7: else the need is said first)
        c.setMic(true); c.refreshMics(); rule.waitForIdle()
        tap("Run volume check"); check("Volume check asks first", s.dialog != null); tap("Cancel"); tap("Close")
        tapDesc("Media effects, advanced"); tapDesc("Night compressor"); check("Night compressor switch", s.fx.compressor)
        // ---------- Settings
        nav("Settings"); check("Sidebar Settings", s.screen == Screen.SETTINGS)
        tapDesc("Amplifier:"); tap("Other"); check("Amplifier choice", s.amp == "ext")
        check("Head unit shows Exact filters", shows("Exact filters"))
        tapDesc("System check:"); tap("Run system check"); check("System check asks first", s.dialog != null); tap("Cancel"); tap("Close")
        tap("Day"); check("Appearance Day", !s.night); tap("Right"); check("Driver side right", s.driverRight); tap("Left")
        tap("Night")
        // ---------- HK amp mode (owner test 2026-12-06): no Linked/Front/Rear, no rear high-pass, no sub output
        tapDesc("Amplifier:"); tap("Harman Kardon"); check("Amplifier HK", s.amp == "hk" && s.linked)
        nav("EQ"); check("No EQ mode with the HK amp", !shows("Front") && !shows("Rear"))
        nav("Speakers"); check("No sub output with the HK amp", !shows("Head-unit sub output"))
        val hu = s.speakers.hpfFront; tapDesc("Head-unit output up"); check("Head-unit high-pass +", s.speakers.hpfFront > hu && !shows("Rear pair"))
        val fade = s.hk.fade; tapDesc("Fade up"); check("HK fade + moves to the front (owner 2026-12-16)", s.hk.fade == fade - 1)
        val fade2 = s.hk.fade; tapDesc("Fade down"); check("HK fade − moves to the rear", s.hk.fade == fade2 + 1)
        nav("Sound"); val vol = s.hk.vol; tapDesc("Amp volume down"); check("HK volume − (Sound, Volume)", s.hk.vol == vol - 1)
        assertTrue("Controls that failed:\n" + fails.joinToString("\n"), fails.isEmpty())
    }

    /** Audit T2: unsaved edits survive a restart and come back as "changed". */
    @Test fun draftSurvivesRestart() {
        start()
        c.step(0, 'g', 1); Thread.sleep(800); rule.waitForIdle()
        val edited = s.bands
        val c2 = Controller(ApplicationProvider.getApplicationContext())
        c2.setStateForTest(s.copy(bands = emptyList(), savedBands = emptyList()))
        c2.enterReadyForTest("rec3")
        assertTrue("draft restored", c2.state.value.bands == edited && c2.state.value.dirty)
        c2.save(); Thread.sleep(300)
        val c3 = Controller(ApplicationProvider.getApplicationContext()); c3.setStateForTest(c2.state.value); c3.enterReadyForTest("rec3")
        assertTrue("no draft after Save", !c3.state.value.dirty)
    }

    /** Owner 2026-12-15: the preset on B and the preset in use stay after a restart (ACC off and on). */
    @Test fun bAndActiveSurviveRestart() {
        start()
        c.load(s.activeId); rule.waitForIdle()                 // a load stores the preset in use, as at each change of preset
        val pick = s.presets.firstOrNull { it.id != s.activeId && !it.readOnly } ?: s.presets.first { it.id != s.activeId }
        val other = pick.id
        c.loadToB(other); rule.waitForIdle()
        val active = s.activeId
        val c2 = Controller(ApplicationProvider.getApplicationContext())
        assertEquals("B after a restart", other, c2.state.value.bId)
        assertEquals("A after a restart", active, c2.state.value.activeId)
        if (!pick.readOnly) {
            c.delete(other); rule.waitForIdle()
            assertEquals("B is clear after its preset is deleted", null, Controller(ApplicationProvider.getApplicationContext()).state.value.bId)
        }
    }

    /** Owner 2026-12-21 (DESIGN.md 10.40): A and B never hold the same preset, and B keeps its preset. */
    @Test fun aAndBNeverHoldTheSamePreset() {
        start()
        val a = s.activeId
        c.loadToB(a); rule.waitForIdle()
        assertEquals("the preset on A cannot go to B", null, s.bId)
        val other = s.presets.first { it.id != a && !it.readOnly }.id
        c.loadToB(other); rule.waitForIdle(); assertEquals(other, s.bId)
        c.load(other); rule.waitForIdle()
        assertEquals("the preset on B cannot go to A", a, s.activeId)
        assertEquals("B keeps its preset", other, s.bId)
        val third = s.presets.first { it.id != a && it.id != other && !it.readOnly }.id
        c.load(third); rule.waitForIdle()
        assertEquals("another preset loads to A", third, s.activeId)
        assertEquals("B keeps its preset after A changes", other, s.bId)
        assertEquals("B keeps its preset after a restart", other, Controller(ApplicationProvider.getApplicationContext()).state.value.bId)
    }

    /** Owner 2026-12-15: the app starts again by itself after a boot, a quick boot and an app update. */
    @Test fun startActions() {
        val a = com.soundstage.dsp.service.BootReceiver.START_ACTIONS
        listOf("android.intent.action.BOOT_COMPLETED", "android.intent.action.QUICKBOOT_POWERON", "android.intent.action.MY_PACKAGE_REPLACED")
            .forEach { assertTrue(it, it in a) }
    }

    /** Owner 2026-12-15: Car setup, Head unit says how the app ended at ACC off, from Android's own record. */
    @Test fun startAfterAccRow() {
        val r = Controller.stopRow(10, 1_765_870_000_000L, "stop by sleep", 0L)
        assertTrue(r.value, r.value.startsWith("Force stop by the head unit at ") && r.value.contains("\u201Cstop by sleep\u201D") && r.mark == com.soundstage.dsp.state.Mark.CAUTION)
        assertEquals(com.soundstage.dsp.state.Mark.OK, Controller.stopRow(10, 1000L, null, 2000L).mark)
        assertEquals(com.soundstage.dsp.state.Mark.NONE, Controller.stopRow(null, 0L, null, 0L).mark)
        assertTrue(Controller.stopRow(2, 1000L, " ", 0L).value.endsWith("only when you open it."))
    }

    /** Audit T3: a failed write never shows "Saved". */
    @Test fun saveFailureKeepsSave() {
        start()
        c.saveHook = { throw java.io.IOException("full") }
        c.step(0, 'g', 1); rule.waitForIdle()
        c.save(); Thread.sleep(500); rule.waitForIdle()
        assertTrue("still dirty after a failed save", s.dirty)
        assertTrue("says why", s.saveError != null && shows("Not saved"))
    }

    /** Audit N1, N11: an unreadable file says so; a good file is named and selected. */
    @Test fun importFeedback() {
        start(); nav("Presets")
        c.importRefused("the file cannot be read or is larger than 1 MB"); rule.waitForIdle()
        assertTrue("refusal shown", shows("Not imported"))
        c.importJson(c.exportJson("p9")!!); rule.waitForIdle()
        assertTrue("import shown", shows("Imported") && s.importError == null)
    }

    /** Audit P5: no step from a value the chip has not reported. */
    @Test fun notReadGuard() {
        start(); c.setStateForTest(s.copy(fx = com.soundstage.dsp.state.FxState()))
        c.setSpeedVol(3); c.setP2b(gainF = 4, freq = 2)
        assertTrue("unchanged", s.fx.speedVol == -1 && s.fx.p2bGainF == -1 && s.fx.p2bFreq == -1)
    }

    /** Audit N5: Back goes to Tune first. */
    @Test fun backGoesToTune() {
        start(); nav("Speakers")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        assertTrue("on Tune", s.screen == Screen.EQ)
    }

    /** Audit P1: the Loudness segment shows what the chip reports, not the saved choice. */
    @Test fun loudnessFromChip() {
        start(); c.setStateForTest(s.copy(screen = Screen.SOUND, fx = KNOWN_FX.copy(chipLoudness = false, loudMode = "chip"))); rule.waitForIdle()
        val off = rule.onAllNodesWithText("Off", useUnmergedTree = true).fetchSemanticsNodes().any { n ->
            generateSequence(n) { it.parent }.any { it.config.getOrElse(SemanticsProperties.Selected) { false } } }
        assertTrue("Off selected from the chip report", off)
        c.setStateForTest(s.copy(fx = com.soundstage.dsp.state.FxState())); rule.waitForIdle()
        assertTrue("Not read before the chip answers", shows("Not read"))
    }

    /** Audit P3: the calibration file is named and can be removed. */
    @Test fun calibration() {
        start()
        c.loadCalibration("UMIK-1.txt", (0 until 20).joinToString("\n") { "${20 + it * 1000} ${it * 0.1}" })
        assertTrue("named", s.auto.calibrationName == "UMIK-1.txt")
        c.removeCalibration()
        assertTrue("removed", s.auto.calibrationName == null)
    }

    /** Audit P2: the delay shows the chip's value, and the target when it differs. */
    @Test fun delayTarget() {
        start(); c.setStateForTest(s.copy(screen = Screen.SPEAKERS, advanced = setOf(com.soundstage.dsp.state.Adv.TIME), speakers = KNOWN_SPEAKERS.copy(seatDriver = true, delays = mapOf(com.soundstage.dsp.ipc.Syu.CH_FL to 0, com.soundstage.dsp.ipc.Syu.CH_FR to 0))))
        rule.waitForIdle()
        assertTrue("target shown", shows("Target"))
        c.setStateForTest(s.copy(speakers = KNOWN_SPEAKERS.copy(delays = emptyMap()))); rule.waitForIdle()
        assertTrue("Not read without a readback", shows("Not read"))
    }

    /** Audit P13: "Applied" only after the head unit echoes the offset. */
    @Test fun applyWaitsForEcho() {
        start(); c.setStateForTest(s.copy(vcheck = com.soundstage.dsp.state.VolumeCheck(done = true, clipAbove = 28, sugOffset = 70, before = 78 to 38)))
        c.applyVolumeSuggestion()
        assertTrue("sending, not applied", s.vcheck.sending && !s.vcheck.applied)
    }

    /** Audit T1: a spectrum with no new frame for 1 s is cleared and marked, never left frozen. */
    @Test fun spectrumStale() {
        start()
        c.frameForTest(com.soundstage.dsp.audio.SpectrumFrame(com.soundstage.dsp.audio.SpectrumKind.MEDIA, DoubleArray(10) { 20.0 * (it + 1) }, FloatArray(10) { -30f }))
        assertTrue("frame shown", c.frame.value != null && !s.spectrumIdle)
        Thread.sleep(1600); rule.waitForIdle()
        assertTrue("kept, faded and marked (MOT-15)", c.frame.value != null && s.spectrumIdle && shows("No sound"))
    }

    /** Audit T4: "Send again" clears the marks and sends the bands again. */
    @Test fun sendAgain() {
        start(); c.setStateForTest(s.copy(unconfirmed = setOf(1))); rule.waitForIdle()
        assertTrue("line shown", shows("not confirmed"))
        tap("Send again")
        assertTrue("marks cleared", s.unconfirmed.isEmpty())
    }

    // ---------- HighBar 13.4.2 audit, pack 1 (tests name the rule they cover)

    @Test fun `DATA-07 a lost link turns the chip controls off`() {
        start(); c.setStateForTest(s.copy(screen = Screen.SPEAKERS, linkLost = true, linkLostAt = System.currentTimeMillis())); rule.waitForIdle()
        assertTrue("says so", shows("Link lost"))
        val hu = s.speakers.hpfFront; tap("High-pass"); tapDesc("Head-unit output up")
        assertTrue("no change", s.speakers.hpfFront == hu)
    }

    @Test fun `A11Y-26 Undo has no timer and a deleted preset can come back`() {
        start(); c.deleteBand(0); rule.waitForIdle(); Thread.sleep(1500)
        assertTrue("Undo still there", s.toast?.undo != null && shows("Undo"))
        tapDesc("Close"); assertTrue("closed", s.toast == null)
        c.delete("p9"); rule.waitForIdle()
        assertTrue("in Recently deleted", s.trash.any { it.second.id == "p9" } && s.presets.none { it.id == "p9" })
        c.restore("p9"); assertTrue("restored", s.presets.any { it.id == "p9" } && s.trash.isEmpty())
    }

    @Test fun `MOT-08 reduced motion in the app`() {
        start(); c.setMotion("reduced"); assertTrue(s.reducedMotion); c.setMotion("system")
    }

    @Test fun `PLAT-26 a refused microphone is said with the way back`() {
        start(); c.setStateForTest(s.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO)); c.micRefused(); rule.waitForIdle()
        assertTrue("first refusal", shows("Microphone not allowed") && shows("Ask again"))
        c.micRefused(); rule.waitForIdle()
        assertTrue("second refusal", shows("Open app settings"))
    }

    @Test fun `A11Y-18 the EQ curve is named with its content`() {
        start()
        val d = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Equalizer curve", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("summary with bands", d.isNotEmpty() && d[0].config[SemanticsProperties.ContentDescription][0].contains("Band 1"))
    }

    // ---------- pack 2

    @Test fun `COMP-59 a new filter type keeps Q and gain`() {
        start(); val b = s.bands[0]; c.setType(0, com.soundstage.dsp.dsp.BandType.LOW_SHELF)
        assertTrue(s.bands.first { it.freq == b.freq }.let { it.q == b.q && it.gain == b.gain })
    }

    @Test fun `COMP-27 an exact value from the number field`() {
        start(); c.setValue(0, 'g', 3.3); assertTrue(s.editBands.any { it.gain == 3.3 })
        c.setValue(0, 'g', 40.0); assertTrue("kept in range", s.editBands.none { it.gain > 12.0 })
    }

    @Test fun `COMP-25 an empty name is said at the field`() {
        start(); c.dialog(Dialog.Rename("p9", "")); rule.waitForIdle()
        tap("Rename preset", rule.onAllNodesWithText("Rename preset", useUnmergedTree = true).fetchSemanticsNodes().size - 1); assertTrue("dialog stays and says why", s.dialog != null && shows("Name: 1 to 40 characters"))
    }

    /** NAV-43: Delete is always shown, off for the preset in use; no reason line under it (DESIGN.md 10.29.7). */
    @Test fun `NAV-43 Delete is shown off for the preset in use`() {
        start(); nav("Presets"); rule.waitForIdle()
        assertTrue(shows("Delete preset")); assertTrue(!shows("cannot be deleted"))
        rule.onAllNodes(hasContentDescription("Delete “", substring = true))[0].assertIsNotEnabled()
    }

    @Test fun `STATE-39 the next position waits for the driver`() {
        start(); c.setStateForTest(s.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = s.auto.copy(step = 2, measuring = true, waitingNext = true, positionsDone = 2))); rule.waitForIdle()
        assertTrue(shows("Measure position 3")); c.nextPosition(); assertTrue(!s.auto.waitingNext)
    }

    @Test fun `CALM-03 the owner's Stop is a plain note`() {
        start(); c.setStateForTest(s.copy(screen = Screen.SETTINGS, sheet = com.soundstage.dsp.state.Sheet.SYSTEM_CHECK, acousticResult = "Stopped after 2 of 8 checks")); rule.waitForIdle()
        assertTrue(shows("Stopped after 2 of 8 checks"))
    }

    @Test fun `STATE-51 the offset needs a second tap`() {
        start(); c.setStateForTest(s.copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.VOLUME_CHECK, vcheck = com.soundstage.dsp.state.VolumeCheck(done = true, clipAbove = 28, sugOffset = 70, before = 78 to 38))); rule.waitForIdle()
        tap("Apply this offset"); assertTrue("not yet", !s.vcheck.sending && shows("Apply offset 70%?"))
        tap("Apply offset 70%?"); assertTrue("sent", s.vcheck.sending)
    }

    // ---------- pack 3 (HighBar 13.4.2 audit, test-missing rows)

    private fun allText(): List<String> = rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
        n.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } + n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() } +
            listOfNotNull(if (n.config.contains(SemanticsProperties.EditableText)) n.config[SemanticsProperties.EditableText].text else null, if (n.config.contains(SemanticsProperties.StateDescription)) n.config[SemanticsProperties.StateDescription] else null) }
    private fun button(text: String) = rule.onNode(hasText(text) and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNode().boundsInRoot

    @Test fun `TELL-49 no null, NaN or undefined in the text, also with empty names`() {
        start()
        c.setStateForTest(s.copy(presets = s.presets + Preset("e", "", PresetKind.USER, emptyList()), activeId = "e", bands = emptyList(), savedBands = emptyList(), bId = null))
        val bad = ArrayList<String>()
        fun look(where: String) { rule.waitForIdle(); allText().filter { t -> listOf("null", "NaN", "undefined").any { t.contains(it) } }.forEach { bad += "$where: $it" } }
        Screen.entries.forEach { c.go(it); look(it.title) }
        c.go(Screen.PRESETS); c.setStateForTest(s.copy(bands = listOf(Band()))); c.dialog(Dialog.Unsaved("rec3")); look("Unsaved")
        c.dialog(Dialog.Qr("", "{}")); look("QR")
        c.dialog(null); c.setStateForTest(s.copy(start = Start.Updated("a", "b", ""))); look("Updated")
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun `COMP-11 Back on a changed name asks once, then closes`() {
        start(); c.dialog(Dialog.Rename("p9", "Second tune")); rule.waitForIdle()
        rule.onAllNodes(hasSetTextAction())[0].performTextReplacement("New name"); rule.waitForIdle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        assertTrue("asks", s.dialog != null && shows("Discard the name?"))
        tap("Keep editing"); assertTrue("back to the name", s.dialog != null && !shows("Discard the name?") && shows("New name"))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle(); assertTrue("asks again on a new Back", shows("Discard the name?"))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        assertTrue("the second Back closes", s.dialog == null)
        c.dialog(Dialog.Rename("p9", "Second tune")); rule.waitForIdle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        assertTrue("an unchanged name closes at once", s.dialog == null)
    }

    @Test fun `COMP-08 one dialog footer, right-aligned, 8 dp apart, the primary last`() {
        start(); c.setStateForTest(s.copy(bands = listOf(Band()), screen = Screen.PRESETS)); c.dialog(Dialog.Unsaved("flat")); rule.waitForIdle()
        val keep = button("Keep editing"); val discard = button("Discard changes"); val save = button("Save and load")
        val gap = with(rule.density) { 8.dp.toPx() }
        assertTrue("one row", keep.top == discard.top && discard.top == save.top)
        assertTrue("secondary first, primary last", keep.left < discard.left && discard.left < save.left)
        assertTrue("8 dp apart", kotlin.math.abs(discard.left - keep.right - gap) < 1.5f && kotlin.math.abs(save.left - discard.right - gap) < 1.5f)
        val title = rule.onNodeWithText("Unsaved changes").fetchSemanticsNode().boundsInRoot
        assertTrue("right-aligned in the dialog", save.right > title.left + with(rule.density) { 400.dp.toPx() })
    }

    @Test fun `COMP-39 footer buttons share one width of 2,5 times their height or more`() {
        start(); c.dialog(Dialog.VolumeCheckWarning); rule.waitForIdle()
        val cancel = button("Cancel"); val go = button("Start volume check")
        assertTrue("one width", kotlin.math.abs(cancel.width - go.width) < 1.5f)
        assertTrue("2.5 × height", cancel.width >= 2.5f * cancel.height - 1f)
    }

    @Test fun `COMP-41 Save keeps its width while saving`() {
        start(); c.step(0, 'g', 1); rule.waitForIdle()
        val w0 = button("Save").width
        val gate = java.util.concurrent.CountDownLatch(1)
        c.saveHook = { gate.await(5, java.util.concurrent.TimeUnit.SECONDS) }
        c.save(); rule.waitForIdle()
        val w1 = button("Saving").width
        gate.countDown(); Thread.sleep(300); rule.waitForIdle()
        assertTrue("same width: $w0, $w1", kotlin.math.abs(w0 - w1) < 1.5f)
    }

    @Test fun `STATE-02 Saving until the write ends, then Saved`() {
        start(); c.step(0, 'g', 1); rule.waitForIdle()
        val gate = java.util.concurrent.CountDownLatch(1)
        c.saveHook = { gate.await(5, java.util.concurrent.TimeUnit.SECONDS) }
        c.save(); rule.waitForIdle()
        assertTrue("Saving while the write runs", s.saving && shows("Saving"))
        gate.countDown(); Thread.sleep(300); rule.waitForIdle()
        assertTrue("Save, off, after it", !s.saving && !shows("Saving") && rule.onAllNodes(hasContentDescription("Save preset") and androidx.compose.ui.test.isEnabled()).fetchSemanticsNodes().isEmpty())
    }

    @Test fun `STATE-03 a quick read shows no loading line, a slow one shows it for 500 ms or more`() {
        start(); rule.mainClock.autoAdvance = false
        c.setStateForTest(s.copy(screen = Screen.SETTINGS, checks = emptyList())); rule.mainClock.advanceTimeBy(200)
        assertTrue("not before 500 ms", !shows("Reading the head unit"))
        c.setStateForTest(s.copy(checks = KNOWN_CHECKS)); rule.mainClock.advanceTimeBy(1000)
        assertTrue("a quick read never shows it", !shows("Reading the head unit"))
        c.setStateForTest(s.copy(checks = emptyList())); rule.mainClock.advanceTimeBy(700)
        assertTrue("a slow read shows it", shows("Reading the head unit"))
        c.setStateForTest(s.copy(checks = KNOWN_CHECKS)); rule.mainClock.advanceTimeBy(200)
        assertTrue("kept for the minimum time", shows("Reading the head unit"))
        rule.mainClock.advanceTimeBy(800)
        assertTrue("then gone", !shows("Reading the head unit"))
        rule.mainClock.autoAdvance = true
    }

    @Test fun `STATE-16 no bands says so and gives a labelled Add band`() {
        start(); c.setStateForTest(s.copy(bands = emptyList())); rule.waitForIdle()
        assertTrue("says what goes here", shows("No bands. Add the first band"))
        tap("Add band"); assertTrue("the one action fills it", s.bands.size == 1)
    }

    @Test fun `STATE-20 the system check ends on a count and one next step`() {
        val rows = List(6) { com.soundstage.dsp.state.CheckRow("Check $it", "Fine", com.soundstage.dsp.state.Mark.OK) } +
            com.soundstage.dsp.state.CheckRow("Delay calibration", "No clicks heard", com.soundstage.dsp.state.Mark.CAUTION) +
            com.soundstage.dsp.state.CheckRow("EQ model check", "Off by 2 dB", com.soundstage.dsp.state.Mark.CAUTION)
        val (head, next) = Controller.checkSummary(rows)
        assertTrue(head, head == "6 of 8 pass, 2 need attention"); assertTrue("$next", next != null && next.contains("check 7"))
        start(); c.setStateForTest(s.copy(screen = Screen.SETTINGS, sheet = com.soundstage.dsp.state.Sheet.SYSTEM_CHECK, acoustic = rows, acousticResult = "Measured with the USB microphone at the driver’s head.")); rule.waitForIdle()
        assertTrue("shown at the end of the run", shows("6 of 8 pass, 2 need attention") && shows("Next: look at check 7"))
    }

    @Test fun `STATE-24 the section, its open Advanced rows and the selected band come back after a restart`() {
        start(); c.go(Screen.SPEAKERS); c.setAdvanced(com.soundstage.dsp.state.Adv.TIME, true); c.select(3)
        val c2 = Controller(ApplicationProvider.getApplicationContext())
        assertTrue("section and Advanced", c2.state.value.screen == Screen.SPEAKERS && c2.state.value.advOpen(com.soundstage.dsp.state.Adv.TIME))
        c2.setStateForTest(c2.state.value.copy(presets = s.presets)); c2.enterReadyForTest("rec3")
        assertTrue("selected band", c2.state.value.sel == 3)
    }

    @Test fun `CALM-07 a caution ends with its condition, not on a timer`() {
        start(); c.setStateForTest(s.copy(linkLost = true, linkLostAt = System.currentTimeMillis() - 90_000)); rule.waitForIdle()
        assertTrue("stays while the link is lost", shows("Link lost"))
        c.setStateForTest(s.copy(linkLost = false)); rule.waitForIdle()
        assertTrue("ends when the link is back", !shows("Link lost"))
    }

    @Test fun `CALM-10 a check that is not to be asked again starts at once, with a caution chip`() {
        start(); c.setStateForTest(s.copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.VOLUME_CHECK, volume = VolumeState(-1, 78))); rule.waitForIdle()
        tap("Run volume check"); assertTrue("asked the first time", s.dialog == Dialog.VolumeCheckWarning)
        tapDesc("Do not ask again for this check"); tap("Start volume check")
        assertTrue("started (refused here: the volume is not known)", s.dialog == null && s.vcheck.error != null)
        val c2 = Controller(ApplicationProvider.getApplicationContext())
        assertTrue("stored", c2.state.value.skipVolumeWarning)
        c.setStateForTest(s.copy(vcheck = com.soundstage.dsp.state.VolumeCheck())); rule.waitForIdle()
        assertTrue("a chip at the button", shows("Sound source does not come back"))
        tap("Run volume check"); assertTrue("not asked again", s.dialog == null && s.vcheck.error != null)
    }

    @Test fun `ETHIC-20 no sound or measurement starts without a user action`() {
        start()
        Screen.entries.forEach { sc -> c.go(sc); rule.waitForIdle()
            assertTrue("$sc", !c.running && !s.auto.noise && !s.auto.measuring && !s.acousticRunning && !s.vcheck.running) }
        // a sheet that opens starts nothing either (DESIGN.md 10.29.4)
        com.soundstage.dsp.state.Sheet.entries.forEach { sh -> c.openSheet(sh); rule.waitForIdle()
            assertTrue("$sh", !c.running && !s.auto.noise && !s.auto.measuring && !s.acousticRunning && !s.vcheck.running); c.closeSheet(); rule.waitForIdle() }
    }

    /** DESIGN.md 10.29.10 (ICON-27 deviation): icons only; each tile is named, the toolbar title names the section. */
    @Test fun `NAV-06 the sidebar shows every main section as a named icon tile`() {
        start()
        Screen.entries.forEach { sc ->
            assertTrue(sc.title, rule.onAllNodes(hasContentDescription(sc.title) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).fetchSemanticsNodes().size == 1 && sc.title.split(' ').size <= 2) }
        assertTrue("no app name in the sidebar", rule.onAllNodesWithText("Soundstage", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        nav("Sound"); assertTrue("the toolbar title names the section", rule.onAllNodesWithText("Sound", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals("five sections in the owner's order (DESIGN.md 10.29.2)", listOf("EQ", "Presets", "Sound", "Speakers", "Settings"), Screen.entries.map { it.title })
    }

    // ---------- HighBar 13.4.2 audit, pack 4

    private fun described(d: String) = rule.onAllNodes(hasContentDescription(d, substring = true), useUnmergedTree = true).fetchSemanticsNodes()

    @Test fun `A11Y-18 the result, spectrum and passive-filter plots are named with their content`() {
        start()
        c.frameForTest(com.soundstage.dsp.audio.SpectrumFrame(com.soundstage.dsp.audio.SpectrumKind.MEDIA, DoubleArray(10) { 20.0 * (it + 1) }, FloatArray(10) { if (it == 4) -12f else -40f }))
        rule.waitForIdle()
        assertTrue("spectrum", described("Spectrum, media").any { it.config[SemanticsProperties.ContentDescription][0].contains("loudest at 100\u00A0Hz") })
        val f = DoubleArray(50) { 20 * Math.pow(1000.0, it / 49.0) }
        c.setStateForTest(s.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(step = 3, freqs = f, measured = DoubleArray(50) { -50.0 }, result = PresetStore.defaults()[0].bands, errBefore = 3.2, errAfter = 1.1)))
        rule.waitForIdle()
        assertTrue("result", described("Auto-tune result").any { val d = it.config[SemanticsProperties.ContentDescription][0]; d.contains("±3.2") && d.contains("Band 1") })
        c.setStateForTest(s.copy(sheet = null, screen = Screen.SPEAKERS, advanced = setOf(com.soundstage.dsp.state.Adv.SPEAKERS))); rule.waitForIdle()
        assertTrue("passive filter", described("Passive filter of the dash").isNotEmpty())
    }

    @Test fun `COMP-30 a radio group is named by its heading`() {
        start(); c.setStateForTest(s.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO)); rule.waitForIdle()
        fun group(h: String) = rule.onAllNodes(hasContentDescription(h) and SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup), useUnmergedTree = true).fetchSemanticsNodes().size == 1
        assertTrue("Microphone", group("Microphone"))
        // the target curve is chosen on Review (A11Y-32)
        val f = DoubleArray(20) { 20 * Math.pow(1000.0, it / 19.0) }
        c.setStateForTest(s.copy(auto = s.auto.copy(step = 3, freqs = f, measured = DoubleArray(20) { -50.0 }, result = PresetStore.defaults()[0].bands, errBefore = 3.2, errAfter = 1.1))); rule.waitForIdle()
        assertTrue("Target curve", group("Target curve"))
    }

    @Test fun `COMP-06 the Sound chip spectrum says why it is off, at its menu item`() {
        start(); c.setStateForTest(s.copy(chipWritable = false)); rule.waitForIdle()
        tapDesc("Spectrum:"); assertTrue(shows("Needs exact filters"))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        c.setStateForTest(s.copy(chipWritable = true)); rule.waitForIdle()
        tapDesc("Spectrum:"); assertTrue("only while it is off", !shows("Needs exact filters"))
    }

    @Test fun `PLAT-26 location has a line before the request and Android's app page after 2 refusals`() {
        located = false
        start(); c.setStateForTest(s.copy(screen = Screen.SOUND)); rule.waitForIdle()
        assertTrue("line before the request", shows("Only the speed is used") && shows("Allow location"))
        c.roadRefused(); rule.waitForIdle()
        assertTrue("the reason, not a guess", shows("location is not allowed") && shows("Allow location"))
        c.roadRefused(); rule.waitForIdle()
        assertTrue("app page", shows("Open app settings"))
    }

    @Test fun `DATA-41 the default distances are examples until the owner changes one`() {
        start(); c.setStateForTest(s.copy(screen = Screen.SPEAKERS, speakers = s.speakers.copy(seatDriver = true))); rule.waitForIdle()
        assertTrue("example", shows("Example"))
        c.setDistance(true, 100); rule.waitForIdle()
        assertTrue("entered: no longer an example", rule.onAllNodesWithText("Example", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue("stored", Controller(ApplicationProvider.getApplicationContext()).state.value.speakers.distEntered)
    }

    @Test fun `STATE-24 an unsaved auto-tune result comes back after a restart`() {
        start()
        val f = DoubleArray(20) { 20 * Math.pow(1000.0, it / 19.0) }
        c.autoResultForTest(com.soundstage.dsp.state.AutoTune(step = 3, freqs = f, measured = DoubleArray(20) { -50.0 }, result = PresetStore.defaults()[0].bands, errBefore = 3.2, errAfter = 1.1))
        val c2 = Controller(ApplicationProvider.getApplicationContext()); val a = c2.state.value.auto
        assertTrue("restored on Review", a.step == 3 && a.result == PresetStore.defaults()[0].bands && a.errBefore == 3.2 && a.freqs?.size == 20)
        c2.setStateForTest(c2.state.value.copy(presets = s.presets)); c2.saveAs("Auto-tune", a.result)
        assertTrue("gone once saved", Controller(ApplicationProvider.getApplicationContext()).state.value.auto.result == null)
    }

    @Test fun `A11Y-34 Cabin light Still holds the light and leaves the spectrum as it is`() {
        start(); c.setStateForTest(s.copy(screen = Screen.SETTINGS)); rule.waitForIdle()
        val spectrum = s.spectrum
        assertTrue("the row", shows("Cabin light") && shows("Follows music"))
        tap("Still")
        // COPY-30: the row names the light only, so Still does not touch the spectrum
        assertTrue("still, spectrum unchanged", s.cabinStill && s.calm && s.spectrum == spectrum)
        repeat(5) { c.frameForTest(com.soundstage.dsp.audio.SpectrumFrame(com.soundstage.dsp.audio.SpectrumKind.MEDIA, DoubleArray(10) { 20.0 * (it + 1) }, FloatArray(10) { -3f })) }
        assertTrue("light still", c.ambient.value == 0.6f)
        assertTrue("stored", Controller(ApplicationProvider.getApplicationContext()).state.value.cabinStill)
    }

    @Test fun `COPY-51 STATE-29 start titles start with the subject and the safe choice is Recommended`() {
        start(); c.setStateForTest(s.copy(start = Start.Updated("a", "b", "Tune"))); rule.waitForIdle()
        assertTrue("title", shows("Head-unit software changed"))
        assertTrue("Recommended", shows("Recommended") && shows("Keep the head-unit equalizer"))
    }

    @Test fun `DATA-10 TELL-12 a speaker model can be changed and is kept`() {
        start(); c.setStateForTest(s.copy(screen = Screen.SPEAKERS)); rule.waitForIdle()
        tapDesc("Dash:")
        assertTrue("dialog", s.dialog is Dialog.SpeakerModel)
        rule.onNode(hasSetTextAction()).performTextReplacement("Focal PS 165"); rule.waitForIdle()
        tap("Save model")
        assertTrue("changed", s.speakerModels["dash"] == "Focal PS 165" && s.dialog == null && shows("Focal PS 165"))
        assertTrue("stored", Controller(ApplicationProvider.getApplicationContext()).state.value.speakerModels["dash"] == "Focal PS 165")
    }

    // ---------- HighBar 13.4.2 audit, round 3

    private fun handles() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.CustomActions) and hasContentDescription("Band ", substring = true), useUnmergedTree = true).fetchSemanticsNodes()

    @Test fun `A11Y-18 a band handle has gain and frequency actions on screen, off while driving`() {
        start(); c.select(0); rule.waitForIdle()
        val h = handles(); assertTrue("handles with actions", h.isNotEmpty())
        val first = h.first { it.config[SemanticsProperties.ContentDescription][0].startsWith("Band 1,") }
        val acts = first.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
        assertTrue("four actions", listOf("Higher frequency", "Lower frequency", "More gain", "Less gain").all { l -> acts.any { it.label == l } })
        val g = s.editBands[0].gain
        acts.first { it.label == "More gain" }.action.invoke(); rule.waitForIdle()
        assertTrue("gain up", s.editBands[0].gain > g)
        c.setStateForTest(s.copy(linkLost = true, linkLostAt = System.currentTimeMillis())); rule.waitForIdle()
        assertTrue("no actions with the link lost", handles().isEmpty())
    }

    @Test fun `A11Y-22 the dialog layer is a dialog with its title for TalkBack`() {
        start(); c.dialog(Dialog.Rename("rec3", "x")); rule.waitForIdle()
        val d = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog) and SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("one dialog node", d.size == 1)
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun `A11Y-03 the focus ring is drawn 2 dp outside the control`() {
        var bounds = androidx.compose.ui.geometry.Rect.Zero
        rule.setContent { NightDrive(true) { Box(Modifier.size(400.dp, 200.dp).background(NightPal.bg), contentAlignment = androidx.compose.ui.Alignment.Center) {
            inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
            Pill("Save", modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }) {} } } }
        rule.waitForIdle()
        keyboardMode()
        rule.onNode(hasText("Save") and androidx.compose.ui.test.hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        rule.waitForIdle()
        val view = rule.activity.findViewById<android.view.View>(android.R.id.content)
        val img = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(img))
        val px = rule.density.density
        val y = bounds.center.y.toInt()
        val outside = img.getPixel((bounds.left - 3 * px).toInt(), y)
        val accent = NightPal.accent.toArgb()
        fun near(a: Int, b: Int) = listOf(16, 8, 0).all { sh -> Math.abs(((a shr sh) and 255) - ((b shr sh) and 255)) <= 24 }
        assertTrue("accent 3 dp left of the edge: %08X".format(outside), near(outside, accent))
        assertTrue("the edge gap stays the page", !near(img.getPixel((bounds.left - 1 * px).toInt(), y), accent))
    }
}
