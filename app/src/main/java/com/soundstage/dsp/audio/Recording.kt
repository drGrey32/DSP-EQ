package com.soundstage.dsp.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri

/** Reads a recording of a phone (M4A, WAV and what else Android decodes) for the calibration maker (DESIGN.md 10.42). */
object Recording {
    /** Longer recordings are cut: the test sound takes 19 s. */
    const val MAX_S = 120

    /** The first channel at 48 kHz (two microphones of a phone are not mixed: they would cancel), or null when it cannot be read. */
    fun read(ctx: Context, uri: Uri): FloatArray? {
        val ex = MediaExtractor(); var codec: MediaCodec? = null
        return try {
            ex.setDataSource(ctx, uri, null)
            val t = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            ex.selectTrack(t); val inFormat = ex.getTrackFormat(t)
            val c = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            c.configure(inFormat, null, null, 0); c.start()
            var rate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE); var channels = inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT); var float = false
            var out = FloatArray(rate * 30); var n = 0; val info = MediaCodec.BufferInfo(); var fed = false; var idle = 0
            while (idle < 200) {
                if (!fed) { val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) { val got = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (got < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { c.queueInputBuffer(i, 0, got, ex.sampleTime, 0); ex.advance() } } }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { val f = c.outputFormat; rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT; continue }
                if (o < 0) { idle++; continue }
                idle = 0
                val b = c.getOutputBuffer(o)!!.order(java.nio.ByteOrder.nativeOrder()); b.position(info.offset); b.limit(info.offset + info.size)
                val frames = info.size / (if (float) 4 else 2) / channels
                if (n + frames > out.size) out = out.copyOf(maxOf(out.size * 2, n + frames))
                for (k in 0 until frames) { out[n++] = if (float) b.getFloat(info.offset + k * channels * 4) else b.getShort(info.offset + k * channels * 2) / 32768f }
                c.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || n > rate * MAX_S) break
            }
            if (n < rate * 5) null else Sweep.resample(out.copyOf(n), rate)
        } catch (e: Exception) { null } finally { runCatching { codec?.stop() }; runCatching { codec?.release() }; ex.release() }
    }
}
