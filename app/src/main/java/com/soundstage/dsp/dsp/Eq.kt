package com.soundstage.dsp.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

const val FS = 48_000.0

enum class BandType(val label: String) { BELL("Bell"), LOW_SHELF("Low shelf"), HIGH_SHELF("High shelf"), NOTCH("Notch"), LOW_CUT("Low cut") }

/** One user band. Gain in dB (−12…+12), Q 0.7…100, frequency 20 Hz…20 kHz. */
data class Band(val type: BandType = BandType.BELL, val freq: Double = 500.0, val gain: Double = 0.0, val q: Double = 1.4, val on: Boolean = true) {
    /** Inside the chip's ranges; a value that is not a number becomes the default (never NaN or infinity). */
    fun clamped() = copy(freq = (if (freq.isFinite()) freq else 500.0).coerceIn(20.0, 20_000.0), gain = (if (gain.isFinite()) gain else 0.0).coerceIn(-12.0, 12.0),
        q = (if (q.isFinite()) q else 1.4).coerceIn(qRange(type)))
    companion object {
        /** Width (Q) range of a type: a notch 2 to 20 (design QR), the others 0.7 to 100. */
        fun qRange(t: BandType) = if (t == BandType.NOTCH) 2.0..20.0 else 0.7..100.0
    }
    val finite get() = freq.isFinite() && gain.isFinite() && q.isFinite()
}

/** Normalised biquad (a0 = 1). */
data class Coeffs(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
    /** b0 b1 b2 a1 a2 with a1/a2 sign-flipped, each Q5.27 big-endian 4 bytes (C32107_DSP §2.2). */
    fun toQ527Bytes(): ByteArray {
        val out = ByteArray(20)
        listOf(b0, b1, b2, -a1, -a2).forEachIndexed { i, v ->
            val q = (v * (1L shl 27)).roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
            out[4 * i] = (q ushr 24).toByte(); out[4 * i + 1] = (q ushr 16).toByte()
            out[4 * i + 2] = (q ushr 8).toByte(); out[4 * i + 3] = q.toByte()
        }
        return out
    }

    /** Magnitude in dB at f. */
    fun dbAt(f: Double): Double {
        val w = 2 * PI * f / FS
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2; val ni = -(b1 * s1 + b2 * s2)
        val dr = 1 + a1 * c1 + a2 * c2; val di = -(a1 * s1 + a2 * s2)
        return max(-60.0, 10 * log10((nr * nr + ni * ni) / (dr * dr + di * di) + 1e-12))
    }

    companion object {
        /** RBJ cookbook: peaking, low/high shelf, high-pass (same formulas as the design and as com.syu.ms J1). */
        fun rbj(kind: Char, f0: Double, gainDb: Double, q: Double): Coeffs {
            val a = 10.0.pow(gainDb / 40); val w0 = 2 * PI * f0 / FS; val cs = cos(w0); val al = sin(w0) / (2 * q)
            val r: DoubleArray = when (kind) {
                'p' -> doubleArrayOf(1 + al * a, -2 * cs, 1 - al * a, 1 + al / a, -2 * cs, 1 - al / a)
                'h' -> doubleArrayOf((1 + cs) / 2, -(1 + cs), (1 + cs) / 2, 1 + al, -2 * cs, 1 - al)
                'l' -> { val s = 2 * sqrt(a) * al
                    doubleArrayOf(a * ((a + 1) - (a - 1) * cs + s), 2 * a * ((a - 1) - (a + 1) * cs), a * ((a + 1) - (a - 1) * cs - s),
                        (a + 1) + (a - 1) * cs + s, -2 * ((a - 1) + (a + 1) * cs), (a + 1) + (a - 1) * cs - s) }
                else -> { val s = 2 * sqrt(a) * al
                    doubleArrayOf(a * ((a + 1) + (a - 1) * cs + s), -2 * a * ((a - 1) + (a + 1) * cs), a * ((a + 1) + (a - 1) * cs - s),
                        (a + 1) - (a - 1) * cs + s, 2 * ((a - 1) - (a + 1) * cs), (a + 1) - (a - 1) * cs - s) }
            }
            return Coeffs(r[0] / r[3], r[1] / r[3], r[2] / r[3], r[4] / r[3], r[5] / r[3])
        }
    }
}

/** What one chip band receives through the service (cmds 1, 15, 16): bell only, 1 dB gain steps. */
data class ChipBell(val freq: Int, val gainRaw: Int, val qRaw: Int) {
    val gainDb get() = gainRaw - 12
    /** The Q the service is given (raw + 6) / 10. */
    val q get() = (qRaw + 6) / 10.0
    /** The Q of the bell the chip actually makes, in standard RBJ terms (see [Eq.SERVICE_ALPHA_SCALED]). */
    val stdQ get() = if (Eq.SERVICE_ALPHA_SCALED) q / 10.0.pow(gainDb / 40.0) else q
}

object Eq {
    /**
     * com.syu.ms builds its EQ bells (C32107.J1) with α = sin ω / (2Q/A), not the standard sin ω / (2Q): recorded twice
     * from the decompiled service (docs/HEADUNIT_AUDIO.md §6, docs/C32107_DSP.md §2.2). Its bell with Q and A is the
     * standard bell with Q/A. The app models the service bells that way and sends Q·A so the chip makes the Q the user
     * set. To confirm on the device: the System check's EQ model test, and ADB_NEXT S15 (pull com.syu.ms again).
     */
    const val SERVICE_ALPHA_SCALED = true

    /** The Q to send through the service so the chip makes a standard bell with [q] at [gainDb] (whole dB). */
    fun serviceQ(q: Double, gainDb: Int) = if (SERVICE_ALPHA_SCALED) q * 10.0.pow(gainDb / 40.0) else q

    /** Response of one user band (dB) at f. A low cut is the chip high-pass: two sections, Q 0.5. */
    fun bandDb(b: Band, f: Double): Double = when (b.type) {
        BandType.LOW_CUT -> 2 * Coeffs.rbj('h', b.freq, 0.0, 0.5).dbAt(f)
        BandType.NOTCH -> Coeffs.rbj('p', b.freq, -12.0, max(4.0, b.q)).dbAt(f)
        BandType.BELL -> Coeffs.rbj('p', b.freq, b.gain, b.q).dbAt(f)
        BandType.LOW_SHELF -> Coeffs.rbj('l', b.freq, b.gain, b.q).dbAt(f)
        BandType.HIGH_SHELF -> Coeffs.rbj('s', b.freq, b.gain, b.q).dbAt(f)
    }

    fun curveDb(bands: List<Band>, f: Double) = bands.filter { it.on }.sumOf { bandDb(it, f) }

    /** Exact biquad for direct chip writes (one slot per band; a low cut uses the HPF slots, not EQ). */
    fun exactCoeffs(b: Band): Coeffs? = when (b.type) {
        BandType.BELL -> Coeffs.rbj('p', b.freq, b.gain, b.q)
        BandType.NOTCH -> Coeffs.rbj('p', b.freq, -12.0, max(4.0, b.q))
        BandType.LOW_SHELF -> Coeffs.rbj('l', b.freq, b.gain, b.q)
        BandType.HIGH_SHELF -> Coeffs.rbj('s', b.freq, b.gain, b.q)
        BandType.LOW_CUT -> null
    }

    /** Number of chip bands the user bands need through the service (a shelf needs two bells). */
    fun chipCount(bands: List<Band>, exact: Boolean) = bands.filter { it.on && it.type != BandType.LOW_CUT }
        .fold(0) { n, b -> n + if (!exact && (b.type == BandType.LOW_SHELF || b.type == BandType.HIGH_SHELF)) 2 else 1 }

    fun qRaw(q: Double) = (q * 10 - 6).roundToInt().coerceIn(1, 1000)
    fun gainRaw(db: Double) = (db.roundToInt() + 12).coerceIn(0, 24)

    /** Service mapping (layer A): bells with 1 dB steps; shelves become the best pair of bells; a notch is −12 dB. */
    fun toChipBells(bands: List<Band>): List<ChipBell> = bands.filter { it.on }.flatMap { b ->
        when (b.type) {
            BandType.BELL -> gainRaw(b.gain).let { g -> listOf(ChipBell(b.freq.roundToInt(), g, qRaw(serviceQ(b.q, g - 12)))) }
            BandType.NOTCH -> listOf(ChipBell(b.freq.roundToInt(), 0, qRaw(serviceQ(max(4.0, b.q), -12))))
            BandType.LOW_SHELF, BandType.HIGH_SHELF -> fitShelf(b)
            BandType.LOW_CUT -> emptyList()
        }
    }

    /** The highest low-cut frequency (the strongest cut wins), for the chip high-pass (cmd 29), or null. */
    fun lowCut(bands: List<Band>) = bands.filter { it.on && it.type == BandType.LOW_CUT }.maxOfOrNull { it.freq }

    /** Last 64 shelf fits (a dragged shelf makes a new key for every step). */
    private val shelfCache = object : LinkedHashMap<Band, List<ChipBell>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Band, List<ChipBell>>?) = size > 64
    }

    /** Best pair of chip bells (1 dB steps) for one shelf: small grid search, max error over 25 Hz–16 kHz. */
    fun fitShelf(b: Band): List<ChipBell> = synchronized(shelfCache) { shelfCache.getOrPut(b.copy(on = true)) { searchShelf(b) } }

    private fun searchShelf(b: Band): List<ChipBell> {
        val hi = b.type == BandType.HIGH_SHELF
        val fs = List(37) { 25 * 640.0.pow(it / 36.0) }
        val target = fs.map { bandDb(b, it) }
        val sgn = if (b.gain < 0) -1 else 1
        val gMax = minOf(12, (abs(b.gain) * 2).toInt() + 1)
        val k1 = if (hi) doubleArrayOf(0.6, 0.72, 0.85, 1.0) else doubleArrayOf(1.0, 1.2, 1.4, 1.7)
        val k2 = if (hi) doubleArrayOf(1.2, 1.5, 2.0, 2.6) else doubleArrayOf(0.38, 0.5, 0.67, 0.83)
        val qs = doubleArrayOf(0.7, 1.0, 1.4, 2.0)
        var bestErr = Double.MAX_VALUE; var best = emptyList<ChipBell>()
        for (a in k1) for (c in k2) for (q1 in qs) for (q2 in qs) {
            val f1 = minOf(20_000.0, b.freq * a); val f2 = minOf(20_000.0, b.freq * c)
            val r1 = fs.map { Coeffs.rbj('p', f1, 1.0, q1).dbAt(it) }; val r2 = fs.map { Coeffs.rbj('p', f2, 1.0, q2).dbAt(it) }
            for (g1 in 0..gMax) for (g2 in 0..gMax) {
                var e = 0.0
                for (i in fs.indices) { e = max(e, abs(sgn * (g1 * r1[i] + g2 * r2[i]) - target[i])); if (e >= bestErr) break }
                if (e < bestErr) { bestErr = e
                    best = listOf(ChipBell(f1.roundToInt(), gainRaw(sgn * g1.toDouble()), qRaw(serviceQ(q1, sgn * g1))), ChipBell(f2.roundToInt(), gainRaw(sgn * g2.toDouble()), qRaw(serviceQ(q2, sgn * g2)))) }
            }
        }
        return best
    }

    /** Response of what the chip makes through the service, for the error readout. */
    fun chipCurveDb(bells: List<ChipBell>, lowCut: Double?, f: Double): Double {
        var s = bells.filter { it.gainRaw != 12 }.sumOf { Coeffs.rbj('p', it.freq.toDouble(), it.gainDb.toDouble(), it.stdQ).dbAt(f) }
        if (lowCut != null) s += 2 * Coeffs.rbj('h', lowCut, 0.0, 0.5).dbAt(f)
        return s
    }

    /** Largest difference (dB) between the user curve and the chip result, 25 Hz–16 kHz. */
    fun chipError(bands: List<Band>): Double {
        val bells = toChipBells(bands); val lc = lowCut(bands)
        return (0..140).map { 20 * 1000.0.pow(it / 140.0) }.filter { it in 25.0..16_000.0 }
            .maxOfOrNull { abs(chipCurveDb(bells, lc, it) - curveDb(bands, it)) } ?: 0.0
    }
}
