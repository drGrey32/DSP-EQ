package com.soundstage.dsp

import com.soundstage.dsp.audio.AutoEq
import com.soundstage.dsp.audio.Calibration
import com.soundstage.dsp.audio.MicMath
import com.soundstage.dsp.audio.Slot
import com.soundstage.dsp.audio.Sweep
import com.soundstage.dsp.audio.Trust
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.Eq
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** DESIGN.md 10.42: the sweep measurement, the microphone test, the trust range and the fit, on simulated cars and microphones. */
class SweepTest {
    private val f = Sweep.freqs; private val lv = Sweep.LEVEL_DBFS
    private fun col(hz: Double) = f.indices.minBy { abs(f[it] - hz) }
    private fun bell(hz: Double, g: Double, q: Double) = Band(BandType.BELL, hz, g, q)
    private val car = listOf(bell(63.0, 8.0, 1.5), bell(160.0, 5.0, 2.0), bell(900.0, 4.0, 1.2), bell(3500.0, -4.0, 1.5))
    /** The largest error (dB) of a measured curve against the true one, both set to 0 dB at 1 kHz. */
    private fun off(m: DoubleArray, truth: (Double) -> Double, lo: Double, hi: Double): Double { val k = col(1000.0); val a = m[k] - truth(f[k]); return f.indices.filter { f[it] in lo..hi }.maxOf { abs(m[it] - truth(f[it]) - a) } }

    @Test fun `a sweep reads the car within 0,3 dB, with a clock error, a latency and noise`() {
        val sim = SimCar(car, car + bell(2000.0, 3.0, 1.0), rightLateMs = 1.2, noiseDbfs = -70.0, ppm = 80.0)
        val (r, _) = Sweep.position(sim.record(Sweep.PLACE, lv), Sweep.PLACE, lv)
        assertTrue("left ${off(r.left, { Eq.curveDb(car, it) }, 30.0, 15_000.0)}", off(r.left, { Eq.curveDb(car, it) }, 40.0, 15_000.0) < 0.3)
        assertTrue("right", off(r.right, { Eq.curveDb(car + bell(2000.0, 3.0, 1.0), it) }, 40.0, 15_000.0) < 0.3)
        assertEquals("the right side arrives 1.2 ms later", 1.2, r.rightLateMs!!, 0.05)
        assertEquals("the clock", 80.0, abs(r.clockPpm), 4.0); assertTrue("steady: ${r.spreadDb}", r.spreadDb < 0.3); assertTrue("no distortion: ${r.thd}", r.thd < 0.3)
    }

    @Test fun `the bass is the true sum of the sides, the treble is not comb filtered`() {
        val (r, _) = Sweep.position(SimCar(rightLateMs = 5.0).record(Sweep.PLACE, lv), Sweep.PLACE, lv)
        // 5 ms late: the two sides cancel at 100 Hz and add at 200 Hz; at 1.1 kHz the noise test would show a notch, the power sum does not
        assertTrue("cancel at 100 Hz: ${r.both[col(100.0)] - r.left[col(100.0)]}", r.both[col(100.0)] < r.left[col(100.0)] - 10)
        assertEquals("no notch at 1.1 kHz", 3.0, r.both[col(1100.0)] - r.left[col(1100.0)], 0.2); assertEquals("45° apart at 25 Hz", 2.3, r.both[col(25.0)] - r.left[col(25.0)], 0.4)
    }

    @Test fun `a knock in one sweep is seen, and a retry leaves it out`() {
        val sim = SimCar(car, car, noiseDbfs = -75.0)
        val (bad, shots) = Sweep.position(sim.record(Sweep.PLACE, lv, slam = 2), Sweep.PLACE, lv)
        assertTrue("not steady: ${bad.spreadDb}", bad.spreadDb > 1.0)
        val (ok, _) = Sweep.position(sim.record(Sweep.PLACE, lv), Sweep.PLACE, lv, shots)
        assertTrue("steady after the retry: ${ok.spreadDb}", ok.spreadDb < 0.3); assertTrue(off(ok.left, { Eq.curveDb(car, it) }, 40.0, 12_000.0) < 0.4)
    }

    @Test fun `no sweep in the recording is an error, not a result`() {
        assertNull(Sweep.locate(SimCar(gainDb = -200.0).record(Sweep.PLACE, lv)))
    }

    @Test fun `the level steps find a gain control, and pass a straight microphone`() {
        val ok = Sweep.check(SimCar(car, car, noiseDbfs = -75.0).record(Sweep.CHECK, lv), lv)
        assertEquals(20.0, ok.steps!!.stepDb, 0.2); assertTrue("${ok.steps!!.stepErr}", ok.steps!!.stepErr < 0.6); assertTrue(ok.spreadDb < 0.3)
        val agc = Sweep.check(SimCar(car, car, noiseDbfs = -75.0, agc = 0.4).record(Sweep.CHECK, lv), lv)
        assertTrue("20 dB down reads ${agc.steps!!.stepDb}", agc.steps!!.stepDb < 14); assertTrue(agc.steps!!.stepErr > 4)
    }

    @Test fun `the low cut and the top of the microphone limit its range`() {
        val cut = List(3) { Band(BandType.LOW_CUT, 150.0, 0.0, 0.7) }
        val r = Sweep.check(SimCar(mic = cut, noiseDbfs = -90.0).record(Sweep.CHECK, lv), lv).limits!!
        assertTrue("from ${f[r.first]}", f[r.first] in 60.0..200.0)
        val full = Sweep.check(SimCar(noiseDbfs = -90.0).record(Sweep.CHECK, lv), lv).limits!!
        assertTrue("${f[full.first]} to ${f[full.last]}", f[full.first] < 25 && f[full.last] > 18_000)
    }

    @Test fun `distortion is read from the same sweep`() {
        val r = Sweep.check(SimCar(distort = 0.04, noiseDbfs = -90.0).record(Sweep.CHECK, lv), lv)      // a·x² with a = 0.04: 2 % second harmonic
        assertEquals(2.0, r.thd, 0.4)
    }

    @Test fun `a microphone with no calibration is trusted from about 200 Hz to 5 kHz, a calibrated one much wider`() {
        val quiet = DoubleArray(f.size) { -60.0 }; val lev = DoubleArray(f.size); val zero = DoubleArray(f.size)
        val s = Trust.of(f, null, lev, quiet, zero, null, f.indices); val r = Trust.range(f, s)!!
        assertEquals(200.0, f[r.first], 25.0); assertEquals(5000.0, f[r.last], 500.0)
        val cal = Calibration.parse((0 until 20).joinToString("\n") { "${20 + it * 1000} 0.0" })
        val c = Trust.range(f, Trust.of(f, cal, lev, quiet, zero, null, f.indices))!!; assertTrue(f[c.first] < 25 && f[c.last] > 18_000)
        // noise and level-step errors take range away
        val bad = Trust.of(f, cal, lev, DoubleArray(f.size) { if (f[it] < 100) 2.0 else -60.0 }, zero, DoubleArray(f.size) { if (f[it] > 6000) 8.0 else 0.0 }, f.indices)
        val b = Trust.range(f, bad)!!; assertTrue(f[b.first] >= 95 && f[b.last] <= 6200)
        assertEquals(0.0, Trust.weight(4.0), 1e-9); assertTrue(Trust.weight(0.7) > 0.9)
    }

    @Test fun `the fit corrects a car, whole chip steps too, and leaves the frequencies it cannot trust`() {
        val m = DoubleArray(f.size) { AutoEq.target(f[it], "ref") + Eq.curveDb(car, f[it]) }; val cal = Trust.microphone(f, Calibration.parse((0 until 20).joinToString("\n") { "${20 + it * 1000} 0.0" }))
        val (bands, before, after) = AutoEq.solve(f, m, "ref", sigma = cal)
        assertTrue("$before to $after with ${bands.size}", before > 6 && after < 2.2 && bands.size <= 8)
        val (chip, _, chipAfter) = AutoEq.solve(f, m, "ref", sigma = cal, wholeDb = true)
        assertTrue(chip.all { it.gain == Math.rint(it.gain) } && chipAfter < 2.6)
        // the same car with an uncalibrated microphone: nothing at 63 Hz
        val s = Trust.of(f, null, DoubleArray(f.size), DoubleArray(f.size) { -60.0 }, DoubleArray(f.size), null, f.indices)
        val (part, _, _) = AutoEq.solve(f, m, "ref", sigma = s)
        assertTrue("0 dB at 63 Hz: ${Eq.curveDb(part, 63.0)}", abs(Eq.curveDb(part, 63.0)) < 0.8); assertTrue("some cut at 900 Hz", Eq.curveDb(part, 900.0) < -1.5)
    }

    @Test fun `a narrow dip is not boosted`() {
        val m = DoubleArray(f.size) { AutoEq.target(f[it], "ref") + Eq.bandDb(bell(700.0, -11.0, 8.0), f[it]) }
        val (bands, _, _) = AutoEq.solve(f, m, "ref"); assertTrue("$bands", Eq.curveDb(bands, 700.0) < 1.5)
    }

    @Test fun `a phone as a second opinion - half of the difference, trusted where the two agree`() {
        val mine = DoubleArray(f.size) { Eq.bandDb(bell(6000.0, 8.0, 1.5), f[it]) }; val phone = DoubleArray(f.size) { -20.0 }
        val (curve, sigma, r) = Trust.fromPhone(f, mine, f.indices, phone, f.indices)
        assertEquals(4.0, curve[col(6000.0)], 0.4); assertTrue(sigma[col(6000.0)] > Trust.MAX); assertTrue(sigma[col(500.0)] < 2); assertTrue(f[r!!.last] < 6000 && f[r.first] < 30)
        // the file keeps the uncertainty; a stranger's third column (a phase) is not read as one
        val text = MicMath.fileText("x", f, curve, sigma); assertNotNull(Calibration.parse(text)!!.sigmaAt(f)); assertEquals(sigma[col(6000.0)], Calibration.parse(text)!!.sigmaAt(f)!![col(6000.0)], 0.1)
        assertNull(Calibration.parse((0 until 20).joinToString("\n") { "${20 + it * 1000} 0.0 45.0" })!!.sigmaAt(f))
    }

    @Test fun `a phone recording at 44,1 kHz that starts late gives the same curve`() {
        val x = SimCar(car, car, noiseDbfs = -75.0).record(Sweep.CHECK, lv)
        val long = FloatArray(400_000) + x; val at441 = FloatArray((long.size * 0.91875).toInt()).also { o -> for (i in o.indices) { val t = i / 0.91875; var v = 0.0; val c = t.toInt()
            for (j in c - 11..c + 12) if (j in long.indices) { val d = (t - j) * 0.91875; val q = Math.PI * d; v += 0.91875 * long[j] * (if (abs(q) < 1e-9) 1.0 else Math.sin(q) / q) * (0.5 + 0.5 * Math.cos(Math.PI * (t - j) / 13)) }; o[i] = v.toFloat() } }
        val r = Sweep.check(Sweep.resample(at441, 44_100), lv)
        assertTrue("${off(r.level, { Eq.curveDb(car, it) }, 40.0, 12_000.0)}", off(r.level, { Eq.curveDb(car, it) }, 40.0, 12_000.0) < 0.5); assertEquals(20.0, r.steps!!.stepDb, 0.3)
    }
}
