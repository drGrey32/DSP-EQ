package com.soundstage.dsp.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.Eq
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Microphone calibration file (UMIK-1 style: "Hz dB" lines; header lines and comments are skipped). */
class Calibration(private val f: DoubleArray, private val db: DoubleArray) {
    /** Correction (dB to subtract) at each frequency, linear in log-frequency. */
    fun at(freqs: DoubleArray) = FloatArray(freqs.size) { i ->
        val x = freqs[i]
        val k = f.indexOfFirst { it >= x }
        when { k < 0 -> db.last(); k == 0 -> db.first()
            else -> { val t = ln(x / f[k - 1]) / ln(f[k] / f[k - 1]); db[k - 1] + t * (db[k] - db[k - 1]) } }.toFloat()
    }
    companion object {
        /** Returns null when the text has fewer than 10 valid "Hz dB" lines. */
        fun parse(text: String): Calibration? {
            val pts = text.lineSequence().mapNotNull { line ->
                val p = line.trim().split(Regex("[\\s,;]+"))
                val hz = p.getOrNull(0)?.toDoubleOrNull(); val d = p.getOrNull(1)?.toDoubleOrNull()
                if (hz != null && d != null && hz in 5.0..30_000.0 && d in -40.0..40.0) hz to d else null
            }.sortedBy { it.first }.toList()
            return if (pts.size < 10) null else Calibration(pts.map { it.first }.toDoubleArray(), pts.map { it.second }.toDoubleArray())
        }
    }
}

/**
 * Plays pink noise, a sine or clicks through Android media playback. The head unit then switches its source to the app.
 * Thread-safe: one player at a time; start and stop may be called from any thread; failures never escape.
 */
class TestSignal {
    private val lock = Any()
    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var generation = 0
    val playing get() = synchronized(lock) { track != null }

    /**
     * Pink noise (Paul Kellet filter), a sine at [sineHz], or clicks every [clickMs] ms, at [levelDbfs], on the left
     * ('L'), right ('R') or both ('B') channels. Channel 'X' plays left clicks at phase 0 and right clicks a third of a
     * period later, for the delay calibration (the uneven spacing tells left from right). Returns false when Android refuses the player.
     */
    fun start(levelDbfs: Double = -12.0, sineHz: Double? = null, channel: Char = 'B', clickMs: Int = 0): Boolean = synchronized(lock) {
        stopLocked()
        val rate = 48_000
        val t = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT) * 2)
                .build().also { it.play() }
        } catch (e: Exception) { return false }
        track = t
        val gen = ++generation
        val amp = 10.0.pow(levelDbfs / 20).toFloat()
        thread = Thread({
            val buf = FloatArray(2048); var phase = 0.0; var n = 0L; val period = clickMs * rate / 1000L
            var b0 = 0.0; var b1 = 0.0; var b2 = 0.0; var b3 = 0.0; var b4 = 0.0; var b5 = 0.0; var b6 = 0.0
            val rnd = Random(1)
            fun click(k: Long) = if (k < 24) (if (k < 12) 1.0 else -1.0) else 0.0
            try {
                while (generation == gen) {
                    var i = 0
                    while (i < buf.size) {
                        var l: Double; var r: Double
                        if (period > 0 && channel == 'X') { l = click(n % period); r = click((n + period - period / 3) % period) }
                        else {
                            val v = if (period > 0) click(n % period) else if (sineHz != null) { phase += 2 * PI * sineHz / rate; sin(phase) } else {
                                val w = rnd.nextDouble(-1.0, 1.0)
                                b0 = 0.99886 * b0 + w * 0.0555179; b1 = 0.99332 * b1 + w * 0.0750759; b2 = 0.96900 * b2 + w * 0.1538520
                                b3 = 0.86650 * b3 + w * 0.3104856; b4 = 0.55000 * b4 + w * 0.5329522; b5 = -0.7616 * b5 - w * 0.0168980
                                val pk = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362; b6 = w * 0.115926; pk * 0.11 }
                            l = if (channel == 'R') 0.0 else v; r = if (channel == 'L') 0.0 else v
                        }
                        buf[i] = (l * amp).toFloat(); buf[i + 1] = (r * amp).toFloat(); i += 2; n++
                    }
                    if (t.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING) < 0) break
                }
            } catch (e: Exception) { /* the player was released by stop() */ }
        }, "test-signal").apply { isDaemon = true; start() }
        true
    }

    fun stop() = synchronized(lock) { stopLocked() }

    private fun stopLocked() {
        generation++
        track?.let { runCatching { it.pause(); it.flush(); it.stop() } }
        thread?.join(300); thread = null
        track?.let { runCatching { it.release() } }; track = null
    }
}

/**
 * The microphone input: the USB measurement microphone when chosen and connected, else the built-in one. The source is
 * UNPROCESSED when the head unit supports it (no automatic gain or noise suppression), else VOICE_RECOGNITION.
 */
object Mic {
    @Volatile var device: AudioDeviceInfo? = null
    @Volatile var unprocessed = true
    fun configure(ctx: Context, useUsb: Boolean) {
        val am = ctx.getSystemService(AudioManager::class.java)
        unprocessed = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        device = if (useUsb) am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET } else null
    }
    @SuppressLint("MissingPermission")
    fun open(rate: Int, bufferBytes: Int): AudioRecord? = try {
        AudioRecord.Builder().setAudioSource(if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
            .setBufferSizeInBytes(bufferBytes).build()
            .let { r -> if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); null } else { device?.let { r.setPreferredDevice(it) }; r } }
    } catch (e: Exception) { null }

    /** Records exactly [n] samples; null on any failure (busy, permission revoked, device gone). */
    fun record(n: Int, rate: Int = 48_000): FloatArray? {
        val rec = open(rate, maxOf(n * 4, rate * 4)) ?: return null
        return try {
            val out = FloatArray(n); var got = 0; rec.startRecording()
            while (got < n) { val r = rec.read(out, got, minOf(4096, n - got), AudioRecord.READ_BLOCKING); if (r <= 0) return null; got += r }
            out
        } catch (e: Exception) { null } finally { runCatching { rec.stop() }; rec.release() }
    }
}

/** Averages the microphone spectrum for a while (an RTA measurement with pink noise). */
object Rta {
    const val COLUMNS = 240   // 1/24 octave over 20 Hz–20 kHz
    /** The column frequencies of [measure] (the same as [LogColumns]). */
    fun freqs() = DoubleArray(COLUMNS) { 20 * 1000.0.pow(it / (COLUMNS - 1.0)) }

    /**
     * Records [seconds] and returns the column frequencies and the power-averaged level per column (dB, relative).
     * The power is SUMMED over each 1/24-octave column, so pink noise reads flat. Returns null on a microphone failure
     * or when [cancelled] stops it before the full time (an interrupted measurement is never returned as complete).
     */
    fun measure(seconds: Double, calibration: Calibration?,
                /** When given, [peak][0] gets the largest sample magnitude in dBFS (the clipping test, DESIGN.md 10.30.1). */
                peak: DoubleArray? = null, cancelled: () -> Boolean): Pair<DoubleArray, DoubleArray>? {
        val rate = 48_000; val n = 16_384
        val rec = Mic.open(rate, n * 4 * 2) ?: return null
        val fft = Fft(n); val cols = LogColumns(n, rate, COLUMNS, sum = true); val frame = FloatArray(n); val bins = DoubleArray(n / 2 + 1)
        val acc = DoubleArray(COLUMNS); var frames = 0
        val end = System.nanoTime() + (seconds * 1e9).toLong()
        try {
            rec.startRecording()
            while (System.nanoTime() < end) {
                if (cancelled()) return null
                var got = 0
                while (got < n) { val r = rec.read(frame, got, n - got, AudioRecord.READ_BLOCKING); if (r <= 0) return null; got += r }
                if (peak != null) { var m = 0f; for (x in frame) { val a = abs(x); if (a > m) m = a }; peak[0] = maxOf(peak[0], 20 * log10(maxOf(m.toDouble(), 1e-9))) }
                fft.magnitudeDb(frame, bins)
                cols.map(bins).forEachIndexed { i, v -> acc[i] += 10.0.pow(v / 10.0) }
                frames++
            }
        } catch (e: Exception) { return null } finally { runCatching { rec.stop() }; rec.release() }
        if (frames == 0) return null
        val cal = calibration?.at(cols.freqs)
        return cols.freqs to DoubleArray(COLUMNS) { 10 * log10(acc[it] / frames) - (cal?.get(it) ?: 0f) }
    }

    /** Overall level (dB, relative) of the band 100 Hz–10 kHz, for the level step. */
    fun level(spectrum: DoubleArray, freqs: DoubleArray) = 10 * log10(freqs.indices.filter { freqs[it] in 100.0..10_000.0 }
        .sumOf { 10.0.pow(spectrum[it] / 10) } + 1e-12)
}

/** Total harmonic distortion of a sine at [f0] in a spectrum (bins in dB), harmonics 2–5. */
fun thdPercent(binsDb: DoubleArray, rate: Int, n: Int, f0: Double): Double {
    fun peak(f: Double): Double { val k = (f * n / rate).toInt(); return (k - 2..k + 2).filter { it in 1 until binsDb.size }.maxOf { binsDb[it] } }
    val fund = 10.0.pow(peak(f0) / 20)
    val harm = sqrt((2..5).sumOf { 10.0.pow(peak(f0 * it) / 10) })
    return 100 * harm / fund
}

/**
 * The volume check (DESIGN.md 10.34): 3 frames of [N] samples averaged in power, the background noise taken off each
 * harmonic, and a reading that says when the noise is too high or the microphone overloads.
 */
object VolumeMeasure {
    const val N = 16_384
    const val FRAMES = 3
    const val RATE = 48_000
    /** A sample at or above this is the microphone's full scale: the microphone overloads (−0.2 dBFS). */
    const val OVERLOAD = 0.977f
    /** The test tones play 1 dB under full scale, near the peaks of mastered music. */
    const val LEVEL_DBFS = -1.0
    const val LOW_HZ = 63.0

    /** Power-averaged spectrum (dBFS per bin) of the whole frames in [pcm]. */
    fun avgDb(pcm: FloatArray): DoubleArray {
        val fft = Fft(N); val frames = maxOf(1, pcm.size / N); val acc = DoubleArray(N / 2 + 1); val bins = DoubleArray(N / 2 + 1)
        for (k in 0 until frames) {
            val frame = if (pcm.size >= (k + 1) * N) pcm.copyOfRange(k * N, (k + 1) * N) else FloatArray(N).also { pcm.copyInto(it, 0, 0, minOf(pcm.size, N)) }
            fft.magnitudeDb(frame, bins); for (i in acc.indices) acc[i] += 10.0.pow(bins[i] / 10)
        }
        return DoubleArray(acc.size) { 10 * log10(acc[it] / frames + 1e-30) }
    }

    fun peak(pcm: FloatArray): Float { var m = 0f; for (x in pcm) { val a = abs(x); if (a > m) m = a }; return m }

    /**
     * Distortion of a tone at [f0] (harmonics 2–5, %), with the background noise [noiseDb] taken off each harmonic in power.
     * Null when the noise at the harmonics is too high to see 1 % distortion.
     */
    fun thd(binsDb: DoubleArray, f0: Double, noiseDb: DoubleArray?): Double? {
        fun peakDb(b: DoubleArray, f: Double): Double { val k = (f * N / RATE).toInt(); return (k - 2..k + 2).filter { it in 1 until b.size }.maxOf { b[it] } }
        val fund = 10.0.pow(peakDb(binsDb, f0) / 10)
        var harm = 0.0; var noise = 0.0
        for (h in 2..5) {
            val f = f0 * h; if (f >= RATE / 2.0) break
            val p = 10.0.pow(peakDb(binsDb, f) / 10); val n = noiseDb?.let { 10.0.pow(peakDb(it, f) / 10) } ?: 0.0
            harm += maxOf(0.0, p - n); noise += n
        }
        if (noise > 1e-4 * fund) return null
        return 100 * sqrt(harm / fund)
    }

    /** null thd: too noisy; [overload]: the microphone reached its full scale, so nothing louder can be measured. */
    data class Reading(val thd: Double?, val overload: Boolean)

    fun reading(pcm: FloatArray, f0: Double, noiseDb: DoubleArray?): Reading =
        if (peak(pcm) >= OVERLOAD) Reading(null, true) else Reading(thd(avgDb(pcm), f0, noiseDb), false)

    /**
     * The second tone: the frequency of the largest boost of [bands] between 100 Hz and 4 kHz, rounded; 1 kHz when no
     * boost is larger than 1 dB. The second value is true when the tone comes from the EQ.
     */
    fun secondTone(bands: List<Band>): Pair<Double, Boolean> {
        var best = 1000.0; var g = 1.0
        for (k in 0..60) { val f = 100 * 40.0.pow(k / 60.0); val d = Eq.curveDb(bands, f); if (d > g) { g = d; best = f } }
        val r = if (best >= 1000) Math.round(best / 100) * 100.0 else Math.round(best / 10) * 10.0
        return r to (g > 1.0)
    }

    /**
     * True when the distortion rose slowly into [thd] from the step before ([prev]): more probably the speakers or the
     * microphone than clipping, which jumps (guessed).
     */
    fun slowRise(prev: Double?, thd: Double) = prev != null && prev >= 1.5 && thd < 2.5 * prev
}

/** Auto-tune solver: target minus the averaged measurement, smoothed 1/6 octave, fitted with up to 8 bells, cuts first. */
object AutoEq {
    fun target(f: Double, kind: String) = when (kind) {
        "flat" -> 0.0
        "warm" -> 6 / (1 + (f / 90).pow(2)) - 2.5 * log10(f / 1000) * (if (f > 1000) 1 else 0)
        else -> 4 / (1 + (f / 90).pow(2)) - 1.5 * log10(f / 1000) * (if (f > 1000) 1 else 0)
    }

    fun smooth(freqs: DoubleArray, db: DoubleArray, fraction: Double = 6.0) = DoubleArray(db.size) { i ->
        val lo = freqs[i] / 2.0.pow(0.5 / fraction); val hi = freqs[i] * 2.0.pow(0.5 / fraction)
        val idx = freqs.indices.filter { freqs[it] in lo..hi }
        idx.sumOf { db[it] } / idx.size
    }

    /** Returns the bands and the error (max |deviation| in dB, 60 Hz–12 kHz) before and after. */
    fun solve(freqs: DoubleArray, measured: DoubleArray, targetKind: String, maxBands: Int = 8, maxBoost: Double = 3.0): Triple<List<Band>, Double, Double> {
        val sm = smooth(freqs, measured)
        // align levels: the measurement's mean over 200 Hz–2 kHz equals the target's
        val mid = freqs.indices.filter { freqs[it] in 200.0..2000.0 }
        val offset = mid.sumOf { sm[it] - target(freqs[it], targetKind) } / mid.size
        val dev = DoubleArray(freqs.size) { sm[it] - offset - target(freqs[it], targetKind) }
        val range = freqs.indices.filter { freqs[it] in 60.0..12_000.0 }
        val before = range.maxOf { abs(dev[it]) }
        val bands = mutableListOf<Band>()
        repeat(maxBands) {
            val residual = DoubleArray(freqs.size) { dev[it] + Eq.curveDb(bands, freqs[it]) }
            val k = range.maxByOrNull { val r = residual[it]; if (r > 0) r else -r * 0.6 } ?: return@repeat  // peaks first
            val r = residual[k]
            if (abs(r) < 1.0) return@repeat
            // width: where the residual falls to half
            var lo = k; while (lo > 0 && residual[lo] * r > 0 && abs(residual[lo]) > abs(r) / 2) lo--
            var hi = k; while (hi < freqs.size - 1 && residual[hi] * r > 0 && abs(residual[hi]) > abs(r) / 2) hi++
            val octaves = (ln(freqs[hi] / freqs[lo]) / ln(2.0)).coerceAtLeast(0.15)
            val q = (sqrt(2.0.pow(octaves)) / (2.0.pow(octaves) - 1)).coerceIn(0.7, 6.0)
            val gain = (-r * 0.85).coerceIn(-12.0, maxBoost)
            bands += Band(BandType.BELL, freqs[k], (gain * 10).toLong() / 10.0, (q * 10).toLong() / 10.0)
        }
        val after = range.maxOf { abs(dev[it] + Eq.curveDb(bands, freqs[it])) }
        return Triple(bands.sortedBy { it.freq }, before, after)
    }
}

/**
 * Phase (in samples, 0 until [period]) of the strongest click in the window [from, from + len) of each period of [x],
 * as a circular mean over all periods. Null when fewer than two periods hold a clear click.
 */
fun clickPhase(x: FloatArray, period: Int, from: Int = 0, len: Int = period): Double? {
    val phases = ArrayList<Int>()
    var start = 0
    while (start + period <= x.size) {
        var best = -1; var bv = 0f
        for (k in 0 until len) { val i = start + (from + k) % period; val a = abs(x[i]); if (a > bv) { bv = a; best = (from + k) % period } }
        if (best >= 0 && bv > 0.01f) phases += best
        start += period
    }
    if (phases.size < 2) return null
    val ang = phases.map { 2 * PI * it / period }
    val m = kotlin.math.atan2(ang.sumOf { kotlin.math.sin(it) }, ang.sumOf { kotlin.math.cos(it) })
    return ((m / (2 * PI) * period) + period) % period
}

/**
 * Left-minus-right arrival offset (ms) from one recording of the 'X' click train: left clicks at phase 0, right clicks a
 * third of a period later. The recording can start at any point of the train: the two click phases are found in the
 * folded recording, and the short gap (left to right) tells which is which. 0 when both sides arrive as played; a left
 * delay of d ms gives +d. Null when the two clicks are not both clear.
 */
fun leftRightOffsetMs(x: FloatArray, period: Int, rate: Int = 48_000): Double? {
    val periods = x.size / period
    if (periods < 2) return null
    val e = DoubleArray(period)
    for (k in 0 until periods * period) e[k % period] += abs(x[k]).toDouble()
    val p1 = e.indices.maxByOrNull { e[it] } ?: return null
    fun dist(a: Int, b: Int) = minOf((a - b + period) % period, (b - a + period) % period)
    val p2 = e.indices.filter { dist(it, p1) > period / 8 }.maxByOrNull { e[it] } ?: return null
    if (e[p2] < 0.2 * e[p1] || e[p1] < 0.01 * periods) return null
    val gap = (p2 - p1 + period) % period
    val rl = if (gap < period / 2) gap else period - gap                // right minus left arrival, in samples
    return (period / 3 - rl).toDouble() / rate * 1000
}

/**
 * Road-noise measurement (DESIGN.md 10.35, 10.37): the cabin noise in the bass (20–200 Hz, where the road-noise boost acts) in 5
 * speed ranges. The driver drives as usual: a one-second part counts for a range when the GPS speed at its start and at its end
 * is in that range and at most [TOL] apart; [FILL_S] parts fill a range, in any order. The fit is the rise per doubling of
 * speed (least squares on log2 of the mean speed of each range, with a free offset); the boost amount puts back half of it.
 */
object RoadMeasure {
    /** The speed ranges, km/h: [from, to). */
    val RANGES = listOf(25 to 40, 40 to 60, 60 to 80, 80 to 100, 100 to 125)
    const val TOL = 3.0
    const val FILL_S = 10
    const val LO_HZ = 20.0
    const val HI_HZ = 200.0
    /** dB per doubling of speed that an amount of 100 % gives (20·log10 2). */
    private val PER_DOUBLING = 20 * log10(2.0)

    /** The index of the range that holds [kmh], or -1. */
    fun range(kmh: Double): Int = RANGES.indexOfFirst { kmh >= it.first && kmh < it.second }

    /** The range of a part that starts at [a] and ends at [b] km/h, or -1 when the speed is not steady or not in one range. */
    fun steadyRange(a: Double?, b: Double?): Int {
        if (a == null || b == null || abs(a - b) > TOL) return -1
        val r = range(a); return if (r >= 0 && r == range(b)) r else -1
    }

    /** The power sum of the bins from [LO_HZ] to [HI_HZ], in dB, from dB bins of an FFT of [n] points at [rate]. */
    fun bassDb(binsDb: DoubleArray, rate: Int = VolumeMeasure.RATE, n: Int = VolumeMeasure.N): Double {
        var acc = 0.0
        for (i in binsDb.indices) { val f = i.toDouble() * rate / n; if (f in LO_HZ..HI_HZ) acc += 10.0.pow(binsDb[i] / 10) }
        return 10 * log10(acc + 1e-30)
    }

    /** The rise over the slowest full range for each range, or null (not full). */
    fun rises(levels: List<Double?>): List<Double?> { val ref = levels.firstOrNull { it != null } ?: return levels.map { null }; return levels.map { it?.minus(ref) } }

    /** The rise per doubling of speed, or null with fewer than 3 full ranges. [speeds]: the mean speed of each range. */
    fun slope(levels: List<Double?>, speeds: List<Double?>): Double? {
        val pts = levels.indices.mapNotNull { i -> val y = levels[i]; val v = speeds.getOrNull(i); if (y != null && v != null && v > 0) ln(v) / ln(2.0) to y else null }
        if (pts.size < 3) return null
        val mx = pts.sumOf { it.first } / pts.size; val my = pts.sumOf { it.second } / pts.size
        val sxx = pts.sumOf { (it.first - mx).pow(2) }; if (sxx == 0.0) return null
        return pts.sumOf { (it.first - mx) * (it.second - my) } / sxx
    }

    /** The boost amount (0–100 %, steps of 10) that puts back half of [slope] (0.5 dB per dB, ACOUSTICS.md section 7). */
    fun amount(slope: Double): Int = (Math.round(0.5 * slope / PER_DOUBLING * 10).toInt() * 10).coerceIn(0, 100)
}
