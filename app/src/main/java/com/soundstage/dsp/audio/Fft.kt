package com.soundstage.dsp.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** In-place radix-2 FFT with a Hann window and a magnitude spectrum in dBFS. Not thread-safe: one per thread. */
class Fft(val n: Int) {
    init { require(n > 0 && n and (n - 1) == 0) { "n must be a power of two" } }
    private val re = DoubleArray(n)
    private val im = DoubleArray(n)
    private val window = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / (n - 1)) }
    private val windowSum = window.sum()
    private val cosT = DoubleArray(n / 2) { cos(2 * PI * it / n) }
    private val sinT = DoubleArray(n / 2) { -sin(2 * PI * it / n) }
    private val rev = IntArray(n).also { r -> val bits = Integer.numberOfTrailingZeros(n); for (i in 0 until n) r[i] = Integer.reverse(i) ushr (32 - bits) }

    /** dBFS per bin 0..n/2 for a mono frame of n samples in −1..1. */
    fun magnitudeDb(frame: FloatArray, out: DoubleArray = DoubleArray(n / 2 + 1)): DoubleArray {
        for (i in 0 until n) { re[rev[i]] = frame[i] * window[i]; im[rev[i]] = 0.0 }
        var size = 2
        while (size <= n) {
            val half = size / 2; val step = n / size
            var i = 0
            while (i < n) {
                var k = 0
                for (j in i until i + half) {
                    val tr = re[j + half] * cosT[k] - im[j + half] * sinT[k]
                    val ti = re[j + half] * sinT[k] + im[j + half] * cosT[k]
                    re[j + half] = re[j] - tr; im[j + half] = im[j] - ti
                    re[j] += tr; im[j] += ti
                    k += step
                }
                i += size
            }
            size *= 2
        }
        val scale = 2.0 / windowSum
        for (k in 0..n / 2) out[k] = 20 * log10(max(1e-9, kotlin.math.sqrt(re[k] * re[k] + im[k] * im[k]) * scale))
        return out
    }
}

/**
 * Maps FFT bins to [points] log-spaced columns, 20 Hz–20 kHz. [sum] = false: the highest bin of the column (for the
 * display: a narrow peak keeps its height at any column width, DATA-14, DATA-25; the 1/24-octave smoothing comes after);
 * true: power sum (the level in each column, so pink noise reads flat, for measurements).
 */
class LogColumns(private val fftSize: Int, private val rate: Int, val points: Int, private val sum: Boolean = false) {
    val freqs = DoubleArray(points) { 20 * 1000.0.pow(it / (points - 1.0)) }
    private val lo = IntArray(points); private val hi = IntArray(points)
    private val widthBins = DoubleArray(points)   // the column's true width, in bins (can be less than 1 at low frequencies)
    init {
        val binHz = rate.toDouble() / fftSize
        for (i in 0 until points) {
            val fLo = if (i == 0) freqs[0] else kotlin.math.sqrt(freqs[i - 1] * freqs[i])
            val fHi = if (i == points - 1) freqs[i] else kotlin.math.sqrt(freqs[i] * freqs[i + 1])
            lo[i] = (fLo / binHz).toInt().coerceIn(1, fftSize / 2)
            hi[i] = (fHi / binHz).toInt().coerceIn(lo[i], fftSize / 2)
            widthBins[i] = (fHi - fLo) / binHz
        }
    }
    fun map(binsDb: DoubleArray, out: FloatArray = FloatArray(points)): FloatArray {
        for (i in 0 until points) {
            if (!sum) { var m = binsDb[lo[i]]; for (k in lo[i] + 1..hi[i]) if (binsDb[k] > m) m = binsDb[k]; out[i] = max(-120.0, m).toFloat(); continue }
            var p = 0.0
            for (k in lo[i]..hi[i]) p += 10.0.pow(binsDb[k] / 10)
            val mean = p / (hi[i] - lo[i] + 1)
            out[i] = (10 * log10(max(1e-12, mean * widthBins[i]))).toFloat()
        }
        return out
    }
}
