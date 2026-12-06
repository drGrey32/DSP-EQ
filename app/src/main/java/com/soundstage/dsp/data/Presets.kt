package com.soundstage.dsp.data

import android.content.Context
import android.util.AtomicFile
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class PresetKind { USER, STOCK }

data class Preset(val id: String, val name: String, val kind: PresetKind, val bands: List<Band>, val rear: List<Band>? = null) {
    val readOnly get() = kind == PresetKind.STOCK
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

    fun toJson(p: Preset): JSONObject = JSONObject()
        .put("format", FORMAT).put("version", VERSION).put("chip", "C32107")
        .put("id", p.id).put("name", p.name).put("kind", p.kind.name)
        .put("bands", JSONArray(p.bands.map(::bandToJson)))
        .apply { p.rear?.let { put("rear", JSONArray(it.map(::bandToJson))) } }

    fun fromJson(o: JSONObject): Preset {
        fun arr(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { bandFromJson(a.getJSONObject(it)) } }
        return Preset(o.getString("id"), o.getString("name"), runCatching { PresetKind.valueOf(o.getString("kind")) }.getOrDefault(PresetKind.USER),
            arr("bands") ?: emptyList(), arr("rear"))
    }

    /** Checks a shared file before it becomes a preset (journey J8). */
    fun import(text: String, newId: String): ImportResult = try {
        val o = JSONObject(text)
        when {
            o.optString("format") == "no-qr" -> ImportResult.Refused("No QR code found in the picture")
            o.optString("format") != FORMAT -> ImportResult.Refused("Not a Soundstage preset file")
            o.optInt("version", 0) > VERSION -> ImportResult.Refused("Made by a newer version of the app")
            o.optString("chip") != "C32107" -> ImportResult.Refused("Made for a different sound chip (${o.optString("chip", "unknown")})")
            else -> {
                val p = fromJson(o)
                when {
                    p.bands.size > 16 || (p.rear?.size ?: 0) > 16 -> ImportResult.Refused("More than 16 bands")
                    p.name.isBlank() -> ImportResult.Refused("The preset has no name")
                    else -> ImportResult.Ok(p.copy(id = newId, kind = PresetKind.USER, name = p.name.trim().take(40)))
                }
            }
        }
    } catch (e: Exception) {
        ImportResult.Refused("The file cannot be read")
    }
}

/** Presets in one JSON file, written atomically. The stock preset is not stored: it is read from the chip. */
class PresetStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "presets.json"))

    /** Skips a damaged entry; an unreadable file is kept as presets.bad-<time>.json, never overwritten. */
    fun load(): List<Preset> {
        val base = file.baseFile
        if (!base.exists()) return defaults()
        return try {
            val a = JSONArray(String(file.readFully()))
            (0 until a.length()).mapNotNull { runCatching { PresetJson.fromJson(a.getJSONObject(it)) }.getOrNull() }.filter { it.kind == PresetKind.USER }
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
            Preset("rec", "Recommended v2, WRX HK", PresetKind.USER, listOf(
                Band(BandType.BELL, 140.0, -3.0, 1.4), Band(BandType.BELL, 900.0, -2.5, 0.9),
                Band(BandType.BELL, 3500.0, -1.5, 1.4), Band(BandType.HIGH_SHELF, 12_000.0, -1.5, 0.7))),
            Preset("flat", "Flat", PresetKind.USER, emptyList()))
    }
}

/** Small key-value settings (SharedPreferences). */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("soundstage", Context.MODE_PRIVATE)
    var activeId: String? get() = p.getString("active", null); set(v) = p.edit().putString("active", v).apply()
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
    var roadOn: Boolean get() = p.getBoolean("roadOn", false); set(v) = p.edit().putBoolean("roadOn", v).apply()
    var roadAmt: Int get() = p.getInt("roadAmt", 50); set(v) = p.edit().putInt("roadAmt", v).apply()
    var roadMax: Int get() = p.getInt("roadMax", 6); set(v) = p.edit().putInt("roadMax", v).apply()
    var amp: String get() = p.getString("amp", "hk")!!; set(v) = p.edit().putString("amp", v).apply()
    var hpfFront: Int get() = p.getInt("hpfFront", -1); set(v) = p.edit().putInt("hpfFront", v).apply()
    var hpfRear: Int get() = p.getInt("hpfRear", -1); set(v) = p.edit().putInt("hpfRear", v).apply()
    var pf: String? get() = p.getString("pf", null); set(v) = p.edit().putString("pf", v).apply()
    var calibration: String? get() = p.getString("calibration", null); set(v) = p.edit().putString("calibration", v).apply()
}
