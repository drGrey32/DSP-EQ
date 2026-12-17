package com.soundstage.dsp.chip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** DESIGN.md 10.31: the chip register reader compares steady registers only and writes every read to the file. */
class RegisterDumpTest {
    private fun pass(vararg set: Pair<Int, Int>) = IntArray(RegisterDump.COUNT).also { a -> set.forEach { (r, v) -> a[r] = v } }

    @Test fun `10_31 changes list only steady readable registers`() {
        val a = RegisterDump.of(1, 0, pass(0x0709 to 0x00, 0x0900 to 1), pass(0x0709 to 0x00, 0x0900 to 2))
        val b = RegisterDump.of(2, 0, pass(0x0709 to 0x80, 0x0900 to 3, 0x0100 to -1), pass(0x0709 to 0x80, 0x0900 to 4, 0x0100 to -1))
        val c = RegisterDump.changes(a, b)
        assertEquals(listOf(RegisterDump.Change(0x0709, 0x00, 0x80)), c)
    }

    @Test fun `10_31 file has the changes and every register of every read`() {
        val a = RegisterDump.of(1, 0, pass(), pass())
        val b = RegisterDump.of(2, 0, pass(0x0203 to 0x08), pass(0x0203 to 0x08, 0x0A00 to 0xA0))
        val t = RegisterDump.fileText(listOf(a, b))
        assertTrue(t.contains("## Changes from read 1 to read 2: 1\n0x0203 0x00 0x08"))
        assertTrue(t.contains("## Read 2"))
        assertTrue("unsteady mark", t.lines().last { it.startsWith("0x0A00") }.contains("00*"))
        assertEquals(2 * RegisterDump.COUNT / 16, t.lines().count { Regex("^0x[0-9A-F]{4} ").containsMatchIn(it) && it.length > 40 })
    }
}
