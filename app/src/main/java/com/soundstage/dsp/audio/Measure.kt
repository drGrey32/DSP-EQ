package com.soundstage.dsp.audio

import android.annotation.SuppressLint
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

/** Plays pink noise or a sine through Android media playback. The head unit then switches its source to the app. */
class TestSignal {
    private var track: AudioTrack? = null
    @Volatile private var running = false
    private var thread: Thread? = null

    /**
     * Pink noise (Paul Kellet filter), a sine at [sineHz], or clicks every [clickMs] ms, at [levelDbfs],
     * on the left ('L'), right ('R') or both ('B') channels.
     */
    fun start(levelDbfs: Double = -12.0, sineHz: Double? = null, channel: Char = 'B', clickMs: Int = 0) {
        stop()
        val rate = 48_000
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT) * 2)
            .build()
        track = t; running = true
        val amp = 10.0.pow(levelDbfs / 20).toFloat()
        thread = Thread({
            val buf = FloatArray(2048); var phase = 0.0; var n = 0L; val period = clickMs * rate / 1000L
            var b0 = 0.0; var b1 = 0.0; var b2 = 0.0; var b3 = 0.0; var b4 = 0.0; var b5 = 0.0; var b6 = 0.0
            val rnd = Random(1)
            t.play()
            while (running) {
                var i = 0
                while (i < buf.size) {
                    val v = if (period > 0) { val k = n % period; if (k < 24) (if (k < 12) 1.0 else -1.0) else 0.0 } else if (sineHz != null) { phase += 2 * PI * sineHz / rate; sin(phase) } else {
                        val w = rnd.nextDouble(-1.0, 1.0)
                        b0 = 0.99886 * b0 + w * 0.0555179; b1 = 0.99332 * b1 + w * 0.0750759; b2 = 0.96900 * b2 + w * 0.1538520
                        b3 = 0.86650 * b3 + w * 0.3104856; b4 = 0.55000 * b4 + w * 0.5329522; b5 = -0.7616 * b5 - w * 0.0168980
                        val p = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362; b6 = w * 0.115926; p * 0.11 }
                    val x = (v * amp).toFloat(); n++
                    buf[i] = if (channel == 'R') 0f else x; buf[i + 1] = if (channel == 'L') 0f else x; i += 2
                }
                t.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING)
            }
        }, "test-signal").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false; thread?.join(300); thread = null
        track?.let { runCatching { it.stop() }; it.release() }; track = null
    }
}

/** Averages the microphone spectrum for a while (an RTA measurement with pink noise). */
object Rta {
    const val COLUMNS = 240   // 1/24 octave over 20 Hz–20 kHz

    /** Records [seconds] and returns the power-averaged level per column (dB SPL-relative) and the column frequencies. */
    @SuppressLint("MissingPermission")
    fun measure(seconds: Double, calibration: Calibration?, cancelled: () -> Boolean): Pair<DoubleArray, DoubleArray>? {
        val rate = 48_000; val n = 16_384
        val rec = try {
            AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.UNPROCESSED)
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                .setBufferSizeInBytes(n * 4 * 2).build()
        } catch (e: Exception) { return null }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
        val fft = Fft(n); val cols = LogColumns(n, rate, COLUMNS); val frame = FloatArray(n); val bins = DoubleArray(n / 2 + 1)
        val acc = DoubleArray(COLUMNS); var frames = 0
        val end = System.nanoTime() + (seconds * 1e9).toLong()
        try {
            rec.startRecording()
            while (System.nanoTime() < end && !cancelled()) {
                var got = 0
                while (got < n) { val r = rec.read(frame, got, n - got, AudioRecord.READ_BLOCKING); if (r <= 0) return null; got += r }
                fft.magnitudeDb(frame, bins)
                cols.map(bins).forEachIndexed { i, v -> acc[i] += 10.0.pow(v / 10.0) }
                frames++
            }
        } finally { runCatching { rec.stop() }; rec.release() }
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

/** Records [seconds] of mono PCM from the microphone, or null when it cannot. */
@SuppressLint("MissingPermission")
fun recordPcm(seconds: Double): FloatArray? {
    val rate = 48_000; val n = (seconds * rate).toInt()
    val rec = try {
        AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.UNPROCESSED)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
            .setBufferSizeInBytes(rate * 4).build()
    } catch (e: Exception) { return null }
    if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
    return try {
        val out = FloatArray(n); var got = 0; rec.startRecording()
        while (got < n) { val r = rec.read(out, got, minOf(4096, n - got), AudioRecord.READ_BLOCKING); if (r <= 0) return null; got += r }
        out
    } finally { runCatching { rec.stop() }; rec.release() }
}

/** Times (in samples, modulo [period]) of click onsets in [x]: the mean phase of the strongest peak in each period. */
fun clickPhase(x: FloatArray, period: Int): Double? {
    val phases = ArrayList<Int>()
    var start = 0
    while (start + period <= x.size) {
        var best = -1; var bv = 0f
        for (i in start until start + period) { val a = abs(x[i]); if (a > bv) { bv = a; best = i } }
        if (best >= 0 && bv > 0.01f) phases += (best - start)
        start += period
    }
    if (phases.size < 2) return null
    // circular mean, so a peak near the period edge does not split
    val ang = phases.map { 2 * PI * it / period }
    val m = kotlin.math.atan2(ang.sumOf { kotlin.math.sin(it) }, ang.sumOf { kotlin.math.cos(it) })
    return ((m / (2 * PI) * period) + period) % period
}
