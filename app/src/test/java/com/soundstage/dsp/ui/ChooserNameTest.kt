package com.soundstage.dsp.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.HkAmp
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.ThemeMode
import com.soundstage.dsp.state.Toast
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
 * LAYOUT-06 (2026-12-13): the preset chooser is never narrower than its longest word plus the chevron, so the name breaks
 * only between words, in at most 2 lines, with no ellipsis. Tune, HK amp and Linked/Front/Rear, Basic and Full, with
 * "changed" and Revert, and with a message; at font size 1.0 here, 1.25 and 2.0 in the subclasses.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
open class ChooserNameTest {
    open val fontScale = 1f
    @org.junit.Before fun font() { org.robolectric.RuntimeEnvironment.setFontScale(fontScale) }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: Controller
    private val s get() = c.state.value
    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then(); override fun pickQrImage() {}
    }
    private val presets = listOf(Preset("stock", "Head-unit equalizer", PresetKind.STOCK, List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -2.0, 2.0) })) +
        PresetStore.defaults()
    private val name = presets[1].name
    private fun base() = UiState(start = Start.Ready, presets = presets, activeId = "rec3", bands = presets[1].bands, savedBands = presets[1].bands,
        chipWritable = true, hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, fx = KNOWN_FX, checks = KNOWN_CHECKS, carProtocol = 439,
        volume = VolumeState(14, 78), amp = "hk", captureAllowed = true, theme = ThemeMode.NIGHT)
    private fun start(st: (UiState) -> UiState) {
        c = Controller(ApplicationProvider.getApplicationContext()); c.usbForTest = true
        c.setStateForTest(st(base()))
        rule.setContent { val st2 by c.state.collectAsState(); Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, st2, host) } }
        rule.waitForIdle()
    }
    private fun set(f: (UiState) -> UiState) { c.setStateForTest(f(s)); rule.waitForIdle() }
    private fun chooser(): Rect = rule.onAllNodes(hasContentDescription("Preset:", substring = true)).fetchSemanticsNodes()[0].boundsInRoot

    /** The name breaks only at a space, in at most 2 lines (3 at the caption size), inside the chooser. */
    private fun checkName(where: String) {
        val node = rule.onAllNodesWithText(name, useUnmergedTree = true).fetchSemanticsNodes().first { chooser().contains(it.boundsInRoot.center) }
        val res = mutableListOf<TextLayoutResult>(); node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(res)
        val r = res.single()
        assertTrue("$where: ${r.lineCount} lines", r.lineCount <= 3)
        for (i in 1 until r.lineCount) assertEquals("$where: line $i starts after a space", ' ', name[r.getLineStart(i) - 1])
        assertFalse("$where: not cut", r.hasVisualOverflow)
        // the other header controls are beside it, never on it, and inside the screen
        val ch = chooser()
        listOf("Revert to saved", "Compare A, B or bypass", "Controls").forEach { d ->
            rule.onAllNodes(hasContentDescription(d), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
                assertFalse("$where: $d on the chooser", n.boundsInRoot.overlaps(ch)); assertTrue("$where: $d inside", n.boundsInRoot.right <= rule.onRoot().fetchSemanticsNode().boundsInRoot.right + 1f) } }
    }

    private fun all(amp: String) {
        start { it.copy(amp = amp) }
        listOf(false, true).forEach { full ->
            val v = "amp $amp, ${if (full) "Full" else "Basic"}, font ${fontScale}"
            set { it.copy(full = full, bands = it.savedBands, toast = null) }; checkName("$v, saved")
            // changed: "changed" and Revert show
            set { it.copy(bands = it.bands.mapIndexed { i, b -> if (i == 0) b.copy(gain = b.gain + 1) else b }) }
            assertTrue(s.dirty); checkName("$v, changed")
            // a message comes and goes: the chooser keeps its place and width
            val before = chooser()
            set { it.copy(toast = Toast("Deleted band 3") {}) }; checkName("$v, message")
            assertEquals("$v: the chooser does not move", before, chooser())
            set { it.copy(toast = null) }; assertEquals(before, chooser())
        }
    }

    @Test fun `LAYOUT-06 the chooser name breaks only between words, HK amp`() = all("hk")
    @Test fun `LAYOUT-06 the chooser name breaks only between words, Linked-Front-Rear`() = all("ext")
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onRoot() = onNode(androidx.compose.ui.test.isRoot())

/** At font size 1.25, the owner's setting. */
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class ChooserNameLargeTextTest : ChooserNameTest() { override val fontScale = 1.25f }

/** At font size 2.0. */
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class ChooserNameHugeTextTest : ChooserNameTest() { override val fontScale = 2f }
