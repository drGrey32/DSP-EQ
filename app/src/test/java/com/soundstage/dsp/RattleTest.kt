package com.soundstage.dsp

import com.soundstage.dsp.audio.Rattle
import com.soundstage.dsp.audio.Rattle.Fault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** The rattle check on a simulated car (DESIGN.md 10.45): bass with nulls, speaker harmonics, noise and loose panels. */
class RattleTest {
    /** A loose panel: it shakes at [hz], [width] octaves wide; [db]: the peak of its impacts against the bass. */
    private class Panel(val hz: Double, val db: Double, val width: Double = 0.12)
    private fun car(panels: List<Panel>, noiseDb: Double = -75.0, thd: Double = 0.01, lateMs: Int = 180, gain: Double = 0.4, slamAt: Int = -1, seed: Int = 1): FloatArray {
        val r = Random(seed); val x = FloatArray(Rattle.LENGTH); val late = lateMs * 48; val buf = FloatArray(2)
        val nz = 10.0.pow(noiseDb / 20); var ring = 0.0; var y1 = 0.0; var y2 = 0.0; var last = 0f
        for (i in x.indices) {
            var v = nz * r.nextDouble(-1.7, 1.7)
            if (i >= late) {
                Rattle.fill(buf, (i - late).toLong()); val s = buf[0].toDouble() * 2      // the sweep at ±1
                val at = (i - late - Rattle.LEAD).let { if (it >= Rattle.SWEEP) it - Rattle.SWEEP - Rattle.GAP else it }
                if (at in 0 until Rattle.SWEEP) {
                    val f = Rattle.freqAt(at / 48_000.0)
                    // a cabin null at 70 Hz, and 2nd and 3rd harmonics of the speaker
                    val cabin = 1 - 0.8 * exp(-(ln(f / 70) / 0.12).pow(2))
                    v += gain * cabin * (s + thd * (2 * s * s - 1) + thd * (4 * s * s * s - 3 * s))
                    // the panel hits its clip once in each cycle: a short burst that rings near 2 kHz
                    if (last < 0 && s >= 0) ring = panels.sumOf { p -> 10.0.pow(p.db / 20) * exp(-(ln(f / p.hz) / ln(2.0) / p.width).pow(2)) }
                    last = s.toFloat()
                }
            }
            val hit = ring; ring *= 0.985
            val y = hit * r.nextDouble(-1.0, 1.0) + 1.6 * y1 - 0.72 * y2; y2 = y1; y1 = y; v += gain * 0.3 * y
            if (slamAt >= 0 && i in slamAt until slamAt + 9600) v += 0.2 * r.nextDouble(-1.0, 1.0)
            x[i] = v.toFloat()
        }
        return x
    }
    private fun near(want: List<Double>, got: List<Double>?) { assertTrue("$want, found $got", got != null && got.size == want.size && want.zip(got).all { (a, b) -> abs(ln(b / a) / ln(2.0)) < 0.06 }) }

    @Test fun `10_45 two loose panels are found, the strongest first`() {
        near(listOf(92.0, 48.0), Rattle.read(car(listOf(Panel(48.0, -28.0), Panel(92.0, -20.0)))).found)
        near(listOf(41.0), Rattle.read(car(listOf(Panel(41.0, -26.0)), lateMs = 620)).found)
        near(listOf(180.0), Rattle.read(car(listOf(Panel(180.0, -26.0)), lateMs = 40, seed = 4)).found)
        // in the cabin null, where the bass at the microphone is weak
        near(listOf(70.0), Rattle.read(car(listOf(Panel(70.0, -24.0)))).found)
    }

    @Test fun `10_45 a tight car has none, also with distorting speakers`() {
        assertEquals(emptyList<Double>(), Rattle.read(car(emptyList())).found)
        assertEquals(emptyList<Double>(), Rattle.read(car(emptyList(), thd = 0.08)).found)
        assertEquals(emptyList<Double>(), Rattle.read(car(emptyList(), noiseDb = -95.0, seed = 3)).found)
    }

    @Test fun `10_45 a door slam in one sweep is not a rattle`() {
        val at = Rattle.LEAD + 5 * 48_000
        assertEquals(emptyList<Double>(), Rattle.read(car(emptyList(), slamAt = at)).found)
        near(listOf(110.0), Rattle.read(car(listOf(Panel(110.0, -24.0)), slamAt = at)).found)
    }

    @Test fun `10_45 no sweep, too much noise and an overloaded microphone say so`() {
        val r = Random(2)
        assertEquals(Fault.NOT_HEARD, Rattle.read(FloatArray(Rattle.LENGTH) { (0.01 * r.nextDouble(-1.0, 1.0)).toFloat() }).fault)
        assertEquals(Fault.NOISY, Rattle.read(car(listOf(Panel(48.0, -20.0)), noiseDb = -38.0)).fault)
        val loud = car(emptyList(), gain = 1.3).let { x -> FloatArray(x.size) { x[it].coerceIn(-1f, 1f) } }
        assertEquals(Fault.OVERLOAD, Rattle.read(loud).fault); assertNull(Rattle.read(loud).found)
    }

    @Test fun `10_45 the sweep goes from 30 to 250 Hz and is quiet before, between and after`() {
        assertEquals(30.0, Rattle.freqAt(0.0), 1e-9); assertEquals(250.0, Rattle.freqAt(Rattle.SWEEP / 48_000.0), 1e-6)
        fun peak(from: Int, n: Int): Double { val b = FloatArray(2 * n); Rattle.fill(b, from.toLong()); return b.maxOf { abs(it) }.toDouble() }
        assertEquals(0.0, peak(0, Rattle.LEAD), 0.0); assertEquals(0.0, peak(Rattle.LEAD + Rattle.SWEEP, Rattle.GAP), 0.0); assertEquals(0.0, peak(Rattle.PLAY, 48_000), 0.0)
        assertEquals(10.0.pow(-6 / 20.0), peak(Rattle.LEAD, Rattle.SWEEP), 0.001)
    }
}
