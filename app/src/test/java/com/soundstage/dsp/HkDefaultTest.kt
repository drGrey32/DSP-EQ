package com.soundstage.dsp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.soundstage.dsp.data.Settings
import com.soundstage.dsp.ipc.Syu
import com.soundstage.dsp.state.Controller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The default volume of the HK amp (DESIGN.md 10.44): 50, set one time, and never over a value that the owner set. */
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

    @Test fun `10_44 the amp volume is set to 50 one time, and a later value stays`() {
        val c = Controller(ctx); assertEquals("nothing before the amp reports", emptyList<Int>(), sent(c))
        amp(c, 38); amp(c, 38)
        assertEquals("one command", listOf(50), sent(c)); assertFalse("not confirmed yet", Settings(ctx).hkDefaultSet)
        c.canForTest(Syu.UP_HK_VOL, 50); assertTrue(Settings(ctx).hkDefaultSet)
        // the owner lowers it; the next start does not set 50 again
        c.setHk(Syu.HK_ITEM_VOL, 44); assertEquals(listOf(50, 44), sent(c))
        val d = Controller(ctx); amp(d, 44); assertEquals(emptyList<Int>(), sent(d)); assertEquals(44, d.state.value.hk.vol)
    }

    @Test fun `10_44 a lost write is sent again at the next start, a value of the owner ends it`() {
        amp(Controller(ctx), 38)
        val d = Controller(ctx); amp(d, 38); assertEquals(listOf(50), sent(d))
        d.setHk(Syu.HK_ITEM_VOL, 40)
        val e = Controller(ctx); amp(e, 40); assertEquals(emptyList<Int>(), sent(e))
    }

    @Test fun `10_44 no amp, no command`() {
        val c = Controller(ctx); c.canForTest(Syu.UP_HK_VOL, 38); assertEquals(emptyList<Int>(), sent(c))
    }

    @Test fun `10_44 a running volume check is not disturbed`() {
        val c = Controller(ctx); c.setStateForTest(c.state.value.let { it.copy(vcheck = it.vcheck.copy(running = true)) })
        amp(c, 32); assertEquals(emptyList<Int>(), sent(c))
    }
}
