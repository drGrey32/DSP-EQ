package com.soundstage.dsp.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One sweep of a run: the channel ('L', 'R', 'B' both) and its level against the main level (dB, 0 or less). */
data class Slot(val channel: Char, val stepDb: Double = 0.0)

/**
 * The measurement with logarithmic sine sweeps (DESIGN.md 10.42; A. Farina, AES 108 and 122). A sweep of 2.7 s from 20 Hz to
 * 20 kHz plays in each slot; the division by the sweep gives the impulse response from the head unit to the microphone. The
 * distortion lands before the response and the noise after it, so each sweep also gives its own noise floor and distortion.
 * Pure maths on 48 kHz mono samples: no Android, so it is tested with simulated cars and microphones.
 */
object Sweep {
    const val RATE = 48_000
    /** The sweep, the silence after it (the sound dies away; the noise is read there), and the two together. */
    const val N = 131_072
    const val GAP = 36_000
    const val SLOT = N + GAP
    const val F1 = 20.0
    const val F2 = 20_000.0
    /** The main level: the peak of the sine, dBFS. Its RMS is about 8 dB over the pink noise of the Level step. */
    const val LEVEL_DBFS = -15.0
    /** Before the first sweep: quiet noise (the head unit un-mutes the app about 0.9 s after a sound starts), then silence. */
    const val WAKE = 72_000
    const val LEAD = WAKE + 12_000
    private const val FFT_N = 262_144
    /** The response window: 50 ms before the arrival (the lowest bass spreads both ways), 341 ms in all. The noise window starts where the response has died away. */
    private const val WIN = 16_384
    private const val PRE = 2400
    private const val NOISE_AT = 16_800
    private val LN = ln(F2 / F1)

    /** The sweep at full scale, with short fades at its ends. */
    val signal: FloatArray by lazy { FloatArray(N) { i ->
        val fade = minOf(1.0, i / 960.0, (N - 1 - i) / 240.0)
        (sin(2 * PI * F1 * N / RATE / LN * (exp(i.toDouble() / N * LN) - 1)) * (0.5 - 0.5 * cos(PI * fade))).toFloat() } }

    /** Fills [out] (left, right interleaved) with a run from sample [from]: the wake noise, then the slots at [levelDb]. */
    fun fill(out: FloatArray, from: Long, slots: List<Slot>, levelDb: Double) {
        for (i in 0 until out.size / 2) { val n = from + i; var l = 0f; var r = 0f
            if (n < WAKE) { l = (((n * 1_103_515_245L + 12_345L) ushr 16 and 0x7FFF) / 16_384f - 1f) * 0.004f; r = l }
            else if (n >= LEAD) { val k = n - LEAD; val s = slots.getOrNull((k / SLOT).toInt()); val at = (k % SLOT).toInt()
                if (s != null && at < N) { val v = signal[at] * 10.0.pow((levelDb + s.stepDb) / 20).toFloat(); if (s.channel != 'R') l = v; if (s.channel != 'L') r = v } }
            out[2 * i] = l; out[2 * i + 1] = r }
    }
    fun length(slots: Int) = LEAD + slots * SLOT

    // ---------- the division by the sweep
    private class Cfft(val n: Int) {
        private val c = DoubleArray(n / 2) { cos(2 * PI * it / n) }; private val s = DoubleArray(n / 2) { -sin(2 * PI * it / n) }
        private val rev = IntArray(n).also { r -> val b = Integer.numberOfTrailingZeros(n); for (i in 0 until n) r[i] = Integer.reverse(i) ushr (32 - b) }
        /** In place; [inverse] divides by n. */
        fun run(re: DoubleArray, im: DoubleArray, inverse: Boolean = false) {
            for (i in 0 until n) { val j = rev[i]; if (j > i) { val a = re[i]; re[i] = re[j]; re[j] = a; val b = im[i]; im[i] = im[j]; im[j] = b } }
            var size = 2
            while (size <= n) {
                val half = size / 2; val step = n / size; var i = 0
                while (i < n) { var k = 0
                    for (j in i until i + half) { val w = if (inverse) -s[k] else s[k]; val h = j + half
                        val tr = re[h] * c[k] - im[h] * w; val ti = re[h] * w + im[h] * c[k]
                        re[h] = re[j] - tr; im[h] = im[j] - ti; re[j] += tr; im[j] += ti; k += step }
                    i += size }
                size *= 2
            }
            if (inverse) for (i in 0 until n) { re[i] /= n; im[i] /= n }
        }
    }
    private val big by lazy { Cfft(FFT_N) }
    private val small by lazy { Cfft(WIN) }
    /** conj(X)/|X|² inside 20 Hz–20 kHz, with short slopes to 0 outside. */
    private val inverse by lazy {
        val re = DoubleArray(FFT_N); val im = DoubleArray(FFT_N); for (i in 0 until N) re[i] = signal[i].toDouble()
        big.run(re, im)
        for (k in 0 until FFT_N) { val f = minOf(k, FFT_N - k) * RATE.toDouble() / FFT_N; val p = re[k] * re[k] + im[k] * im[k]
            val t = when { f < 16.0 || f > 21_500.0 -> 0.0; f < F1 -> (f - 16) / 4; f > F2 -> (21_500 - f) / 1500; else -> 1.0 }
            if (t == 0.0 || p < 1e-9) { re[k] = 0.0; im[k] = 0.0 } else { re[k] *= t / p; im[k] *= -t / p } }
        re to im
    }
    /** The impulse response of [x] from [from] (index 0 = a sweep that starts at [from]; negative times are at the end). */
    private fun impulse(x: FloatArray, from: Int, len: Int = FFT_N): DoubleArray {
        val re = DoubleArray(FFT_N); val im = DoubleArray(FFT_N)
        for (i in 0 until minOf(len, FFT_N)) { val j = from + i; if (j in x.indices) re[i] = x[j].toDouble() }
        big.run(re, im); val (ir, ii) = inverse
        for (k in 0 until FFT_N) { val a = re[k] * ir[k] - im[k] * ii[k]; im[k] = re[k] * ii[k] + im[k] * ir[k]; re[k] = a }
        big.run(re, im, true)
        return re
    }

    /** Where the first main sweep starts in [x], or null when no sweep is found. */
    fun locate(x: FloatArray): Int? {
        val hits = ArrayList<Pair<Int, Double>>(); var from = 0
        while (from == 0 || from + N < x.size) {
            val h = impulse(x, from); var k = 0; var m = 0.0; var e = 0.0
            for (i in 0 until FFT_N - N) { val a = abs(h[i]); e += a * a; if (a > m) { m = a; k = i } }
            // a sweep gives one sharp arrival; noise and music do not
            if (m > 0 && m * m > 250 * e / (FFT_N - N)) hits += from + k to m
            from += N
        }
        val best = hits.maxOfOrNull { it.second } ?: return null
        // the louder sweeps are the main ones: the first of them, or an earlier one a whole number of slots before
        return hits.filter { it.second > 0.45 * best }.minOf { it.first }
    }

    /** One slot: its response (complex, at a common time origin), its noise, its distortion (% at 300 Hz–3 kHz), its arrival (samples). */
    class Shot(val re: DoubleArray, val im: DoubleArray, val noise: DoubleArray, val thd: Double, val arrival: Double, val peak: Float, val clearDb: Double)

    /**
     * Reads the slot that starts at [start]. [origin]: the arrival to put at the window's start (null: this slot's own).
     * The levels are in dB against the played level, so runs at other levels compare directly.
     */
    fun read(x: FloatArray, start: Int, levelDb: Double, origin: Double? = null): Shot {
        val back = 2400                                                     // 50 ms before, so an early arrival is seen
        val h = impulse(x, start - back, SLOT + back); val g = 10.0.pow(-levelDb / 20)
        fun at(i: Int) = h[((i % FFT_N) + FFT_N) % FFT_N] * g
        // the arrival: the first point at a quarter of the largest, so a later reflection does not move it
        var m = 0.0; var mk = back; for (i in 0 until 2 * back + 4800) { val a = abs(at(i)); if (a > m) { m = a; mk = i } }
        var k = maxOf(1, mk - 480); while (k < mk && abs(at(k)) < 0.25 * m) k++
        val a0 = abs(at(k - 1)); val a1 = abs(at(k)); val on = k - 1 + if (a1 > a0) ((0.25 * m - a0) / (a1 - a0)).coerceIn(0.0, 1.0) else 1.0
        val zero = Math.round(origin?.plus(back) ?: on).toInt() - PRE
        fun spectrum(from: Int, len: Int): Pair<DoubleArray, DoubleArray> {
            val re = DoubleArray(WIN); val im = DoubleArray(WIN); val tail = len / 4
            for (i in 0 until len) { val w = when { i < PRE / 2 -> 0.5 - 0.5 * cos(PI * i / (PRE / 2)); i > len - tail -> 0.5 + 0.5 * cos(PI * (i - len + tail) / tail); else -> 1.0 }; re[i] = at(from + i) * w }
            small.run(re, im); return re.copyOf(WIN / 2 + 1) to im.copyOf(WIN / 2 + 1)
        }
        fun power(p: Pair<DoubleArray, DoubleArray>) = DoubleArray(p.first.size) { p.first[it].pow(2) + p.second[it].pow(2) }
        val s = spectrum(zero, WIN); val sp = power(s); val np = power(spectrum(zero + NOISE_AT, WIN))
        fun band(p: DoubleArray, lo: Double, hi: Double) = (0 until p.size).sumOf { val f = it * RATE.toDouble() / WIN; if (f in lo..hi) p[it] else 0.0 }
        // the harmonics: 2nd and 3rd, each a copy of the sweep that arrives early
        fun harm(n: Int): Double { val from = zero - (N * ln(n.toDouble()) / LN).toInt(); val len = 6600
            val p = band(power(spectrum(from, len)), 300.0 * n, 3000.0 * n); return maxOf(0.0, p - band(np, 300.0 * n, 3000.0 * n) * len / WIN) / n }
        val lin = band(sp, 300.0, 3000.0)
        var pk = 0f; for (i in maxOf(0, start) until minOf(x.size, start + SLOT)) { val a = abs(x[i]); if (a > pk) pk = a }
        val e = band(np, 300.0, 3000.0)
        return Shot(s.first, s.second, np, 100 * sqrt((harm(2) + harm(3)) / maxOf(lin, 1e-30)), on - back, pk, 10 * log10(maxOf(lin, 1e-30) / maxOf(e, 1e-30)))
    }

    // ---------- 1/24-octave columns (the columns of Rta.freqs)
    val freqs: DoubleArray by lazy { Rta.freqs() }
    /** The mean power of the bins of each column (between two bins at the lowest frequencies), dB. */
    fun columns(power: DoubleArray): DoubleArray { val k = 2.0.pow(1 / 48.0)
        return DoubleArray(freqs.size) { c -> val a = freqs[c] / k * WIN / RATE; val b = freqs[c] * k * WIN / RATE
            val lo = Math.ceil(a).toInt(); val hi = b.toInt()
            val p = if (hi >= lo) (lo..minOf(hi, power.lastIndex)).sumOf { power[it] } / (minOf(hi, power.lastIndex) - lo + 1)
                    else { val x = freqs[c] * WIN / RATE; val i = x.toInt(); power[i] * (i + 1 - x) + power[i + 1] * (x - i) }
            10 * log10(p + 1e-20) } }
    fun levels(s: Shot) = columns(DoubleArray(s.re.size) { s.re[it].pow(2) + s.im[it].pow(2) })
    fun noise(s: Shot) = columns(s.noise)

    /**
     * What one run says. Per side: the power-averaged level of the closest pair of repeats with the noise taken off, and the
     * noise. [both]: the two sides together: in the bass the true sum (they add or cancel there), higher up the power sum.
     */
    class Reading(val left: DoubleArray, val right: DoubleArray, val both: DoubleArray, val noise: DoubleArray, val repeat: DoubleArray, val spreadDb: Double,
                  /** Right arrival minus left arrival, ms (null when the repeats do not agree). */ val rightLateMs: Double?,
                  val clockPpm: Double, val thd: Double, val peakDbfs: Double)

    class Lost(message: String) : Exception(message)

    /** Reads a run of L, R, L, R … main sweeps in [x]; [shots] of earlier runs at the same place can be added (a retry). */
    fun position(x: FloatArray, slots: List<Slot>, levelDb: Double, earlier: List<Pair<Shot, Shot>> = emptyList()): Pair<Reading, List<Pair<Shot, Shot>>> {
        val t0 = locate(x) ?: throw Lost("no sweep")
        val main = slots.indices.filter { slots[it].stepDb == 0.0 }
        val li = main.filter { slots[it].channel == 'L' }; val ri = main.filter { slots[it].channel == 'R' }
        val first = read(x, t0 + li[0] * SLOT, levelDb)
        val origin = first.arrival
        // the microphone's clock against the player's: the same sweep, some slots later
        // (on both sides, and the smaller one: a noise in one sweep must not look like lost samples)
        fun drift(i: List<Int>) = (read(x, t0 + i.last() * SLOT, levelDb, origin).arrival - read(x, t0 + i[0] * SLOT, levelDb, origin).arrival) / ((i.last() - i[0]) * SLOT)
        val clock = if (li.size > 1) listOf(drift(li), drift(ri)).minBy { abs(it) } else 0.0
        // more than 1000 ppm is no clock: samples were lost
        if (abs(clock) > 1e-3) throw Lost("samples lost")
        val pairs = li.zip(ri).map { (l, r) ->
            read(x, t0 + l * SLOT, levelDb, origin) to read(x, t0 + r * SLOT, levelDb, origin).let { s -> shift(s, clock * (r - l) * SLOT) } }
        return combine(earlier + pairs, clock) to earlier + pairs
    }
    /** Moves [s] earlier by [d] samples (the clock difference between its slot and the left one). */
    private fun shift(s: Shot, d: Double): Shot { if (abs(d) < 1e-6) return s
        val re = DoubleArray(s.re.size); val im = DoubleArray(s.re.size)
        for (k in re.indices) { val a = 2 * PI * k * d / WIN; val c = cos(a); val q = sin(a); re[k] = s.re[k] * c - s.im[k] * q; im[k] = s.re[k] * q + s.im[k] * c }
        return Shot(re, im, s.noise, s.thd, s.arrival - d, s.peak, s.clearDb) }

    private fun combine(all: List<Pair<Shot, Shot>>, clock: Double): Reading {
        // the closest pair of repeats (K. Prawda and others, 2022): a sweep with a door slam or a voice in it is left out
        fun apart(a: Pair<Shot, Shot>, b: Pair<Shot, Shot>) = maxOf(spread(a.first, b.first), spread(a.second, b.second))
        var best = all[0] to all.last(); var d = if (all.size > 1) apart(best.first, best.second) else 0.0
        for (i in all.indices) for (j in i + 1 until all.size) { val v = apart(all[i], all[j]); if (v < d) { d = v; best = all[i] to all[j] } }
        val use = listOf(best.first, best.second)
        val n = columns(DoubleArray(WIN / 2 + 1) { k -> use.sumOf { it.first.noise[k] + it.second.noise[k] } / 2 })
        fun side(f: (Pair<Shot, Shot>) -> Shot) = clean(MicMath.average(use.map { levels(f(it)) }), columns(DoubleArray(WIN / 2 + 1) { k -> use.sumOf { f(it).noise[k] } / 2 }))
        val l = side { it.first }; val r = side { it.second }
        // the true sum is halved, so two equal sides read the same as their power sum: only a cancellation shows
        val sum = clean(MicMath.average(use.map { (a, b) -> columns(DoubleArray(a.re.size) { ((a.re[it] + b.re[it]).pow(2) + (a.im[it] + b.im[it]).pow(2)) / 2 }) }), n)
        val both = DoubleArray(freqs.size) { val w = ((ln(freqs[it] / 120) / ln(250.0 / 120)).coerceIn(0.0, 1.0)); val p = 10.0.pow(l[it] / 10) + 10.0.pow(r[it] / 10)
            10 * log10((1 - w) * 10.0.pow(sum[it] / 10) + w * p + 1e-20) }
        val rep = MicMath.smooth(freqs, DoubleArray(freqs.size) { i -> val a = levels(use[0].first)[i] - levels(use[1].first)[i]; val b = levels(use[0].second)[i] - levels(use[1].second)[i]; sqrt((a * a + b * b) / 2) / 2 }, 3.0)
        val late = use.map { (it.second.arrival - it.first.arrival) / RATE * 1000 }
        return Reading(l, r, both, n, rep, d, if (abs(late[0] - late[1]) <= 0.1 && abs(late.average()) < 6) late.average() else null, clock * 1e6,
            use.maxOf { maxOf(it.first.thd, it.second.thd) }, 20 * log10(maxOf(use.maxOf { maxOf(it.first.peak, it.second.peak) }.toDouble(), 1e-9)))
    }
    /** The level with the noise power taken off, never lower than the noise less 10 dB. */
    private fun clean(level: DoubleArray, noise: DoubleArray) = DoubleArray(level.size) { val p = 10.0.pow(level[it] / 10); val n = 10.0.pow(noise[it] / 10); 10 * log10(maxOf(p - n, 0.1 * n, 1e-20)) }
    /** Half the largest third-octave difference of two sweeps, 100 Hz–8 kHz, where the sound is 15 dB over the noise. */
    fun spread(a: Shot, b: Shot): Double { val la = MicMath.thirdOctaveLevels(freqs, levels(a)); val lb = MicMath.thirdOctaveLevels(freqs, levels(b)); val n = MicMath.thirdOctaveLevels(freqs, noise(a))
        return MicMath.THIRDS.indices.filter { MicMath.THIRDS[it] <= 8000 && la[it] - n[it] >= 15 }.maxOfOrNull { abs(la[it] - lb[it]) / 2 } ?: 99.0 }

    // ---------- the microphone test (10.42)
    /** The slots of the microphone check: 3 main sweeps, then 10 and 20 dB lower. */
    val CHECK = listOf(Slot('B'), Slot('B'), Slot('B'), Slot('B', -10.0), Slot('B', -20.0))
    /** The slots of one position; the first position also tests the level steps, so each measurement tests its microphone. */
    val PLACE = listOf(Slot('L'), Slot('R'), Slot('L'), Slot('R'))
    val PLACE_FIRST = PLACE + Slot('L', -10.0) + Slot('L', -20.0)

    /** [stepDb]: what the microphone reads for 20 dB down; [stepErr]: the largest error of a third-octave band. */
    class Steps(val stepDb: Double, val stepErr: Double, val error: DoubleArray)
    /** The level steps: the same sweep 10 and 20 dB lower must read 10 and 20 dB lower at each frequency. Null when nothing was over the noise. */
    fun steps(main: Shot, low: List<Pair<Double, Shot>>): Steps? {
        val m = levels(main); val err = DoubleArray(freqs.size); var read20 = Double.NaN; var worst = 0.0; var any = false
        for ((db, s) in low) { val l = levels(s); val n = noise(s)              // both in dB against the played level: equal when linear
            val lt = MicMath.thirdOctaveLevels(freqs, l); val mt = MicMath.thirdOctaveLevels(freqs, m); val nt = MicMath.thirdOctaveLevels(freqs, n)
            val ok = MicMath.THIRDS.indices.filter { lt[it] - nt[it] >= 12 }
            if (ok.isEmpty()) continue
            any = true
            val d = ok.map { lt[it] - mt[it] }; worst = maxOf(worst, d.maxOf { abs(it) })
            read20 = -db - d.sorted()[d.size / 2]
            for (c in freqs.indices) { val b = MicMath.THIRDS.indices.minBy { abs(ln(MicMath.THIRDS[it] / freqs[c])) }; if (b in ok) err[c] = maxOf(err[c], abs(lt[b] - mt[b])) }
        }
        return if (any) Steps(read20, worst, err) else null
    }

    /** The level steps of a [PLACE_FIRST] run, against its first sweep. */
    fun steps(x: FloatArray, slots: List<Slot>, levelDb: Double): Steps? { val t0 = locate(x) ?: return null
        val main = read(x, t0, levelDb); return steps(main, slots.indices.filter { slots[it].stepDb < 0 }.map { slots[it].stepDb to read(x, t0 + it * SLOT, levelDb + slots[it].stepDb, main.arrival) }) }

    class Check(val level: DoubleArray, val noise: DoubleArray, val repeat: DoubleArray, val spreadDb: Double, val steps: Steps?, val thd: Double, val peakDbfs: Double, val limits: IntRange?)
    /** Reads a [CHECK] run. */
    fun check(x: FloatArray, levelDb: Double): Check {
        val t0 = locate(x) ?: throw Lost("no sweep")
        val main = (0..2).map { read(x, t0 + it * SLOT, levelDb) }; val lv = main.map { levels(it) }
        val low = listOf(3, 4).map { CHECK[it].stepDb to read(x, t0 + it * SLOT, levelDb + CHECK[it].stepDb, main[0].arrival) }
        val n = MicMath.average(main.map { noise(it) }); val avg = MicMath.average(lv)
        val rep = MicMath.smooth(freqs, DoubleArray(freqs.size) { i -> (lv.maxOf { it[i] } - lv.minOf { it[i] }) / 2 }, 3.0)
        return Check(clean(avg, n), n, rep, maxOf(spread(main[0], main[1]), spread(main[1], main[2]), spread(main[0], main[2])), steps(main[1], low), main.map { it.thd }.sorted()[1],
            20 * log10(maxOf(main.maxOf { it.peak }.toDouble(), 1e-9)), limits(avg, n))
    }

    /**
     * The range in which the microphone gives sound at all: 10 dB over the noise around 1 kHz, and not past a low cut or a
     * top cut of the microphone's own electronics (a fall of 18 dB in an octave, or 24 dB in half an octave, that never comes back).
     */
    fun limits(level: DoubleArray, noise: DoubleArray): IntRange? {
        val r = MicMath.validRange(freqs, BooleanArray(level.size) { level[it] - noise[it] >= 10 }) ?: return null
        val s = MicMath.smooth(freqs, level, 3.0); val oct = 24; var lo = r.first; var hi = r.last; val k = freqs.indices.minBy { abs(ln(freqs[it] / 1000)) }
        for (i in k downTo r.first + oct) if ((r.first..i - oct).all { s[it] < s[i] - 18 }) { lo = maxOf(lo, i - 4); break }
        for (i in k..r.last - oct / 2) if ((i + oct / 2..r.last).all { s[it] < s[i] - 24 }) { hi = minOf(hi, i + 2); break }
        return if (lo < hi) lo..hi else null
    }

    /** Any mono recording to 48 kHz (a 32-point windowed sinc). */
    fun resample(x: FloatArray, rate: Int): FloatArray {
        if (rate == RATE) return x
        val r = rate.toDouble() / RATE; val cut = minOf(1.0, 1 / r)
        return FloatArray((x.size / r).toInt()) { i -> val t = i * r; val c = t.toInt(); var s = 0.0
            for (j in c - 15..c + 16) if (j in x.indices) { val d = t - j; val a = PI * d * cut; s += x[j] * cut * (if (abs(a) < 1e-9) 1.0 else sin(a) / a) * (0.5 + 0.5 * cos(PI * d / 17)) }
            s.toFloat() }
    }
}

/**
 * One head position, kept over a restart: the levels per side and together, the noise, the repeat difference (dB per
 * column), the steadiness, and the arrival of the right side after the left (ms).
 */
class Place(val both: DoubleArray, val left: DoubleArray, val right: DoubleArray, val noise: DoubleArray, val repeat: DoubleArray, val spreadDb: Double, val rightLateMs: Double?) {
    companion object {
        /** A position is steady up to this difference of its repeats (± dB); above it, it is measured again. */
        const val STEADY = 1.0
        fun weight(p: Place) = 1 / (1 + p.spreadDb.pow(2))
        /** The power average of all positions; a position that was not steady counts less. */
        fun average(p: List<Place>): DoubleArray { val w = p.map { weight(it) }; val t = w.sum(); return DoubleArray(p[0].both.size) { i -> 10 * log10(p.indices.sumOf { w[it] * 10.0.pow(p[it].both[i] / 10) } / t) } }
        fun noise(p: List<Place>) = MicMath.average(p.map { it.noise })
        fun repeat(p: List<Place>) = DoubleArray(p[0].repeat.size) { i -> sqrt(p.sumOf { it.repeat[i].pow(2) } / p.size) }
        /** How sure the average over the positions and sides is (dB): their spread over the root of their number. */
        fun differ(f: DoubleArray, p: List<Place>): DoubleArray { val mid = f.indices.filter { f[it] in 200.0..2000.0 }
            val all = p.flatMap { listOf(it.left, it.right) }.map { c -> val s = MicMath.smooth(f, c, 3.0); val m = mid.sumOf { s[it] } / mid.size; DoubleArray(s.size) { s[it] - m } }
            return DoubleArray(f.size) { i -> val m = all.sumOf { it[i] } / all.size; sqrt(all.sumOf { (it[i] - m).pow(2) } / maxOf(1, all.size - 1) / all.size) } }
        /** Left minus right, 300 Hz–3 kHz, averaged over the positions (dB). */
        fun leftLouder(f: DoubleArray, p: List<Place>): Double { val k = f.indices.filter { f[it] in 300.0..3000.0 }; return p.sumOf { q -> k.sumOf { q.left[it] - q.right[it] } / k.size } / p.size }
    }
}

/**
 * How far each frequency of a measurement can be trusted (DESIGN.md 10.42): an uncertainty in dB for each column, from the
 * calibration, the repeats, the noise and the level steps. The correction gets smaller as it grows and ends at [MAX].
 */
object Trust {
    /** The microphone is trusted up to this uncertainty; from [MAX] on nothing is corrected. */
    const val OK = 3.0
    const val MAX = 4.0
    /** With no calibration (guessed: small omnidirectional capsules are alike around 1 kHz and differ in the bass and the treble). */
    private val UNKNOWN = listOf(20.0 to 10.0, 50.0 to 7.0, 100.0 to 4.5, 190.0 to 2.8, 500.0 to 1.5, 1000.0 to 1.0, 2000.0 to 1.5, 5200.0 to 2.8, 8000.0 to 5.0, 12_000.0 to 7.0, 20_000.0 to 10.0)
    /** With the file of a measurement microphone (guessed). */
    private val FILE = listOf(20.0 to 1.5, 50.0 to 1.0, 200.0 to 0.7, 5000.0 to 0.7, 10_000.0 to 1.2, 20_000.0 to 2.5)
    private fun at(t: List<Pair<Double, Double>>, f: Double): Double { val k = t.indexOfFirst { it.first >= f }
        return when { k < 0 -> t.last().second; k == 0 -> t[0].second; else -> { val x = ln(f / t[k - 1].first) / ln(t[k].first / t[k - 1].first); t[k - 1].second + x * (t[k].second - t[k - 1].second) } } }

    /** The microphone's own uncertainty: from the calibration file (its third column when this app made it), else the guess. */
    fun microphone(freqs: DoubleArray, cal: Calibration?): DoubleArray = cal?.let { c -> c.sigmaAt(freqs) ?: DoubleArray(freqs.size) { at(FILE, freqs[it]) } } ?: DoubleArray(freqs.size) { at(UNKNOWN, freqs[it]) }

    /** The part of the uncertainty that one measurement shows by itself: the repeats, the noise and the level steps; 20 dB outside [limits]. */
    fun measured(freqs: DoubleArray, level: DoubleArray, noise: DoubleArray, repeat: DoubleArray, stepError: DoubleArray?, limits: IntRange?) = DoubleArray(freqs.size) { i ->
        if (limits == null || i !in limits) 20.0 else sqrt(repeat[i].pow(2) + (6 * 10.0.pow(-(level[i] - noise[i]).coerceAtLeast(0.0) / 20)).pow(2) + ((stepError?.get(i) ?: 0.0) / 2).pow(2)) }
    /** The whole uncertainty: [measured] and the microphone's own. */
    fun total(freqs: DoubleArray, measured: DoubleArray, cal: Calibration?): DoubleArray { val m = microphone(freqs, cal); return DoubleArray(freqs.size) { hypot(measured[it], m[it]) } }
    fun of(freqs: DoubleArray, cal: Calibration?, level: DoubleArray, noise: DoubleArray, repeat: DoubleArray, stepError: DoubleArray?, limits: IntRange?) =
        total(freqs, measured(freqs, level, noise, repeat, stepError, limits), cal)
    /** The uncertainty of a file made from a reference with its own file: the reference, and two microphones that are never at one point (guessed). */
    fun fromReference(freqs: DoubleArray, range: IntRange?) = DoubleArray(freqs.size) { if (range == null || it !in range) 20.0 else hypot(at(FILE, freqs[it]), at(PLACE, freqs[it])) }
    private val PLACE = listOf(20.0 to 0.3, 1000.0 to 0.5, 5000.0 to 1.2, 10_000.0 to 2.0, 20_000.0 to 3.0)
    /** The trusted columns around 1 kHz, or null. */
    fun range(freqs: DoubleArray, sigma: DoubleArray): IntRange? = MicMath.validRange(freqs, BooleanArray(sigma.size) { sigma[it] <= OK })
    /** The part of a deviation that is corrected: near all of it at 1 dB, about half at 3 dB, none from [MAX]. */
    fun weight(sigma: Double) = 1 / (1 + (sigma / 3).pow(2)) * ((MAX - sigma) / (MAX - OK)).coerceIn(0.0, 1.0)

    /**
     * Your microphone against a phone with no calibration file: two unknown microphones. Where they agree, both are probably
     * right; half of the difference is corrected, and the uncertainty grows with the difference (guessed: 1.5 dB at least).
     */
    fun fromPhone(freqs: DoubleArray, mine: DoubleArray, mineLimits: IntRange?, phone: DoubleArray, phoneLimits: IntRange?): Triple<DoubleArray, DoubleArray, IntRange?> {
        val raw = MicMath.smooth(freqs, DoubleArray(freqs.size) { mine[it] - phone[it] }, 3.0)
        val mid = freqs.indices.filter { freqs[it] in 500.0..2000.0 }; val off = mid.sumOf { raw[it] } / mid.size
        val ok = { i: Int -> mineLimits != null && phoneLimits != null && i in mineLimits && i in phoneLimits }
        val curve = DoubleArray(freqs.size) { if (ok(it)) ((raw[it] - off) / 2).coerceIn(-MicMath.LIMIT_DB, MicMath.LIMIT_DB) else 0.0 }
        val sigma = DoubleArray(freqs.size) { if (ok(it)) hypot(1.5, 0.8 * abs(raw[it] - off)) else 20.0 }
        return Triple(curve, sigma, range(freqs, sigma))
    }
}
