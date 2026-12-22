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
class Calibration(private val f: DoubleArray, private val db: DoubleArray, private val sigma: DoubleArray? = null) {
    /** Correction (dB to subtract) at each frequency, linear in log-frequency. */
    fun at(freqs: DoubleArray) = curve(freqs, db)
    /** The uncertainty (dB) that this app wrote in the third column, or null for any other file (DESIGN.md 10.42). */
    fun sigmaAt(freqs: DoubleArray): DoubleArray? = sigma?.let { s -> curve(freqs, s).let { c -> DoubleArray(c.size) { c[it].toDouble() } } }
    private fun curve(freqs: DoubleArray, db: DoubleArray) = FloatArray(freqs.size) { i ->
        val x = freqs[i]
        val k = f.indexOfFirst { it >= x }
        when { k < 0 -> db.last(); k == 0 -> db.first()
            else -> { val t = ln(x / f[k - 1]) / ln(f[k] / f[k - 1]); db[k - 1] + t * (db[k] - db[k - 1]) } }.toFloat()
    }
    companion object {
        /** The comment that says the third column is an uncertainty (in other files it can be a phase). */
        const val SIGMA_HEAD = "# Hz dB uncertainty"
        /** Returns null when the text has fewer than 10 valid "Hz dB" lines. */
        fun parse(text: String): Calibration? {
            val pts = text.lineSequence().mapNotNull { line ->
                val p = line.trim().split(Regex("[\\s,;]+"))
                val hz = p.getOrNull(0)?.toDoubleOrNull(); val d = p.getOrNull(1)?.toDoubleOrNull()
                if (hz != null && d != null && hz in 5.0..30_000.0 && d in -40.0..40.0) Triple(hz, d, p.getOrNull(2)?.toDoubleOrNull()) else null
            }.sortedBy { it.first }.toList()
            val sig = if (text.contains(SIGMA_HEAD) && pts.all { it.third != null }) pts.map { it.third!!.coerceIn(0.0, 20.0) }.toDoubleArray() else null
            return if (pts.size < 10) null else Calibration(pts.map { it.first }.toDoubleArray(), pts.map { it.second }.toDoubleArray(), sig)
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
     * period later, for the delay calibration (the uneven spacing tells left from right). [sweeps]: a sweep run
     * ([Sweep]) in place of these; [fill]: any other run, which writes its stereo samples from a frame number. Returns false when Android refuses the player.
     */
    fun start(levelDbfs: Double = -12.0, sineHz: Double? = null, channel: Char = 'B', clickMs: Int = 0, sweeps: List<Slot>? = null, fill: ((FloatArray, Long) -> Unit)? = null): Boolean = synchronized(lock) {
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
                    if (fill != null) { fill(buf, n); n += buf.size / 2; i = buf.size }
                    else if (sweeps != null) { Sweep.fill(buf, n, sweeps, levelDbfs); n += buf.size / 2; i = buf.size }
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
 * UNPROCESSED when the head unit supports it (no automatic gain or noise suppression), else VOICE_RECOGNITION; the
 * microphone check can choose the other one when its level steps are straighter ([choice], DESIGN.md 10.42).
 */
object Mic {
    @Volatile var device: AudioDeviceInfo? = null
    @Volatile var unprocessed = true
    /** The source that the check found better, for the microphone with this name: true = UNPROCESSED. */
    @Volatile var choice: Pair<String, Boolean>? = null
    fun configure(ctx: Context, useUsb: Boolean) {
        val am = ctx.getSystemService(AudioManager::class.java)
        unprocessed = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        device = if (useUsb) am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET } else null
        choice?.let { (name, raw) -> if (device?.productName?.toString() == name) unprocessed = raw }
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

/** Plays a sweep run and records it (DESIGN.md 10.42): the recorder runs before the first sound and 1 s after the last. */
object SweepRun {
    /** The recording, or null when the microphone failed or [cancelled] stopped it. Throws when Android refuses the player. */
    fun record(signal: TestSignal, slots: List<Slot>, levelDb: Double, cancelled: () -> Boolean): FloatArray? {
        Sweep.signal                                                         // made before the player needs it
        return record(signal, Sweep.length(slots.size) + Sweep.RATE, cancelled) { signal.start(levelDb, sweeps = slots) }
    }
    /** Records [n] samples of a run that [start] begins; [at] gets the samples so far. */
    fun record(signal: TestSignal, n: Int, cancelled: () -> Boolean, at: (Int) -> Unit = {}, start: () -> Boolean): FloatArray? {
        val rate = Sweep.RATE
        val rec = Mic.open(rate, rate * 4) ?: return null
        return try {
            rec.startRecording()
            if (!start()) throw IllegalStateException("player")
            val out = FloatArray(n); var got = 0
            while (got < n) { if (cancelled()) return null; at(got); val r = rec.read(out, got, minOf(4096, n - got), AudioRecord.READ_BLOCKING); if (r <= 0) return null; got += r }
            out
        } catch (e: IllegalStateException) { if (e.message == "player") throw e; null } catch (e: Exception) { null }
        finally { signal.stop(); runCatching { rec.stop() }; rec.release() }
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
 * The sound that a tone adds far above itself (DESIGN.md 10.46): none, the same in each cycle (clipping, or a distorting speaker),
 * irregular (a rattle), or some of both, so the app cannot tell.
 */
enum class Buzz { NONE, REGULAR, UNSURE, RATTLE }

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

    /**
     * null thd: too noisy; [overload]: the microphone reached its full scale, so nothing louder can be measured; [buzz]: what the
     * added sound is like, with [irregular], its irregular part in % of the tone.
     */
    data class Reading(val thd: Double?, val overload: Boolean, val buzz: Buzz = Buzz.NONE, val irregular: Double = 0.0) {
        /**
         * What the distortion [thd] comes from. A rattle only when its irregular sound is strong enough to explain the harmonics:
         * clipping with a weak rattle beside it stays "cannot tell", so the clipping is never hidden.
         */
        val cause get() = if (buzz == Buzz.RATTLE && irregular < 0.5 * (thd ?: 0.0)) Buzz.UNSURE else buzz
    }

    fun reading(pcm: FloatArray, f0: Double, noiseDb: DoubleArray?): Reading =
        if (peak(pcm) >= OVERLOAD) Reading(null, true) else avgDb(pcm).let { db -> val (b, i) = buzz(db, f0, noiseDb); Reading(thd(db, f0, noiseDb), false, b, i) }

    // the limits of [buzz] (guessed until a test in the car, DESIGN.md 10.46)
    const val BUZZ_UNDER_TONE_DB = 55.0
    const val BUZZ_OVER_NOISE_DB = 6.0
    const val BUZZ_RATTLE = 0.25
    const val BUZZ_UNSURE = 0.05

    /**
     * What a steady tone at [f0] adds far above itself (DESIGN.md 10.46). Clipping is the same in each cycle, so all of it is
     * on exact multiples of the tone. A loose panel hits a little differently each time, so a part of its sound is between them.
     * The share of that part tells the two apart; the background noise [noiseDb] is taken off first.
     */
    fun buzz(binsDb: DoubleArray, f0: Double, noiseDb: DoubleArray?): Pair<Buzz, Double> {
        val hzBin = RATE / N.toDouble(); val lo = maxOf(500.0, 1.5 * f0); val hi = maxOf(8000.0, 3 * f0).coerceAtMost(20_000.0)
        var on = 0.0; var onN = 0; var between = 0.0; var betweenN = 0; var nOn = 0.0; var nBetween = 0.0
        for (k in (lo / hzBin).toInt()..(hi / hzBin).toInt()) {
            val f = k * hzBin; val away = abs(f - Math.round(f / f0) * f0) / hzBin
            val p = 10.0.pow(binsDb[k] / 10); val n = noiseDb?.let { 10.0.pow(it[k] / 10) } ?: 0.0
            if (away <= 3.0) { on += p; nOn += n; onN++ } else if (away >= 4.0) { between += p; nBetween += n; betweenN++ }
        }
        if (betweenN == 0 || onN == 0) return Buzz.NONE to 0.0
        val k0 = (f0 / hzBin).toInt(); val tone = (k0 - 2..k0 + 2).maxOf { 10.0.pow(binsDb[it] / 10) }
        // the irregular part, over the whole band; the regular part is what the multiples have more than their neighbours
        val perBin = maxOf(0.0, between - nBetween) / betweenN
        val irregular = perBin * (onN + betweenN); val regular = maxOf(0.0, on - nOn - perBin * onN)
        val least = tone * 10.0.pow(-BUZZ_UNDER_TONE_DB / 10); val noise = nOn + nBetween
        val pct = 100 * sqrt(irregular / tone)
        if (irregular + regular < least) return Buzz.NONE to pct
        val share = irregular / (irregular + regular)
        val heard = irregular >= least && irregular >= noise * 10.0.pow(BUZZ_OVER_NOISE_DB / 10)
        return when { heard && share >= BUZZ_RATTLE -> Buzz.RATTLE; heard && share >= BUZZ_UNSURE -> Buzz.UNSURE; regular >= least -> Buzz.REGULAR; else -> Buzz.NONE } to pct
    }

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

    /** The columns that are corrected and scored: 40 Hz–16 kHz, only where the measurement is trusted ([sigma], DESIGN.md 10.42). */
    fun scored(freqs: DoubleArray, sigma: DoubleArray?): List<Int> { val r = sigma?.let { Trust.range(freqs, it) ?: return emptyList() }
        return freqs.indices.filter { if (r == null) freqs[it] in 60.0..12_000.0 else it in r && freqs[it] in 40.0..16_000.0 } }

    /** The deviation of [measured] from the target (dB, 1/6 octave), the two set equal over 200 Hz–2 kHz. */
    fun deviation(freqs: DoubleArray, measured: DoubleArray, targetKind: String): DoubleArray {
        val sm = smooth(freqs, measured); val mid = freqs.indices.filter { freqs[it] in 200.0..2000.0 }
        val offset = mid.sumOf { sm[it] - target(freqs[it], targetKind) } / mid.size
        return DoubleArray(freqs.size) { sm[it] - offset - target(freqs[it], targetKind) }
    }
    /** The largest deviation (dB) in the scored columns. */
    fun error(freqs: DoubleArray, measured: DoubleArray, targetKind: String, sigma: DoubleArray? = null): Double =
        deviation(freqs, measured, targetKind).let { d -> scored(freqs, sigma).maxOfOrNull { abs(d[it]) } ?: 0.0 }

    /**
     * The bands, and the largest deviation (dB) before and after. All bands are fitted together (Levenberg–Marquardt on
     * frequency, gain and width), one more at a time while the result gets better. [sigma]: the uncertainty of each column
     * ([Trust]); the deviation counts less as it grows. [place]: how much the head positions differ (dB), added to it.
     * [wholeDb]: the chip takes whole dB only, so the gains are rounded and the other values fitted again.
     */
    fun solve(freqs: DoubleArray, measured: DoubleArray, targetKind: String, maxBands: Int = 8, maxBoost: Double = 3.0,
              sigma: DoubleArray? = null, place: DoubleArray? = null, wholeDb: Boolean = false): Triple<List<Band>, Double, Double> {
        val dev = deviation(freqs, measured, targetKind); val range = scored(freqs, sigma)
        if (range.isEmpty()) return Triple(emptyList(), 0.0, 0.0)
        val before = range.maxOf { abs(dev[it]) }
        // a dip narrower than half an octave is an interference: a boost cannot fill it, so it is bridged (largest, then
        // smallest value within a quarter octave on each side)
        fun near(v: DoubleArray, f: (List<Double>) -> Double) = DoubleArray(v.size) { i -> f(v.slice(maxOf(0, i - 6)..minOf(v.lastIndex, i + 6))) }
        val level = near(near(dev) { it.max() }) { it.min() }
        val want = DoubleArray(freqs.size) { val d = level[it]
            if (sigma == null) d else d * Trust.weight(sqrt(sigma[it].pow(2) + (place?.get(it) ?: 0.0).pow(2)).coerceAtMost(maxOf(sigma[it], Trust.OK))) }
        val lo = freqs[range.first()]; val hi = freqs[range.last()]
        // the fit looks at a margin outside the scored range too: there the wish is 0 dB, so no band spills out of it
        val fit = freqs.indices.filter { freqs[it] in lo / 1.6..hi * 1.6 && it % 2 == 0 }
        val aim = DoubleArray(fit.size) { if (freqs[fit[it]] in lo..hi) want[fit[it]] else 0.0 }
        val x = DoubleArray(fit.size) { freqs[fit[it]] }
        fun qMax(f: Double) = if (f <= 300) 6.0 else if (f >= 1000) 2.5 else 6 - 3.5 * ln(f / 300) / ln(1000.0 / 300)
        fun bell(p: DoubleArray, k: Int): DoubleArray { val c = com.soundstage.dsp.dsp.Coeffs.rbj('p', kotlin.math.exp(p[k]), p[k + 1], kotlin.math.exp(p[k + 2])); return DoubleArray(x.size) { c.dbAt(x[it]) } }
        fun clampP(p: DoubleArray) { for (k in p.indices step 3) { p[k] = p[k].coerceIn(ln(lo), ln(hi)); p[k + 1] = p[k + 1].coerceIn(-12.0, maxBoost); p[k + 2] = p[k + 2].coerceIn(ln(0.7), ln(qMax(kotlin.math.exp(p[k])))) } }
        // too much sound is worse than too little: a dip counts 0.7; each dB of gain costs a little, so no two bands fight
        fun residual(sum: DoubleArray) = DoubleArray(x.size) { val r = aim[it] + sum[it]; if (r > 0) r else 0.7 * r }
        fun cost(r: DoubleArray, p: DoubleArray) = r.sumOf { it * it } + (1 until p.size step 3).sumOf { (0.4 * p[it]).pow(2) }
        fun optimise(p0: DoubleArray, gains: Boolean = true): Pair<DoubleArray, Double> {
            var p = p0.copyOf().also { clampP(it) }; var parts = p.indices.step(3).map { bell(p, it) }
            fun sum(b: List<DoubleArray>) = DoubleArray(x.size) { i -> b.sumOf { it[i] } }
            var r = residual(sum(parts)); var c = cost(r, p); var mu = 1.0
            val free = p.indices.filter { gains || it % 3 != 1 }
            repeat(14) {
                val jac = free.map { q -> val k = q / 3 * 3; val t = p.copyOf(); t[q] += 1e-3; val b = bell(t, k)
                    DoubleArray(x.size) { i -> (b[i] - parts[k / 3][i]) / 1e-3 * if (r[i] > 0) 1.0 else 0.7 } }
                val n = free.size; val a = Array(n) { i -> DoubleArray(n + 1) { j -> if (j < n) x.indices.sumOf { jac[i][it] * jac[j][it] } else -x.indices.sumOf { jac[i][it] * r[it] } } }
                for (i in 0 until n) if (free[i] % 3 == 1) { a[i][i] += 0.16; a[i][n] -= 0.16 * p[free[i]] }
                for (i in 0 until n) a[i][i] += mu * (a[i][i] + 1e-3)
                val d = linSolve(a) ?: return p to c
                val t = p.copyOf(); for (i in 0 until n) t[free[i]] += d[i].coerceIn(-1.0, 1.0); clampP(t)
                val tp = t.indices.step(3).map { bell(t, it) }; val tr = residual(sum(tp)); val tc = cost(tr, t)
                if (tc < c) { val small = c - tc < 1e-3 * c; p = t; parts = tp; r = tr; c = tc; mu = (mu / 4).coerceAtLeast(1e-4); if (small) return p to c } else mu = (mu * 5).coerceAtMost(1e5)
            }
            return p to c
        }
        var p = DoubleArray(0); var c = cost(residual(DoubleArray(x.size)), p)
        while (p.size < 3 * maxBands) {
            val sum = DoubleArray(x.size).also { s -> for (k in p.indices step 3) { val b = bell(p, k); for (i in s.indices) s[i] += b[i] } }
            val r = residual(sum); val k = r.indices.filter { x[it] in lo..hi }.maxBy { abs(r[it]) }
            if (abs(r[k]) < 0.6) break
            val (t, tc) = optimise(p + doubleArrayOf(ln(x[k]), (-r[k] * 0.7).coerceIn(-11.0, maxBoost), ln(minOf(2.0, qMax(x[k])))))
            // one more band must take away 4 % of what is left
            if (tc > 0.96 * c) break
            p = t; c = tc
        }
        if (wholeDb && p.isNotEmpty()) { for (k in 1 until p.size step 3) p[k] = Math.round(p[k]).toDouble(); p = optimise(p, gains = false).first }
        val bands = p.indices.step(3).map { k -> Band(BandType.BELL, Math.round(kotlin.math.exp(p[k])).toDouble(), Math.round(p[k + 1] * 10) / 10.0, Math.round(kotlin.math.exp(p[k + 2]) * 10) / 10.0) }
            .filter { abs(it.gain) >= 0.5 }.sortedBy { it.freq }
        return Triple(bands, before, error(freqs, DoubleArray(freqs.size) { measured[it] + Eq.curveDb(bands, freqs[it]) }, targetKind, sigma))
    }
    /** Gauss elimination of a [n × n+1] system, or null when it has no one solution. */
    private fun linSolve(a: Array<DoubleArray>): DoubleArray? { val n = a.size
        for (i in 0 until n) { val m = (i until n).maxBy { abs(a[it][i]) }; if (abs(a[m][i]) < 1e-12) return null; val t = a[i]; a[i] = a[m]; a[m] = t
            for (j in i + 1 until n) { val f = a[j][i] / a[i][i]; for (k in i..n) a[j][k] -= f * a[i][k] } }
        val x = DoubleArray(n); for (i in n - 1 downTo 0) x[i] = (a[i][n] - (i + 1 until n).sumOf { a[i][it] * x[it] }) / a[i][i]; return x }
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
