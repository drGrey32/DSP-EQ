package com.soundstage.dsp.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The rattle check (DESIGN.md 10.45). The same bass sweep plays 2 times. A loose panel that a bass note shakes makes short
 * impacts: energy far above the note and its first harmonics. A frequency at which that energy stands out in both sweeps is a
 * rattle; a noise from outside is there only once.
 */
object Rattle {
    const val RATE = 48_000
    const val LO = 30.0
    const val HI = 250.0
    /** One sweep, the quiet lead before it (the background noise) and the quiet second between the sweeps, in samples. */
    const val SWEEP = 12 * RATE
    const val LEAD = RATE
    const val GAP = RATE
    /** 6 dB under full scale: an EQ boost in the bass has room, so the head unit does not clip and buzz by itself. */
    const val LEVEL_DBFS = -6.0
    const val MAX_FOUND = 5
    /** What plays: the lead, sweep 1, the gap, sweep 2. The recording is [TAIL] longer, for the delay of the output. */
    const val PLAY = LEAD + SWEEP + GAP + SWEEP
    const val TAIL = 3 * RATE / 2
    const val LENGTH = PLAY + TAIL
    // the limits (guessed until a test in the car): over the noise, over the quiet part of the sweep, and against the bass
    const val OVER_NOISE_DB = 10.0
    const val OVER_BASE_DB = 8.0
    const val UNDER_BASS_DB = 55.0
    /** With the noise closer to the bass than this, a rattle cannot be heard: "too noisy". */
    const val NOISE_LIMIT_DB = 40.0

    private const val N = 4096
    private const val HOP = 1024
    private const val COLS_PER_OCT = 24
    private val L = SWEEP / RATE.toDouble() / ln(HI / LO)

    /** The played frequency [t] seconds after the start of a sweep. */
    fun freqAt(t: Double) = LO * kotlin.math.exp(t / L)
    private fun sample(i: Int): Double {
        val t = i / RATE.toDouble(); val edge = minOf(i, SWEEP - 1 - i) / (0.05 * RATE)
        return sin(2 * PI * LO * L * (kotlin.math.exp(t / L) - 1)) * (if (edge < 1) 0.5 - 0.5 * kotlin.math.cos(PI * edge) else 1.0)
    }
    /** Fills the stereo buffer [out] with the samples from frame [from] of the run, both sides the same. */
    fun fill(out: FloatArray, from: Long) {
        val amp = 10.0.pow(LEVEL_DBFS / 20)
        for (k in 0 until out.size / 2) {
            val i = from + k
            val at = when { i < LEAD -> -1L; i < LEAD + SWEEP -> i - LEAD; i < LEAD + SWEEP + GAP -> -1L; i < PLAY -> i - LEAD - SWEEP - GAP; else -> -1L }
            val v = if (at < 0) 0f else (sample(at.toInt()) * amp).toFloat()
            out[2 * k] = v; out[2 * k + 1] = v
        }
    }

    enum class Fault { OVERLOAD, NOT_HEARD, NOISY }
    /** [found]: the rattle frequencies (Hz), the strongest first; null with a [fault]. */
    data class Result(val found: List<Double>?, val fault: Fault? = null)

    /** Reads the recording [x] of one run ([LENGTH] samples; it starts before the player does). */
    fun read(x: FloatArray): Result {
        if (VolumeMeasure.peak(x) >= VolumeMeasure.OVERLOAD) return Result(null, Fault.OVERLOAD)
        val lag = locate(x) ?: return Result(null, Fault.NOT_HEARD)
        val fft = Fft(N); val bins = DoubleArray(N / 2 + 1); val frame = FloatArray(N)
        fun power(at: Int): DoubleArray { x.copyInto(frame, 0, at, at + N); fft.magnitudeDb(frame, bins); return DoubleArray(bins.size) { 10.0.pow(bins[it] / 10) } }
        fun band(p: DoubleArray, lo: Double, hi: Double): Double { var s = 0.0; for (k in Math.ceil(lo * N / RATE).toInt()..minOf(p.lastIndex, (hi * N / RATE).toInt())) s += p[k]; return s }
        // the background noise: the mean power in the quiet lead and gap, each away from the sweeps
        val quiet = ArrayList<DoubleArray>()
        for ((a, b) in listOf(0 to LEAD + lag - RATE / 10, LEAD + SWEEP + lag + RATE / 2 to LEAD + SWEEP + GAP + lag - RATE / 10)) {
            var at = a; while (at + N <= minOf(b, x.size)) { quiet += power(at); at += N / 2 } }
        val noise = DoubleArray(bins.size) { k -> quiet.sumOf { it[k] } / quiet.size }

        val cols = (COLS_PER_OCT * ln(HI / LO) / ln(2.0)).toInt() + 1
        val bass = ArrayList<Double>()
        /** Per column: the largest buzz of its frames, dB; and the noise in the same band. */
        fun run(start: Int): Pair<DoubleArray, DoubleArray> {
            val buzz = DoubleArray(cols) { -200.0 }; val floor = DoubleArray(cols) { -200.0 }
            var at = start
            while (at + N <= minOf(start + SWEEP, x.size)) {
                val f = freqAt((at - start + N / 2) / RATE.toDouble()); val p = power(at)
                bass += 10 * log10(band(p, f - 24, f + 24) + 1e-20)
                val lo = maxOf(500.0, 10 * f); val nz = band(noise, lo, 8000.0)
                val c = (COLS_PER_OCT * ln(f / LO) / ln(2.0)).toInt().coerceIn(0, cols - 1)
                buzz[c] = maxOf(buzz[c], 10 * log10(band(p, lo, 8000.0) + 1e-20)); floor[c] = maxOf(floor[c], 10 * log10(nz + 1e-20))
                at += HOP
            }
            return buzz to floor
        }
        val (b1, floor) = run(LEAD + lag); val (b2, _) = run(LEAD + SWEEP + GAP + lag)
        val level = bass.sorted()[bass.size / 2]
        if (floor.max() > level - NOISE_LIMIT_DB) return Result(null, Fault.NOISY)
        // in both sweeps, one column (a quarter tone) apart at most
        fun near(b: DoubleArray, c: Int) = (maxOf(0, c - 1)..minOf(cols - 1, c + 1)).maxOf { b[it] }
        val both = DoubleArray(cols) { minOf(maxOf(b1[it], b2[it]), near(b1, it), near(b2, it)) }
        val base = both.sorted()[cols / 4]
        val left = BooleanArray(cols) { both[it] >= maxOf(floor[it] + OVER_NOISE_DB, base + OVER_BASE_DB, level - UNDER_BASS_DB) }
        val found = ArrayList<Double>()
        while (found.size < MAX_FOUND) {
            val top = (0 until cols).filter { left[it] }.maxByOrNull { both[it] } ?: break
            // the centre of the peak, by power; then its two slopes belong to it, down to where the buzz rises again by 3 dB
            val k = (maxOf(0, top - 2)..minOf(cols - 1, top + 2)); val w = k.map { 10.0.pow(both[it] / 10) }
            found += LO * 2.0.pow((k.mapIndexed { i, c -> w[i] * c }.sum() / w.sum() + 0.5) / COLS_PER_OCT)
            left[top] = false
            for (dir in listOf(-1, 1)) { var c = top + dir; var low = both[top]
                while (c in 0 until cols && left[c] && (both[c] <= low + 3 || abs(c - top) <= 3)) { low = minOf(low, both[c]); left[c] = false; c += dir } }
        }
        return Result(found)
    }

    /**
     * The delay of the output (samples): the lag at which the first sweep fits the recording best, both at 2 kHz with the
     * rumble below the sweep taken off. Null when it fits nowhere: the microphone did not hear the sweep.
     */
    fun locate(x: FloatArray): Int? {
        val d = 24
        fun slow(n: Int, at: (Int) -> Double): DoubleArray {
            var y = 0.0; var prev = 0.0; val a = 1 / (1 + 2 * PI * 25 * d / RATE)
            return DoubleArray(n) { i -> var s = 0.0; for (k in 0 until d) s += at(i * d + k); s /= d; y = a * (y + s - prev); prev = s; y } }
        val ref = slow(SWEEP / d) { sample(it) }; val lags = TAIL / d
        val rec = slow(minOf(x.size - LEAD, SWEEP + TAIL) / d) { x[LEAD + it].toDouble() }
        val e = ref.sumOf { it * it }
        var best = 0.0; var bestLag = -1
        for (lag in 0..minOf(lags, rec.size - ref.size)) { var s = 0.0; for (i in ref.indices) s += ref[i] * rec[i + lag]; if (abs(s) > best) { best = abs(s); bestLag = lag } }
        if (bestLag < 0) return null
        var er = 0.0; for (i in ref.indices) er += rec[i + bestLag].pow(2)
        return if (best / sqrt(e * er + 1e-30) < 0.15) null else bestLag * d
    }
}
