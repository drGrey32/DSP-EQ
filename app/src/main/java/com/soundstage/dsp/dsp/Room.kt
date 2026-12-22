package com.soundstage.dsp.dsp

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The room effect (DESIGN.md 10.41, 10.47): for each room an echo from the Android insert environmental reverb and a tone from the
 * equalizer of DynamicsProcessing, both on the media output. The echo alone cannot tell the rooms apart: the head unit's reverb (NXP,
 * AOSP `EffectReverb.cpp` and `LVREV_ApplyNewSettings.cpp`) has no first echoes and no pre-delay, and it corrects its own level, so
 * its loudest echo is only 4 times its echo at a tenth of the setting. The tone is what a room does to the sound on its way: air
 * takes the treble in a large one, a small full one keeps the bass.
 *
 * [echoDb] is the echo at Amount 100 % against the loudest that the reverb gives; [tone] the bands at Amount 100 %; [headroomDb] how
 * much the app lowers the music for the echo, so that both together do not clip (guessed).
 */
enum class Room(val key: String, val label: String, val sound: String, val decayMs: Int, val decayHfRatio: Int, val roomHfMb: Int,
                val echoDb: Double, val diffusion: Int, val density: Int, val reflDelayMs: Int, val reverbDelayMs: Int, val headroomDb: Double, val tone: List<Band> = emptyList()) {
    OFF("off", "Off", "", 0, 0, 0, 0.0, 0, 0, 0, 0, 0.0),
    /** A treated control room: almost no echo; less of the low middle that makes a car boom, more detail. */
    STUDIO("studio", "Studio", "Dry and exact, as a control room", 200, 1000, -100, -14.0, 1000, 100, 0, 5, 0.5,
        listOf(Band(BandType.BELL, 220.0, -4.0, 0.7), Band(BandType.HIGH_SHELF, 5000.0, 3.0, 0.7))),
    /** A living room with a subwoofer and soft furniture. */
    HOME("home", "Home theatre", "A living room with deep bass, soft", 500, 700, -300, -7.0, 1000, 350, 10, 15, 1.5,
        listOf(Band(BandType.LOW_SHELF, 90.0, 4.5, 0.7), Band(BandType.BELL, 1500.0, -1.5, 0.7), Band(BandType.HIGH_SHELF, 6000.0, -4.0, 0.7))),
    /** A small live venue: the loud, thick bass of the stacks, the middle behind it. */
    CLUB("club", "Club", "A small live venue, warm and thick", 1000, 500, -400, -4.0, 900, 550, 15, 25, 2.5,
        listOf(Band(BandType.LOW_SHELF, 110.0, 6.0, 0.7), Band(BandType.BELL, 700.0, -6.0, 0.7), Band(BandType.HIGH_SHELF, 8000.0, -3.0, 0.7))),
    /** A large hall: a long, smooth tail; no bass boost, warm in the middle. */
    HALL("hall", "Concert hall", "A large hall with a long, smooth tail", 2600, 800, -200, -1.0, 1000, 900, 25, 40, 3.5,
        listOf(Band(BandType.LOW_SHELF, 90.0, -4.0, 0.7), Band(BandType.BELL, 400.0, 3.0, 0.6), Band(BandType.HIGH_SHELF, 4500.0, -4.0, 0.7))),
    /** An open stadium from the centre seats: the largest room with separate echoes, far away: big bass, the treble lost in the air. */
    STADIUM("stadium", "Stadium", "A live show from the centre seats", 5000, 500, -600, 0.0, 100, 1000, 200, 100, 4.0,
        listOf(Band(BandType.BELL, 85.0, 4.0, 0.7), Band(BandType.BELL, 350.0, -3.0, 0.8), Band(BandType.HIGH_SHELF, 3000.0, -8.0, 0.6)));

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
     * The reverb level (millibel) that gives an echo [db] under the loudest one. The reverb turns the level into a share L of 0 to 1 and
     * gives the echo L / (1 + L)², which is flat near 1: without this, Amount 50 % was only 2 dB under 100 % for Stadium.
     */
    fun levelMb(db: Double): Int {
        val x = 0.25 * 10.0.pow(db.coerceAtMost(0.0) / 20)
        val l = if (x >= 0.25) 1.0 else (1 - 2 * x - sqrt(1 - 4 * x)) / (2 * x)
        return (2000 + 2000 * log10(l)).roundToInt().coerceIn(-2000, 2000)
    }

    /** The tone of [room] at [amount] % and [hz], dB. */
    fun toneDb(room: Room, amount: Int, hz: Double): Double =
        if (room == Room.OFF) 0.0 else Eq.curveDb(room.tone, hz) * amount.coerceIn(Room.AMOUNT_MIN, Room.AMOUNT_MAX) / 100.0

    /**
     * The reverb values for [room] at [amount] % (10–100: the echo level, −6 dB at 50 %) and [size] % (50–150: the decay, the
     * room size and the delays together). Null for Off.
     */
    fun params(room: Room, amount: Int, size: Int): RoomParams? {
        if (room == Room.OFF) return null
        val a = amount.coerceIn(Room.AMOUNT_MIN, Room.AMOUNT_MAX) / 100.0
        val k = size.coerceIn(Room.SIZE_MIN, Room.SIZE_MAX) / 100.0
        val rev = levelMb(room.echoDb + 20 * log10(a))
        return RoomParams(roomLevel = 0, roomHfLevel = room.roomHfMb.toShort(),
            decayMs = (room.decayMs * k).roundToInt().coerceIn(100, Room.MAX_DECAY_MS), decayHfRatio = room.decayHfRatio.toShort(),
            reflectionsLevel = 0, reflectionsDelayMs = (room.reflDelayMs * k).roundToInt().coerceIn(0, 300),
            reverbLevel = rev.toShort(), reverbDelayMs = (room.reverbDelayMs * k).roundToInt().coerceIn(0, 100),
            diffusion = room.diffusion.toShort(), density = (room.density * k).roundToInt().coerceIn(0, 1000).toShort())
    }

    /**
     * How much the app lowers the music for [room] at [amount] %, in 0.5 dB steps (0 for Off): all of the largest boost of the tone, and
     * the room for the echo (1 dB at least). So a room never pushes the music into the limiter: that one lowers every frequency at
     * each bass hit, and the music pumps (0.4.7; DESIGN.md 10.48).
     */
    fun headroomDb(room: Room, amount: Int): Double { if (room == Room.OFF) return 0.0
        val a = amount.coerceIn(Room.AMOUNT_MIN, Room.AMOUNT_MAX)
        val boost = (0..240).maxOf { toneDb(room, a, 20 * 1000.0.pow(it / 240.0)) }.coerceAtLeast(0.0)
        return Math.ceil((maxOf(1.0, room.headroomDb * a / 100.0) + boost) * 2) / 2.0 }
}
