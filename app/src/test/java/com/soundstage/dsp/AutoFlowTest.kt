package com.soundstage.dsp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.audio.Slot
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.data.Settings
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.state.AutoTune
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.SpeakerState
import com.soundstage.dsp.state.Start
import com.soundstage.dsp.state.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** DESIGN.md 10.42: the whole auto-tune run on a simulated car: clean output, retries, the check of the result, the delay. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AutoFlowTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private fun bell(hz: Double, g: Double, q: Double) = Band(BandType.BELL, hz, g, q)
    private val car = listOf(bell(300.0, 6.0, 1.5), bell(900.0, 4.0, 1.2), bell(3500.0, -5.0, 1.5))
    private fun checked(at: Long = 1L, raw: Boolean = true) = com.soundstage.dsp.state.MicCheckResult("LM1", listOf(48_000), listOf(1), raw, -71.0, 41.0, -9.0, 0.4, null, at, 20.0, 0.2, 38.0, 16_000.0, 0.6, 197.0, 5040.0)
    /** [known]: the microphone has a check result, so no run of the check comes before position 1. */
    private fun make(known: Boolean = true, set: (UiState) -> UiState = { it }) = Controller(ctx).also { c -> c.usbForTest = true; if (known) c.keepMicCheckForTest("USB microphone", checked())
        c.setStateForTest(set(UiState(start = Start.Ready, presets = PresetStore.defaults(), activeId = "rec3", bands = PresetStore.defaults()[0].bands, savedBands = PresetStore.defaults()[0].bands, chipWritable = true, exact = true,
            speakers = SpeakerState(surround = false, distL = 95, distR = 136), auto = AutoTune(usbPresent = true, step = 2, levelOk = true)))) }
    private fun wait(c: Controller, what: String, ok: (AutoTune) -> Boolean) { val end = System.currentTimeMillis() + 60_000
        while (!ok(c.state.value.auto)) { assertTrue("$what: ${c.state.value.auto.let { "${it.positionsDone} ${it.error} ${it.quality} ${it.verifyNote}" }}", System.currentTimeMillis() < end); Thread.sleep(20) } }
    /** Drives the 5 positions. */
    private fun run(c: Controller) { c.measurePositions(); for (k in 1..4) { wait(c, "position $k") { it.positionsDone == k && it.waitingNext }; c.nextPosition() }; wait(c, "the result") { !it.measuring } }

    @Test fun `five positions, the result measured with the EQ on, and no effects while the sound plays`() {
        val c = make(); val clean = ArrayList<Boolean>(); val eqs = ArrayList<List<Band>>(); var n = 0
        c.sweepForTest = { slots: List<Slot>, level: Double, eq: List<Band> -> clean += c.cleanForTest; eqs += eq
            SimCar(car, car, rightLateMs = 1.2, noiseDbfs = -75.0, seed = ++n).record(slots, level, eq) }
        run(c); val a = c.state.value.auto
        assertNull(a.error); assertEquals(3, a.step); assertTrue("room, compressor and limiter are off", clean.all { it }); assertFalse("and back after", c.cleanForTest)
        assertTrue("flat at the positions", eqs.take(5).all { it.isEmpty() }); assertEquals("the new EQ at the check", a.result, eqs.last { it.isNotEmpty() }.takeIf { eqs.size == 6 } ?: a.result)
        assertTrue("measured: ${a.verifyNote}", a.verified); assertTrue("${a.errBefore} to ${a.errAfter}", a.errBefore > 2.5 && a.errAfter < 0.6 * a.errBefore)
        // the measured change is what the bands promise
        val f = a.freqs!!; val k = f.indices.minBy { Math.abs(f[it] - 900) }; assertEquals(Eq.curveDb(a.result!!, 900.0), a.effect!![k], 0.6)
        assertEquals(1.2, a.rightLateMs!!, 0.08); assertEquals(0.0, a.leftLouderDb!!, 0.2); assertEquals(Mark.OK, a.quality!!.first)
        // kept over a restart, and the progress is gone
        val again = Controller(ctx).state.value.auto; assertTrue(again.verified); assertEquals(a.errAfter, again.errAfter, 1e-6); assertEquals(a.trusted, again.trusted); assertNull(Settings(ctx).autoProgress)
        // another target: a prediction until it is measured
        c.setTarget("warm"); assertFalse(c.state.value.auto.verified)
        while (!c.state.value.auto.measuring) { c.verifyResult(); Thread.sleep(10) }; wait(c, "measured again") { !it.measuring }; assertTrue("${c.state.value.auto.let { "${it.error} ${it.verifyNote} ${it.quality}" }}", c.state.value.auto.verified); assertEquals(3, c.state.value.auto.step)
    }

    @Test fun `STATE-07 a new run that stops leaves the old result and the new positions`() {
        val c = make(); var n = 0
        c.sweepForTest = { slots, level, eq -> SimCar(car, car, noiseDbfs = -75.0, seed = ++n).record(slots, level, eq) }
        run(c); val old = c.state.value.auto; while (c.running) Thread.sleep(5)      // the first run also puts the EQ back
        c.measurePositions(); wait(c, "position 1") { it.positionsDone == 1 && it.waitingNext }; c.stopRun(); wait(c, "stopped") { !it.measuring && it.result != null }
        val a = c.state.value.auto
        assertEquals(old.result, a.result); assertEquals(old.errAfter, a.errAfter, 1e-9); assertTrue(a.verified); assertEquals(1, a.positionsDone)
    }

    @Test fun `a noise at a position is measured again, and one that stays counts less`() {
        val c = make(); var n = 0
        c.sweepForTest = { slots, level, eq -> n++; SimCar(car, car, noiseDbfs = -75.0, seed = n).record(slots, level, eq, slam = if (n == 2) 1 else -1) }
        c.measurePositions(); wait(c, "position 1") { it.positionsDone == 1 && it.waitingNext }; assertEquals(Mark.OK, c.state.value.auto.quality!!.first); c.nextPosition()
        wait(c, "position 2") { it.positionsDone == 2 && it.waitingNext }; assertEquals("one more run", 3, n); assertEquals(Mark.OK, c.state.value.auto.quality!!.first)
        // a car that never gets quiet: 3 runs, then a caution
        c.sweepForTest = { slots, level, eq -> n++; SimCar(car, car, noiseDbfs = -75.0, seed = n, gainDb = -8.0).let { val x = it.record(slots, level, eq, slam = 0); val y = SimCar(listOf(bell(400.0 * (1 + n % 3), 9.0, 1.0)), noiseDbfs = -75.0, seed = n).record(slots, level, eq); val h = com.soundstage.dsp.audio.Sweep.LEAD + 9000 + 2 * com.soundstage.dsp.audio.Sweep.SLOT; FloatArray(x.size) { i -> if (i < h) x[i] else y[i] } } }
        c.nextPosition(); wait(c, "position 3") { it.positionsDone == 3 && it.waitingNext }; assertEquals("3 runs", 6, n); assertEquals(Mark.CAUTION, c.state.value.auto.quality!!.first)
        // a Stop keeps the 3 positions, over a restart too
        c.stopRun(); wait(c, "stopped") { !it.measuring }; val r = Controller(ctx).state.value.auto; assertEquals(3, r.positionsDone); assertNull(r.result)
    }

    @Test fun `the EQ of the chip does less than it says - the second measurement corrects it`() {
        val c = make(); var n = 0; val eqs = ArrayList<List<Band>>()
        // a chip that does 60 % of each gain
        c.sweepForTest = { slots, level, eq -> eqs += eq; SimCar(car, car, noiseDbfs = -75.0, seed = ++n).record(slots, level, eq.map { it.copy(gain = it.gain * 0.6) }) }
        run(c); val a = c.state.value.auto
        assertEquals("5 positions, with the EQ, without it, the correction", 8, n); assertEquals(a.result, eqs.last()); assertTrue(eqs[6].isEmpty())
        fun depth(b: List<Band>) = Eq.curveDb(b, 3500.0) - Eq.curveDb(b, 300.0)
        assertTrue("deeper: ${depth(eqs[7])} after ${depth(eqs[5])}", depth(eqs[7]) > depth(eqs[5]) + 0.4); assertTrue(a.verified)
    }

    @Test fun `a microphone that moved before the check - the place is measured again without the EQ`() {
        val other = listOf(bell(500.0, 6.0, 0.8), bell(2500.0, -6.0, 0.8))
        var c = make(); var n = 0
        c.sweepForTest = { slots, level, eq -> n++; SimCar(if (n > 5) other else car, if (n > 5) other else car, noiseDbfs = -75.0, seed = n).record(slots, level, eq) }
        run(c); assertTrue("the effect is right at the new place", c.state.value.auto.verified); assertEquals(7, n)
        // it moves between the two: no claim, the prediction stays
        c = make(); n = 0
        c.sweepForTest = { slots, level, eq -> n++; val at = if (n == 6) other else if (n > 6) emptyList() else car; SimCar(at, at, noiseDbfs = -75.0, seed = n).record(slots, level, eq) }
        run(c); val a = c.state.value.auto; assertFalse(a.verified); assertEquals(com.soundstage.dsp.state.Msg.CHECK_MOVED, a.verifyNote); assertNotNull(a.result); assertEquals(3, a.step)
    }

    private val quiet: (Double, Boolean) -> Pair<DoubleArray, Double>? = { _, _ -> DoubleArray(com.soundstage.dsp.audio.Rta.freqs().size) { -100.0 } to -60.0 }

    @Test fun `a new microphone is checked once by itself, then position 1 starts`() {
        val c = make(known = false); val runs = ArrayList<List<Slot>>(); val heads = java.util.concurrent.ConcurrentHashMap.newKeySet<Boolean>(); c.usbNameForTest = "LM1"; c.micRecorderForTest = quiet
        c.sweepForTest = { slots, level, eq -> runs += slots; heads += c.state.value.auto.checking; assertTrue("the EQ is flat", eq.isEmpty()); SimCar(car, car, noiseDbfs = -78.0, seed = runs.size).record(slots, level, eq) }
        c.measurePositions(); wait(c, "position 1") { it.positionsDone == 1 && it.waitingNext }
        assertEquals("one check, one position", listOf(com.soundstage.dsp.audio.Sweep.CHECK, com.soundstage.dsp.audio.Sweep.PLACE_FIRST), runs.toList()); assertEquals("said while it runs", 2, heads.size); assertFalse(c.state.value.auto.checking)
        assertTrue(c.state.value.micCheck.result!!.verdict.second.startsWith("Trusted")); assertEquals(Mark.OK, c.state.value.auto.quality!!.first)
        // kept over a restart, for this microphone only; the position belongs to this microphone too
        c.stopRun(); wait(c, "stopped") { !it.measuring }
        val d = Controller(ctx); d.usbForTest = true; d.usbNameForTest = "UMIK-1"; d.micRecorderForTest = quiet; d.refreshMics(); assertNull("not checked", d.state.value.micCheck.result)
        d.usbNameForTest = "LM1"; d.refreshMics(); assertNotNull(d.state.value.micCheck.result); assertEquals(1, d.state.value.auto.positionsDone)
        d.setMic(false); assertNull("the head-unit microphone has its own result", d.state.value.micCheck.result); d.setMic(true); assertNotNull(d.state.value.micCheck.result)
        d.usbNameForTest = "UMIK-1"; runs.clear(); d.sweepForTest = c.sweepForTest
        d.measurePositions(); assertEquals(0, d.state.value.auto.positionsDone); assertEquals(com.soundstage.dsp.state.Msg.OTHER_MIC, d.state.value.auto.quality!!.second)
        wait(d, "position 1 with the other") { it.positionsDone == 1 && it.waitingNext }; assertEquals("checked, then position 1", 2, runs.size); d.stopRun(); wait(d, "stopped") { !it.measuring }
    }

    @Test fun `a danger in the check stops the run once and says why, the next start measures`() {
        val c = make(known = false); var n = 0; c.micRecorderForTest = quiet
        c.sweepForTest = { slots, level, eq -> n++; SimCar(car, car, noiseDbfs = -78.0, seed = n, agc = 0.4).record(slots, level, eq) }
        c.measurePositions(); wait(c, "stopped by the check") { !it.measuring && it.quality != null }
        val a = c.state.value.auto; assertEquals("both input paths", 2, n); assertEquals(0, a.positionsDone); assertNull(a.error); assertEquals(Mark.DANGER, a.quality!!.first); assertEquals(2, a.step)
        assertTrue(a.quality!!.second, a.quality!!.second.startsWith("The microphone or Android changes the level.") && a.quality!!.second.endsWith("gain control. Start again to measure anyway."))
        while (!c.state.value.auto.measuring) { c.measurePositions(); Thread.sleep(10) }; wait(c, "position 1") { it.positionsDone == 1 && it.waitingNext }; c.stopRun(); wait(c, "stopped") { !it.measuring }
    }

    @Test fun `the better input path belongs to its microphone, and 0_4_0's one result is kept`() {
        val c = make(known = false); c.keepMicCheckForTest("LM1", checked(raw = false)); c.keepMicCheckForTest("UMIK-1", checked(raw = true))
        c.usbNameForTest = "LM1"; c.refreshMics(); assertEquals("LM1" to false, com.soundstage.dsp.audio.Mic.choice)
        c.usbNameForTest = "UMIK-1"; c.refreshMics(); assertEquals("UMIK-1" to true, com.soundstage.dsp.audio.Mic.choice)
        c.usbNameForTest = "New"; c.refreshMics(); assertNull(com.soundstage.dsp.audio.Mic.choice)
        for (i in 1..10) c.keepMicCheckForTest("M$i", checked(at = 100L + i)); val k = org.json.JSONObject(Settings(ctx).micCheck!!).getJSONObject("mics"); assertEquals("the newest 8", 8, k.length()); assertTrue(k.has("M10") && !k.has("LM1"))
        Settings(ctx).micCheck = k.getJSONObject("M10").toString()              // one result with no list, as 0.4.0 wrote it
        val d = Controller(ctx); d.usbForTest = true; d.usbNameForTest = "LM1"; d.refreshMics(); assertEquals(110L, d.state.value.micCheck.result!!.at)
    }

    @Test fun `set the measured delay, and Undo`() {
        val c = make { it.copy(auto = it.auto.copy(rightLateMs = 1.2, lateOwnMs = 1.2)) }
        c.setMeasuredDelay(); val s = c.state.value; assertTrue(s.speakers.seatDriver && s.auto.delaySet); assertEquals(41, s.speakers.distR - s.speakers.distL); assertEquals("1.2 ms on the near side", 15 to 0, s.speakers.delaySteps())
        s.toast!!.undo!!(); val u = c.state.value; assertFalse(u.speakers.seatDriver || u.auto.delaySet); assertEquals(95 to 136, u.speakers.distL to u.speakers.distR)
        assertEquals("stays in 30 to 300 cm", 235 to 30, Controller.distancesFor(95, -205 / 34.3)); assertEquals(95 to 54, Controller.distancesFor(95, -1.2))
    }

    @Test fun `results, progress, check and maker of an earlier version load without a wrong claim`() {
        val s = Settings(ctx); val f = com.soundstage.dsp.audio.Rta.freqs()
        fun arr(v: (Int) -> Double) = f.indices.joinToString(",", "[", "]") { v(it).toString() }
        s.autoProgress = """{"step":2,"usbMic":true,"target":"ref","levelOk":true,"freqs":${arr { f[it] }},"sums":[${arr { -50.0 }},${arr { -50.0 }}]}"""
        s.micCheck = """{"product":"LM1","rates":[48000],"channels":[1],"unprocessed":true,"noise":-70,"gap":40,"peak":-10,"spread":0.4,"calibration":null,"at":1}"""
        s.calMaker = """{"step":1,"refFile":"umik.txt","refText":"20 0","ref":${arr { -50.0 }}}"""
        s.calibration = (0 until 20).joinToString("\n") { "${20 + it * 1000} 1.0" }; s.calibrationName = "LM1.txt"
        val c = Controller(ctx); val st = c.state.value
        assertEquals("pink noise positions cannot be mixed with sweeps", 0, st.auto.positionsDone); assertNull(st.auto.error)
        assertNull("check again: it had no level steps", st.micCheck.result); assertEquals(0, st.calMaker.step); assertEquals("umik.txt", st.calMaker.refFile)
        c.usbForTest = true; c.usbNameForTest = "Any microphone"; c.refreshMics(); assertEquals("the calibration stays in use", "LM1.txt", c.state.value.auto.calUsed)
    }
}
