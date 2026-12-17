package com.soundstage.dsp

import com.soundstage.dsp.audio.AutoEq
import com.soundstage.dsp.audio.Calibration
import com.soundstage.dsp.audio.Fft
import com.soundstage.dsp.audio.thdPercent
import com.soundstage.dsp.data.ImportResult
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetJson
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.Coeffs
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.state.SpeakerState
import com.soundstage.dsp.ui.bandMuted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

class LogicTest {
    @Test fun peakingGainAtCentre() {
        assertEquals(-3.0, Coeffs.rbj('p', 1000.0, -3.0, 1.4).dbAt(1000.0), 0.01)
        assertEquals(0.0, Coeffs.rbj('p', 1000.0, -3.0, 1.4).dbAt(20.0), 0.05)
    }

    @Test fun q527IsBigEndianWithFlippedFeedback() {
        val b = Coeffs(1.0, 0.0, 0.0, 0.5, 0.0).toQ527Bytes()
        assertEquals(listOf(0x08, 0, 0, 0), b.take(4).map { it.toInt() and 0xFF })            // b0 = 1.0 → 2^27
        assertEquals(listOf(0xFC, 0, 0, 0), b.slice(12..15).map { it.toInt() and 0xFF })      // −a1 = −0.5 → −2^26
    }

    @Test fun bellsWithWholeDecibelsHaveNoChipError() {
        val bands = listOf(Band(BandType.BELL, 140.0, -3.0, 1.4), Band(BandType.BELL, 900.0, -2.0, 0.9))
        assertTrue(Eq.chipError(bands) < 0.05)
        assertEquals(2, Eq.chipCount(bands, exact = false))
    }

    @Test fun shelfFitsWithTwoBellsWithinTwoDecibels() {
        val shelf = listOf(Band(BandType.HIGH_SHELF, 12_000.0, -1.5, 0.7))
        assertEquals(2, Eq.toChipBells(shelf).size)
        assertTrue("error ${Eq.chipError(shelf)}", Eq.chipError(shelf) < 2.0)
        assertEquals(1, Eq.chipCount(shelf, exact = true))
    }

    @Test fun notchIsMinus12AndLowCutIsNotABell() {
        val b = Eq.toChipBells(listOf(Band(BandType.NOTCH, 60.0, 0.0, 6.0), Band(BandType.LOW_CUT, 40.0)))
        assertEquals(1, b.size); assertEquals(0, b[0].gainRaw)
        assertEquals(40.0, Eq.lowCut(listOf(Band(BandType.LOW_CUT, 40.0)))!!, 0.0)
    }

    @Test fun qAndGainRawFollowTheServiceFormulas() {
        assertEquals(14, Eq.qRaw(2.0)); assertEquals(1, Eq.qRaw(0.7)); assertEquals(1000, Eq.qRaw(100.6))
        assertEquals(12, Eq.gainRaw(0.0)); assertEquals(0, Eq.gainRaw(-20.0)); assertEquals(24, Eq.gainRaw(20.0))
    }

    @Test fun presetRoundTripAndImportChecks() {
        val p = Preset("x", "Test", PresetKind.USER, listOf(Band(BandType.BELL, 250.0, 2.5, 3.0)))
        val json = PresetJson.toJson(p).toString()
        val r = PresetJson.import(json, "new") as ImportResult.Ok
        assertEquals("new", r.preset.id); assertEquals(p.bands, r.preset.bands)
        assertTrue(PresetJson.import(json.replace("C32107", "AK7738"), "n") is ImportResult.Refused)
        assertTrue(PresetJson.import("not json", "n") is ImportResult.Refused)
        assertTrue(PresetJson.import("{\"format\":\"other\"}", "n") is ImportResult.Refused)
    }

    @Test fun fftFindsAFullScaleSine() {
        val n = 16_384; val rate = 48_000; val k = 1365; val f = k * rate.toDouble() / n
        val x = FloatArray(n) { sin(2 * PI * f * it / rate).toFloat() }
        val db = Fft(n).magnitudeDb(x)
        assertEquals(0.0, db[k], 0.5)
        assertTrue(thdPercent(db, rate, n, f) < 1.0)
    }

    @Test fun driverSeatDelaysTheNearSide() {
        val (l, r) = SpeakerState(seatDriver = true, distL = 95, distR = 136).delaySteps()
        assertEquals(15, l); assertEquals(0, r)                  // 41 cm = 1.195 ms = 15 × 0.08 ms
        assertEquals(0 to 0, SpeakerState(seatDriver = false).delaySteps())
    }

    @Test fun calibrationParsesUmikStyleText() {
        val text = "\"Sens Factor =-1.5dB\"\n" + (0 until 20).joinToString("\n") { "${20 * 2.0.pow(it / 2.0)} ${it * 0.1}" }
        val c = Calibration.parse(text)!!
        assertEquals(0.0f, c.at(doubleArrayOf(10.0))[0], 0.001f)
        assertTrue(Calibration.parse("hello") == null)
    }

    @Test fun autoEqReducesTheError() {
        val f = DoubleArray(240) { 20 * 1000.0.pow(it / 239.0) }
        val measured = DoubleArray(240) { i -> AutoEq.target(f[i], "flat") + 5 * Math.exp(-(log10(f[i] / 1200) / 0.12).pow(2)) }
        val (bands, before, after) = AutoEq.solve(f, measured, "flat")
        assertTrue(bands.isNotEmpty()); assertTrue("before $before after $after", after < before / 2)
        assertTrue(bands.all { abs(it.gain) <= 12 && it.q in 0.7..6.0 })
    }

    @Test fun passiveCapacitorCutsBassAndMatchesItsLabel() {
        val m = com.soundstage.dsp.dsp.PassiveModel(66.0, 0.0, 3.3, 320.0, 2.0, 0.05)
        assertEquals(603.0, m.labelHz!!, 1.0)                          // 1 / (2π · 4 Ω · 66 µF)
        assertTrue(m.db(100.0, true) < m.db(100.0, false) - 10)        // the capacitor removes bass
        assertEquals(0.0, m.db(5000.0, false), 0.01)
    }

    @Test fun roadBoostFollowsSpeed() {
        val fx = com.soundstage.dsp.state.FxState(roadOn = true, roadAmt = 50, roadMax = 6)
        assertEquals(0.0, fx.copy(speedKmh = 30.0).roadBoost(), 1e-9)
        assertEquals(3.01, fx.copy(speedKmh = 60.0).roadBoost(), 0.01)  // one doubling = 6 dB × 50 %
        assertEquals(6.0, fx.copy(speedKmh = 400.0).roadBoost(), 1e-9)
        assertEquals(0.0, fx.copy(roadOn = false, speedKmh = 100.0).roadBoost(), 1e-9)
    }

    @Test fun clickPhaseFindsAShift() {
        val period = 12_000
        fun clicks(at: Int) = FloatArray(period * 4) { if (it % period == at) 1f else 0f }
        val shift = (com.soundstage.dsp.audio.clickPhase(clicks(4000), period)!! - com.soundstage.dsp.audio.clickPhase(clicks(3904), period)!!)
        assertEquals(96.0, shift, 0.5)                                 // 2 ms at 48 kHz
    }
    // ---- third-pass fixes (docs/AUDIT.md C1–C70)

    /** Pink noise has equal power per octave: summed log columns must be flat (the mean alone falls 3 dB per octave). */
    @Test fun rtaSumColumnsAreFlatForPinkNoise() {
        val n = 8192; val rate = 48_000
        val bins = DoubleArray(n / 2 + 1) { k -> if (k == 0) -100.0 else -10 * log10(k.toDouble()) }
        val cols = com.soundstage.dsp.audio.LogColumns(n, rate, 61, sum = true)
        val v = cols.map(bins).filterIndexed { i, _ -> cols.freqs[i] in 200.0..16000.0 }
        assertTrue("spread ${v.max() - v.min()} dB", v.max() - v.min() < 1.0)
    }

    /** The delay test reads both sides from one recording: a right click 1.2 ms late gives −1.2 ms. */
    @Test fun leftRightOffsetFromClickTrain() {
        // the recording starts anywhere in the train (2026-12-06: 0.1.2 assumed it started with a left click)
        val rate = 48_000; val period = 12_000; val lateR = (0.0012 * rate).toInt()
        for (start in listOf(100, 3_000, 7_777, 11_900)) {
            val x = FloatArray(period * 8)
            for (k in -1 until 9) { listOf(start + k * period, start + k * period + period / 3 + lateR).forEach { i -> if (i in x.indices) x[i] = 1f } }
            assertEquals("start $start", -1.2, com.soundstage.dsp.audio.leftRightOffsetMs(x, period, rate)!!, 0.05)
        }
        // left delayed by 2 ms: +2 against the same train
        val x = FloatArray(period * 8); val d = (0.002 * rate).toInt()
        for (k in 0 until 8) { x[k * period + 500 + d] = 1f; x[k * period + 500 + period / 3] = 1f }
        assertEquals(2.0, com.soundstage.dsp.audio.leftRightOffsetMs(x, period, rate)!!, 0.05)
        // one side silent: no answer
        val y = FloatArray(period * 8); for (k in 0 until 8) y[k * period + 500] = 1f
        assertEquals(null, com.soundstage.dsp.audio.leftRightOffsetMs(y, period, rate))
    }

    @Test fun importRefusesNonFiniteValues() {
        val p = Preset("x", "Test", PresetKind.USER, listOf(Band(BandType.BELL, 100.0, 3.0, 1.0)))
        val bad = PresetJson.toJson(p).toString().replaceFirst(Regex("\"db\":[-0-9.Ee]+"), "\"db\":\"NaN\"")
        assertTrue(bad.contains("NaN"))
        when (val r = PresetJson.import(bad, "n")) {
            is ImportResult.Ok -> assertTrue(r.preset.bands.all { it.gain.isFinite() && it.freq.isFinite() && it.q.isFinite() })
            else -> {}
        }
    }

    /** The service scales alpha by A: we send Q·A, and the chip model divides it out again. */
    @Test fun serviceQRoundTrip() {
        for (g in listOf(-12, -6, 0, 6, 12)) {
            val sent = Eq.serviceQ(1.4, g)
            val bell = com.soundstage.dsp.dsp.ChipBell(1000, g + 12, 0).let { it.copy(qRaw = ((sent * 10).let { q -> Math.round(q) } - 6).toInt()) }
            assertEquals(1.4, bell.stdQ, 0.06 * 1.4 + 0.05)
        }
    }

    /** The display smoothing: a one-column spike is spread over 1/24 octave, and a frame-to-frame jump is damped. */
    @Test fun spectrumSmoothing() {
        val freqs = DoubleArray(1000) { 20 * Math.pow(1000.0, it / 999.0) }
        val sm = com.soundstage.dsp.audio.SpectrumSmoother(freqs)
        val flat = FloatArray(1000) { -40f }
        val spike = flat.copyOf().also { it[500] = 0f }
        val a = sm.apply(spike)
        assertTrue("spike spread over 5 columns: ${a[500]}", a[500] < -6f && a[500] > -8f)
        assertTrue("neighbours raised", a[498] > -39.9f && a[502] > -39.9f)
        assertEquals(-40.0, a[100].toDouble(), 0.01)
        // a 20 dB drop for one frame falls only part of the way
        val b = sm.apply(FloatArray(1000) { -60f })
        assertTrue("fall damped: ${b[100]}", b[100] > -45f)
        assertEquals(20.0, freqs[0], 1e-9)          // the spectrum starts at 20 Hz
    }

    /** v3 (docs/TUNING.md §3): one bass boost, at most +4.5 dB, below 100 Hz; everything else is a cut. */
    @Test fun recommendedV3() {
        val v3 = com.soundstage.dsp.data.PresetStore.defaults().first { it.id == "rec3" }.bands
        assertEquals(6, v3.size)
        assertTrue(v3.filter { it.gain > 0 }.all { it.freq < 100 && it.gain <= 4.5 })
        assertTrue(com.soundstage.dsp.dsp.Eq.curveDb(v3, 55.0) in 4.0..5.0)
        assertTrue(com.soundstage.dsp.dsp.Eq.curveDb(v3, 7000.0) < -3.5)       // "s" cut plus the shelf
        assertTrue(com.soundstage.dsp.dsp.Eq.curveDb(v3, 25.0) < 2.5)         // no rumble boost
    }

    /** Audit T5: each stepper press shows a new number above 1 kHz. */
    @Test fun frequencyLabels() {
        assertEquals("1.06k", com.soundstage.dsp.ui.fmtF(1059.0)); assertEquals("1.12k", com.soundstage.dsp.ui.fmtF(1122.0))
        assertEquals("10.6k", com.soundstage.dsp.ui.fmtF(10_600.0)); assertEquals("20k", com.soundstage.dsp.ui.fmtF(20_000.0))
        assertEquals("1k", com.soundstage.dsp.ui.fmtF(1000.0)); assertEquals("55", com.soundstage.dsp.ui.fmtF(55.0))
        val fine = (0 until 8).map { com.soundstage.dsp.ui.fmtF(1000 * Math.pow(2.0, it / 48.0)) }
        assertEquals("fine steps all differ", fine.size, fine.toSet().size)
    }

    /** Audit N2: the update screen names the part that changed. */
    @Test fun firmwareLabel() {
        val (a, b) = com.soundstage.dsp.state.Controller.firmwareChange("UIS_A / ms 1.2", "UIS_B / ms 1.2")
        assertEquals("system UIS_A", a); assertEquals("system UIS_B", b)
        val (c, d) = com.soundstage.dsp.state.Controller.firmwareChange("UIS_A / ms 1.2", "UIS_A / ms 1.3")
        assertEquals("service 1.2", c); assertEquals("service 1.3", d)
        val (e, f) = com.soundstage.dsp.state.Controller.firmwareChange("UIS_A / ms 1.2", "UIS_B / ms 1.2", 1_795_000_000_000L, 1_796_400_000_000L)
        assertTrue(e.startsWith("system built ") && f.startsWith("system built ") && e != f)
    }

    /** Audit T8: the cabin light follows the level slowly up and more slowly down. */
    @Test fun ambientFollowsLevel() {
        val loud = com.soundstage.dsp.state.Controller.frameLevel(FloatArray(100) { -12f })
        val quiet = com.soundstage.dsp.state.Controller.frameLevel(FloatArray(100) { -80f })
        assertTrue(loud > 0.9f && quiet == 0f)
        val up = com.soundstage.dsp.state.Controller.nextAmbient(0.5f, 1f); val down = com.soundstage.dsp.state.Controller.nextAmbient(0.5f, 0f)
        assertEquals(0.54f, up, 1e-4f); assertEquals(0.49f, down, 1e-4f)
    }

    // ---------- pack 3 (HighBar 13.4.2 audit, test-missing rows)

    private fun lum(c: androidx.compose.ui.graphics.Color): Double {
        fun l(v: Float) = if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        return 0.2126 * l(c.red) + 0.7152 * l(c.green) + 0.0722 * l(c.blue)
    }
    /** A token with alpha, as it shows over [under]. */
    private fun over(c: androidx.compose.ui.graphics.Color, under: androidx.compose.ui.graphics.Color) =
        androidx.compose.ui.graphics.Color(c.red * c.alpha + under.red * (1 - c.alpha), c.green * c.alpha + under.green * (1 - c.alpha), c.blue * c.alpha + under.blue * (1 - c.alpha))
    private fun ratio(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
        val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    private val themes = listOf("Night" to com.soundstage.dsp.ui.NightPal, "Day" to com.soundstage.dsp.ui.DayPal)
    private fun surfaces(p: com.soundstage.dsp.ui.Pal) = listOf("bg" to p.bg, "layer" to over(p.layer, p.bg), "control" to p.control, "raised" to p.raised, "well" to p.well)

    @Test fun `A11Y-10 every text token on every surface and the strongest tint, in both themes`() {
        val bad = ArrayList<String>()
        themes.forEach { (t, p) ->
            val grounds = surfaces(p) + (0 until 8).map { "muted band ${it + 1}" to p.bandMuted(it) }
            listOf("text1" to p.text1, "text2" to p.text2, "muted" to p.muted).forEach { (n, c) -> grounds.forEach { (g, b) ->
                // the muted band carries only the band number in text1
                if (!g.startsWith("muted") || n == "text1") ratio(c, b).let { r -> if (r < 4.5) bad += "$t $n on $g: %.2f".format(r) } } }
        }
        assertTrue(bad.joinToString("; "), bad.isEmpty())
    }

    @Test fun `COL-06 text on a coloured fill uses a solid on token at 4,5 to 1 or more`() {
        themes.forEach { (t, p) ->
            listOf(p.onAccent, p.onBand, p.accentFill, p.text1).forEach { assertEquals("$t opaque", 1f, it.alpha, 0f) }
            assertTrue("$t on the accent fill", ratio(p.onAccent, p.accentFill) >= 4.5)
            p.bands.forEachIndexed { i, b -> assertTrue("$t band ${i + 1}", ratio(p.onBand, b) >= 4.5); assertTrue("$t muted band ${i + 1}", ratio(p.text1, p.bandMuted(i)) >= 4.5) }
        }
    }

    @Test fun `SURF-12 control edges, the selection edge and the focus ring at 3 to 1 or more`() {
        themes.forEach { (t, p) ->
            listOf("bg" to p.bg, "control" to p.control, "well" to p.well).forEach { (g, b) -> assertTrue("$t edge on $g", ratio(p.edge, b) >= 3.0) }
            assertTrue("$t selected segment edge", ratio(p.text2, p.raised) >= 3.0)
            surfaces(p).forEach { (g, b) -> assertTrue("$t focus ring on $g", ratio(p.accent, b) >= 3.0) }
        }
    }

    private val styles get() = com.soundstage.dsp.ui.T.let { listOf("cap" to it.cap, "capCopy" to it.capCopy, "body" to it.body, "head" to it.head, "sub" to it.sub,
        "title" to it.title, "value" to it.value, "capStrong" to it.capStrong, "bodyStrong" to it.bodyStrong) }

    @Test fun `TYPE-02 one type scale of integer sp sizes, only in the theme`() {
        val sizes = styles.map { it.second.fontSize.value }.toSortedSet()
        assertTrue("at most 6 text sizes: $sizes", sizes.size <= 6)
        assertTrue("integer sizes", sizes.all { it == Math.round(it).toFloat() })
        sizes.zipWithNext().filter { (a, _) -> a > 20 }.forEach { (a, b) -> assertTrue("steps of 4 or more above 20: $a, $b", b - a >= 4) }
        val literal = Regex("""\b\d+(\.\d+)?\.sp\b""")
        sources().filter { it.name != "Theme.kt" }.forEach { f -> assertTrue("a size literal in ${f.name}", f.readLines().none { l -> literal.containsMatchIn(l.substringBefore("//")) }) }
    }

    @Test fun `TYPE-14 text sizes and line heights in sp`() {
        styles.forEach { (n, st) -> assertTrue("$n size", st.fontSize.isSp); assertTrue("$n line height", st.lineHeight.isSp) }
    }

    @Test fun `TYPE-11 a label style and a copy style for the caption`() {
        val t = com.soundstage.dsp.ui.T
        assertEquals(t.cap.fontSize, t.capCopy.fontSize)
        assertTrue("label 1.15–1.35", (t.cap.lineHeight.value / t.cap.fontSize.value) in 1.15f..1.35f)
        assertTrue("copy 1.4–1.6", (t.capCopy.lineHeight.value / t.capCopy.fontSize.value) in 1.4f..1.6f)
        assertTrue("body is copy", (t.body.lineHeight.value / t.body.fontSize.value) in 1.4f..1.6f)
    }

    @Test fun `TYPE-22 headings break balanced, copy breaks as paragraphs`() {
        val t = com.soundstage.dsp.ui.T
        listOf(t.head, t.sub, t.title, t.value).forEach { assertEquals(androidx.compose.ui.text.style.LineBreak.Heading, it.lineBreak) }
        listOf(t.cap, t.capCopy, t.body).forEach { assertEquals(androidx.compose.ui.text.style.LineBreak.Paragraph, it.lineBreak) }
    }

    @Test fun `TELL-14 every text style is set in Inter, no monospace face`() {
        styles.forEach { (n, st) -> assertTrue(n, st.fontFamily == com.soundstage.dsp.ui.Inter || st.fontFamily == com.soundstage.dsp.ui.InterDisplay) }
        sources().forEach { f -> assertTrue(f.name, !f.readText().contains("FontFamily.Monospace")) }
    }

    private fun sources() = java.io.File("src/main/java/com/soundstage/dsp").walk().filter { it.isFile && it.extension == "kt" }.toList().also { assertTrue("sources found", it.size > 10) }
    /** The string literals of the UI and the controller, without comments. */
    private fun strings() = sources().filter { it.parentFile.name in setOf("ui", "state") }.flatMap { f ->
        f.readLines().map { it.substringBefore(" //") }.flatMap { l -> Regex(""""(?:[^"\\]|\\.)*"""").findAll(l).map { it.value }.toList() } }

    @Test fun `TELL-02 no blur on any surface`() {
        sources().forEach { f -> val t = f.readText(); assertTrue(f.name, !t.contains(".blur(") && !t.contains("RenderEffect") && !t.contains("BlurMaskFilter")) }
    }

    @Test fun `TELL-11 no items joined with middle dots`() {
        val s = strings(); assertTrue("literals found", s.size > 100)
        assertTrue(s.filter { "·" in it }.joinToString(), s.none { "·" in it })
    }

    @Test fun `COPY-17 no we, our or us in the text`() {
        val bad = strings().filter { Regex("""\b(we|our|us|we're|we've)\b""", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        assertTrue(bad.joinToString(), bad.isEmpty())
    }

    @Test fun `CALM-25 no captcha anywhere in the app`() {
        (sources() + java.io.File("src/main/AndroidManifest.xml")).forEach { f -> assertTrue(f.name, !f.readText().contains("captcha", ignoreCase = true)) }
    }

    @Test fun `MOT-18 every duration comes from the motion tokens`() {
        assertEquals(200, com.soundstage.dsp.ui.Motion.dialog); assertEquals("out at 75 % of in (MOT-33)", 150, com.soundstage.dsp.ui.Motion.dialogOut); assertEquals(400, com.soundstage.dsp.ui.Motion.sig); assertEquals(250, com.soundstage.dsp.ui.Motion.scroll)
        val literal = Regex("""(tween|keyframes|snap)\(\s*\d|durationMillis\s*=\s*\d|delayMillis\s*=\s*\d""")
        sources().forEach { f -> assertTrue(f.name, f.readLines().none { literal.containsMatchIn(it.substringBefore("//")) }) }
    }

    @Test fun `CALM-08 the level caution holds 2 s before it shows and ends 1 s inside a margin`() {
        val w = com.soundstage.dsp.state.LevelWatch()
        assertEquals(0, w.feed(85, 0)); assertEquals(0, w.feed(85, 1500)); assertEquals(1, w.feed(85, 2000))
        assertEquals("inside the marks but in the margin", 1, w.feed(56, 2500)); assertEquals(1, w.feed(56, 4000))
        assertEquals(1, w.feed(60, 4100)); assertEquals("not yet 1 s", 1, w.feed(60, 4900)); assertEquals(0, w.feed(60, 5100))
        assertEquals("a short dip does not show", 0, w.feed(40, 6000)); assertEquals(0, w.feed(60, 7000)); assertEquals(0, w.feed(40, 7500)); assertEquals(0, w.feed(40, 9000)); assertEquals(-1, w.feed(40, 9500))
    }

    @Test fun `ETHIC-09 an exported preset holds no location, file name or other identifier`() {
        val p = com.soundstage.dsp.data.PresetStore.defaults()[0]
        val o = PresetJson.toJson(p)
        val keys = o.keys().asSequence().toSet()
        assertEquals(setOf("format", "version", "chip", "id", "name", "kind", "bands"), keys)
        val text = o.toString().lowercase()
        listOf("lat", "lon", "location", "path", "file", "uri", "vin", "serial").forEach { assertTrue(it, !Regex("\"$it").containsMatchIn(text)) }
    }

    // ---------- HighBar 13.4.2 audit, pack 4

    /** The code lines of the UI and the controller, without comments. */
    private fun codeLines() = sources().filter { it.parentFile.name in setOf("ui", "state") }.flatMap { f -> f.readLines().map { f.name to it } }
        .filter { (_, l) -> val s = l.trim(); !s.startsWith("//") && !s.startsWith("*") && !s.startsWith("/*") }.map { (n, l) -> n to l.substringBefore(" //") }

    @Test fun `DATA-01 a number and its unit are joined by a no-break space`() {
        val bad = Regex("""([0-9}]|%[.0-9]*[fd]) (Hz|kHz|dB|ms|s|min|cm|%|seconds|minutes|µF|mH|Ω)\b""")
        val found = codeLines().flatMap { (n, l) -> Regex(""""(?:[^"\\]|\\.)*"""").findAll(l).map { it.value }.filter { bad.containsMatchIn(it) }.map { "$n: $it" }.toList() }
        assertTrue(found.joinToString("\n"), found.isEmpty())
    }

    @Test fun `MOT-15 the stale spectrum fades over a motion token`() {
        assertEquals(200, com.soundstage.dsp.ui.Motion.fade)
        assertTrue(java.io.File("src/main/java/com/soundstage/dsp/ui/TuneScreen.kt").readText().contains("tween(Motion.fade, easing = Motion.easeOut)"))
    }

    @Test fun `SPACE-02 SPACE-10 the role-named space tokens are steps of the 4 dp scale`() {
        val s = com.soundstage.dsp.ui.S
        val scale = setOf(4f, 8f, 12f, 16f, 24f, 32f)
        listOf(s.controlInset, s.relatedGap, s.groupGap, s.panelInset, s.sectionGap).forEach { assertTrue("$it", it.value in scale) }
    }

    @Test fun `SPACE-07 control heights in steps of 8 from 40 to 64`() {
        val s = com.soundstage.dsp.ui.S
        assertEquals(listOf(40f, 48f, 56f, 64f), listOf(s.h40, s.h48, s.h56, s.h64).map { it.value })
    }

    /** DESIGN.md 10.29.4: the accent fill on the primary button (Components.kt) and a switch that is on (Glass.kt) only. */
    @Test fun `LAYOUT-32 the accent fill only on the primary button and a switch that is on`() {
        // TokensGen.kt holds the generated token values (design/tokens-to-kotlin.py), not a use
        val uses = codeLines().filter { (n, l) -> n != "Theme.kt" && n != "TokensGen.kt" && "accentFill" in l }.map { it.first }
        assertEquals(listOf("Components.kt", "Glass.kt"), uses.sorted())
    }

    @Test fun `ICON-06 icons only at 20 and 24 dp`() {
        val sizes = codeLines().flatMap { (_, l) -> Regex("""Icon\(Ic\.\w+, [^,]+, (\d+)\.dp""").findAll(l).map { it.groupValues[1].toInt() }.toList() }
        assertTrue("found", sizes.isNotEmpty()); assertTrue("$sizes", sizes.all { it == 20 || it == 24 })
    }

    @Test fun `TYPE-40 emphasis through the strong styles, not an ad hoc weight`() {
        val bad = codeLines().filter { (n, l) -> n != "Theme.kt" && "W.strong" in l }
        assertTrue(bad.joinToString(), bad.isEmpty())
    }

    @Test fun `TYPE-40 Txt has no weight parameter, the weight comes with the style`() {
        val comp = java.io.File("src/main/java/com/soundstage/dsp/ui/Components.kt").readText()
        val sig = Regex("""fun Txt\(([^)]*)\)""").find(comp)?.groupValues?.get(1) ?: ""
        assertTrue(sig, sig.isNotEmpty() && "weight" !in sig && "FontWeight" !in sig)
        val bad = codeLines().filter { (n, l) -> n != "Theme.kt" && (Regex("""copy\([^)]*fontWeight""").containsMatchIn(l) || Regex("""\bW\.(normal|medium|strong)\b""").containsMatchIn(l)) }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
        val t = com.soundstage.dsp.ui.T
        assertEquals(560, t.bodyMedium.fontWeight?.weight); assertEquals(560, t.capMedium.fontWeight?.weight)
        assertEquals(t.body.fontSize, t.bodyMedium.fontSize); assertEquals(t.cap.fontSize, t.capMedium.fontSize)
    }

    @Test fun `SPACE-10 SPACE-02 no literal dp in a padding, a gap or a spacer of the UI`() {
        val lit = Regex("""(padding\([^)]*\b\d+(\.\d+)?\.dp|spacedBy\(\s*\d+(\.\d+)?\.dp|Spacer\(Modifier\.(width|height)\(\d+(\.\d+)?\.dp)""")
        val bad = codeLines().filter { (n, l) -> n != "Theme.kt" && lit.containsMatchIn(l) }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
        val s = com.soundstage.dsp.ui.S
        assertTrue("axis gutter on the scale", s.axisGutter.value % 4f == 0f)
    }

    @Test fun `SPACE-07 control heights come from the height tokens, segments 44 in a 48 track`() {
        val s = com.soundstage.dsp.ui.S
        assertEquals(44f, s.hSeg.value); assertEquals(2f, s.segInset.value)
        val bad = codeLines().filter { (n, l) -> n != "Theme.kt" && Regex("""heightIn\(min = \(?\d+(\.\d+)?\.dp|height = \d+(\.\d+)?\.dp""").containsMatchIn(l) }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
        val comp = java.io.File("src/main/java/com/soundstage/dsp/ui/Components.kt").readText()
        assertTrue("Seg segment height", comp.contains("heightIn(min = S.hSeg)"))
    }

    @Test fun `COPY-30 a text that names a place has a button to it`() {
        val ui = java.io.File("src/main/java/com/soundstage/dsp/ui").listFiles()!!.associate { it.name to it.readText() }
        assertTrue("sound settings", ui.getValue("AutoFxScreens.kt").split("Open sound settings").size - 1 >= 2 && ui.getValue("App.kt").contains("fun openSoundSettings()"))
        assertTrue("busy check", ui.getValue("PresetsSystemScreens.kt").contains("Pill(\"Open Auto-tune\")") && ui.getValue("PresetsSystemScreens.kt").contains("Pill(\"Open volume check\")"))
        assertTrue("Speakers high-pass", ui.getValue("TuneScreen.kt").contains("Pill(\"Open Speakers\")"))
        assertTrue("Low cut in EQ", ui.getValue("SpeakersScreen.kt").contains("Pill(\"Open EQ\")"))
        assertTrue("B is empty", Regex("(Pill|LinkBtn)\\(\"Open Presets\"").containsMatchIn(ui.getValue("App.kt")))
        val act = java.io.File("src/main/java/com/soundstage/dsp/MainActivity.kt").readText()
        assertTrue("through the Host", act.contains("ACTION_SOUND_SETTINGS"))
    }

    @Test fun `COPY-51 no start-view title starts with The`() {
        val t = java.io.File("src/main/java/com/soundstage/dsp/ui/App.kt").readText()
        assertTrue(Regex("""V\("The """).find(t)?.value ?: "", !Regex("""V\("The """).containsMatchIn(t))
    }

    // ---------- HighBar 13.4.2 audit, round 3

    /** CIELAB of an opaque colour, with [flare] (0..1) of white added to the linear light, as on a screen in a lit cabin. */
    private fun lab(c: androidx.compose.ui.graphics.Color, flare: Double): DoubleArray {
        fun l(v: Float) = (if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)) * (1 - flare) + flare
        val r = l(c.red); val g = l(c.green); val b = l(c.blue)
        val x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047; val y = 0.2126 * r + 0.7152 * g + 0.0722 * b; val z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883
        fun f(t: Double) = if (t > 216.0 / 24389) Math.cbrt(t) else (24389.0 / 27 * t + 16) / 116
        return doubleArrayOf(116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z)))
    }
    /** CIEDE2000. */
    private fun de2000(p: DoubleArray, q: DoubleArray): Double {
        val (l1, a1, b1) = Triple(p[0], p[1], p[2]); val (l2, a2, b2) = Triple(q[0], q[1], q[2])
        val cb = (Math.hypot(a1, b1) + Math.hypot(a2, b2)) / 2; val c7 = Math.pow(cb, 7.0)
        val g = 0.5 * (1 - Math.sqrt(c7 / (c7 + Math.pow(25.0, 7.0))))
        val a1p = a1 * (1 + g); val a2p = a2 * (1 + g); val c1 = Math.hypot(a1p, b1); val c2 = Math.hypot(a2p, b2)
        fun hue(b: Double, a: Double) = (Math.toDegrees(Math.atan2(b, a)) + 360) % 360
        val h1 = hue(b1, a1p); val h2 = hue(b2, a2p)
        var dh = h2 - h1; if (c1 * c2 == 0.0) dh = 0.0 else if (dh > 180) dh -= 360 else if (dh < -180) dh += 360
        val dL = l2 - l1; val dC = c2 - c1; val dH = 2 * Math.sqrt(c1 * c2) * Math.sin(Math.toRadians(dh / 2))
        val lb = (l1 + l2) / 2; val cbp = (c1 + c2) / 2
        val hb = if (c1 * c2 == 0.0) h1 + h2 else if (Math.abs(h1 - h2) > 180) (if (h1 + h2 < 360) (h1 + h2 + 360) / 2 else (h1 + h2 - 360) / 2) else (h1 + h2) / 2
        val t = 1 - 0.17 * Math.cos(Math.toRadians(hb - 30)) + 0.24 * Math.cos(Math.toRadians(2 * hb)) + 0.32 * Math.cos(Math.toRadians(3 * hb + 6)) - 0.2 * Math.cos(Math.toRadians(4 * hb - 63))
        val dt = 30 * Math.exp(-Math.pow((hb - 275) / 25, 2.0)); val c7p = Math.pow(cbp, 7.0); val rc = 2 * Math.sqrt(c7p / (c7p + Math.pow(25.0, 7.0)))
        val sl = 1 + 0.015 * (lb - 50) * (lb - 50) / Math.sqrt(20 + (lb - 50) * (lb - 50)); val sc = 1 + 0.045 * cbp; val sh = 1 + 0.015 * cbp * t
        val rt = -Math.sin(Math.toRadians(2 * dt)) * rc
        return Math.sqrt(Math.pow(dL / sl, 2.0) + Math.pow(dC / sc, 2.0) + Math.pow(dH / sh, 2.0) + rt * (dC / sc) * (dH / sh))
    }

    @Test fun `SURF-08 the Night well is a separate level`() {
        val n = com.soundstage.dsp.ui.NightPal
        val l = lab(n.well, 0.0); val bg = lab(n.bg, 0.0)
        assertTrue("lighter than the page, not darker", l[0] > bg[0])
        val de = de2000(lab(n.well, 0.01), lab(n.bg, 0.01))
        assertTrue("ΔE2000 with 1 %% flare %.2f, at least 2.0 with a line".format(de), de >= 2.0)
        // a line, because the step is below 3.0: every well has the sep hairline edge
        val comp = java.io.File("src/main/java/com/soundstage/dsp/ui/Components.kt").readText()
        assertTrue("the well modifier draws the sep edge", Regex("""fun Modifier\.well\(.*\n.*border\(1\.dp, p\.sep""").containsMatchIn(comp))
        // every plot is in a well: EQ, the auto-tune result and the passive filter (the car drawing is on a section box, 10.29.5)
        listOf("TuneScreen.kt" to 1, "AutoFxScreens.kt" to 1, "PresetsSystemScreens.kt" to 1).forEach { (f, k) ->
            val t = java.io.File("src/main/java/com/soundstage/dsp/ui/$f").readText()
            assertTrue("$f: $k wells with the edge", Regex("""\.well\(""").findAll(t).count() >= k) }
    }

    @Test fun `SURF-28 the Night grid stays visible on the lighter well`() {
        val n = com.soundstage.dsp.ui.NightPal
        assertTrue("grid", de2000(lab(n.grid, 0.01), lab(n.well, 0.01)) >= 3.0)
        assertTrue("zero line above the grid", lab(n.gridZero, 0.0)[0] > lab(n.grid, 0.0)[0])
    }

    @Test fun `DATA-13 each volume step shows its distortion`() {
        val (clean, m1) = com.soundstage.dsp.state.Controller.volumeStep(0.84)
        assertEquals("0.8% distortion", clean); assertEquals(com.soundstage.dsp.state.Mark.OK, m1)
        val (clip, m2) = com.soundstage.dsp.state.Controller.volumeStep(4.2)
        assertEquals("Clips: 4% distortion", clip); assertEquals("Clips at 63\u00A0Hz: 4% distortion", com.soundstage.dsp.state.Controller.volumeStep(4.2, 63.0).first)
        assertEquals("Distorts at 63\u00A0Hz: 4% distortion", com.soundstage.dsp.state.Controller.volumeStep(4.2, 63.0, slow = true).first); assertEquals(com.soundstage.dsp.state.Mark.CAUTION, m2)
        assertEquals("3% is not clipping", com.soundstage.dsp.state.Mark.OK, com.soundstage.dsp.state.Controller.volumeStep(3.0).second)
    }

    @Test fun `TELL-12 DATA-10 the passive filter names the speakers entered in This car`() {
        val m = mapOf("dash" to "Focal PS 165", "front" to "Morel Maximo 6")
        assertEquals("Dash: Focal PS 165", com.soundstage.dsp.ui.pfSpeakerLabel("dash", m))
        assertEquals("Front doors: Morel Maximo 6", com.soundstage.dsp.ui.pfSpeakerLabel("door", m))
        assertEquals("no model: the place only", "Dash", com.soundstage.dsp.ui.pfSpeakerLabel("dash", mapOf("dash" to " ")))
        val t = java.io.File("src/main/java/com/soundstage/dsp/ui/PresetsSystemScreens.kt").readText()
        assertTrue("no fixed model names", !t.contains("KSC270") && !t.contains("C1-650x"))
    }

    @Test fun `A11Y-18 a band handle has gain and frequency actions`() {
        val bell = com.soundstage.dsp.dsp.Band(com.soundstage.dsp.dsp.BandType.BELL, 1000.0, 2.0, 1.0)
        assertEquals(listOf("Higher frequency", "Lower frequency", "More gain", "Less gain"), com.soundstage.dsp.ui.handleActions(bell).map { it.first })
        assertEquals("at the top limits", listOf("Lower frequency", "Less gain"), com.soundstage.dsp.ui.handleActions(bell.copy(freq = 20_000.0, gain = 12.0)).map { it.first })
        assertEquals("no gain on a notch", listOf("Higher frequency", "Lower frequency"), com.soundstage.dsp.ui.handleActions(bell.copy(type = com.soundstage.dsp.dsp.BandType.NOTCH)).map { it.first })
    }

    @Test fun `A11Y-21 A11Y-22 a tab row moves with Left, Right, Home and End`() {
        fun k(key: androidx.compose.ui.input.key.Key, from: Int, off: Set<Int> = emptySet()) = com.soundstage.dsp.ui.tabKey(key, from, 4, off)
        val r = androidx.compose.ui.input.key.Key.DirectionRight; val l = androidx.compose.ui.input.key.Key.DirectionLeft
        assertEquals(1, k(r, 0)); assertEquals(3, k(r, 3)); assertEquals(1, k(l, 2)); assertEquals(0, k(l, 0))
        assertEquals("over an off tab", 3, k(r, 1, setOf(2)))
        assertEquals(0, k(androidx.compose.ui.input.key.Key.MoveHome, 2)); assertEquals(3, k(androidx.compose.ui.input.key.Key.MoveEnd, 0))
        assertEquals(null, k(androidx.compose.ui.input.key.Key.Enter, 0))
    }
}
