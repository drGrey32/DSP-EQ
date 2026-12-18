package com.soundstage.dsp.dsp

/**
 * The Mute button fade (DESIGN.md 10.35, docs/MUTE_FADE.md §2): the 5 master volume registers move in equal register steps
 * (the register is about linear in dB, so the fade is even to the ear) from their value to [SILENT] and back.
 */
object MuteFade {
    /** The quietest register value; cmd 92 then holds silence. Not yet checked on the head unit (MUTE_FADE.md §4). */
    const val SILENT = 0xFF
    /** One step each 20 ms: 15 steps for the default 0.3 s. */
    const val STEP_MS = 20L
    /** The head unit drops a key command within 500 ms of the key press (MUTE_FADE.md §1): pause and play wait for this. */
    const val KEY_GATE_MS = 520L

    /** The number of steps for a fade of [tenths] × 0.1 s (0 = no steps: an instant cut). */
    fun stepCount(tenths: Int): Int = (tenths.coerceIn(0, 10) * 100L / STEP_MS).toInt()

    /** [n] register sets from [from] to [to], the last one equal to [to]; empty for n ≤ 0. */
    fun steps(from: IntArray, to: IntArray, n: Int): List<IntArray> =
        if (n <= 0) emptyList() else (1..n).map { k -> IntArray(from.size) { i -> from[i] + ((to[i] - from[i]) * k + (if (to[i] >= from[i]) n / 2 else -n / 2)) / n } }

    /** The fade time in words for the stepper: "0.3 s". */
    fun label(tenths: Int): String = "${tenths / 10}.${tenths % 10}\u00A0s"
}
