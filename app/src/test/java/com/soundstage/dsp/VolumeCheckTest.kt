package com.soundstage.dsp

import com.soundstage.dsp.audio.VolumeMeasure
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.VolumeCheck
import com.soundstage.dsp.ui.noisyText
import com.soundstage.dsp.ui.volumeCheckIntro
import com.soundstage.dsp.ui.volumeCheckState
import com.soundstage.dsp.ui.volumeResult
import com.soundstage.dsp.ui.stageFix
import com.soundstage.dsp.state.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** The volume check with 2 tones, 8 volumes, 3 averaged frames, the noise taken off and the microphone overload (DESIGN.md 10.34). */
class VolumeCheckTest {
    private val n = VolumeMeasure.N * VolumeMeasure.FRAMES
    private fun tone(f: Double, amp: Double, clip: Double = 1.0, noise: Double = 0.0, seed: Int = 1): FloatArray {
        val r = Random(seed)
        return FloatArray(n) { i -> val x = amp * sin(2 * PI * f * i / VolumeMeasure.RATE); (x.coerceIn(-clip, clip) + noise * r.nextDouble(-1.0, 1.0)).toFloat() }
    }
    private fun noise(level: Double, seed: Int = 2) = Random(seed).let { r -> FloatArray(n) { (level * r.nextDouble(-1.0, 1.0)).toFloat() } }

    @Test fun `10_34 a clean tone reads under 1 percent and a clipped tone over 3 percent`() {
        val quiet = VolumeMeasure.avgDb(noise(1e-4))
        val clean = VolumeMeasure.reading(tone(63.0, 0.5, noise = 1e-4), 63.0, quiet)
        assertFalse(clean.overload); assertTrue("clean ${clean.thd}", clean.thd!! < 1.0)
        val clipped = VolumeMeasure.reading(tone(63.0, 0.8, clip = 0.4, noise = 1e-4), 63.0, quiet)
        assertTrue("clipped ${clipped.thd}", clipped.thd!! > 3.0)
        val second = VolumeMeasure.reading(tone(1000.0, 0.8, clip = 0.4, noise = 1e-4), 1000.0, quiet)
        assertTrue("second tone ${second.thd}", second.thd!! > 3.0)
    }

    @Test fun `10_34 the microphone at full scale is an overload, not a clip`() {
        val r = VolumeMeasure.reading(tone(63.0, 1.0), 63.0, null)
        assertTrue(r.overload); assertNull(r.thd)
    }

    @Test fun `10_34 too much background noise gives no reading, and low noise is taken off`() {
        val loud = noise(0.2)
        val r0 = VolumeMeasure.reading(tone(63.0, 0.01, noise = 0.2, seed = 3), 63.0, VolumeMeasure.avgDb(loud))
        assertFalse(r0.overload); assertNull("noisy", r0.thd)
        // a tone well above a low noise: the noise taken off leaves the distortion near 0
        val low = noise(0.002)
        val r = VolumeMeasure.reading(tone(63.0, 0.6, noise = 0.002, seed = 4), 63.0, VolumeMeasure.avgDb(low))
        assertNotNull(r.thd); assertTrue("${r.thd}", r.thd!! < 0.5)
    }

    @Test fun `10_34 the second tone is the largest EQ boost, else 1 kHz`() {
        val (f, eq) = VolumeMeasure.secondTone(listOf(Band(BandType.BELL, 250.0, 4.0, 2.0)))
        assertTrue(eq); assertEquals(250.0, f, 15.0)
        assertEquals(1000.0 to false, VolumeMeasure.secondTone(emptyList()))
        assertEquals(1000.0 to false, VolumeMeasure.secondTone(listOf(Band(BandType.BELL, 250.0, -4.0, 2.0))))
    }

    @Test fun `10_34 8 volumes, closer near the top`() {
        assertEquals(listOf(12, 20, 24, 28, 30, 32, 34, 36), Controller.VOLS)
    }

    @Test fun `10_34 a slow rise is a guess of the speakers or the microphone`() {
        assertTrue(VolumeMeasure.slowRise(2.6, 3.3))
        assertFalse(VolumeMeasure.slowRise(0.8, 6.0))
        assertFalse(VolumeMeasure.slowRise(null, 4.0))
    }

    @Test fun `10_34 TELL-67 the result names what the check measured`() {
        assertEquals("The whole chain clips above volume 32. The check cannot tell which stage. Lower one of the stages 2 to 4.",
            volumeResult(VolumeCheck(done = true, clipAbove = 32, measuredTo = 32, sugOffset = 64)))
        assertEquals("Distortion passes 3% above volume 32. It rose slowly, so the cause is probably the speakers or the microphone, not clipping (guessed).",
            volumeResult(VolumeCheck(done = true, clipAbove = 32, measuredTo = 32, slow = true)))
        assertEquals("The microphone overloads above volume 30, so the louder volumes are not measured. Move the microphone away from the speakers, then check again.",
            volumeResult(VolumeCheck(done = true, measuredTo = 30, micOverAt = 32)))
        assertEquals("No clipping up to volume 36. Too noisy to measure at volumes 12 and 20.",
            volumeResult(VolumeCheck(done = true, measuredTo = 36, noisy = listOf(12, 20))))
        assertEquals("Too noisy to measure. Stop the engine and close the doors, then check again.",
            volumeResult(VolumeCheck(done = true, noisy = Controller.VOLS)))
        // a result kept from an older version has no measured volume: it stays "No clipping up to volume 36"
        assertEquals("No clipping up to volume 36.", volumeResult(VolumeCheck(done = true)))
        assertEquals(" Too noisy to measure at volumes 12, 20 and 24.", noisyText(listOf(12, 20, 24)))
        assertEquals("", noisyText(emptyList()))
    }

    @Test fun `10_34 the row and the system check say the same`() {
        assertEquals("Distorts above 32", volumeCheckState(VolumeCheck(done = true, clipAbove = 32, slow = true)))
        assertEquals("Measured up to 30", volumeCheckState(VolumeCheck(done = true, measuredTo = 30, micOverAt = 32)))
        assertEquals("Too noisy", volumeCheckState(VolumeCheck(done = true, noisy = listOf(12))))
        assertEquals("Measured up to volume 30: the microphone overloads above.", Controller.volumeChainRow(VolumeCheck(done = true, measuredTo = 30, micOverAt = 32)))
        assertEquals("No clipping up to volume 34.", Controller.volumeChainRow(VolumeCheck(done = true, measuredTo = 34, noisy = listOf(36))))
    }

    @Test fun `10_34 the text before the run names the 2 tones and where the microphone goes`() {
        val t = volumeCheckIntro(250.0, true, 14)
        assertTrue(t, t.contains("63\u00A0Hz and 250\u00A0Hz (the largest EQ boost)"))
        assertTrue(t.contains("back to 14.")); assertTrue(t.contains("away from the speakers"))
        assertFalse(volumeCheckIntro(1000.0, false, -1).contains("EQ boost"))
    }

    @Test fun `10_37 TELL-67 the stage test names the stage that clips and what it measured`() {
        val amp = VolumeCheck(done = true, clipAbove = 32, measuredTo = 32, stage = com.soundstage.dsp.state.ClipStage.AMP, sugHk = 30, before = 78 to 38)
        assertEquals(34, amp.clipAt())
        assertEquals("The amp or the speakers distort first: with the amp volume 6 steps lower, volume 34 has no clipping. At amp volume 30, volume 36 has no clipping (measured).", volumeResult(amp))
        assertEquals("Apply 30: volume 36 plays with no clipping (measured).", stageFix(3, amp, UiState()))
        assertEquals(null, stageFix(2, amp, UiState()))                                   // no offset suggestion with the amp volume measured
        assertEquals("Applied: the amp volume is 30. No clipping up to volume 36 (measured).", volumeResult(amp.copy(hkApplied = true)))
        assertEquals("Amp volume set", volumeCheckState(amp.copy(hkApplied = true)))
        assertEquals("Volume 36 clips at every amp volume tried. Apply the offset.", volumeResult(amp.copy(sugHk = null, sugOffset = 64)).substringAfter("no clipping. "))
        val hu = VolumeCheck(done = true, clipAbove = 32, measuredTo = 32, stage = com.soundstage.dsp.state.ClipStage.HU, sugOffset = 64)
        assertEquals("The head unit clips first, above volume 32: with the amp volume 6 steps lower, volume 34 still clips. Apply the offset.", volumeResult(hu))
        assertEquals("A lower amp volume does not stop this clipping.", stageFix(3, hu, UiState()))
        assertEquals("The head unit clips above volume 32.", Controller.volumeChainRow(hu))
        assertEquals(6, Controller.HK_TEST_DROP); assertEquals(8, Controller.HK_SEARCH_TRIES)
    }

    @Test fun `10_37 the text before the run says the amp volume comes back`() {
        assertTrue(volumeCheckIntro(250.0, true, 14, 38).contains("then sets the amp volume back to 38."))
        assertFalse(volumeCheckIntro(250.0, true, 14).contains("amp volume"))
    }
}
