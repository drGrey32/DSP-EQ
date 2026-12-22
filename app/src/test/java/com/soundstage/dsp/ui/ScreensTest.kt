package com.soundstage.dsp.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
    /** Night (the default) or Day (A11Y-12, TELL-55): every screen is drawn in both themes. */
    open val night = true
    @org.junit.Before fun font() { org.robolectric.RuntimeEnvironment.setFontScale(fontScale) }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = object : Host {
        override fun pickPresetFile() {}; override fun pickCalibrationFile() {}; override fun sharePreset(name: String, json: String) {}
        override fun askCapture() {}; override fun askMicPermission(then: () -> Unit) {}; override fun askLocationPermission(then: () -> Unit) {}
    }

    private fun base(night: Boolean) = UiState(
        start = Start.Ready, theme = if (night && this.night) ThemeMode.NIGHT else ThemeMode.DAY,
        presets = listOf(Preset("stock", "Current head-unit EQ", PresetKind.STOCK, List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -2.0, 2.0) })) + PresetStore.defaults(),
        activeId = "rec3", bands = PresetStore.defaults()[0].bands, savedBands = PresetStore.defaults()[0].bands, chipWritable = true,
        hk = HkAmp(true, 38, 13, 10, 10, 10, 10), speakers = KNOWN_SPEAKERS, fx = KNOWN_FX, checks = KNOWN_CHECKS, carProtocol = 439, volume = VolumeState(14, 78), captureAllowed = true)

    private fun shot(name: String, s: UiState, frame: com.soundstage.dsp.audio.SpectrumFrame? = null, open: String? = null, openText: String? = null) {
        val c = Controller(ApplicationProvider.getApplicationContext())
        // the microphone of the picture: the first step reads which one is connected, and shows its own result (10.42)
        if (s.auto.usbPresent) { c.usbForTest = true; c.usbNameForTest = "LM1"; s.micCheck.result?.let { c.keepMicCheckForTest("LM1", it) } }
        // a spectrum frame as the source sends it (the controller's flow is private: set for the picture only)
        if (frame != null) (Controller::class.java.getDeclaredField("_frame").apply { isAccessible = true }.get(c) as kotlinx.coroutines.flow.MutableStateFlow<com.soundstage.dsp.audio.SpectrumFrame?>).value = frame
        rule.setContent { Box(Modifier.size(1333.dp, 640.dp)) { AppRoot(c, s, host) } }
        rule.waitForIdle()
        // a menu opened as the driver opens it, by its button (the menu is a popup window of its own)
        if (open != null) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(open, substring = true))[0].performClick(); rule.waitForIdle() }
        if (openText != null) { rule.onAllNodes(androidx.compose.ui.test.hasText(openText))[0].performClick(); rule.waitForIdle() }
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        view.draw(canvas)
        // popups (a menu) are windows of their own: drawn over the activity at their place
        if (open != null || openText != null) runCatching {
            val g = Class.forName("android.view.WindowManagerGlobal"); val inst = g.getMethod("getInstance").invoke(null)
            @Suppress("UNCHECKED_CAST") val views = g.getDeclaredField("mViews").apply { isAccessible = true }.get(inst) as List<android.view.View>
            val base = IntArray(2).also { view.getLocationOnScreen(it) }
            views.filter { it !== view && it.isShown }.forEach { v -> val at = IntArray(2); v.getLocationOnScreen(at)
                canvas.save(); canvas.translate((at[0] - base[0]).toFloat(), (at[1] - base[1]).toFloat()); v.draw(canvas); canvas.restore() }
        }
        val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(dir, "$name$suffix.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun tuneNight() = shot("tune-night", base(true))
    @Test fun autoMeasureWait() = shot("auto-wait", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(step = 2, measuring = true, waitingNext = true, positionsDone = 2)))
    @Test fun dialogNumber() = shot("dialog-number", base(true).copy(dialog = Dialog.Number('f', 0)))
    @Test fun tuneLinkLost() = shot("tune-linklost", base(true).copy(linkLost = true, linkLostAt = System.currentTimeMillis() - 12_000))
    @Test fun startConnecting() = shot("start-connecting", base(true).copy(start = Start.Reading(0)))
    @Test fun presetsTrash() = shot("presets-trash", base(true).copy(screen = Screen.PRESETS, trash = listOf(3 to Preset("x", "Old night drive", PresetKind.USER, emptyList()))))
    @Test fun tuneDay() = shot("tune-day", base(false))
    @Test fun tuneNoCapture() = shot("tune-nocapture", base(true).copy(captureAllowed = false))
    /** The first view on the head unit (2026-12-14): no capture consent, in Full and with an Undo message, Basic and Full. */
    @Test fun tuneNoCaptureUndo() = shot("tune-nocapture-undo", base(true).copy(captureAllowed = false, toast = com.soundstage.dsp.state.Toast("Deleted band 3") {}))
    @Test fun tuneUndoBasic() = shot("tune-undo-hk1", base(true).copy(toast = com.soundstage.dsp.state.Toast("Deleted band 3") {}))
    /** The states of the design comparison (2026-12-14): consent with a live Media spectrum, Basic and Full; band 1 deleted with its
     *  Undo message (the preset is changed). */
    private val media get() = com.soundstage.dsp.audio.SpectrumFrame(com.soundstage.dsp.audio.SpectrumKind.MEDIA, DoubleArray(240) { 20 * Math.pow(1000.0, it / 239.0) },
        FloatArray(240) { (-34 - 10 * Math.log10(1 + it / 40.0) + 6 * Math.sin(it / 7.0) + 3 * Math.sin(it * 1.7)).toFloat() })
    @Test fun tuneCapBasic() = shot("tune-cap", base(true), media)
    @Test fun tuneDelUndoBasic() = shot("tune-del-undo", base(true).copy(bands = base(true).bands.drop(1), toast = com.soundstage.dsp.state.Toast("Deleted band 1") {}, undoCount = 1), media)
    /** CarPlay blocks capture: Media stays chosen and the sound chip's 16 bands are drawn, with their key (review 2026-12-12). */
    @Test fun tuneCaptureBlocked() = shot("tune-blocked", base(true).copy(spectrumNote = "This app blocks capture: sound chip spectrum shown."),
        com.soundstage.dsp.audio.SpectrumFrame(com.soundstage.dsp.audio.SpectrumKind.CHIP, DoubleArray(16) { Controller.DEFAULT_FC[it].toDouble() }, FloatArray(16) { -30f - 2f * it }))
    /** Delays on, with the surround stage on (TELL-91: the delay rings must be seen). */
    @Test fun speakersDelay() = shot("speakers-delay", base(true).copy(screen = Screen.SPEAKERS, speakers = KNOWN_SPEAKERS.copy(surround = true, seatDriver = true,
        delays = mapOf(com.soundstage.dsp.ipc.Syu.CH_FL to 12, com.soundstage.dsp.ipc.Syu.CH_FR to 0))))
    @Test fun tuneBypass() = shot("tune-bypass", base(true).copy(ab = Ab.BYPASS))
    @Test fun speakers() = shot("speakers", base(true).copy(screen = Screen.SPEAKERS))
    @Test fun auto() = shot("auto", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO))
    @Test fun fx() = shot("sound", base(true).copy(screen = Screen.SOUND))
    @Test fun presets() = shot("presets", base(true).copy(screen = Screen.PRESETS))
    @Test fun system() = shot("settings", base(true).copy(screen = Screen.SETTINGS))
    @Test fun startNoService() = shot("start-noservice", base(true).copy(start = Start.NoService))
    @Test fun startUpdated() = shot("start-updated", base(true).copy(start = Start.Updated("system UIS7865_20261120", "system UIS7865_20261204", "Recommended v3, WRX HK")))
    @Test fun presetsBHint() = shot("presets-bhint", base(true).copy(screen = Screen.PRESETS, bHint = true))
    @Test fun unsavedDialog() = shot("unsaved", base(true).copy(screen = Screen.PRESETS, bands = listOf(Band(BandType.BELL, 99.0, 1.0, 1.0)), dialog = Dialog.Unsaved("flat")))
    @Test fun band16() = shot("band16", base(true).copy(bands = List(16) { Band(BandType.BELL, Controller.DEFAULT_FC[it].toDouble(), -1.0, 1.4) }, sel = 15, unconfirmed = setOf(15)))
    @Test fun speakersNotRead0() = shot("speakers-notread", base(true).copy(screen = Screen.SPEAKERS, speakers = SpeakerState(), hk = HkAmp(present = true)))
    @Test fun unsavedReadOnly() = shot("unsaved-ro", base(true).copy(screen = Screen.PRESETS, activeId = "stock", bands = listOf(Band(BandType.BELL, 99.0, 1.0, 1.0)), dialog = Dialog.Unsaved("rec3")))
    @Test fun dialog() = shot("dialog", base(true).copy(screen = Screen.PRESETS, dialog = Dialog.Rename("rec3", "Recommended v3, WRX HK")))
    @Test fun qr() = shot("qr", base(true).copy(screen = Screen.PRESETS, dialog = Dialog.Qr(PresetStore.defaults()[0].name,
        com.soundstage.dsp.data.PresetJson.toJson(PresetStore.defaults()[0]).toString())))
    // states added by the 2026-12-07 audit
    @Test fun tuneIdle() = shot("tune-idle", base(true).copy(spectrumIdle = true))
    @Test fun tuneUnconfirmed() = shot("tune-unconfirmed", base(true).copy(unconfirmed = setOf(1, 3)))
    @Test fun tuneLowCut() = shot("tune-lowcut", base(true).copy(bands = PresetStore.defaults()[0].bands + Band(BandType.LOW_CUT, 25.0, 0.0, 0.7), sel = 6,
        speakers = KNOWN_SPEAKERS.copy(hpfFront = 40)))
    // Full view at each font size: the band row and the header must fit (10.26)
    @Test fun tuneFull() = shot("tune-sel1", base(true).copy(sel = 1))
    @Test fun tuneFullExt() = shot("tune-ext", base(true).copy(amp = "ext", sel = 1, bands = base(true).bands.mapIndexed { i, b -> if (i == 0) b.copy(gain = b.gain + 1.0) else b }))
    // the Undo toast in the header slot of a screen with Revert: Undo and Close must show (10.26)
    @Test fun speakersToast() = shot("speakers-toast", base(true).copy(screen = Screen.SPEAKERS, amp = "hk", bands = base(true).bands.mapIndexed { i, b -> if (i == 0) b.copy(gain = b.gain + 1.0) else b },
        toast = com.soundstage.dsp.state.Toast("Deleted “Night drive, wide stage 3”") {}))
    @Test fun tuneNotchKhz() = shot("tune-notch", base(true).copy(bands = listOf(Band(BandType.BELL, 1059.0, 2.0, 1.4), Band(BandType.NOTCH, 3150.0, 0.0, 4.0),
        Band(BandType.BELL, 12_500.0, -12.0, 1.4), Band(BandType.LOW_CUT, 1120.0, 0.0, 0.7)), sel = 1, chipWritable = false, exact = false))
    @Test fun tuneHeaderOther() = shot("tune-header-ext", base(true).copy(amp = "ext", activeId = "long", presets = base(true).presets + com.soundstage.dsp.data.Preset("long",
        "Night drive, wide stage, 40 characters", PresetKind.USER, PresetStore.defaults()[0].bands), bands = listOf(Band(BandType.BELL, 99.0, 1.0, 1.0)), saveError = "Not saved"))
    @Test fun tuneBHint() = shot("tune-bhint", base(true).copy(bHint = true))
    @Test fun tuneSaveError() = shot("tune-saveerror", base(true).copy(bands = listOf(Band(BandType.BELL, 1059.0, 2.0, 1.42)), saveError = "Not saved: the storage refused the file"))
    @Test fun fxNotRead() = shot("sound-notread", base(true).copy(screen = Screen.SOUND, fx = com.soundstage.dsp.state.FxState()))
    @Test fun autoBuiltIn() = shot("auto-builtin", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(usbMic = false, calibrationName = "UMIK-1 7023456.txt")))
    @Test fun autoReview() { val f = DoubleArray(200) { 20 * Math.pow(1000.0, it / 199.0) }
        shot("auto-review", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(step = 3, usbPresent = true, freqs = f,
            measured = DoubleArray(200) { 6 * Math.sin(it / 20.0) - 50 }, result = PresetStore.defaults()[0].bands, errBefore = 3.2, errAfter = 1.1))) }
    @Test fun systemCheckError() = shot("sheet-system-error", base(true).copy(screen = Screen.SETTINGS, sheet = com.soundstage.dsp.state.Sheet.SYSTEM_CHECK, acousticResult = "No microphone signal"))
    @Test fun systemAccStop() = shot("settings-acc", base(true).copy(screen = Screen.SETTINGS, advanced = setOf("headunit"),
        checks = listOf(com.soundstage.dsp.state.Controller.stopRow(10, 1_765_870_920_000L, "stop com.soundstage.dsp due to sleep", 0L)) + KNOWN_CHECKS))
    @Test fun systemReading() = shot("settings-reading", base(true).copy(screen = Screen.SETTINGS, checks = emptyList()))
    @Test fun presetsImported() = shot("presets-imported", base(true).copy(screen = Screen.PRESETS, imported = "Recommended v3, WRX HK, a second copy"))
    @Test fun startReading() = shot("start-reading", base(true).copy(start = Start.Reading(9)))
    @Test fun startOtherChip() = shot("start-otherchip", base(true).copy(start = Start.OtherChip(3)))
    // states added by the pack 4 fixes
    /** No bands at all (TELL-51, STATE-16). */
    @Test fun tuneNoBands() = shot("tune-nobands", base(true).copy(bands = emptyList()))
    /** The level bar with live data: the dot and the word (DATA-17). */
    @Test fun autoLevel() = shot("auto-level", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(step = 1, noise = true, levelPct = 63)))
    /** Speakers, Alignment for the driver seat: the default distances are examples (DATA-41). */
    @Test fun speakersDriverSeat() = shot("speakers-seat", base(true).copy(screen = Screen.SPEAKERS, speakers = KNOWN_SPEAKERS.copy(seatDriver = true)))
    /** The Chip segment off, with its reason (COMP-06). */
    @Test fun tuneChipOff() = shot("tune-chipoff", base(true).copy(chipWritable = false))
    @Test fun dialogVolume() = shot("dialog-volume", base(true).copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.VOLUME_CHECK, dialog = Dialog.VolumeCheckWarning))
    // states added by the fix pass of 2026-12-13 (HighBar 19 audits)
    /** "Connecting" ended after 10 s (J1), with the software change (J9). */
    @Test fun startNoConnect() = shot("start-noconnect", base(true).copy(start = Start.NoConnect, softwareChanged = "built 20 Nov" to "built 4 Dec 2026", startTries = 1))
    @Test fun startNoReply() = shot("start-noreply", base(true).copy(start = Start.NoReply))
    @Test fun startReadingProbe() = shot("start-reading-probe", base(true).copy(start = Start.Reading(9, service = true, chip = true), chipWritable = false, probing = true))
    /** No reserved message line (LAYOUT-14, owner 2026-12-13): the message in the header slot (HK amp, font size 1.0) or in
     *  place of the key line above the graph; Loudness with the message at the end of the tab row (font size 1.25). */
    @Test fun tuneUndoHk() = shot("tune-undo-hk", base(true).copy(amp = "hk", toast = com.soundstage.dsp.state.Toast("Deleted band 3") {}))
    @Test fun fxToast() = shot("sound-toast", base(true).copy(screen = Screen.SOUND, toast = com.soundstage.dsp.state.Toast("Reverted to saved") {}))
    @Test fun presetsToast() = shot("presets-toast", base(true).copy(screen = Screen.PRESETS, toast = com.soundstage.dsp.state.Toast("Deleted “Night drive”") {}))
    /** The header messages: Not saved twice (caution with a count), the B hint, back from the background (TELL-55, STATE-28). */
    @Test fun tuneSaveErrorCount() = shot("tune-saveerror-2", base(true).copy(bands = listOf(Band(BandType.BELL, 1059.0, 2.0, 1.42)), saveError = "Not saved", saveErrCount = 2))
    @Test fun tuneBackOnA() = shot("tune-backona", base(true).copy(bgNote = true))
    @Test fun tuneUndoBand() = shot("tune-undo", base(true).copy(amp = "ext", toast = com.soundstage.dsp.state.Toast("Deleted band 3") {}))
    @Test fun tuneProbing() = shot("tune-probing", base(true).copy(chipWritable = false, exact = true, probing = true))
    @Test fun tuneChipCurve() = shot("tune-chipcurve", base(true).copy(exact = false, chipWritable = false, chipError = 1.3, sel = 1))
    /** Speakers: the HK amp wait and a write not read back (J6); the delay status (J5). */
    @Test fun speakersHkWait() = shot("speakers-hkwait", base(true).copy(screen = Screen.SPEAKERS, hk = HkAmp(present = false), hkAskAt = System.currentTimeMillis() - 6000))
    @Test fun speakersHkSent() = shot("speakers-hksent", base(true).copy(screen = Screen.SPEAKERS, hkSent = setOf(com.soundstage.dsp.ipc.Syu.HK_ITEM_FADE)))
    @Test fun speakersDelayLate() = shot("speakers-delaylate", base(true).copy(screen = Screen.SPEAKERS, speakers = KNOWN_SPEAKERS.copy(surround = true, seatDriver = true, distEntered = true)))
    @Test fun dialogDistance() = shot("dialog-distance", base(true).copy(screen = Screen.SPEAKERS, speakers = KNOWN_SPEAKERS.copy(seatDriver = true), dialog = Dialog.Number('L', 0)))
    /** Auto-tune: paused by a call, the level reason, the saved result (J4). */
    @Test fun autoPaused() = shot("auto-paused", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, source = 2, auto = com.soundstage.dsp.state.AutoTune(step = 2, usbPresent = true, measuring = true, waitingNext = true, positionsDone = 2, paused = com.soundstage.dsp.state.Msg.CALL_PAUSED)))
    @Test fun autoLevelOff() = shot("auto-level-off", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(step = 1, usbPresent = true)))
    @Test fun autoSaved() { val f = DoubleArray(200) { 20 * Math.pow(1000.0, it / 199.0) }
        shot("auto-saved", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(step = 3, usbPresent = true, freqs = f,
            measured = DoubleArray(200) { 6 * Math.sin(it / 20.0) - 50 }, result = PresetStore.defaults()[0].bands, errBefore = 3.2, errAfter = 1.1, savedAs = "Auto-tune 13 Dec"))) }
    @Test fun dialogSaveAuto() = shot("dialog-saveauto", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, dialog = Dialog.SaveAs("Auto-tune 13 Dec", PresetStore.defaults()[0].bands)))
    /** Loudness: the volume check result with the stage fixes (J7); road noise held (DATA-54). */
    @Test fun fxVolumeDone() = shot("sheet-volume-done", base(true).copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.VOLUME_CHECK, vcheck = com.soundstage.dsp.state.VolumeCheck(done = true, clipAbove = 28, sugOffset = 70, before = 78 to 38,
        rows = listOf(com.soundstage.dsp.state.CheckRow("Volume 12", "0.4%", com.soundstage.dsp.state.Mark.OK), com.soundstage.dsp.state.CheckRow("Volume 20", "0.9%", com.soundstage.dsp.state.Mark.OK),
            com.soundstage.dsp.state.CheckRow("Volume 28", "1.8%", com.soundstage.dsp.state.Mark.OK), com.soundstage.dsp.state.CheckRow("Volume 36", "Clips: 6%", com.soundstage.dsp.state.Mark.CAUTION)))))
    /** The rattle check (DESIGN.md 10.45): before a run, and 2 rattles with a tone that plays. */
    @Test fun rattle() = shot("sheet-rattle", base(true).copy(screen = Screen.SPEAKERS, sheet = com.soundstage.dsp.state.Sheet.RATTLE, rattle = com.soundstage.dsp.state.RattleCheck(testVol = 24)))
    @Test fun rattleDone() = shot("sheet-rattle-done", base(true).copy(screen = Screen.SPEAKERS, sheet = com.soundstage.dsp.state.Sheet.RATTLE,
        rattle = com.soundstage.dsp.state.RattleCheck(found = listOf(48.0, 92.0), vol = 24, at = 1766428800000L, testVol = 24, tone = 48.0)))
    /** A rattle or clipping (DESIGN.md 10.46). */
    @Test fun rattleClip() = shot("sheet-rattle-clip", base(true).copy(screen = Screen.SPEAKERS, sheet = com.soundstage.dsp.state.Sheet.RATTLE,
        rattle = com.soundstage.dsp.state.RattleCheck(found = listOf(48.0, 92.0, 57.0), vol = 24, at = 1766428800000L, testVol = 24, kinds = mapOf(92.0 to com.soundstage.dsp.audio.Buzz.UNSURE, 57.0 to com.soundstage.dsp.audio.Buzz.REGULAR))))
    @Test fun volumeRattle() = shot("sheet-volume-rattle", base(true).copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.VOLUME_CHECK, vcheck = com.soundstage.dsp.state.VolumeCheck(done = true, rattleHz = 63.0, measuredTo = 20,
        rows = listOf(com.soundstage.dsp.state.CheckRow("Volume 12", "0.4%", com.soundstage.dsp.state.Mark.OK), com.soundstage.dsp.state.CheckRow("Volume 20", "0.9%", com.soundstage.dsp.state.Mark.OK),
            com.soundstage.dsp.state.CheckRow("Volume 24", "Rattle at 63\u00A0Hz", com.soundstage.dsp.state.Mark.CAUTION), com.soundstage.dsp.state.CheckRow("Volume 28", "Not played", com.soundstage.dsp.state.Mark.NONE)))))
    @Test fun rattleNone() = shot("sheet-rattle-none", base(false).copy(screen = Screen.SPEAKERS, sheet = com.soundstage.dsp.state.Sheet.RATTLE,
        rattle = com.soundstage.dsp.state.RattleCheck(found = emptyList(), vol = 24, at = 1766428800000L, testVol = 24)))
    @Test fun fxRoadOn() = shot("sound-road", base(true).copy(screen = Screen.SOUND, amp = "hk", fx = KNOWN_FX.copy(roadOn = true, speedKmh = 62.0, room = "stadium")))
    @Test fun sheetRoad() = shot("sheet-road", base(true).copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.ROAD_NOISE))
    /** Presets: the search above 8 presets, a preset from another car (NAV-31, J8). */
    @Test fun presetsSearch() = shot("presets-search", base(true).copy(screen = Screen.PRESETS, presets = base(true).presets + List(8) { Preset("x$it", "Night drive $it", PresetKind.USER, PresetStore.defaults()[0].bands) }))
    @Test fun presetsOtherCar() = shot("presets-othercar", base(true).copy(screen = Screen.PRESETS, ampChoice = "hk", activeId = "o1", presets = base(true).presets +
        Preset("o1", "From a friend, WRX", PresetKind.USER, PresetStore.defaults()[0].bands, car = com.soundstage.dsp.data.CarInfo("hu", mapOf("front" to "Focal ISS 165")))))
    @Test fun dialogCopy() = shot("dialog-copy", base(true).copy(screen = Screen.PRESETS, dialog = Dialog.SaveAs("Flat (copy)", srcId = "flat")))
    /** Car setup, Display and driving: changed settings with Reset, the notification row (COMP-28, PLAT-26). */
    @Test fun systemDisplayChanged() = shot("settings-changed", base(true).copy(screen = Screen.SETTINGS, contrastMore = true, textSpacing = 1, notif = "refused"))
    @Test fun systemHeadUnit() = shot("settings-sw", base(true).copy(screen = Screen.SETTINGS, advanced = setOf("headunit"), checks = listOf(com.soundstage.dsp.state.CheckRow("Head-unit software", "Built 4 Dec 2026; changed on 13 Dec 2026", com.soundstage.dsp.state.Mark.OK)) + KNOWN_CHECKS))

    // Glass (DESIGN.md 10.29): every section, every sheet, the open menus and the Advanced rows
    @Test fun soundAdvanced() = shot("sound-adv", base(true).copy(screen = Screen.SOUND, advanced = emptySet(),
        fx = KNOWN_FX.copy(loudMode = "app", p2bOn = true, roadOn = true, speedKmh = 62.0)))
    @Test fun speakersAdvanced() = shot("speakers-adv", base(true).copy(screen = Screen.SPEAKERS, advanced = setOf("speakers"), speakers = KNOWN_SPEAKERS.copy(seatDriver = true)))
    @Test fun speakersExt() = shot("speakers-ext", base(true).copy(screen = Screen.SPEAKERS, amp = "ext", speakers = KNOWN_SPEAKERS.copy(subOn = true)))
    @Test fun speakersImage() = shot("speakers-image", base(true).copy(screen = Screen.SPEAKERS, hk = HkAmp(true, 50, 6, 13, 12, 10, 8)))
    @Test fun settingsAdvanced() = shot("settings-adv", base(true).copy(screen = Screen.SETTINGS, advanced = setOf("headunit")))
    @Test fun sheetSystemCheck() = shot("sheet-system", base(true).copy(screen = Screen.SETTINGS, sheet = com.soundstage.dsp.state.Sheet.SYSTEM_CHECK))
    @Test fun sheetVolumeCheck() = shot("sheet-volume", base(true).copy(screen = Screen.SOUND, sheet = com.soundstage.dsp.state.Sheet.VOLUME_CHECK))
    @Test fun sheetAutoLevel() = shot("auto-level-sheet", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(step = 1, noise = true, levelPct = 63, usbPresent = true)))
    /** The preset menu open from the EQ title (DESIGN.md 10.29.3). */
    @Test fun presetMenu() = shot("eq-menu", base(true).copy(bands = base(true).bands.mapIndexed { i, b -> if (i == 0) b.copy(gain = b.gain + 1.0) else b }), open = "Preset:")
    /** The spectrum source and the filter type as pop-up buttons with their menus (DESIGN.md 10.29.4). */
    @Test fun spectrumMenu() = shot("eq-spectrum-menu", base(true), open = "Spectrum:")
    @Test fun typeMenu() = shot("eq-type-menu", base(true), open = "Filter type of band")
    // DESIGN.md 10.30: the microphone check and the calibration maker, pages inside the Auto-tune sheet
    private fun micCheck(product: String = "LM1", unprocessed: Boolean = true, gap: Double = 41.0, peak: Double = -9.0, spread: Double = 0.4, cal: String? = null, step: Double = 0.2) =
        com.soundstage.dsp.state.MicCheckResult(product, listOf(48_000), listOf(1), unprocessed, -71.0, gap, peak, spread, cal, 1_797_464_038_000L, 20 - step, step, 38.0, 16_000.0, 0.6, if (cal == null) 197.0 else 24.0, if (cal == null) 5040.0 else 17_000.0)
    private fun page(p: String, m: com.soundstage.dsp.state.MicCheckResult? = null, cal: String? = null, maker: com.soundstage.dsp.state.CalMaker = com.soundstage.dsp.state.CalMaker()) =
        base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, autoPage = p, auto = com.soundstage.dsp.state.AutoTune(usbPresent = true, calibrationName = cal),
            micCheck = com.soundstage.dsp.state.MicCheckState(facts = com.soundstage.dsp.state.MicFacts("LM1", listOf(48_000), listOf(1), true), result = m), calMaker = maker)
    @Test fun micStep1() = shot("mic-step1", base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(usbPresent = true),
        micCheck = com.soundstage.dsp.state.MicCheckState(result = micCheck())))
    @Test fun micNotChecked() = shot("mic-check-none", page("check"))
    @Test fun micGoodForTiming() = shot("mic-check-lm1", page("check", micCheck()))
    @Test fun micReady() = shot("mic-check-ready", page("check", micCheck(product = "UMIK-1", cal = "UMIK-1 7023456.txt"), cal = "UMIK-1 7023456.txt"))
    @Test fun micNoisy() = shot("mic-check-noisy", page("check", micCheck(gap = 24.0, unprocessed = false)))
    @Test fun micClipping() = shot("mic-check-clip", page("check", micCheck(peak = -0.4)))
    @Test fun micNotSteady() = shot("mic-check-unsteady", page("check", micCheck(spread = 2.6)))
    @Test fun calReference() = shot("cal-reference", page("calibration", maker = com.soundstage.dsp.state.CalMaker(refFile = "UMIK-1 7023456.txt")))
    @Test fun calResult() { val f = com.soundstage.dsp.audio.Rta.freqs()
        val mine = DoubleArray(f.size) { -46.0 + (if (f[it] < 200) -12 * Math.log10(200 / f[it]) / Math.log10(2.0) else 0.0) + (if (f[it] > 6000) 4.0 else 0.0) }
        val d = com.soundstage.dsp.audio.MicMath.difference(f, mine, DoubleArray(f.size) { if (f[it] < 45) -50.0 else -100.0 }, DoubleArray(f.size) { -40.0 }, DoubleArray(f.size) { -100.0 }, null)
        shot("cal-result", page("calibration", maker = com.soundstage.dsp.state.CalMaker(step = 2, freqs = f, ref = DoubleArray(f.size) { -40.0 }, refInput = "UMIK-1", refFile = "UMIK-1 7023456.txt",
            mine = mine, mineInput = "LM1", result = d.curve, lo = d.range!!.first, hi = d.range!!.last))) }
    // DESIGN.md 10.42: level steps, a phone as the reference, the steadiness of a position, the check of the result, the measured result
    @Test fun micGain() = shot("mic-check-gain", page("check", micCheck(step = 9.0)))
    @Test fun calPhone() = shot("cal-phone", page("calibration", maker = com.soundstage.dsp.state.CalMaker(phone = true, played = true)))
    private fun sweeps(done: Int, checking: Boolean, q: Pair<com.soundstage.dsp.state.Mark, String>?) = base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO,
        auto = com.soundstage.dsp.state.AutoTune(step = 2, usbPresent = true, levelOk = true, measuring = true, waitingNext = done < 5 && q?.first != com.soundstage.dsp.state.Mark.WAIT, positionsDone = done, verifying = checking, quality = q))
    @Test fun autoNewMic() = shot("auto-newmic", sweeps(0, false, null).let { it.copy(auto = it.auto.copy(checking = true, waitingNext = false)) })
    @Test fun autoMicDanger() = shot("auto-micdanger", sweeps(0, false, com.soundstage.dsp.state.Mark.DANGER to "The microphone or Android changes the level. Turn off its noise reduction or gain control. Start again to measure anyway.").let { it.copy(auto = it.auto.copy(measuring = false, waitingNext = false)) })
    @Test fun autoSteady() = shot("auto-steady", sweeps(2, false, com.soundstage.dsp.state.Mark.OK to "Position 2 is steady to ±0.4\u00A0dB"))
    @Test fun autoUnsteady() = shot("auto-unsteady", sweeps(2, false, com.soundstage.dsp.state.Mark.WAIT to "Not steady: measuring position 3 again"))
    @Test fun autoChecking() = shot("auto-checking", sweeps(5, true, null))
    @Test fun autoMeasured() = shot("auto-measured", review(true))
    @Test fun autoPredicted() = shot("auto-predicted", review(false))
    private fun review(measured: Boolean): UiState { val f = com.soundstage.dsp.audio.Rta.freqs(); val low = DoubleArray(f.size) { 0.3 }
        val car = listOf(com.soundstage.dsp.dsp.Band(com.soundstage.dsp.dsp.BandType.BELL, 300.0, 6.0, 1.5), com.soundstage.dsp.dsp.Band(com.soundstage.dsp.dsp.BandType.BELL, 3500.0, -5.0, 1.5))
        val m = DoubleArray(f.size) { -50 + com.soundstage.dsp.dsp.Eq.curveDb(car, f[it]) }; val sg = com.soundstage.dsp.audio.Trust.total(f, low, null)
        val (b, before, after) = com.soundstage.dsp.audio.AutoEq.solve(f, m, "ref", sigma = sg)
        return base(true).copy(sheet = com.soundstage.dsp.state.Sheet.AUTO, auto = com.soundstage.dsp.state.AutoTune(step = 3, usbPresent = true, freqs = f, raw = m, measured = m, sigma0 = low, sigma = sg, result = b, errBefore = before, errAfter = after,
            effect = if (measured) DoubleArray(f.size) { com.soundstage.dsp.dsp.Eq.curveDb(b, f[it]) + 0.3 * Math.sin(it / 5.0) } else null, rightLateMs = 1.2, lateOwnMs = 1.2, leftLouderDb = 2.1, measuredAt = 1_797_464_038_000L)) }

}

/** The same screens at font size 1.25, as on the owner's head unit (2026-12-06). */
class ScreensLargeTextTest : ScreensTest() { override val fontScale = 1.25f; override val suffix = "-fs125" }
/** Android font size 2.0 (A11Y-13, LAYOUT-01): the text wraps, nothing is cut. */
class ScreensHugeTextTest : ScreensTest() { override val fontScale = 2f; override val suffix = "-fs200" }
/** Every screen in the Day theme (A11Y-12, TELL-55). */
class ScreensDayTest : ScreensTest() { override val night = false; override val suffix = "-day" }
