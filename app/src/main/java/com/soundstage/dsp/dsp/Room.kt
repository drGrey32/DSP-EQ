package com.soundstage.dsp.dsp

import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * The room effect (DESIGN.md 10.41): presets for the Android insert environmental reverb on the media output. The head unit's
 * reverb is the NXP one in `libreverbwrapper.so` (`docs/evidence/state/dumpsys_audio_flinger.txt`). In its insert form it adds
 * the echo to the music at full level. It uses the room and reverb levels (one echo level), the room high-frequency level (a
 * low-pass on the echo), the decay time (at most 7 s), the decay high-frequency ratio, the diffusion and the density (the room
 * size). It does not use the reflections level, the reflections delay or the reverb delay: the app sends them for other
 * reverbs, and on this head unit no option has a separate first echo.
 *
 * [reverbMb] is the echo level at Amount 100 % (millibel; the reverb mixes room + reverb − 2000 mB, so 0 mB room and 1800 mB
 * reverb is 80 % echo level). [headroomDb] is how much the app lowers the music at Amount 100 %, so that the music and the echo
 * together do not clip (a first guess, DESIGN.md 10.41).
 */
enum class Room(val key: String, val label: String, val sound: String, val decayMs: Int, val decayHfRatio: Int, val roomHfMb: Int,
                val reverbMb: Int, val diffusion: Int, val density: Int, val reflDelayMs: Int, val reverbDelayMs: Int, val headroomDb: Double) {
    OFF("off", "Off", "", 0, 0, 0, 0, 0, 0, 0, 0, 0.0),
    /** A treated control room: almost no echo, no early echoes, bright. */
    STUDIO("studio", "Studio", "Dry and exact, as a control room", 250, 1000, -200, 800, 1000, 150, 0, 5, 1.0),
    /** A living room with soft furniture: short, smooth, a little dark. */
    HOME("home", "Home theatre", "A living room, a little wider and softer", 600, 700, -600, 1200, 1000, 400, 10, 15, 2.0),
    /** A small live venue: dense, warm, the treble dies first. */
    CLUB("club", "Club", "A small live venue, warm and thick", 1200, 500, -1000, 1400, 900, 550, 15, 25, 3.0),
    /** A large hall: a long, smooth tail. */
    HALL("hall", "Concert hall", "A large hall with a long, smooth tail", 2200, 800, -500, 1600, 1000, 900, 25, 40, 4.0),
    /** An open stadium from the centre seats: the largest room, a dark tail, low diffusion for separate echoes. */
    STADIUM("stadium", "Stadium", "A live show from the centre seats", 3000, 400, -1500, 1800, 300, 1000, 200, 100, 5.0);

    companion object {
        fun of(key: String?): Room = entries.firstOrNull { it.key == key } ?: OFF
        const val AMOUNT_MIN = 10; const val AMOUNT_MAX = 100; const val SIZE_MIN = 50; const val SIZE_MAX = 150
        /** The decay limit of the head unit's reverb (LVREV_MAX_T60). */
        const val MAX_DECAY_MS = 7000
    }
}

/** The values for the reverb, in the units of `android.media.audiofx.EnvironmentalReverb`. */
data class RoomParams(val roomLevel: Short, val roomHfLevel: Short, val decayMs: Int, val decayHfRatio: Short, val reflectionsLevel: Short,
                      val reflectionsDelayMs: Int, val reverbLevel: Short, val reverbDelayMs: Int, val diffusion: Short, val density: Short)

object RoomMath {
    /**
     * The reverb values for [room] at [amount] % (10–100: the echo level, −6 dB at 50 %) and [size] % (50–150: the decay, the
     * room size and the delays together). Null for Off.
     */
    fun params(room: Room, amount: Int, size: Int): RoomParams? {
        if (room == Room.OFF) return null
        val a = amount.coerceIn(Room.AMOUNT_MIN, Room.AMOUNT_MAX) / 100.0
        val k = size.coerceIn(Room.SIZE_MIN, Room.SIZE_MAX) / 100.0
        val rev = (room.reverbMb + 2000 * log10(a)).roundToInt().coerceIn(-9000, 2000)
        return RoomParams(roomLevel = 0, roomHfLevel = room.roomHfMb.toShort(),
            decayMs = (room.decayMs * k).roundToInt().coerceIn(100, Room.MAX_DECAY_MS), decayHfRatio = room.decayHfRatio.toShort(),
            reflectionsLevel = 0, reflectionsDelayMs = (room.reflDelayMs * k).roundToInt().coerceIn(0, 300),
            reverbLevel = rev.toShort(), reverbDelayMs = (room.reverbDelayMs * k).roundToInt().coerceIn(0, 100),
            diffusion = room.diffusion.toShort(), density = (room.density * k).roundToInt().coerceIn(0, 1000).toShort())
    }

    /** How much the app lowers the music for [room] at [amount] %, in 0.5 dB steps (0 for Off). */
    fun headroomDb(room: Room, amount: Int): Double =
        Math.round(room.headroomDb * amount.coerceIn(Room.AMOUNT_MIN, Room.AMOUNT_MAX) / 100.0 * 2) / 2.0
}
