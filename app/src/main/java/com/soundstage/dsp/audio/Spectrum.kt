package com.soundstage.dsp.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import android.media.projection.MediaProjection
import android.util.Log
import com.soundstage.dsp.chip.ChipAccess
import kotlin.math.log10
import kotlin.math.max

/** One spectrum frame. [db] has one value per column of [freqs]; the chip source gives 16 bands instead. */
class SpectrumFrame(val source: SpectrumKind, val freqs: DoubleArray, val db: FloatArray)

enum class SpectrumKind { OFF, MEDIA, MEDIA_COARSE, MIC, CHIP }

interface SpectrumSource {
    val kind: SpectrumKind
    /** Starts delivering frames on a worker thread. Returns false when the source cannot start. */
    fun start(onFrame: (SpectrumFrame) -> Unit): Boolean
    fun stop()
}

/** Shared FFT loop for PCM sources: 16384 points at 48 kHz (2.9 Hz bins), Hann, 75 % overlap (a frame each 85 ms). */
private abstract class PcmSource(override val kind: SpectrumKind, private val columns: Int) : SpectrumSource {
    protected val rate = 48_000
    private val n = 16_384
    private val hop = n / 4
    @Volatile private var running = false
    private var thread: Thread? = null
    protected var offsets: FloatArray? = null   // per-column correction (microphone calibration)

    protected abstract fun open(): AudioRecord?

    override fun start(onFrame: (SpectrumFrame) -> Unit): Boolean {
        val rec = open() ?: return false
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        running = true
        thread = Thread({
            val fft = Fft(n); val map = LogColumns(n, rate, columns); val ring = FloatArray(n); val buf = FloatArray(hop * 2)
            val bins = DoubleArray(n / 2 + 1); val frame = FloatArray(n)
            var filled = 0; var w = 0   // w: next write index in the circular ring
            try {
                rec.startRecording()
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
                            fft.magnitudeDb(frame, bins)
                            val cols = map.map(bins)
                            offsets?.let { o -> for (k in cols.indices) cols[k] -= o[k] }
                            onFrame(SpectrumFrame(kind, map.freqs, cols))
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
 * Media spectrum: playback capture of CarPlay, Android Auto and player apps (needs the MediaProjection consent and apps
 * that allow capture). The audio is before the chip; the app adds its EQ curve when it draws "after EQ".
 */
class MediaCaptureSource(private val projection: MediaProjection, columns: Int = 1000) : SpectrumSource {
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
    override val kind get() = impl.kind
    override fun start(onFrame: (SpectrumFrame) -> Unit) = impl.start(onFrame)
    override fun stop() = impl.stop()
}

/** Microphone spectrum (USB or built-in), corrected by the calibration file when there is one. */
class MicSource(private val calibration: Calibration?, columns: Int = 1000) : SpectrumSource {
    private val impl = object : PcmSource(SpectrumKind.MIC, columns) {
        @SuppressLint("MissingPermission")
        override fun open(): AudioRecord? = try {
            val src = MediaRecorder.AudioSource.UNPROCESSED
            AudioRecord.Builder().setAudioSource(src).setAudioFormat(format(false)).setBufferSizeInBytes(bufferBytes(false)).build()
                .also { calibration?.let { c -> offsets = c.at(LogColumns(16_384, rate, columns).freqs) } }
        } catch (e: Exception) { Log.w("Spectrum", "mic refused", e); null }
    }
    override val kind get() = impl.kind
    override fun start(onFrame: (SpectrumFrame) -> Unit) = impl.start(onFrame)
    override fun stop() = impl.stop()
}

/** Fallback when capture is not allowed: Android's Visualizer on the output mix (≤ 1024 points, 8-bit). */
class VisualizerSource : SpectrumSource {
    override val kind = SpectrumKind.MEDIA_COARSE
    private var vis: Visualizer? = null
    override fun start(onFrame: (SpectrumFrame) -> Unit): Boolean = try {
        val v = Visualizer(0)
        val size = Visualizer.getCaptureSizeRange()[1]
        v.captureSize = size
        val rate = v.samplingRate / 1000.0   // mHz → Hz
        val bins = size / 2
        val freqs = DoubleArray(bins - 1) { (it + 1) * rate / size }
        v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
            override fun onWaveFormDataCapture(vz: Visualizer?, w: ByteArray?, r: Int) {}
            override fun onFftDataCapture(vz: Visualizer?, fft: ByteArray?, r: Int) {
                fft ?: return
                val db = FloatArray(bins - 1) { k -> val re = fft[2 * (k + 1)].toFloat(); val im = fft[2 * (k + 1) + 1].toFloat()
                    (20 * log10(max(1e-3f, kotlin.math.sqrt(re * re + im * im)) / 128f)).toFloat() }
                onFrame(SpectrumFrame(kind, freqs, db))
            }
        }, Visualizer.getMaxCaptureRate(), false, true)
        v.enabled = true; vis = v; true
    } catch (e: Exception) { Log.w("Spectrum", "visualizer refused", e); false }
    override fun stop() { vis?.let { runCatching { it.enabled = false }; it.release() }; vis = null }
}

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
