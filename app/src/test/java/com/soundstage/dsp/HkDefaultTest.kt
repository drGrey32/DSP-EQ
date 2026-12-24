package com.soundstage.dsp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.soundstage.dsp.ipc.Syu
import com.soundstage.dsp.state.Controller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The default volume of the HK amp (DESIGN.md 10.49): 50 at each start, always. */
@RunWith(RobolectricTestRunner::class)
class HkDefaultTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    /** The amp volumes that the app sent. */
    @Suppress("UNCHECKED_CAST")
    private fun sent(c: Controller): List<Int> {
        val syu = Controller::class.java.getDeclaredField("syu").apply { isAccessible = true }.get(c)
        val q = syu.javaClass.getDeclaredField("waiting").apply { isAccessible = true }.get(syu) as ArrayDeque<Triple<Int, Int, IntArray>>
        return synchronized(q) { q.toList() }.filter { it.first == Syu.CANBUS && it.second == Syu.CMD_CAN_ITEM && it.third[0] == Syu.HK_ITEM_VOL }.map { it.third[1] }
    }
    private fun amp(c: Controller, vol: Int) { c.canForTest(Syu.UP_HK_PRESENT, 1); c.canForTest(Syu.UP_HK_VOL, vol) }

    private fun wait(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 10_000; while (!ok()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(10) } }
    private fun start(ms: Long = 30) = Controller(ctx).also { it.hkRetryMs = ms }
    /** The write plan after a start has ended. */
    private fun settled(c: Controller): Int { wait("all writes of the start") { sent(c).size >= Controller.HK_WRITES.size }; Thread.sleep(150); return sent(c).size }

    @Test fun `10_49 each start writes 50 more than once, also when the screen already shows 50`() {
        val c = start(); assertEquals("nothing before the amp is there", emptyList<Int>(), sent(c))
        amp(c, 50); settled(c); assertTrue(sent(c).all { it == 50 })
    }

    @Test fun `10_49 a value that the amp reports late goes back to 50 and is never kept`() {
        val c = start(); amp(c, 50); val n = settled(c)
        c.canForTest(Syu.UP_HK_VOL, 38); wait("50 again, long after the start") { sent(c).size > n }; assertTrue(sent(c).all { it == 50 })
        c.canForTest(Syu.UP_HK_VOL, 50); Thread.sleep(150); val m = sent(c).size; Thread.sleep(300); assertEquals("then it stops", m, sent(c).size)
        val d = start(); amp(d, 38); settled(d); assertTrue("the next start: 50, not 38", sent(d).all { it == 50 })
    }

    @Test fun `10_49 an amp that refuses 50 gets no endless writes`() {
        val c = start(); amp(c, 38); val max = Controller.HK_WRITES.size + Controller.HK_FIX_TRIES
        wait("all tries") { sent(c).size == max }
        repeat(5) { c.canForTest(Syu.UP_HK_VOL, 38); Thread.sleep(60) }; assertEquals(max, sent(c).size)
    }

    @Test fun `10_49 the stepper counts until the next start`() {
        val c = start(); amp(c, 50); settled(c); c.setHk(Syu.HK_ITEM_VOL, 44)
        c.canForTest(Syu.UP_HK_VOL, 38); wait("44 in this drive") { sent(c).count { it == 44 } >= 2 }; c.canForTest(Syu.UP_HK_VOL, 44); Thread.sleep(150)
        val n = sent(c).size; c.wakeForTest(false); c.wakeForTest(true); wait("50 after the sleep, with 44 on the screen") { sent(c).size >= n + 3 }
        assertTrue(sent(c).drop(n).all { it == 50 })
        val d = start(); amp(d, 44); settled(d); assertTrue("50 after a restart", sent(d).all { it == 50 })
    }

    @Test fun `10_49 a tap during the start is not overwritten`() {
        val c = start(100); amp(c, 50); wait("the first write") { sent(c).isNotEmpty() }; c.setHk(Syu.HK_ITEM_VOL, 46); val n = sent(c).size
        c.canForTest(Syu.UP_HK_VOL, 46); Thread.sleep(700); assertTrue(sent(c).drop(n).all { it == 46 }); assertEquals(46, c.state.value.hk.vol)
    }

    @Test fun `10_49 a volume that 0_4_8 stored has no effect`() {
        val p = ctx.getSharedPreferences("soundstage", Context.MODE_PRIVATE); p.edit().putInt("hkVol", 38).apply()
        val c = start(); amp(c, 38); settled(c); assertTrue(sent(c).all { it == 50 }); assertTrue(!p.contains("hkVol"))
    }

    @Test fun `10_44 no amp, no command`() {
        val c = start(); c.canForTest(Syu.UP_HK_VOL, 38); Thread.sleep(200); assertEquals(emptyList<Int>(), sent(c))
    }

    @Test fun `10_44 a running volume check is not disturbed`() {
        val c = start(); c.setStateForTest(c.state.value.let { it.copy(vcheck = it.vcheck.copy(running = true)) })
        amp(c, 32); Thread.sleep(400); assertEquals(emptyList<Int>(), sent(c))
    }
}
