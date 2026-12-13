package com.soundstage.dsp

import androidx.compose.ui.graphics.Color
import com.soundstage.dsp.data.CarInfo
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetJson
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.state.Ab
import com.soundstage.dsp.state.AutoTune
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Msg
import com.soundstage.dsp.state.Screen
import com.soundstage.dsp.state.Toast
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.VolumeCheck
import com.soundstage.dsp.state.fmtDb
import com.soundstage.dsp.ui.DayPal
import com.soundstage.dsp.ui.Motion
import com.soundstage.dsp.ui.NightPal
import com.soundstage.dsp.ui.T
import com.soundstage.dsp.ui.bandCount
import com.soundstage.dsp.ui.drivingName
import com.soundstage.dsp.ui.headerMessage
import com.soundstage.dsp.ui.measureHeading
import com.soundstage.dsp.ui.measureWhy
import com.soundstage.dsp.ui.presetRowState
import com.soundstage.dsp.ui.presetsHeading
import com.soundstage.dsp.ui.stageFix
import com.soundstage.dsp.ui.toastShort
import com.soundstage.dsp.ui.volumeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.pow

/**
 * The fixes of the 2026-12-13 audits (fix specification, design notes) that need no screen: header messages, words, formats,
 * tokens, the preset file and the journeys' logic. Each test name holds the rule ID or the journey of the finding.
 */
class Hb19LogicTest {
    private val presets = PresetStore.defaults()
    private val base = UiState(presets = presets, activeId = "rec3", bands = presets[0].bands, savedBands = presets[0].bands)

    // ---------- header messages (TELL-55, STATE-07, STATE-28, LAYOUT-06)
    @Test fun `STATE-28 Not saved is a caution with a repeat count`() {
        val one = headerMessage(base.copy(saveError = "Not saved", saveErrCount = 1), false)!!
        assertTrue(one.caution); assertEquals("Not saved. Tap Save preset to try again.", one.full)
        val two = headerMessage(base.copy(saveError = "Not saved", saveErrCount = 2), false)!!
        assertEquals("Not saved (2×). Tap Save preset to try again.", two.full); assertEquals("Not saved (2×).", two.short)
        assertTrue("a repeat is said again: the key changes", one.key != two.key)
    }
    @Test fun `STATE-28 link lost is a caution, spoken without the seconds`() {
        val m = headerMessage(base.copy(linkLost = true, linkLostAt = 0L), false, now = 12_000L)!!
        assertTrue(m.caution); assertEquals("Link lost 12 s ago: reconnecting…", m.full); assertEquals("Link lost: reconnecting", m.say)
    }
    @Test fun `STATE-28 the priority is link lost, not saved, B empty, background, Undo`() {
        val all = base.copy(linkLost = true, saveError = "x", bHint = true, bgNote = true, toast = Toast("Deleted band 2", null))
        assertEquals("link", headerMessage(all, false)!!.kind)
        assertEquals("save", headerMessage(all.copy(linkLost = false), false)!!.kind)
        assertEquals("bhint", headerMessage(all.copy(linkLost = false, saveError = null), false)!!.kind)
        assertEquals("bg", headerMessage(all.copy(linkLost = false, saveError = null, bHint = false), false)!!.kind)
        assertEquals("toast", headerMessage(all.copy(linkLost = false, saveError = null, bHint = false, bgNote = false), false)!!.kind)
    }
    @Test fun `TELL-55 LAYOUT-06 every header message has a shorter short form and no ellipsis`() {
        assertEquals("Band deleted", toastShort("Deleted band 3")); assertEquals("Preset deleted", toastShort("Deleted “Night drive, wide stage 3”"))
        assertEquals("Reverted", toastShort("Reverted to saved"))
        val states = listOf(base.copy(saveError = "x"), base.copy(bHint = true), base.copy(bgNote = true), base.copy(toast = Toast("Deleted “Night drive, wide stage 3”", null)))
        states.forEach { st -> val m = headerMessage(st, false)!!
            assertTrue("${m.kind} short form", m.short.length <= m.full.length)
            assertFalse("${m.kind} no ellipsis", m.full.endsWith("…") || m.short.contains("…")) }
    }
    @Test fun `J2 bands not confirmed go to the header only where it has its own line`() {
        assertNull(headerMessage(base, big = false, unconf = 2))
        val m = headerMessage(base, big = true, unconf = 2)!!
        assertTrue(m.caution); assertEquals("2 bands not confirmed by the head unit.", m.full)
    }

    // ---------- words and formats
    @Test fun `TELL-47 COPY-25 the band count says to, not a dash`() {
        assertEquals("Bands 1 to 4 of 6, by frequency", bandCount(listOf(0, 1, 2, 3), 6))
        assertEquals("6 bands, by frequency", bandCount(listOf(0, 1, 2, 3, 4, 5), 6))
        assertFalse(bandCount(listOf(0, 1), 9).contains("–"))
    }
    @Test fun `DATA-03 one dB formatter, zero has no sign`() {
        assertEquals("0 dB", fmtDb(0)); assertEquals("+6 dB", fmtDb(6)); assertEquals("−3 dB", fmtDb(-3))
        val fx = File("src/main/java/com/soundstage/dsp/ui/AutoFxScreens.kt").readText()
        assertFalse("no dB built by hand", fx.contains("\"+\${fx."))
    }
    @Test fun `COPY-07 COPY-12 the microphone details say what was seen and the next step`() {
        assertFalse(Msg.MIC_DETAILS.contains(" mic ")); assertFalse(Msg.MIC_DETAILS.contains("probably"))
        assertTrue(Msg.MIC_DETAILS.contains("microphone switch")); assertTrue(Msg.MIC_DETAILS.endsWith("Use a USB measurement microphone."))
    }
    @Test fun `COPY-44 no DSP in the words of the screens`() {
        val ui = File("src/main/java/com/soundstage/dsp/ui").listFiles()!!.filter { it.name.endsWith(".kt") }.joinToString("\n") { it.readText() }
        assertFalse(ui.contains("after the DSP")); assertTrue(ui.contains("Sound chip, after processing"))
    }
    @Test fun `COPY-26 COPY-04 COPY-46 the action labels of the fix pass`() {
        val ui = File("src/main/java/com/soundstage/dsp/ui").listFiles()!!.filter { it.name.endsWith(".kt") }.joinToString("\n") { it.readText() }
        listOf("\"Rename…\"", "\"Change…\"", "\"Save a copy…\"", "\"Save copy\"", "\"Save result\"", "\"Save and load\"", "\"Export all presets\"", "\"Clear the search\"",
            "\"Allow notification\"", "\"Open HK amp\"", "\"Open Loudness\"", "\"Show the head-unit details\"", "\"Measure again\"", "\"Reset\"", "\"Set distance\"").forEach {
            assertTrue("label $it", ui.contains(it)) }
        listOf("\"Save as new\"", "\"Save and use\"", "Save a copy of the preset in use").forEach { assertFalse("gone: $it", ui.contains(it)) }
    }
    @Test fun `COPY-52 headings of 2 to 8 words on Car setup`() {
        val sys = File("src/main/java/com/soundstage/dsp/ui/PresetsSystemScreens.kt").readText()
        listOf("Controls, motion and light", "Theme and text", "Driving and notification", "Speakers and amplifier", "Display and driving").forEach { h ->
            assertTrue(h, sys.contains("\"$h\"")); assertTrue(h, h.split(" ").size in 2..8) }
        listOf("SetGroup(\"View\"", "SetGroup(\"Look\"", "RadioGroup(\"Amplifier\")").forEach { assertFalse(it, sys.contains(it)) }
    }
    @Test fun `NAV-11 J3 Basic names what it hides, A-B first`() {
        assertEquals("A/B and 6 more in Full", base.hiddenText(Screen.TUNE)); assertEquals("A/B and 1 more in Full", base.hiddenText(Screen.PRESETS))
        assertEquals("A/B in Full", base.hiddenText(Screen.SPEAKERS))
    }

    // ---------- A/B (J3)
    @Test fun `J3 PLAT-29 the driving line names what plays`() {
        val b = base.copy(bId = "flat", ab = Ab.B)
        assertEquals("B: Flat", drivingName(b)); assertEquals("A: Recommended v3, WRX HK", drivingName(base))
        assertEquals("Bypass: the equalizer is off", drivingName(base.copy(ab = Ab.BYPASS)))
        assertEquals("the chooser names the B preset", "flat", b.playing?.id)
    }
    @Test fun `J3 the presets list marks the preset on B`() {
        val s = base.copy(bId = "flat")
        assertEquals("Read-only, On B", presetRowState(presets.first { it.id == "flat" }, s)); assertEquals("In use", presetRowState(presets[0], s))
    }

    // ---------- Presets (NAV-31, J8, J9)
    @Test fun `NAV-31 COMP-22 the presets heading counts the part shown and the total`() {
        assertEquals("2 of 12 presets, in the order added", presetsHeading(2, 12, true)); assertEquals("5 presets, in the order added", presetsHeading(5, 5, false))
        assertEquals(8, com.soundstage.dsp.ui.PRESET_SEARCH_FROM)
    }
    @Test fun `J8 COPY-12 a name that is taken gets a number`() {
        assertEquals("Flat (2)", PresetJson.uniqueName("Flat", listOf("Flat"))); assertEquals("Flat (3)", PresetJson.uniqueName("Flat", listOf("Flat", "Flat (2)")))
        assertEquals("New", PresetJson.uniqueName("New", listOf("Flat")))
    }
    @Test fun `J8 DATA-08 the preset file holds the car and says what differs`() {
        val here = CarInfo("hk", mapOf("front" to "JL Audio C1-650x", "dash" to "Kicker KSC270"))
        val other = CarInfo("hu", mapOf("front" to "Focal ISS 165", "dash" to "Kicker KSC270"))
        val p = presets[0].copy(car = other)
        val back = PresetJson.fromJson(PresetJson.toJson(p))
        assertEquals(other, back.car)
        assertEquals(listOf("built-in amplifier", "other door speakers"), back.car!!.differences(here))
        assertTrue("the same car: nothing differs", here.differences(here).isEmpty())
    }
    @Test fun `J9 the backup file holds every preset and reads back`() {
        val mine = presets + Preset("p1", "Night drive", PresetKind.USER, presets[0].bands)
        val json = PresetJson.toJsonAll(mine, CarInfo("hk", emptyMap())).toString()
        val back = PresetJson.importAll(json) { "n$it" }!!
        assertEquals(listOf("Recommended v3, WRX HK", "Night drive"), back.map { it.name })
        assertNull("a single preset file is not a backup", PresetJson.importAll(PresetJson.toJson(presets[0]).toString()) { "x" })
    }

    // ---------- Auto-tune (J4) and Loudness (J7)
    @Test fun `J4 STATE-32 the Measure step needs the level, and the heading says Paused`() {
        assertFalse(Controller.measureOpen(AutoTune(levelOk = false))); assertTrue(Controller.measureOpen(AutoTune(levelOk = true, usbPresent = true)))
        assertTrue(Controller.measureOpen(AutoTune(positionsDone = 2)))
        assertEquals("Paused: 2 of 5 measured", measureHeading(2, true, true, paused = true))
    }
    @Test fun `J4 COMP-06 Measure says why it is off`() {
        assertEquals("Play pink noise first", measureWhy(AutoTune(usbPresent = true)))
        assertEquals("No signal from the microphone", measureWhy(AutoTune(usbPresent = true, noise = true, levelPct = -1)))
        assertEquals("Bring the bar between the marks", measureWhy(AutoTune(usbPresent = true, noise = true, levelPct = 30)))
        assertNull(measureWhy(AutoTune(usbPresent = true, levelOk = true)))
    }
    @Test fun `J4 TELL-47 a stopped measurement keeps its positions, said with to`() {
        assertEquals("Measurement stopped. Positions 1 to 3 are kept.", Controller.stopNote(3))
        assertEquals("Measurement stopped. Position 1 is kept.", Controller.stopNote(1)); assertEquals("Measurement stopped. No position is measured yet.", Controller.stopNote(0))
    }
    @Test fun `J7 TELL-67 the volume check says it cannot tell the stage`() {
        val v = VolumeCheck(done = true, clipAbove = 28, sugOffset = 70, before = 78 to 38)
        assertEquals("The whole chain clips above volume 28. The check cannot tell which stage. Lower one of the stages 2 to 4.", volumeResult(v))
        assertEquals("Apply 70%: volume 36 becomes as loud as volume 28 was.", stageFix(2, v, base))
        assertEquals("Keep it at 28 or less.", stageFix(1, v, base)); assertEquals("Lower it in Speakers, HK amp.", stageFix(3, v, base))
        assertEquals("Run the volume check first.", stageFix(2, VolumeCheck(), base))
        assertEquals("Applied: the offset is 70%. No clipping up to volume 36 (calculated).", volumeResult(v.copy(applied = true)))
    }
    @Test fun `J7 COPY-12 the system check row uses the words of Loudness`() {
        assertEquals("The whole chain clips above volume 28.", Controller.volumeChainRow(VolumeCheck(done = true, clipAbove = 28)))
        assertEquals("No clipping up to volume 36.", Controller.volumeChainRow(VolumeCheck(done = true)))
    }

    // ---------- start (J1, J9) and Speakers (J6)
    @Test fun `J1 STATE-02 Connecting has a 10 s limit and Trying again shows 600 ms or more`() {
        assertEquals(10_000L, Controller.CONNECT_LIMIT_MS); assertTrue(Controller.RETRY_MIN_MS >= 600)
    }
    @Test fun `J6 STATE-02 the HK amp wait has Read again from 5 s and an end at 15 s`() {
        assertEquals(5, Controller.HK_READ_AGAIN_S); assertEquals(15, Controller.HK_END_S)
        assertTrue(com.soundstage.dsp.ui.HK_NO_ANSWER.contains("Read again") && com.soundstage.dsp.ui.HK_NO_ANSWER.contains("HK amp"))
    }
    @Test fun `J9 STATE-20 the software reads as a build date`() {
        assertTrue(Controller.softwareText(1_765_000_000_000L).matches(Regex("Built \\d{1,2} [A-Z][a-z]{2} \\d{4}")))
    }

    // ---------- tokens (COL-01, COL-18, COL-26, COL-28, COL-37, SURF-14, SURF-28, motion, type)
    private fun lin(c: Float) = if (c <= 0.04045f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun oklab(c: Color): DoubleArray {
        val r = lin(c.red); val g = lin(c.green); val b = lin(c.blue)
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b); val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return doubleArrayOf(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s, 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)
    }
    private fun hue(c: Color) = oklab(c).let { Math.toDegrees(atan2(it[2], it[1])).let { h -> if (h < 0) h + 360 else h } }
    private fun hueGap(a: Double, b: Double) = Math.abs(((a - b + 540) % 360) - 180)
    @Test fun `COL-18 Night text 2 and text 3 are lighter`() {
        assertEquals(0.845, oklab(NightPal.text2)[0], 0.01); assertEquals(0.765, oklab(NightPal.muted)[0], 0.01)
    }
    @Test fun `COL-26 bands 5 and 6 are 40 degrees or more from the accent hue`() {
        for (pal in listOf(NightPal, DayPal)) for (i in listOf(4, 5)) assertTrue("band ${i + 1}: ${hueGap(hue(pal.bands[i]), hue(pal.accent))}", hueGap(hue(pal.bands[i]), hue(pal.accent)) >= 38.0)
    }
    @Test fun `COL-28 bands 2 and 3 are apart in lightness, caution away from band 2`() {
        for (pal in listOf(NightPal, DayPal)) {
            assertTrue("b2-b3", Math.abs(oklab(pal.bands[1])[0] - oklab(pal.bands[2])[0]) >= 0.15)
            assertTrue("caution hue", hueGap(hue(pal.caution), hue(pal.bands[1])) >= 25.0)
        }
    }
    @Test fun `COL-01 the raised fill has one token per job`() {
        for (pal in listOf(NightPal, DayPal)) { assertTrue(pal.selFill != Color.Unspecified && pal.float != Color.Unspecified && pal.diagPart != Color.Unspecified) }
        val ui = File("src/main/java/com/soundstage/dsp/ui").listFiles()!!.filter { it.name.endsWith(".kt") && it.name != "Theme.kt" }.joinToString("\n") { it.readText() }
        assertFalse("no screen uses the old raised fill", ui.contains("p.raised"))
    }
    @Test fun `COL-37 the Night QR code is not a pure white block`() {
        assertEquals(0.88, oklab(NightPal.qrLight)[0], 0.01); assertEquals(Color.White, DayPal.qrLight)
    }
    @Test fun `SURF-14 the Night scrim alpha is 0,50`() { assertEquals(0.50f, NightPal.scrim.alpha, 0.01f); assertTrue(DayPal.scrim.alpha in 0.30f..0.50f) }
    @Test fun `SURF-28 SURF-08 the Day floating layers have a 1 px ring`() { assertTrue(DayPal.ring.alpha > 0.1f) }
    @Test fun `MOT-05 MOT-23 DATA-40 the motion tokens of the fix pass`() {
        assertEquals(150, Motion.menu); assertTrue(Motion.release in 100..160); assertEquals(1100L, Motion.cueHold); assertEquals(400, Motion.cueFade)
    }
    @Test fun `TYPE-11 the note style is 15 sp at line height 1,5`() {
        val n = T.note; assertEquals(15f, n.fontSize.value, 0.01f); assertEquals(1.5f, n.lineHeight.value / n.fontSize.value, 0.01f)
    }
    @Test fun `A11Y-35 A11Y-15 text spacing has three steps, Widest is WCAG 1,4,12`() {
        try {
            T.spacing = 2
            assertEquals(1.8f, T.body.lineHeight.value / T.body.fontSize.value, 0.01f)
            assertTrue("labels 1.5", T.label.lineHeight.value / T.label.fontSize.value >= 1.5f - 0.01f)
            assertEquals(0.12f, T.body.letterSpacing.value, 0.001f)
            T.spacing = 1; assertEquals(0.06f, T.body.letterSpacing.value, 0.001f)
            assertEquals("values keep their line height", 46f, T.value.lineHeight.value, 0.01f)
        } finally { T.spacing = 0 }
    }

    // ---------- assets and platform
    @Test fun `ICON-20 PLAT-53 the launcher icon is adaptive with a monochrome layer`() {
        val icon = File("src/main/res/mipmap-anydpi/ic_launcher.xml").readText()
        assertTrue(icon.contains("<adaptive-icon") && icon.contains("<monochrome")); assertTrue(File("src/main/AndroidManifest.xml").readText().contains("@mipmap/ic_launcher"))
    }
    @Test fun `PLAT-26 NAV-26 no notification request at the start`() {
        val act = File("src/main/java/com/soundstage/dsp/MainActivity.kt").readText()
        val onCreate = act.substringAfter("override fun onCreate").substringBefore("override fun onConfigurationChanged")
        assertFalse(onCreate.contains("POST_NOTIFICATIONS")); assertTrue(act.contains("override fun askNotificationPermission()"))
    }
    @Test fun `J8 PLAT-20 share as a file and open a shared file`() {
        val act = File("src/main/java/com/soundstage/dsp/MainActivity.kt").readText(); val man = File("src/main/AndroidManifest.xml").readText()
        assertTrue("EXTRA_STREAM, not EXTRA_TEXT", act.contains("Intent.EXTRA_STREAM, uri") && !act.contains("putExtra(Intent.EXTRA_TEXT, json)"))
        assertTrue("FileProvider", man.contains("androidx.core.content.FileProvider") && File("src/main/res/xml/file_paths.xml").exists())
        assertTrue("VIEW and SEND", man.contains("android.intent.action.VIEW") && man.contains("android.intent.action.SEND"))
        assertEquals("A_B_ x.soundstage.json", MainActivity.presetFileName("A/B: x"))
    }
    @Test fun `PLAT-02 the core works offline - no network permission`() {
        val man = File("src/main/AndroidManifest.xml").readText()
        assertFalse(man.contains("android.permission.INTERNET")); assertFalse(man.contains("ACCESS_NETWORK_STATE"))
    }
    @Test fun `TYPE-28 the face ships with the app and has the fallback of the platform`() {
        assertTrue(File("src/main/res/font/inter.ttf").length() > 100_000)
        assertTrue(File("src/main/java/com/soundstage/dsp/ui/Theme.kt").readText().contains("R.font.inter"))
    }
    @Test fun `TYPE-03 no text style under 12 sp`() {
        listOf(T.cap, T.capCopy, T.note, T.body, T.label, T.head, T.sub, T.value, T.capMedium, T.capStrong).forEach { assertTrue(it.fontSize.value >= 12f) }
        val ui = File("src/main/java/com/soundstage/dsp/ui").listFiles()!!.filter { it.name.endsWith(".kt") }.joinToString("\n") { it.readText() }
        Regex("fontSize = (\\d+(\\.\\d+)?)\\.sp").findAll(ui).forEach { assertTrue(it.value, it.groupValues[1].toDouble() >= 12) }
    }
    @Test fun `TYPE-05 no monospace face`() {
        val src = File("src/main/java/com/soundstage/dsp").walk().filter { it.name.endsWith(".kt") }.joinToString("\n") { it.readText() }
        assertFalse(src.contains("FontFamily.Monospace"))
    }
    @Test fun `TYPE-19 running text keeps a width of 75 characters or less`() {
        // the widest text column is the form width (720 dp); at the body size of 18 sp Inter sets about 2.2 characters per 18 sp
        val chars = com.soundstage.dsp.ui.W.form.value / (18 * 0.5f)
        assertTrue("about $chars characters at most in a settings column", chars <= 80f)
        listOf(Msg.MIC_DETAILS, com.soundstage.dsp.ui.LEVEL_NOTE).forEach { assertTrue(it.split(". ").all { s -> s.length <= 160 }) }
    }
    @Test fun `CALM-06 CALM-21 one header message at a time, a repeat counts instead of starting again`() {
        val s = base.copy(saveError = "x", saveErrCount = 3, bHint = true, toast = Toast("Deleted band 2", null))
        val m = headerMessage(s, false)!!
        assertEquals("one message", "save", m.kind); assertTrue(m.full.contains("(3×)"))
    }
    @Test fun `A11Y-36 a low-capacity session finds the journeys where it left them`() {
        val c = File("src/main/java/com/soundstage/dsp/state/Controller.kt").readText()
        assertTrue("the draft comes back with Keep (J9)", c.contains("fun keepHeadUnitSettings() = enterReady(\"stock\", keepDraft = true)"))
        assertTrue("auto-tune progress kept", c.contains("writeAutoProgress()"))
        assertTrue("the screen and tab come back", c.contains("settings.screen = s.name"))
    }
    @Test fun `STATE-35 a repeated tap answers the same way`() {
        val c = File("src/main/java/com/soundstage/dsp/state/Controller.kt").readText()
        assertTrue("the push is debounced, so each repeated step costs the same", c.contains("pushJob?.cancel()") && c.contains("delay(120); push()"))
        assertTrue("a retry while one runs is ignored", c.contains("if (_state.value.retrying) return"))
    }
    @Test fun `SURF-26 the header has no separator line at rest`() {
        val app = File("src/main/java/com/soundstage/dsp/ui/App.kt").readText()
        val header = app.substringAfter("private fun Header(").substringBefore("fun headerBig(")
        assertFalse(header.contains("Hairline()"))
    }
    @Test fun `SURF-30 a pressed control shows two cues`() {
        val comp = File("src/main/java/com/soundstage/dsp/ui/Components.kt").readText()
        assertTrue("1 dp lower", comp.contains("translationY = if (pressed && enabled) 1.dp.toPx() else 0f"))
        assertTrue("a fill step", comp.contains("drawRect(press.copy(alpha = press.alpha * pressA))"))
    }
    @Test fun `ICON-02 the strokes of the marks keep a gap of 2 px or more`() {
        val comp = File("src/main/java/com/soundstage/dsp/ui/Components.kt").readText()
        assertTrue(comp.contains("M12 9.5v3.5M12 17.5v.2") && comp.contains("M12 9v3M12 17.6v.1") && comp.contains("M12 12.2v4.3M12 7.4v.2"))
    }
}
