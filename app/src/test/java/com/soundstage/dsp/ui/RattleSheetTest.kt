package com.soundstage.dsp.ui

import com.soundstage.dsp.audio.Rattle
import com.soundstage.dsp.ipc.Syu
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.RattleCheck
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.UiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.concurrent.thread

/** The run of the rattle check (DESIGN.md 10.45): the volume goes there and back, the result stays, a failure keeps the old one. */
@RunWith(RobolectricTestRunner::class)
class RattleSheetTest {
    private val ctx get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    @Volatile private var echo = true
    @After fun end() { echo = false }
    @Suppress("UNCHECKED_CAST")
    private fun volumes(c: Controller): List<Int> {
        val syu = Controller::class.java.getDeclaredField("syu").apply { isAccessible = true }.get(c)
        val q = syu.javaClass.getDeclaredField("waiting").apply { isAccessible = true }.get(syu) as ArrayDeque<Triple<Int, Int, IntArray>>
        return synchronized(q) { q.toList() }.filter { it.first == Syu.SOUND && it.second == Syu.CMD_VOLUME }.map { it.third[0] }
    }
    /** A head unit at volume 14 that takes each volume the app sends. */
    private fun make(r: RattleCheck = RattleCheck(testVol = 24)): Controller = Controller(ctx).also { c ->
        c.usbForTest = true
        c.setStateForTest(UiState(start = Start.Ready, rattle = r, auto = com.soundstage.dsp.state.AutoTune(usbPresent = true)).let { it.copy(volume = it.volume.copy(huVol = 14)) })
        thread(isDaemon = true) { while (echo) { volumes(c).lastOrNull()?.let { v -> val s = c.state.value; if (s.volume.huVol != v) c.setStateForTest(s.copy(volume = s.volume.copy(huVol = v))) }; Thread.sleep(20) } }
    }
    private fun wait(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!ok()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(20) } }
    /** A recording with a buzz each time the sweep passes [hz]. */
    private fun recording(hz: Double): FloatArray { val x = FloatArray(Rattle.LENGTH); val b = FloatArray(2); val r = kotlin.random.Random(1)
        for (i in x.indices) { Rattle.fill(b, i.toLong()); val at = (i - Rattle.LEAD).let { if (it >= Rattle.SWEEP) it - Rattle.SWEEP - Rattle.GAP else it }
            val f = if (at in 0 until Rattle.SWEEP) Rattle.freqAt(at / 48_000.0) else 0.0
            x[i] = (b[0] * 0.6 + 1e-4 * r.nextDouble(-1.0, 1.0) + (if (f > hz * 0.97 && f < hz * 1.03) 0.02 * r.nextDouble(-1.0, 1.0) else 0.0)).toFloat() }
        return x }

    @Test fun `10_45 a run plays at the test volume, puts the volume back and keeps the result`() {
        val c = make(); var played = -1
        c.rattleForTest = { played = c.state.value.volume.huVol; recording(60.0) }
        c.startRattleCheck(); assertTrue(c.state.value.rattle.running); wait("the end") { !c.state.value.rattle.running }
        val r = c.state.value.rattle
        assertEquals(24, played); assertEquals(listOf(24, 14), volumes(c).distinct()); assertNull(r.error)
        assertEquals(1, r.found!!.size); assertEquals(60.0, r.found!![0], 3.0); assertEquals(24, r.vol)
        assertEquals("over a restart", r.found, Controller(ctx).state.value.rattle.found)
        assertEquals("1 rattle", rattleState(r)); assertEquals("No rattle", rattleState(r.copy(found = emptyList()))); assertEquals("Not run", rattleState(RattleCheck()))
    }

    @Test fun `STATE-07 a run that fails keeps the old result and puts the volume back`() {
        val old = RattleCheck(found = listOf(48.0), vol = 20, at = 1L, testVol = 26)
        val c = make(old); c.rattleForTest = { FloatArray(Rattle.LENGTH) }
        c.startRattleCheck(); wait("the end") { !c.state.value.rattle.running }
        val r = c.state.value.rattle
        assertEquals(com.soundstage.dsp.state.Msg.RATTLE_NOT_HEARD, r.error); assertEquals(old.found, r.found); assertEquals(20, r.vol); assertEquals(14, volumes(c).last())
    }

    @Test fun `10_45 no microphone, no volume and a call refuse the run with their reason`() {
        val c = make(); c.setStateForTest(c.state.value.let { it.copy(source = 2) }); c.startRattleCheck()
        assertEquals(com.soundstage.dsp.state.Msg.CALL, c.state.value.rattle.error); assertEquals(emptyList<Int>(), volumes(c))
        val d = make(); d.setStateForTest(d.state.value.let { it.copy(volume = it.volume.copy(huVol = -1)) }); d.startRattleCheck()
        assertEquals(com.soundstage.dsp.state.Msg.VOLUME_UNKNOWN, d.state.value.rattle.error)
        val e = make(); e.setStateForTest(e.state.value.let { it.copy(auto = it.auto.copy(usbPresent = false)) }); e.startRattleCheck()
        assertNotNull(e.state.value.rattle.error); assertEquals(emptyList<Int>(), volumes(e))
    }

    @Test fun `10_45 a tone plays at the volume of the check, changes in place, and Stop puts the volume back`() {
        val c = make(RattleCheck(found = listOf(48.0, 92.0), vol = 22, at = 1L, testVol = 30))
        c.playRattleTone(48.0); wait("up") { c.state.value.volume.huVol == 22 }; assertEquals(48.0, c.state.value.rattle.tone!!, 0.0)
        c.playRattleTone(92.0); assertEquals(92.0, c.state.value.rattle.tone!!, 0.0)
        c.playRattleTone(null); wait("off") { c.state.value.rattle.tone == null }
        // a tap right after Stop waits for the volume and then plays
        c.playRattleTone(48.0); wait("again") { c.state.value.rattle.tone == 48.0 }; assertNull(c.state.value.rattle.error)
        c.playRattleTone(null); wait("back") { c.state.value.rattle.tone == null && c.state.value.volume.huVol == 14 && !c.running }
        assertEquals(listOf(22, 14), volumes(c).distinct())
    }

    @Test fun `10_45 the test volume stays from 10 to 36, over a restart`() {
        val c = make(); c.setRattleVol(40); assertEquals(36, c.state.value.rattle.testVol); c.setRattleVol(3); assertEquals(10, c.state.value.rattle.testVol)
        assertEquals(10, Controller(ctx).state.value.rattle.testVol)
    }
}
