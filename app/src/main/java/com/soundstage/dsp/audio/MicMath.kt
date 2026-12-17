package com.soundstage.dsp.audio

import com.soundstage.dsp.state.Mark
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

/**
 * The maths of the microphone check and of the calibration maker (DESIGN.md 10.30): band levels, the repeatability spread,
 * the verdict rules with the thresholds of the 10.30.1 table, the difference curve of two microphones and the "Hz dB" file.
 * Pure functions on 1/24-octave spectra ([Rta.COLUMNS] columns from 20 Hz to 20 kHz, dB): no Android, so they are unit
 * tested.
 */
object MicMath {
    /** Noise floor: the gap to the test sound is OK from 30 dB, a caution from 20 dB, a danger below 20 dB (10.30.1). */
    const val GAP_OK = 30.0
    const val GAP_MIN = 20.0
    /** A peak at or over −1 dBFS is clipping (10.30.1). */
    const val CLIP_DBFS = -1.0
    /** Repeatability: OK to ±1 dB, a caution to ±2 dB, a danger above (10.30.1). */
    const val SPREAD_OK = 1.0
    const val SPREAD_MAX = 2.0
    /** The calibration curve: valid where both microphones are 20 dB over their noise; limited to ±20 dB (10.30.2). */
    const val VALID_DB = 20.0
    const val LIMIT_DB = 20.0
    /** A level change between the two microphones larger than this is a caution (10.30.2). */
    const val LEVEL_CHANGE_DB = 10.0
    /** A full-scale sine reads 0 dB in the spectrum; its RMS is 3.01 dB lower: band levels to dBFS RMS. */
    private const val PEAK_TO_RMS = 3.01

    /** The power sum of the columns from [lo] to [hi] (dB): the band level of a summed 1/24-octave spectrum. */
    fun bandLevel(freqs: DoubleArray, db: DoubleArray, lo: Double = 100.0, hi: Double = 10_000.0): Double =
        10 * log10(freqs.indices.filter { freqs[it] in lo..hi }.sumOf { 10.0.pow(db[it] / 10) } + 1e-15)

    /** The RMS level 100 Hz–10 kHz in dBFS of a spectrum in full-scale amplitude dB. */
    fun dbfs(freqs: DoubleArray, db: DoubleArray) = bandLevel(freqs, db) - PEAK_TO_RMS

    /** The 1/3-octave centres from 100 Hz to 10 kHz (21 bands). */
    val THIRDS = DoubleArray(21) { 100 * 2.0.pow(it / 3.0) }

    /** The level of each 1/3-octave band of [THIRDS] (dB, NaN where no column falls in it). */
    fun thirdOctaveLevels(freqs: DoubleArray, db: DoubleArray): DoubleArray = DoubleArray(THIRDS.size) { b ->
        val c = THIRDS[b]; val lo = c / 2.0.pow(1 / 6.0); val hi = c * 2.0.pow(1 / 6.0)
        val cols = freqs.indices.filter { freqs[it] >= lo && freqs[it] < hi }
        if (cols.isEmpty()) Double.NaN else 10 * log10(cols.sumOf { 10.0.pow(db[it] / 10) })
    }

    /** Repeatability (10.30.1): for each 1/3-octave band, half the range of the [runs]; the largest of them ("±0.4 dB"). */
    fun spread(freqs: DoubleArray, runs: List<DoubleArray>): Double {
        if (runs.size < 2) return 0.0
        val levels = runs.map { thirdOctaveLevels(freqs, it) }
        return THIRDS.indices.maxOf { b -> val v = levels.map { it[b] }.filter { !it.isNaN() }; if (v.size < 2) 0.0 else (v.max() - v.min()) / 2 }
    }

    /** The power average of [runs], column by column (dB). */
    fun average(runs: List<DoubleArray>): DoubleArray = DoubleArray(runs.first().size) { i -> 10 * log10(runs.sumOf { 10.0.pow(it[i] / 10) } / runs.size) }

    /** Smoothing to 1/[fraction] octave: the mean in dB of the columns within half that width on each side. */
    fun smooth(freqs: DoubleArray, db: DoubleArray, fraction: Double = 6.0): DoubleArray {
        val k = 2.0.pow(1 / (2 * fraction))
        return DoubleArray(db.size) { i -> val lo = freqs[i] / k; val hi = freqs[i] * k
            val cols = freqs.indices.filter { freqs[it] in lo..hi }; cols.sumOf { db[it] } / cols.size }
    }

    /** The columns where both microphones are [VALID_DB] over their own noise. */
    fun validMask(mine: DoubleArray, mineNoise: DoubleArray, ref: DoubleArray, refNoise: DoubleArray) =
        BooleanArray(mine.size) { mine[it] - mineNoise[it] >= VALID_DB && ref[it] - refNoise[it] >= VALID_DB }

    /**
     * The valid range: the run of valid columns around 1 kHz (or the longest run when 1 kHz itself is not valid), as the
     * first and last column index; null when no column is valid.
     */
    fun validRange(freqs: DoubleArray, mask: BooleanArray): IntRange? {
        val runs = ArrayList<IntRange>(); var start = -1
        for (i in mask.indices) { if (mask[i] && start < 0) start = i; if (!mask[i] && start >= 0) { runs += start until i; start = -1 } }
        if (start >= 0) runs += start until mask.size
        if (runs.isEmpty()) return null
        val k = freqs.indices.minBy { abs(log10(freqs[it] / 1000.0)) }
        return runs.firstOrNull { k in it } ?: runs.maxBy { it.last - it.first }
    }

    /** The calibration curve and its valid range (10.30.2). */
    data class Difference(val curve: DoubleArray, val range: IntRange?)

    /**
     * The calibration of your microphone from a calibrated reference measured at the same place with the same sound
     * (10.30.2): the reference measurement less its calibration is the true sound, so your microphone's deviation is
     * [mine] − ([ref] − [refCal]). Smoothed to 1/6 octave, set to 0 dB at 500 Hz–2 kHz (a calibration file is relative), limited
     * to ±20 dB, and 0 dB outside the range where both microphones were 20 dB over their noise. [refCal] is in the sign of
     * a calibration file: the dB to subtract from a measurement ([Calibration.at]).
     */
    fun difference(freqs: DoubleArray, mine: DoubleArray, mineNoise: DoubleArray, ref: DoubleArray, refNoise: DoubleArray, refCal: DoubleArray?): Difference {
        val raw = DoubleArray(freqs.size) { mine[it] - (ref[it] - (refCal?.get(it) ?: 0.0)) }
        val sm = smooth(freqs, raw, 6.0)
        val range = validRange(freqs, validMask(mine, mineNoise, ref, refNoise))
            ?: return Difference(DoubleArray(freqs.size), null)
        val mid = range.filter { freqs[it] in 500.0..2000.0 }.ifEmpty { range.toList() }
        val offset = mid.sumOf { sm[it] } / mid.size
        return Difference(DoubleArray(freqs.size) { if (it in range) (sm[it] - offset).coerceIn(-LIMIT_DB, LIMIT_DB) else 0.0 }, range)
    }

    /** "No data below 45 Hz and above 16 kHz", or null when the range covers 20 Hz to 20 kHz. */
    fun rangeNote(freqs: DoubleArray, range: IntRange?): String? {
        if (range == null) return "No data: both microphones need sound 20\u00A0dB over their noise"
        val low = range.first > 0; val high = range.last < freqs.lastIndex
        return when { low && high -> "No data below ${hzWord(freqs[range.first])} and above ${hzWord(freqs[range.last])}"
            low -> "No data below ${hzWord(freqs[range.first])}"; high -> "No data above ${hzWord(freqs[range.last])}"; else -> null }
    }
    private fun hzWord(f: Double) = if (f < 1000) "${Math.round(f)}\u00A0Hz"
        else (if (f < 10_000) String.format(Locale.ROOT, "%.1f", f / 1000).removeSuffix(".0") else "${Math.round(f / 1000)}") + "\u00A0kHz"

    /** The "Hz dB" text that [Calibration.parse] reads: two comment lines, then one line a column. */
    fun fileText(name: String, freqs: DoubleArray, curve: DoubleArray): String = buildString {
        append("# Soundstage DSP calibration: ").append(name).append('\n')
        append("# Hz dB\n")
        freqs.indices.forEach { append(String.format(Locale.ROOT, "%.1f %.2f\n", freqs[it], curve[it])) }
    }

    /** "44.1, 48 kHz" (Android's list of rates); "Any" for an empty list, Android's own word for no limit. */
    fun ratesText(rates: List<Int>): String = if (rates.isEmpty()) "Any" else
        rates.distinct().sorted().joinToString(", ") { r -> (r / 1000.0).let { k -> if (k % 1.0 == 0.0) "${k.toInt()}" else String.format(Locale.ROOT, "%.1f", k) } } + "\u00A0kHz"
    /** "Mono" or "Stereo"; "Any" for an empty list. */
    fun channelsText(counts: List<Int>): String = if (counts.isEmpty()) "Any" else if (counts.max() >= 2) "Stereo" else "Mono"

    /** One row of the check: its label, value, mark and the words that say what to do (10.30.1). */
    data class Row(val label: String, val value: String, val mark: Mark, val note: String? = null)

    const val NOT_CALIBRATED = "Not calibrated: bass and treble are not reliable."
    const val GOOD_FOR_TIMING = "Good for timing and 200\u00A0Hz to 5\u00A0kHz"
    const val READY = "Ready"
    const val FILTERED = "Android may filter this input."
    const val NOISY = "Noisy: measure with the engine off"
    const val TOO_NOISY = "Too noisy to measure"
    const val CLIPS = "Turn the volume down 4 steps"
    const val NOT_STEADY = "Not steady: fix the microphone in place"

    /** The facts rows (10.30.1): Microphone, Sample rates, Channels, Input path. */
    fun factRows(product: String, rates: List<Int>, channels: List<Int>, unprocessed: Boolean) = listOf(
        Row("Microphone", product, Mark.OK), Row("Sample rates", ratesText(rates), Mark.OK), Row("Channels", channelsText(channels), Mark.OK),
        if (unprocessed) Row("Input path", "Unprocessed", Mark.OK) else Row("Input path", "Voice recognition", Mark.CAUTION, FILTERED))

    /** The test rows (10.30.1): Noise floor, Clipping, Repeatability, Calibration. */
    fun testRows(noiseDbfs: Double, gapDb: Double, peakDbfs: Double, spreadDb: Double, calibration: String?) = listOf(
        Row("Noise floor", "${signed0(noiseDbfs)}\u00A0dBFS, ${Math.round(gapDb)}\u00A0dB under the test sound",
            when { gapDb >= GAP_OK -> Mark.OK; gapDb >= GAP_MIN -> Mark.CAUTION; else -> Mark.DANGER },
            when { gapDb >= GAP_OK -> null; gapDb >= GAP_MIN -> NOISY; else -> TOO_NOISY }),
        if (peakDbfs >= CLIP_DBFS) Row("Clipping", "Clips at this level", Mark.CAUTION, CLIPS) else Row("Clipping", "None", Mark.OK),
        Row("Repeatability", "±${String.format(Locale.ROOT, "%.1f", spreadDb)}\u00A0dB", when { spreadDb <= SPREAD_OK -> Mark.OK; spreadDb <= SPREAD_MAX -> Mark.CAUTION; else -> Mark.DANGER },
            if (spreadDb > SPREAD_OK) NOT_STEADY else null),
        if (calibration != null) Row("Calibration", calibration, Mark.OK) else Row("Calibration", "None", Mark.CAUTION, NOT_CALIBRATED))

    /**
     * The verdict (10.30.1): "Ready" when calibrated and every test is OK; "Good for timing and 200 Hz to 5 kHz" when only the
     * calibration is missing; else the first problem, in the order of the rows.
     */
    fun verdict(rows: List<Row>): Pair<Mark, String> {
        val problem = rows.firstOrNull { it.mark != Mark.OK && it.label != "Calibration" }
        if (problem != null) return problem.mark to (problem.note ?: "${problem.label}: ${problem.value}")
        return if (rows.any { it.label == "Calibration" && it.mark != Mark.OK }) Mark.OK to GOOD_FOR_TIMING else Mark.OK to READY
    }

    private fun signed0(v: Double) = Math.round(v).let { if (it < 0) "\u2212${-it}" else "$it" }
}
