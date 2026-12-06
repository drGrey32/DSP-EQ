package com.soundstage.dsp.dsp

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.log10

/**
 * Inline passive parts (series capacitor, parallel coil) with a driver, calculated together (System, This car).
 * The driver is a resonant motional impedance (Re, Fs, Qts; Qms = 4) plus voice-coil inductance Le.
 */
data class PassiveModel(val cUf: Double, val lMh: Double, val re: Double, val fs: Double, val qts: Double, val leMh: Double) {
    private data class C(val re: Double, val im: Double) {
        operator fun plus(o: C) = C(re + o.re, im + o.im)
        operator fun times(o: C) = C(re * o.re - im * o.im, re * o.im + im * o.re)
        operator fun div(o: C): C { val d = o.re * o.re + o.im * o.im; return C((re * o.re + im * o.im) / d, (im * o.re - re * o.im) / d) }
        val abs get() = hypot(re, im)
    }
    private val one = C(1.0, 0.0)

    private fun h(f: Double, withFilter: Boolean): C {
        val w = 2 * PI * f; val ws = 2 * PI * fs; val qms = 4.0
        val qes = if (qts < qms - 0.01) 1 / (1 / qts - 1 / qms) else 100.0
        val rp = re * qms / qes; val lp = re / (qes * ws); val cp = qes / (re * ws)
        val zMot = one / (C(1 / rp, 0.0) + one / C(0.0, w * lp) + C(0.0, w * cp))
        val zS = C(re, w * leMh / 1000) + zMot
        var zP = zS
        if (withFilter && lMh > 0) { val zl = C(0.0, w * lMh / 1000); zP = (zS * zl) / (zS + zl) }
        val zC = if (withFilter && cUf > 0) one / C(0.0, w * cUf * 1e-6) else C(0.0, 0.0)
        return C(0.0, w) * ((zP / (zP + zC)) * (zMot / zS))
    }

    /** Level in dB relative to the driver alone at 5 kHz. */
    fun db(f: Double, withFilter: Boolean) = 20 * log10(h(f, withFilter).abs / h(5000.0, false).abs)

    /** First frequency above 60 Hz where the filtered response is within 3 dB, or null. */
    fun minus3(): Double? = (0..280).map { 20 * Math.pow(1000.0, it / 280.0) }.firstOrNull { it > 60 && db(it, true) > -3 }

    /** The −3 dB point printed on the capacitor's label, for a 4 Ω load. */
    val labelHz get() = if (cUf > 0) 1 / (2 * PI * 4 * cUf * 1e-6) else null

    /** Phase change at 700 Hz caused by the parts, in degrees. */
    fun phaseAt700(): Double { val q = h(700.0, true) / h(700.0, false); return atan2(q.im, q.re) * 180 / PI }
}
