package com.soundstage.dsp.data

import android.content.Context
import android.util.AtomicFile
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class PresetKind { USER, STOCK }

/** [car]: the car the preset was made in, as its file says (J8); null for a preset made in this car. */
data class Preset(val id: String, val name: String, val kind: PresetKind, val bands: List<Band>, val rear: List<Band>? = null, val car: CarInfo? = null) {
    val readOnly get() = kind == PresetKind.STOCK
}

/**
 * The car data a preset file holds (J8, DATA-08): the amplifier ("hu" built-in, "hk" factory Harman Kardon, "ext" other, or
 * null when not chosen), the speaker models by place and the sound chip.
 */
data class CarInfo(val amp: String?, val speakers: Map<String, String>, val chip: String = "C32107") {
    fun toJson(): JSONObject = JSONObject().put("amp", amp ?: JSONObject.NULL).put("chip", chip).put("speakers", JSONObject(speakers as Map<*, *>))
    /**
     * What differs from the car [here], in words for the caution "Made for another car: …" (J8): the amplifier first, then
     * the speakers. Empty when nothing that the file says differs.
     */
    fun differences(here: CarInfo): List<String> {
        val out = ArrayList<String>()
        if (amp != null && here.amp != null && amp != here.amp) out += AMP_WORDS[amp] ?: "another amplifier"
        val places = speakers.keys.filter { k -> here.speakers[k] != null && speakers[k]?.trim()?.lowercase() != here.speakers[k]?.trim()?.lowercase() }
        places.forEach { k -> out += "other ${PLACE_WORDS[k] ?: k} speakers" }
        return out
    }
    companion object {
        val AMP_WORDS = mapOf("hu" to "built-in amplifier", "hk" to "factory Harman Kardon (HK) amplifier", "ext" to "other amplifier")
        val PLACE_WORDS = mapOf("front" to "door", "dash" to "dash", "rear" to "rear door", "sub" to "sub")
        fun fromJson(o: JSONObject?): CarInfo? = o?.let { j ->
            val sp = j.optJSONObject("speakers"); val m = sp?.keys()?.asSequence()?.associateWith { sp.optString(it) } ?: emptyMap()
            CarInfo(if (j.isNull("amp")) null else j.optString("amp").ifBlank { null }, m, j.optString("chip", "C32107")) }
    }
}

/** Why an imported file was refused (shown inline on the Presets screen). */
sealed class ImportResult {
    data class Ok(val preset: Preset) : ImportResult()
    data class Refused(val reason: String) : ImportResult()
}

object PresetJson {
    const val FORMAT = "soundstage-preset"
    const val VERSION = 1

    fun bandToJson(b: Band) = JSONObject().put("type", b.type.name).put("hz", b.freq).put("db", b.gain).put("q", b.q).put("on", b.on)

    /** Throws on a missing or non-finite number, so a damaged file is refused instead of crashing later. */
    fun bandFromJson(o: JSONObject) = Band(
        type = runCatching { BandType.valueOf(o.getString("type")) }.getOrDefault(BandType.BELL),
        freq = o.getDouble("hz"), gain = o.optDouble("db", 0.0), q = o.optDouble("q", 1.4), on = o.optBoolean("on", true))
        .also { require(it.finite) { "not a number" } }.clamped()

    /** The format of the backup file of all presets ("Export all presets"). */
    const val FORMAT_ALL = "soundstage-presets"

    /** [car]: the car data written into a shared file (J8); a stored preset keeps the car it came with. */
    fun toJson(p: Preset, car: CarInfo? = p.car): JSONObject = JSONObject()
        .put("format", FORMAT).put("version", VERSION).put("chip", "C32107")
        .put("id", p.id).put("name", p.name).put("kind", p.kind.name)
        .put("bands", JSONArray(p.bands.map(::bandToJson)))
        .apply { p.rear?.let { put("rear", JSONArray(it.map(::bandToJson))) }; car?.let { put("car", it.toJson()) } }

    fun fromJson(o: JSONObject): Preset {
        fun arr(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { bandFromJson(a.getJSONObject(it)) } }
        return Preset(o.getString("id"), o.getString("name"), runCatching { PresetKind.valueOf(o.getString("kind")) }.getOrDefault(PresetKind.USER),
            arr("bands") ?: emptyList(), arr("rear"), CarInfo.fromJson(o.optJSONObject("car")))
    }

    /** All presets of the owner in one file (J9 backup): each with the car it was made in. */
    fun toJsonAll(presets: List<Preset>, car: CarInfo): JSONObject = JSONObject().put("format", FORMAT_ALL).put("version", VERSION).put("chip", "C32107")
        .put("presets", JSONArray(presets.filter { it.kind == PresetKind.USER }.map { toJson(it, it.car ?: car) }))

    /** The presets of a backup file; each one checked as a single file is (a damaged one is left out). Null when it is not a backup file. */
    fun importAll(text: String, newId: (Int) -> String): List<Preset>? = runCatching {
        val o = JSONObject(text); if (o.optString("format") != FORMAT_ALL) return null
        val a = o.getJSONArray("presets")
        (0 until a.length()).mapNotNull { i -> (import(a.getJSONObject(i).toString(), newId(i)) as? ImportResult.Ok)?.preset }
    }.getOrNull()

    /** [name], or "name (2)", "name (3)" … when [taken] has it (J8, COPY-12): two rows never share a name. */
    fun uniqueName(name: String, taken: Collection<String>): String {
        if (name !in taken) return name
        var n = 2; while ("$name ($n)" in taken) n++
        return "$name ($n)"
    }

    /** Checks a shared file before it becomes a preset (journey J8). */
    fun import(text: String, newId: String): ImportResult = try {
        val o = JSONObject(text)
        when {
            o.optString("format") == "no-qr" -> ImportResult.Refused("no QR code found in the picture. Use a sharp photo of the whole code")
            o.optString("format") != FORMAT -> ImportResult.Refused("this is not a Soundstage preset file. Choose a file that Share as file made")
            o.optInt("version", 0) > VERSION -> ImportResult.Refused("a newer version of the app made it. Update Soundstage DSP, then import again")
            o.optString("chip") != "C32107" -> ImportResult.Refused("it is for a different sound chip (${o.optString("chip", "unknown")}). This app works with the C32107 only")
            else -> {
                val p = fromJson(o)
                when {
                    p.bands.size > 16 || (p.rear?.size ?: 0) > 16 -> ImportResult.Refused("it has more than 16 bands, the most the sound chip takes")
                    p.name.isBlank() -> ImportResult.Refused("the preset has no name. Give it a name on the other head unit and share it again")
                    else -> ImportResult.Ok(p.copy(id = newId, kind = PresetKind.USER, name = p.name.trim().take(40)))
                }
            }
        }
    } catch (e: Exception) {
        ImportResult.Refused("the file cannot be read. Share it again from the other head unit")
    }
}

/** Presets in one JSON file, written atomically. The stock preset is not stored: it is read from the chip. */
class PresetStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "presets.json"))
    private val prefs = context.getSharedPreferences("soundstage", Context.MODE_PRIVATE)
    /** Ids of default presets already offered (0.1.2 offered "rec" and "flat"). */
    private var added: Set<String>
        get() = prefs.getStringSet("defaultsAdded", null) ?: setOf("rec", "flat")
        set(v) { prefs.edit().putStringSet("defaultsAdded", v).apply() }

    /** Skips a damaged entry; an unreadable file is kept as presets.bad-<time>.json, never overwritten. */
    fun load(): List<Preset> {
        val base = file.baseFile
        if (!base.exists()) return defaults().also { added = defaults().map { it.id }.toSet() }
        return try {
            val a = JSONArray(String(file.readFully()))
            val own0 = (0 until a.length()).mapNotNull { runCatching { PresetJson.fromJson(a.getJSONObject(it)) }.getOrNull() }.filter { it.kind == PresetKind.USER }
            // "Flat" is read-only since 2026-12-13 (review 13): a stored empty Flat becomes the read-only one at its place;
            // a Flat the owner changed stays theirs under its own id
            val flatAt = own0.indexOfFirst { it.id == "flat" }
            val own = own0.mapNotNull { if (it.id != "flat") it else if (it.bands.isEmpty() && it.rear == null) null else it.copy(id = "flat-own") }
                .let { l -> if (flatAt >= 0) l.toMutableList().apply { add(flatAt.coerceAtMost(size), FLAT) } else l }
            // a default preset that came with a later version is added once (the owner's presets stay as they are;
            // a default the owner deleted does not come back)
            val new = defaults().filter { d -> d.id !in added && own.none { it.id == d.id } }
            if (new.isNotEmpty()) save(new + own)                    // stored first, so it is not lost before the next save
            added = added + defaults().map { it.id }
            (new + own).let { l -> if (l.none { it.id == "flat" }) l + FLAT else l }
        } catch (e: Exception) {
            runCatching { base.renameTo(File(base.parentFile, "presets.bad-${System.currentTimeMillis()}.json")) }
            defaults()
        }
    }

    fun save(presets: List<Preset>) {
        val out = file.startWrite()
        try {
            out.write(JSONArray(presets.filter { it.kind == PresetKind.USER }.map(PresetJson::toJson)).toString(2).toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out); throw e
        }
    }

    companion object {
        fun defaults() = listOf(
            // docs/TUNING.md §3: chest bass (55 Hz), less mud (140 Hz) and box (900 Hz), less harshness (3.5 kHz) and
            // "s" (7 kHz), soft highs (shelf 10 kHz). Relative to the stock HK sound with the head-unit EQ flat.
            Preset("rec3", "Recommended v3, WRX HK", PresetKind.USER, listOf(
                Band(BandType.BELL, 55.0, 4.5, 0.9), Band(BandType.BELL, 140.0, -3.5, 1.2), Band(BandType.BELL, 900.0, -2.5, 0.9),
                Band(BandType.BELL, 3500.0, -2.0, 1.4), Band(BandType.BELL, 7000.0, -3.0, 2.5), Band(BandType.HIGH_SHELF, 10_000.0, -2.5, 0.7))),
            FLAT, AUTOTUNE_17_DEC)
        /** Id of the preset on A at the first start, and when the stored one is gone (owner 2026-12-21, DESIGN.md 10.40). */
        const val DEFAULT_ID = "p1797536897502"
        /**
         * "Auto-tune 17 Dec": the owner's own auto-tune result, as the app exported it on the head unit
         * (docs/eq-history/Auto-tune_17_Dec.soundstage.json), with its own id. When the head unit holds it already, that copy
         * stays as it is (with any later edit) and no second copy is made; it is added only where it is missing, once.
         */
        val AUTOTUNE_17_DEC = Preset(DEFAULT_ID, "Auto-tune 17 Dec", PresetKind.USER, listOf(
            Band(BandType.BELL, 44.94921230630053, 4.5, 0.9), Band(BandType.BELL, 247.21806615651158, -4.5, 4.3),
            Band(BandType.BELL, 605.6218615203512, 3.0, 4.3), Band(BandType.BELL, 1211.8720630148841, -3.5, 4.3),
            Band(BandType.BELL, 2223.5919866581253, -3.0, 6.0), Band(BandType.BELL, 3430.3593642808755, -2.2, 6.0),
            Band(BandType.BELL, 4322.729193957809, -6.6, 1.1), Band(BandType.BELL, 8164.106412403813, -2.3, 6.0)))
        /** Read-only, so it always means flat (review 2026-12-13: it could be saved over and keep the name "Flat"). */
        val FLAT = Preset("flat", "Flat", PresetKind.STOCK, emptyList())
    }
}

/** Small key-value settings (SharedPreferences). */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("soundstage", Context.MODE_PRIVATE)
    // written with commit(): the process can end at ACC off, and the preset in use must be there at the next start
    var activeId: String? get() = p.getString("active", null); set(v) { p.edit().putString("active", v).commit() }
    var theme: String get() = p.getString("theme", "auto")!!; set(v) = p.edit().putString("theme", v).apply()
    var driverRight: Boolean get() = p.getBoolean("driverRight", false); set(v) = p.edit().putBoolean("driverRight", v).apply()
    var exact: Boolean get() = p.getBoolean("exact", true); set(v) = p.edit().putBoolean("exact", v).apply()
    var firmware: String? get() = p.getString("firmware", null); set(v) = p.edit().putString("firmware", v).apply()
    var firstRunDone: Boolean get() = p.getBoolean("firstRunDone", false); set(v) = p.edit().putBoolean("firstRunDone", v).apply()
    var distL: Int get() = p.getInt("distL", 95); set(v) = p.edit().putInt("distL", v).apply()
    var distR: Int get() = p.getInt("distR", 136); set(v) = p.edit().putInt("distR", v).apply()
    var seatDriver: Boolean get() = p.getBoolean("seatDriver", false); set(v) = p.edit().putBoolean("seatDriver", v).apply()
    var spectrum: String get() = p.getString("spectrum", "post")!!; set(v) = p.edit().putString("spectrum", v).apply()
    var loudMode: String get() = p.getString("loudMode", "chip")!!; set(v) = p.edit().putString("loudMode", v).apply()
    var loudAmt: Int get() = p.getInt("loudAmt", 60); set(v) = p.edit().putInt("loudAmt", v).apply()
    var refVol: Int get() = p.getInt("refVol", 30); set(v) = p.edit().putInt("refVol", v).apply()
    var limiter: Boolean get() = p.getBoolean("limiter", true); set(v) = p.edit().putBoolean("limiter", v).apply()
    var compressor: Boolean get() = p.getBoolean("compressor", false); set(v) = p.edit().putBoolean("compressor", v).apply()
    var exactMedia: Boolean get() = p.getBoolean("exactMedia", true); set(v) = p.edit().putBoolean("exactMedia", v).apply()
    /** DESIGN.md 10.41: the room effect (a [com.soundstage.dsp.dsp.Room] key), its amount and its size in %. */
    var room: String get() = p.getString("room", "off")!!; set(v) = p.edit().putString("room", v).apply()
    var roomAmt: Int get() = p.getInt("roomAmt", 100); set(v) = p.edit().putInt("roomAmt", v).apply()
    var roomSize: Int get() = p.getInt("roomSize", 100); set(v) = p.edit().putInt("roomSize", v).apply()
    var roadOn: Boolean get() = p.getBoolean("roadOn", false); set(v) = p.edit().putBoolean("roadOn", v).apply()
    var roadAmt: Int get() = p.getInt("roadAmt", 50); set(v) = p.edit().putInt("roadAmt", v).apply()
    var roadMax: Int get() = p.getInt("roadMax", 6); set(v) = p.edit().putInt("roadMax", v).apply()
    /** DESIGN.md 10.35: when the boost amount was set from a road-noise measurement (ms, 0 = never). */
    var roadMeasAt: Long get() = p.getLong("roadMeasAt", 0L); set(v) = p.edit().putLong("roadMeasAt", v).apply()
    /** DESIGN.md 10.35: the Mute button fades and pauses; the fade time in tenths of a second (0–10). */
    /** The removed Mute button fade (DESIGN.md 10.38): read once after the update to undo it. */
    var muteFade: Boolean get() = p.getBoolean("muteFade", false); set(v) = p.edit().putBoolean("muteFade", v).apply()
    /** The head unit's custom application before the app set itself (main cmd 185), put back when the fade is turned off. */
    var muteCustomPrev: String? get() = p.getString("muteCustomPrev", null); set(v) = p.edit().putString("muteCustomPrev", v).apply()
    /** The amplifier as the logic uses it: the owner's choice, else HK (the linked EQ is the safe case). */
    @Deprecated("Use ampChoice: null means not chosen (COMP-30)") val amp: String get() = ampChoice ?: "hk"
    /** The amplifier the owner chose in This car; null until a choice (never a default in the radio group, COMP-30). */
    var ampChoice: String? get() = p.getString("amp", null); set(v) = p.edit().apply { if (v == null) remove("amp") else putString("amp", v) }.apply()
    var hpfFront: Int get() = p.getInt("hpfFront", -1); set(v) = p.edit().putInt("hpfFront", v).apply()
    var hpfRear: Int get() = p.getInt("hpfRear", -1); set(v) = p.edit().putInt("hpfRear", v).apply()
    var pf: String? get() = p.getString("pf", null); set(v) = p.edit().putString("pf", v).apply()
    var calibration: String? get() = p.getString("calibration", null); set(v) = p.edit().putString("calibration", v).apply()
    /** Build time of the system software seen last (0 = not stored: 0.1.2 and older). */
    var firmwareDate: Long get() = p.getLong("firmwareDate", 0L); set(v) = p.edit().putLong("firmwareDate", v).apply()
    /** The microphone (Android's product name) that the calibration belongs to; null: a file from before 0.4.0, used with any. */
    var calibrationFor: String? get() = p.getString("calibrationFor", null); set(v) = p.edit().putString("calibrationFor", v).apply()
    var calibrationName: String? get() = p.getString("calibrationName", null); set(v) = p.edit().putString("calibrationName", v).apply()
    /** "system" follows Android "Remove animations"; "reduced" always reduces motion; "off": no animation (MOT-08, MOT-09). */
    var motion: String get() = p.getString("motion", "system")!!; set(v) = p.edit().putString("motion", v).apply()
    /** Editing is off while the car moves (PLAT-30); on by default. */
    /** The volume offset before "Apply" and when ("78|1765300000000"), so Restore stays after a restart (STATE-51). */
    var volBefore: String? get() = p.getString("volBefore", null); set(v) = p.edit().apply { if (v == null) remove("volBefore") else putString("volBefore", v) }.apply()
    /** The amp volume before the volume check set one, and when (DESIGN.md 10.37): "38|time". */
    var hkBefore: String? get() = p.getString("hkBefore", null); set(v) = p.edit().apply { if (v == null) remove("hkBefore") else putString("hkBefore", v) }.apply()
    /** The last rattle check (DESIGN.md 10.45): "volume|time|48.2,91.7"; and the test volume (−1: not set yet). */
    var rattle: String? get() = p.getString("rattle", null); set(v) = p.edit().putString("rattle", v).apply()
    var rattleVol: Int get() = p.getInt("rattleVol", -1); set(v) = p.edit().putInt("rattleVol", v).apply()
    /** The volume of the HK amp that the app holds at each start (DESIGN.md 10.47): 50, or the last one that the owner set. */
    var hkVol: Int get() = p.getInt("hkVol", com.soundstage.dsp.state.Controller.HK_VOL_DEFAULT); set(v) = p.edit().putInt("hkVol", v).apply()
    /** Unsaved Tune edits ({"id", "bands", "rear"}), kept over a restart (audit T2). Written with commit(): the process can end at ACC off. */
    // what was on screen, kept over a restart (STATE-24)
    var screen: String get() = p.getString("screen", "EQ")!!; set(v) = p.edit().putString("screen", v).apply()
    /** The rows that are open: the passive filter, the diagnostics (DESIGN.md 10.43). */
    var advanced: Set<String> get() = p.getStringSet("advanced", emptySet())!!.toSet(); set(v) = p.edit().putStringSet("advanced", v.toSet()).apply()
    /**
     * Revision 12 (Glass) has no Basic/Full and no tabs: the old keys go. Every control is available; the less-used ones are
     * under "Advanced" (DESIGN.md 10.29).
     */
    fun dropOldViewKeys() { if (listOf("full", "spkTab", "fxTab", "sysTab").any { p.contains(it) }) p.edit().remove("full").remove("spkTab").remove("fxTab").remove("sysTab").apply() }
    var sel: Int get() = p.getInt("sel", 0); set(v) = p.edit().putInt("sel", v).apply()
    /** "Do not ask again" for the volume check and the system check (CALM-10). */
    var skipVolumeWarning: Boolean get() = p.getBoolean("skipVolWarn", false); set(v) = p.edit().putBoolean("skipVolWarn", v).apply()
    var skipSystemWarning: Boolean get() = p.getBoolean("skipSysWarn", false); set(v) = p.edit().putBoolean("skipSysWarn", v).apply()
    /** How often the auto-tune reveal has played at full length (MOT-51). */
    var revealPlays: Int get() = p.getInt("revealPlays", 0); set(v) = p.edit().putInt("revealPlays", v).apply()
    /** The owner changed a speaker distance (the defaults are examples until then; DATA-41). */
    var distEntered: Boolean get() = p.getBoolean("distEntered", false); set(v) = p.edit().putBoolean("distEntered", v).apply()
    /** The speaker models entered on System, This car: {"front": "…", …} (DATA-10). */
    var speakerModels: String? get() = p.getString("speakerModels", null); set(v) = p.edit().putString("speakerModels", v).apply()
    /** Calm: the cabin light still and the spectrum off (A11Y-34). */
    var calm: Boolean get() = p.getBoolean("calm", false); set(v) = p.edit().putBoolean("calm", v).apply()
    /** Display, Contrast "More" (COL-19) and Text spacing "Wider" (A11Y-35). */
    var contrastMore: Boolean get() = p.getBoolean("contrastMore", false); set(v) = p.edit().putBoolean("contrastMore", v).apply()
    /** Text spacing 0 Normal, 1 Wider, 2 Widest (A11Y-35); "Wider" of 0.1.8 (textWide) reads as 1. */
    var textSpacing: Int get() = p.getInt("textSpacing", if (p.getBoolean("textWide", false)) 1 else 0); set(v) = p.edit().putInt("textSpacing", v).apply()
    /** When the app saw the head-unit software change (J9, STATE-20); 0 = not seen. */
    var firmwareChangedAt: Long get() = p.getLong("firmwareChangedAt", 0L); set(v) = p.edit().putLong("firmwareChangedAt", v).apply()
    /** The notification permission was refused this many times (PLAT-26). */
    var notifRefusals: Int get() = p.getInt("notifRefusals", 0); set(v) = p.edit().putInt("notifRefusals", v).apply()
    /** The places whose speaker model the owner entered (TELL-12, DATA-10); null: not stored yet (before 0.1.7). */
    var modelsEntered: Set<String>? get() = p.getStringSet("modelsEntered", null); set(v) = p.edit().putStringSet("modelsEntered", v).apply()
    /** Warning counts {"W01": [shown, accepted, overridden], …}, on this head unit only, never sent (STATE-50). */
    var warnCounts: String? get() = p.getString("warnCounts", null); set(v) = p.edit().putString("warnCounts", v).apply()
    /**
     * Auto-tune in progress (A11Y-36): {"step", "usb", "target", "freqs", "sums": [[…]]}, written as each position is
     * measured, so a restart resumes at the same step. Written with commit(): the process can end at ACC off.
     */
    var autoProgress: String? get() = p.getString("autoProgress", null); set(v) { p.edit().apply { if (v == null) remove("autoProgress") else putString("autoProgress", v) }.commit() }
    /** An auto-tune result that is not saved yet, kept over a restart (STATE-24). Written with commit(). */
    /** The last microphone check (DESIGN.md 10.30.1), JSON; and the calibration maker's spectra and result (10.30.2). Written with commit(). */
    var micCheck: String? get() = p.getString("micCheck", null); set(v) { p.edit().apply { if (v == null) remove("micCheck") else putString("micCheck", v) }.commit() }
    var calMaker: String? get() = p.getString("calMaker", null); set(v) { p.edit().apply { if (v == null) remove("calMaker") else putString("calMaker", v) }.commit() }
    var autoResult: String? get() = p.getString("autoResult", null); set(v) { p.edit().apply { if (v == null) remove("autoResult") else putString("autoResult", v) }.commit() }
    /** The preset loaded to B, kept over a restart and an ACC off. Written with commit(): the process can end at ACC off. */
    var bId: String? get() = p.getString("bId", null); set(v) { p.edit().apply { if (v == null) remove("bId") else putString("bId", v) }.commit() }
    /** When the app last started by itself (boot, quick boot, app update), 0 = never. */
    var autoStartAt: Long get() = p.getLong("autoStartAt", 0L); set(v) { p.edit().putLong("autoStartAt", v).commit() }
    var draft: String? get() = p.getString("draft", null); set(v) { p.edit().apply { if (v == null) remove("draft") else putString("draft", v) }.commit() }
    /** The read-only stock preset (DESIGN.md 10.39): the head-unit equalizer before the app wrote to it, as [StockBackup] JSON. */
    /** The unsaved bands shown on the stock preset (the kept head-unit equalizer), apart from [draft], so neither replaces the other. */
    var stockDraft: String? get() = p.getString("stockDraft", null); set(v) { p.edit().apply { if (v == null) remove("stockDraft") else putString("stockDraft", v) }.commit() }
    /** "Auto-tune 17 Dec" was put on A once, at the first start after the update (10.40). */
    var dec17Started: Boolean get() = p.getBoolean("dec17Started", false); set(v) { p.edit().putBoolean("dec17Started", v).commit() }
    var stockBackup: String? get() = p.getString("stockBackup", null); set(v) { p.edit().apply { if (v == null) remove("stockBackup") else putString("stockBackup", v) }.commit() }
}

/**
 * The read-only preset "Custom 1" (DESIGN.md 10.39, 10.40). It holds the head-unit equalizer as the stock equalizer
 * app left it, so the owner can always go back to it. The app stores it once, at the first read, before it writes to the
 * head unit; later reads only show what the app wrote last, so they never replace it.
 */
data class StockBackup(val at: Long, val bands: List<Band>, val rear: List<Band>?) {
    fun preset() = Preset(ID, name(at), PresetKind.STOCK, bands, rear)
    fun toJson(): String = JSONObject().put("at", at).put("bands", JSONArray(bands.map(PresetJson::bandToJson)))
        .apply { rear?.let { put("rear", JSONArray(it.map(PresetJson::bandToJson))) } }.toString()

    companion object {
        const val ID = "stock"
        /** The owner's name for it (2026-12-21): "Custom 1", as the stock equalizer app calls its own curve. */
        @Suppress("UNUSED_PARAMETER") fun name(at: Long) = "Custom 1"
        /** Bells from raw service values (centre Hz, gain raw, Q raw), as the app reads the head-unit equalizer. */
        fun chipBands(raw: List<Triple<Int, Int, Int>>) = raw.map { (f, g, q) -> com.soundstage.dsp.dsp.ChipBell(f, g, q).let { b ->
            Band(BandType.BELL, b.freq.toDouble(), b.gainDb.toDouble(), (Math.round(b.stdQ * 100) / 100.0).coerceIn(0.7, 100.0)) } }
        fun fromJson(s: String?): StockBackup? = runCatching {
            val o = JSONObject(s ?: return null)
            fun arr(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { PresetJson.bandFromJson(a.getJSONObject(it)) } }
            StockBackup(o.getLong("at"), arr("bands")!!.also { require(it.isNotEmpty()) }, arr("rear"))
        }.getOrNull()

        /** 5 Dec 2026, 15:40 (−05:00): the read of the stock equalizer app over ADB, docs/HEADUNIT_AUDIO.md 8.2. */
        const val SNAPSHOT_AT = 1796503200000L
        /** Centre Hz, gain raw (12 = 0 dB), Q raw ((raw + 6) / 10 on the service), docs/HEADUNIT_AUDIO.md 8.2. */
        val SNAPSHOT_RAW = listOf(30 to 8, 50 to 9, 80 to 10, 125 to 11, 200 to 10, 320 to 10, 500 to 11, 800 to 10, 1000 to 9,
            1250 to 9, 2000 to 10, 3000 to 10, 5000 to 9, 8000 to 10, 12000 to 8, 16000 to 9)
            .zip(listOf(14, 14, 14, 14, 14, 14, 34, 14, 14, 14, 14, 14, 9, 14, 14, 14)) { (f, g), q -> Triple(f, g, q) }
    }
}
