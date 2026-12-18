package com.soundstage.dsp.chip

import android.util.Log
import com.soundstage.dsp.dsp.Coeffs
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** JNI entry points in libsoundstage_i2c.so (app/src/main/cpp/i2c.c). */
object I2cNative {
    val loaded: Boolean = runCatching { System.loadLibrary("soundstage_i2c") }.isSuccess
    @JvmStatic external fun open(path: String, addr7: Int): Int
    @JvmStatic external fun close(fd: Int)
    @JvmStatic external fun write(fd: Int, reg: Int, data: ByteArray?): Int
    @JvmStatic external fun read(fd: Int, reg: Int, len: Int): ByteArray?
}

/**
 * Layer C: direct C32107 register access (docs/C32107_DSP.md §1, §2.2, §5; APP_INTEGRATION §5).
 * All bus traffic runs on one thread. The service also uses the bus with no shared lock, so writes are short bursts,
 * and the controller never writes during a head-unit setup (after wake, until the settings echo arrives plus 1 s).
 */
class ChipAccess(private val path: String = "/dev/i2c-4", private val addr7: Int = 0x40) {
    private val tag = "ChipAccess"
    private val bus = Executors.newSingleThreadExecutor { r -> Thread(r, "chip-i2c").apply { isDaemon = true } }
    private var fd = -1

    /** No bus traffic before this time (the head-unit service runs its setup; C32107_DSP §4). */
    @Volatile var quietUntil = 0L
    private fun quiet() = System.currentTimeMillis() < quietUntil

    /** Result of the start-up probe: the node opens and register 0x0001 reads 0x1C. */
    @Volatile var writable = false
        private set

    fun probe(): Boolean = call(false) {
        if (!I2cNative.loaded) return@call false
        if (fd < 0) fd = I2cNative.open(path, addr7)
        if (fd < 0) { Log.i(tag, "open $path failed: ${-fd}"); return@call false }
        val id = I2cNative.read(fd, 0x0001, 1)
        val ok = id != null && (id[0].toInt() and 0xFF) == 0x1C
        if (!ok) { I2cNative.close(fd); fd = -1 }
        ok
    }.also { writable = it }

    /**
     * Writes one EQ slot: selector 0x1000 ← slot, coefficients 0x1001 ← b0 b1 b2 a1 a2 as Q5.27 big-endian. The service
     * uses the same selector with no shared lock, so the selector is read back before and after the coefficients; if it
     * changed in between (the service wrote its own slot), the slot is written again (up to 3 tries).
     */
    fun writeEqSlot(slot: Int, c: Coeffs): Boolean = call(false) {
        if (fd < 0 || quiet()) return@call false
        val bytes = c.toQ527Bytes()
        repeat(3) {
            if (I2cNative.write(fd, 0x1000, byteArrayOf(slot.toByte())) != 0) return@call false
            val before = I2cNative.read(fd, 0x1000, 1)?.get(0)?.toInt()?.and(0xFF)
            if (I2cNative.write(fd, 0x1001, bytes) != 0) return@call false
            val after = I2cNative.read(fd, 0x1000, 1)?.get(0)?.toInt()?.and(0xFF)
            // the service did not move the selector during our write (unreadable selector: accept the write)
            if (before == null || after == null || before == after) return@call true
        }
        false
    }

    /** 16 levels after the DSP (register 0xA000, 32 bytes, big-endian u16). Null when the read fails. */
    fun readSpectrum(): IntArray? = call(null) {
        if (fd < 0 || quiet()) return@call null
        val b = I2cNative.read(fd, 0xA000, 32) ?: return@call null
        IntArray(16) { i -> ((b[2 * i].toInt() and 0xFF) shl 8) or (b[2 * i + 1].toInt() and 0xFF) }
    }

    /**
     * Reads 256 one-byte registers from [page] × 256 (the register reader, DESIGN.md 10.31): −1 for a failed read.
     * Null when there is no chip access or the head unit runs its setup. One page is one bus call (about 0.2 s).
     */
    fun readPage(page: Int): IntArray? = call(null, 3000) {
        if (fd < 0 || quiet()) return@call null
        IntArray(256) { k -> I2cNative.read(fd, page * 256 + k, 1)?.get(0)?.toInt()?.and(0xFF) ?: -1 }
    }

    /** The 5 master volume registers 0x0900–0x0904 (C32107_DSP §2.1; a higher value is quieter), or null. */
    fun readVolume(): IntArray? = call(null) {
        if (fd < 0 || quiet()) return@call null
        val out = IntArray(5)
        for (k in 0 until 5) out[k] = I2cNative.read(fd, 0x0900 + k, 1)?.get(0)?.toInt()?.and(0xFF) ?: return@call null
        out
    }

    /** Writes the 5 master volume registers together (as the head-unit service does); nothing is saved (MUTE_FADE.md §2). */
    fun writeVolume(v: IntArray): Boolean = call(false) {
        if (fd < 0 || quiet()) return@call false
        for (k in 0 until 5) if (I2cNative.write(fd, 0x0900 + k, byteArrayOf(v[k].coerceIn(0, 255).toByte())) != 0) return@call false
        true
    }

    fun close() { call(Unit) { if (fd >= 0) I2cNative.close(fd); fd = -1 }; bus.shutdown() }

    private fun <T> call(fallback: T, timeoutMs: Long = 500, block: () -> T): T = try {
        bus.submit<T> { block() }.get(timeoutMs, TimeUnit.MILLISECONDS)
    } catch (e: Exception) {
        Log.w(tag, "bus call failed", e); fallback
    }

    companion object {
        /** Chip slot of a user band (C32107_DSP §2.2): N0 table; linked mode uses slot | 0x20, rear bank 0x10–0x1F. */
        private val N0 = intArrayOf(13, 14, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 15)
        fun slot(band: Int, linked: Boolean, rear: Boolean): Int {
            val s = N0[band.coerceIn(0, 15)]
            return when { linked -> s or 0x20; rear -> s or 0x10; else -> s }
        }
    }
}
