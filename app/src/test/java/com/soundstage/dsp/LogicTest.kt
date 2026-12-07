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
}
