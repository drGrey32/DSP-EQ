package com.soundstage.dsp.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.HkAmp
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.ThemeMode
import com.soundstage.dsp.state.Toast
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.VolumeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Owner decisions of 2026-12-13. LAYOUT-14: no reserved empty message line under the header; a message takes the header
 * slot where the header has room, else its place in the screen, and nothing moves when it comes or goes. PLAT-30: no
 * driving lock; a moving car changes nothing. Run at font size 1.0 and, in [NoReservedLineLargeTextTest], at 1.25 (the
 * owner's setting).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
open class NoReservedLineTest {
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
    private fun base() = UiState(start = Start.Ready, presets = presets, activeId = "rec3", bands = presets[1].bands, savedBands = presets[1].bands,
        chipWritable = true, hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, fx = KNOWN_FX, checks = KNOWN_CHECKS, carProtocol = 439,
        volume = VolumeState(14, 78), amp = "hk", captureAllowed = true, theme = ThemeMode.NIGHT, full = true)
    private fun start(st: (UiState) -> UiState = { it }) {
        c = Controller(ApplicationProvider.getApplicationContext()); c.usbForTest = true
        c.setStateForTest(st(base()))
        rule.setContent { val st2 by c.state.collectAsState(); Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, st2, host) } }
        rule.waitForIdle()
    }
    private fun set(f: (UiState) -> UiState) { c.setStateForTest(f(s)); rule.waitForIdle() }
    private fun shows(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    /** A node by its spoken name: a part of it, or the whole name with a "=" prefix. */
    private fun desc(d: String): Rect = rule.onAllNodes(if (d.startsWith("=")) hasContentDescription(d.drop(1)) else hasContentDescription(d, substring = true), useUnmergedTree = true)
        .fetchSemanticsNodes().let { assertTrue("found: $d", it.isNotEmpty()); it[0].boundsInRoot }
    private fun text(t: String): Rect = rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().let { assertTrue("found: $t", it.isNotEmpty()); it[0].boundsInRoot }
    private fun dp(px: Float) = px / rule.density.density

    /** The places of [keys] (content descriptions, or text with a "t:" prefix) before, with and after the message. */
    private fun steady(keys: List<String>, message: String, on: (UiState) -> UiState, off: (UiState) -> UiState) {
        fun places() = keys.associateWith { k -> if (k.startsWith("t:")) text(k.drop(2)) else desc(k) }
        val before = places()
        set(on); assertTrue("the message shows: $message", shows(message))
        val with = places()
        keys.forEach { k -> assertEquals("$k keeps its place when the message comes", before[k], with[k]) }
        set(off); assertFalse("the message is gone: $message", shows(message))
        keys.forEach { k -> assertEquals("$k keeps its place when the message goes", before[k], places()[k]) }
    }

    private val tuneKeys = listOf("Equalizer curve", "Spectrum", "Delete band", "t:Frequency in Hz, gain in dB", "Preset:", "Compare A, B or bypass")

    @Test fun `LAYOUT-14 Tune with the HK amp, a message comes and goes and nothing moves`() {
        start()
        steady(tuneKeys, "Deleted band 3", { it.copy(toast = Toast("Deleted band 3") {}) }, { it.copy(toast = null) })
    }
    @Test fun `LAYOUT-14 Tune with Linked-Front-Rear, a message comes and goes and nothing moves`() {
        start { it.copy(amp = "ext") }
        steady(tuneKeys, "Deleted band 3", { it.copy(toast = Toast("Deleted band 3") {}) }, { it.copy(toast = null) })
        // a caution too, and bands not confirmed (J2)
        steady(tuneKeys, "Not saved", { it.copy(saveError = "Not saved", saveErrCount = 1) }, { it.copy(saveError = null) })
        steady(tuneKeys, "not confirmed", { it.copy(unconfirmed = setOf(1, 3)) }, { it.copy(unconfirmed = emptySet()) })
    }
    @Test fun `LAYOUT-14 the other screens, a message comes and goes and nothing moves`() {
        start { it.copy(screen = Screen.SPEAKERS, spkTab = 2) }
        steady(listOf("Speaker settings", "Car with its speakers", "Preset:"), "Fade centred", { it.copy(toast = Toast("Fade centred") {}) }, { it.copy(toast = null) })
        set { it.copy(screen = Screen.FX, fxTab = 0) }
        steady(listOf("=Loudness", "Preset:"), "Reverted", { it.copy(toast = Toast("Reverted to saved") {}) }, { it.copy(toast = null) })
        set { it.copy(screen = Screen.PRESETS) }
        steady(listOf("t:Recommended v3, WRX HK", "Preset:"), "Old tune", { it.copy(toast = Toast("Deleted “Old tune”") {}) }, { it.copy(toast = null) })
        set { it.copy(screen = Screen.SYSTEM, sysTab = 0) }
        steady(listOf("=Car setup", "Preset:"), "Link lost", { it.copy(linkLost = true, linkLostAt = System.currentTimeMillis()) }, { it.copy(linkLost = false) })
        set { it.copy(screen = Screen.AUTO) }
        steady(listOf("Preset:", "t:Set the level"), "Reverted", { it.copy(toast = Toast("Reverted to saved") {}) }, { it.copy(toast = null) })
    }
    @Test fun `LAYOUT-14 no empty line between the header and the next row`() {
        // the next row starts 16 dp under the header row (S.group), on Tune (HK and Linked-Front-Rear) and on a tab screen
        fun gap(next: String): Float = dp(desc(next).top - desc("Preset:").bottom)
        start()
        assertTrue("Tune HK: ${gap("Spectrum")} dp", gap("Spectrum") <= 24f)
        set { it.copy(amp = "ext") }
        assertTrue("Tune Linked-Front-Rear: ${gap("Spectrum")} dp", gap("Spectrum") <= 24f)
        set { it.copy(screen = Screen.SYSTEM, sysTab = 0) }
        assertTrue("Car setup: ${gap("=Car setup")} dp", gap("=Car setup") <= 24f)
        // and the message, where it shows in the screen, is under the header, never over a control
        set { it.copy(screen = Screen.TUNE, toast = Toast("Deleted band 3") {}) }
        val close = desc("Close")
        assertTrue("under the header", close.top >= desc("Preset:").bottom)
        assertFalse("not on the graph", close.overlaps(desc("Equalizer curve")))
        assertFalse("not on the spectrum control", close.overlaps(desc("Spectrum")))
    }

    // ---------- PLAT-30: no driving lock (owner decision 2026-12-13)
    @Test fun `PLAT-30 no driving lock, a moving car changes nothing`() {
        // the car moves at 90 km/h (the road-noise speed): every control and dialog works as when parked
        start { it.copy(fx = KNOWN_FX.copy(roadOn = true, speedKmh = 90.0)) }
        assertFalse(shows("Stop the car"))
        val n = s.bands.size
        assertTrue("Delete band is on", rule.onAllNodes(hasContentDescription("Delete band", substring = true) and isEnabled(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue("the steppers are on", rule.onAllNodes(hasContentDescription("More gain") and isEnabled() and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
        rule.onAllNodes(hasText("Bell") and hasClickAction()).fetchSemanticsNodes().let { assertTrue("the filter type is on", it.isNotEmpty()) }
        c.dialog(Dialog.Rename("rec3", "x")); rule.waitForIdle()
        assertNotNull("a dialog with text entry opens", s.dialog)
        c.dialog(null); c.dialog(Dialog.Number('f', 0)); rule.waitForIdle()
        assertNotNull("the number dialog opens", s.dialog)
        c.dialog(null); rule.waitForIdle()
        assertEquals("no band was lost", n, s.bands.size)
        // the speed comes in while a dialog is open: it stays open
        c.dialog(Dialog.Rename("rec3", "x")); set { it.copy(fx = it.fx.copy(speedKmh = 120.0)) }
        assertNotNull("the dialog stays open", s.dialog); c.dialog(null); rule.waitForIdle()
        // no lock setting
        set { it.copy(screen = Screen.SYSTEM, sysTab = 3) }
        assertFalse(shows("Lock editing while driving"))
        // nothing in the code reads a moving state
        val model = File("src/main/java/com/soundstage/dsp/state/Model.kt").readText()
        assertFalse(model.contains("val moving") || model.contains("driveLock"))
    }
    /** Head unit 2026-12-14: the first view on the device (no capture consent, Basic and Full) showed the caution one word per
     *  line, and the axis labels on top of each other. The caution is in the row at the top of the graph: at most 2 lines, never
     *  one word per line, and the graph keeps its labels. */
    @Test fun `LAYOUT-06 first use the capture caution wraps between lines, not one word per line`() {
        start { it.copy(captureAllowed = false, full = false, spectrum = com.soundstage.dsp.audio.SpectrumKind.MEDIA) }
        for (full in listOf(false, true)) {
            set { it.copy(full = full) }
            val r = text("Media capture not allowed.")
            val dp = 1.5f // hdpi
            // "Media capture" on one line at least: 2 words a line
            assertTrue("caution at least 2 words wide (Full $full): ${r.width / dp}", r.width / dp >= 100f * fontScale)
            assertTrue("caution at most 2 lines (Full $full): ${r.height / dp} dp", r.height / dp <= 2 * 20f * fontScale + 1f)
            listOf("+12", "0", "\u221212").forEach { assertTrue("axis label $it", shows(it)) }
            // no spectrum is drawn without the consent: no spectrum key (head unit 2026-12-14)
            assertFalse("no Media key", shows("Media, with this equalizer"))
        }
    }
}

/** The same at font size 1.25, the owner's setting. */
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
class NoReservedLineLargeTextTest : NoReservedLineTest() { override val fontScale = 1.25f 
}