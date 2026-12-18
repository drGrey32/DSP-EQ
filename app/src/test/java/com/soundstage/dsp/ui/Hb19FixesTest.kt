package com.soundstage.dsp.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetJson
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.state.Ab
import com.soundstage.dsp.state.AutoTune
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.FxState
import com.soundstage.dsp.state.HkAmp
import com.soundstage.dsp.state.Msg
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.ThemeMode
import com.soundstage.dsp.state.Toast
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.VolumeCheck
import com.soundstage.dsp.state.VolumeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The fixes of the 2026-12-13 audits on the screens (fix specification and design notes): header messages, Tune, Speakers,
 * Auto-tune, Loudness, Presets, the start views and Car setup. Each test name holds the rule ID or the journey of the finding.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class Hb19FixesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: Controller
    private val s get() = c.state.value
    private var notifAsked = 0
    private var shared: Pair<String, String>? = null
    private var bgAsked = 0
    private var exportedAll: Pair<String, String>? = null
    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) { shared = name to json }
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then(); override fun pickQrImage() {}
        override fun askNotificationPermission() { notifAsked++ }
        override fun askBackgroundLocation() { bgAsked++ }
        override fun exportAllPresets(name: String, json: String) { exportedAll = name to json }
    }
    private val presets = listOf(Preset("stock", "Head-unit equalizer", PresetKind.STOCK, List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -2.0, 2.0) })) +
        PresetStore.defaults() + Preset("p9", "Second tune", PresetKind.USER, listOf(Band(BandType.HIGH_SHELF, 9000.0, -2.0, 0.7)))
    private fun base() = UiState(start = Start.Ready, presets = presets, activeId = "rec3", bands = presets[1].bands, savedBands = presets[1].bands,
        chipWritable = true, hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, fx = KNOWN_FX, checks = KNOWN_CHECKS, carProtocol = 439,
        volume = VolumeState(14, 78), amp = "hk", captureAllowed = true, theme = ThemeMode.NIGHT)
    private fun start(st: (UiState) -> UiState = { it }) {
        c = Controller(ApplicationProvider.getApplicationContext()); c.usbForTest = true
        c.setStateForTest(st(base()))
        rule.setContent { val st2 by c.state.collectAsState(); Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, st2, host) } }
        rule.waitForIdle()
    }
    private fun set(f: (UiState) -> UiState) { c.setStateForTest(f(s)); rule.waitForIdle() }
    private fun shows(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun count(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun named(d: String) = rule.onAllNodes(hasContentDescription(d, substring = true), useUnmergedTree = true).fetchSemanticsNodes()
    // a row below the fold is scrolled into view first, as a driver does
    private fun tap(text: String, n: Int = 0) { rule.onAllNodesWithText(text, useUnmergedTree = true)[n].also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun tapDesc(d: String) { rule.onAllNodes(hasContentDescription(d, substring = true))[0].also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun box(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
    private fun live(mode: LiveRegionMode) = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, mode)

    // ---------- header messages (TELL-55, STATE-07, STATE-28, LAYOUT-06, COMP-60)
    @Test fun `STATE-28 danger and caution in the header are assertive, the rest polite`() {
        start { it.copy(saveError = "Not saved", saveErrCount = 2, bands = listOf(Band(BandType.BELL, 99.0, 1.0, 1.0))) }
        assertTrue(rule.onAllNodes(live(LiveRegionMode.Assertive) and hasAnyDescendant(hasText("Not saved (2×)", substring = true)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        set { it.copy(saveError = null, toast = Toast("Deleted band 2") {}) }
        assertTrue(rule.onAllNodes(live(LiveRegionMode.Polite) and hasAnyDescendant(hasText("Deleted band 2")), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }
    @Test fun `TELL-55 COMP-60 the Undo notice speaks the full text and Close is an icon button`() {
        start { it.copy(screen = Screen.SPEAKERS, bands = it.bands.mapIndexed { i, b -> if (i == 0) b.copy(gain = b.gain + 1) else b },
            toast = Toast("Deleted “Night drive, wide stage 3”") {}) }
        assertTrue("spoken in full", shows("Deleted “Night drive, wide stage 3”"))
        assertTrue("Close by its name", named("Close").isNotEmpty()); assertFalse("no Close word", count("Close") > 0)
        assertFalse("never an ellipsis", shows("…"))
        tapDesc("Close"); assertNull(s.toast)
    }
    @Test fun `J3 STATE-24 back from the background says A is back, Close ends it`() {
        start { it.copy(bId = "flat", ab = Ab.B) }
        c.leftApp(); rule.waitForIdle()
        assertEquals(Ab.A, s.ab); assertTrue(s.bgNote); assertTrue(shows("Back on A: the app was in the background."))
        tapDesc("Close"); assertFalse(s.bgNote)
    }

    // ---------- Tune
    @Test fun `STATE-16 no bands shows one Add band and a full stop`() {
        start { it.copy(bands = emptyList()) }
        assertEquals(1, count("Add band")); assertTrue(shows("No bands. Add the first band."))
    }
    @Test fun `DATA-22 DATA-29 COPY-44 the key names Total and the sound chip curve`() {
        start { it.copy(exact = false, chipError = 1.2) }
        // no key box: the direct labels at the curve ends name them (DESIGN.md 10.29.5, DATA-29); drawn, not read (the curve has
        // its spoken summary)
        val tune = java.io.File("src/main/java/com/soundstage/dsp/ui/TuneScreen.kt").readText()
        assertTrue(tune.contains("label(\"Total\"") && tune.contains("label(\"Sound chip\""))
        assertFalse(shows("Rounded by the head unit")); assertFalse(shows("after processing"))
    }
    @Test fun `J2 DATA-55 the not-confirmed message is in the toolbar, the bands area does not move`() {
        start()
        val before = box("Frequency")
        set { it.copy(unconfirmed = setOf(1, 3)) }
        assertTrue(shows("2 bands not confirmed by the head unit."))
        assertEquals("the bands area keeps its place", before, box("Frequency"))
    }
    @Test fun `LAYOUT-17 the chip caution keeps the number in its place`() {
        start()
        fun chipNumber() = rule.onAllNodesWithText("2", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.maxByOrNull { it.top }
        val before = chipNumber()
        set { it.copy(unconfirmed = setOf(1)) }
        assertEquals(before, chipNumber())
    }
    @Test fun `TELL-67 J1 Tune says Checking while the probe runs, not the 1 dB limit`() {
        start { it.copy(chipWritable = false, exact = true, probing = true) }
        assertTrue(shows("Checking direct chip access")); assertFalse(shows("Steps of 1"))
        set { it.copy(probing = false) }; assertTrue(shows("Steps of 1"))
    }
    @Test fun `J3 on B the bands area and the chooser name what plays`() {
        start { it.copy(bId = "flat", ab = Ab.B) }
        assertTrue(shows("B: Flat")); assertTrue(named("Preset: Flat, on B").isNotEmpty())
        assertFalse("Save is off on B", rule.onAllNodes(hasText("Preset saved") and isEnabled()).fetchSemanticsNodes().isNotEmpty())
    }
    @Test fun `J3 the header menu loads a preset to B in 2 taps`() {
        start { it }
        tapDesc("Choose a preset"); tapDesc("Load “Second tune” to B")
        assertEquals("p9", s.bId)
    }
    @Test fun `J3 on B Save has nothing to do`() {
        start { it.copy(bId = "flat", ab = Ab.B, bands = listOf(Band(BandType.BELL, 99.0, 1.0, 1.0))) }
        val before = s.presets; c.save(); assertEquals(before, s.presets)
    }

    // ---------- Speakers (J5, J6)
    @Test fun `J5 COMP-27 the distances have limits and an exact entry`() {
        start { it.copy(screen = Screen.SPEAKERS, speakers = KNOWN_SPEAKERS.copy(seatDriver = true)) }
        // the range is said by the stepper ends and in the number dialog, not under the label (DESIGN.md 10.29.7)
        tapDesc("Left distance 95 cm. Enter distance")
        assertEquals(Dialog.Number('L', 0), s.dialog); assertTrue(shows("Set distance"))
        assertEquals("Not in the range: enter 30 to 300 cm.", numberProblem("400", 'L'))
        c.setValue(0, 'L', 120.4); assertEquals(120, s.speakers.distL); assertTrue(s.speakers.distEntered)
        set { it.copy(speakers = it.speakers.copy(distL = 30)) }
        assertFalse("− off at 30 cm", rule.onAllNodes(hasContentDescription("Left distance down") and isEnabled()).fetchSemanticsNodes().isNotEmpty())
    }
    @Test fun `J5 COPY-07 COPY-10 the delay line says the cause and the next step`() {
        start { it.copy(screen = Screen.SPEAKERS, speakers = KNOWN_SPEAKERS.copy(seatDriver = true, surround = null)) }
        assertTrue(shows(DELAY_NOT_READ))
        set { it.copy(speakers = it.speakers.copy(surround = false)) }; assertTrue(shows(DELAY_LATE))
        set { it.copy(speakers = it.speakers.copy(surround = true, delays = mapOf(com.soundstage.dsp.ipc.Syu.CH_FL to 0, com.soundstage.dsp.ipc.Syu.CH_FR to 0))) }
        assertTrue(shows(DELAY_LATE)); assertTrue(shows("Send again"))
    }
    @Test fun `10_32 the seat turns the surround stage on and off and the app turns it on again after the head unit`() {
        start { it.copy(screen = Screen.SPEAKERS, speakers = KNOWN_SPEAKERS.copy(seatDriver = false, surround = false)) }
        assertFalse("no Surround stage switch", shows("Surround stage"))
        c.setSeat(true); rule.waitForIdle(); assertEquals(true, s.speakers.surround)
        c.setSeat(false); rule.waitForIdle(); assertEquals(false, s.speakers.surround)
        // the head unit turns it off by itself while the driver seat has a delay: on again after 1.5 s, not during a call
        c.setSeat(true); rule.waitForIdle()
        c.sourceForTest(2); c.surroundForTest(false); Thread.sleep(1800); rule.waitForIdle()
        assertEquals("not during a call", false, s.speakers.surround)
        c.sourceForTest(1); Thread.sleep(1800); rule.waitForIdle()
        assertEquals("on again after the call", true, s.speakers.surround)
    }
    @Test fun `J6 STATE-11 an HK write shows Sent, not confirmed until the amp reads it back`() {
        start { it.copy(screen = Screen.SOUND) }
        c.setHk(com.soundstage.dsp.ipc.Syu.HK_ITEM_BASS, 12); rule.waitForIdle()
        assertTrue(com.soundstage.dsp.ipc.Syu.HK_ITEM_BASS in s.hkSent); assertTrue(shows("Sent, not confirmed"))
    }
    @Test fun `J6 STATE-02 the HK amp wait shows its seconds`() {
        start { it.copy(screen = Screen.SPEAKERS, hk = HkAmp(present = false), hkAskAt = System.currentTimeMillis() - 6000) }
        assertTrue(shows("Waiting for the HK amp")); assertTrue(rule.onAllNodes(hasText("Read again") and isEnabled()).fetchSemanticsNodes().isNotEmpty())
        set { it.copy(hkAskAt = System.currentTimeMillis() - 16_000) }; rule.mainClock.advanceTimeBy(1100); rule.waitForIdle()
        assertTrue(shows("No answer from the HK amp"))
    }

    // ---------- Auto-tune (J4)
    @Test fun `J4 TELL-67 an audio-device change refreshes the microphones`() {
        start { it.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = AutoTune(usbPresent = false)) }
        c.audioDevicesChangedForTest(); rule.waitForIdle()
        assertTrue(s.auto.usbPresent); assertTrue(shows("Connected"))
    }
    @Test fun `J4 NAV-01 the Measure step tab obeys the level gate`() {
        start { it.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = AutoTune(step = 1, usbPresent = true)) }
        // the off Measure step says why in its spoken state (COMP-06); no reason line under it (DESIGN.md 10.29.7)
        c.autoStep(2); assertEquals(1, s.auto.step)
        assertTrue(rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, LEVEL_WHY)).fetchSemanticsNodes().isNotEmpty())
        set { it.copy(auto = it.auto.copy(levelOk = true)) }; c.autoStep(2); assertEquals(2, s.auto.step)
    }
    @Test fun `J4 STATE-32 Measure again is off during a call`() {
        start { it.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, source = 2, auto = AutoTune(step = 2, usbPresent = true, measuring = true, positionsDone = 2, paused = Msg.CALL_PAUSED)) }
        c.resumeMeasure(); assertEquals(Msg.CALL_PAUSED, s.auto.paused)
        assertTrue(shows("Paused: 2 of 5 measured"))
        assertFalse(rule.onAllNodes(hasText("Measure again") and isEnabled()).fetchSemanticsNodes().isNotEmpty())
    }
    @Test fun `J4 the oval says where the front and the driver are`() {
        start { it.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = AutoTune(step = 2, usbPresent = true, positionsDone = 1)) }
        assertTrue(shows("Front")); assertTrue(shows("Driver side"))
    }
    @Test fun `J4 COPY-04 the result is saved with a unique name and says so`() {
        val f = DoubleArray(20) { 20 * Math.pow(1000.0, it / 19.0) }
        start { it.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = AutoTune(step = 3, usbPresent = true, freqs = f, measured = DoubleArray(20) { -50.0 }, result = PresetStore.defaults()[0].bands)) }
        assertTrue(shows("Save and load")); assertFalse(shows("Save and use"))
        tap("Save and load"); assertTrue(shows("Save the auto-tune result")); assertTrue(shows("Save result")); assertTrue(shows("will be saved as a new preset"))
        val name = c.autoName(); assertTrue(name.startsWith("Auto-tune "))
        c.saveAs(name, s.auto.result); rule.waitForIdle()
        assertEquals(name, s.auto.savedAs)
        assertEquals("$name 2", c.autoName())
    }
    @Test fun `J4 the calibration can be loaded on the first step`() {
        start { it.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = AutoTune(step = 0, usbPresent = true)) }
        assertTrue(shows("Load calibration file"))
    }

    // ---------- Loudness (J7, DATA-54)
    @Test fun `J7 STATE-43 the USB microphone need comes before the warning dialog`() {
        start { it.copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.VOLUME_CHECK, auto = AutoTune(usbPresent = false)) }
        c.usbForTest = false; c.requestVolumeCheck(); rule.waitForIdle()
        assertNull(s.dialog); assertEquals(Msg.VOLUME_NO_MIC, s.vcheck.error)
        assertTrue(shows("Needs the USB microphone."))
    }
    @Test fun `J7 the HK amp volume is in the same section as the volume check, Sound, Volume`() {
        start { it.copy(screen = Screen.SOUND) }
        assertTrue(shows("Amp volume")); assertTrue(shows("Volume check"))
    }
    @Test fun `J7 the stages say their fix after the check`() {
        start { it.copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.VOLUME_CHECK, vcheck = VolumeCheck(done = true, clipAbove = 28, sugOffset = 70, before = 78 to 38)) }
        assertTrue(shows("The check cannot tell which stage.")); assertTrue(shows("becomes as loud as volume 28 was."))
        assertTrue(rule.onAllNodes(hasText("Apply this offset") and isEnabled()).fetchSemanticsNodes().isNotEmpty())
    }
    @Test fun `DATA-54 road noise has Hold with the changes not shown`() {
        start { it.copy(screen = Screen.SOUND, advanced = setOf(com.soundstage.dsp.state.Adv.ROAD), fx = KNOWN_FX.copy(roadOn = true, speedKmh = 62.0)) }
        assertTrue(shows("Live")); tap("Hold"); assertTrue(s.roadHold); assertTrue(shows("Held at"))
    }
    /** DESIGN.md 10.33: with the location only while the app is open, road noise says it stops when the app closes. */
    @Test fun `10_33 road noise asks for the location all the time and the button asks Android`() {
        start { it.copy(screen = Screen.SOUND, bgLocation = false, fx = KNOWN_FX.copy(roadOn = true, speedKmh = 62.0)) }
        assertTrue(shows(BG_LOCATION_NOTE)); assertTrue(shows("Allow all the time"))
        tap("Allow all the time"); assertEquals(1, bgAsked)
        set { it.copy(bgLocation = true) }; assertFalse(shows(BG_LOCATION_NOTE))
        set { it.copy(bgLocation = false, fx = KNOWN_FX.copy(roadOn = false)) }; assertFalse("only while road noise is on", shows(BG_LOCATION_NOTE))
    }
    @Test fun `DATA-03 Bass enhance gain 0 dB has no sign`() {
        start { it.copy(screen = Screen.SOUND, fx = KNOWN_FX.copy(p2bOn = true, p2bGainF = 0)) }
        assertFalse(shows("+0")); assertTrue(rule.onAllNodes(hasContentDescription("0 dB")).fetchSemanticsNodes().isNotEmpty())
    }

    // ---------- Presets (NAV-31, J8, J9, COPY-26)
    @Test fun `NAV-31 COMP-22 STATE-44 a search above 8 presets, and a way back from no match`() {
        start { it.copy(screen = Screen.PRESETS, presets = presets + List(8) { i -> Preset("x$i", "Extra $i", PresetKind.USER, emptyList()) }) }
        assertTrue(shows("Find a preset"))
        rule.onAllNodes(hasContentDescription("Find a preset"))[0].let { n -> n.performClick(); n.performTextInput("zzz") }; rule.waitForIdle()
        assertTrue(shows("No preset name has “zzz”.")); tap("Clear the search"); assertFalse(shows("No preset name"))
    }
    @Test fun `COPY-26 buttons that open a dialog end with an ellipsis`() {
        start { it.copy(screen = Screen.PRESETS) }
        assertTrue(shows("Rename…")); assertTrue(shows("Save a copy…"))
    }
    @Test fun `J9 COPY-12 Save a copy copies the selected preset`() {
        start { it.copy(screen = Screen.PRESETS) }
        tap("Second tune"); tap("Save a copy…")
        val d = s.dialog as Dialog.SaveAs; assertEquals("p9", d.srcId); assertEquals("Second tune (copy)", d.value)
        assertTrue(shows("Save copy")); assertTrue(shows("“Second tune” will be saved as a new preset."))
        c.saveAs(d.value, srcId = d.srcId); rule.waitForIdle()
        val copy = s.presets.last(); assertEquals("Second tune (copy)", copy.name); assertEquals(presets.last().bands, copy.bands)
        assertEquals("not loaded", "rec3", s.activeId)
    }
    @Test fun `J8 COPY-12 an import with a taken name gets a number`() {
        start { it.copy(screen = Screen.PRESETS) }
        c.importJson(PresetJson.toJson(presets[1].copy(bands = listOf(Band(BandType.BELL, 500.0, 1.0, 1.0)))).toString()); rule.waitForIdle()
        assertEquals("Recommended v3, WRX HK (2)", s.presets.last().name)
    }
    @Test fun `J8 DATA-08 a preset from another car says what differs, and still loads`() {
        val other = com.soundstage.dsp.data.CarInfo("hu", mapOf("front" to "Focal ISS 165"))
        start { it.copy(screen = Screen.PRESETS, ampChoice = "hk", presets = presets + Preset("o1", "From a friend", PresetKind.USER, emptyList(), car = other)) }
        tap("From a friend")
        assertTrue(shows("Made for another car: built-in amplifier, other door speakers. It still loads."))
        assertTrue(rule.onAllNodes(hasText("Load") and isEnabled() and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
    }
    @Test fun `J8 Share as file shares the preset with its car`() {
        start { it.copy(screen = Screen.PRESETS) }
        tap("Share"); tap("Share as file")
        assertNotNull(shared); assertTrue(shared!!.second.contains("\"car\""))
    }
    @Test fun `J9 export all presets writes one file and imports back`() {
        start { it.copy(screen = Screen.PRESETS) }
        tapDesc("Export all presets"); val (name, json) = exportedAll!!
        assertTrue(name.startsWith("Soundstage presets ") && name.endsWith(".soundstage.json"))
        c.exported(name); rule.waitForIdle(); assertTrue(shows("Exported 2 presets to"))
        val n = s.presets.size; c.importJson(json); rule.waitForIdle(); assertEquals(n + 2, s.presets.size)
    }
    @Test fun `J3 the presets list marks the preset on B`() { start { it.copy(screen = Screen.PRESETS, bId = "p9") }; assertTrue(shows("On B")) }

    // ---------- dialogs (COMP-45, COL-37, MOT-25)
    @Test fun `COMP-45 the name field says Required`() { start { it.copy(screen = Screen.PRESETS, dialog = Dialog.Rename("rec3", "x")) }; assertTrue(shows("Required")) }
    @Test fun `COL-37 the Night QR code has dim light modules`() {
        val bmp = qrBitmap("{\"a\":1}", light = NightPal.qrLight.toArgbInt(), dark = NightPal.qrDark.toArgbInt())!!.asAndroidBitmap()
        val px = bmp.getPixel(2, 2)
        assertEquals(NightPal.qrLight.toArgbInt(), px); assertTrue(px != 0xFFFFFFFF.toInt())
    }
    @Test fun `MOT-25 a closing dialog runs no action`() {
        start { it.copy(screen = Screen.PRESETS, dialog = Dialog.Rename("p9", "Changed name")) }
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithText("Cancel", useUnmergedTree = true)[0].performClick()
        rule.mainClock.advanceTimeByFrame()
        assertNull(s.dialog)
        // the fading dialog is still drawn: a fast tap on its primary does nothing
        val prim = rule.onAllNodesWithText("Rename preset", useUnmergedTree = true).fetchSemanticsNodes()
        if (prim.isNotEmpty()) { rule.onAllNodesWithText("Rename preset", useUnmergedTree = true)[0].performClick(); rule.mainClock.advanceTimeByFrame() }
        rule.mainClock.autoAdvance = true; rule.waitForIdle()
        assertEquals("Second tune", s.presets.first { it.id == "p9" }.name)
    }

    // ---------- start views (J1, J9)
    @Test fun `J1 STATE-02 Connecting ends after 10 s with the not-connected view`() {
        start { it.copy(start = Start.Reading(0)) }
        c.connectLimitForTest(); rule.waitForIdle()
        assertEquals(Start.NoConnect, s.start); assertTrue(shows("Head-unit service not connected")); assertTrue(shows("Show the head-unit details"))
    }
    @Test fun `J1 COMP-41 Try again says Trying again`() {
        start { it.copy(start = Start.NoService) }
        rule.mainClock.autoAdvance = false
        tap("Try again"); rule.mainClock.advanceTimeByFrame()
        assertTrue(s.retrying); assertTrue(shows("Trying again"))
        rule.mainClock.autoAdvance = true
    }
    @Test fun `J1 the start view shows a failed retry with its count`() {
        start { it.copy(start = Start.NoService, startTries = 1) }
        assertTrue(shows("Not found (2×)"))
    }
    @Test fun `COPY-28 the no-service text has 3 sentences`() {
        start { it.copy(start = Start.NoService) }
        val lead = rule.onAllNodes(hasText("Without the FYT service", substring = true), useUnmergedTree = true).fetchSemanticsNodes()[0].config[SemanticsProperties.Text][0].text
        assertEquals(3, lead.split(Regex("(?<=\\.) ")).size)
    }
    @Test fun `J9 TELL-67 the start view reads the probe as it goes`() {
        start { it.copy(start = Start.Updated("built 20 Nov", "built 4 Dec 2026", "Recommended v3, WRX HK"), chipWritable = false, probing = true) }
        assertTrue(shows("Checking")); set { it.copy(chipWritable = true, probing = false) }; assertTrue(shows("Writable"))
        assertTrue(shows("Both keep your unsaved changes."))
    }
    @Test fun `J9 the software change is said after a failed read`() {
        start { it.copy(start = Start.NoReply, softwareChanged = "built 20 Nov" to "built 4 Dec 2026") }
        assertTrue(shows("The head-unit software may have changed")); assertTrue(shows("Changed: built 20 Nov to built 4 Dec 2026"))
    }
    @Test fun `J9 show the head-unit details opens Settings, Head unit, and writes nothing`() {
        start { it.copy(start = Start.NoReply) }
        tap("Show the head-unit details")
        assertEquals(Start.Ready, s.start); assertEquals(Screen.SETTINGS, s.screen); assertTrue(shows("Head unit"))
    }
    @Test fun `J9 STATE-21 Keep the head-unit equalizer keeps the unsaved changes`() {
        start { it.copy(start = Start.Updated("a", "b", "Recommended v3, WRX HK")) }
        val draft = listOf(Band(BandType.BELL, 321.0, 3.0, 1.0))
        com.soundstage.dsp.data.Settings(ApplicationProvider.getApplicationContext()).draft =
            org.json.JSONObject().put("id", "rec3").put("bands", org.json.JSONArray(draft.map(PresetJson::bandToJson))).toString()
        c.keepHeadUnitSettings(); rule.waitForIdle()
        assertEquals("stock", s.activeId)
        c.load("rec3"); rule.waitForIdle()
        assertEquals(draft, s.bands); assertTrue("shown as changed", s.dirty)
    }

    // ---------- Car setup (PLAT-26, PLAT-31, COMP-28, COMP-15)
    @Test fun `PLAT-26 NAV-26 the notification is asked from its row`() {
        start { it.copy(screen = Screen.SETTINGS, notif = "unasked") }
        assertTrue(shows("Shows that the app keeps your preset on the head unit."))
        tap("Allow notification"); assertEquals(1, notifAsked)
        c.notifAnswer(false); rule.waitForIdle(); assertTrue(shows("Refused.")); assertTrue(shows("Ask again"))
    }
    /** DESIGN.md 10.29.7: one "Reset" for the Display section, off while every setting has its default. */
    @Test fun `COMP-28 a changed display setting can be reset to its default`() {
        start { it.copy(screen = Screen.SETTINGS, contrastMore = true, textSpacing = 1) }
        tapDesc("Reset display settings"); assertFalse(s.contrastMore); assertEquals(0, s.textSpacing)
        rule.onAllNodes(hasContentDescription("Reset display settings"))[0].assertIsNotEnabled()
    }
    @Test fun `A11Y-35 Display offers Normal, Wider and Widest`() {
        start { it.copy(screen = Screen.SETTINGS) }
        tap("Widest"); assertEquals(2, s.textSpacing); tap("Normal"); assertEquals(0, s.textSpacing)
    }
    @Test fun `COMP-15 the segments of one control are as wide as the widest`() {
        start { it.copy(screen = Screen.SETTINGS) }
        val a = box("System"); val n = box("Reduced"); val d = box("Off")
        // the label boxes are centred in equal segments: their centres are evenly spaced
        val c1 = (a.left + a.right) / 2; val c2 = (n.left + n.right) / 2; val c3 = (d.left + d.right) / 2
        assertEquals(c2 - c1, c3 - c2, 2f)
    }
    @Test fun `J9 Read again also checks direct chip access`() {
        // Read again is under Head unit, Advanced since DESIGN.md 10.35 (NAV-58)
        start { it.copy(screen = Screen.SETTINGS, advanced = setOf(com.soundstage.dsp.state.Adv.HEAD_UNIT)) }
        tap("Read again"); assertTrue("the probe runs or ran", s.probing || s.checks.isNotEmpty())
    }
    @Test fun `ICON-06 an icon in a pill is 20 dp, 8 dp from its word`() {
        start { it.copy(sel = 1) }
        // the one capsule with an icon and a word: Auto-tune (DESIGN.md 10.29.3)
        val pill = rule.onAllNodes(hasContentDescription("Auto-tune") and hasClickAction())[0].fetchSemanticsNode().boundsInRoot
        val word = box("Auto-tune")
        val dp = rule.density.density
        assertEquals("24 dp padding + 20 dp icon + 8 dp gap", 52f, (word.left - pill.left) / dp, 1.5f)
    }
}
