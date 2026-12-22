package com.soundstage.dsp.state

import com.soundstage.dsp.audio.SpectrumKind
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.dsp.Band

/**
 * The 5 sections of the sidebar, in the owner's fixed order (DESIGN.md 10.29.2; COMP-67: by how often they are used, never
 * reordered by use).
 */
enum class Screen(val title: String) { EQ("EQ"), PRESETS("Presets"), SOUND("Sound"), SPEAKERS("Speakers"), SETTINGS("Settings");
    companion object {
        /**
         * The section stored by an older version (STATE-24): Tune and Auto-tune are EQ now (Auto-tune is a sheet on EQ),
         * Loudness is Sound, Car setup is Settings; anything else is EQ.
         */
        fun fromStored(name: String?): Screen = when (name) { "TUNE", "AUTO" -> EQ; "FX" -> SOUND; "SYSTEM" -> SETTINGS
            else -> entries.firstOrNull { it.name == name } ?: EQ }
    }
}
/** The iPadOS page sheets (DESIGN.md 10.29.4): Auto-tune on EQ, the system check in Settings, the volume check in Sound. */
enum class Sheet(val title: String) { AUTO("Auto-tune"), SYSTEM_CHECK("System check"), VOLUME_CHECK("Volume check"), ROAD_NOISE("Measure road noise"), RATTLE("Rattle check") }
/** The rows that open more rows (DESIGN.md 10.43): the passive filter and the diagnostics; the open state of each is kept. */
object Adv { const val SPEAKERS = "speakers"; const val HEAD_UNIT = "headunit" }
enum class Ab { A, B, BYPASS }
enum class ThemeMode { AUTO, NIGHT, DAY }

/** What the start view shows (journeys J1 and J9). READY means the main screens. */
sealed class Start {
    /** [service]: the head-unit service is connected; [chip]: the sound chip reported its id (DATA-12). */
    data class Reading(val bands: Int, val of: Int = 16, val service: Boolean = false, val chip: Boolean = false) : Start()
    /** The head-unit EQ was read: [bands] is the real count (32 in front/rear mode; DATA-15). */
    data class Read(val bands: Int = 16) : Start()
    object NoService : Start()
    data class OtherChip(val id: Int) : Start()
    object NoReply : Start()
    /** The head-unit service did not connect in 10 s (J1): the view says so, with Try again. */
    object NoConnect : Start()
    /** [chipWritable] is not kept here: the view reads the probe as it goes (J9, TELL-67). */
    data class Updated(val from: String, val to: String, val tuneName: String) : Start()
    object Ready : Start()
}

/** HK amp values as the amp reports them; −1 = not read yet. Volume 0..63, the others 1..19 (10 = centre or 0). */
data class HkAmp(val present: Boolean = false, val vol: Int = -1, val fade: Int = -1, val bal: Int = -1,
                 val bass: Int = -1, val mid: Int = -1, val treble: Int = -1) {
    val known get() = present && vol >= 0
    val allKnown get() = present && vol >= 0 && fade >= 1 && bal >= 1 && bass >= 1 && mid >= 1 && treble >= 1
    /** The value of one item (Syu.HK_ITEM_*), −1 when not read. */
    fun item(i: Int) = when (i) { 2 -> vol; 3 -> fade; 4 -> bal; 5 -> bass; 7 -> mid; else -> treble }
    fun itemKnown(i: Int) = present && if (i == 2) vol >= 0 else item(i) >= 1
}

/**
 * Speaker settings. Values from the chip are null or −1 until the service reports them, and the screen shows "Not read"
 * with its steppers off until then. [hpfFront]/[hpfRear] are the Speakers high-pass (the base); a Low cut band on Tune
 * can raise the effective value ([lowCutHz]).
 */
/** [distEntered]: the owner changed a distance; until then 95 and 136 cm are example values (DATA-10, DATA-41). */
data class SpeakerState(val surround: Boolean? = null, val seatDriver: Boolean = false, val distL: Int = 95, val distR: Int = 136, val distEntered: Boolean = false,
                        val hpfFront: Int = -1, val hpfRear: Int = -1, val subOn: Boolean? = null, val subLevel: Int = -1,
                        val subLpf: Int = -1, val subHpf: Int = -1, val delays: Map<Int, Int> = emptyMap(), val lowCutHz: Int? = null) {
    /** Delay in 0.08 ms steps for the left and right speakers (only the nearer side waits, driver seat only). */
    fun delaySteps(): Pair<Int, Int> {
        if (!seatDriver) return 0 to 0
        val ms = (distR - distL) / 34300.0 * 1000
        val raw = (kotlin.math.abs(ms) / 0.08).let { Math.round(it).toInt() }.coerceAtMost(100)
        return if (ms > 0) raw to 0 else 0 to raw
    }
}

/**
 * Processing. [chipLoudness], bass enhance and the stock speed volume are what the chip reports: null or −1 until then,
 * shown as "Not read" with the controls off (audit P1, P5). [loudMode] is the owner's choice; "app" means the app's own
 * loudness bands with the chip loudness off.
 */
data class FxState(val chipLoudness: Boolean? = null, val loudMode: String = "chip", val loudAmt: Int = 60, val refVol: Int = 30,
                   val p2bOn: Boolean? = null, val p2bGainF: Int = -1, val p2bGainR: Int = -1, val p2bFreq: Int = -1,
                   val speedVol: Int = -1, val limiter: Boolean = true, val compressor: Boolean = false, val exactMedia: Boolean = true,
                   val effectsAvailable: Boolean? = null,
                   /** DESIGN.md 10.41: the room effect, its amount and size (%), and whether Android allows it (null: not tried). */
                   val room: String = "off", val roomAmt: Int = 100, val roomSize: Int = 100, val roomAvailable: Boolean? = null,
                   val roadOn: Boolean = false, val roadAmt: Int = 50, val roadMax: Int = 6, val speedKmh: Double? = null, val speedNote: String? = null) {
    /** Bass boost below about 120 Hz for the road noise at this speed (+6 dB per doubling of speed above 30 km/h, scaled). */
    fun roadBoost(): Double { val v = speedKmh ?: return 0.0; if (!roadOn || v <= 30) return 0.0
        return minOf(roadMax.toDouble(), 20 * kotlin.math.log10(v / 30) * roadAmt / 100.0) }
    /** The low shelf that road noise adds now (120 Hz, Q 0.7, gain in 0.5 dB steps), or null below 0.5 dB (DESIGN.md 10.35). */
    fun roadBand(): com.soundstage.dsp.dsp.Band? { val g = roadBoost(); if (g < 0.5) return null
        return com.soundstage.dsp.dsp.Band(com.soundstage.dsp.dsp.BandType.LOW_SHELF, 120.0, Math.round(g * 2) / 2.0, 0.7) }
}

/** [media]: the Android media stream (value to maximum), read when Processing opens; −1 until then. */
data class VolumeState(val huVol: Int = -1, val offsetUi: Int = -1, val media: Pair<Int, Int> = -1 to 0)

/** One row of a check list: label and a status mark with its word. */
data class CheckRow(val label: String, val value: String, val mark: Mark)
enum class Mark { OK, CAUTION, DANGER, WAIT, NONE }

/** [applied] is true only when the head unit echoes the new offset; [sending] until then (audit P13). */
/**
 * The progress of a long check (STATE-05): [step] is the step running now (1..[of]), [startedAt] the start time (ms),
 * [expectS] the expected seconds of each step. The time left is the expected time of the steps still to run, scaled by
 * how fast the steps so far ran; shown in whole minutes only.
 */
data class Progress(val step: Int, val of: Int, val startedAt: Long, val expectS: List<Int> = List(of) { 10 }) {
    val done get() = (step - 1).coerceIn(0, of)
    /** 0..1 for the progress bar: the steps done. */
    val fraction get() = done.toFloat() / of
    fun minutesLeft(now: Long): Int {
        val doneS = expectS.take(done).sum(); val leftS = expectS.drop(done).sum()
        val scale = if (done > 0 && doneS > 0) ((now - startedAt) / 1000.0 / doneS).coerceIn(0.5, 3.0) else 1.0
        return (leftS * scale / 60).roundToIntSafe()
    }
    private fun Double.roundToIntSafe() = if (isNaN()) 0 else Math.round(this).toInt()
}

/** How often warning [id] (DESIGN.md 10.10, W01…W30) was shown, heeded (the user changed something) and overridden (STATE-50). */
data class WarnCount(val shown: Int = 0, val accepted: Int = 0, val overridden: Int = 0)

/** [progress]: "Step n of 8" and the time left while the check runs (STATE-05). */
/**
 * Road-noise measurement (DESIGN.md 10.35): the bass level in dB (20–200 Hz) at each speed of [com.soundstage.dsp.audio.RoadMeasure.SPEEDS],
 * null when not recorded; the speed that records now and its seconds left; an error in words.
 */
/**
 * Road-noise measurement (DESIGN.md 10.37): per speed range the bass level once full ([levels]), the steady seconds so far
 * ([secs]) and their mean speed ([speeds]); [recording]: the range of the speed now while it adds seconds.
 */
data class RoadMeas(val running: Boolean = false, val levels: List<Double?> = List(5) { null }, val secs: List<Int> = List(5) { 0 },
                    val speeds: List<Double?> = List(5) { null }, val recording: Int? = null, val error: String? = null) {
    val count get() = levels.count { it != null }
    /** Rise per doubling of speed, or null with fewer than 3 full ranges. */
    val slope get() = com.soundstage.dsp.audio.RoadMeasure.slope(levels, speeds)
}

/**
 * The rattle check (DESIGN.md 10.45): [found] the frequencies, the strongest first (null: not run), measured at the head-unit volume
 * [vol] at the time [at]; [testVol] the volume for the next run (−1: not known yet); [tone] the frequency that plays now.
 */
data class RattleCheck(val running: Boolean = false, val progress: Progress? = null, val found: List<Double>? = null, val vol: Int = 0, val at: Long = 0L,
                       val testVol: Int = -1, val tone: Double? = null, val error: String? = null,
                       /** What a steady tone at a frequency of [found] showed (DESIGN.md 10.46): clipping, or not sure; a rattle has no entry. */
                       val kinds: Map<Double, com.soundstage.dsp.audio.Buzz> = emptyMap()) {
    /** The number of rattles: all but the ones that are probably clipping. */
    val rattles get() = found?.count { kinds[it] != com.soundstage.dsp.audio.Buzz.REGULAR } ?: 0
    fun save() = found?.let { l -> "$vol|$at|${l.joinToString(",") { f -> "$f" + (kinds[f]?.let { ":$it" } ?: "") }}" }
    companion object {
        fun load(s: String?): RattleCheck = runCatching { s!!.split('|').let { p -> val l = p[2].split(',').filter { it.isNotEmpty() }.map { it.split(':') }
            RattleCheck(vol = p[0].toInt(), at = p[1].toLong(), found = l.map { it[0].toDouble() },
                kinds = l.filter { it.size > 1 }.associate { it[0].toDouble() to com.soundstage.dsp.audio.Buzz.valueOf(it[1]) }) } }.getOrDefault(RattleCheck())
    }
}

data class VolumeCheck(val running: Boolean = false, val rows: List<CheckRow> = emptyList(), val done: Boolean = false, val progress: Progress? = null,
                       /** DESIGN.md 10.46: the tone (Hz) at which something rattles above [measuredTo], so clipping cannot be seen; [maybeRattle]: a clip that can also be a rattle. */
                       val rattleHz: Double? = null, val maybeRattle: Boolean = false,
                       val clipAbove: Int? = null, val sugOffset: Int? = null, val sugHk: Int? = null,
                       val applied: Boolean = false, val sending: Boolean = false, val sendFailed: Boolean = false, val restoring: Boolean = false, val before: Pair<Int, Int>? = null, val beforeAt: Long = 0L, val error: String? = null,
                       /** DESIGN.md 10.34: the highest volume measured without clipping; the volumes too noisy to measure; the volume at which the microphone overloads; the distortion rose slowly (guessed: speakers or microphone); the second tone and whether it is the largest EQ boost. */
                       val measuredTo: Int? = null, val noisy: List<Int> = emptyList(), val micOverAt: Int? = null, val slow: Boolean = false,
                       val tone2: Double? = null, val tone2Eq: Boolean = false,
                       /**
                        * DESIGN.md 10.37, the stage that clips (HK amp only): [stage] AMP or HU after the test; [stageRows] its rows; [hkLow] the
                        * amp volume of the first test; [sugHk] the amp volume that played volume 36 clean (measured); [hkApplied] after Apply.
                        */
                       val stage: ClipStage? = null, val stageRows: List<CheckRow> = emptyList(), val hkLow: Int? = null, val hkApplied: Boolean = false) {
    /** The first volume that clipped (the step after [clipAbove]), or null. */
    fun clipAt(): Int? = clipAbove?.let { a -> com.soundstage.dsp.state.Controller.VOLS.firstOrNull { it > a } }
}

/** The stage that clips first (DESIGN.md 10.37). */
enum class ClipStage { AMP, HU }

/**
 * Auto-tune. Step 1 is the microphone only; the target curve and the calibration file are chosen on the Review step (A11Y-32):
 * [setTarget] and the calibration functions solve the result again from [raw]. [measuredAt]: when the positions were
 * measured (0 = not known, a result from before 0.1.7; TELL-28).
 */
data class AutoTune(val step: Int = 0, val usbMic: Boolean = true, val usbPresent: Boolean = false, val calibrationName: String? = null,
                    val target: String = "ref", val noise: Boolean = false, val levelPct: Int = -1, val positionsDone: Int = 0,
                    val measuring: Boolean = false, val paused: String? = null, val waitingNext: Boolean = false,
                    val freqs: DoubleArray? = null, val measured: DoubleArray? = null, val result: List<Band>? = null,
                    val errBefore: Double = 0.0, val errAfter: Double = 0.0, val error: String? = null,
                    /** The level caution: 1 too loud, −1 too quiet, 0 none; with a hold time and a margin (CALM-08). */
                    val levelCaution: Int = 0,
                    /** The average measurement before the microphone calibration (dB per column of [freqs]). */
                    val raw: DoubleArray? = null,
                    val measuredAt: Long = 0L,
                    /** The 1 s level check of the head-unit microphone: null not checked; true silent (DESIGN.md 10.24). */
                    val intSilent: Boolean? = null, val intCheckedAt: Long = 0L,
                    /** The level has been inside 55–77 % once since the test sound started: Measure is on. */
                    val levelOk: Boolean = false,
                    /** The name the result was saved as (J4): Review says "Saved as “name”" until a new measurement starts. */
                    val savedAs: String? = null,
                    /** A measurement that a rail tap or Back stopped (J4): said on return, with the positions kept. */
                    val stopNote: String? = null,
                    /** DESIGN.md 10.42: what the measurement shows of its own uncertainty, how much the positions differ, and the calibration with it (dB per column). */
                    val sigma0: DoubleArray? = null, val place: DoubleArray? = null, val sigma: DoubleArray? = null,
                    /** What the new EQ changed, measured at one place (dB per column); null: the error after is a prediction. */
                    val effect: DoubleArray? = null, val verifying: Boolean = false, /** A new microphone is checked before position 1. */ val checking: Boolean = false, val verifyNote: String? = null,
                    /** Right arrival after the left (ms) at the first position, and left level over right (dB). */
                    val rightLateMs: Double? = null, val leftLouderDb: Double? = null,
                    /** [rightLateMs] without the delays that were on: the car itself. */ val lateOwnMs: Double? = null, val delaySet: Boolean = false,
                    /** The steadiness of the last position: its mark and words; null: nothing to say. */
                    val quality: Pair<Mark, String>? = null,
                    /** The calibration belongs to another microphone: it is not used (10.42). */
                    val calibrationOther: String? = null) {
    /** The calibration file in use: only with the USB microphone that it belongs to (10.42). */
    val calUsed get() = calibrationName?.takeIf { usbMic && calibrationOther == null }
    /** The error after was measured with the EQ on (10.42). */
    val verified get() = effect != null
    /** The range in which the result corrects, or null for a result from before 0.4.0. */
    val trusted: IntRange? get() = sigma?.let { s -> freqs?.let { com.soundstage.dsp.audio.Trust.range(it, s) } }
    /** No microphone that can measure: USB chosen and not connected, or the head-unit microphone chosen and silent. */
    val micDead get() = if (usbMic) !usbPresent else intSilent == true
    /** The USB microphone is chosen and connected. */
    val usbReady get() = usbMic && usbPresent
}

/**
 * The microphone check (DESIGN.md 10.30.1): the facts of the input and, after a run, the measured values. [at]: when it
 * ran (0: not run). The rows, marks and the verdict come from [com.soundstage.dsp.audio.MicMath].
 */
data class MicCheckResult(val product: String, val rates: List<Int>, val channels: List<Int>, val unprocessed: Boolean,
                          val noiseDbfs: Double, val gapDb: Double, val peakDbfs: Double, val spreadDb: Double, val calibration: String?, val at: Long,
                          /** DESIGN.md 10.42: 20 dB down as the microphone reads it, the largest error of a band; null: not over the noise. */
                          val stepDb: Double? = null, val stepErr: Double? = null, val loHz: Double = 0.0, val hiHz: Double = 0.0, val thd: Double = 0.0,
                          /** The trusted range (Hz) with the calibration at that time; 0: none. */
                          val trustLo: Double = 0.0, val trustHi: Double = 0.0) {
    val rows get() = com.soundstage.dsp.audio.MicMath.factRows(product, rates, channels, unprocessed) + tests(calibration)
    fun tests(cal: String?) = com.soundstage.dsp.audio.MicMath.testRows(noiseDbfs, gapDb, peakDbfs, spreadDb, stepDb, stepErr, loHz, hiHz, thd, cal)
    val verdict get() = com.soundstage.dsp.audio.MicMath.verdict(rows, trustLo, trustHi)
}

/** The facts of the chosen input, read when the check page opens (DESIGN.md 10.30.1). */
data class MicFacts(val product: String, val rates: List<Int>, val channels: List<Int>, val unprocessed: Boolean)

/** The check page: its facts, the run ([progress] while it runs) and the last result, kept over a restart. */
data class MicCheckState(val facts: MicFacts? = null, val running: Boolean = false, val progress: Progress? = null, val result: MicCheckResult? = null,
                         val error: String? = null)

/**
 * The calibration maker (DESIGN.md 10.30.2): [step] 0 reference, 1 your microphone, 2 result; the two averaged spectra and their
 * noise; the reference calibration file ([refFile], [refText]); the result curve and its valid range ([lo]..[hi] column
 * indexes, −1 when none); [caution] a same-microphone warning; [savedName] after Save. Kept over a restart.
 */
data class CalMaker(val step: Int = 0, val freqs: DoubleArray? = null, val ref: DoubleArray? = null, val refNoise: DoubleArray? = null, val refInput: String? = null,
                    val refFile: String? = null, val refText: String? = null, val mine: DoubleArray? = null, val mineNoise: DoubleArray? = null, val mineInput: String? = null,
                    val result: DoubleArray? = null, val lo: Int = -1, val hi: Int = -1, val caution: String? = null, val measuring: Boolean = false,
                    val run: Int = 0, val error: String? = null, val savedName: String? = null,
                    /** DESIGN.md 10.42: the reference is a phone recording; the test sound was played for it; the uncertainty of the result. */
                    val phone: Boolean = false, val played: Boolean = false, val sigma: DoubleArray? = null,
                    /** The usable columns of the reference ([refLo]..[refHi]); −1: none. */
                    val refLo: Int = -1, val refHi: Int = -1)

/**
 * The level caution of the measurement level (CALM-08): it shows after 2 s outside 55–77 %, and ends after 1 s back inside
 * 57–75 %, so it does not flicker at a mark.
 */
class LevelWatch {
    private var outSince = -1L; private var inSince = -1L
    var shown = 0; private set
    fun feed(pct: Int, now: Long): Int {
        if (pct < 0) { outSince = -1; inSince = -1; shown = 0; return 0 }
        val dir = if (pct > 77) 1 else if (pct < 55) -1 else 0
        if (shown == 0) {
            if (dir == 0) outSince = -1 else { if (outSince < 0) outSince = now; if (now - outSince >= 2000) { shown = dir; inSince = -1 } }
        } else {
            if (pct in 57..75) { if (inSince < 0) inSince = now; if (now - inSince >= 1000) { shown = 0; outSince = -1 } }
            else { inSince = -1; if (dir != 0) shown = dir }
        }
        return shown
    }
}

/** The speaker places of Car setup, This car, and example models until the owner enters one (DATA-10; [UiState.modelEntered]). */
val SPEAKER_PLACES = listOf("front" to "Front doors", "dash" to "Dash", "rear" to "Rear doors", "sub" to "Sub")
val DEFAULT_MODELS = mapOf("front" to "JL Audio C1-650x", "dash" to "Kicker KSC270", "rear" to "JL Audio C1-650x", "sub" to "Harman Kardon, factory")

data class Toast(val text: String, val undo: (() -> Unit)?)

sealed class Dialog {
    data class Unsaved(val targetId: String) : Dialog()
    data class Rename(val id: String, val value: String) : Dialog()
    /** [srcId]: the preset to copy ("Save a copy", COPY-26); null: the auto-tune result ([bands]) or the preset in use. */
    data class SaveAs(val value: String, val bands: List<Band>? = null, val toB: Boolean = false, val thenLoad: String? = null, val srcId: String? = null) : Dialog()
    object VolumeCheckWarning : Dialog()
    object SystemCheckWarning : Dialog()
    /** An exact value for band [i]: 'f' Hz, 'g' dB, 'q' Q (COMP-27); 'L' and 'R' the left and right distance in cm (J5). */
    data class Number(val param: Char, val i: Int) : Dialog()
    data class Qr(val name: String, val json: String, val changed: Boolean = false) : Dialog()
    /** The speaker model at place [key] of [SPEAKER_PLACES] (DATA-10, TELL-12). */
    data class SpeakerModel(val key: String, val value: String) : Dialog()
}

data class UiState(
    val start: Start = Start.Reading(0),
    val linkLost: Boolean = false,
    /** When the link was lost (ms), for "Link lost 12 s ago" (STATE-18). */
    val linkLostAt: Long = 0L,
    val reducedMotion: Boolean = false,
    val motionSetting: String = "system",
    /** Presets deleted in this session, newest first, with Restore (A11Y-26, STATE-07). */
    val trash: List<Pair<Int, Preset>> = emptyList(),
    /** The microphone was refused this many times (PLAT-26). */
    val micRefusals: Int = 0,
    /** Android allows the microphone now (read when Auto-tune opens). */
    val micGranted: Boolean = false,
    /** Location was refused this many times (PLAT-26): after 2, the way is Android's app page. */
    val locRefusals: Int = 0,
    /** Android allows the location all the time: road noise keeps the GPS speed with the app closed (DESIGN.md 10.33). */
    val bgLocation: Boolean = true,
    /** Cabin light "Still" (COPY-30, A11Y-34): the light does not follow the music. Same value as [cabinStill]. */
    val calm: Boolean = false,
    val cabinStill: Boolean = false,
    /** Display, Contrast "More" (COL-19); [systemContrastHigh]: Android asks for high contrast (API 34+). */
    val contrastMore: Boolean = false,
    val systemContrastHigh: Boolean = false,
    /** Display, Text spacing: 0 Normal, 1 Wider, 2 Widest (A11Y-35, A11Y-15). */
    val textSpacing: Int = 0,
    /** Save failed this many times in a row: the header says "Not saved (2×)" (STATE-28). */
    val saveErrCount: Int = 0,
    /** The app came back from the background with A put back (J3): the header says so until Close or the next action. */
    val bgNote: Boolean = false,
    /** The direct chip access probe runs: "Checking" (J1, J9, TELL-67). */
    val probing: Boolean = false,
    /** "Try again" on a start view runs (at least 600 ms) and how many tries were made (J1). */
    val retrying: Boolean = false, val startTries: Int = 0,
    /** The head-unit software as stored: "Built 4 Dec 2026" and when the app saw it change (J9, STATE-20). */
    val software: String? = null, val softwareChangedAt: Long = 0L,
    /** The software now differs from the one stored at the last good read (J9): the start view says so. */
    val softwareChanged: Pair<String, String>? = null,
    /** When the app asked the HK amp for its values (J6): the wait shows its seconds, Read again after 5 s, the end at 15 s. */
    val hkAskAt: Long = 0L,
    /** HK amp items written and not read back yet (J6): "Sent, not confirmed". */
    val hkSent: Set<Int> = emptySet(),
    /** The notification permission (PLAT-26, NAV-26): "unasked", "allowed", "refused", "refused2". */
    val notif: String = "unasked",
    /** "Exported 5 presets to “…”" (Presets status line). */
    val exported: String? = null,
    /** Per place of [SPEAKER_PLACES]: the owner entered the model; until then the model is an example (TELL-12, DATA-10). */
    val modelEntered: Map<String, Boolean> = emptyMap(),
    /**
     * The amplifier the owner chose in This car (null: not chosen). The radio group shows [ampShown]: the choice, else HK
     * when the system check found the HK amp ([ampFound], caption "Found by the system check"), else nothing (COMP-30).
     * [amp] stays the value the logic uses (HK when nothing is chosen: the linked EQ is the safe case).
     */
    val ampChoice: String? = null,
    /** Band edits that Undo can take back in this session (STATE-07); [Controller.undoBand]. */
    val undoCount: Int = 0,
    /** Warning counts per ID, stored on this head unit only (STATE-50). */
    val warnings: Map<String, WarnCount> = emptyMap(),
    /** The spectrum is stopped by a phone call ("Paused during the call"); it starts again after the call. */
    val spectrumPaused: String? = null,
    /** When the spectrum was held (ms) and how many frames came in since (DATA-54). */
    val spectrumHeldAt: Long = 0L,
    val spectrumHidden: Int = 0,
    /** The system check progress while it runs (STATE-05). */
    val acousticProgress: Progress? = null,
    /** The speaker models of System, This car, as entered (DATA-10, TELL-12). */
    val speakerModels: Map<String, String> = DEFAULT_MODELS,
    val screen: Screen = Screen.EQ,
    /** The section a row or a button left for this one ("Open Settings"): Back returns to it (NAV-29, DESIGN.md 10.43). */
    val backTo: Screen? = null,
    val theme: ThemeMode = ThemeMode.AUTO,
    val lightsOn: Boolean = true,
    val driverRight: Boolean = false,
    val presets: List<Preset> = emptyList(),
    val activeId: String = "rec3",
    val savedBands: List<Band> = emptyList(),
    val bId: String? = null,
    val bHint: Boolean = false,
    /** The page sheet open now (Auto-tune, System check, Volume check), or none. */
    val sheet: Sheet? = null,
    /** The rows that are open ([Adv]); kept over a restart. */
    val advanced: Set<String> = emptySet(),
    /** Dynamic bands (loudness, road noise) left out because the 16 chip bands are full. */
    val dynamicDropped: Boolean = false,
    val ab: Ab = Ab.A,
    val linked: Boolean = true,
    val rear: Boolean = false,
    val bands: List<Band> = emptyList(),
    val bandsRear: List<Band> = emptyList(),
    val sel: Int = 0,
    val fine: Boolean = false,
    val exact: Boolean = true,
    val chipWritable: Boolean = false,
    val regs: RegState = RegState(),
    val chipError: Double = 0.0,
    /** Bands whose write the head unit did not echo: front bank index, or 1000 + rear bank index (audit T4). */
    val unconfirmed: Set<Int> = emptySet(),
    val spectrum: SpectrumKind = SpectrumKind.MEDIA,
    val spectrumNote: String? = null,
    /** No spectrum frame for 1 s: the trace is cleared and the well says so (audit T1). */
    val spectrumIdle: Boolean = false,
    /** The MediaProjection consent for the Media spectrum is in place. */
    val captureAllowed: Boolean = false,
    val speakers: SpeakerState = SpeakerState(),
    val hk: HkAmp = HkAmp(),
    val carProtocol: Int = -1,
    val volume: VolumeState = VolumeState(),
    val fx: FxState = FxState(),
    val vcheck: VolumeCheck = VolumeCheck(),
    val rattle: RattleCheck = RattleCheck(),
    val roadMeas: RoadMeas = RoadMeas(),
    /** When the boost amount was set from a road-noise measurement (ms), 0 = never (the age of a held value, DESIGN.md 10.35). */
    val roadMeasAt: Long = 0L,
    /** Mute button: fade out and pause, press again to play and fade in (DESIGN.md 10.35); the fade time in tenths of a second. */
    val auto: AutoTune = AutoTune(),
    /** The page pushed inside the Auto-tune sheet (DESIGN.md 10.30): "check" or "calibration"; null: the steps. */
    val autoPage: String? = null,
    val micCheck: MicCheckState = MicCheckState(),
    val calMaker: CalMaker = CalMaker(),
    val checks: List<CheckRow> = emptyList(),
    val acoustic: List<CheckRow> = emptyList(),
    val acousticRunning: Boolean = false,
    val acousticResult: String? = null,
    val amp: String = "hk",
    val pfSel: String = "dash",
    val pf: Map<String, com.soundstage.dsp.dsp.PassiveModel> = mapOf(
        "dash" to com.soundstage.dsp.dsp.PassiveModel(66.0, 0.0, 3.3, 320.0, 2.0, 0.05),
        "door" to com.soundstage.dsp.dsp.PassiveModel(0.0, 0.0, 3.4, 65.0, 0.7, 0.3)),
    val balFade: Pair<Int, Int> = 8 to 8,
    val toast: Toast? = null,
    /** The preset that Undo or Restore brought back, so Presets selects it again (review 2026-12-13). */
    val restored: Pair<String, Long>? = null,
    val dialog: Dialog? = null,
    val importError: String? = null,
    /** The name of the last imported preset, for the inline "Imported" line (audit N11). */
    val imported: String? = null,
    val importedDup: Boolean = false,
    /** The preset file could not be written: the header keeps Save and says so (audit T3). */
    val saveError: String? = null,
    /** The preset file is being written: the header says "Saving" until the write ends (STATE-02). */
    val saving: Boolean = false,
    /** The spectrum is held (paused): new frames are not drawn (DATA-54). */
    val spectrumHold: Boolean = false,
    /** "Do not ask again" for the volume check and the system check (CALM-10). */
    val skipVolumeWarning: Boolean = false,
    val skipSystemWarning: Boolean = false,
    val source: Int = -1,
) {
    /** The rows of [key] are open. */
    fun advOpen(key: String) = key in advanced
    /** The preset that plays: on B the B preset (J3). */
    val playing get() = if (ab == Ab.B && presetB != null) presetB else active
    /** On B with a preset there (J3): Save and Revert have nothing to do. */
    val onB get() = ab == Ab.B && presetB != null
    /** A phone call uses the head unit's audio (source 2). */
    val inCall get() = source == 2
    val ampShown get() = ampChoice ?: if (hk.present) "hk" else null
    val ampFound get() = ampChoice == null && hk.present
    @Deprecated("A11Y-35: three steps", ReplaceWith("textSpacing > 0")) val textWide get() = textSpacing > 0
    /** Contrast "More", or "Standard" while Android asks for high contrast (COL-19). */
    val contrastHigh get() = contrastMore || systemContrastHigh
    /** Motion "Off": no animation at all; "Reduced" and "Off" both set [reducedMotion] (MOT-09). */
    val motionOff get() = motionSetting == "off"
    /** The speaker model at [key] is an example until the owner enters one: "Example" or "Entered, not read from the car". */
    fun modelExample(key: String) = modelEntered[key] != true
    val active get() = presets.firstOrNull { it.id == activeId } ?: presets.firstOrNull()
    val presetB get() = presets.firstOrNull { it.id == bId }
    val editBands get() = if (!linked && rear) bandsRear else bands
    /** The key of band [i] of the bank being edited in [unconfirmed]. */
    fun unconfKey(i: Int) = if (!linked && rear) 1000 + i else i
    // the rear bank and the Linked / Front and rear choice count too (review 2026-12-13): a split tune whose rear differs
    // from the saved one, or Linked on a preset saved with its own rear bank
    val dirty get() = active?.let { bands != it.bands || (!linked && bandsRear != (it.rear ?: it.bands)) || (linked && it.rear != null) } ?: false
    val night get() = when (theme) { ThemeMode.NIGHT -> true; ThemeMode.DAY -> false; ThemeMode.AUTO -> lightsOn }
    /** The curve that is on the chip now: A (edited), B (a preset), or none (bypass). */
    val shownBands get() = when { ab == Ab.BYPASS -> emptyList(); ab == Ab.B && presetB != null -> presetB!!.bands; else -> editBands }
}

/**
 * The chip register reader (DESIGN.md 10.31): the reads of this session, the changes from the read before (up to
 * [RegState.SHOWN]) and their count. [reading] keeps the button label and width while the bus is read (COMP-41).
 */
data class RegState(val reads: Int = 0, val lastAt: Long = 0, val changed: Int = 0,
                    val changes: List<com.soundstage.dsp.chip.RegisterDump.Change> = emptyList(),
                    val reading: Boolean = false, val failed: Boolean = false) {
    companion object { const val SHOWN = 8 }
}
