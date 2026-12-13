package com.soundstage.dsp.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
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
 * Basic and Full views, the preset dropdown, the toggletips and the microphone checks (DESIGN.md 10.24 and the review of
 * 2026-12-12), through the real controller at the head unit's app area. Each test name holds the rule ID.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class ViewsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: Controller
    private val s get() = c.state.value
    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then(); override fun pickQrImage() {}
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
    private fun tap(text: String, n: Int = 0) { rule.onAllNodesWithText(text, useUnmergedTree = true)[n].performClick(); rule.waitForIdle() }
    private fun tapDesc(d: String) { rule.onAllNodes(hasContentDescription(d, substring = true))[0].performClick(); rule.waitForIdle() }
    private fun named(d: String) = rule.onAllNodes(hasContentDescription(d, substring = true)).fetchSemanticsNodes()

    // ======================================================== layers (NAV-11, NAV-62)

    @Test fun `NAV-11 a new install starts in Basic and the hidden counts are per screen`() {
        assertFalse("Basic by default", UiState().full)
        assertEquals(7, UiState().hiddenCount(Screen.TUNE))
        listOf(Screen.AUTO, Screen.PRESETS, Screen.FX).forEach { assertEquals(it.name, 2, UiState().hiddenCount(it)) }
        listOf(Screen.SPEAKERS, Screen.SYSTEM).forEach { assertEquals(it.name, 1, UiState().hiddenCount(it)) }
        start()
        // the count names A/B first (J3)
        assertTrue("Tune count", shows("A/B and 6 more in Full"))
        c.go(Screen.SPEAKERS); rule.waitForIdle()
        assertTrue("one control", shows("A/B in Full"))
    }

    @Test fun `NAV-11 Basic hides the expert controls and Full shows them in their places`() {
        start()
        assertTrue("no A/B in Basic", named("Compare A, B or bypass").isEmpty())
        // the merged tree, as a screen reader reads it: the unseen twins that keep the room are not in it (10.26)
        val heard = { t: String -> rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertFalse("no width in Basic", heard(WIDTH_Q)); assertFalse("no Fine", heard("Fine"))
        assertFalse("no Hold", heard("Hold")); assertFalse("no Microphone source", heard("Microphone"))
        assertTrue("the view switch", named("Controls").isNotEmpty())
        tap("Full")
        assertTrue("Full", s.full)
        assertTrue("A/B", named("Compare A, B or bypass").isNotEmpty())
        assertTrue("width", shows(WIDTH_Q)); assertTrue("Fine", shows("Fine")); assertTrue("Sound chip source", shows("Sound chip"))
        assertFalse("no count in Full", shows("controls hidden"))
        tap("Basic")
        assertFalse("back to Basic from the same place", s.full)
    }

    @Test fun `NAV-11 Basic with bands never shows the no-bands state`() {
        start()
        assertTrue("bands exist", s.bands.isNotEmpty())
        assertFalse("no empty text with bands", shows("No bands. Add the first band"))
        set { it.copy(sel = it.bands.size - 1) }
        assertFalse("also on another band", shows("No bands. Add the first band"))
        set { it.copy(bands = emptyList(), sel = 0) }
        assertTrue("the empty state with no bands", shows("No bands. Add the first band"))
    }

    @Test fun `NAV-11 switching to Basic sets A and stops Fine, Hold, the B hint and the Media effects tab`() {
        start { it.copy(full = true) }
        c.setFine(true); c.setAb(Ab.BYPASS); c.setSpectrumHold(true); c.setTab(Screen.FX, Controller.FX_MEDIA_TAB); set { it.copy(bHint = true) }
        c.setFull(false); rule.waitForIdle()
        assertEquals(Ab.A, s.ab); assertFalse(s.fine); assertFalse(s.spectrumHold); assertFalse(s.bHint); assertEquals(0, s.fxTab)
        c.go(Screen.FX); rule.waitForIdle()
        assertTrue("no Media effects tab in Basic", rule.onAllNodesWithText("Media effects", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertFalse("the rail does not name it", railDescription(Screen.FX, false)!!.contains("media effects"))
    }

    @Test fun `NAV-11 a band that is not a bell shows its type as text in Basic`() {
        start { it.copy(bands = presets.last().bands, savedBands = presets.last().bands, activeId = "p9") }
        assertTrue("type as text", shows("High shelf"))
        assertTrue("no type segment", named("Filter type of band").isEmpty())
    }

    @Test fun `NAV-11 Basic offers Off and Media, and keeps a source chosen in Full`() {
        assertEquals(listOf(SpectrumKind.OFF, SpectrumKind.MEDIA), spectrumKinds(UiState()))
        assertEquals(listOf(SpectrumKind.OFF, SpectrumKind.MEDIA, SpectrumKind.CHIP), spectrumKinds(UiState(spectrum = SpectrumKind.CHIP)))
        assertEquals(4, spectrumKinds(UiState(full = true)).size)
    }

    @Test fun `NAV-62 Display lists the controls that Basic hides`() {
        start { it.copy(screen = Screen.SYSTEM, sysTab = DISPLAY_TAB) }
        assertTrue(shows(BASIC_HIDES)); assertTrue(shows("Filter type, Width (Q), Fine")); assertTrue(shows("Microphone, Sound chip, Hold"))
    }

    // ======================================================== preset dropdown (owner 2026-12-12)

    @Test fun `owner the preset chooser opens a dropdown and a pick goes through the unsaved-changes dialog`() {
        start()
        tapDesc("Choose a preset")
        assertTrue("menu open", shows("Manage presets") && shows("Second tune") && shows("In use"))
        assertEquals("still on Tune", Screen.TUNE, s.screen)
        tap("Second tune"); assertEquals("loaded", "p9", s.activeId)
        c.step(0, 'g', 1); rule.waitForIdle(); assertTrue(s.dirty)
        tapDesc("Choose a preset"); assertTrue(shows("In use, changed"))
        tap(presets[1].name); assertTrue("dirty: the dialog", s.dialog is Dialog.Unsaved)
        c.dialog(null); rule.waitForIdle()
        tapDesc("Choose a preset"); tap("Manage presets"); assertEquals(Screen.PRESETS, s.screen)
    }

    @Test fun `owner the preset dropdown cannot load with the link lost and says why`() {
        start { it.copy(linkLost = true) }
        tapDesc("Choose a preset")
        assertTrue(shows(PRESET_LINK_LOST))
        tap("Second tune"); assertEquals("not loaded", "rec3", s.activeId)
    }

    // ======================================================== toggletips (COMP-35)

    @Test fun `COMP-35 a toggletip opens on a tap and closes on a second tap`() {
        start { it.copy(screen = Screen.FX) }
        assertFalse(shows("Loudness adds bass"))
        tapDesc("About loudness"); assertTrue("open", shows("Loudness adds bass and treble at low volume"))
        tapDesc("About loudness"); assertFalse("closed", shows("Loudness adds bass"))
    }

    @Test fun `CALM-12 the chip limit is one plain line with closed details`() {
        start { it.copy(chipWritable = false) }
        assertTrue(shows("Steps of 1 dB: the head unit limits the equalizer."))
        assertFalse(shows("refused direct access"))
        tap("Details"); assertTrue("details open", shows("refused direct access"))
    }

    // ======================================================== labels

    @Test fun `COPY-02 width is Width (Q) and the axis says +12 with no unit`() {
        assertEquals("Width (Q)", numberLabel('q'))
        start { it.copy(full = true) }
        assertTrue(shows("Width (Q)"))
        assertTrue("the top label", rule.onAllNodesWithText("+12", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertFalse("no dB on the axis", shows("+12 dB"))
        c.dialog(Dialog.Number('q', 0)); rule.waitForIdle()
        assertTrue(shows("Enter width (Q)") && shows("Set width"))
    }

    @Test fun `review exact filters off stops the chip spectrum`() {
        start { it.copy(full = true, spectrum = SpectrumKind.CHIP, exact = true) }
        c.setExact(false); rule.waitForIdle()
        assertEquals(SpectrumKind.OFF, s.spectrum)
    }

    // ======================================================== microphones (head-unit test 2026-12-12)

    @Test fun `TELL-67 no working microphone keeps Level, Measure and the volume check off`() {
        start { it.copy(screen = Screen.AUTO) }
        c.usbForTest = false; c.refreshMics(); rule.waitForIdle()
        assertTrue("USB chosen, none connected", s.auto.micDead && shows("Not connected") && shows(Msg.MIC_USB_MISSING))
        c.autoStep(1); rule.waitForIdle(); assertEquals("Level refused", 0, s.auto.step)
        c.measurePositions(); assertFalse("no measurement", c.running)
        c.startVolumeCheck(); rule.waitForIdle(); assertEquals(Msg.VOLUME_NO_MIC, s.vcheck.error)
        // the head-unit microphone, silent in the level check
        set { it.copy(auto = it.auto.copy(usbMic = false, intSilent = true, intCheckedAt = System.currentTimeMillis())) }
        assertTrue(s.auto.micDead && shows("No sound in the level check at") && shows(Msg.MIC_INT_DEAD))
        tap("Details"); assertTrue("the test facts", shows("got only silence"))
        // a USB microphone connected: the step opens
        c.usbForTest = true; c.refreshMics(); c.setMic(true); rule.waitForIdle()
        assertFalse(s.auto.micDead)
        c.autoStep(1); rule.waitForIdle(); assertEquals(1, s.auto.step)
        assertFalse("Measure waits for a level in range", s.auto.levelOk)
    }

    @Test fun `TELL-67 the level check result of the head-unit microphone`() {
        assertTrue(Controller.micSilent(FloatArray(48_000)))
        assertFalse(Controller.micSilent(FloatArray(48_000) { if (it % 2 == 0) 0.01f else -0.01f }))
        assertEquals("Not checked: the microphone is not allowed yet", intMicSub(AutoTune(), false))
        assertTrue(intMicSub(AutoTune(intSilent = true, intCheckedAt = 1L), true).startsWith("No sound in the level check at"))
        assertEquals(Msg.MIC_INT_DEAD, micDeadText(AutoTune(usbMic = false, intSilent = true)))
        assertEquals(Msg.MIC_USB_MISSING, micDeadText(AutoTune(usbMic = true, usbPresent = false)))
    }

    @Test fun `review the Mic spectrum with no USB microphone draws nothing and says so`() {
        start { it.copy(full = true) }
        c.usbForTest = false; c.refreshMics(); c.setSpectrum(SpectrumKind.MIC); rule.waitForIdle()
        assertEquals(Msg.MIC_NO_USB, s.spectrumNote)
        assertTrue(shows(Msg.MIC_NO_USB))
    }

    // ======================================================== header stability and revert (owner 2026-12-13)

    private fun box(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
    private fun edit() = set { st -> st.copy(bands = st.bands.mapIndexed { i, b -> if (i == 0) b.copy(gain = b.gain + 1.0) else b }) }

    @Test fun `NAV-43 the header controls keep their place when the tune changes, Basic`() = headerStays(false)
    @Test fun `NAV-43 the header controls keep their place when the tune changes, Full`() = headerStays(true)
    private fun headerStays(full: Boolean) {
        run {
            start { it.copy(full = full) }
            val keys = listOf("Basic", "Full", "Preset saved") + if (full) listOf("A", "Bypass") else listOf("A/B and 6 more in Full")
            val before = keys.associateWith { box(it) }
            val chooser = rule.onAllNodes(hasContentDescription("Preset:", substring = true))[0].fetchSemanticsNode().boundsInRoot
            edit(); assertTrue(s.dirty)
            keys.filter { it != "Preset saved" }.forEach { assertEquals("$it moved (full=$full)", before[it], box(it)) }
            assertEquals("the chooser keeps its width", chooser, rule.onAllNodes(hasContentDescription("Preset:", substring = true))[0].fetchSemanticsNode().boundsInRoot)
        }
    }

    @Test fun `STATE-07 Revert in the header goes back to the saved curve in one step, with Undo`() {
        start()
        assertFalse("no Revert without changes", shows("Revert"))
        val saved = s.bands
        repeat(3) { edit() }
        assertTrue(shows("changed")); assertTrue(shows("Revert"))
        tapDesc("Revert to saved")
        assertEquals(saved, s.bands); assertFalse(s.dirty)
        assertTrue(shows("Reverted to saved"))
        tap("Undo")
        assertTrue("Undo brings the edits back", s.dirty)
    }

    @Test fun `STATE-07 the preset menu reverts the preset in use with no dialog`() {
        start()
        val saved = s.bands
        edit()
        tapDesc("Preset:")
        tap("Revert to saved")
        assertEquals(saved, s.bands); assertEquals(null, s.dialog)
        edit()
        c.requestLoad(s.activeId); rule.waitForIdle()
        assertEquals("a pick of the preset in use reverts it", saved, s.bands); assertEquals(null, s.dialog)
    }

    @Test fun `NAV-43 on Presets the first button holds its place for the preset in use`() {
        start { it.copy(screen = Screen.PRESETS) }
        assertTrue(shows("Revert to saved"))
        val r = box("Rename…")
        edit()
        assertEquals(r, box("Rename…"))
    }

    // ======================================================== open items (owner 2026-12-13: "fix the not-done items too")

    @Test fun `COPY-04 Save names the preset, so on other screens it cannot read as their settings`() {
        start { it.copy(screen = Screen.SPEAKERS) }
        assertTrue(shows("Preset saved"))
        edit(); assertTrue(shows("Save preset"))
    }

    @Test fun `STATE-07 HK amp rows go back to the centre in one tap, with Undo`() {
        start { it.copy(screen = Screen.SPEAKERS, amp = "hk", hk = com.soundstage.dsp.state.HkAmp(true, 38, 13, 10, 10, 10, 10)) }
        c.setTab(Screen.SPEAKERS, 2); rule.waitForIdle()
        tapDesc("Centre fade")
        assertEquals(10, s.hk.fade); assertTrue(shows("Fade centred"))
        tap("Undo"); assertEquals(13, s.hk.fade)
        // the balance is at the centre: its button is off, never hidden
        rule.onAllNodes(hasContentDescription("Centre balance"))[0].assertIsNotEnabled()
    }

    @Test fun `NAV-43 each bank keeps its own selected band`() {
        start { it.copy(amp = "ext", full = true) }
        c.setEqBank(false, false); c.select(2); rule.waitForIdle()
        c.setEqBank(false, true); assertEquals(0, s.sel)
        c.select(4); c.setEqBank(false, false); assertEquals("front comes back on band 3", 2, s.sel)
        c.setEqBank(false, true); assertEquals("rear comes back on band 5", 4, s.sel)
    }

    @Test fun `NAV-43 Basic and Full keep every shared control in place, HK amp`() = viewsStay("hk")
    @Test fun `NAV-43 Basic and Full keep every shared control in place, Linked Front Rear`() = viewsStay("ext")
    private fun viewsStay(amp: String) {
        start { it.copy(amp = amp, full = false) }
        val keys = listOf("Basic", "Full", "Preset saved", "Off", "Media", "Frequency", "Gain") + if (amp == "ext") listOf("Linked", "Rear") else emptyList()
        val chooser = { rule.onAllNodes(hasContentDescription("Preset:", substring = true))[0].fetchSemanticsNode().boundsInRoot }
        val before = keys.associateWith { box(it) }; val ch = chooser()
        c.setFull(true); rule.waitForIdle()
        keys.forEach { assertEquals("$it moved to Full ($amp)", before[it], box(it)) }
        assertEquals("the chooser keeps its place and width", ch, chooser())
        edit(); keys.filter { it != "Preset saved" }.forEach { assertEquals("$it moved on an edit ($amp)", before[it], box(it)) }
        assertEquals(ch, chooser())
    }

    @Test fun `NAV-43 the capture consent takes one line, its reason is in Details`() {
        start { it.copy(captureAllowed = false, spectrum = SpectrumKind.MEDIA) }
        assertTrue(shows("Allow capture"))
        assertFalse(shows(ANALYSED_HERE))
        tap("Details"); assertTrue(shows(ANALYSED_HERE))
    }
}
