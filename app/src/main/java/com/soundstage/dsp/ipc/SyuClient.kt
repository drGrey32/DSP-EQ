package com.soundstage.dsp.ipc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.syu.ipc.IModuleCallback
import com.syu.ipc.IRemoteModule
import com.syu.ipc.IRemoteToolkit
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Module ids and codes of com.syu.ms (docs/APP_INTEGRATION.md §1–§4, docs/C32107_DSP.md §2–§3). */
object Syu {
    const val PKG = "com.syu.ms"
    const val ACTION_TOOLKIT = "com.syu.ms.toolkit"
    const val MAIN = 0
    const val SOUND = 4
    const val CANBUS = 7

    // sound module commands
    const val CMD_VOLUME = 0
    const val CMD_EQ_GAIN = 1          // [band, raw 0..24], 12 = 0 dB
    const val CMD_BAL_FADE = 3         // [bal, fade] 0..16, 8 centre
    const val CMD_LOUDNESS = 5
    const val CMD_EQ_FREQ = 15         // [band, Hz]
    const val CMD_EQ_Q = 16            // [band, raw] Q = (raw + 6) / 10, always 2 ints
    const val CMD_SUB_LEVEL = 23
    const val CMD_SUB_FILTER = 25      // [0, code] LPF, [256, code] HPF
    const val CMD_P2B_ON = 26
    const val CMD_P2B_GAIN = 27        // [face, 0..12]
    const val CMD_P2B_FREQ = 28        // [face, 0..7]
    const val CMD_HPF = 29             // [ch, Hz]
    const val CMD_SURROUND = 30
    const val CMD_DELAY = 32           // [face, 0..100]
    const val CMD_EQ_MODE = 35         // 0 linked 16, 1 front/rear 32
    const val CMD_SUB_ON = 36
    const val CMD_VOL_OFFSET = 52      // 0..100
    const val CMD_SPEED_VOL = 57
    const val CMD_APP_MUTE = 92        // [on, id]; always send [0, id] on exit and on errors
    // main module (0), docs/MUTE_FADE.md: cmd 133 [code] goes through the head unit's per-source key router (126 play,
    // 127 pause); cmd 185 [package] sets "Control custom application", which the wheel key learned as Custom (633) opens
    const val MAIN_CMD_KEY = 133
    const val MAIN_CMD_CUSTOM_APP = 185
    const val KEY_PLAY = 126
    const val KEY_PAUSE = 127

    // sound module updates
    const val UP_CHIP_ID = 1
    const val UP_VOLUME = 2
    const val UP_MUTE = 3
    const val UP_BAL_FADE = 8
    const val UP_EQ_GAIN = 9
    const val UP_LOUDNESS = 11
    const val UP_EQ_FREQ = 18
    const val UP_EQ_Q = 20
    const val UP_SUB_LEVEL = 26
    const val UP_SUB_FILTER = 27
    const val UP_P2B_ON = 28
    const val UP_P2B_GAIN = 29
    const val UP_P2B_FREQ = 30
    const val UP_HPF = 31
    const val UP_SURROUND = 32
    const val UP_DELAY = 34
    const val UP_EQ_MODE = 37
    const val UP_SUB_ON = 38
    const val UP_VOL_OFFSET = 52
    const val UP_SPEED_VOL = 57

    // main module updates
    const val UP_SOURCE = 0
    const val UP_STANDBY = 2
    const val UP_REVERSE = 12
    const val UP_CUSTOM_APP = 185
    const val UP_WAKE = 43
    const val UP_ACC = 50
    const val UP_VOICE = 57
    const val UP_NAV_VOICE = 111

    // canbus module
    const val CMD_CAN_ITEM = 1         // [item, value]
    const val CMD_CAN_REFRESH = 2      // [49, 0] asks the canbox for the amp state
    const val UP_CAR_ID = 1000
    const val UP_HK_PRESENT = 112
    const val UP_HK_VOL = 113
    const val UP_HK_FADE = 114
    const val UP_HK_BAL = 115
    const val UP_HK_BASS = 116
    const val UP_HK_MID = 117
    const val UP_HK_TREBLE = 118
    const val HK_ITEM_VOL = 2
    const val HK_ITEM_FADE = 3
    const val HK_ITEM_BAL = 4
    const val HK_ITEM_BASS = 5
    const val HK_ITEM_TREBLE = 6
    const val HK_ITEM_MID = 7

    // faces and channels
    const val FACE_FRONT = 65536
    const val FACE_REAR = 131072
    const val CH_FL = 69632
    const val CH_FR = 73728
    const val CH_RL = 135168
    const val CH_RR = 139264

    const val CHIP_C32107 = 6
    const val APP_MUTE_ID = 0x5353   // our id for the app mute; released on every exit path

    val SOUND_UPDATES = intArrayOf(UP_CHIP_ID, UP_VOLUME, UP_MUTE, UP_BAL_FADE, UP_EQ_GAIN, UP_LOUDNESS, UP_EQ_FREQ, UP_EQ_Q,
        UP_SUB_LEVEL, UP_SUB_FILTER, UP_P2B_ON, UP_P2B_GAIN, UP_P2B_FREQ, UP_HPF, UP_SURROUND, UP_DELAY, UP_EQ_MODE,
        UP_SUB_ON, UP_VOL_OFFSET, UP_SPEED_VOL)
    val MAIN_UPDATES = intArrayOf(UP_SOURCE, UP_STANDBY, UP_REVERSE, UP_WAKE, UP_ACC, UP_VOICE, UP_NAV_VOICE, UP_CUSTOM_APP)
    val CAN_UPDATES = intArrayOf(UP_CAR_ID, UP_HK_PRESENT, UP_HK_VOL, UP_HK_FADE, UP_HK_BAL, UP_HK_BASS, UP_HK_MID, UP_HK_TREBLE)
}

/** One update from the head-unit service. */
data class SyuUpdate(val module: Int, val code: Int, val ints: IntArray, val flts: FloatArray?, val strs: Array<String>?) {
    fun int(i: Int, def: Int = -1) = if (i < ints.size) ints[i] else def
}

enum class LinkState { CONNECTING, CONNECTED, MISSING, DISCONNECTED }

/**
 * Binds to com.syu.ms, keeps the binding, and re-registers every update code after each reconnect
 * (the stock client loses them, APP_INTEGRATION §1 rule 2). One single-thread executor per module keeps oneway
 * commands in order (rule 4). Binding state lives on the main thread; the module maps are concurrent because
 * commands come from any thread. Updates go through an unbounded channel, so no echo is ever dropped. Commands sent
 * while the link is down wait in a small queue and go out after the reconnect.
 */
class SyuClient(private val context: Context) {
    private val tag = "SyuClient"
    private val main = Handler(Looper.getMainLooper())
    private val executors = ConcurrentHashMap<Int, ExecutorService>()
    private val modules = ConcurrentHashMap<Int, IRemoteModule>()
    private val callbacks = ConcurrentHashMap<Int, IModuleCallback.Stub>()
    private val waiting = ArrayDeque<Triple<Int, Int, IntArray>>()      // commands while the link is down (max 64)
    @Volatile private var toolkit: IRemoteToolkit? = null
    private var binder: IBinder? = null
    private var bound = false
    private var retryMs = 1000L
    private val reconnect = Runnable { connect() }

    private val _state = MutableStateFlow(LinkState.CONNECTING)
    val state: StateFlow<LinkState> = _state
    private val channel = Channel<SyuUpdate>(Channel.UNLIMITED)
    val updates: Flow<SyuUpdate> = channel.receiveAsFlow()

    private val death = IBinder.DeathRecipient { main.post { onLost("binder died") } }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null) { onLost("null binder"); return }
            try {
                service.linkToDeath(death, 0); binder = service
                toolkit = IRemoteToolkit.Stub.asInterface(service)
                attach(Syu.SOUND, Syu.SOUND_UPDATES)
                attach(Syu.MAIN, Syu.MAIN_UPDATES)
                attach(Syu.CANBUS, Syu.CAN_UPDATES)
                retryMs = 1000L
                _state.value = LinkState.CONNECTED
                flushWaiting()
            } catch (e: Exception) {
                Log.w(tag, "attach failed", e); onLost("attach failed")
            }
        }
        override fun onServiceDisconnected(name: ComponentName?) = onLost("disconnected")
        override fun onBindingDied(name: ComponentName?) = onLost("binding died")
        override fun onNullBinding(name: ComponentName?) = onLost("null binding")
    }

    /** Main thread only (posts itself there otherwise). */
    fun connect() {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { connect() }; return }
        main.removeCallbacks(reconnect)
        if (bound) return
        _state.value = LinkState.CONNECTING
        val intent = Intent(Syu.ACTION_TOOLKIT).setPackage(Syu.PKG)
        bound = try { context.bindService(intent, conn, Context.BIND_AUTO_CREATE) } catch (e: SecurityException) { false }
        if (!bound) _state.value = LinkState.MISSING
    }

    fun disconnect() {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { disconnect() }; return }
        main.removeCallbacks(reconnect)
        releaseMute()
        callbacks.forEach { (m, cb) -> modules[m]?.let { mod -> codesFor(m).forEach { runCatching { mod.unregister(cb, it) } } } }
        runCatching { binder?.unlinkToDeath(death, 0) }; binder = null
        if (bound) runCatching { context.unbindService(conn) }
        bound = false; modules.clear(); callbacks.clear(); toolkit = null
        executors.values.forEach { it.shutdown() }; executors.clear()
    }

    /**
     * Sends a oneway command on the module's own thread. While the link is down the command waits (newest 64 kept)
     * and goes out after the reconnect; the return value says whether it went out now.
     */
    fun cmd(module: Int, code: Int, vararg ints: Int): Boolean {
        val mod = modules[module]
        if (mod == null) { synchronized(waiting) { if (waiting.size >= 64) waiting.removeFirst(); waiting.addLast(Triple(module, code, ints.copyOf())) }; return false }
        executor(module).execute {
            try { mod.cmd(code, ints, null, null) } catch (e: Exception) { Log.w(tag, "cmd $module/$code failed", e); main.post { onLost("cmd failed") } }
        }
        return true
    }

    /** A command with text arguments (main cmd 185 takes the package name); same thread and same waiting as [cmd]. */
    fun cmdStr(module: Int, code: Int, vararg strs: String): Boolean {
        val mod = modules[module] ?: return false
        executor(module).execute {
            try { mod.cmd(code, null, null, arrayOf(*strs)) } catch (e: Exception) { Log.w(tag, "cmd $module/$code failed", e); main.post { onLost("cmd failed") } }
        }
        return true
    }

    /** Asks the service to push the current values of these codes again. */
    fun refresh(module: Int, codes: IntArray = codesFor(module)) {
        val mod = modules[module] ?: return
        val cb = callbacks[module] ?: return
        executor(module).execute { codes.forEach { runCatching { mod.register(cb, it, 1) } } }
    }

    fun releaseMute() { cmd(Syu.SOUND, Syu.CMD_APP_MUTE, 0, Syu.APP_MUTE_ID) }

    private fun flushWaiting() {
        val list = synchronized(waiting) { waiting.toList().also { waiting.clear() } }
        list.forEach { (m, c, i) -> cmd(m, c, *i) }
    }

    private fun codesFor(module: Int) = when (module) { Syu.SOUND -> Syu.SOUND_UPDATES; Syu.MAIN -> Syu.MAIN_UPDATES; else -> Syu.CAN_UPDATES }

    private fun executor(module: Int) = executors.getOrPut(module) {
        Executors.newSingleThreadExecutor { r -> Thread(r, "syu-m$module").apply { isDaemon = true } }
    }

    private fun attach(module: Int, codes: IntArray) {
        val mod = toolkit?.getRemoteModule(module) ?: throw IllegalStateException("module $module missing")
        modules[module] = mod
        val cb = object : IModuleCallback.Stub() {
            override fun update(updateCode: Int, ints: IntArray?, flts: FloatArray?, strs: Array<String>?) {
                channel.trySend(SyuUpdate(module, updateCode, ints ?: IntArray(0), flts, strs))
            }
        }
        callbacks[module] = cb
        // register with update = 1: the service pushes the current value at once (get() is null on C32107, rule 1)
        executor(module).execute { codes.forEach { c -> runCatching { mod.register(cb, c, 1) } } }
    }

    /** Main thread. Schedules one reconnect, with back-off up to 30 s. */
    private fun onLost(why: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { onLost(why) }; return }
        Log.w(tag, "link lost: $why")
        modules.clear(); callbacks.clear(); toolkit = null
        runCatching { binder?.unlinkToDeath(death, 0) }; binder = null
        if (bound) { runCatching { context.unbindService(conn) }; bound = false }
        _state.value = LinkState.DISCONNECTED
        main.removeCallbacks(reconnect)
        main.postDelayed(reconnect, retryMs)
        retryMs = (retryMs * 2).coerceAtMost(30_000L)
    }
}
