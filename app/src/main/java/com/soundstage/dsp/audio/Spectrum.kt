package com.soundstage.dsp.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.util.Log
import com.soundstage.dsp.chip.ChipAccess
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** One spectrum frame. [db] has one value per column of [freqs]; the chip source gives 16 bands instead. */
class SpectrumFrame(val source: SpectrumKind, val freqs: DoubleArray, val db: FloatArray)

enum class SpectrumKind { OFF, MEDIA, MIC, CHIP }

interface SpectrumSource {
    val kind: SpectrumKind
    /** Starts delivering frames on a worker thread. Returns false when the source cannot start. */
    fun start(onFrame: (SpectrumFrame) -> Unit): Boolean
    fun stop()
}

/**
 * Display smoothing for a log-spaced spectrum (one column per pixel): 1/24-octave power average across columns, then a
 * power-domain average over time (fast rise, slower fall). Without it the single-bin values jump by 10–20 dB from frame
 * to frame and read as noise (owner, 2026-12-06: "glitchy").
 */
class SpectrumSmoother(freqs: DoubleArray, octave: Double = 1.0 / 24, private val rise: Double = 0.6, private val fall: Double = 0.2) {
    private val n = freqs.size
    private val lo = IntArray(n); private val hi = IntArray(n)
    private var avg: DoubleArray? = null
    init {
        val k = 2.0.pow(octave / 2)
        for (i in 0 until n) {
            var a = i; while (a > 0 && freqs[a - 1] >= freqs[i] / k) a--
            var b = i; while (b < n - 1 && freqs[b + 1] <= freqs[i] * k) b++
            lo[i] = a; hi[i] = b
        }
    }
    fun apply(db: FloatArray): FloatArray {
        val p = DoubleArray(n) { 10.0.pow(db[it] / 10.0) }
        val prefix = DoubleArray(n + 1); for (i in 0 until n) prefix[i + 1] = prefix[i] + p[i]
        val now = DoubleArray(n) { (prefix[hi[it] + 1] - prefix[lo[it]]) / (hi[it] - lo[it] + 1) }
        val a = avg?.also { a -> for (i in 0 until n) a[i] += (now[i] - a[i]) * (if (now[i] > a[i]) rise else fall) } ?: now.also { avg = it }
        return FloatArray(n) { (10 * log10(max(1e-12, a[it]))).toFloat() }
    }
}

/** Shared FFT loop for PCM sources: 16384 points at 48 kHz (2.9 Hz bins), Hann, 75 % overlap (a frame each 85 ms). */
private abstract class PcmSource(override val kind: SpectrumKind, private val columns: Int) : SpectrumSource {
    protected val rate = 48_000
    private val n = 16_384
    private val hop = n / 4
    @Volatile private var running = false
    private var thread: Thread? = null
    protected var offsets: FloatArray? = null   // per-column correction (microphone calibration)
    /** Digital silence for this many frames in a row (about 1 s): the playing app may block capture (CarPlay). */
    @Volatile var silentFrames = 0

    protected abstract fun open(): AudioRecord?

    override fun start(onFrame: (SpectrumFrame) -> Unit): Boolean {
        val rec = open() ?: return false
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        try { rec.startRecording() } catch (e: Exception) { rec.release(); return false }
        running = true
        thread = Thread({
            val fft = Fft(n); val map = LogColumns(n, rate, columns); val smooth = SpectrumSmoother(map.freqs); val ring = FloatArray(n); val buf = FloatArray(hop * 2)
            val bins = DoubleArray(n / 2 + 1); val frame = FloatArray(n)
            var filled = 0; var w = 0   // w: next write index in the circular ring
            try {
                while (running) {
                    val got = rec.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                    if (got <= 0) { if (got < 0) break else continue }
                    val ch = rec.channelCount
                    var i = 0
                    while (i + ch <= got) {   // mix to mono into the ring
                        var s = 0f; for (c in 0 until ch) s += buf[i + c]
                        ring[w] = s / ch; w = (w + 1) and (n - 1)
                        i += ch; filled++
                        if (filled >= hop) {
                            filled = 0
                            System.arraycopy(ring, w, frame, 0, n - w)    // oldest part first
                            System.arraycopy(ring, 0, frame, n - w, w)
                            var peak = 0f; for (v in frame) if (kotlin.math.abs(v) > peak) peak = kotlin.math.abs(v)
                            silentFrames = if (peak < 1e-6f) silentFrames + 1 else 0
                            fft.magnitudeDb(frame, bins)
                            val cols = map.map(bins)
                            offsets?.let { o -> for (k in cols.indices) cols[k] -= o[k] }
                            onFrame(SpectrumFrame(kind, map.freqs, smooth.apply(cols)))
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("Spectrum", "$kind stopped", e)
            } finally {
                runCatching { rec.stop() }; rec.release()
            }
        }, "spectrum-$kind").apply { isDaemon = true; start() }
        return true
    }

    override fun stop() { running = false; thread?.join(300); thread = null }

    protected fun format(stereo: Boolean): AudioFormat = AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate)
        .setChannelMask(if (stereo) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO).build()

    protected fun bufferBytes(stereo: Boolean) = max(AudioRecord.getMinBufferSize(rate,
        if (stereo) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT), 4 * 2 * hop * 2)
}

/**
 * Media spectrum: playback capture of Android Auto and player apps (needs the MediaProjection consent), 20 Hz–20 kHz at
 * 2.9 Hz resolution. The audio is before the chip; the app adds its EQ curve, so a change of the EQ shows at once and at
 * the right frequencies. Apps that block capture (CarPlay: `com.syu.carlink`, targetSdk 23) give digital silence: while
 * the capture is silent and [chip] hears music, the chip spectrum (after the DSP, 16 bands) is shown and [onBlocked]
 * says so; when captured sound comes back, the capture is shown again.
 */
class MediaCaptureSource(private val projection: MediaProjection, private val chip: ChipAccess?, private val onBlocked: (Boolean) -> Unit,
                         columns: Int = 1000) : SpectrumSource {
    private val impl = object : PcmSource(SpectrumKind.MEDIA, columns) {
        @SuppressLint("MissingPermission")
        override fun open(): AudioRecord? = try {
            val cfg = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
            AudioRecord.Builder().setAudioFormat(format(true)).setBufferSizeInBytes(bufferBytes(true))
                .setAudioPlaybackCaptureConfig(cfg).build()
        } catch (e: Exception) { Log.w("Spectrum", "capture refused", e); null }
    }
    private val chipSrc = chip?.takeIf { it.writable }?.let { ChipSpectrumSource(it) }
    @Volatile private var blocked = false
    override val kind get() = impl.kind
    override fun start(onFrame: (SpectrumFrame) -> Unit): Boolean {
        if (!impl.start { f -> if (impl.silentFrames < SILENT_FRAMES) { if (blocked) { blocked = false; onBlocked(false) }; onFrame(f) } }) return false
        chipSrc?.start { f ->
            if (impl.silentFrames >= SILENT_FRAMES && f.db.any { it > -60f }) { if (!blocked) { blocked = true; onBlocked(true) }; onFrame(f) }
        }
        return true
    }
    override fun stop() { impl.stop(); chipSrc?.stop() }
}

/**
 * Microphone spectrum (the chosen microphone, see [Mic]), corrected by the calibration file when there is one. Digital
 * silence for about 1 s (Android gives the microphone to a call and silences other apps) is not drawn as an empty graph:
 * [onSilent] says so (true), and again (false) when sound comes back.
 */
class MicSource(private val calibration: Calibration?, columns: Int = 1000, private val onSilent: (Boolean) -> Unit = {}) : SpectrumSource {
    private val impl = object : PcmSource(SpectrumKind.MIC, columns) {
        override fun open(): AudioRecord? = Mic.open(rate, bufferBytes(false))
            ?.also { calibration?.let { c -> offsets = c.at(LogColumns(16_384, rate, columns).freqs) } }
    }
    @Volatile private var silent = false
    override val kind get() = impl.kind
    override fun start(onFrame: (SpectrumFrame) -> Unit) = impl.start { f ->
        val q = impl.silentFrames >= SILENT_FRAMES
        if (q != silent) { silent = q; onSilent(q) }
        if (!q) onFrame(f)
    }
    override fun stop() = impl.stop()
}

/** About 1 s of frames (a frame each 85 ms) of digital silence. */
private const val SILENT_FRAMES = 12

/** Chip spectrum: 16 levels after the DSP from register 0xA000 every 80 ms (needs direct chip access). */
class ChipSpectrumSource(private val chip: ChipAccess) : SpectrumSource {
    override val kind = SpectrumKind.CHIP
    @Volatile private var running = false
    private var thread: Thread? = null
    private val freqs = doubleArrayOf(30.0, 50.0, 80.0, 125.0, 200.0, 320.0, 500.0, 800.0, 1000.0, 1250.0, 2000.0, 3000.0, 5000.0, 8000.0, 12000.0, 16000.0)
    override fun start(onFrame: (SpectrumFrame) -> Unit): Boolean {
        if (!chip.writable) return false
        running = true
        thread = Thread({
            while (running) {
                chip.readSpectrum()?.let { v -> onFrame(SpectrumFrame(kind, freqs, FloatArray(16) { (20 * log10(max(1.0, v[it].toDouble()) / 65535.0)).toFloat() })) }
                try { Thread.sleep(80) } catch (e: InterruptedException) { break }
            }
        }, "spectrum-chip").apply { isDaemon = true; start() }
        return true
    }
    override fun stop() { running = false; thread?.interrupt(); thread = null }
}
