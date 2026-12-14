package com.soundstage.dsp.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.audio.SpectrumKind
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.log10

/**
 * Owner requests of 2026-12-14, with the head unit's photos (Tune, font size 1.25, no capture consent): the EQ graph takes the
 * room, so the bands can be tuned with a finger (plot +12 to −12 dB at least 300 dp); the screen does not scroll while a band
 * is dragged, and nothing else on it moves; the handle follows the finger 1:1. Run at font size 1.0, 1.25 (the owner's
 * setting) and 2.0 (where Tune scrolls).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
open class TuneRoomTest {
    open val fontScale = 1f
    @org.junit.Before fun font() { org.robolectric.RuntimeEnvironment.setFontScale(fontScale) }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var c: Controller
    private lateinit var memory: UiMemory
    private val s get() = c.state.value
    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) = then(); override fun askLocationPermission(then: () -> Unit) = then(); override fun pickQrImage() {}
    }
    private val presets = listOf(Preset("stock", "Head-unit equalizer", PresetKind.STOCK, List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -2.0, 2.0) })) +
        PresetStore.defaults()
    /** The owner's head unit: HK amp, the recommended tune, Media spectrum. */
    private fun base() = UiState(start = Start.Ready, presets = presets, activeId = "rec3", bands = presets[1].bands, savedBands = presets[1].bands,
        chipWritable = true, hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, fx = KNOWN_FX, checks = KNOWN_CHECKS, carProtocol = 439,
        volume = VolumeState(14, 78), amp = "hk", captureAllowed = true, theme = ThemeMode.NIGHT, spectrum = SpectrumKind.MEDIA)
    private fun start(st: (UiState) -> UiState = { it }) {
        c = Controller(ApplicationProvider.getApplicationContext()); c.usbForTest = true
        c.setStateForTest(st(base()))
        memory = UiMemory()
        rule.setContent { val st2 by c.state.collectAsState(); Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, st2, host, memoryForTest = memory) } }
        rule.waitForIdle()
    }
    private fun set(f: (UiState) -> UiState) { c.setStateForTest(f(s)); rule.waitForIdle() }
    private fun dp(px: Float) = px / rule.density.density
    private fun text(t: String): Rect = rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().let { assertTrue("found: $t", it.isNotEmpty()); it[0].boundsInRoot }
    private fun desc(d: String): Rect = rule.onAllNodes(hasContentDescription(d, substring = true), useUnmergedTree = true).fetchSemanticsNodes()
        .let { assertTrue("found: $d", it.isNotEmpty()); it[0].boundsInRoot }
    /** The plot height: from the +12 dB label to the −12 dB label (both sit on their grid line). */
    private fun plotDp() = dp(text("−12").top - text("+12").top)
    /** The handle of band [n] (1-based): the small node named "Band n," inside the curve (not the chip, not the curve's own name). */
    private fun handle(n: Int): Rect { val curve = desc("Equalizer curve")
        return rule.onAllNodes(hasContentDescription("Band $n,", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.boundsInRoot }.first { curve.contains(it.center) && it.width < curve.width / 4 } }
    /** Every node with a name or a text, with its place: what must not move while a band is dragged. */
    private fun places(): Map<String, Rect> {
        val seen = HashMap<String, Int>()
        return rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("named") { it.config.contains(SemanticsProperties.ContentDescription) || it.config.contains(SemanticsProperties.Text) },
            useUnmergedTree = true).fetchSemanticsNodes().associate { n ->
            val k = (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "")
            val key = k + "#" + (seen.merge(k, 1, Int::plus)); key to n.boundsInRoot }
    }

    // ---------- the room of the graph (LAYOUT-24, A11Y-13, TELL-83: the one task of Tune is the curve)
    private fun plotAtLeast(min: Float, what: String) = assertTrue("$what: plot ${plotDp()} dp", plotDp() >= min)
    @Test fun `LAYOUT-24 the plot is at least 300 dp in Basic and Full, with and without the capture consent, with a message`() {
        // where the screen scrolls (font size 2.0) the plot keeps 300 dp too
        start { it.copy(full = false, captureAllowed = false) }
        plotAtLeast(300f, "Basic, no consent")
        set { it.copy(full = true) }; plotAtLeast(300f, "Full, no consent")
        set { it.copy(captureAllowed = true) }; plotAtLeast(300f, "Full, consent")
        set { it.copy(full = false) }; plotAtLeast(300f, "Basic, consent")
        set { it.copy(toast = Toast("Deleted band 3") {}) }; plotAtLeast(300f, "Basic, consent, message")
        set { it.copy(full = true, captureAllowed = false) }; plotAtLeast(300f, "Full, no consent, message")
    }
    @Test fun `LAYOUT-14 the plot keeps its place and size when the consent, a caution or a message comes`() {
        // up to font size 1.3 the cautions are in the row at the top of the well; from 1.3 they are a block above it, which
        // grows (the screen scrolls there)
        if (fontScale > TUNE_SCROLL_FS) return
        start { it.copy(full = true, captureAllowed = false) }
        val p0 = text("+12") to text("−12")
        set { it.copy(captureAllowed = true) }; assertEquals(p0, text("+12") to text("−12"))
        set { it.copy(toast = Toast("Deleted band 3") {}) }; assertEquals(p0, text("+12") to text("−12"))
        set { it.copy(chipError = 2.0, dynamicDropped = true) }; assertEquals(p0, text("+12") to text("−12"))
        set { it.copy(full = false) }; assertEquals("Basic and Full", p0, text("+12") to text("−12"))
    }
    @Test fun `A11Y-13 Tune needs no scroll up to font size 1_3`() {
        start { it.copy(full = true, captureAllowed = false) }
        if (fontScale <= TUNE_SCROLL_FS) {
            assertEquals("no scroll: the Tune scroll is not in use", 0, memory.tuneScroll.viewportSize)
            // the last row is in the app area: Fine and the tiles end above its bottom (640 − 16 dp)
            assertTrue("Fine in view", dp(desc("Fine steps").bottom) <= 624.5f)
            assertTrue("the gain tile in view", dp(desc("More gain").bottom) <= 624.5f)
        } else assertTrue("scrolls from font size 1.3", memory.tuneScroll.maxValue > 0)
    }

    // ---------- a drag on the graph (owner 2026-12-14: no scroll while tuning; MOT-27, A11Y-24, DATA-55)
    /** Drags the handle of band [n] by [dx], [dy] dp in [steps] moves; checks after each that nothing else moved, then lifts. */
    private fun dragHandle(n: Int, dx: Float, dy: Float, steps: Int = 12, check: (Offset) -> Unit = {}) {
        val h = handle(n); val d = rule.density.density
        var at = h.center
        rule.onRoot().performTouchInput { down(at) }
        repeat(steps) {
            at += Offset(dx * d / steps, dy * d / steps)
            rule.onRoot().performTouchInput { moveTo(at) }
            rule.waitForIdle(); check(at)
        }
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
    }
    @Test fun `MOT-27 DATA-55 a handle drag changes the band, follows the finger 1_1 and moves nothing else, and nothing scrolls`() {
        start { it.copy(full = true, sel = 0) }
        val b0 = s.editBands[2]
        val before = places()
        val fixed = before.filterKeys { k -> !k.startsWith("Band ") && !k.startsWith("Equalizer curve") && !k.startsWith("Spectrum,") && !k.startsWith("Total") &&
            // the values of the dragged band change in place: its chip and tiles keep their boxes
            !k.matches(Regex("^[−+]?\\d.*")) && !k.startsWith("Enter ") && !k.startsWith("Add band") &&
            !k.matches(Regex("^(Hz|kHz|dB)#.*")) }
        var moved = 0
        dragHandle(3, 60f, -50f) { finger ->
            // the handle stays under the finger, at the offset it was taken (1:1; no jump on touch-down)
            val h = handle(3)
            assertTrue("handle at the finger: ${dp(abs(h.center.x - finger.x))} dp, ${dp(abs(h.center.y - finger.y))} dp",
                dp(abs(h.center.x - finger.x)) < 2.5f && dp(abs(h.center.y - finger.y)) < 2.5f || s.editBands[2] == b0)
            if (s.editBands[2] != b0) moved++
            val now = places()
            fixed.forEach { (k, r) -> now[k]?.let { assertEquals("$k moved during the drag", r.topLeft, it.topLeft) } }
            assertEquals("no scroll of Tune", 0, memory.tuneScroll.value)
        }
        assertTrue("the handle moved with the finger in most steps: $moved", moved >= 8)
        val b1 = s.editBands[2]
        assertTrue("the frequency went up: ${b0.freq} to ${b1.freq}", b1.freq > b0.freq)
        assertTrue("the gain went up: ${b0.gain} to ${b1.gain}", b1.gain > b0.gain)
        // 1:1: 60 dp to the right is 60 / plot width of 3 decades, 50 dp up is 50 / plot height of 24 dB
        val wDp = dp(desc("Equalizer curve").width); val hDp = plotDp()
        assertEquals("frequency 1:1", log10(b0.freq / 20) / 3 + 60.0 / wDp, log10(b1.freq / 20) / 3, 0.004)
        assertEquals("gain 1:1", b0.gain + 50.0 / hDp * 24, b1.gain, 0.15)
        assertEquals("band 3 is selected", 2, s.sel)
        assertEquals("no scroll of Tune after the drag", 0, memory.tuneScroll.value)
        val after = places()
        fixed.forEach { (k, r) -> after[k]?.let { assertEquals("$k moved after the drag", r.topLeft, it.topLeft) } }
    }
    @Test fun `MOT-27 a drag on the graph background changes nothing and scrolls nothing`() {
        start { it.copy(full = true) }
        val bands = s.editBands; val before = places()
        val curve = desc("Equalizer curve")
        // a point far from every handle: low in the plot between two bands
        val at0 = Offset(curve.left + curve.width * 0.3f, curve.bottom - 8 * rule.density.density)
        rule.onRoot().performTouchInput { down(at0); moveBy(Offset(0f, -200f)); moveBy(Offset(0f, -200f)); moveBy(Offset(0f, 300f)); up() }
        rule.waitForIdle()
        assertEquals("no band changed", bands, s.editBands)
        assertEquals("no scroll of Tune", 0, memory.tuneScroll.value)
        assertEquals("nothing moved", before, places())
    }
    @Test fun `COMP-27 Fine still makes the steps smaller after the graph change`() {
        start { it.copy(full = true, sel = 2) }
        val f0 = s.editBands[2].freq
        c.step(2, 'f', 1); val coarse = s.editBands[2].freq / f0
        c.setFine(true); rule.waitForIdle()
        val f1 = s.editBands[2].freq; c.step(2, 'f', 1); val fine = s.editBands[2].freq / f1
        assertTrue("fine step $fine smaller than $coarse", fine < coarse && fine > 1.0)
    }
}

/** At font size 1.25, the owner's setting. */
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class TuneRoomLargeTextTest : TuneRoomTest() { override val fontScale = 1.25f }
/** At font size 2.0: Tune scrolls, and a drag on the graph still never scrolls it. */
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class TuneRoomHugeTextTest : TuneRoomTest() { override val fontScale = 2f }
