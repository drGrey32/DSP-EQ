package com.soundstage.dsp

import com.soundstage.dsp.audio.RoadMeasure
import com.soundstage.dsp.audio.VolumeMeasure
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.MuteFade
import com.soundstage.dsp.state.Ab
import com.soundstage.dsp.state.FxState
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.RoadMeas
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.ui.roadLabel
import com.soundstage.dsp.ui.roadLine
import com.soundstage.dsp.ui.roadMeasState
import com.soundstage.dsp.ui.roadResult
import com.soundstage.dsp.ui.roadRowText
import com.soundstage.dsp.ui.roadSummary
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln

/** Road-noise measurement, the road-noise line on the EQ graph and the Mute button fade (DESIGN.md 10.35). */
class RoadMuteTest {
    private fun lv(vararg rise: Double?) = rise.map { it?.let { r -> -40.0 + r } }

    @Test fun roadMeasure_targetWithin3Kmh() {
        assertEquals(1, RoadMeasure.target(52.9)); assertEquals(1, RoadMeasure.target(47.0))
        assertEquals(-1, RoadMeasure.target(53.5)); assertEquals(4, RoadMeasure.target(110.0)); assertEquals(-1, RoadMeasure.target(10.0))
    }

    @Test fun roadMeasure_slopeIsTheRisePerDoubling() {
        val k = 7.4
        val levels = lv(*RoadMeasure.SPEEDS.map { k * ln(it / 30.0) / ln(2.0) }.toTypedArray())
        assertEquals(k, RoadMeasure.slope(levels)!!, 1e-9)
        assertEquals(60, RoadMeasure.amount(k))          // 0.5 × 7.4 ÷ 6.02 = 61 % → 60 %
    }

    @Test fun roadMeasure_needs30AndTwoMore() {
        assertNull(RoadMeasure.slope(lv(null, 5.0, 9.0, 11.0, 13.0)))     // no reference at 30 km/h
        assertNull(RoadMeasure.slope(lv(0.0, 5.0, null, null, null)))     // only 2 speeds
        assertNotNull(RoadMeasure.slope(lv(0.0, 5.0, null, 11.0, null)))
    }

    @Test fun roadMeasure_amountLimits() {
        assertEquals(0, RoadMeasure.amount(-3.0)); assertEquals(100, RoadMeasure.amount(40.0)); assertEquals(50, RoadMeasure.amount(6.02))
    }

    @Test fun roadMeasure_bassBandOnly() {
        val bins = DoubleArray(VolumeMeasure.N / 2 + 1) { -200.0 }
        val i100 = (100.0 * VolumeMeasure.N / VolumeMeasure.RATE).toInt(); val i1k = (1000.0 * VolumeMeasure.N / VolumeMeasure.RATE).toInt()
        bins[i1k] = 0.0
        assertTrue(RoadMeasure.bassDb(bins) < -100)          // 1 kHz is not road-noise bass
        bins[i100] = -10.0
        assertEquals(-10.0, RoadMeasure.bassDb(bins), 0.01)
    }

    @Test fun roadMeasure_rowsAndState() {
        val m = RoadMeas(running = true, levels = lv(0.0, 5.5, null, null, null), recording = 2, secsLeft = 6)
        assertEquals(Mark.OK to "Reference", roadRowText(m, 0))
        assertEquals(Mark.OK to "+5.5\u00A0dB", roadRowText(m, 1))
        assertEquals(Mark.WAIT to "Recording, 6\u00A0s left", roadRowText(m, 2))
        assertEquals(Mark.OK to "", roadRowText(m, 3))                                   // no value before it records (TELL-48)
        assertEquals(Mark.NONE to "Not measured", roadRowText(m.copy(running = false, recording = null), 3))
        assertEquals("Measuring", roadMeasState(UiState(roadMeas = m)))
        assertEquals("Not measured", roadMeasState(UiState()))
        assertEquals("Not finished", roadMeasState(UiState(roadMeas = m.copy(running = false))))
        assertTrue(roadResult(7.4).startsWith("The bass noise rises 7.4\u00A0dB each time the speed doubles. A boost amount of 60%"))
    }

    @Test fun roadLine_shownOnlyWhileSentAndNotBypassed() {
        val fx = FxState(roadOn = true, roadAmt = 50, roadMax = 6, speedKmh = 60.0)       // 20·log10(2) × 0.5 = 3.0 dB
        val on = UiState(fx = fx)
        val b = roadLine(on)!!
        assertEquals(BandType.LOW_SHELF, b.type); assertEquals(120.0, b.freq, 0.0); assertEquals(3.0, b.gain, 0.0); assertEquals(0.7, b.q, 0.0)
        assertEquals("Road noise +3.0\u00A0dB below 120\u00A0Hz", roadLabel(b))
        assertEquals(" Road noise adds +3.0\u00A0dB below 120\u00A0Hz at 60\u00A0km/h.", roadSummary(b, 60.0))
        assertNull(roadLine(on.copy(ab = Ab.BYPASS)))
        assertNull(roadLine(on.copy(dynamicDropped = true)))
        assertNull(roadLine(UiState(fx = fx.copy(speedKmh = 30.0))))
        assertNull(roadLine(UiState(fx = fx.copy(roadOn = false))))
        assertEquals("", roadSummary(null, 60.0))
    }

    @Test fun muteFade_stepsEndOnTheTarget() {
        val from = intArrayOf(0x70, 0x70, 0x72, 0x70, 0x70); val to = IntArray(5) { MuteFade.SILENT }
        val st = MuteFade.steps(from, to, MuteFade.stepCount(3))
        assertEquals(15, st.size)
        assertArrayEquals(to, st.last())
        assertTrue(st.zipWithNext().all { (a, b) -> b[0] >= a[0] })                     // quieter at each step
        assertArrayEquals(from, MuteFade.steps(to, from, 15).last())                     // and back
        assertTrue(MuteFade.steps(from, to, MuteFade.stepCount(0)).isEmpty())            // 0 s: an instant cut
        assertEquals(50, MuteFade.stepCount(10)); assertEquals(50, MuteFade.stepCount(14))
        assertEquals("0.3\u00A0s", MuteFade.label(3)); assertEquals("1.0\u00A0s", MuteFade.label(10)); assertEquals("0.0\u00A0s", MuteFade.label(0))
    }
}
