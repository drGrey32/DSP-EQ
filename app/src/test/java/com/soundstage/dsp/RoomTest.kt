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
        // Amount 50 % is the echo 6 dB lower than at 100 %
        assertEquals(-602, RoomMath.params(Room.HALL, 50, 100)!!.reverbLevel - RoomMath.params(Room.HALL, 100, 100)!!.reverbLevel)
        // Size 150 % makes the decay 1.5 times as long
        assertEquals(3300, RoomMath.params(Room.HALL, 100, 150)!!.decayMs)
    }

    @Test fun theMusicIsLoweredInHalfDecibelSteps() {
        assertEquals(2.5, RoomMath.headroomDb(Room.STADIUM, 50), 0.0)
        assertEquals(5.0, RoomMath.headroomDb(Room.STADIUM, 100), 0.0)
        assertEquals(0.5, RoomMath.headroomDb(Room.STUDIO, 50), 0.0)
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
