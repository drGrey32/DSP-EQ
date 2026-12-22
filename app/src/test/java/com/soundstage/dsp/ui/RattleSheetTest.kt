package com.soundstage.dsp.ui

import com.soundstage.dsp.TestTones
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
        tones(c) { _, hz -> TestTones.rec(hz, rattle = -14.0) }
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

    // ================= a rattle or clipping (DESIGN.md 10.46)
    private fun tones(c: Controller, f: (vol: Int, hz: Double) -> FloatArray) { c.toneForTest = { hz -> if (hz == null) TestTones.rec(63.0, tone = false, seed = 9) else f(volumes(c).lastOrNull() ?: 14, hz) } }
    private fun volumeCheck(f: (vol: Int, hz: Double) -> FloatArray): Controller = make().also { c -> tones(c, f); c.startVolumeCheck(); assertTrue(c.state.value.vcheck.running); wait("the end") { !c.state.value.vcheck.running } }

    @Test fun `10_46 the volume check calls a rattle a rattle, and gives no volume to lower`() {
        val c = volumeCheck { v, hz -> if (hz == 63.0 && v >= 32) TestTones.low(0.25) else TestTones.rec(hz) }
        val v = c.state.value.vcheck
        assertNull(v.error); assertEquals(63.0, v.rattleHz!!, 0.0); assertEquals(30, v.measuredTo); assertNull(v.clipAbove); assertNull(v.sugOffset); assertNull(v.stage)
        assertEquals("Rattle at 63\u00A0Hz", v.rows[5].value); assertEquals("Not played", v.rows[6].value); assertEquals("Rattle above 30", volumeCheckState(v))
        assertEquals("Something rattles at 63\u00A0Hz above volume 30, so the check cannot see clipping there. Repair it, then check again.", volumeResult(v)); assertEquals(14, volumes(c).last())
    }

    @Test fun `10_46 clipping stays clipping, also beside a rattle`() {
        val clip = volumeCheck { v, hz -> TestTones.rec(hz, clip = if (v >= 32) 0.7 else 1.0) }.state.value.vcheck
        assertEquals(30, clip.clipAbove); assertNull(clip.rattleHz); assertTrue(!clip.maybeRattle)
        // a rattle at 63 Hz, clipping at the other tone: the clipping counts
        val both = volumeCheck { v, hz -> if (v < 32) TestTones.rec(hz) else if (hz == 63.0) TestTones.low(0.25) else TestTones.rec(hz, clip = 0.8) }.state.value.vcheck
        assertEquals(30, both.clipAbove); assertNull(both.rattleHz)
        // a clipped tone with a weak rattle in it: a clip, and the text says that it can be both
        val mixed = volumeCheck { v, hz -> if (v < 32 || hz != 63.0) TestTones.rec(hz) else TestTones.rec(hz, clip = 0.6, rattle = -16.0) }.state.value.vcheck
        assertEquals(30, mixed.clipAbove); assertTrue(mixed.maybeRattle); assertTrue(volumeResult(mixed).endsWith(" It can also be a rattle."))
    }

    @Test fun `10_46 a sound that is there only the first time is not a rattle`() {
        var n = 0
        val v = volumeCheck { vol, hz -> if (vol >= 32 && hz == 63.0 && n++ == 0) TestTones.low(0.25) else TestTones.rec(hz) }.state.value.vcheck
        assertNull(v.rattleHz); assertNull(v.clipAbove); assertEquals(36, v.measuredTo)
    }

    @Test fun `10_46 the rattle check tells clipping from a rattle, and keeps it over a restart`() {
        fun run(tone: (Double) -> FloatArray): RattleCheck { val c = make(); tones(c) { _, hz -> tone(hz) }; c.rattleForTest = { recording(60.0) }
            c.startRattleCheck(); wait("the end") { !c.state.value.rattle.running }; val r = c.state.value.rattle; assertNull(r.error)
            assertEquals(r.kinds, Controller(ctx).state.value.rattle.kinds); assertEquals(r.found, Controller(ctx).state.value.rattle.found); return r }
        val clip = run { TestTones.rec(it, clip = 0.6) }
        assertEquals(1, clip.found!!.size); assertEquals(com.soundstage.dsp.audio.Buzz.REGULAR, clip.kinds[clip.found!![0]]); assertEquals("No rattle", rattleState(clip))
        val rattle = run { TestTones.rec(it, rattle = -14.0) }
        assertTrue(rattle.kinds.isEmpty()); assertEquals("1 rattle", rattleState(rattle))
    }
}
