package com.soundstage.dsp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.soundstage.dsp.data.Settings
import com.soundstage.dsp.ipc.Syu
import com.soundstage.dsp.state.Controller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The default volume of the HK amp (DESIGN.md 10.44, 10.47): 50 or the last value of the owner, held at each start. */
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
    private fun start() = Controller(ctx).also { it.hkRetryMs = 60 }

    @Test fun `10_47 the amp volume goes to 50 at each start, until the amp reads it back`() {
        val c = start(); assertEquals("nothing before the amp reports", emptyList<Int>(), sent(c))
        amp(c, 38); wait("written again while the amp still says 38") { sent(c).size >= 3 }; assertTrue(sent(c).all { it == 50 })
        c.canForTest(Syu.UP_HK_VOL, 50); Thread.sleep(200); val n = sent(c).size; Thread.sleep(300); assertEquals("then it stops", n, sent(c).size)
        // the car sets it back to 38 while it is off
        val d = start(); amp(d, 38); wait("50 again") { sent(d).isNotEmpty() }; assertEquals(50, sent(d)[0])
        // an amp that never takes it: not without end
        wait("the last try") { sent(d).size == Controller.HK_HOLD_TRIES }; Thread.sleep(400); assertEquals(Controller.HK_HOLD_TRIES, sent(d).size)
    }

    @Test fun `10_47 the last value of the owner is held, not 50`() {
        val c = start(); amp(c, 50); c.setHk(Syu.HK_ITEM_VOL, 44)
        val d = start(); amp(d, 44); Thread.sleep(200); assertEquals("nothing to do", emptyList<Int>(), sent(d))
        val e = start(); amp(e, 38); wait("44") { sent(e).isNotEmpty() }; assertEquals(44, sent(e)[0])
    }

    @Test fun `10_47 a later change in another app is the owner's and stays`() {
        val c = start(); amp(c, 50); Controller::class.java.getDeclaredField("hkHoldUntil").apply { isAccessible = true }.set(c, 1L)
        c.canForTest(Syu.UP_HK_VOL, 41); Thread.sleep(200); assertEquals(emptyList<Int>(), sent(c)); assertEquals(41, Settings(ctx).hkVol)
    }

    @Test fun `10_44 no amp, no command`() {
        val c = Controller(ctx); c.canForTest(Syu.UP_HK_VOL, 38); assertEquals(emptyList<Int>(), sent(c))
    }

    @Test fun `10_44 a running volume check is not disturbed`() {
        val c = Controller(ctx); c.setStateForTest(c.state.value.let { it.copy(vcheck = it.vcheck.copy(running = true)) })
        amp(c, 32); assertEquals(emptyList<Int>(), sent(c))
    }
}
