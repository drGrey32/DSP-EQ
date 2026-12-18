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
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
    private fun tap(text: String, n: Int = 0) { rule.onAllNodesWithText(text, useUnmergedTree = true)[n].also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun tapDesc(d: String) { rule.onAllNodes(hasContentDescription(d, substring = true))[0].also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle() }
    private fun named(d: String) = rule.onAllNodes(hasContentDescription(d, substring = true)).fetchSemanticsNodes()

    // ======================================================== layers (NAV-11, NAV-62)

    /** DESIGN.md 10.29 (owner 2026-12-16): no Basic/Full; every control is available, the less-used ones under Advanced. */
    @Test fun `owner no Basic or Full, every EQ control is there`() {
        start()
        assertTrue("A/B", named("Compare A, B or bypass").isNotEmpty())
        assertTrue("width", shows(WIDTH_Q)); assertTrue("Fine", shows("Fine"))
        assertTrue("filter type", named("Filter type of band").isNotEmpty())
        Screen.entries.forEach { sc -> c.go(sc); rule.waitForIdle()
            assertFalse("$sc: no view switch", named("Controls").isNotEmpty() || rule.onAllNodesWithText("Basic", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                || rule.onAllNodesWithText("Full", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) }
    }

    @Test fun `STATE-16 bands never show the no-bands state`() {
        start()
        assertTrue("bands exist", s.bands.isNotEmpty())
        assertFalse("no empty text with bands", shows("No bands. Add the first band"))
        set { it.copy(sel = it.bands.size - 1) }
        assertFalse("also on another band", shows("No bands. Add the first band"))
        set { it.copy(bands = emptyList(), sel = 0) }
        assertTrue("the empty state with no bands", shows("No bands. Add the first band"))
    }

    @Test fun `owner the filter type is a pop-up button that names the type`() {
        start { it.copy(bands = presets.last().bands, savedBands = presets.last().bands, activeId = "p9") }
        assertTrue("named with its value", named("Filter type of band 1: High shelf").isNotEmpty())
        tapDesc("Filter type of band"); assertTrue("its menu", shows("Low shelf") && shows("Notch"))
    }

    @Test fun `owner every spectrum source is offered`() {
        assertEquals(listOf(SpectrumKind.OFF, SpectrumKind.MEDIA, SpectrumKind.MIC, SpectrumKind.CHIP), spectrumKinds(UiState()))
    }

    @Test fun `NAV-63 Appearance is in Settings, Display, with Automatic first`() {
        start { it.copy(screen = Screen.SETTINGS) }
        assertTrue(shows("Appearance")); assertTrue(shows("Automatic")); assertTrue(shows("Night")); assertTrue(shows("Day"))
        assertTrue("no theme tile in the sidebar", named("Theme:").isEmpty())
    }

    // ======================================================== preset dropdown (owner 2026-12-12)

    @Test fun `owner the preset chooser opens a dropdown and a pick goes through the unsaved-changes dialog`() {
        start()
        tapDesc("Choose a preset")
        assertTrue("menu open", shows("Manage presets") && shows("Second tune") && shows("Revert to saved"))
        assertEquals("still on Tune", Screen.EQ, s.screen)
        tap("Second tune"); assertEquals("loaded", "p9", s.activeId)
        c.step(0, 'g', 1); rule.waitForIdle(); assertTrue(s.dirty)
        tapDesc("Choose a preset"); assertTrue(shows("Edited"))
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
        start { it.copy(chipWritable = false, exact = true) }
        assertTrue(shows(CHIP_STEPS)); assertFalse(shows(CHIP_DETAILS))
        tap("Details"); assertTrue("open", shows(CHIP_DETAILS))
        tap("Details"); assertFalse("closed", shows(CHIP_DETAILS))
    }

    @Test fun `10_29_7 no help toggletip on Loudness`() {
        start { it.copy(screen = Screen.SOUND) }
        assertFalse(rule.onAllNodesWithContentDescription("About loudness").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `10_29_7 no help toggletip on the filter type or the capture consent`() {
        start { it.copy(captureAllowed = false, spectrum = SpectrumKind.MEDIA) }
        assertFalse(rule.onAllNodesWithContentDescription("About type and width").fetchSemanticsNodes().isNotEmpty())
        assertFalse(shows("Details"))
    }

    @Test fun `CALM-12 the chip limit is one plain line with closed details`() {
        start { it.copy(chipWritable = false) }
        assertTrue(shows("Steps of 1 dB: the head unit limits the equalizer."))
        assertFalse(shows("refused direct access"))
        tap("Details"); assertTrue("details open", shows("refused direct access"))
    }

    // ======================================================== labels

    /** DESIGN.md 10.29.5: no axis caption; "dB" after the +12 label and "Hz" after the first frequency label. */
    @Test fun `COPY-02 width is Width (Q) and the axis units are on the labels`() {
        assertEquals("Width (Q)", numberLabel('q'))
        start { it }
        assertTrue(shows("Width (Q)"))
        assertTrue("the top label with its unit", rule.onAllNodesWithText("+12\u00A0dB", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue("the first frequency with its unit", rule.onAllNodesWithText("20\u00A0Hz", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertFalse("no axis caption", shows("Frequency in Hz, gain in dB"))
        c.dialog(Dialog.Number('q', 0)); rule.waitForIdle()
        assertTrue(shows("Enter width (Q)") && shows("Set width"))
    }

    @Test fun `review exact filters off stops the chip spectrum`() {
        start { it.copy(spectrum = SpectrumKind.CHIP, exact = true) }
        c.setExact(false); rule.waitForIdle()
        assertEquals(SpectrumKind.OFF, s.spectrum)
    }

    // ======================================================== microphones (head-unit test 2026-12-12)

    @Test fun `TELL-67 no working microphone keeps Level, Measure and the volume check off`() {
        start { it.copy(sheet = com.soundstage.dsp.state.Sheet.AUTO) }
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
        start { it }
        c.usbForTest = false; c.refreshMics(); c.setSpectrum(SpectrumKind.MIC); rule.waitForIdle()
        assertEquals(Msg.MIC_NO_USB, s.spectrumNote)
        assertTrue(shows(Msg.MIC_NO_USB))
    }

    // ======================================================== header stability and revert (owner 2026-12-13)

    private fun box(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
    private fun edit() = set { st -> st.copy(bands = st.bands.mapIndexed { i, b -> if (i == 0) b.copy(gain = b.gain + 1.0) else b }) }

    @Test fun `NAV-43 the toolbar controls keep their place when the tune changes`() {
        start()
        val keys = listOf("A", "Bypass", "Auto-tune")
        val before = keys.associateWith { box(it) }
        val save = rule.onAllNodes(hasContentDescription("Save preset"))[0].fetchSemanticsNode().boundsInRoot
        val title = rule.onAllNodes(hasContentDescription("Preset:", substring = true))[0].fetchSemanticsNode().boundsInRoot
        edit(); assertTrue(s.dirty); assertTrue("Edited after the name", shows("Edited"))
        keys.forEach { assertEquals("$it moved", before[it], box(it)) }
        assertEquals("Save keeps its place", save, rule.onAllNodes(hasContentDescription("Save preset"))[0].fetchSemanticsNode().boundsInRoot)
        assertEquals("the title keeps its start", title.left, rule.onAllNodes(hasContentDescription("Preset:", substring = true))[0].fetchSemanticsNode().boundsInRoot.left)
        // no separate Revert button (DESIGN.md 10.29.3): it is in the preset menu
        assertFalse(shows("Revert"))
    }

    @Test fun `STATE-07 the preset menu reverts the preset in use with no dialog`() {
        start()
        val saved = s.bands
        edit()
        tapDesc("Preset:")
        tap("Revert to saved")
        assertEquals(saved, s.bands); assertEquals(null, s.dialog)
        assertTrue(shows("Reverted to saved")); tap("Undo"); assertTrue("Undo brings the edit back", s.dirty)
        c.revert(); rule.waitForIdle()
        edit()
        c.requestLoad(s.activeId); rule.waitForIdle()
        assertEquals("a pick of the preset in use reverts it", saved, s.bands); assertEquals(null, s.dialog)
    }

    @Test fun `NAV-43 on Presets the first button holds its place for the preset in use`() {
        start { it.copy(screen = Screen.PRESETS) }
        // the preset in use has no Load row: "In use" says it, Revert is in the EQ title menu (DESIGN.md 10.35)
        assertFalse(shows("Revert to saved")); assertTrue(rule.onAllNodesWithText("Load", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        val r = box("Rename…")
        edit()
        assertEquals(r, box("Rename…"))
    }

    // ======================================================== open items (owner 2026-12-13: "fix the not-done items too")

    /** DESIGN.md 10.29.3: Save is on EQ only (the other sections apply at once); its spoken name names the preset. */
    @Test fun `COPY-04 Save is on EQ only and is said as Save preset`() {
        start { it.copy(screen = Screen.SPEAKERS) }
        edit(); assertTrue("no Save on Speakers", named("Save preset").isEmpty())
        c.go(Screen.EQ); rule.waitForIdle()
        assertTrue(named("Save preset").isNotEmpty()); assertTrue(shows("Save"))
    }

    /** DESIGN.md 10.29.7: one "Reset" for each section replaces the "Centre" buttons; one step, with Undo (STATE-07). */
    @Test fun `STATE-07 Reset puts balance and fade and the tone back in one tap, with Undo`() {
        start { it.copy(screen = Screen.SPEAKERS, amp = "hk", hk = com.soundstage.dsp.state.HkAmp(true, 38, 13, 12, 14, 10, 7)) }
        assertTrue("no Centre buttons", rule.onAllNodesWithText("Centre", useUnmergedTree = true).fetchSemanticsNodes().none { n ->
            n.config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick) })
        tapDesc("Reset balance and fade")
        assertEquals(10, s.hk.fade); assertEquals(10, s.hk.bal); assertTrue(shows("Balance and fade centred"))
        tap("Undo"); assertEquals(13, s.hk.fade); assertEquals(12, s.hk.bal)
        c.centreBalanceFade(); rule.waitForIdle()
        // at the centre the Reset is off, never hidden
        rule.onAllNodes(hasContentDescription("Reset balance and fade"))[0].assertIsNotEnabled()
        c.go(Screen.SOUND); rule.waitForIdle()
        tapDesc("Reset tone")
        assertEquals(10, s.hk.bass); assertEquals(10, s.hk.treble); assertTrue(shows("Tone reset"))
        tap("Undo"); assertEquals(14, s.hk.bass); assertEquals(7, s.hk.treble)
    }

    @Test fun `NAV-43 each bank keeps its own selected band`() {
        start { it.copy(amp = "ext") }
        c.setEqBank(false, false); c.select(2); rule.waitForIdle()
        c.setEqBank(false, true); assertEquals(0, s.sel)
        c.select(4); c.setEqBank(false, false); assertEquals("front comes back on band 3", 2, s.sel)
        c.setEqBank(false, true); assertEquals("rear comes back on band 5", 4, s.sel)
    }

    @Test fun `NAV-43 an edit moves no shared control, HK amp`() = viewsStay("hk")
    @Test fun `NAV-43 an edit moves no shared control, Linked Front Rear`() = viewsStay("ext")
    private fun viewsStay(amp: String) {
        start { it.copy(amp = amp) }
        val keys = listOf("A", "Bypass", "Frequency", "Gain") + if (amp == "ext") listOf("Linked", "Rear") else emptyList()
        val spectrum = { rule.onAllNodes(hasContentDescription("Spectrum:", substring = true))[0].fetchSemanticsNode().boundsInRoot }
        val before = keys.associateWith { box(it) }; val sp = spectrum()
        edit(); keys.forEach { assertEquals("$it moved on an edit ($amp)", before[it], box(it)) }
        assertEquals("the spectrum pop-up keeps its place and width", sp, spectrum())
        c.setSpectrum(SpectrumKind.OFF); rule.waitForIdle()
        assertEquals("the spectrum pop-up keeps its width for any source", sp, spectrum())
    }

    @Test fun `NAV-43 the capture consent takes one line with its button`() {
        start { it.copy(captureAllowed = false, spectrum = SpectrumKind.MEDIA) }
        assertTrue(shows(CAPTURE_OFF)); assertTrue(shows("Allow capture"))
        assertFalse(shows(ANALYSED_HERE))
    }
}
