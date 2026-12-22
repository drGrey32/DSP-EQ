package com.soundstage.dsp

import com.soundstage.dsp.dsp.Room
import com.soundstage.dsp.dsp.RoomMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** DESIGN.md 10.41: the room effect presets, their values for the head unit's reverb, and the way the app reaches it. */
class RoomTest {
    private fun src(path: String) = File("src/main/java/com/soundstage/dsp/$path").readText()

    @Test fun sixOptionsInTheOwnersOrder() {
        assertEquals(listOf("Off", "Studio", "Home theatre", "Club", "Concert hall", "Stadium"), Room.entries.map { it.label })
        assertEquals(Room.OFF, Room.of("unknown")); assertEquals(Room.OFF, Room.of(null)); assertEquals(Room.STADIUM, Room.of("stadium"))
        Room.entries.drop(1).forEach { assertTrue("${it.label} has a sound description", it.sound.isNotBlank()) }
    }

    @Test fun offSendsNothing() { assertNull(RoomMath.params(Room.OFF, 100, 100)); assertEquals(0.0, RoomMath.headroomDb(Room.OFF, 100), 0.0) }

    @Test fun eachRoomIsLargerAndLongerThanTheOneBefore() {
        val rooms = Room.entries.drop(1).map { RoomMath.params(it, 100, 100)!! }
        rooms.zipWithNext().forEach { (a, b) -> assertTrue(b.decayMs > a.decayMs); assertTrue(b.density >= a.density); assertTrue(b.reverbLevel > a.reverbLevel) }
    }

    /** Owner 2026-12-22: Studio clean and tight; Stadium from the centre seats (dark, separate echoes, the largest room). */
    @Test fun studioIsDryAndStadiumIsLargeDarkAndGrainy() {
        val st = RoomMath.params(Room.STUDIO, 100, 100)!!; val sd = RoomMath.params(Room.STADIUM, 100, 100)!!
        assertTrue(st.decayMs <= 300); assertEquals(0, st.reflectionsDelayMs)
        assertEquals(1000.toShort(), sd.density); assertTrue(sd.diffusion < 500); assertTrue(sd.roomHfLevel < st.roomHfLevel); assertTrue(sd.decayHfRatio < st.decayHfRatio)
    }

    @Test fun amountAndSizeStayInsideTheReverbRanges() {
        for (r in Room.entries.drop(1)) for (a in listOf(-5, 10, 50, 100, 400)) for (k in listOf(0, 50, 100, 150, 900)) {
            val p = RoomMath.params(r, a, k)!!
            assertTrue(p.decayMs in 100..Room.MAX_DECAY_MS); assertTrue(p.reverbLevel in -9000..2000); assertTrue(p.density in 0..1000)
            assertTrue(p.reflectionsDelayMs in 0..300); assertTrue(p.reverbDelayMs in 0..100)
        }
        // Amount 50 % is the echo 6 dB lower than at 100 %, by the reverb's own formula: the share L gives L / (1 + L)²
        fun echo(mb: Short): Double { val l = Math.pow(10.0, (mb - 2000) / 2000.0); return 20 * Math.log10(l / ((1 + l) * (1 + l)) / 0.25) }
        for (r in Room.entries.drop(1)) { assertEquals(r.echoDb, echo(RoomMath.params(r, 100, 100)!!.reverbLevel), 0.1); assertEquals(r.echoDb - 6.02, echo(RoomMath.params(r, 50, 100)!!.reverbLevel), 0.1) }
        // Size 150 % makes the decay 1.5 times as long
        assertEquals(3900, RoomMath.params(Room.HALL, 100, 150)!!.decayMs)
    }

    @Test fun theMusicIsLoweredInHalfDecibelSteps() {
        for (r in Room.entries.drop(1)) for (a in listOf(10, 50, 100)) { val h = RoomMath.headroomDb(r, a); assertEquals(h, Math.round(h * 2) / 2.0, 0.0); assertTrue("$r $a: $h", h in 1.0..9.0) }
    }

    /** Owner 2026-12-22: "the room presets barely sound different". Each pair differs by 3 dB or more in some octave, also at Amount 50 %. */
    @Test fun eachRoomHasItsOwnTone() {
        val hz = listOf(60.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0)
        val rooms = Room.entries
        for (a in rooms.indices) for (b in a + 1 until rooms.size) {
            // the ear hears the shape, not the level: the mean is taken off
            fun shape(r: Room, amt: Int) = hz.map { RoomMath.toneDb(r, amt, it) }.let { l -> l.map { it - l.average() } }
            fun apart(amt: Int) = shape(rooms[a], amt).zip(shape(rooms[b], amt)).maxOf { (x, y) -> Math.abs(x - y) }
            assertTrue("${rooms[a]} and ${rooms[b]}: ${apart(100)} dB", apart(100) >= 3.0); assertTrue("at 50 %: ${apart(50)}", apart(50) >= 1.5)
        }
        assertEquals("half the tone at half the amount", RoomMath.toneDb(Room.CLUB, 100, 60.0) / 2, RoomMath.toneDb(Room.CLUB, 50, 60.0), 1e-9)
        assertTrue("air takes the treble in a stadium", RoomMath.toneDb(Room.STADIUM, 100, 8000.0) < -5)
    }

    /** Owner 2026-12-22: "Some frequencies volume is constantly adjusting": a room must never push the music into the limiter. */
    @Test fun noRoomWorksTheLimiter() {
        for (r in Room.entries.drop(1)) for (a in 10..100 step 10) { val h = RoomMath.headroomDb(r, a)
            for (i in 0..300) { val f = 20 * Math.pow(1000.0, i / 300.0); val g = RoomMath.toneDb(r, a, f) - h
                assertTrue("$r $a % at $f Hz: $g dB, the limiter starts at -1 dB", g <= -0.99) } }
        assertTrue("the owner's Limiter switch decides, not the room", src("state/Controller.kt").contains("Limiter(true, fx.limiter, 0"))
    }

    /** Session 0 with no named implementation gives the auxiliary reverb, which changes nothing: the insert one is named. */
    @Test fun theInsertReverbIsNamedAndARefusalIsShown() {
        val fx = src("audio/RoomEffect.kt")
        assertTrue(fx.contains("c7a511a0-a3bb-11df-860e-0002a5d5c51b"))
        assertTrue(fx.contains("getConstructor(UUID::class.java, UUID::class.java"))
        val c = src("state/Controller.kt")
        assertTrue(c.contains("roomAvailable = false"))
        assertTrue("the music is lowered while a room is on", c.contains("setInputGainAllChannelsTo(-headroomDb"))
        val ui = src("ui/AutoFxScreens.kt")
        assertTrue(ui.contains("The room effect does nothing on this head unit: Android refused it on the output."))
        assertTrue(ui.contains("Only on Android apps and CarPlay, with navigation prompts and Siri."))
    }
}
