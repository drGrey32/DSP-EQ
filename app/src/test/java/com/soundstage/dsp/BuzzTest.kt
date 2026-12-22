package com.soundstage.dsp

import com.soundstage.dsp.audio.Buzz
import com.soundstage.dsp.audio.VolumeMeasure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Recordings of a steady tone in a simulated car. */
object TestTones {
    private val n = VolumeMeasure.N * VolumeMeasure.FRAMES
    /**
     * A tone at [f]: [clip] cuts its tops at this height (1 = not); [rattle]: the peak of a panel's impacts, dB; [jitter]: how
     * much each impact differs from the last (0 = all the same); [thd]: the 2nd and 3rd harmonics of a speaker.
     */
    fun rec(f: Double, clip: Double = 1.0, rattle: Double? = null, jitter: Double = 0.5, thd: Double = 0.0, noiseDb: Double = -80.0, seed: Int = 1, tone: Boolean = true): FloatArray {
        val r = Random(seed); val shape = DoubleArray(480) { i -> Math.exp(-i / 60.0) * sin(i * 0.31) + 0.6 * Math.exp(-i / 40.0) * sin(i * 0.53) }
        val x = DoubleArray(n + 480); val nz = 10.0.pow(noiseDb / 20)
        for (i in 0 until n) { val s = if (tone) sin(2 * PI * f * i / 48_000) else 0.0
            x[i] += 0.3 * (s.coerceIn(-clip, clip) + thd * (2 * s * s - 1) + thd * (4 * s * s * s - 3 * s)) + nz * r.nextDouble(-1.7, 1.7) }
        if (rattle != null) { var t = 100.0; val a = 0.3 * 10.0.pow(rattle / 20)
            while (t < n) { val at = (t + jitter * 0.12 * 48_000 / f * r.nextDouble(-1.0, 1.0)).toInt().coerceIn(0, n - 1); val g = a * (1 + jitter * r.nextDouble(-1.0, 1.0))
                for (k in shape.indices) x[at + k] += g * shape[k]; t += 48_000 / f } }
        return FloatArray(n) { x[it].toFloat() }
    }
    /** A large panel at 63 Hz: its impacts also have low sound (300 Hz), so they pass the 3% of the volume check. */
    fun low(a: Double): FloatArray { val x = rec(63.0); val r = Random(5); var t = 200.0
        while (t < n - 2000) { val g = 0.3 * a * (1 + 0.5 * r.nextDouble(-1.0, 1.0)); val at = (t + 60 * r.nextDouble(-1.0, 1.0)).toInt()
            for (k in 0 until 1000) x[at + k] = (x[at + k] + g * (Math.exp(-k / 200.0) * sin(k * 0.033) + 1.5 * Math.exp(-k / 60.0) * sin(k * 0.31))).toFloat(); t += 48_000 / 63.0 }
        return x }
}

/** Clipping or a rattle: a steady tone in a simulated car (DESIGN.md 10.46). */
class BuzzTest {
    private fun rec(f: Double, clip: Double = 1.0, rattle: Double? = null, jitter: Double = 0.5, thd: Double = 0.0, noiseDb: Double = -80.0, seed: Int = 1, tone: Boolean = true) = TestTones.rec(f, clip, rattle, jitter, thd, noiseDb, seed, tone)
    private fun read(f: Double, x: FloatArray, noiseDb: Double = -80.0) = VolumeMeasure.reading(x, f, VolumeMeasure.avgDb(rec(f, tone = false, noiseDb = noiseDb, seed = 99)))

    @Test fun `10_46 clipping is regular, at each bass note and also in some noise`() {
        for (f in listOf(31.7, 48.0, 63.0, 92.4, 180.0, 1000.0)) for (c in listOf(0.9, 0.75, 0.5)) assertEquals("$f Hz at $c", Buzz.REGULAR, read(f, rec(f, clip = c)).buzz)
        assertEquals(Buzz.REGULAR, read(63.0, rec(63.0, clip = 0.7, noiseDb = -62.0), -62.0).buzz)
        assertTrue(read(63.0, rec(63.0, clip = 0.7)).thd!! > 3)
    }

    @Test fun `10_46 a loose panel is irregular`() {
        for (f in listOf(31.7, 48.0, 63.0, 92.4, 180.0)) for (db in listOf(-12.0, -22.0)) assertEquals("$f Hz at $db", Buzz.RATTLE, read(f, rec(f, rattle = db)).buzz)
        // strong enough to pass the 3% of the volume check
        read(63.0, TestTones.low(0.25)).let { assertTrue("${it.thd}", it.thd!! > 3); assertEquals(Buzz.RATTLE, it.cause) }
    }

    @Test fun `10_46 a very regular rattle or both together are never called a sure rattle or a sure clip without cause`() {
        assertEquals("the same in each cycle: looks like clipping", Buzz.REGULAR, read(63.0, rec(63.0, rattle = -10.0, jitter = 0.0)).buzz)
        assertEquals("strong clipping with a weak rattle", Buzz.UNSURE, read(63.0, rec(63.0, clip = 0.6, rattle = -16.0)).cause)
    }

    @Test fun `10_46 a clean tone and a soft speaker have no buzz`() {
        assertEquals(Buzz.NONE, read(63.0, rec(63.0)).buzz); assertEquals(Buzz.NONE, read(48.0, rec(48.0, thd = 0.05)).buzz)
        assertEquals("only noise", Buzz.NONE, read(63.0, rec(63.0, noiseDb = -50.0), -50.0).buzz)
    }
}
