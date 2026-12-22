package com.soundstage.dsp.state

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The one place for value text (DATA-03): every screen formats numbers with these functions. A number and its unit are
 * joined by U+00A0 (TYPE-29), a minus is U+2212, percent has no space (DATA-01). The *Parts functions return the value and
 * the unit apart, for a value shown at its style with a smaller unit (DATA-02).
 */

private const val NB = ' '
private const val MINUS = '−'

/** A sign and [d] decimals: "+1.5", "−0.2", "0.0" (U+2212, never "-0.0"). */
fun signed(v: Double, d: Int = 1): String {
    val t = String.format(Locale.ROOT, "%.${d}f", abs(v))
    val zero = t.all { it == '0' || it == '.' }
    return (if (zero) "" else if (v > 0) "+" else MINUS.toString()) + t
}

/** A plain number with [d] decimals and a U+2212 minus. */
fun num(v: Double, d: Int = 0): String {
    val t = String.format(Locale.ROOT, "%.${d}f", abs(v))
    return if (v < 0 && !t.all { it == '0' || it == '.' }) MINUS + t else t
}

/** Percent with no space (DATA-01): "78%". */
fun pct(v: Int): String = "$v%"
fun pct(v: Double, d: Int = 0): String = num(v, d) + "%"
/** A signed percent difference: "−8%", "+3%". */
fun pctDiff(v: Int): String = signed(v.toDouble(), 0) + "%"

/**
 * Frequency (DATA-05): whole Hz below 10 kHz ("1059 Hz"), kHz with 2 decimals at and above 10 kHz ("12.50 kHz").
 * [short]: kHz without trailing zeros ("20 kHz"), for range ends and axis labels.
 */
fun hzParts(f: Double, short: Boolean = false): Pair<String, String> {
    val r = f.roundToInt()
    if (r < 10_000) return r.toString() to "Hz"
    val k = String.format(Locale.ROOT, "%.2f", f / 1000)
    return (if (short) k.trimEnd('0').trimEnd('.') else k) to "kHz"
}
fun hz(f: Double, short: Boolean = false): String = hzParts(f, short).let { (v, u) -> "$v$NB$u" }
/** A range: "20 Hz to 20 kHz" (DATA-04). */
fun hzRange(lo: Double, hi: Double): String = "${hz(lo, true)} to ${hz(hi, true)}"

/** Decibels, always one decimal (DATA-04): "−1.0 dB"; [sign] adds "+" to a positive value (gains). */
fun dbParts(v: Double, sign: Boolean = true): Pair<String, String> = (if (sign) signed(v, 1) else num(v, 1)) to "dB"
fun db(v: Double, sign: Boolean = true): String = dbParts(v, sign).let { (a, u) -> "$a$NB$u" }

/** Whole decibels (DATA-03): "+6 dB", "−3 dB", and "0 dB" with no sign on zero. */
fun fmtDb(v: Int): String = signed(v.toDouble(), 0) + NB + "dB"

/** Milliseconds with [d] decimals: "1.20 ms". */
fun ms(v: Double, d: Int = 2): String = num(v, d) + NB + "ms"

/** A clock time with seconds, for held values (DATA-54): "21:40:07". Show it with tabular figures. */
fun clock(at: Long): String = java.text.SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(java.util.Date(at))
/** A day and time (TELL-28): "12 Dec, 21:40". */
/** "17 Dec": the date of a held value (DATA-13). */
fun dayMonth(at: Long): String = java.text.SimpleDateFormat("d MMM", Locale.ENGLISH).format(java.util.Date(at))
fun dayTime(at: Long): String = java.text.SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH).format(java.util.Date(at))
/** "Measured 12 Dec, 21:40", or "Measured: time not known" for a result from before the time was stored (TELL-28). */
fun measuredText(at: Long): String = if (at > 0) "Measured ${dayTime(at)}" else "Measured: time not known"

/** "Step 3 of 8" (STATE-05). */
fun stepText(p: Progress): String = "Step ${p.step} of ${p.of}"
/** "About 2 minutes left" in whole minutes, never seconds (STATE-05); "Less than 1 minute left" at the end. */
fun leftText(p: Progress, now: Long = System.currentTimeMillis()): String {
    val m = p.minutesLeft(now)
    return when { m < 1 -> "Less than 1 minute left"; m == 1 -> "About 1 minute left"; else -> "About $m minutes left" }
}

/** The warnings of DESIGN.md 10.10 by ID, in a few words, for the shared register file (STATE-50). */
private val WARNING_NAMES = mapOf(
    "W01" to "Unsaved changes", "W02" to "Volume check", "W03" to "System check", "W04" to "Apply offset",
    "W10" to "Link lost", "W11" to "Not saved", "W13" to "Bands not confirmed", "W14" to "Head unit rounds",
    "W15" to "Exact filters off", "W16" to "Front and rear split", "W17" to "Rear high-pass", "W18" to "High-pass over Low cut",
    "W19" to "Loudness twice", "W20" to "Speed volume twice", "W21" to "Bands left out", "W22" to "Microphone not allowed",
    "W23" to "Head-unit microphone", "W24" to "Level", "W25" to "Capture consent", "W26" to "Media stream", "W27" to "Offset not confirmed",
    "W28" to "Surround off", "W29" to "Start view", "W30" to "System check results")

/**
 * The warning counts (STATE-50) for the shared register file (DESIGN.md 10.43): how often each warning was shown, accepted (the
 * owner changed the setting) and overridden (the owner went on). They are not on the screen: nothing there can be done with them.
 */
fun warningsText(w: Map<String, WarnCount>): String {
    val shown = w.filterValues { it.shown > 0 }.toSortedMap()
    return if (shown.isEmpty()) "" else "\n# Warnings: shown, accepted, overridden\n" + shown.entries.joinToString("") { (id, n) -> "$id ${WARNING_NAMES[id] ?: ""}: ${n.shown}, ${n.accepted}, ${n.overridden}\n" }
}
