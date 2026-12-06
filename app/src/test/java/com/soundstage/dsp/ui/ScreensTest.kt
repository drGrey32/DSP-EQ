package com.soundstage.dsp.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.state.Ab
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Dialog
import com.soundstage.dsp.state.HkAmp
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.SpeakerState
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.ThemeMode
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.VolumeState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws each screen at the head unit's app area (1333 × 640 dp at density 240) and saves PNGs for review. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1333dp-h640dp-land-hdpi", sdk = [34])
open class ScreensTest {
    /** Android font size (Settings, Display). The owner's head unit uses 1.25. */
    open val fontScale = 1f
    open val suffix = ""
    @org.junit.Before fun font() { org.robolectric.RuntimeEnvironment.setFontScale(fontScale) }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) {}; override fun askLocationPermission(then: () -> Unit) {}; override fun pickQrImage() {}
    }

    private fun base(night: Boolean) = UiState(
        start = Start.Ready, theme = if (night) ThemeMode.NIGHT else ThemeMode.DAY,
        presets = listOf(Preset("stock", "Current head-unit EQ", PresetKind.STOCK, List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -2.0, 2.0) })) + PresetStore.defaults(),
        activeId = "rec3", bands = PresetStore.defaults()[0].bands, savedBands = PresetStore.defaults()[0].bands, chipWritable = true,
        hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, carProtocol = 439, volume = VolumeState(14, 78), captureAllowed = true)

    private fun shot(name: String, s: UiState) {
        val c = Controller(ApplicationProvider.getApplicationContext())
        rule.setContent { Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, s, host) } }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(dir, "$name$suffix.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun tuneNight() = shot("tune-night", base(true))
    @Test fun tuneDay() = shot("tune-day", base(false))
    @Test fun tuneNoCapture() = shot("tune-nocapture", base(true).copy(captureAllowed = false))
    @Test fun tuneCaptureBlocked() = shot("tune-blocked", base(true).copy(spectrumNote = "This app blocks capture: chip spectrum shown"))
    @Test fun tuneBypass() = shot("tune-bypass", base(true).copy(ab = Ab.BYPASS))
    @Test fun speakers() = shot("speakers", base(true).copy(screen = Screen.SPEAKERS))
    @Test fun auto() = shot("auto", base(true).copy(screen = Screen.AUTO))
    @Test fun fx() = shot("fx", base(true).copy(screen = Screen.FX))
    @Test fun presets() = shot("presets", base(true).copy(screen = Screen.PRESETS))
    @Test fun system() = shot("system", base(true).copy(screen = Screen.SYSTEM))
    @Test fun startNoService() = shot("start-noservice", base(true).copy(start = Start.NoService))
    @Test fun startUpdated() = shot("start-updated", base(true).copy(start = Start.Updated("2026-11-20", "2026-12-04", "Recommended v3, WRX HK", false)))
    @Test fun presetsBHint() = shot("presets-bhint", base(true).copy(screen = Screen.PRESETS, bHint = true))
    @Test fun unsavedDialog() = shot("unsaved", base(true).copy(screen = Screen.PRESETS, bands = listOf(Band(BandType.BELL, 99.0, 1.0, 1.0)), dialog = Dialog.Unsaved("flat")))
    @Test fun band16() = shot("band16", base(true).copy(bands = List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -1.0, 1.4) }, sel = 15, unconfirmed = setOf(15)))
    @Test fun speakers1() = shot("speakers-1", base(true).copy(screen = Screen.SPEAKERS, spkTab = 1))
    @Test fun speakers2() = shot("speakers-2", base(true).copy(screen = Screen.SPEAKERS, spkTab = 2))
    @Test fun speakers3() = shot("speakers-3", base(true).copy(screen = Screen.SPEAKERS, spkTab = 3))
    @Test fun speakersNotRead0() = shot("speakers-notread-0", base(true).copy(screen = Screen.SPEAKERS, spkTab = 0, speakers = SpeakerState(), hk = HkAmp(present = true)))
    @Test fun speakersNotRead1() = shot("speakers-notread-1", base(true).copy(screen = Screen.SPEAKERS, spkTab = 1, speakers = SpeakerState(), hk = HkAmp(present = true)))
    @Test fun speakersNotRead2() = shot("speakers-notread-2", base(true).copy(screen = Screen.SPEAKERS, spkTab = 2, speakers = SpeakerState(), hk = HkAmp(present = true)))
    @Test fun speakersNotRead3() = shot("speakers-notread-3", base(true).copy(screen = Screen.SPEAKERS, spkTab = 3, speakers = SpeakerState(), hk = HkAmp(present = true)))
    @Test fun fx1() = shot("fx-1", base(true).copy(screen = Screen.FX, fxTab = 1))
    @Test fun fx2() = shot("fx-2", base(true).copy(screen = Screen.FX, fxTab = 2))
    @Test fun fx3() = shot("fx-3", base(true).copy(screen = Screen.FX, fxTab = 3))
    @Test fun system1() = shot("system-1", base(true).copy(screen = Screen.SYSTEM, sysTab = 1))
    @Test fun system2() = shot("system-2", base(true).copy(screen = Screen.SYSTEM, sysTab = 2))
    @Test fun system3() = shot("system-3", base(true).copy(screen = Screen.SYSTEM, sysTab = 3))
    @Test fun unsavedReadOnly() = shot("unsaved-ro", base(true).copy(screen = Screen.PRESETS, activeId = "flat", bands = listOf(Band(BandType.BELL, 99.0, 1.0, 1.0)), dialog = Dialog.Unsaved("rec3")))
    @Test fun dialog() = shot("dialog", base(true).copy(screen = Screen.PRESETS, dialog = Dialog.Rename("rec3", "Recommended v3, WRX HK")))
    @Test fun qr() = shot("qr", base(true).copy(screen = Screen.PRESETS, dialog = Dialog.Qr("Recommended v2", "{\"format\":\"soundstage-preset\",\"version\":1,\"chip\":\"C32107\"}")))
}

/** The same screens at font size 1.25, as on the owner's head unit (2026-12-06). */
class ScreensLargeTextTest : ScreensTest() { override val fontScale = 1.25f; override val suffix = "-fs125" }
