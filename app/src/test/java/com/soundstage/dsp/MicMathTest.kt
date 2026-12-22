package com.soundstage.dsp

import com.soundstage.dsp.audio.Calibration
import com.soundstage.dsp.audio.MicMath
import com.soundstage.dsp.audio.Rta
import com.soundstage.dsp.state.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10
import kotlin.math.pow

/** DESIGN.md 10.30: the maths of the microphone check and the calibration maker, and the verdict thresholds of 10.30.1. */
class MicMathTest {
    private val f = Rta.freqs()
    private fun flat(db: Double) = DoubleArray(f.size) { db }

    @Test fun `band level is the power sum of the columns 100 Hz to 10 kHz`() {
        val n = f.count { it in 100.0..10_000.0 }
        assertEquals(-40.0 + 10 * log10(n.toDouble()), MicMath.bandLevel(f, flat(-40.0)), 1e-6)
        // a full-scale sine reads 0 dB: its RMS is −3 dBFS
        val sine = DoubleArray(f.size) { if (it == f.indices.minBy { i -> kotlin.math.abs(f[i] - 1000.0) }) 0.0 else -200.0 }
        assertEquals(-3.01, MicMath.dbfs(f, sine), 0.01)
    }

    @Test fun `repeatability is the largest half range of the third-octave bands`() {
        val a = flat(-30.0); val b = flat(-30.0).also { r -> f.indices.filter { f[it] in 950.0..1050.0 }.forEach { r[it] = -28.0 } }
        val s = MicMath.spread(f, listOf(a, a, b))
        assertTrue("about ±0.3 to ±1 dB at 1 kHz: $s", s > 0.2 && s < 1.0)
        assertEquals(0.0, MicMath.spread(f, listOf(a, a, a)), 1e-9)
        assertEquals(21, MicMath.THIRDS.size); assertEquals(100.0, MicMath.THIRDS.first(), 1e-9)
    }

    @Test fun `smoothing to 1-6 octave keeps a flat curve and softens a step`() {
        val smooth = MicMath.smooth(f, flat(3.0)); assertTrue(smooth.all { kotlin.math.abs(it - 3.0) < 1e-9 })
        val step = DoubleArray(f.size) { if (f[it] < 1000) 0.0 else 6.0 }
        val s = MicMath.smooth(f, step); val k = f.indices.minBy { kotlin.math.abs(f[it] - 1000.0) }
        assertTrue("a ramp at the step: ${s[k]}", s[k] > 0.5 && s[k] < 5.5)
    }

    @Test fun `the difference is your microphone less the true sound, relative, limited and 0 dB outside the valid range`() {
        // the true sound is flat; the reference reads +2 dB at the top and its file says +2 dB there; your microphone rolls
        // off the bass below 200 Hz and sits 6 dB lower overall
        val refErr = DoubleArray(f.size) { if (f[it] > 8000) 2.0 else 0.0 }
        val ref = DoubleArray(f.size) { -30.0 + refErr[it] }
        val mine = DoubleArray(f.size) { -36.0 + if (f[it] < 200) -12 * log10(200 / f[it]) / log10(2.0) else 0.0 }
        // the reference noise is high below 40 Hz: no data there
        val refNoise = DoubleArray(f.size) { if (f[it] < 40) -35.0 else -90.0 }
        val d = MicMath.difference(f, mine, flat(-90.0), ref, refNoise, refErr)
        val r = d.range; assertNotNull(r)
        assertTrue("the range starts above 40 Hz: ${f[r!!.first]}", f[r.first] >= 40.0)
        val at = { hz: Double -> d.curve[f.indices.minBy { kotlin.math.abs(f[it] - hz) }] }
        assertEquals("relative: 0 dB at 1 kHz", 0.0, at(1000.0), 0.05)
        assertEquals("the reference file is applied: 0 dB at 12 kHz", 0.0, at(12_000.0), 0.3)
        assertTrue("the bass roll-off of your microphone: ${at(100.0)}", at(100.0) < -8)
        assertEquals("0 dB outside the range", 0.0, at(25.0), 1e-9)
        // limited to ±20 dB
        val big = MicMath.difference(f, DoubleArray(f.size) { -36.0 + if (f[it] > 5000) 40.0 else 0.0 }, flat(-120.0), flat(-30.0), flat(-120.0), null)
        assertTrue(big.curve.all { it in -20.0..20.0 }); assertEquals(20.0, big.curve.last(), 1e-9)
        // no sound over the noise at all: no range, all 0 dB
        val none = MicMath.difference(f, flat(-60.0), flat(-60.0), flat(-60.0), flat(-60.0), null)
        assertNull(none.range); assertTrue(none.curve.all { it == 0.0 })
    }

    @Test fun `the range note names the frequencies without data`() {
        val k = f.indices.first { f[it] >= 45 }
        assertEquals("No data below ${Math.round(f[k])}\u00A0Hz", MicMath.rangeNote(f, k..f.lastIndex))
        assertEquals(null, MicMath.rangeNote(f, f.indices))
        assertTrue(MicMath.rangeNote(f, 10..200)!!.startsWith("No data below") && MicMath.rangeNote(f, 10..200)!!.contains("and above"))
    }

    @Test fun `the file is Hz dB text that the app loads`() {
        val curve = DoubleArray(f.size) { if (f[it] < 100) -6.0 else 0.0 }
        val text = MicMath.fileText("LM1 from UMIK-1, 16 Dec 2026.txt", f, curve)
        assertTrue(text.startsWith("# ")); assertEquals(f.size + 2, text.trim().lines().size)
        val c = Calibration.parse(text); assertNotNull(c)
        assertEquals(-6.0, c!!.at(doubleArrayOf(50.0))[0].toDouble(), 0.01); assertEquals(0.0, c.at(doubleArrayOf(1000.0))[0].toDouble(), 0.01)
    }

    @Test fun `the facts in Android's words`() {
        assertEquals("48\u00A0kHz", MicMath.ratesText(listOf(48_000))); assertEquals("44.1, 48\u00A0kHz", MicMath.ratesText(listOf(48_000, 44_100)))
        assertEquals("Any", MicMath.ratesText(emptyList())); assertEquals("Mono", MicMath.channelsText(listOf(1))); assertEquals("Stereo", MicMath.channelsText(listOf(1, 2)))
        val vr = MicMath.factRows("LM1", listOf(48_000), listOf(1), unprocessed = false).last()
        assertEquals("the level steps say whether a path changes the sound (10.42)", Mark.OK, vr.mark); assertEquals("Voice recognition", vr.value)
    }

    /** The thresholds of the 10.30.1 table. */
    @Test fun `the verdict thresholds`() {
        fun tests(gap: Double = 40.0, peak: Double = -10.0, spread: Double = 0.4, cal: String? = "UMIK-1.txt", step: Double? = 0.4, lo: Double = 38.0, thd: Double = 0.6) =
            MicMath.testRows(-70.0, gap, peak, spread, step?.let { 20 - it }, step, lo, 16_000.0, thd, cal)
        fun verdict(rows: List<MicMath.Row>) = MicMath.verdict(rows, 197.0, 5040.0)
        fun mark(label: String, rows: List<MicMath.Row>) = rows.first { it.label == label }.mark
        assertEquals(Mark.OK, mark("Noise floor", tests(gap = 30.0))); assertEquals(Mark.CAUTION, mark("Noise floor", tests(gap = 29.9)))
        assertEquals(Mark.CAUTION, mark("Noise floor", tests(gap = 20.0))); assertEquals(Mark.DANGER, mark("Noise floor", tests(gap = 19.9)))
        assertEquals(Mark.OK, mark("Clipping", tests(peak = -1.1))); assertEquals(Mark.CAUTION, mark("Clipping", tests(peak = -1.0)))
        assertEquals(Mark.OK, mark("Repeatability", tests(spread = 1.0))); assertEquals(Mark.CAUTION, mark("Repeatability", tests(spread = 1.5)))
        assertEquals(Mark.CAUTION, mark("Repeatability", tests(spread = 2.0))); assertEquals(Mark.DANGER, mark("Repeatability", tests(spread = 2.1)))
        assertEquals(Mark.CAUTION, mark("Calibration", tests(cal = null)))
        val facts = MicMath.factRows("LM1", listOf(48_000), listOf(1), true)
        assertEquals("−70\u00A0dBFS, 40\u00A0dB under the test sound", tests().first().value)
        assertEquals(Mark.OK to "Trusted from 200\u00A0Hz to 5\u00A0kHz", verdict(facts + tests()))
        assertEquals("no calibration is in the range, not a problem of its own", Mark.OK, verdict(facts + tests(cal = null)).first)
        assertEquals(Mark.CAUTION to MicMath.NOT_TRUSTED, MicMath.verdict(facts + tests(), 0.0, 0.0))
        assertEquals("20\u00A0dB down reads 19.6\u00A0dB", tests().first { it.label == "Level steps" }.value); assertEquals("38\u00A0Hz to 16\u00A0kHz", tests().first { it.label == "Frequency limits" }.value)
        assertEquals(Mark.CAUTION, mark("Level steps", tests(step = 1.1))); assertEquals(Mark.DANGER to MicMath.CHANGES_LEVEL, verdict(facts + tests(step = 9.0))); assertEquals(Mark.CAUTION, mark("Level steps", tests(step = null)))
        assertEquals(Mark.DANGER, mark("Frequency limits", tests(lo = 0.0))); assertEquals(Mark.CAUTION to MicMath.DISTORTS, verdict(facts + tests(thd = 3.4)))
        assertEquals(Mark.CAUTION to MicMath.NOISY, verdict(facts + tests(gap = 25.0, cal = null)))
        assertEquals(Mark.DANGER to MicMath.TOO_NOISY, verdict(facts + tests(gap = 10.0, peak = 0.0)))
        assertEquals("the first problem in row order", Mark.CAUTION to MicMath.CLIPS, verdict(facts + tests(peak = 0.0, spread = 3.0)))
        assertEquals(Mark.DANGER to MicMath.NOT_STEADY, verdict(facts + tests(spread = 3.0)))
        assertEquals("the input path is no problem", Mark.DANGER to MicMath.TOO_NOISY, verdict(MicMath.factRows("LM1", emptyList(), emptyList(), false) + tests(gap = 10.0)))
        assertEquals(1.0, 10.0.pow(0.0), 0.0)
    }
}
