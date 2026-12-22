package com.soundstage.dsp.audio

import android.media.audiofx.AudioEffect
import android.media.audiofx.EnvironmentalReverb
import com.soundstage.dsp.dsp.RoomParams
import java.util.UUID

/**
 * The room effect on the media output (DESIGN.md 10.41): the insert environmental reverb on session 0.
 *
 * `EnvironmentalReverb(0, 0)` names no implementation, and for session 0 Android then takes the auxiliary reverb. An auxiliary
 * effect changes nothing until a player attaches it, and other apps' players never do. So this class names the insert reverb by
 * its UUID, through the 4-argument `AudioEffect` constructor that Android hides from the SDK (reflection), and sets the values
 * through the hidden `setParameter` methods. When Android refuses any step, [create] or [apply] throws and the caller shows
 * that the room effect does nothing on this head unit.
 */
class RoomEffect private constructor(private val fx: AudioEffect) {
    companion object {
        /** The environmental reverb type (`AudioEffect.EFFECT_TYPE_ENV_REVERB`). */
        val TYPE_ENV_REVERB: UUID = UUID.fromString("c2e5d5f0-94bd-4763-9cac-4e234d06839e")
        /** The NXP insert environmental reverb on this head unit. */
        val INSERT_ENV_REVERB: UUID = UUID.fromString("c7a511a0-a3bb-11df-860e-0002a5d5c51b")

        /** The insert environmental reverb of this head unit, or null when Android lists none. */
        fun insertDescriptor(): AudioEffect.Descriptor? = runCatching { AudioEffect.queryEffects()?.toList().orEmpty() }.getOrDefault(emptyList())
            .let { all -> all.firstOrNull { it.uuid == INSERT_ENV_REVERB } ?: all.firstOrNull { it.type == TYPE_ENV_REVERB && it.connectMode == AudioEffect.EFFECT_INSERT } }

        fun create(): RoomEffect {
            val d = insertDescriptor() ?: throw UnsupportedOperationException("no insert environmental reverb")
            val ctor = AudioEffect::class.java.getConstructor(UUID::class.java, UUID::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            return RoomEffect(ctor.newInstance(d.type, d.uuid, 0, 0) as AudioEffect)
        }
    }

    private val setInt = AudioEffect::class.java.getMethod("setParameter", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
    private val setShort = AudioEffect::class.java.getMethod("setParameter", Int::class.javaPrimitiveType, Short::class.javaPrimitiveType)

    private fun put(param: Int, v: Int) = check(setInt.invoke(fx, param, v) as Int == AudioEffect.SUCCESS) { "reverb parameter $param refused" }
    private fun put(param: Int, v: Short) = check(setShort.invoke(fx, param, v) as Int == AudioEffect.SUCCESS) { "reverb parameter $param refused" }

    /** Sends all values. The decay and the levels last, so the echo never rings with the old size at the new level. */
    fun apply(p: RoomParams) {
        put(EnvironmentalReverb.PARAM_DENSITY, p.density)
        put(EnvironmentalReverb.PARAM_DIFFUSION, p.diffusion)
        put(EnvironmentalReverb.PARAM_REFLECTIONS_LEVEL, p.reflectionsLevel)
        put(EnvironmentalReverb.PARAM_REFLECTIONS_DELAY, p.reflectionsDelayMs)
        put(EnvironmentalReverb.PARAM_REVERB_DELAY, p.reverbDelayMs)
        put(EnvironmentalReverb.PARAM_DECAY_HF_RATIO, p.decayHfRatio)
        put(EnvironmentalReverb.PARAM_ROOM_HF_LEVEL, p.roomHfLevel)
        put(EnvironmentalReverb.PARAM_DECAY_TIME, p.decayMs)
        put(EnvironmentalReverb.PARAM_ROOM_LEVEL, p.roomLevel)
        put(EnvironmentalReverb.PARAM_REVERB_LEVEL, p.reverbLevel)
    }

    var enabled: Boolean get() = fx.enabled; set(v) { check(fx.setEnabled(v) == AudioEffect.SUCCESS) { "reverb enable refused" } }

    /** False after another app took the control of the effect. */
    val hasControl: Boolean get() = runCatching { fx.hasControl() }.getOrDefault(false)

    /** [onControl] gets false when another app takes the control of the effect. */
    fun onControl(onControl: (Boolean) -> Unit) = fx.setControlStatusListener { _, c -> onControl(c) }

    fun release() = runCatching { fx.release() }
}
