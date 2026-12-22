package com.soundstage.dsp

import com.soundstage.dsp.audio.Slot
import com.soundstage.dsp.audio.Sweep
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.Coeffs
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** A simulated car, head unit and microphone for the sweep tests: filters, delays, noise, clock error, gain control. */
class SimCar(val left: List<Band> = emptyList(), val right: List<Band> = emptyList(), val mic: List<Band> = emptyList(), val rightLateMs: Double = 0.0,
             val noiseDbfs: Double = -80.0, val ppm: Double = 0.0, val latency: Int = 9000, val gainDb: Double = -8.0, val agc: Double = 0.0, val distort: Double = 0.0, val seed: Int = 1) {
    companion object {
        fun filter(x: DoubleArray, b: Band): DoubleArray {
            val k = when (b.type) { BandType.LOW_CUT -> 'h'; BandType.LOW_SHELF -> 'l'; BandType.HIGH_SHELF -> 's'; else -> 'p' }
            val c = Coeffs.rbj(k, b.freq, b.gain, b.q); var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
            return DoubleArray(x.size) { val y = c.b0 * x[it] + c.b1 * x1 + c.b2 * x2 - c.a1 * y1 - c.a2 * y2; x2 = x1; x1 = x[it]; y2 = y1; y1 = y; y }
        }
    }
    /** What the microphone records while [slots] play with [eq] on. [slam]: a loud knock at this slot. */
    fun record(slots: List<Slot>, levelDb: Double, eq: List<Band> = emptyList(), slam: Int = -1): FloatArray {
        val n = Sweep.length(slots.size); val total = n + 40_000; val pcm = FloatArray(2 * n).also { Sweep.fill(it, 0, slots, levelDb) }
        fun side(ch: Int, bands: List<Band>, late: Int): DoubleArray {
            var y = DoubleArray(total); for (i in 0 until n) { val v = pcm[2 * i + ch].toDouble(); val j = i + latency + late; if (j < total) y[j] = v }
            if (distort > 0) for (i in y.indices) y[i] = y[i] + distort * y[i] * y[i] / 10.0.pow(levelDb / 20)
            for (b in bands + eq) y = filter(y, b)
            return y
        }
        val a = side(0, left, 0); val b = side(1, right, Math.round(rightLateMs * 48).toInt())
        var y = DoubleArray(total) { (a[it] + b[it]) * 10.0.pow(gainDb / 20) }
        for (m in mic) y = filter(y, m)
        if (agc > 0) { var env = 1e-4; for (i in y.indices) { env = maxOf(env * 0.99995, abs(y[i])); y[i] = y[i] * (0.1 / maxOf(env, 1e-3)).pow(agc) } }
        if (ppm != 0.0) { val s = y; y = DoubleArray(total) { i -> val t = i * (1 + ppm * 1e-6); val c = t.toInt(); var v = 0.0
            for (j in c - 11..c + 12) if (j in s.indices) { val d = t - j; val q = PI * d; v += s[j] * (if (abs(q) < 1e-9) 1.0 else sin(q) / q) * (0.5 + 0.5 * cos(PI * d / 13)) }; v } }
        val r = Random(seed); val g = 10.0.pow(noiseDbfs / 20) * 1.73
        if (slam >= 0) { val at = Sweep.LEAD + latency + slam * Sweep.SLOT + 60_000; for (i in 0 until 48_000) y[at + i] += r.nextDouble(-0.3, 0.3) }
        return FloatArray(total) { (y[it] + r.nextDouble(-g, g)).toFloat() }
    }
}
