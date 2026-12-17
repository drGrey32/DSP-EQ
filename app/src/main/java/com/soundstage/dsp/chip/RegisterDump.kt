package com.soundstage.dsp.chip

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One read of the C32107 registers 0x0000–0x0BFF (DESIGN.md 10.31), to map the chip's mixer and surround. Each
 * register is read twice; a register whose two reads differ (a meter, a volume ramp, a write by the head-unit
 * service in between) is marked unsteady and is left out of the comparison. A value of −1 is a failed read.
 */
class RegisterDump(val number: Int, val at: Long, val values: IntArray, val unsteady: BooleanArray) {
    fun value(reg: Int) = values[reg - FIRST]

    companion object {
        const val FIRST = 0x0000
        const val LAST = 0x0BFF
        const val COUNT = LAST - FIRST + 1

        /** Builds a dump from two passes over the same registers. */
        fun of(number: Int, at: Long, pass1: IntArray, pass2: IntArray): RegisterDump {
            val unsteady = BooleanArray(COUNT) { pass1[it] != pass2[it] }
            return RegisterDump(number, at, IntArray(COUNT) { if (pass1[it] < 0) pass2[it] else pass1[it] }, unsteady)
        }

        /** The registers that changed from [a] to [b]: steady and readable in both. */
        fun changes(a: RegisterDump, b: RegisterDump): List<Change> = (0 until COUNT).mapNotNull { i ->
            val x = a.values[i]; val y = b.values[i]
            if (x < 0 || y < 0 || a.unsteady[i] || b.unsteady[i] || x == y) null else Change(FIRST + i, x, y)
        }

        fun hex4(reg: Int) = "0x%04X".format(Locale.ROOT, reg)
        fun hex2(v: Int) = if (v < 0) "--" else "0x%02X".format(Locale.ROOT, v)

        /** The shared text file: every read of this session, then the changes between each read and the one before. */
        fun fileText(dumps: List<RegisterDump>): String = buildString {
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss XXX", Locale.ROOT)
            append("Soundstage DSP: C32107 chip registers ${hex4(FIRST)} to ${hex4(LAST)}\n")
            append("Values in hex. -- = read failed. * = changed between the two reads of one pass (unsteady).\n")
            for (i in 1 until dumps.size) {
                val c = changes(dumps[i - 1], dumps[i])
                append("\n## Changes from read ${dumps[i - 1].number} to read ${dumps[i].number}: ${c.size}\n")
                c.forEach { append("${hex4(it.reg)} ${hex2(it.old)} ${hex2(it.new)}\n") }
            }
            for (d in dumps) {
                append("\n## Read ${d.number}, ${time.format(Date(d.at))}\n")
                for (row in 0 until COUNT step 16) {
                    append(hex4(FIRST + row))
                    for (k in row until row + 16) append(' ').append(hex2(d.values[k]).removePrefix("0x")).append(if (d.unsteady[k]) '*' else ' ')
                    append('\n')
                }
            }
        }
    }

    data class Change(val reg: Int, val old: Int, val new: Int)
}
