package com.soundstage.dsp.state

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.DynamicsProcessing
import android.media.projection.MediaProjection
import android.os.Build
import android.util.Log
import com.soundstage.dsp.audio.AutoEq
import com.soundstage.dsp.audio.Buzz
import com.soundstage.dsp.audio.Calibration
import com.soundstage.dsp.audio.ChipSpectrumSource
import com.soundstage.dsp.audio.Fft
import com.soundstage.dsp.audio.MediaCaptureSource
import com.soundstage.dsp.audio.Mic
import com.soundstage.dsp.audio.MicMath
import com.soundstage.dsp.audio.MicSource
import com.soundstage.dsp.audio.Place
import com.soundstage.dsp.audio.Rta
import com.soundstage.dsp.audio.Slot
import com.soundstage.dsp.audio.Sweep
import com.soundstage.dsp.audio.Rattle
import com.soundstage.dsp.audio.SweepRun
import com.soundstage.dsp.audio.Trust
import com.soundstage.dsp.audio.SpectrumFrame
import com.soundstage.dsp.audio.VolumeMeasure
import com.soundstage.dsp.audio.RoadMeasure
import com.soundstage.dsp.audio.SpectrumKind
import com.soundstage.dsp.audio.SpectrumSource
import com.soundstage.dsp.audio.TestSignal
import com.soundstage.dsp.audio.leftRightOffsetMs
import com.soundstage.dsp.audio.thdPercent
import com.soundstage.dsp.chip.ChipAccess
import com.soundstage.dsp.data.ImportResult
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetJson
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.data.StockBackup
import com.soundstage.dsp.data.Settings
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.ChipBell
import com.soundstage.dsp.dsp.Coeffs
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.dsp.PassiveModel
import com.soundstage.dsp.ipc.LinkState
import com.soundstage.dsp.ipc.Syu
import com.soundstage.dsp.ipc.SyuClient
import com.soundstage.dsp.ipc.SyuUpdate
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The app's logic. Screens read [state] and call the functions below; nothing in the UI talks to the head unit.
 * Rules from docs/APP_INTEGRATION.md: read every value through register(…, 1) echoes, keep commands in order and paced,
 * confirm each EQ write by its echo, re-apply direct chip writes after head-unit events, release the app mute on exit.
 *
 * Safety rules of this class (docs/AUDIT.md third pass):
 * - One long run at a time (pink noise, volume check, auto-tune, system check). Any screen change, leaving the app or
 *   [stopRun] stops it. A run that changes head-unit settings takes a snapshot first and restores it in `finally`,
 *   also after an error or a cancel; the volume is restored until its echo confirms it.
 * - No value is stepped from "not read" (−1 / null).
 * - An uncaught error stops the test signal and puts the tune (A) back on the chip instead of crashing the app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Controller(private val ctx: Context) {
    private val tag = "Controller"
    private val crash = CoroutineExceptionHandler { _, e -> onCrash(e) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + crash)
    private val saveDispatcher = Dispatchers.IO.limitedParallelism(1)          // preset saves one at a time
    private val syu = SyuClient(ctx)
    val chip = ChipAccess()
    private val store = PresetStore(ctx)
    private val settings = Settings(ctx)

    private val _state = MutableStateFlow(UiState(
        presets = store.load(), activeId = settings.activeId ?: PresetStore.DEFAULT_ID, bId = settings.bId, theme = runCatching { ThemeMode.valueOf(settings.theme.uppercase()) }.getOrDefault(ThemeMode.AUTO),
        driverRight = settings.driverRight, exact = settings.exact,
        vcheck = settings.volBefore?.split('|')?.let { p -> VolumeCheck(done = true, applied = true, before = (p[0].toIntOrNull() ?: -1) to -1, beforeAt = p.getOrNull(1)?.toLongOrNull() ?: 0L) } ?: settings.hkBefore?.split('|')?.let { p -> VolumeCheck(done = true, hkApplied = true, before = -1 to (p[0].toIntOrNull() ?: -1), beforeAt = p.getOrNull(1)?.toLongOrNull() ?: 0L) } ?: VolumeCheck(), motionSetting = settings.motion, reducedMotion = settings.motion != "system" || runCatching { !android.animation.ValueAnimator.areAnimatorsEnabled() }.getOrDefault(false),
        spectrum = runCatching { SpectrumKind.valueOf(settings.spectrum.uppercase()) }.getOrDefault(SpectrumKind.MEDIA),
        speakers = SpeakerState(seatDriver = settings.seatDriver, distL = settings.distL, distR = settings.distR, distEntered = settings.distEntered,
            hpfFront = settings.hpfFront, hpfRear = settings.hpfRear),
        fx = FxState(loudMode = settings.loudMode, loudAmt = settings.loudAmt, refVol = settings.refVol,
            limiter = settings.limiter, compressor = settings.compressor, exactMedia = settings.exactMedia,
            room = com.soundstage.dsp.dsp.Room.of(settings.room).key, roomAmt = settings.roomAmt.coerceIn(10, 100), roomSize = settings.roomSize.coerceIn(50, 150),
            roadOn = settings.roadOn, roadAmt = settings.roadAmt, roadMax = settings.roadMax),
        roadMeasAt = settings.roadMeasAt, rattle = RattleCheck.load(settings.rattle).copy(testVol = settings.rattleVol),
        amp = settings.ampChoice ?: "hk", ampChoice = settings.ampChoice, pf = loadPf(),
        auto = readAutoResult(AutoTune(calibrationName = settings.calibration?.let { settings.calibrationName ?: "Calibration file" })),
        calm = settings.calm, cabinStill = settings.calm, contrastMore = settings.contrastMore, textSpacing = settings.textSpacing,
        software = settings.firmwareDate.takeIf { it > 0 }?.let { softwareText(it) }, softwareChangedAt = settings.firmwareChangedAt,
        notif = notifState(ctx, settings.notifRefusals),
        speakerModels = readModels(), modelEntered = readEntered(), warnings = readWarnings(),
        // the screen and tab come back after a restart (STATE-24)
        // a section stored by an older version maps to its new place (DESIGN.md 10.29.2)
        screen = Screen.fromStored(settings.screen), advanced = settings.advanced.also { settings.dropOldViewKeys() },
        skipVolumeWarning = settings.skipVolumeWarning, skipSystemWarning = settings.skipSystemWarning))
    val state: StateFlow<UiState> = _state
    private val _frame = MutableStateFlow<SpectrumFrame?>(null)
    val frame: StateFlow<SpectrumFrame?> = _frame
    private val _ambient = MutableStateFlow(0.6f)
    /** Cabin light, 0..1: follows the music level (attack 0.08, release 0.02 per frame); holds when no music plays (T8). */
    val ambient: StateFlow<Float> = _ambient

    /** The foreground service adds the microphone type while a measurement runs (Android 14 rule). */
    @Volatile var onMicInUse: ((Boolean) -> Unit)? = null
    /** The service adds the location type while road noise needs the GPS speed (Android 14; DESIGN.md 10.33). */
    @Volatile var onLocationUse: ((Boolean) -> Unit)? = null

    // ---------- chip mirror: what the service reports for each of 32 chip bands (freq, gain raw, Q raw)
    private val chipFreq = IntArray(32) { -1 }
    private val chipGain = IntArray(32) { -1 }
    private val chipQ = IntArray(32) { -1 }
    @Volatile private var chipMode = -1                 // 0 linked, 1 front/rear, as the service reports it
    private val owner = IntArray(32) { -1 }             // chip band → user band index (−1: none)
    private val pending = HashMap<Long, Long>()         // (chip band, command) → time of the write waiting for its echo
    private val sentHpf = HashMap<Int, Int>()           // face → last high-pass sent by the EQ push
    private val pushLock = Mutex()
    private var override: List<Band>? = null            // a temporary curve for the EQ model test (no UI change)
    private var pushJob: Job? = null
    private var startJob: Job? = null
    private var reapplyJob: Job? = null
    @Volatile private var setupUntil = 0L               // no direct chip writes before this time (service setup)
    private var wakeSeen = 0                            // bit 1: settings echo, bit 2: volume echo, after a wake
    private var spectrumSource: SpectrumSource? = null
    private var projection: MediaProjection? = null
    private var dynamics: DynamicsProcessing? = null
    /** DESIGN.md 10.41: the room effect and the values it holds now (sent again only on a change). */
    private var room: com.soundstage.dsp.audio.RoomEffect? = null
    private var roomSent: com.soundstage.dsp.dsp.RoomParams? = null
    private val signal = TestSignal()
    private var calibration: Calibration? = settings.calibration?.let { Calibration.parse(it) }
    /** The calibration file belongs to the USB measurement microphone: never applied to the head-unit microphone (audit P3). */
    private fun cal() = if (Mic.device != null) calFor(true) else null

    fun start() {
        scope.launch { syu.state.collect(::onLink) }
        scope.launch { syu.updates.collect { u -> runCatching { onUpdate(u) }.onFailure { Log.w(tag, "update ${u.module}/${u.code}", it) } } }
        scope.launch(Dispatchers.IO) { probeChip() }
        syu.connect()
        watchConnect()
        applyEffects()
        if (settings.roadOn) startSpeed()
        refreshLocation()
        watchAudioDevices()
    }

    // ---------- "Connecting" has a limit (J1): after 10 s with no service, the view says so, with Try again
    private var connectJob: Job? = null
    private fun watchConnect() {
        connectJob?.cancel()
        connectJob = scope.launch { delay(CONNECT_LIMIT_MS)
            set { s -> val st = s.start; if (st is Start.Reading && !st.service) s.copy(start = Start.NoConnect, softwareChanged = softwareChange()) else s }
            if (_state.value.start is Start.NoConnect) scheduleAutoRetry() }
    }

    /**
     * A start that fails at ACC on (the head-unit service is still in its setup) tries again by itself: every 10 s, at most
     * [AUTO_TRIES] times, so the tune goes back on the chip with the app closed. "Try again" stays for the owner.
     */
    private var autoTries = 0
    private var autoJob: Job? = null
    private fun scheduleAutoRetry() {
        if (autoTries >= AUTO_TRIES || autoJob?.isActive == true) return
        autoJob = scope.launch { delay(AUTO_RETRY_MS); autoRetry(autoTries + 1) }
    }
    private fun autoRetry(n: Int) {
        val st = _state.value.start
        if (st !is Start.NoReply && st !is Start.NoConnect) return
        autoTries = n; retry()
    }
    /** Tests only: the 10 s connect limit ends now. */
    @androidx.annotation.VisibleForTesting internal fun connectLimitForTest() =
        set { s -> val st = s.start; if (st is Start.Reading && !st.service) s.copy(start = Start.NoConnect, softwareChanged = softwareChange()) else s }

    // ---------- a USB microphone plugged in or out while Auto-tune is open is seen at once (J4, TELL-67)
    private var deviceCallback: android.media.AudioDeviceCallback? = null
    private fun watchAudioDevices() {
        if (deviceCallback != null) return
        val cb = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = refreshMics()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = refreshMics()
        }
        runCatching { ctx.getSystemService(AudioManager::class.java).registerAudioDeviceCallback(cb, android.os.Handler(android.os.Looper.getMainLooper())); deviceCallback = cb }
    }
    /** Tests only: an input device came or went (Robolectric has no USB input). */
    @androidx.annotation.VisibleForTesting internal fun audioDevicesChangedForTest() { watchAudioDevices(); deviceCallback?.onAudioDevicesAdded(emptyArray()) ?: refreshMics() }

    /** Releases everything (service shutdown). The tune (A) goes back on the chip first. */
    fun stop() {
        deviceCallback?.let { cb -> runCatching { ctx.getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(cb) } }; deviceCallback = null
        roadJob?.cancel()
        stopRun(); signal.stop(); stopSpectrum(); returnToA(); syu.releaseMute()
        stopSpeed(); dynamics?.release(); dynamics = null; room?.release(); room = null; roomSent = null
        scope.launch { delay(600); syu.disconnect(); chip.close() }
    }

    /**
     * With the HK amp the head-unit rear outputs do not reach the speakers (owner test 2026-12-06): the EQ is always
     * linked, so the rear channels carry the same curve and nothing is edited that cannot be heard.
     */
    private fun set(block: (UiState) -> UiState) = _state.update { block(it).let { s -> if (s.amp == "hk" && !s.linked) s.copy(linked = true, rear = false) else s } }

    /** Tests only: replaces the preset file write (to make it fail). */
    @androidx.annotation.VisibleForTesting internal var saveHook: ((List<Preset>) -> Unit)? = null
    /** Tests only: leaves the start view as after a restart, with the draft of [id] if there is one. */
    @androidx.annotation.VisibleForTesting internal fun enterReadyForTest(id: String) = enterReady(id)

    /** Tests only: puts the controller in a known state without a head unit. */
    @androidx.annotation.VisibleForTesting internal fun setStateForTest(s: UiState) { _state.value = s }

    private fun onCrash(e: Throwable) {
        Log.e(tag, "error in a job", e)
        signal.stop()
        set { it.copy(acousticRunning = false, acousticProgress = null, vcheck = it.vcheck.copy(running = false, progress = null), auto = it.auto.copy(noise = false, measuring = false, error = "Measurement stopped. Start it again.")) }
        onMicInUse?.invoke(false)
        returnToA()
    }

    /**
     * Probe of direct chip access; three tries 10 s apart, never during a service setup. While it runs the views say
     * "Checking" (J1, J9, TELL-67): a refusal is said only when the last try ends. [tries] 1 for "Read again".
     */
    private var probeJob: Job? = null
    private suspend fun probeChip(tries: Int = 3) {
        set { it.copy(probing = true) }
        try {
            repeat(tries) { i ->
                val wait = setupUntil - System.currentTimeMillis(); if (wait > 0) delay(wait)
                if (chip.probe()) { set { it.copy(chipWritable = true, exact = settings.exact) }; scheduleReapply(); runSystemCheck(); return }
                if (i < tries - 1) delay(10_000)
            }
            set { it.copy(chipWritable = false) }
            runSystemCheck()
        } finally { set { it.copy(probing = false) } }
    }
    /** "Read again" in Car setup, Head unit: the check rows and one new probe of direct chip access (J9). */
    fun readAgain() { runSystemCheck(); if (probeJob?.isActive != true) probeJob = scope.launch(Dispatchers.IO) { probeChip(1) } }

    // ================= chip register reader (DESIGN.md 10.31): maps the mixer and surround registers
    private val regDumps = ArrayList<com.soundstage.dsp.chip.RegisterDump>()
    /** Test hook: reads one page (null = no access) in place of the bus. */
    var regPageForTest: ((Int) -> IntArray?)? = null

    /** Reads 0x0000–0x0BFF twice and compares with the read before. Only reads: nothing is written to the chip. */
    fun readRegisters() {
        if (_state.value.regs.reading || !_state.value.chipWritable) return
        set { it.copy(regs = it.regs.copy(reading = true, failed = false)) }
        scope.launch(Dispatchers.IO) {
            val page = regPageForTest ?: chip::readPage
            fun pass(): IntArray? {
                val out = IntArray(com.soundstage.dsp.chip.RegisterDump.COUNT)
                for (p in 0 until com.soundstage.dsp.chip.RegisterDump.COUNT / 256) { (page(p) ?: return null).copyInto(out, p * 256) }
                return out
            }
            val a = pass(); val b = a?.let { pass() }
            if (a == null || b == null) { set { it.copy(regs = it.regs.copy(reading = false, failed = true)) }; return@launch }
            val d = com.soundstage.dsp.chip.RegisterDump.of(regDumps.size + 1, System.currentTimeMillis(), a, b)
            val ch = regDumps.lastOrNull()?.let { com.soundstage.dsp.chip.RegisterDump.changes(it, d) } ?: emptyList()
            regDumps += d
            set { it.copy(regs = RegState(reads = d.number, lastAt = d.at, changed = ch.size, changes = ch.take(RegState.SHOWN))) }
        }
    }
    /** The text file of every read of this session, for "Share registers". Null before the first read. */
    fun registersText(): String? = if (regDumps.isEmpty()) null else com.soundstage.dsp.chip.RegisterDump.fileText(regDumps) + warningsText(_state.value.warnings)

    // ================= start states (J1, J9)
    private fun onLink(s: LinkState) {
        when (s) {
            LinkState.MISSING -> set { it.copy(start = Start.NoService, softwareChanged = softwareChange()) }
            LinkState.CONNECTED -> {
                linkedAt = System.currentTimeMillis()
                set { it.copy(linkLost = false) }
                // the head-unit details were open after a failed start: the app reads first, as at a start (nothing is written)
                if (peek) { peek = false; beginReading() }
                else if (_state.value.start !is Start.Ready) beginReading()
                else { quiet(1500); schedulePush(); scheduleReapply() }
            }
            LinkState.DISCONNECTED -> set { if (it.start is Start.Ready && !it.linkLost) it.copy(linkLost = true, linkLostAt = System.currentTimeMillis()) else it }
            LinkState.CONNECTING -> Unit
        }
    }

    private fun quiet(ms: Long) { setupUntil = System.currentTimeMillis() + ms; chip.quietUntil = setupUntil }

    /**
     * "Try again" on a start view: the button says "Trying again" for at least 600 ms (J1, STATE-02), then the app connects
     * and asks the service for its values again; a failure again shows the count ("Not found (2×)").
     */
    fun retry() {
        if (_state.value.retrying) return
        set { it.copy(retrying = true) }
        scope.launch {
            delay(RETRY_MIN_MS)
            set { it.copy(retrying = false, startTries = it.startTries + 1, start = Start.Reading(0)) }
            syu.connect(); watchConnect()
            if (syu.state.value == LinkState.CONNECTED) { syu.refresh(Syu.SOUND); beginReading() }
            else if (syu.state.value == LinkState.MISSING) set { it.copy(start = Start.NoService, softwareChanged = softwareChange()) }
        }
    }

    @Volatile private var chipId = -1
    private fun beginReading() {
        startJob?.cancel()
        set { it.copy(start = Start.Reading(0)) }
        startJob = scope.launch {
            val t0 = System.currentTimeMillis()
            set { it.copy(start = Start.Reading(0, service = true)) }
            while (isActive && chipId < 0 && System.currentTimeMillis() - t0 < 5000) delay(100)
            when {
                chipId < 0 -> { set { it.copy(start = Start.NoReply, softwareChanged = softwareChange()) }; scheduleAutoRetry(); return@launch }
                chipId != Syu.CHIP_C32107 -> { set { it.copy(start = Start.OtherChip(chipId)) }; return@launch }
            }
            val t1 = System.currentTimeMillis()
            // front/rear mode (1) has 32 bands: read both banks, so the rear EQ is never overwritten
            fun need() = if (chipMode == 1) 32 else 16
            while (isActive && readCount(need()) < need() && System.currentTimeMillis() - t1 < 3000) { set { it.copy(start = Start.Reading(readCount(need()), need(), service = true, chip = true)) }; delay(100) }
            if (readCount(need()) < need()) { set { it.copy(start = Start.NoReply, softwareChanged = softwareChange()) }; scheduleAutoRetry(); return@launch }
            onSettingsRead()
        }
    }

    private fun readCount(n: Int) = (0 until n).count { chipFreq[it] > 0 && chipGain[it] >= 0 && chipQ[it] > 0 }

    private fun chipBand(f: Int, g: Int, q: Int) = StockBackup.chipBands(listOf(Triple(f, g, q)))[0]
    /** The stock equalizer app's curve of 5 Dec (docs/HEADUNIT_AUDIO.md 8.2), "All" mode: one curve, no rear bank. */
    private fun snapshotBackup() = StockBackup(StockBackup.SNAPSHOT_AT, StockBackup.chipBands(StockBackup.SNAPSHOT_RAW), null)
    /** The bands the service holds, in standard RBJ terms (the service's Q is converted, see [Eq.SERVICE_ALPHA_SCALED]). */
    private fun bankBands(base: Int) = (base until base + 16).map { chipBand(chipFreq[it], chipGain[it], chipQ[it]) }

    /** The head-unit equalizer as the last read found it: front, rear (null when linked). "Show" and "Keep" load it. */
    @Volatile private var headUnitRead: Pair<List<Band>, List<Band>?>? = null

    private fun onSettingsRead() {
        val split = chipMode == 1
        val live = bankBands(0) to (if (split) bankBands(16) else null)
        headUnitRead = live
        // the read-only preset is the stock equalizer before the app wrote to it (DESIGN.md 10.39): stored at the first read;
        // an install from before 0.3.10 gets the 5 Dec read of the stock equalizer app, because its later reads show the app's own curve
        val backup = StockBackup.fromJson(settings.stockBackup)
            ?: (if (!settings.firstRunDone) StockBackup(System.currentTimeMillis(), live.first, live.second) else snapshotBackup())
                .also { settings.stockBackup = it.toJson() }
        val stock = backup.preset()
        // once, after the update: "Auto-tune 17 Dec" goes on A at this start; from then on the last preset in use (owner
        // 2026-12-21, 10.40). Nothing is put at risk for it: not when the preset in use has unsaved changes (they stay with
        // their preset), and not when "Auto-tune 17 Dec" is on B (B keeps its preset)
        if (!settings.dec17Started) { settings.dec17Started = true
            val unsaved = settings.activeId?.let { readDraft(it) } != null
            if (settings.firstRunDone && !unsaved && settings.bId != PresetStore.DEFAULT_ID && _state.value.presets.any { it.id == PresetStore.DEFAULT_ID })
                settings.activeId = PresetStore.DEFAULT_ID }
        val fp = firmware()
        val old = settings.firmware
        // every preset but the old stock entry stays, the read-only "Flat" too (it was dropped here before 0.3.11)
        set { s -> s.copy(presets = listOf(stock) + s.presets.filter { it.id != StockBackup.ID }, linked = !split) }
        when {
            !settings.firstRunDone -> set { it.copy(start = Start.Read(if (split) 32 else 16), activeId = "stock", bands = stock.bands, bandsRear = stock.rear ?: stock.bands, savedBands = stock.bands) }
            old != null && old != fp -> {
                val tune = _state.value.presets.firstOrNull { it.id == settings.activeId && it.kind == PresetKind.USER }
                if (tune != null) { val (from, to) = firmwareChange(old, fp, settings.firmwareDate, Build.TIME)
                    set { it.copy(start = Start.Updated(from, to, tune.name)) } }
                else enterReady("stock")
            }
            else -> enterReady(settings.activeId ?: PresetStore.DEFAULT_ID)
        }
        // the software and the day it changed stay readable in Car setup, Head unit (J9, STATE-20)
        if (old != null && old != fp) settings.firmwareChangedAt = System.currentTimeMillis()
        settings.firmware = fp; settings.firmwareDate = Build.TIME
        set { it.copy(software = softwareText(Build.TIME), softwareChangedAt = settings.firmwareChangedAt, softwareChanged = null) }
    }

    /**
     * After a failed read (J9): the software now against the one stored at the last good read, as "built 20 Nov" to "built
     * 4 Dec 2026"; null when it is the same or nothing is stored.
     */
    private fun softwareChange(): Pair<String, String>? {
        val old = settings.firmware ?: return null; val now = firmware()
        return if (old == now) null else firmwareChange(old, now, settings.firmwareDate, Build.TIME)
    }

    private fun firmware(): String {
        val ms = runCatching { ctx.packageManager.getPackageInfo(Syu.PKG, 0).versionName }.getOrDefault("?")
        return "${Build.DISPLAY} / ms $ms"
    }

    /** Leaves the start view with a preset in use. */
    private fun enterReady(presetId: String, keepDraft: Boolean = true, read: Pair<List<Band>, List<Band>?>? = null) {
        settings.firstRunDone = true; autoTries = 0
        // A gets the start preset; B keeps its preset, and A and B never hold the same one (owner 2026-12-21, 10.40)
        val ps = _state.value.presets.filter { it.id != _state.value.bId }.ifEmpty { _state.value.presets }
        val p = ps.firstOrNull { it.id == presetId } ?: ps.firstOrNull { it.id == PresetStore.DEFAULT_ID } ?: ps.first()
        settings.activeId = p.id
        // unsaved edits of this preset from before a restart come back, shown as ", changed" (audit T2); [read]: the
        // head-unit equalizer on top of the stock preset, so a difference from the stock preset shows as ", changed" (10.39)
        val d = read?.takeIf { p.id == StockBackup.ID } ?: if (keepDraft) readDraft(p.id) else null
        if (!keepDraft) settings.draft = null
        // the selected band comes back after a restart (STATE-24)
        val bands = d?.first ?: p.bands
        set { it.copy(start = Start.Ready, activeId = p.id, bands = bands, bandsRear = d?.second ?: p.rear ?: p.bands, savedBands = p.bands,
            linked = if (p.rear != null || d?.second != null) false else it.linked, sel = settings.sel.coerceIn(0, (bands.size - 1).coerceAtLeast(0))) }
        if (read != null && p.id == StockBackup.ID) writeDraft()        // kept over a restart (10.39)
        schedulePush()
        runSystemCheck()
    }

    /** "Show the head-unit equalizer": the stock preset with the head unit's bands of the last read; a difference shows as ", changed". */
    fun showCurrentEq() = enterReady("stock", keepDraft = false, read = headUnitRead)
    /**
     * "Show the head-unit details" on a failed start (J9): Car setup, Head unit, read only. Nothing is written to the head unit
     * ([peek]); when the service connects, the app reads the head-unit equalizer first, as at a start.
     */
    @Volatile private var peek = false
    fun showHeadUnitDetails() {
        peek = true
        set { it.copy(start = Start.Ready, screen = Screen.SETTINGS, sheet = null, linkLost = true, linkLostAt = System.currentTimeMillis(), retrying = false) }
        runSystemCheck()
    }
    /**
     * "Keep the head-unit equalizer" after an update (J9): the head-unit equalizer stays in use, and the unsaved changes of
     * the owner's preset stay stored: they come back when that preset is loaded (STATE-21, STATE-07).
     */
    fun keepHeadUnitSettings() = enterReady("stock", keepDraft = true, read = headUnitRead)

    private fun readModels(): Map<String, String> = runCatching { val o = JSONObject(settings.speakerModels ?: return DEFAULT_MODELS)
        DEFAULT_MODELS.mapValues { (k, v) -> o.optString(k, v).ifBlank { v } } }.getOrDefault(DEFAULT_MODELS)
    /** The places with an entered model; before 0.1.7 a stored model that differs from the example counts as entered. */
    private fun readEntered(): Map<String, Boolean> {
        val keys = settings.modelsEntered ?: readModels().filter { (k, v) -> DEFAULT_MODELS[k] != v }.keys
        return DEFAULT_MODELS.keys.associateWith { it in keys }
    }
    /** A speaker model typed by the owner (DATA-10, TELL-12): from now on it shows "Entered, not read from the car". */
    fun setSpeakerModel(key: String, name: String): Boolean {
        val n = name.trim().take(40); if (n.isEmpty() || key !in DEFAULT_MODELS) return false
        val m = _state.value.speakerModels + (key to n)
        val e = _state.value.modelEntered + (key to true)
        settings.speakerModels = JSONObject(m as Map<*, *>).toString()
        settings.modelsEntered = e.filterValues { it }.keys
        set { it.copy(speakerModels = m, modelEntered = e, dialog = null) }; return true
    }

    // ---------- warning counts (STATE-50): on this head unit only; the app has no network permission
    private fun readWarnings(): Map<String, WarnCount> = runCatching { val o = JSONObject(settings.warnCounts ?: return emptyMap())
        o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> WarnCount(a.optInt(0), a.optInt(1), a.optInt(2)) } } }.getOrDefault(emptyMap())
    private fun countWarning(id: String, f: (WarnCount) -> WarnCount) {
        _state.update { s -> s.copy(warnings = s.warnings + (id to f(s.warnings[id] ?: WarnCount()))) }
        val w = _state.value.warnings
        settings.warnCounts = JSONObject().apply { w.forEach { (k, c) -> put(k, org.json.JSONArray(listOf(c.shown, c.accepted, c.overridden))) } }.toString()
    }
    /** Warning [id] (DESIGN.md 10.10: "W01" … "W30") came into view. Call it once per appearance, not per frame. */
    fun warningShown(id: String) = countWarning(id) { it.copy(shown = it.shown + 1) }
    /** The user heeded warning [id]: changed the setting, cancelled, or saved first. */
    fun warningAccepted(id: String) = countWarning(id) { it.copy(accepted = it.accepted + 1) }
    /** The user went on past warning [id]. */
    fun warningOverridden(id: String) = countWarning(id) { it.copy(overridden = it.overridden + 1) }
    /** The warning ID of a dialog (W01 to W03), or null. */
    private fun warnId(d: Dialog?) = when (d) { is Dialog.Unsaved -> "W01"; Dialog.VolumeCheckWarning -> "W02"; Dialog.SystemCheckWarning -> "W03"; else -> null }

    /** An auto-tune result that was not saved before a restart comes back on the Review step (STATE-24). */
    private fun readAutoResult(a: AutoTune): AutoTune = runCatching {
        val o = JSONObject(settings.autoResult ?: return a)
        fun nums(k: String) = o.getJSONArray(k).let { j -> DoubleArray(j.length()) { j.getDouble(it) } }
        val r = o.getJSONArray("result").let { j -> List(j.length()) { PresetJson.bandFromJson(j.getJSONObject(it)) } }
        a.copy(step = 3, freqs = nums("freqs"), measured = nums("measured"), result = r, errBefore = o.getDouble("before"), errAfter = o.getDouble("after"),
            target = o.optString("target", a.target), usbMic = o.optBoolean("usb", a.usbMic),
            // the measurement time (TELL-28): 0 for a result stored before 0.1.7 ("Measured: time not known")
            measuredAt = o.optLong("at", 0L), raw = if (o.has("raw")) nums("raw") else null, sigma0 = if (o.has("sigma0")) nums("sigma0") else null, place = if (o.has("place")) nums("place") else null,
            sigma = if (o.has("sigma")) nums("sigma") else null, effect = if (o.has("effect")) nums("effect") else null,
            rightLateMs = o.optDouble("late").takeIf { !it.isNaN() }, leftLouderDb = o.optDouble("louder").takeIf { !it.isNaN() }, lateOwnMs = o.optDouble("lateOwn").takeIf { !it.isNaN() }, delaySet = o.optBoolean("delaySet"))
    }.getOrDefault(a)
    private fun writeAutoResult(a: AutoTune) {
        val r = a.result; val f = a.freqs; val m = a.measured
        settings.autoResult = if (r == null || f == null || m == null) null else JSONObject().put("freqs", org.json.JSONArray(f.toList())).put("measured", org.json.JSONArray(m.toList()))
            .put("result", org.json.JSONArray(r.map(PresetJson::bandToJson))).put("before", a.errBefore).put("after", a.errAfter).put("target", a.target).put("usb", a.usbMic)
            .put("at", a.measuredAt).apply { listOf("raw" to a.raw, "sigma0" to a.sigma0, "place" to a.place, "sigma" to a.sigma, "effect" to a.effect).forEach { (k, v) -> v?.let { put(k, org.json.JSONArray(it.toList())) } }
                a.rightLateMs?.let { put("late", it) }; a.leftLouderDb?.let { put("louder", it) }; a.lateOwnMs?.let { put("lateOwn", it) } }.put("delaySet", a.delaySet).toString()
    }
    /** Tests only: the unsaved result as a restart reads it. */
    @androidx.annotation.VisibleForTesting internal fun autoResultForTest(a: AutoTune) { writeAutoResult(a) }

    /** The unsaved bands of preset [id] from before a restart: front, rear (null when linked). */
    private fun readDraft(id: String): Pair<List<Band>, List<Band>?>? = runCatching {
        val o = JSONObject((if (id == StockBackup.ID) settings.stockDraft else settings.draft) ?: return null)
        if (o.getString("id") != id) return null
        fun arr(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { PresetJson.bandFromJson(a.getJSONObject(it)) } }
        (arr("bands") ?: return null) to arr("rear")
    }.getOrNull()

    /** Keeps the unsaved edits over a restart; cleared when they are saved, discarded or another preset is loaded. */
    private fun writeDraft() {
        val s = _state.value
        if (s.start !is Start.Ready) return
        val v = if (!s.dirty) null else JSONObject().put("id", s.activeId)
            .put("bands", org.json.JSONArray(s.bands.map(PresetJson::bandToJson)))
            .apply { if (!s.linked) put("rear", org.json.JSONArray(s.bandsRear.map(PresetJson::bandToJson))) }.toString()
        // the stock preset has its own slot: the kept head-unit equalizer never replaces the changes of the owner's preset (10.39)
        if (s.activeId == StockBackup.ID) settings.stockDraft = v else settings.draft = v
    }
    fun applyTuneAfterUpdate() = enterReady(settings.activeId ?: "stock")

    // ================= updates from the service
    private fun onUpdate(u: SyuUpdate) {
        when (u.module) {
            Syu.SOUND -> onSound(u)
            Syu.MAIN -> onMain(u)
            Syu.CANBUS -> onCan(u)
        }
    }

    private fun onSound(u: SyuUpdate) {
        when (u.code) {
            Syu.UP_CHIP_ID -> { chipId = u.int(0); wakeEcho(1) }
            Syu.UP_EQ_GAIN -> echo(u.int(0), chipGain, u.int(1), Syu.CMD_EQ_GAIN)
            Syu.UP_EQ_FREQ -> echo(u.int(0), chipFreq, u.int(1), Syu.CMD_EQ_FREQ)
            Syu.UP_EQ_Q -> echo(u.int(0), chipQ, u.int(1), Syu.CMD_EQ_Q)
            // the chip's mode is mirrored; the user's Linked/Front/Rear choice is not changed by it after the start
            Syu.UP_EQ_MODE -> { chipMode = u.int(0); if (_state.value.start !is Start.Ready) set { it.copy(linked = u.int(0) != 1) } }
            Syu.UP_VOLUME -> {
                set { it.copy(volume = it.volume.copy(huVol = u.int(0))) }; wakeEcho(2)
                if (_state.value.fx.loudMode == "app") schedulePush() else scheduleReapply()
            }
            Syu.UP_MUTE -> scheduleReapply()
            Syu.UP_VOL_OFFSET -> if (u.ints.isNotEmpty()) set { it.copy(volume = it.volume.copy(offsetUi = u.ints.last()),
                // "Applied" only when the head unit echoes the suggested offset (audit P13)
                vcheck = when {
                    it.vcheck.sending && u.ints.last() == it.vcheck.sugOffset -> it.vcheck.copy(sending = false, applied = true, sendFailed = false)
                    it.vcheck.restoring && u.ints.last() == it.vcheck.before?.first -> { settings.volBefore = null; it.vcheck.copy(restoring = false, applied = false, sendFailed = false) }
                    else -> it.vcheck }) }
            Syu.UP_LOUDNESS -> set { it.copy(fx = it.fx.copy(chipLoudness = u.int(0) == 1)) }
            Syu.UP_SURROUND -> { set { it.copy(speakers = it.speakers.copy(surround = u.int(0) == 1)) }; keepAlignment() }
            Syu.UP_HPF -> {
                val ch = u.int(0); val hz = u.int(1)
                val front = ch == Syu.FACE_FRONT || ch == 65552; val rear = ch == Syu.FACE_REAR || ch == 131088
                if (front) sentHpf[Syu.FACE_FRONT] = hz; if (rear) sentHpf[Syu.FACE_REAR] = hz
                // the echo is the Speakers base value only while no Low cut band raises it
                if (_state.value.speakers.lowCutHz == null) {
                    if (front) { settings.hpfFront = hz; set { it.copy(speakers = it.speakers.copy(hpfFront = hz)) } }
                    if (rear) { settings.hpfRear = hz; set { it.copy(speakers = it.speakers.copy(hpfRear = hz)) } }
                }
            }
            Syu.UP_SUB_ON -> set { it.copy(speakers = it.speakers.copy(subOn = u.int(0) == 1)) }
            Syu.UP_SUB_LEVEL -> set { it.copy(speakers = it.speakers.copy(subLevel = u.int(0))) }
            Syu.UP_SUB_FILTER -> set { it.copy(speakers = when (u.int(0)) { 256 -> it.speakers.copy(subHpf = u.int(1)); 0 -> it.speakers.copy(subLpf = u.int(1)); else -> it.speakers }) }
            Syu.UP_DELAY -> if (u.ints.size >= 2) set { it.copy(speakers = it.speakers.copy(delays = it.speakers.delays + (u.int(0) to u.int(1)))) }
            Syu.UP_P2B_ON -> set { it.copy(fx = it.fx.copy(p2bOn = u.int(0) == 1)) }
            Syu.UP_P2B_GAIN -> set { it.copy(fx = if (u.int(0) == Syu.FACE_REAR) it.fx.copy(p2bGainR = u.int(1)) else it.fx.copy(p2bGainF = u.int(1))) }
            Syu.UP_P2B_FREQ -> if (u.int(0) != Syu.FACE_REAR) set { it.copy(fx = it.fx.copy(p2bFreq = u.int(1))) }
            Syu.UP_SPEED_VOL -> set { it.copy(fx = it.fx.copy(speedVol = u.int(0))) }
            Syu.UP_BAL_FADE -> if (u.ints.size >= 2) set { it.copy(balFade = u.int(0) to u.int(1)) }
        }
    }

    private fun key(band: Int, cmd: Int) = band.toLong() shl 8 or cmd.toLong()

    private fun echo(band: Int, arr: IntArray, v: Int, cmd: Int) {
        if (band !in 0 until 32) return
        arr[band] = v
        synchronized(pending) { pending.remove(key(band, cmd)) }
        val user = owner[band].let { if (it >= 0 && band >= 16) 1000 + it else it }
        set { s -> if (user in s.unconfirmed) s.copy(unconfirmed = s.unconfirmed - user) else s }
        scheduleReapply()
    }

    /** After a wake, the service's setup ends when its settings (update 1) and volume (update 2) are sent; then 1 s. */
    private fun wakeEcho(bit: Int) {
        if (wakeSeen < 0) return
        wakeSeen = wakeSeen or bit
        // the service restores its own copy of the EQ at a wake; the full tune (A) goes back on the chip after it
        if (wakeSeen == 3) { wakeSeen = -1; quiet(1000); scope.launch { delay(1100); schedulePush() }; scheduleReapply(1100) }
    }

    private fun onMain(u: SyuUpdate) {
        when (u.code) {
            Syu.UP_SOURCE -> { val was = _state.value.source; val now = u.int(0); set { it.copy(source = now) }
                if (now == 2 && was != 2) onCallStart() else if (now != 2 && was == 2) onCallEnd()
                scheduleReapply() }
            Syu.UP_VOICE, Syu.UP_NAV_VOICE -> if (u.int(0) == 1) pauseMeasure("Paused during a voice prompt")
            Syu.UP_STANDBY -> if (u.int(0) == 1) stopRun()
            Syu.UP_WAKE, Syu.UP_ACC -> if (u.int(0) == 0) offSeen = true else if (u.int(0) == 1) {
                wakeSeen = 0; quiet(15_000)                      // until the setup echoes arrive (wakeEcho), at most 15 s
                if (offSeen || System.currentTimeMillis() - linkedAt > LINK_PUSH_MS) startHkVolume() else holdHkVolume()   // else: the first values after a new link, no start
                offSeen = false; readHkAgain()
                // a start that failed while the head unit slept reads again after the service setup, with no tap
                if (_state.value.start.let { it is Start.NoReply || it is Start.NoConnect }) scope.launch { delay(WAKE_READ_MS); autoRetry(0) }
            }
            Syu.UP_REVERSE -> { reverseOn = u.int(0) == 1; scheduleReapply() }
            Syu.UP_CUSTOM_APP -> { customApp = u.strs?.firstOrNull(); undoMuteFade() }
        }
    }

    // ---------- phone call (head-unit source 2): the call audio never goes into a measurement or an analysis
    /**
     * A call started: the Mic and Media spectrum stop (the choice stays; "Paused during the call" at the spectrum), a
     * running volume check or system check stops through [stopRun] (its `finally` restores the volume and the tune) with
     * the result line [Msg.CALL_STOPPED], the auto-tune test sound stops, and an auto-tune measurement pauses.
     */
    private fun onCallStart() {
        val s = _state.value
        if (s.vcheck.running || s.acousticRunning || s.rattle.running || s.rattle.tone != null) { stopReason = Msg.CALL_STOPPED; stopRun() }
        else if (s.auto.noise) { setNoise(false); set { it.copy(auto = it.auto.copy(error = Msg.CALL_SOUND_STOPPED)) } }
        pauseMeasure(Msg.CALL_PAUSED)
        if (s.spectrum == SpectrumKind.MIC || s.spectrum == SpectrumKind.MEDIA) {
            stopSource(); set { it.copy(spectrumPaused = Msg.CALL_PAUSED, spectrumNote = null) }
        }
    }
    /** The call ended: the spectrum starts again if it was on before the call. A check does not start again by itself. */
    private fun onCallEnd() {
        set { it.copy(spectrumPaused = null, auto = if (it.auto.error == Msg.CALL_SOUND_STOPPED) it.auto.copy(error = null) else it.auto) }
        if (spectrumWanted) restartSpectrum()
        alignAgainAt = 0; keepAlignment()
    }
    /** Tests only: the head unit reports the surround stage on or off. */
    @androidx.annotation.VisibleForTesting internal fun surroundForTest(on: Boolean) = onSound(SyuUpdate(Syu.SOUND, Syu.UP_SURROUND, intArrayOf(if (on) 1 else 0), null, null))
    /** Tests only: the head unit reports source [src] (2 = a phone call). */
    @androidx.annotation.VisibleForTesting internal fun sourceForTest(src: Int) = onMain(SyuUpdate(Syu.MAIN, Syu.UP_SOURCE, intArrayOf(src), null, null))

    /** Tests only: the head unit goes to sleep or wakes. */
    @androidx.annotation.VisibleForTesting internal fun wakeForTest(on: Boolean) = onMain(SyuUpdate(Syu.MAIN, Syu.UP_WAKE, intArrayOf(if (on) 1 else 0), null, null))
    /** Tests only: the head unit reports a value of the HK amp. */
    @androidx.annotation.VisibleForTesting internal fun canForTest(code: Int, v: Int) = onCan(SyuUpdate(Syu.CANBUS, code, intArrayOf(v), null, null))

    private fun onCan(u: SyuUpdate) {
        val v = u.int(0)
        val came = u.code == Syu.UP_HK_PRESENT && v == 1 && !_state.value.hk.present
        // the amp read a written value back: "Sent, not confirmed" goes (J6)
        val item = when (u.code) { Syu.UP_HK_VOL -> Syu.HK_ITEM_VOL; Syu.UP_HK_FADE -> Syu.HK_ITEM_FADE; Syu.UP_HK_BAL -> Syu.HK_ITEM_BAL
            Syu.UP_HK_BASS -> Syu.HK_ITEM_BASS; Syu.UP_HK_MID -> Syu.HK_ITEM_MID; Syu.UP_HK_TREBLE -> Syu.HK_ITEM_TREBLE; else -> -1 }
        if (item >= 0) set { s -> if (item in s.hkSent) s.copy(hkSent = s.hkSent - item) else s }
        set { s ->
            when (u.code) {
                Syu.UP_CAR_ID -> s.copy(carProtocol = v and 0xFFFF)
                Syu.UP_HK_PRESENT -> s.copy(hk = s.hk.copy(present = v == 1), hkAskAt = if (v == 1 && !s.hk.known && s.hkAskAt == 0L) System.currentTimeMillis() else s.hkAskAt)
                Syu.UP_HK_VOL -> s.copy(hk = s.hk.copy(vol = v))
                Syu.UP_HK_FADE -> s.copy(hk = s.hk.copy(fade = v))
                Syu.UP_HK_BAL -> s.copy(hk = s.hk.copy(bal = v))
                Syu.UP_HK_BASS -> s.copy(hk = s.hk.copy(bass = v))
                Syu.UP_HK_MID -> s.copy(hk = s.hk.copy(mid = v))
                Syu.UP_HK_TREBLE -> s.copy(hk = s.hk.copy(treble = v))
                else -> s
            }
        }
        if (came) holdHkVolume()                                         // the amp appears: at the start of the app, or after its own sleep
        if (u.code == Syu.UP_HK_VOL) keepHkVolume()
    }

    /** The amp volume that the app holds (DESIGN.md 10.49): 50 from each start; a tap on the stepper counts until the next start. Never stored. */
    private var hkTarget = HK_VOL_DEFAULT
    private var hkHoldJob: Job? = null; private var hkFixJob: Job? = null; private var hkFixes = 0
    private var offSeen = false; private var linkedAt = 0L
    /** The unit of the write plan [HK_WRITES]; the tests make it short. */
    @androidx.annotation.VisibleForTesting internal var hkRetryMs = 3000L
    private fun hkReady() = _state.value.let { it.hk.present && it.amp == "hk" && !it.vcheck.running && !it.acousticRunning && !it.rattle.running }
    private fun sendHkVolume() { syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, Syu.HK_ITEM_VOL, hkTarget) }

    /** A start of the car: the amp volume is 50 again, whatever it was before. */
    private fun startHkVolume() {
        hkTarget = HK_VOL_DEFAULT; settings.hkBefore = null
        set { s -> if (s.vcheck.hkApplied) s.copy(vcheck = s.vcheck.copy(hkApplied = false)) else s }
        holdHkVolume()
    }
    /**
     * Writes the amp volume at each time of [HK_WRITES], also when the screen already shows it: that value can be from before the sleep, and the
     * amp can still sleep when the first write arrives.
     */
    private fun holdHkVolume() {
        hkFixes = 0; hkHoldJob?.cancel()
        hkHoldJob = scope.launch { for (gap in HK_WRITES) { delay(gap * hkRetryMs); if (hkReady()) { sendHkVolume(); delay(hkRetryMs / 3); readHkAgain() } } }
    }
    /**
     * The amp reports a volume that the app did not set: it goes back, at any time of the drive, and the report is never taken as the owner's
     * choice. At most [HK_FIX_TRIES] writes until the amp reads the volume back, so an amp that refuses it gets no endless writes.
     */
    private fun keepHkVolume() {
        val v = _state.value.hk.vol
        if (v == hkTarget) { hkFixes = 0; return }
        if (v < 0 || !hkReady() || hkFixJob?.isActive == true) return
        hkFixJob = scope.launch {
            while (hkFixes < HK_FIX_TRIES) {
                delay(hkRetryMs / 3)                                     // the report of an earlier tap can still be on its way
                if (_state.value.hk.vol == hkTarget || !hkReady()) return@launch
                hkFixes++; sendHkVolume(); delay(hkRetryMs / 3); readHkAgain(); delay(hkRetryMs / 3)
            }
        }
    }

    // ================= EQ: service (layer A) and exact slots (layer C)
    /** Debounced: sends the shown curve to the chip after 120 ms without edits. */
    private fun schedulePush() {
        pushJob?.cancel()
        pushJob = scope.launch { delay(120); push() }
    }

    private fun curveFor(s: UiState) = override ?: s.shownBands

    /**
     * One push at a time (mutex). Order: EQ mode (only when it changes), then all frequencies, all Qs, all gains, so the
     * commands for one band are more than 100 ms apart (the service keeps only the last command per band in 100 ms).
     */
    private suspend fun push() = pushLock.withLock {
        val s = _state.value
        if (s.start !is Start.Ready || peek) return@withLock
        val exact = s.exact && s.chipWritable
        val single = s.linked || s.ab != Ab.A || override != null
        val banks = if (single) listOf(0 to curveFor(s)) else listOf(0 to s.bands, 16 to s.bandsRear)
        val mode = if (single) 0 else 1
        if (mode != chipMode) { syu.cmd(Syu.SOUND, Syu.CMD_EQ_MODE, mode); chipMode = mode; delay(300) }   // a mode change rewrites every band
        val dyn = dynamicBands(s)
        var dropped = false
        val plan = ArrayList<Pair<Int, ChipBell>>()
        for ((base, bands) in banks) {
            val user = serviceBells(bands, exact)
            val extra = if (exact) dyn.map { ChipBell(it.freq.roundToInt(), 12, Eq.qRaw(it.q)) }   // exact: neutral bells, the shelf goes to the slot only
                        else Eq.toChipBells(dyn)
            val all = if (user.size + extra.size <= 16) user + extra else { dropped = dyn.isNotEmpty(); user.take(16) }
            var k = base
            bands.forEachIndexed { j, b -> if (b.on && b.type != BandType.LOW_CUT) repeat(if (!exact && (b.type == BandType.LOW_SHELF || b.type == BandType.HIGH_SHELF)) 2 else 1) { if (k < base + 16) owner[k++] = j } }
            while (k < base + 16) owner[k++] = -1
            for (i in 0 until 16) plan += (base + i) to (all.getOrNull(i) ?: ChipBell(DEFAULT_FC[i], 12, 14))
        }
        for ((ch, b) in plan) if (chipFreq[ch] != b.freq) send(ch, Syu.CMD_EQ_FREQ, b.freq)
        for ((ch, b) in plan) if (chipQ[ch] != b.qRaw) send(ch, Syu.CMD_EQ_Q, b.qRaw)
        for ((ch, b) in plan) if (chipGain[ch] != b.gainRaw) send(ch, Syu.CMD_EQ_GAIN, b.gainRaw)
        // high-pass: the higher of the Speakers value and a Low cut band; both pairs when linked; sent only on change
        val lowFront = Eq.lowCut(banks[0].second)?.roundToInt(); val lowRear = if (banks.size > 1) Eq.lowCut(banks[1].second)?.roundToInt() else lowFront
        sendHpf(Syu.FACE_FRONT, maxOf(s.speakers.hpfFront.takeIf { it > 0 } ?: 20, lowFront ?: 0), lowFront != null || s.speakers.hpfFront > 0)
        sendHpf(Syu.FACE_REAR, maxOf(s.speakers.hpfRear.takeIf { it > 0 } ?: 20, lowRear ?: 0), lowRear != null || s.speakers.hpfRear > 0)
        set { it.copy(chipError = if (exact) 0.0 else Eq.chipError(curveFor(s)), dynamicDropped = dropped,
            speakers = it.speakers.copy(lowCutHz = lowFront ?: lowRear)) }
        applyEffects()
        watchEchoes()
        scheduleReapply(400)
    }

    private suspend fun sendHpf(face: Int, hz: Int, known: Boolean) {
        if (!known || sentHpf[face] == hz) return
        sentHpf[face] = hz; syu.cmd(Syu.SOUND, Syu.CMD_HPF, face, hz.coerceIn(20, 500)); delay(20)
    }

    /** With exact filters each user band gets its own chip band (the slot is then overwritten); otherwise shelves use two. */
    private fun serviceBells(bands: List<Band>, exact: Boolean): List<ChipBell> =
        if (!exact) Eq.toChipBells(bands)
        else bands.filter { it.on && it.type != BandType.LOW_CUT }.map { b ->
            val g = Eq.gainRaw(if (b.type == BandType.NOTCH) -12.0 else b.gain)
            ChipBell(b.freq.roundToInt(), g, Eq.qRaw(Eq.serviceQ(if (b.type == BandType.NOTCH) maxOf(4.0, b.q) else b.q, g - 12)))
        }

    private suspend fun send(ch: Int, cmd: Int, v: Int) {
        synchronized(pending) { pending[key(ch, cmd)] = System.currentTimeMillis() }
        syu.cmd(Syu.SOUND, cmd, ch, v)
        delay(20)                                    // APP_INTEGRATION §1 rule 5
    }

    @Volatile private var lateChip: Set<Int> = emptySet()
    /** "Send again": forgets what the chip reported for the late bands, so the next push writes them again. */
    fun resendUnconfirmed() {
        for (ch in lateChip) { chipFreq[ch] = -1; chipQ[ch] = -1; chipGain[ch] = -1 }
        synchronized(pending) { pending.clear() }
        set { it.copy(unconfirmed = emptySet()) }; schedulePush()
    }

    /** A band whose echo has not come back in 1.5 s is shown as not confirmed (finding A8). */
    private fun watchEchoes() = scope.launch {
        delay(1500)
        val late = synchronized(pending) { pending.filterValues { System.currentTimeMillis() - it >= 1400 }.keys.map { (it shr 8).toInt() }.toSet() }
        lateChip = late
        val users = late.filter { owner[it] >= 0 }.map { if (it >= 16) 1000 + owner[it] else owner[it] }.toSet()
        if (users.isNotEmpty()) set { it.copy(unconfirmed = it.unconfirmed + users) }
    }

    /**
     * Bands the app adds on top of the tune: loudness that follows the head-unit volume (ISO 226 trend, scaled by the
     * amount) and the road-noise bass boost that follows the GPS speed. With exact filters they go only to the chip's
     * slots (not stored by the service), so they never stay after the app stops.
     */
    private fun dynamicBands(s: UiState): List<Band> {
        if (s.ab == Ab.BYPASS || override != null) return emptyList()
        val out = ArrayList<Band>()
        if (s.fx.loudMode == "app" && s.volume.huVol >= 0) {
            val k = ((s.fx.refVol - s.volume.huVol).coerceAtLeast(0) / 10.0) * (s.fx.loudAmt / 100.0)
            if (k > 0) { out += Band(BandType.LOW_SHELF, 100.0, (9.4 * k).coerceAtMost(12.0), 0.7); out += Band(BandType.HIGH_SHELF, 10_000.0, (3.2 * k).coerceAtMost(6.0), 0.7) }
        }
        s.fx.roadBand()?.let { out += it }
        return out
    }

    /** Chip bands the tune and the dynamic bands need. */
    private fun chipBandsNeeded(s: UiState, bands: List<Band>): Int {
        val exact = s.exact && s.chipWritable
        val dyn = dynamicBands(s)
        return Eq.chipCount(bands, exact) + if (exact) dyn.size else Eq.toChipBells(dyn).size
    }

    // ---------- road noise: the speed comes from the head unit's GPS (no speed signal from the car is known)
    private var lastRoad = 0.0
    private var speedOn = false
    private val speedListener = android.location.LocationListener { loc ->
        val kmh = if (loc.hasSpeed()) loc.speed * 3.6 else null
        set { it.copy(fx = it.fx.copy(speedKmh = kmh, speedNote = null)) }
        val b = _state.value.fx.roadBoost()
        if (abs(b - lastRoad) >= 0.5) { lastRoad = b; schedulePush() }
    }
    @android.annotation.SuppressLint("MissingPermission")
    fun startSpeed(): Boolean {
        if (speedOn) return true
        val lm = ctx.getSystemService(android.location.LocationManager::class.java)
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            set { it.copy(fx = it.fx.copy(speedNote = "No GPS speed: location is not allowed for the app.")) }; return false }
        return try {
            lm.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER, 1000L, 0f, speedListener, android.os.Looper.getMainLooper())
            speedOn = true; true
        } catch (e: Exception) {
            // the cause is not known here: say what happened, not a guess (COPY-07)
            set { it.copy(fx = it.fx.copy(speedNote = "No GPS speed: the GPS did not start. Try again.")) }; false
        }
    }
    private fun stopSpeed() { if (speedOn) runCatching { ctx.getSystemService(android.location.LocationManager::class.java).removeUpdates(speedListener) }; speedOn = false }
    fun setRoad(on: Boolean? = null, amount: Int? = null, max: Int? = null) {
        on?.let {
            if (it && !startSpeed()) { settings.roadOn = false; set { s -> s.copy(fx = s.fx.copy(roadOn = false)) }; return }
            settings.roadOn = it; if (!it) { roadJob?.cancel(); stopSpeed(); set { s -> s.copy(fx = s.fx.copy(speedKmh = null, speedNote = null)) } }
        }
        amount?.let { settings.roadAmt = it.coerceIn(0, 100) }; max?.let { settings.roadMax = it.coerceIn(0, 10) }
        set { it.copy(fx = it.fx.copy(roadOn = settings.roadOn, roadAmt = settings.roadAmt, roadMax = settings.roadMax)) }
        if (on != null) refreshLocation()
        schedulePush()
    }
    private fun granted(perm: String) =
        androidx.core.content.ContextCompat.checkSelfPermission(ctx, perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
    // ---------- the Mute button fade of 0.3.5 is removed (DESIGN.md 10.38); once after the update it is undone
    @Volatile private var reverseOn = false
    @Volatile private var customApp: String? = null
    /**
     * Once, when the removed setting was on: the held silence (cmd 92) goes, the setting goes off, and while the head unit
     * still names this app as its custom application the one from before is put back (main cmd 185), when one was saved.
     */
    private fun undoMuteFade() {
        if (!settings.muteFade) return
        syu.releaseMute()
        val prev = settings.muteCustomPrev?.takeIf { it.isNotEmpty() }
        if (customApp == ctx.packageName && prev != null) syu.cmdStr(Syu.MAIN, Syu.MAIN_CMD_CUSTOM_APP, prev)
        if (customApp != null) { settings.muteFade = false; settings.muteCustomPrev = null }
    }

    // ---------- road-noise measurement (DESIGN.md 10.35, 10.37): the bass noise in 5 speed ranges; the fit sets the boost amount
    private var roadJob: Job? = null
    /** Starts the measurement; it records each steady second by itself while the car drives, and goes on when the sheet closes. */
    fun startRoadMeasure() {
        if (roadJob?.isActive == true) return
        val s0 = _state.value
        val err = when {
            !speedOn -> "No GPS speed: location is not allowed for the app."
            running -> Msg.BUSY
            s0.auto.micDead || !s0.auto.usbReady -> "Connect the USB microphone."
            else -> null
        }
        if (err != null) { set { it.copy(roadMeas = it.roadMeas.copy(error = err)) }; return }
        Mic.configure(ctx, s0.auto.usbMic)
        onMicInUse?.invoke(true)
        val old = _state.value.roadMeas
        set { it.copy(roadMeas = RoadMeas(running = true)) }
        roadJob = scope.launch(Dispatchers.IO) {
            try {
                // each second at a steady speed adds to its range; a range is full after FILL_S seconds, in any order (DESIGN.md 10.37)
                val nR = RoadMeasure.RANGES.size
                val acc = List(nR) { DoubleArray(VolumeMeasure.N / 2 + 1) }; val secs = IntArray(nR); val kmh = DoubleArray(nR)
                val levels = MutableList<Double?>(nR) { null }
                while (isActive && levels.any { it == null }) {
                    val a = _state.value.fx.speedKmh
                    val now = a?.let { RoadMeasure.range(it) }?.takeIf { it >= 0 && levels[it] == null }
                    if (now == null) { set { it.copy(roadMeas = it.roadMeas.copy(recording = null)) }; delay(1000); continue }
                    set { it.copy(roadMeas = it.roadMeas.copy(recording = now)) }
                    val pcm = Mic.record(VolumeMeasure.N * VolumeMeasure.FRAMES) ?: throw IllegalStateException("mic")
                    val b = _state.value.fx.speedKmh
                    val i = RoadMeasure.steadyRange(a, b)
                    if (i < 0 || levels[i] != null) continue
                    val db = VolumeMeasure.avgDb(pcm); for (k in acc[i].indices) acc[i][k] += 10.0.pow(db[k] / 10)
                    secs[i]++; kmh[i] += (a + b!!) / 2
                    if (secs[i] >= RoadMeasure.FILL_S) levels[i] = RoadMeasure.bassDb(DoubleArray(acc[i].size) { 10 * kotlin.math.log10(acc[i][it] / secs[i] + 1e-30) })
                    val l = levels.toList(); val sc = secs.toList(); val sp = List(nR) { if (secs[it] > 0) kmh[it] / secs[it] else null }
                    set { it.copy(roadMeas = it.roadMeas.copy(levels = l, secs = sc, speeds = sp)) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { set { it.copy(roadMeas = it.roadMeas.copy(error = "No sound from the microphone. Connect the USB microphone.")) }
            } finally { withContext(NonCancellable) { onMicInUse?.invoke(false)
                // a run with no result leaves the result that was there (STATE-07, 10.43)
                set { val now = it.roadMeas.copy(running = false, recording = null); it.copy(roadMeas = if (now.slope == null && old.slope != null) old.copy(running = false, recording = null, error = now.error) else now) } } }
        }
    }
    fun stopRoadMeasure() { roadJob?.cancel() }
    /** Sets the boost amount from the measurement, with Undo; the Boost amount row then shows its date (DESIGN.md 10.35). */
    fun applyRoadMeasure() {
        val amt = RoadMeasure.amount(_state.value.roadMeas.slope ?: return)
        val oldAmt = settings.roadAmt; val oldAt = settings.roadMeasAt; val now = System.currentTimeMillis()
        setRoad(amount = amt); settings.roadMeasAt = now; set { it.copy(roadMeasAt = now) }
        toast("Boost amount set to $amt%") { setRoad(amount = oldAmt); settings.roadMeasAt = oldAt; set { it.copy(roadMeasAt = oldAt) } }
    }

    /**
     * Reads the location permissions again (at start, at a road-noise change and when the app comes back). Android 14 gives a
     * closed app the GPS speed only through a foreground service of type location, and after ACC on only when the
     * location is allowed all the time (DESIGN.md 10.33).
     */
    fun refreshLocation() {
        val fine = granted(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val bg = android.os.Build.VERSION.SDK_INT < 29 || granted(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        if (_state.value.bgLocation != bg) set { it.copy(bgLocation = bg) }
        onLocationUse?.invoke(settings.roadOn && fine)
        // the GPS may have been refused at the start (no permission then): try again now
        if (settings.roadOn && fine && !speedOn) startSpeed()
    }
    /** Location was refused: road noise stays off, and the reason shows at the switch. */
    fun roadRefused() { settings.roadOn = false; set { it.copy(locRefusals = it.locRefusals + 1, fx = it.fx.copy(roadOn = false, speedNote = "No GPS speed: location is not allowed for the app.")) } }

    /** Re-writes the exact biquads after the service has rewritten the chip (events in C32107_DSP §4). */
    private fun scheduleReapply(afterMs: Long = 250) {
        val s = _state.value
        if (!(s.exact && s.chipWritable) || s.start !is Start.Ready || peek) return
        reapplyJob?.cancel()
        reapplyJob = scope.launch(Dispatchers.IO) {
            delay(afterMs)
            val wait = setupUntil - System.currentTimeMillis()
            if (wait > 0) delay(wait + 50)
            if (!writeSlots()) {
                // one more try after a new probe, then give up and send the 1 dB bells through the service instead
                delay(500)
                if (!(chip.probe() && writeSlots())) { set { it.copy(chipWritable = false) }; schedulePush() }
            }
        }
    }

    private fun writeSlots(): Boolean {
        val st = _state.value
        val single = st.linked || st.ab != Ab.A || override != null
        val banks = if (single) listOf(false to curveFor(st)) else listOf(false to st.bands, true to st.bandsRear)
        val dyn = if (st.dynamicDropped) emptyList() else dynamicBands(st)
        var ok = true
        for ((rear, bands) in banks) {
            (bands.filter { it.on && it.type != BandType.LOW_CUT } + dyn).take(16).forEachIndexed { i, b ->
                Eq.exactCoeffs(b)?.let { c -> ok = chip.writeEqSlot(ChipAccess.slot(i, single, rear), c) && ok }
            }
        }
        return ok
    }

    // ================= Tune actions
    private fun editBands(resort: Boolean = true, undoKey: Int? = null, f: (List<Band>) -> List<Band>) {
        undoKey?.let { remember(it) }
        set { s -> val nb = f(s.editBands).map { it.clamped() }.let { l -> if (resort) l.sortedBy { it.freq } else l }
            // an edit ends the header Undo and the B hint: a stale Undo never wipes later edits (review 2026-12-13, as the design)
            (if (!s.linked && s.rear) s.copy(bandsRear = nb) else s.copy(bands = nb)).copy(unconfirmed = emptySet(), toast = null, bHint = false, bgNote = false) }
        schedulePush(); scheduleDraft()
    }
    // ---------- band Undo for the session (STATE-07): at least 20 steps; a drag or a held stepper on one band is one step
    private data class UndoStep(val preset: String, val rear: Boolean, val bands: List<Band>, val sel: Int, val key: Int, val at: Long)
    private val undo = ArrayList<UndoStep>()
    private fun remember(key: Int) = synchronized(undo) {
        val s = _state.value; val rear = !s.linked && s.rear; val now = System.currentTimeMillis()
        val last = undo.lastOrNull()
        if (key >= 0 && last != null && last.key == key && last.preset == s.activeId && last.rear == rear && now - last.at < 1000) undo[undo.lastIndex] = last.copy(at = now)
        else { undo += UndoStep(s.activeId, rear, s.editBands, s.sel, key, now); while (undo.size > UNDO_STEPS) undo.removeAt(0) }
        set { it.copy(undoCount = undo.count { u -> u.preset == it.activeId }) }
    }
    private fun undoCountFor(id: String) = synchronized(undo) { undo.count { it.preset == id } }
    /** Takes back the last band edit of the preset in use, in its own bank (STATE-07). */
    fun undoBand() {
        val u = synchronized(undo) { val i = undo.indexOfLast { it.preset == _state.value.activeId }; if (i < 0) null else undo.removeAt(i) } ?: return
        set { s -> (if (u.rear) s.copy(bandsRear = u.bands) else s.copy(bands = u.bands))
            .copy(sel = u.sel.coerceIn(0, (u.bands.size - 1).coerceAtLeast(0)), unconfirmed = emptySet(), undoCount = undoCountFor(s.activeId)) }
        schedulePush(); scheduleDraft()
    }
    private var draftJob: Job? = null
    private fun scheduleDraft() { draftJob?.cancel(); draftJob = scope.launch(Dispatchers.IO) { delay(300); writeDraft() } }

    fun select(i: Int) { settings.sel = i; set { it.copy(sel = i) } }
    /** Replaces band [i]; returns its index after the list is sorted again by frequency. */
    fun updateBand(i: Int, b: Band, resort: Boolean = true): Int {
        val target = b.clamped()
        editBands(resort, undoKey = i) { l -> l.mapIndexed { j, x -> if (j == i) target else x } }
        if (!resort) return i
        val ni = _state.value.editBands.indexOf(target).coerceAtLeast(0)
        set { it.copy(sel = ni) }
        return ni
    }
    fun step(i: Int, param: Char, dir: Int) {
        val s = _state.value; val b = s.editBands.getOrNull(i) ?: return
        val exact = s.exact && s.chipWritable
        val nb = when (param) {
            'f' -> b.copy(freq = b.freq * Math.pow(2.0, dir * (if (s.fine) 1.0 / 48 else 1.0 / 12)))
            'g' -> b.copy(gain = Math.round((b.gain + dir * (if (s.fine && exact) 0.1 else if (exact) 0.5 else 1.0)) * 10) / 10.0)
            else -> b.copy(q = Math.round((b.q + dir * (if (s.fine) 0.02 else 0.1)) * 100) / 100.0)
        }
        updateBand(i, nb)
    }
    /** The type changes; Q and gain stay, unless Q is outside the new type's range (COMP-59). */
    fun setType(i: Int, t: BandType) { val b = _state.value.editBands.getOrNull(i) ?: return
        val q = when (t) { BandType.NOTCH -> b.q.coerceIn(2.0, 20.0); BandType.LOW_CUT -> b.q.coerceIn(0.5, 1.0); else -> b.q }
        updateBand(i, b.copy(type = t, q = q)) }
    /** An exact value from the number field (COMP-27): Hz, dB or Q, kept in range. */
    fun setValue(i: Int, param: Char, v: Double) {
        // a distance from the number dialog (J5): rounded to 1 cm, marked "Entered"
        if (param == 'L' || param == 'R') { setDistance(param == 'L', Math.round(v).toInt()); set { it.copy(dialog = null) }; return }
        val b = _state.value.editBands.getOrNull(i) ?: return
        updateBand(i, when (param) { 'f' -> b.copy(freq = v.coerceIn(20.0, 20_000.0)); 'g' -> b.copy(gain = (Math.round(v * 10) / 10.0).coerceIn(-12.0, 12.0))
            else -> b.copy(q = (Math.round(v * 100) / 100.0).coerceIn(Band.qRange(b.type))) }); set { it.copy(dialog = null) } }
    /** "Set to 0 dB" in the gain entry: one step, with band Undo (review 2026-12-13). */
    fun setGainZero(i: Int) = setValue(i, 'g', 0.0)
    fun toggleBand(i: Int) { val b = _state.value.editBands.getOrNull(i) ?: return; updateBand(i, b.copy(on = !b.on)) }
    /** False when the 16 chip bands are full (the tune plus loudness and road-noise bands). */
    fun canAddBand(s: UiState = _state.value) = chipBandsNeeded(s, s.editBands + Band()) <= 16
    fun addBand() {
        if (!canAddBand()) return
        // the new band goes to the middle of the widest free gap (log scale, 20 Hz to 20 kHz), so it never covers a band
        val bands = _state.value.editBands
        val nb = Band(freq = freeGapCentre(bands.map { it.freq }))
        editBands(undoKey = -1) { it + nb }
        // selected by place, not by value: the sort is stable, so the new band is the last one at its frequency
        set { st -> st.copy(sel = st.editBands.indexOfLast { it.freq == nb.freq }.coerceAtLeast(0)) }
    }
    fun deleteBand(i: Int) {
        val s0 = _state.value; val before = s0.editBands; if (i !in before.indices) return
        // the band Undo in the toolbar brings it back: no second notice (10.43)
        editBands(undoKey = -2) { l -> l.filterIndexed { j, _ -> j != i } }
        set { it.copy(sel = (i - 1).coerceAtLeast(0)) }
    }
    /**
     * During a drag the band keeps its place, number and colour (audit T10); on release the list is sorted by frequency
     * again and the selection follows the band.
     */
    fun sortBands() {
        val s = _state.value; val b = s.editBands.getOrNull(s.sel)
        if (s.editBands == s.editBands.sortedBy { it.freq }) return
        editBands { it }
        b?.let { x -> set { st -> st.copy(sel = st.editBands.indexOf(x).coerceAtLeast(0)) } }
    }
    fun setFine(on: Boolean) = set { it.copy(fine = on) }
    /** The geometric centre of the widest gap between [freqs] and the ends 20 Hz and 20 kHz, to a whole Hz (review 2026-12-13). */
    fun freeGapCentre(freqs: List<Double>): Double {
        val e = (listOf(20.0, 20_000.0) + freqs.map { it.coerceIn(20.0, 20_000.0) }).sorted().map { Math.log(it) }
        val i = (0 until e.size - 1).maxByOrNull { e[it + 1] - e[it] } ?: 0
        return Math.round(Math.exp((e[i] + e[i + 1]) / 2)).toDouble().coerceIn(20.0, 20_000.0)
    }
    /** The selected band of the front (0) and the rear (1) bank. */
    private val bankSel = intArrayOf(0, 0)
    fun setEqBank(linked: Boolean, rear: Boolean) {
        // the band Undo stays: it restores into its own bank (STATE-07)
        // each bank keeps its own selected band, so a switch back finds the band the user left (owner 2026-12-13)
        val s0 = _state.value
        bankSel[if (!s0.linked && s0.rear) 1 else 0] = s0.sel
        val toRear = rear && !linked
        set { s -> val n = (if (toRear) (if (!linked && s.linked) s.bands else s.bandsRear) else s.bands).size
            s.copy(linked = linked, rear = toRear, sel = bankSel[if (toRear) 1 else 0].coerceIn(0, (n - 1).coerceAtLeast(0)), bandsRear = if (!linked && s.linked) s.bands else s.bandsRear) }
        schedulePush()
    }
    /** B with nothing on it opens Presets and says what to do. */
    fun setAb(ab: Ab) {
        // B with nothing on it: say so in the header, at the control (audit T23); Presets says it again
        // the hint stays until the next action or Close, so a driver who looks back still finds it (review 2026-12-13)
        if (ab == Ab.B && _state.value.presetB == null) { set { it.copy(bHint = true, bgNote = false) }; return }
        set { it.copy(ab = ab, unconfirmed = emptySet(), bHint = false, bgNote = false) }; schedulePush()          // marks belong to the curve that was sent (T2-9)
    }

    /**
     * The head unit keeps the last EQ it receives. When the app leaves the screen with B or Bypass on, put the tune (A)
     * back on the chip, so the car never stays flat or on B after the app closes.
     */
    fun returnToA() { if (_state.value.ab != Ab.A) { set { it.copy(ab = Ab.A) }; schedulePush() } }
    /**
     * The app went to the background with B or Bypass on: A is put back (the car never stays on B), and on return the header
     * says so: "Back on A: the app was in the background." until Close or the next action (J3, STATE-24).
     */
    fun leftApp() { if (_state.value.ab != Ab.A) { set { it.copy(ab = Ab.A, bgNote = true) }; schedulePush() } }
    /** Close on the header message: the Undo notice, the B hint or the background note. */
    fun dismissMessage() = set { it.copy(toast = null, bHint = false, bgNote = false) }
    fun setSpectrum(k: SpectrumKind) {
        settings.spectrum = k.name.lowercase()
        if (k != SpectrumKind.MEDIA) { projection?.stop(); projection = null }        // the capture stops with the Media spectrum
        set { it.copy(spectrum = k, spectrumNote = null, spectrumHold = false, spectrumHeldAt = 0L, spectrumHidden = 0) }; restartSpectrum()
    }
    /** Hold (pause) the spectrum: the last frame stays, new frames are not drawn (DATA-54). */
    fun setSpectrumHold(on: Boolean) { val now = System.currentTimeMillis(); lastFrameAt = now; hiddenFrames = 0; hiddenShownAt = now
        set { it.copy(spectrumHold = on, spectrumIdle = false, spectrumHeldAt = if (on) now else 0L, spectrumHidden = 0) } }
    /** Frames that came in while held; the count in the state changes at most once a second (DATA-54). */
    @Volatile private var hiddenFrames = 0
    @Volatile private var hiddenShownAt = 0L
    fun setExact(on: Boolean) { if (!_state.value.chipWritable) return; settings.exact = on; set { it.copy(exact = on) }; schedulePush()
        // the chip spectrum needs exact filters: it stops with them (review 2026-12-12)
        if (!on && _state.value.spectrum == SpectrumKind.CHIP) setSpectrum(SpectrumKind.OFF) }

    // ================= presets
    /** Writes the presets; [onFail] runs when the file cannot be written (audit T3: never "Saved" after a failed write). */
    private fun persist(onFail: (() -> Unit)? = null) = scope.launch(saveDispatcher) {
        runCatching { (saveHook ?: store::save)(_state.value.presets) }
            .onSuccess { set { s -> s.copy(saveError = null, saving = false, saveErrCount = 0) } }
            // each failed write in a row counts: the header says "Not saved (2×)" (STATE-28)
            .onFailure { Log.e(tag, "save presets", it); set { s -> s.copy(saveError = "Not saved", saving = false, saveErrCount = s.saveErrCount + 1) }; onFail?.invoke() }
    }
    /** "Try again" in the header after a failed write: Save when the tune has changes, otherwise the preset file. */
    fun retrySave() { if (_state.value.dirty) save() else persist() }

    fun save() {
        val s = _state.value; val a = s.active ?: return
        // on B the B preset plays; it has no changes, so Save has nothing to do (J3)
        if (s.onB) return
        // a changed read-only preset: the one "Save a copy" dialog (COPY-12)
        if (a.readOnly) { dialog(Dialog.SaveAs(copyName(a.name), srcId = a.id)); return }
        // "Saving" until the write ends (STATE-02)
        set { st -> st.copy(presets = st.presets.map { if (it.id == a.id) it.copy(bands = st.bands, rear = if (st.linked) null else st.bandsRear) else it }, savedBands = st.bands, saving = true) }
        // a failed write puts the old bands back in the preset, so the header shows Save (and the reason) again
        persist { set { st -> st.copy(presets = st.presets.map { if (it.id == a.id) a else it }) }; writeDraft() }
        settings.draft = null
    }

    fun requestLoad(id: String) {
        val s = _state.value
        if (id == s.bId) return                                   // B keeps its preset (10.40)
        // the preset in use with changes: a pick reverts it with Undo, no dialog (STATE-07, owner 2026-12-13)
        if (id == s.activeId) { if (s.dirty) revert(); return }
        if (s.dirty) { warningShown("W01"); set { it.copy(dialog = Dialog.Unsaved(id)) } } else load(id)
    }

    /**
     * Loads preset [id]. Unsaved changes of it that "Keep the head-unit equalizer" kept come back, shown as ", changed" (J9,
     * STATE-21); [restoreDraft] false for Revert, which drops them.
     */
    fun load(id: String, restoreDraft: Boolean = true) {
        // the preset on B stays on B and cannot go to A: A and B never hold the same preset (owner 2026-12-21, 10.40)
        if (id == _state.value.bId) return
        val p = _state.value.presets.firstOrNull { it.id == id } ?: return
        if (_state.value.dialog is Dialog.Unsaved) warningOverridden("W01")          // "Discard" (STATE-50)
        settings.activeId = id
        val d = if (restoreDraft) readDraft(id) else null
        set { it.copy(activeId = id, bands = d?.first ?: p.bands, bandsRear = d?.second ?: p.rear ?: p.bands, savedBands = p.bands, sel = 0, dialog = null, ab = Ab.A,
            linked = if (p.rear != null || d?.second != null) false else it.linked, toast = null, unconfirmed = emptySet(), undoCount = undoCountFor(id), bgNote = false) }
        if (d == null) settings.draft = null
        if (d == null || id != StockBackup.ID) settings.stockDraft = null
        set { it.copy(saveError = null, saveErrCount = 0) }                    // a loaded preset has nothing unsaved (second review T2-2)
        schedulePush()
    }

    /** "Revert to saved": the edits come back with Undo. */
    fun revert() {
        val s = _state.value; if (!s.dirty) return
        val front = s.bands; val rear = s.bandsRear; val id = s.activeId
        load(id, restoreDraft = false)
        toast("Reverted to saved") { set { st -> if (st.activeId == id) st.copy(bands = front, bandsRear = rear) else st }; schedulePush(); scheduleDraft() }
    }

    /** "Save, then load": a read-only tune is saved as a new preset first, then [id] is loaded. */
    fun saveThenLoad(id: String) {
        if (_state.value.dialog is Dialog.Unsaved) { warningAccepted("W01"); set { it.copy(dialog = null) } }
        if (_state.value.active?.readOnly == true) { val a = _state.value.active!!; set { it.copy(dialog = Dialog.SaveAs(copyName(a.name), thenLoad = id, srcId = a.id)) }; return }
        save(); load(id)
    }

    fun loadToB(id: String) { if (id == _state.value.activeId) return; settings.bId = id; set { it.copy(bId = id, bHint = false) }; if (_state.value.ab == Ab.B) schedulePush() }

    /**
     * Saves a new preset named [name]: the auto-tune result ([bands]), a copy of preset [srcId] ("Save a copy", COPY-26), or
     * the tune in use. A copy of the preset in use takes its changes and is then in use; a copy of another preset is added
     * and selected in Presets, not loaded (J9 string review). The auto-tune result is marked "Saved as" (J4).
     */
    fun saveAs(name: String, bands: List<Band>? = null, toB: Boolean = false, thenLoad: String? = null, srcId: String? = null): Boolean {
        val n = name.trim().take(40); if (n.isEmpty()) return false
        val id = "p" + System.currentTimeMillis()
        val s = _state.value
        val src = srcId?.let { k -> s.presets.firstOrNull { it.id == k } }
        val inUse = src == null || src.id == s.activeId
        val p = when {
            bands != null -> Preset(id, n, PresetKind.USER, bands)
            !inUse -> Preset(id, n, PresetKind.USER, src!!.bands, src.rear)
            else -> Preset(id, n, PresetKind.USER, s.bands, if (s.linked) null else s.bandsRear)
        }
        if (bands != null) { settings.autoResult = null; settings.autoProgress = null }   // the auto-tune result is saved now
        set { it.copy(presets = it.presets + p, dialog = null, auto = if (bands != null) it.auto.copy(savedAs = n) else it.auto, restored = if (!inUse && bands == null) id to System.nanoTime() else it.restored) }
        persist()
        // an auto-tune result with unsaved Tune changes goes through the unsaved-changes dialog, like a pick (review 2026-12-13)
        when { thenLoad != null -> load(thenLoad); toB -> loadToB(id); bands != null && s.dirty -> { closeSheet(); go(Screen.EQ); requestLoad(id) }
            bands == null && !inUse -> Unit
            else -> { load(id); if (bands != null) { closeSheet(); go(Screen.EQ) } } }
        return true
    }
    /** The name proposed for a copy: "name (copy)", then "name (copy) (2)" (COPY-12). */
    fun copyName(name: String) = PresetJson.uniqueName("${name.ifBlank { "My preset" }} (copy)".take(40), _state.value.presets.map { it.name })
    /** The name proposed for an auto-tune result: "Auto-tune 13 Dec", then "Auto-tune 13 Dec 2" (J4). */
    fun autoName(now: Long = System.currentTimeMillis()): String {
        val base = "Auto-tune " + java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(now))
        val taken = _state.value.presets.map { it.name }.toSet()
        if (base !in taken) return base
        var n = 2; while ("$base $n" in taken) n++
        return "$base $n"
    }

    fun rename(id: String, name: String): Boolean {
        val n = name.trim().take(40); if (n.isEmpty()) return false
        set { s -> s.copy(presets = s.presets.map { if (it.id == id && !it.readOnly) it.copy(name = n) else it }, dialog = null) }
        persist(); return true
    }

    fun delete(id: String) {
        val s = _state.value; val idx = s.presets.indexOfFirst { it.id == id }; val p = s.presets.getOrNull(idx) ?: return
        if (p.readOnly || id == s.activeId) return
        val wasB = s.bId == id
        if (wasB) settings.bId = null
        set { it.copy(presets = it.presets.filter { x -> x.id != id }, bId = if (wasB) null else it.bId, ab = if (wasB && it.ab == Ab.B) Ab.A else it.ab) }
        if (wasB) schedulePush()
        persist()
        set { it.copy(trash = listOf(idx to p) + it.trash) }
        toast("Deleted “${p.name}”") { restore(p.id) }
    }

    /** The car this app runs in, as a preset file writes it (J8): the amplifier chosen and the speaker models. */
    fun carHere(s: UiState = _state.value) = com.soundstage.dsp.data.CarInfo(s.ampChoice ?: if (s.hk.present) "hk" else null, s.speakerModels)
    /** A preset as a file: with the car data of this car, or of the car it came from (J8). */
    fun exportJson(id: String, compact: Boolean = false): String? = _state.value.presets.firstOrNull { it.id == id }?.let { p -> PresetJson.toJson(p, p.car ?: carHere()).let { j -> if (compact) j.toString() else j.toString(2) } }
    /** Every preset of the owner in one file, and its name: "Soundstage presets 13 Dec.soundstage.json" (J9 backup). */
    fun exportAllJson(now: Long = System.currentTimeMillis()): Pair<String, String> =
        ("Soundstage presets " + java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(now)) + ".soundstage.json") to
            PresetJson.toJsonAll(_state.value.presets, carHere()).toString(2)
    /** The backup file was written: the status line says how many presets and where. */
    fun exported(name: String) = set { s -> val n = s.presets.count { it.kind == PresetKind.USER }
        s.copy(exported = "Exported $n ${if (n == 1) "preset" else "presets"} to “$name”.", imported = null, importError = null) }
    /** "Exported …" goes when the next status comes; tests and the host call this when the write fails. */
    fun exportRefused() = set { it.copy(exported = null, importError = "the file was not written. Choose another place, then export again", imported = null) }

    /**
     * A shared preset file or a backup file. A preset with the name of one in the list gets "name (2)" (J8, COPY-12); the new
     * preset is selected and named at the list (audit N11).
     */
    fun importJson(text: String) {
        val base = System.currentTimeMillis()
        PresetJson.importAll(text) { "p${base + it}" }?.let { all ->
            if (all.isEmpty()) { importRefused("the file has no preset that can be read. Export it again"); return }
            set { s -> val names = s.presets.map { it.name }.toMutableList()
                val named = all.map { p -> p.copy(name = PresetJson.uniqueName(p.name, names)).also { names += it.name } }
                s.copy(presets = s.presets + named, importError = null, exported = null, imported = if (named.size == 1) named[0].name else "${named.size} presets", importedDup = false) }
            persist(); return
        }
        when (val r = PresetJson.import(text, "p$base")) {
            is ImportResult.Ok -> {
                val dup = _state.value.presets.any { it.name == r.preset.name && it.bands == r.preset.bands }
                val p = r.preset.copy(name = PresetJson.uniqueName(r.preset.name, _state.value.presets.map { it.name }))
                set { it.copy(presets = it.presets + p, importError = null, exported = null, imported = p.name, importedDup = dup) }
                persist()
            }
            is ImportResult.Refused -> importRefused(r.reason)
        }
    }
    fun importRefused(reason: String) = set { it.copy(importError = reason, imported = null, exported = null) }
    /**
     * What differs between the car preset [p] was made in and this car, for the caution in Presets (J8, DATA-08); empty for a
     * preset made here.
     */
    fun otherCar(p: Preset, s: UiState = _state.value): List<String> = p.car?.differences(carHere(s)) ?: emptyList()

    /** A dialog closes the toast first (SURF-15). No driving lock (owner 2026-12-13): every dialog opens while the car moves. */
    fun dialog(d: Dialog?) {
        // a warning dialog counts as shown; closed without going on, as heeded (STATE-50)
        val old = _state.value.dialog
        warnId(d)?.let { if (warnId(old) != it) warningShown(it) }
        if (d == null) warnId(old)?.let { warningAccepted(it) }
        set { it.copy(dialog = d, toast = if (d != null) null else it.toast) } }

    /** "Do not ask again for this check" (CALM-10), stored. */
    fun setSkipWarning(volume: Boolean, skip: Boolean = true) {
        if (volume) settings.skipVolumeWarning = skip else settings.skipSystemWarning = skip
        set { if (volume) it.copy(skipVolumeWarning = skip) else it.copy(skipSystemWarning = skip) }
    }
    /** The volume check: asks first, unless the owner chose not to be asked again (CALM-10). */
    fun requestVolumeCheck() {
        // the USB microphone need is said before the warning dialog (J7, STATE-43): no dialog for a check that cannot run
        val a = _state.value.auto
        if (a.micDead || !a.usbReady) { set { it.copy(vcheck = VolumeCheck(error = Msg.VOLUME_NO_MIC)) }; return }
        if (_state.value.skipVolumeWarning) startVolumeCheck() else dialog(Dialog.VolumeCheckWarning)
    }
    /** The system check: asks first, unless the owner chose not to be asked again (CALM-10). */
    fun requestSystemCheck() = if (_state.value.skipSystemWarning) startAcousticCheck() else dialog(Dialog.SystemCheckWarning)

    /**
     * The length of the auto-tune reveal (MOT-51): the full signature once per session and only for the first 10 plays
     * (the stored count); every other result gets the dialog length.
     */
    fun revealMs(): Int { val n = settings.revealPlays; val full = !revealedThisSession && n < com.soundstage.dsp.ui.Motion.sigPlays
        if (full) { settings.revealPlays = n + 1; revealedThisSession = true }
        return if (full) com.soundstage.dsp.ui.Motion.sig else com.soundstage.dsp.ui.Motion.dialog }
    /** The full reveal played in this session (MOT-51). */
    @Volatile var revealedThisSession = false; private set


    // ---------- motion (MOT-08): Android "Remove animations" or the app's own setting
    /** Cabin light (COPY-30, A11Y-34): "Follow music" (false) or "Still" (true). The spectrum is not changed. */
    fun setCabinLight(still: Boolean) { settings.calm = still; set { it.copy(calm = still, cabinStill = still) }; if (still) _ambient.value = 0.6f }
    @Deprecated("Display row is now Cabin light", ReplaceWith("setCabinLight(on)")) fun setCalm(on: Boolean) = setCabinLight(on)
    /** Motion (MOT-09): "system" (Android "Remove animations"), "reduced" or "off". */
    fun setMotion(m: String) { val v = if (m in listOf("system", "reduced", "off")) m else "system"
        settings.motion = v; set { it.copy(motionSetting = v, reducedMotion = v != "system" || systemReduced()) } }
    private fun systemReduced() = runCatching { !android.animation.ValueAnimator.areAnimatorsEnabled() }.getOrDefault(false)
    /** Android contrast above 0.5 (API 34+, COL-19); false on older systems. */
    private fun systemContrast() = if (Build.VERSION.SDK_INT >= 34) runCatching { ctx.getSystemService(android.app.UiModeManager::class.java).contrast > 0.5f }.getOrDefault(false) else false
    /** Reads the Android motion and contrast settings again (on resume). */
    fun refreshMotion() = set { it.copy(reducedMotion = it.motionSetting != "system" || systemReduced(), systemContrastHigh = systemContrast()) }
    /** Display, Contrast: "Standard" (false) or "More" (true) (COL-19). */
    fun setContrast(more: Boolean) { settings.contrastMore = more; set { it.copy(contrastMore = more) } }
    /** Display, Text spacing: 0 Normal, 1 Wider, 2 Widest (A11Y-35, A11Y-15). */
    fun setTextSpacing(step: Int) { val v = step.coerceIn(0, 2); settings.textSpacing = v; set { it.copy(textSpacing = v) } }
    @Deprecated("A11Y-35: three steps", ReplaceWith("setTextSpacing(if (wide) 1 else 0)")) fun setTextWide(wide: Boolean) = setTextSpacing(if (wide) 1 else 0)
    /**
     * Display, the changed settings and their defaults (COMP-28): each changed row shows "Changed. Default: …" and Reset.
     * Defaults: Controls Basic, Motion System, Cabin light Follow music, Theme Automatic, Contrast Standard, Text spacing
     * Normal, Driver side Left.
     */
    fun resetSetting(key: String) = when (key) {
        "motion" -> setMotion("system"); "cabin" -> setCabinLight(false); "theme" -> setTheme(ThemeMode.AUTO)
        "contrast" -> setContrast(false); "spacing" -> setTextSpacing(0); "side" -> setDriverRight(false); else -> Unit }

    /** Display "Reset" (10.29.7): the 5 display settings back to their defaults, with Undo (STATE-07; DESIGN.md 10.35); the driver side is a fact of the car (10.43). */
    fun resetDisplay() {
        val s0 = _state.value
        val prev = listOf(s0.motionSetting, s0.cabinStill, s0.theme, s0.contrastMore, s0.textSpacing)
        setMotion("system"); setCabinLight(false); setTheme(ThemeMode.AUTO); setContrast(false); setTextSpacing(0)
        toast("Display reset") {
            setMotion(prev[0] as String); setCabinLight(prev[1] as Boolean); setTheme(prev[2] as ThemeMode)
            setContrast(prev[3] as Boolean); setTextSpacing(prev[4] as Int)
        }
    }

    // ---------- notification (PLAT-26, NAV-26): asked only from the Car setup row that names it
    /** The Android answer to the notification request from the Car setup row. */
    fun notifAnswer(allowed: Boolean) {
        if (allowed) { set { it.copy(notif = "allowed") }; return }
        settings.notifRefusals = settings.notifRefusals + 1
        set { it.copy(notif = if (settings.notifRefusals >= 2) "refused2" else "refused") }
    }
    /** Reads the permission again (on resume: the owner can change it in Android's settings). */
    fun refreshNotif() = set { it.copy(notif = notifState(ctx, settings.notifRefusals)) }

    // ---------- microphone refused (PLAT-26)
    fun micRefused() = set { it.copy(micRefusals = it.micRefusals + 1) }
    fun micAllowed() = set { it.copy(micRefusals = 0, micGranted = true) }

    /** A preset from "Recently deleted" comes back at its place. */
    fun restore(id: String) {
        val t = _state.value.trash.firstOrNull { it.second.id == id } ?: return
        set { st -> st.copy(presets = st.presets.toMutableList().apply { add(t.first.coerceAtMost(size), t.second) }, trash = st.trash - t, restored = id to System.nanoTime(),
            toast = if (st.toast?.text == "Deleted “${t.second.name}”") null else st.toast) }
        persist()
    }
    fun dismissToast() = set { it.copy(toast = null) }

    // ================= speakers and HK amp
    fun setSurround(on: Boolean) { syu.cmd(Syu.SOUND, Syu.CMD_SURROUND, if (on) 1 else 0); set { it.copy(speakers = it.speakers.copy(surround = on)) }; sendDelays() }
    /**
     * The app owns the chip's surround stage (DESIGN.md 10.32): the chip applies delays only while it is on. Driver turns it
     * on and sends the delays; Both sends 0 and turns it off. No stock EQ app is needed.
     */
    fun setSeat(driver: Boolean) {
        settings.seatDriver = driver; set { it.copy(speakers = it.speakers.copy(seatDriver = driver)) }
        if (driver) sendAlignment()
        else { set { it.copy(speakers = it.speakers.copy(surround = false)) }; scope.launch { sendDelaysNow(); delay(40); syu.cmd(Syu.SOUND, Syu.CMD_SURROUND, 0) } }
    }
    /** Surround stage on (when a delay is wanted), then the delays. The state shows the change at once. */
    private fun sendAlignment() {
        val (l, r) = _state.value.speakers.delaySteps()
        val on = l > 0 || r > 0
        if (on) set { it.copy(speakers = it.speakers.copy(surround = true)) }
        scope.launch { if (on) { syu.cmd(Syu.SOUND, Syu.CMD_SURROUND, 1); delay(40) }; sendDelaysNow() }
    }
    private var alignAgainAt = 0L
    /**
     * The head unit turned the surround stage off by itself (a call, a wake, the stock app) while the driver seat has a
     * delay: on again after 1.5 s, at most once in 30 s, never during a call (DESIGN.md 10.32).
     */
    private fun keepAlignment() {
        val s = _state.value; val (l, r) = s.speakers.delaySteps()
        if (s.speakers.surround != false || (l == 0 && r == 0) || s.inCall) return
        val now = System.currentTimeMillis(); if (now - alignAgainAt < ALIGN_AGAIN_MS) return
        alignAgainAt = now
        scope.launch { delay(1500); val st = _state.value; if (st.speakers.surround == false && !st.inCall && st.speakers.delaySteps().let { it.first > 0 || it.second > 0 }) sendAlignment() }
    }
    fun setDistance(left: Boolean, cm: Int) {
        val v = cm.coerceIn(30, 300)
        if (left) settings.distL = v else settings.distR = v
        settings.distEntered = true
        set { it.copy(speakers = if (left) it.speakers.copy(distL = v, distEntered = true) else it.speakers.copy(distR = v, distEntered = true)) }
        sendAlignment()
    }
    /** "Send again" when the sound chip has not confirmed the target delay (J5). */
    fun resendDelays() { sendAlignment() }
    private fun sendDelays() = scope.launch { sendDelaysNow() }
    /**
     * One delay a side: with the HK amp the chip's FL output feeds the left front and rear speakers, and its RL/RR outputs
     * reach no speaker (docs/C32107_SURROUND.md); the rear delays are kept.
     */
    private suspend fun sendDelaysNow() {
        val (l, r) = _state.value.speakers.delaySteps()
        for ((ch, v) in listOf(Syu.CH_FL to l, Syu.CH_FR to r)) { syu.cmd(Syu.SOUND, Syu.CMD_DELAY, ch, v); delay(20) }
    }
    fun setHpf(front: Boolean, hz: Int) {
        val cur = if (front) _state.value.speakers.hpfFront else _state.value.speakers.hpfRear
        if (cur < 0) return                                              // never step from "not read"
        val v = hz.coerceIn(20, 500)
        if (front) settings.hpfFront = v else settings.hpfRear = v
        set { it.copy(speakers = if (front) it.speakers.copy(hpfFront = v) else it.speakers.copy(hpfRear = v)) }
        schedulePush()                                                   // the push sends max(Speakers value, Low cut)
    }
    fun setSub(on: Boolean? = null, level: Int? = null, lpf: Int? = null, hpf: Int? = null) {
        val sp = _state.value.speakers
        on?.let { syu.cmd(Syu.SOUND, Syu.CMD_SUB_ON, if (it) 1 else 0) }
        level?.let { if (sp.subLevel >= 0) syu.cmd(Syu.SOUND, Syu.CMD_SUB_LEVEL, it.coerceIn(0, 10)) }
        lpf?.let { if (sp.subLpf >= 0) syu.cmd(Syu.SOUND, Syu.CMD_SUB_FILTER, 0, it.coerceIn(0, 15)) }
        hpf?.let { if (sp.subHpf >= 0) syu.cmd(Syu.SOUND, Syu.CMD_SUB_FILTER, 256, it.coerceIn(0, 15)) }
        set { s -> s.copy(speakers = s.speakers.copy(subOn = on ?: s.speakers.subOn,
            subLevel = if (sp.subLevel >= 0) level?.coerceIn(0, 10) ?: s.speakers.subLevel else s.speakers.subLevel,
            subLpf = if (sp.subLpf >= 0) lpf?.coerceIn(0, 15) ?: s.speakers.subLpf else s.speakers.subLpf,
            subHpf = if (sp.subHpf >= 0) hpf?.coerceIn(0, 15) ?: s.speakers.subHpf else s.speakers.subHpf)) }
    }
    /** HK amp over CAN (module 7 cmd 1). Clamped here (the service checks nothing); never from an unread value; never item 1. */
    fun setHk(item: Int, value: Int) {
        if (!_state.value.hk.itemKnown(item)) return
        val v = if (item == Syu.HK_ITEM_VOL) value.coerceIn(0, 63) else value.coerceIn(1, 19)
        if (item == Syu.HK_ITEM_VOL) { hkTarget = v; hkFixes = 0; hkHoldJob?.cancel() }
        syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, item, v)
        // the value shows "Sent, not confirmed" until the amp reads it back, as Tune marks a band (J6, STATE-11)
        set { s -> s.copy(hkSent = s.hkSent + item, hk = when (item) { Syu.HK_ITEM_VOL -> s.hk.copy(vol = v); Syu.HK_ITEM_FADE -> s.hk.copy(fade = v); Syu.HK_ITEM_BAL -> s.hk.copy(bal = v)
            Syu.HK_ITEM_BASS -> s.hk.copy(bass = v); Syu.HK_ITEM_MID -> s.hk.copy(mid = v); else -> s.hk.copy(treble = v) }) }
    }

    /** "Read again" on Speakers, HK amp (J6): asks the amp for its values and starts the wait again. */
    fun readHkAgain() { syu.cmd(Syu.CANBUS, Syu.CMD_CAN_REFRESH, 49, 0); set { it.copy(hkAskAt = System.currentTimeMillis()) } }

    // ================= processing
    /** The segment shows what the chip reports; the chip echo confirms the change (audit P1). */
    fun setLoudMode(mode: String) {
        settings.loudMode = mode
        syu.cmd(Syu.SOUND, Syu.CMD_LOUDNESS, if (mode == "chip") 1 else 0)
        set { it.copy(fx = it.fx.copy(loudMode = mode)) }; schedulePush()
    }
    /** The caution "The bass rises twice" (10.43): the chip loudness off again; the app's loudness stays. */
    fun chipLoudnessOff() { warningAccepted("W19"); syu.cmd(Syu.SOUND, Syu.CMD_LOUDNESS, 0) }
    fun setLoud(amount: Int? = null, refVol: Int? = null) {
        amount?.let { settings.loudAmt = it.coerceIn(0, 100) }; refVol?.let { settings.refVol = it.coerceIn(10, 36) }
        set { it.copy(fx = it.fx.copy(loudAmt = settings.loudAmt, refVol = settings.refVol)) }; schedulePush()
    }
    /**
     * Bass enhance. Never from "not read" (audit P5). With the HK amp only the front face is written: the rear face (its
     * own frequency, e.g. 134 Hz) is not shown and not heard, so it is left as it is (audit P6).
     */
    fun setP2b(on: Boolean? = null, gainF: Int? = null, gainR: Int? = null, freq: Int? = null) {
        val fx0 = _state.value.fx; val hk = _state.value.amp == "hk"
        val g = gainF?.takeIf { fx0.p2bGainF >= 0 }?.coerceIn(0, 12)
        val gr = gainR?.takeIf { fx0.p2bGainR >= 0 && !hk }?.coerceIn(0, 12)
        val f = freq?.takeIf { fx0.p2bFreq >= 0 }?.coerceIn(0, 7)
        on?.let { if (fx0.p2bOn != null) syu.cmd(Syu.SOUND, Syu.CMD_P2B_ON, if (it) 1 else 0) }
        g?.let { syu.cmd(Syu.SOUND, Syu.CMD_P2B_GAIN, Syu.FACE_FRONT, it) }
        gr?.let { syu.cmd(Syu.SOUND, Syu.CMD_P2B_GAIN, Syu.FACE_REAR, it) }
        f?.let { v -> (if (hk) listOf(Syu.FACE_FRONT) else listOf(Syu.FACE_FRONT, Syu.FACE_REAR)).forEach { syu.cmd(Syu.SOUND, Syu.CMD_P2B_FREQ, it, v) } }
        set { s -> s.copy(fx = s.fx.copy(p2bOn = if (s.fx.p2bOn != null) on ?: s.fx.p2bOn else null, p2bGainF = g ?: s.fx.p2bGainF,
            p2bGainR = gr ?: s.fx.p2bGainR, p2bFreq = f ?: s.fx.p2bFreq)) }
    }
    fun setSpeedVol(v: Int) { if (_state.value.fx.speedVol < 0) return
        val x = v.coerceIn(0, 10); syu.cmd(Syu.SOUND, Syu.CMD_SPEED_VOL, x); set { it.copy(fx = it.fx.copy(speedVol = x)) } }
    fun setEffect(limiter: Boolean? = null, compressor: Boolean? = null) {
        limiter?.let { settings.limiter = it }; compressor?.let { settings.compressor = it }
        set { it.copy(fx = it.fx.copy(limiter = settings.limiter, compressor = settings.compressor)) }; applyEffects()
    }

    /**
     * Android effects on the output mix (DynamicsProcessing, session 0): exact gain for media (the part of the curve the
     * 1 dB chip steps miss, as a 24-band pre-EQ; only while exact filters on the chip are off), limiter at −1 dBFS,
     * night compressor, and the room effect (DESIGN.md 10.41). Not every firmware allows a global effect; then the screen says
     * so. Losing control to another app is reported the same way.
     */
    private val mediaEdges = FloatArray(24) { (20 * Math.pow(1000.0, (it + 1) / 24.0)).toFloat() }
    @Synchronized private fun applyEffects() {
        // a measurement hears the car, not the app's own effects: no room echo, compressor or limiter (DESIGN.md 10.42)
        if (cleanOutput) { dynamics?.release(); dynamics = null; applyRoom(null); return }
        val fx = _state.value.fx
        val roomPick = com.soundstage.dsp.dsp.Room.of(fx.room)
        val headroom = com.soundstage.dsp.dsp.RoomMath.headroomDb(roomPick, fx.roomAmt)
        // the dynamics first: an effect added later goes after it in the chain, so the room echo follows the lowered music
        applyDynamics(headroom, roomPick, fx.roomAmt)
        applyRoom(com.soundstage.dsp.dsp.RoomMath.params(roomPick, fx.roomAmt, fx.roomSize))
    }

    /**
     * DESIGN.md 10.41: the room effect (the insert environmental reverb on session 0). Off releases it. The values go to the
     * reverb only when they change; a refusal shows "Android refused it" at the Room row.
     */
    private fun applyRoom(p: com.soundstage.dsp.dsp.RoomParams?) {
        if (p == null) { room?.release(); room = null; roomSent = null; return }
        var created: com.soundstage.dsp.audio.RoomEffect? = null
        try {
            // after another app took the control, a new effect is made (the old one sends nothing)
            room?.takeIf { !it.hasControl }?.let { it.release(); room = null; roomSent = null }
            val r = room ?: com.soundstage.dsp.audio.RoomEffect.create().also { created = it }
            created?.onControl { control -> if (!control) set { it.copy(fx = it.fx.copy(roomAvailable = false)) } }
            if (p != roomSent) { r.apply(p); roomSent = p }
            if (!r.enabled) r.enabled = true
            room = r
            set { it.copy(fx = it.fx.copy(roomAvailable = true)) }
        } catch (e: Throwable) {
            if (e is VirtualMachineError) throw e
            Log.w(tag, "room effect refused", e)
            (created ?: room)?.release(); room = null; roomSent = null
            set { it.copy(fx = it.fx.copy(roomAvailable = false)) }
        }
    }

    /** The DynamicsProcessing part of [applyEffects]; [headroomDb] lowers its input while the room effect is on. */
    private fun applyDynamics(headroomDb: Double, room: com.soundstage.dsp.dsp.Room, roomAmt: Int) {
        val s = _state.value; val fx = s.fx
        val residual = fx.exactMedia && !(s.exact && s.chipWritable) && s.start is Start.Ready
        var created: DynamicsProcessing? = null
        try {
            if (!fx.limiter && !fx.compressor && !residual && room == com.soundstage.dsp.dsp.Room.OFF) { dynamics?.release(); dynamics = null; set { it.copy(fx = it.fx.copy(effectsAvailable = true)) }; return }
            val dp = dynamics ?: DynamicsProcessing(0, 0, DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, true, mediaEdges.size, true, 1, false, 0, true).build()).also { created = it }
            created?.setControlStatusListener { _, control -> if (!control) set { it.copy(fx = it.fx.copy(effectsAvailable = false)) } }
            val bands = curveFor(s); val bells = Eq.toChipBells(bands); val lc = Eq.lowCut(bands)
            for (ch in 0 until 2) {
                mediaEdges.forEachIndexed { k, edge ->
                    val fc = edge / Math.pow(1000.0, 0.5 / 24).toFloat()
                    val g = if (residual) (Eq.curveDb(bands, fc.toDouble()) - Eq.chipCurveDb(bells, lc, fc.toDouble())).toFloat().coerceIn(-6f, 6f) else 0f
                    val tone = com.soundstage.dsp.dsp.RoomMath.toneDb(room, roomAmt, fc.toDouble()).toFloat()          // the sound of the room (10.47)
                    dp.setPreEqBandByChannelIndex(ch, k, DynamicsProcessing.EqBand(true, edge, g + tone))
                }
                dp.setLimiterByChannelIndex(ch, DynamicsProcessing.Limiter(true, fx.limiter, 0, 1f, 60f, 10f, -1f, 0f))
                dp.setMbcBandByChannelIndex(ch, 0, DynamicsProcessing.MbcBand(fx.compressor, 20_000f, 3f, 80f, 2f, -30f, 3f, -90f, 1f, 0f, 6f))
            }
            dp.setInputGainAllChannelsTo(-headroomDb.toFloat())
            dp.enabled = true
            dynamics = dp
            set { it.copy(fx = it.fx.copy(effectsAvailable = true)) }
        } catch (e: Exception) {
            Log.w(tag, "global effects refused", e)
            runCatching { (created ?: dynamics)?.release() }; dynamics = null
            set { it.copy(fx = it.fx.copy(effectsAvailable = false)) }
        }
    }
    /** The Android media stream volume and its maximum, read now (audit P23); −1 when Android does not say. */
    fun mediaVolume(): Pair<Int, Int> = runCatching { val am = ctx.getSystemService(AudioManager::class.java)
        am.getStreamVolume(AudioManager.STREAM_MUSIC) to am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1 to 0)
    fun setExactMedia(on: Boolean) { settings.exactMedia = on; set { it.copy(fx = it.fx.copy(exactMedia = on)) }; applyEffects() }
    /** DESIGN.md 10.41: the room, its amount (10–100 %, steps of 10) and its size (50–150 %, steps of 10); kept over restarts. */
    fun setRoom(key: String? = null, amount: Int? = null, size: Int? = null) {
        key?.let { settings.room = com.soundstage.dsp.dsp.Room.of(it).key }
        amount?.let { settings.roomAmt = it.coerceIn(com.soundstage.dsp.dsp.Room.AMOUNT_MIN, com.soundstage.dsp.dsp.Room.AMOUNT_MAX) }
        size?.let { settings.roomSize = it.coerceIn(com.soundstage.dsp.dsp.Room.SIZE_MIN, com.soundstage.dsp.dsp.Room.SIZE_MAX) }
        set { it.copy(fx = it.fx.copy(room = settings.room, roomAmt = settings.roomAmt, roomSize = settings.roomSize)) }
        applyEffects()
    }

    // ================= long runs: one at a time, stopped by stopRun() or a screen change
    /** The app's effects on the output are off while a test sound plays (10.42); they come back after the run. */
    @Volatile private var cleanOutput = false
    private fun cleanOutput(on: Boolean) { if (cleanOutput != on) { cleanOutput = on; applyEffects() } }
    @androidx.annotation.VisibleForTesting internal val cleanForTest get() = cleanOutput
    private var runJob: Job? = null
    private var levelJob: Job? = null
    /** Why the running check was stopped, for its result line (a call: [Msg.CALL_STOPPED]); null: the owner's own Stop. */
    @Volatile private var stopReason: String? = null
    val running get() = runJob?.isActive == true || levelJob?.isActive == true || roadJob?.isActive == true

    /** Stops any test sound and any measurement; settings changed by a run are restored by the run's own `finally`. */
    fun stopRun() {
        levelJob?.cancel(); runJob?.cancel(); signal.stop()
        set { it.copy(auto = it.auto.copy(noise = false, levelPct = -1, levelCaution = 0, measuring = false, paused = null)) }
        onMicInUse?.invoke(false)
    }

    private fun startRun(block: suspend CoroutineScope.() -> Unit): Boolean {
        if (running) return false
        onMicInUse?.invoke(true)
        runJob = scope.launch(Dispatchers.IO) {
            try { cleanOutput(true); block() } finally { withContext(NonCancellable) { signal.stop(); cleanOutput(false); onMicInUse?.invoke(false) } }
        }
        return true
    }

    /** Sets the head-unit volume and waits for its echo (up to 5 s); used to restore after a test. */
    private suspend fun setVolumeConfirmed(v: Int): Boolean {
        repeat(10) {
            syu.cmd(Syu.SOUND, Syu.CMD_VOLUME, v); delay(500)
            if (_state.value.volume.huVol == v) return true
        }
        return false
    }

    // ================= volume chain check (J7)
    fun startVolumeCheck() {
        val s0 = _state.value
        if (s0.dialog == Dialog.VolumeCheckWarning) warningOverridden("W02")
        // a second start while this check runs is refused quietly: the running state and its rows stay (STATE-23)
        if (running && s0.vcheck.running) { if (s0.dialog != null) set { it.copy(dialog = null) }; return }
        val refuse = when {
            s0.volume.huVol < 0 -> Msg.VOLUME_UNKNOWN
            s0.source == 2 -> Msg.CALL
            running -> Msg.BUSY
            s0.auto.micDead || !s0.auto.usbReady -> Msg.VOLUME_NO_MIC
            else -> null
        }
        if (refuse != null) { set { it.copy(dialog = null, vcheck = VolumeCheck(error = refuse)) }; return }
        Mic.configure(ctx, s0.auto.usbMic)
        val t0 = System.currentTimeMillis()
        stopReason = null
        val (tone2, tone2Eq) = VolumeMeasure.secondTone(curveFor(s0))
        val tones = listOf(VolumeMeasure.LOW_HZ, tone2)
        set { it.copy(dialog = null, vcheck = VolumeCheck(running = true, rows = VOLS.map { v -> CheckRow("Volume $v", "", Mark.OK) },
            progress = Progress(1, VOLS.size, t0, List(VOLS.size) { 5 }), tone2 = tone2, tone2Eq = tone2Eq)) }
        startRun {
            val origVol = s0.volume.huVol
            val origHk = s0.hk.vol; var hkMoved = false
            var rattle: Double? = null; var maybe = false
            var prev: Double? = null; var measuredTo: Int? = null; var clip: Int? = null; var micOver: Int? = null; var slow = false
            val noisy = mutableListOf<Int>()
            try {
                // the background noise first, with no tone: it is taken off each harmonic (DESIGN.md 10.34)
                val noise = VolumeMeasure.avgDb(recordTone(null) ?: throw IllegalStateException("mic"))
                /**
                 * The 2 tones at head-unit volume [v]: the larger distortion and its tone; null: too noisy; thd < 0: the microphone
                 * overloads. [buzz] is then what that distortion comes from; clipping at one tone counts before a rattle at the other.
                 */
                var buzz = Buzz.NONE
                suspend fun measureAt(v: Int): Pair<Double, Double>? {
                    syu.cmd(Syu.SOUND, Syu.CMD_VOLUME, v); settle(700)
                    var worst: Pair<Double, Double>? = null; buzz = Buzz.NONE
                    for (f in tones) {
                        val r = readTone(f, VolumeMeasure.LEVEL_DBFS, noise)
                        if (r.overload) return -1.0 to f
                        val t = r.thd ?: continue; val w = worst; val c = r.cause
                        fun clip(d: Double, b: Buzz) = d > 3 && b != Buzz.RATTLE
                        if (w == null || clip(t, c) && !clip(w.first, buzz) || clip(t, c) == clip(w.first, buzz) && t > w.first) { worst = t to f; buzz = c }
                    }
                    return worst
                }
                for ((i, v) in VOLS.withIndex()) {
                    mark(i, "Measuring", Mark.WAIT)
                    set { it.copy(vcheck = it.vcheck.copy(progress = it.vcheck.progress?.copy(step = i + 1))) }
                    // the larger distortion of the 2 tones; the tone that gave it names the row
                    val w = measureAt(v)
                    val over = w != null && w.first < 0
                    when {
                        over -> { micOver = v; mark(i, "Microphone overloads", Mark.CAUTION) }
                        w == null -> { noisy += v; mark(i, "Too noisy to measure", Mark.NONE) }
                        else -> {
                            // a rattle hides the clipping: the check stops, and says so (DESIGN.md 10.46)
                            if (w.first > 3 && buzz == Buzz.RATTLE) { rattle = w.second; mark(i, "Rattle at ${hz(w.second)}", Mark.CAUTION); break }
                            val clips = w.first > 3
                            if (clips) maybe = buzz == Buzz.UNSURE
                            if (clips) { clip = v; slow = VolumeMeasure.slowRise(prev, w.first) }
                            // each step shows the distortion the run measured (DATA-13)
                            val (text, mk) = volumeStep(w.first, w.second, slow); mark(i, text, mk)
                            if (!clips) { measuredTo = v; prev = w.first }
                        }
                    }
                    if (over || clip != null) break                         // never go louder than the first clipping step
                }
                // the stage that clips (DESIGN.md 10.37): with the HK amp, the clipping volume again with the amp 6 steps lower
                var stage: ClipStage? = null; var sugHk: Int? = null
                val c0 = clip
                if (c0 != null && measuredTo != null && micOver == null && s0.hk.known && origHk >= HK_TEST_DROP) {
                    val low = origHk - HK_TEST_DROP
                    val rowA = "Amp volume $low, volume $c0"
                    set { it.copy(vcheck = it.vcheck.copy(hkLow = low, stageRows = listOf(CheckRow(rowA, "Measuring", Mark.WAIT)),
                        progress = it.vcheck.progress?.let { p -> p.copy(step = VOLS.size + 1, of = VOLS.size + 2, expectS = p.expectS + listOf(5, 20)) })) }
                    hkMoved = true; hkVolume(low)
                    val a = measureAt(c0)
                    val aRow = when { a == null -> CheckRow(rowA, "Too noisy to measure", Mark.NONE); a.first < 0 -> CheckRow(rowA, "Microphone overloads", Mark.CAUTION)
                        else -> volumeStep(a.first, a.second).let { (t, m) -> CheckRow(rowA, t, m) } }
                    set { it.copy(vcheck = it.vcheck.copy(stageRows = listOf(aRow))) }
                    if (a != null && a.first >= 0 && !(a.first > 3 && buzz == Buzz.RATTLE)) {
                        stage = if (a.first <= 3) ClipStage.AMP else ClipStage.HU
                        if (stage == ClipStage.AMP) {
                            set { it.copy(vcheck = it.vcheck.copy(progress = it.vcheck.progress?.copy(step = VOLS.size + 2))) }
                            // volume 36 at amp volumes 6, 8, 10 … steps lower; the first clean one is the suggestion (measured)
                            var hk = low
                            for (t in 0 until HK_SEARCH_TRIES) {
                                if (hk < 0) break
                                val rowB = "Amp volume $hk, volume 36"
                                set { it.copy(vcheck = it.vcheck.copy(stageRows = listOf(aRow, CheckRow(rowB, "Measuring", Mark.WAIT)))) }
                                if (hk != low) hkVolume(hk)
                                val b = measureAt(36)
                                val bRow = when { b == null -> CheckRow(rowB, "Too noisy to measure", Mark.NONE); b.first < 0 -> CheckRow(rowB, "Microphone overloads", Mark.CAUTION)
                                    else -> volumeStep(b.first, b.second).let { (tx, m) -> CheckRow(rowB, tx, m) } }
                                set { it.copy(vcheck = it.vcheck.copy(stageRows = listOf(aRow, bRow))) }
                                if (b == null || b.first < 0) break
                                if (b.first <= 3) { sugHk = hk; break }
                                hk -= 2
                            }
                        }
                    }
                }
                // with the amp side found and an amp volume measured, the offset is not suggested (it lowers the head-unit signal too)
                val (sug, err) = if (stage == ClipStage.AMP && sugHk != null) null to null else suggestOffset(s0.volume.offsetUi, clip, measuredTo)
                set { it.copy(vcheck = it.vcheck.copy(done = true, rattleHz = rattle, maybeRattle = maybe, clipAbove = if (clip != null) measuredTo ?: 0 else null, sugOffset = sug, sugHk = sugHk, stage = stage,
                    before = s0.volume.offsetUi to s0.hk.vol, error = err, measuredTo = measuredTo, noisy = noisy.toList(), micOverAt = micOver, slow = slow,
                    rows = it.vcheck.rows.map { r -> if (r.value.isEmpty()) r.copy(value = "Not played", mark = Mark.NONE) else r })) }
            } catch (e: Exception) {
                set { it.copy(vcheck = it.vcheck.copy(error = when (e.message) { "mic" -> noSignalNext(); "player" -> Msg.SOUND_REFUSED; else -> stopReason })) }
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                withContext(NonCancellable) {
                    signal.stop()
                    // the amp volume back first, then the head-unit volume (DESIGN.md 10.37)
                    if (hkMoved) hkVolume(origHk)
                    val ok = setVolumeConfirmed(origVol)
                    set { it.copy(vcheck = it.vcheck.copy(running = false, progress = null, stageRows = it.vcheck.stageRows.map { r -> if (r.mark == Mark.WAIT) r.copy(value = "Not played", mark = Mark.NONE) else r },
                        error = if (ok) it.vcheck.error else "The head unit did not confirm volume $origVol. Set the volume to $origVol.")) }
                    keepHkVolume()
                }
            }
        }
    }

    // ================= rattle check (DESIGN.md 10.45)
    /** The test volume of the rattle check, [RATTLE_VOL]; kept over a restart. */
    fun setRattleVol(v: Int) { settings.rattleVol = v.coerceIn(RATTLE_VOL); set { it.copy(rattle = it.rattle.copy(testVol = settings.rattleVol)) } }
    /** Tests only: the recording of the rattle check at a head-unit volume, in place of the player and the microphone. */
    @androidx.annotation.VisibleForTesting internal var rattleForTest: ((Int) -> FloatArray?)? = null
    /** Two bass sweeps at the test volume; the frequencies that buzz in both. The volume goes back in every case. */
    fun startRattleCheck() {
        if (_state.value.rattle.running) return
        if (afterTone { startRattleCheck() }) return
        val s0 = _state.value; val v = s0.rattle.testVol
        val refuse = when {
            s0.volume.huVol < 0 || v < 0 -> Msg.VOLUME_UNKNOWN
            s0.source == 2 -> Msg.CALL
            running -> Msg.BUSY
            s0.auto.micDead || !s0.auto.usbReady -> Msg.VOLUME_NO_MIC
            else -> null
        }
        if (refuse != null) { set { it.copy(rattle = it.rattle.copy(error = refuse)) }; return }
        Mic.configure(ctx, s0.auto.usbMic)
        stopReason = null
        val t0 = System.currentTimeMillis()
        fun step(n: Int) = set { if (it.rattle.progress?.step == n) it else it.copy(rattle = it.rattle.copy(progress = Progress(n, 3, t0, listOf(14, 14, 12)))) }
        set { it.copy(rattle = it.rattle.copy(running = true, error = null)) }; step(1)
        startRun {
            val job = coroutineContext[Job]
            try {
                if (!setVolumeConfirmed(v)) throw IllegalStateException("volume")
                val x = rattleForTest.let { t -> if (t != null) t(v) else SweepRun.record(signal, Rattle.LENGTH, { job?.isActive == false },
                    { if (it > Rattle.LEAD + Rattle.SWEEP + Rattle.GAP) step(2) }) { signal.start(fill = Rattle::fill) } }
                job?.ensureActive()
                if (x == null) throw IllegalStateException("mic")
                val r = Rattle.read(x)
                // a steady tone at each frequency tells a rattle from clipping (DESIGN.md 10.46)
                val kinds = HashMap<Double, Buzz>()
                if (!r.found.isNullOrEmpty()) { step(3); settle(400)
                    val quiet = VolumeMeasure.avgDb(recordTone(null) ?: throw IllegalStateException("mic"))
                    for (f in r.found) readTone(f, Rattle.LEVEL_DBFS, quiet).buzz.let { if (it == Buzz.REGULAR || it == Buzz.UNSURE) kinds[f] = it } }
                val err = when (r.fault) { null -> null; Rattle.Fault.OVERLOAD -> Msg.RATTLE_OVERLOAD; Rattle.Fault.NOT_HEARD -> Msg.RATTLE_NOT_HEARD; Rattle.Fault.NOISY -> Msg.TOO_NOISY }
                // a run with no result leaves the result that was there (STATE-07)
                set { it.copy(rattle = if (r.found != null) it.rattle.copy(found = r.found, kinds = kinds, vol = v, at = System.currentTimeMillis()) else it.rattle.copy(error = err)) }
                if (r.found != null) settings.rattle = _state.value.rattle.save()
            } catch (e: Exception) {
                set { it.copy(rattle = it.rattle.copy(error = when (e.message) { "mic" -> noSignalNext(); "player" -> Msg.SOUND_REFUSED; "volume" -> "The head unit did not confirm volume $v. Nothing was played."; else -> stopReason })) }
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally { withContext(NonCancellable) { signal.stop(); rattleVolumeBack(s0.volume.huVol); set { it.copy(rattle = it.rattle.copy(running = false, progress = null)) } } }
        }
    }
    private var toneJob: Job? = null
    /** A tone that plays or that still puts the volume back ends first, then [next] runs. True when there was one. */
    private fun afterTone(next: () -> Unit): Boolean {
        val t = toneJob?.takeIf { it.isActive || !it.isCompleted } ?: return false
        t.cancel(); signal.stop(); scope.launch { t.join(); next() }; return true
    }
    private suspend fun rattleVolumeBack(v: Int) {
        if (!setVolumeConfirmed(v)) set { it.copy(rattle = it.rattle.copy(error = "The head unit did not confirm volume $v. Set the volume to $v.")) }
    }
    /**
     * Holds the tone of a rattle at the volume of its check, so the owner can press on the panels; null stops it. Another
     * frequency changes the tone at once. It ends by itself after [RATTLE_TONE_MS]: a long loud tone heats the speakers.
     */
    fun playRattleTone(hz: Double?) {
        val r = _state.value.rattle
        if (r.running) return
        if (hz == null) { if (r.tone != null) stopRun(); return }
        if (r.tone != null) { set { it.copy(rattle = it.rattle.copy(tone = hz)) }; return }
        if (afterTone { playRattleTone(hz) }) return
        val s0 = _state.value
        val refuse = when { s0.volume.huVol < 0 -> Msg.VOLUME_UNKNOWN; s0.source == 2 -> Msg.CALL; running -> Msg.BUSY; else -> null }
        if (refuse != null) { set { it.copy(rattle = it.rattle.copy(error = refuse)) }; return }
        stopReason = null
        set { it.copy(rattle = it.rattle.copy(tone = hz, error = null)) }
        startRun {
            try {
                if (!setVolumeConfirmed(r.vol)) throw IllegalStateException("volume")
                var now: Double? = null; var end = 0L
                while (isActive) {
                    val want = _state.value.rattle.tone ?: break
                    if (want != now) { now = want; end = System.currentTimeMillis() + RATTLE_TONE_MS; if (!signal.start(Rattle.LEVEL_DBFS, want)) throw IllegalStateException("player") }
                    if (System.currentTimeMillis() > end) break
                    delay(50)
                }
            } catch (e: Exception) {
                set { it.copy(rattle = it.rattle.copy(error = when (e.message) { "player" -> Msg.SOUND_REFUSED; "volume" -> "The head unit did not confirm volume ${r.vol}. Nothing was played."; else -> stopReason })) }
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally { withContext(NonCancellable) { signal.stop(); set { it.copy(rattle = it.rattle.copy(tone = null)) }; rattleVolumeBack(s0.volume.huVol) } }
        }
        toneJob = runJob
    }

    /** Tests only: the recording of a steady tone (Hz), or of the quiet car (null), in place of the player and the microphone. */
    @androidx.annotation.VisibleForTesting internal var toneForTest: ((Double?) -> FloatArray?)? = null
    private suspend fun settle(ms: Long) { if (toneForTest == null) delay(ms) }
    private fun recordTone(f: Double?) = toneForTest.let { t -> if (t != null) t(f) else Mic.record(VolumeMeasure.N * VolumeMeasure.FRAMES) }
    /**
     * Plays a steady tone and reads what it adds (DESIGN.md 10.46). A rattle must be there two times, the second time against a
     * new recording of the quiet car: a car that passes during the first tone is not a rattle.
     */
    private suspend fun readTone(f: Double, level: Double, noise: DoubleArray): VolumeMeasure.Reading {
        suspend fun once(quiet: DoubleArray): VolumeMeasure.Reading {
            if (toneForTest == null && !signal.start(level, f)) throw IllegalStateException("player")
            settle(800)
            val x = recordTone(f) ?: throw IllegalStateException("mic")
            signal.stop()
            return VolumeMeasure.reading(x, f, quiet)
        }
        val a = once(noise)
        if (a.overload || a.buzz != Buzz.RATTLE) return a
        settle(400)
        return once(VolumeMeasure.avgDb(recordTone(null) ?: throw IllegalStateException("mic")))
    }

    /** Sends an amp volume for the stage test and waits for the amp (CAN) to take it; the shown amp value is not changed. */
    private suspend fun hkVolume(v: Int) { syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, Syu.HK_ITEM_VOL, v.coerceIn(0, 63)); delay(800) }

    /**
     * New volume offset (UI %) so the highest volume (36) is as loud as [lastClean] is now. The register is
     * mainVolTob[v] + 60 − H (C32107_DSP §2.1; lower = louder) and H = UI·60/100, so H must fall by
     * mainVolTob[lastClean] − mainVolTob[36] register units. No HK amp suggestion: its step size is not measured here.
     */
    private fun suggestOffset(offsetUi: Int, clip: Int?, lastClean: Int?): Pair<Int?, String?> {
        if (clip == null) return null to null
        if (lastClean == null) return null to "The whole chain clips already at volume $clip. Lower the HK amp volume or the volume offset."
        if (offsetUi < 0) return null to "The volume offset is not known yet. Run the check again."
        val units = MAIN_VOL_TOB[lastClean] - MAIN_VOL_TOB[36]
        val ui = (offsetUi - Math.ceil(units * 100.0 / 60).toInt()).coerceIn(0, 100)
        return ui to null
    }

    private fun mark(i: Int, v: String, m: Mark) = set { s -> s.copy(vcheck = s.vcheck.copy(rows = s.vcheck.rows.mapIndexed { j, r -> if (j == i) r.copy(value = v, mark = m) else r })) }

    /** Sends the offset; "Applied" comes only with the head unit's echo, else a caution after 3 s (audit P13). */
    fun applyVolumeSuggestion() {
        val v = _state.value.vcheck; val o = v.sugOffset ?: return
        syu.cmd(Syu.SOUND, Syu.CMD_VOL_OFFSET, o)
        val at = System.currentTimeMillis()
        v.before?.first?.takeIf { it >= 0 }?.let { settings.volBefore = "$it|$at" }
        set { it.copy(vcheck = it.vcheck.copy(sending = true, sendFailed = false, beforeAt = at)) }
        scope.launch { delay(3000); set { s -> if (s.vcheck.sending) s.copy(vcheck = s.vcheck.copy(sending = false, sendFailed = true)) else s } }
    }
    /**
     * The volume offset from its stepper (10.43). The value on the screen is the head unit's echo; each tap goes on from the
     * last value sent, so quick taps add up while the echo is on its way.
     */
    fun stepOffset(d: Int) {
        val now = _state.value.volume.offsetUi; if (now < 0) return
        val t = System.currentTimeMillis()
        val v = ((if (t - offsetSentAt < 1500) offsetSent else now) + d).coerceIn(0, 100)
        offsetSent = v; offsetSentAt = t
        syu.cmd(Syu.SOUND, Syu.CMD_VOL_OFFSET, v)
    }
    private var offsetSent = -1
    private var offsetSentAt = 0L
    fun restoreVolume() {
        val b = _state.value.vcheck.before ?: return
        if (b.first < 0) return
        // the offset is back only when the head unit echoes it (second review P2-6)
        syu.cmd(Syu.SOUND, Syu.CMD_VOL_OFFSET, b.first)
        set { it.copy(vcheck = it.vcheck.copy(restoring = true, sendFailed = false)) }
        scope.launch { delay(3000); set { s -> if (s.vcheck.restoring) s.copy(vcheck = s.vcheck.copy(restoring = false, sendFailed = true)) else s } }
    }

    /** Sets the amp volume that the stage test measured (DESIGN.md 10.37); Restore sets the one from before. */
    fun applyHkSuggestion() {
        val v = _state.value.vcheck; val h = v.sugHk ?: return
        val was = v.before?.second ?: _state.value.hk.vol
        if (was < 0) return
        val at = System.currentTimeMillis()
        setHk(Syu.HK_ITEM_VOL, h); settings.hkBefore = "$was|$at"
        set { it.copy(vcheck = it.vcheck.copy(hkApplied = true, before = (it.vcheck.before?.first ?: -1) to was, beforeAt = at)) }
    }
    fun restoreHk() {
        val b = _state.value.vcheck.before?.second ?: return
        if (b < 0) return
        setHk(Syu.HK_ITEM_VOL, b); settings.hkBefore = null
        set { it.copy(vcheck = it.vcheck.copy(hkApplied = false)) }
    }

    // ================= auto-tune (J4)
    /** Tests: a USB microphone is connected (Robolectric has no USB input). */
    @androidx.annotation.VisibleForTesting internal var usbForTest: Boolean? = null
    fun refreshMics() {
        val am = ctx.getSystemService(AudioManager::class.java)
        val usb = usbForTest ?: am.getDevices(AudioManager.GET_DEVICES_INPUTS).any { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
        usbName = if (usbForTest != null) usbNameForTest else am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }?.productName?.toString()?.takeIf { it.isNotBlank() }
        Mic.choice = usbName?.let { n -> micChecks[n]?.let { n to it.unprocessed } }
        set { s -> s.copy(auto = s.auto.copy(usbPresent = usb, calibrationOther = settings.calibrationFor?.takeIf { calibration != null && usbName != null && it != usbName })) }
        showMicCheck()
    }
    /** The check result of each microphone, by [micKey] (10.42). */
    private val micChecks = java.util.concurrent.ConcurrentHashMap(readMicChecks())
    /** The chosen microphone by name; null: a USB microphone is chosen and none is connected. */
    private fun micKey(): String? = _state.value.auto.let { if (!it.usbMic) "Head-unit microphone" else if (it.usbPresent) usbName ?: "USB microphone" else null }
    /** The check result that shows belongs to the chosen microphone. */
    private fun showMicCheck() { val r = micKey()?.let { micChecks[it] }; set { it.copy(micCheck = it.micCheck.copy(result = r)) } }
    /** The connected USB microphone, by Android's name. */
    @Volatile private var usbName: String? = null
    @androidx.annotation.VisibleForTesting internal var usbNameForTest: String? = null
    /**
     * The 1 s level check of the head-unit microphone, when the Microphone step opens (TELL-67). On the owner's unit Android
     * gets digital silence from it with every source (test 2026-12-12, docs/HEADUNIT_AUDIO.md 8.8). Needs the permission.
     */
    fun checkHeadUnitMic() {
        if (!_state.value.micGranted || running) return
        scope.launch(Dispatchers.IO) {
            val keep = Mic.device
            Mic.configure(ctx, false)
            val x = Mic.record(48_000)
            Mic.device = keep
            set { it.copy(auto = it.auto.copy(intSilent = x == null || micSilent(x), intCheckedAt = System.currentTimeMillis())) }
        }
    }
    fun autoStep(step: Int) {
        // no microphone that can measure: Level and Measure stay off until one works (review 2026-12-12)
        if (step in 1..2 && _state.value.auto.micDead && _state.value.auto.positionsDone == 0) return
        // the Measure step tab obeys the same level gate as the Measure button (J4, NAV-01)
        if (step == 2 && !measureOpen(_state.value.auto)) return
        if (step != 1) setNoise(false)
        if (step in 1..2) { refreshMics(); Mic.configure(ctx, _state.value.auto.usbMic) }
        set { it.copy(auto = it.auto.copy(step = step.coerceIn(0, 3), error = null)) }
        writeAutoProgress()
    }
    fun setMic(usb: Boolean) { set { it.copy(auto = it.auto.copy(usbMic = usb)) }; showMicCheck(); writeAutoProgress() }
    /** The target curve, chosen on the Review step (A11Y-32): a measured result is solved again for it. */
    fun setTarget(t: String) { set { it.copy(auto = it.auto.copy(target = t)) }; resolveAuto() }

    /** The calibration for a measurement made with the USB microphone ([usb]); never for the head-unit microphone (P3). */
    private fun calFor(usb: Boolean) = if (usb && _state.value.auto.calibrationOther == null) calibration else null
    /**
     * Solves the auto-tune result again from the stored measurement with the current target and calibration (A11Y-32:
     * both are chosen on the Review step). A result from before 0.1.7 has no [AutoTune.raw]: only the target applies.
     */
    private fun wholeDb() = !(_state.value.exact && _state.value.chipWritable)
    private fun resolveAuto() {
        val a = _state.value.auto; val f = a.freqs ?: return; if (a.result == null) return
        val m = a.raw?.let { r -> val c = calFor(a.usbMic)?.at(f); DoubleArray(r.size) { r[it] - (c?.get(it) ?: 0f) } } ?: a.measured ?: return
        val sigma = a.sigma0?.let { Trust.total(f, it, calFor(a.usbMic)) }
        val (bands, before, after) = AutoEq.solve(f, m, a.target, sigma = sigma, place = a.place, wholeDb = wholeDb())
        // other bands than the measured ones: the error after is a prediction again (10.42)
        set { it.copy(auto = it.auto.copy(measured = m, sigma = sigma, result = bands, errBefore = before, errAfter = after, effect = null, verifyNote = null)) }
        writeAutoResult(_state.value.auto)
    }

    /** Auto-tune in progress, kept as it is made (A11Y-36): the step, the microphone, the target and the positions measured. */
    private fun writeAutoProgress() {
        val a = _state.value.auto
        if (a.result != null || (a.step == 0 && places.isEmpty())) { settings.autoProgress = null; return }
        settings.autoProgress = JSONObject().put("step", a.step).put("usb", a.usbMic).put("target", a.target).put("mic", placesMic ?: JSONObject.NULL)
            .put("places", org.json.JSONArray(places.map { p -> JSONObject().put("both", org.json.JSONArray(p.both.toList())).put("left", org.json.JSONArray(p.left.toList())).put("right", org.json.JSONArray(p.right.toList()))
                .put("noise", org.json.JSONArray(p.noise.toList())).put("repeat", org.json.JSONArray(p.repeat.toList())).put("spread", p.spreadDb).put("late", p.rightLateMs ?: JSONObject.NULL) }))
            .apply { stepError?.let { put("steps", org.json.JSONArray(it.toList())) } }.toString()
    }
    /** Resumes an auto-tune that a restart interrupted, at the same step and position (A11Y-36). */
    private fun restoreAutoProgress() = runCatching {
        if (_state.value.auto.result != null) return@runCatching
        val o = JSONObject(settings.autoProgress ?: return@runCatching)
        fun arr(r: org.json.JSONArray) = DoubleArray(r.length()) { r.getDouble(it) }
        // positions from before 0.4.0 (pink noise, "sums") cannot be mixed with sweeps: the measurement starts again
        val kept = o.optJSONArray("places")?.let { a -> List(a.length()) { i -> a.getJSONObject(i).let { p -> Place(arr(p.getJSONArray("both")), arr(p.getJSONArray("left")), arr(p.getJSONArray("right")),
            arr(p.getJSONArray("noise")), arr(p.getJSONArray("repeat")), p.getDouble("spread"), if (p.isNull("late")) null else p.getDouble("late")) } } } ?: emptyList()
        val n = kept.size.coerceAtMost(4)
        places.clear(); places.addAll(kept.take(n)); placesMic = if (o.isNull("mic")) null else o.getString("mic"); stepError = o.optJSONArray("steps")?.let { arr(it) }
        set { it.copy(auto = it.auto.copy(step = o.optInt("step", 0).coerceIn(0, 2), usbMic = o.optBoolean("usb", it.auto.usbMic),
            target = o.optString("target", it.auto.target), positionsDone = n)) }
    }
    fun loadCalibration(name: String, text: String, owner: String? = null) {
        val c = Calibration.parse(text)
        if (c == null) { set { it.copy(auto = it.auto.copy(error = "Not a calibration file. Choose a text file with frequency and dB columns.")) }; return }
        calibration = c; settings.calibration = text; settings.calibrationName = name
        // the file belongs to the microphone that is connected now (10.42)
        settings.calibrationFor = owner ?: usbName
        set { it.copy(auto = it.auto.copy(calibrationName = name, error = null)) }; refreshMics()
        resolveAuto()
    }
    fun calibrationRefused() = set { it.copy(auto = it.auto.copy(error = Msg.FILE_REFUSED)) }
    fun removeCalibration() {
        val text = settings.calibration; val name = _state.value.auto.calibrationName; val owner = settings.calibrationFor
        // Undo puts the file back, with the microphone it belongs to (STATE-07, 10.43)
        if (text != null && name != null) toast("Calibration removed") { loadCalibration(name, text, owner); if (owner == null) settings.calibrationFor = null }
        calibration = null; settings.calibration = null; settings.calibrationName = null; settings.calibrationFor = null
        set { it.copy(auto = it.auto.copy(calibrationName = null, calibrationOther = null)) }
        resolveAuto()
    }

    // ================= microphone check and calibration maker (DESIGN.md 10.30)
    /** Tests only: what the microphone records for [seconds] (silence while no test sound plays): spectrum and peak dBFS. */
    @androidx.annotation.VisibleForTesting internal var micRecorderForTest: ((seconds: Double, sound: Boolean) -> Pair<DoubleArray, Double>?)? = null

    /** Opens a page inside the Auto-tune sheet: "check" or "calibration" (iPadOS push, 10.30). */
    fun openAutoPage(page: String) {
        if (page == "check") refreshMicFacts()
        set { it.copy(autoPage = page, micCheck = it.micCheck.copy(error = null), calMaker = it.calMaker.copy(error = null)) }
    }
    /** Back: the page's run stops, as Close stops it (J4). */
    fun closeAutoPage() {
        if (_state.value.micCheck.running || _state.value.calMaker.measuring) stopRun()
        set { it.copy(autoPage = null) }
    }

    /** The facts of the chosen input (10.30.1): Android's name, rates and channels, and whether the unprocessed path exists. */
    fun refreshMicFacts() {
        refreshMics()
        val usb = _state.value.auto.usbMic
        val f = runCatching {
            Mic.configure(ctx, usb)
            val am = ctx.getSystemService(AudioManager::class.java)
            val d = Mic.device ?: am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
            MicFacts(d?.productName?.toString()?.takeIf { it.isNotBlank() } ?: if (usb) "USB microphone" else "Head-unit microphone",
                d?.sampleRates?.toList() ?: emptyList(), d?.channelCounts?.toList() ?: emptyList(), Mic.unprocessed)
        }.getOrNull()
        set { it.copy(micCheck = it.micCheck.copy(facts = f)) }
    }

    /** One measurement: the test hook, or the microphone (the averaged 1/24-octave spectrum and its peak in dBFS). */
    private fun micRun(seconds: Double, sound: Boolean, cancelled: () -> Boolean): Pair<DoubleArray, Double>? {
        micRecorderForTest?.let { return it(seconds, sound) }
        val peak = doubleArrayOf(-200.0)
        return Rta.measure(seconds, null, peak, cancelled)?.let { it.second to peak[0] }
    }

    /** Tests only: what the microphone records while a sweep run plays ([Sweep]); the bands are the EQ that is on. */
    @androidx.annotation.VisibleForTesting internal var sweepForTest: ((slots: List<Slot>, levelDb: Double, eq: List<Band>) -> FloatArray?)? = null
    /** Plays [slots] and records them. Null when [cancelled]; throws "mic" or "player" on a failure. */
    private suspend fun sweepRun(slots: List<Slot>, levelDb: Double, cancelled: () -> Boolean = { false }): FloatArray? {
        sweepForTest?.let { return it(slots, levelDb, override ?: emptyList()) ?: throw IllegalStateException("mic") }
        val job = kotlin.coroutines.coroutineContext[Job]
        val x = SweepRun.record(signal, slots, levelDb) { job?.isActive == false || cancelled() }
        kotlin.coroutines.coroutineContext.ensureActive()
        return x ?: if (cancelled()) null else throw IllegalStateException("mic")
    }

    /**
     * The microphone check (10.30.1, 10.42), about 25 s: 3 s of silence (the noise floor), then 5 sweeps: 3 at the measuring
     * level (repeatability, distortion, frequency limits), then 10 and 20 dB lower (the level steps). When the steps are not
     * straight, the other Android input path is tested too, and the better one is kept for this microphone.
     */
    fun runMicCheck() {
        if (running) return
        refreshMicFacts()
        if (micKey() == null) { set { it.copy(micCheck = it.micCheck.copy(error = Msg.MIC_USB_MISSING)) }; return }
        set { it.copy(micCheck = it.micCheck.copy(running = true, error = null, progress = Progress(1, 2, System.currentTimeMillis(), listOf(3, 20)))) }
        startRun {
            try { checkMic { false } } catch (e: Exception) {
                set { it.copy(micCheck = it.micCheck.copy(error = runError(e, it.micCheck.error))) }
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                set { it.copy(micCheck = it.micCheck.copy(running = false, progress = null)) }
            }
        }
    }
    /** The check itself, for the check page and for the start of Auto-tune: keeps and shows the result of the chosen microphone. Null when [cancelled]. */
    private suspend fun checkMic(cancelled: () -> Boolean): MicCheckResult? {
        val usb = _state.value.auto.usbMic; val key = micKey() ?: throw IllegalStateException("mic")
        val facts = _state.value.micCheck.facts ?: MicFacts(key, emptyList(), emptyList(), Mic.unprocessed)
        fun step(p: (Progress) -> Progress) = set { it.copy(micCheck = it.micCheck.copy(progress = it.micCheck.progress?.let(p))) }
        val job = kotlin.coroutines.coroutineContext[Job]
        val quiet = micRun(3.0, false) { job?.isActive == false || cancelled() }
        kotlin.coroutines.coroutineContext.ensureActive()
        if (cancelled()) return null
        if (quiet == null) throw IllegalStateException("mic")
        step { it.copy(step = 2) }
        suspend fun read() = sweepRun(Sweep.CHECK, Sweep.LEVEL_DBFS, cancelled)?.let { x -> Sweep.check(x, Sweep.LEVEL_DBFS) to MicMath.rmsDbfs(x, Sweep.locate(x)!!) }
        val first = Mic.unprocessed; var best = read() ?: return null; var raw = first
        if ((best.first.steps?.stepErr ?: 0.0) > MicMath.STEP_OK) {
            step { it.copy(step = 3, of = 3, expectS = listOf(3, 20, 20)) }
            // the other path can fail on a head unit that does not have it: the first result stays
            var other: Pair<Sweep.Check, Double>? = null
            try { Mic.unprocessed = !first; other = read() } catch (e: Sweep.Lost) { } catch (e: IllegalStateException) { if (e is kotlinx.coroutines.CancellationException) throw e }
            finally { if (other != null && (other.first.steps?.stepErr ?: 99.0) < (best.first.steps?.stepErr ?: 99.0) - 0.5) { best = other; raw = !first } else Mic.unprocessed = first }
            if (cancelled()) return null
        }
        val (r, rms) = best; val f = Sweep.freqs; val noise = MicMath.dbfs(f, quiet.first)
        val own = Trust.measured(f, r.level, r.noise, r.repeat, r.steps?.error, r.limits)
        val ok = Trust.range(f, Trust.total(f, own, calFor(usb)))
        val out = MicCheckResult(facts.product, facts.rates, facts.channels, raw, noise, rms - noise, maxOf(r.peakDbfs, quiet.second), r.spreadDb, _state.value.auto.calUsed, System.currentTimeMillis(),
            r.steps?.stepDb, r.steps?.stepErr, r.limits?.let { f[it.first] } ?: 0.0, r.limits?.let { f[it.last] } ?: 0.0, r.thd, ok?.let { f[it.first] } ?: 0.0, ok?.let { f[it.last] } ?: 0.0)
        micChecks[key] = out; writeMicChecks()
        if (usb) Mic.choice = key to raw                                     // the better input path belongs to this microphone
        set { it.copy(micCheck = it.micCheck.copy(facts = facts.copy(unprocessed = raw))) }; showMicCheck()
        return out
    }
    /** The words for a run that failed (COPY-07): the microphone, the player, or no sweep in the recording. */
    private fun runError(e: Exception, old: String?): String? = when { e is Sweep.Lost -> Msg.NO_SWEEP; e.message == "mic" -> noSignalNext(); e.message == "player" -> Msg.SOUND_REFUSED; else -> old }

    /** The reference microphone's own calibration file (10.30.2): kept for the maker; it does not replace the calibration in use. */
    fun setReferenceFile(name: String, text: String) {
        if (Calibration.parse(text) == null) { set { it.copy(calMaker = it.calMaker.copy(error = "Not a calibration file. Choose a text file with frequency and dB columns.")) }; return }
        set { it.copy(calMaker = it.calMaker.copy(refFile = name, refText = text, error = null)) }; writeCalMaker()
    }
    fun referenceRefused() = set { it.copy(calMaker = it.calMaker.copy(error = Msg.FILE_REFUSED)) }
    /** The kind of reference (10.42): a calibrated microphone, or a phone recording. A change starts the maker again. */
    fun setCalKind(phone: Boolean) {
        val m = _state.value.calMaker; if (m.measuring || m.phone == phone) return
        set { it.copy(calMaker = CalMaker(phone = phone, refFile = m.refFile, refText = m.refText)) }; writeCalMaker()
    }
    /** Plays the test sound for a phone that records it at the driver's head. */
    fun playForPhone() {
        if (running) return
        set { it.copy(calMaker = it.calMaker.copy(measuring = true, run = 0, error = null)) }
        startRun {
            try {
                if (sweepForTest == null) { if (!signal.start(Sweep.LEVEL_DBFS, sweeps = Sweep.CHECK)) throw IllegalStateException("player"); delay(Sweep.length(Sweep.CHECK.size) * 1000L / Sweep.RATE + 500) }
                set { it.copy(calMaker = it.calMaker.copy(played = true)) }
            } catch (e: Exception) { set { it.copy(calMaker = it.calMaker.copy(error = runError(e, it.calMaker.error))) }; if (e is kotlinx.coroutines.CancellationException) throw e
            } finally { set { it.copy(calMaker = it.calMaker.copy(measuring = false)) } }
        }
    }
    /** The phone recording [read] (48 kHz, or null when Android cannot read it): its level steps are tested before it is a reference. */
    fun openPhoneRecording(name: String, read: () -> FloatArray?) {
        if (running) return
        set { it.copy(calMaker = it.calMaker.copy(measuring = true, run = 0, error = null)) }
        scope.launch(Dispatchers.IO) {
            var error: String? = null
            try {
                val x = read()
                if (x == null) error = Msg.RECORDING_UNREAD
                else { val r = Sweep.check(x, Sweep.LEVEL_DBFS)
                    if ((r.steps?.stepErr ?: 99.0) > MicMath.STEP_MAX) error = Msg.RECORDING_GAIN
                    else set { it.copy(calMaker = it.calMaker.copy(step = 1, freqs = Sweep.freqs, ref = r.level, refNoise = r.noise, refLo = r.limits?.first ?: -1, refHi = r.limits?.last ?: -1, refInput = name, mine = null, result = null, caution = null, savedName = null)) } }
            } catch (e: Exception) { error = if (e is Sweep.Lost) Msg.RECORDING_NO_SWEEP else Msg.RECORDING_UNREAD }
            set { it.copy(calMaker = it.calMaker.copy(measuring = false, error = error)) }; writeCalMaker()
        }
    }
    /** A step of the maker: the reference, your microphone, the result (only with a result). */
    fun calStep(step: Int) {
        val m = _state.value.calMaker
        if (m.measuring || (step == 1 && m.ref == null) || (step == 2 && m.result == null)) return
        set { it.copy(calMaker = it.calMaker.copy(step = step.coerceIn(0, 2), error = null)) }; writeCalMaker()
    }

    /**
     * Measures one microphone for the maker (10.30.2, 10.42): the same 5 sweeps as the check. [reference]: the calibrated
     * microphone (then step 2); else your microphone, and the result is worked out.
     */
    fun measureCal(reference: Boolean) {
        if (running) return
        refreshMics(); Mic.configure(ctx, _state.value.auto.usbMic)
        val input = Mic.device?.productName?.toString()?.takeIf { it.isNotBlank() } ?: usbName?.takeIf { _state.value.auto.usbMic } ?: if (_state.value.auto.usbMic) "USB microphone" else "Head-unit microphone"
        set { it.copy(calMaker = it.calMaker.copy(measuring = true, run = 0, error = null, savedName = null)) }
        startRun {
            try {
                val quiet = micRun(3.0, false) { false } ?: throw IllegalStateException("mic")
                set { it.copy(calMaker = it.calMaker.copy(run = 1)) }
                val r = Sweep.check(sweepRun(Sweep.CHECK, Sweep.LEVEL_DBFS)!!, Sweep.LEVEL_DBFS); val f = Sweep.freqs
                val lo = r.limits?.first ?: -1; val hi = r.limits?.last ?: -1
                if (reference) set { it.copy(calMaker = it.calMaker.copy(step = 1, freqs = f, ref = r.level, refNoise = r.noise, refLo = lo, refHi = hi, refInput = input, mine = null, result = null, caution = null)) }
                else {
                    val m = _state.value.calMaker
                    val (curve, sigma, range) = if (m.phone) Trust.fromPhone(f, r.level, r.limits, m.ref!!, if (m.refLo >= 0) m.refLo..m.refHi else null)
                        else { val refCal = m.refText?.let { Calibration.parse(it) }?.at(f)?.let { c -> DoubleArray(c.size) { c[it].toDouble() } }
                            MicMath.difference(f, r.level, r.noise, m.ref!!, m.refNoise!!, refCal).let { Triple(it.curve, Trust.fromReference(f, it.range), it.range) } }
                    val changed = kotlin.math.abs(MicMath.bandLevel(f, r.level) - MicMath.bandLevel(f, m.ref)) > MicMath.LEVEL_CHANGE_DB
                    val caution = if (!m.phone && (changed || input == m.refInput)) SAME_MIC else null
                    set { it.copy(calMaker = it.calMaker.copy(step = 2, mine = r.level, mineNoise = quiet.first, mineInput = input, result = curve, sigma = sigma,
                        lo = range?.first ?: -1, hi = range?.last ?: -1, caution = caution)) }
                }
                writeCalMaker()
            } catch (e: Exception) {
                set { it.copy(calMaker = it.calMaker.copy(error = runError(e, it.calMaker.error))) }
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally { set { it.copy(calMaker = it.calMaker.copy(measuring = false, run = 0)) } }
        }
    }

    /** The name of the file the maker saves: "<your microphone> from <reference>, <date>.txt" (10.30.2). */
    fun calFileName(now: Long = System.currentTimeMillis()): String { val m = _state.value.calMaker
        return "${m.mineInput ?: "Microphone"} from ${m.refInput ?: "reference"}, ${java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH).format(java.util.Date(now))}.txt" }
    /** The "Hz dB" text of the maker's result, or null without one. */
    fun calFileText(name: String = calFileName()): String? { val m = _state.value.calMaker; val f = m.freqs ?: return null; val r = m.result ?: return null
        return MicMath.fileText(name, f, r, m.sigma) }

    /** Save calibration (10.30.2): the result becomes the calibration in use; Undo brings the earlier one back (STATE-07). */
    fun saveCalibration() {
        val name = calFileName(); val text = calFileText(name) ?: return
        val prevName = settings.calibrationName; val prevText = settings.calibration
        val prevFor = settings.calibrationFor
        // it belongs to the microphone that was measured (10.42)
        loadCalibration(name, text, _state.value.calMaker.mineInput)
        set { it.copy(calMaker = it.calMaker.copy(savedName = name)) }; writeCalMaker()
        toast("Saved “$name”") {
            if (prevText == null) removeCalibration() else { loadCalibration(prevName ?: "Calibration file", prevText); settings.calibrationFor = prevFor; refreshMics() }
            set { s -> s.copy(calMaker = s.calMaker.copy(savedName = null)) }; writeCalMaker()
        }
    }

    /** The newest 8 results, by microphone. */
    private fun writeMicChecks() { settings.micCheck = JSONObject().put("mics", JSONObject().apply { micChecks.entries.sortedByDescending { it.value.at }.take(8).forEach { put(it.key, micCheckJson(it.value)) } }).toString() }
    private fun readMicChecks(): Map<String, MicCheckResult> = runCatching { val o = JSONObject(settings.micCheck ?: return emptyMap())
        // 0.4.0 kept one result, with the microphone's name in it
        val m = o.optJSONObject("mics") ?: return readMicCheck(o)?.let { mapOf(it.product to it) } ?: emptyMap()
        m.keys().asSequence().mapNotNull { k -> readMicCheck(m.getJSONObject(k))?.let { k to it } }.toMap() }.getOrDefault(emptyMap())
    @androidx.annotation.VisibleForTesting internal fun keepMicCheckForTest(key: String, r: MicCheckResult) { micChecks[key] = r; writeMicChecks() }
    private fun micCheckJson(r: MicCheckResult) =
        JSONObject().put("product", r.product).put("rates", org.json.JSONArray(r.rates)).put("channels", org.json.JSONArray(r.channels))
            .put("unprocessed", r.unprocessed).put("noise", r.noiseDbfs).put("gap", r.gapDb).put("peak", r.peakDbfs).put("spread", r.spreadDb)
            .put("calibration", r.calibration ?: JSONObject.NULL).put("at", r.at).put("stepDb", r.stepDb ?: JSONObject.NULL).put("stepErr", r.stepErr ?: JSONObject.NULL)
            .put("loHz", r.loHz).put("hiHz", r.hiHz).put("thd", r.thd).put("trustLo", r.trustLo).put("trustHi", r.trustHi)
    private fun readMicCheck(o: JSONObject): MicCheckResult? = runCatching {
        if (!o.has("trustLo")) return null                                       // a check from before 0.4.0 had no level steps: check again
        fun ints(k: String) = o.getJSONArray(k).let { a -> List(a.length()) { a.getInt(it) } }
        MicCheckResult(o.getString("product"), ints("rates"), ints("channels"), o.getBoolean("unprocessed"), o.getDouble("noise"), o.getDouble("gap"),
            o.getDouble("peak"), o.getDouble("spread"), if (o.isNull("calibration")) null else o.getString("calibration"), o.getLong("at"),
            if (o.isNull("stepDb")) null else o.getDouble("stepDb"), if (o.isNull("stepErr")) null else o.getDouble("stepErr"), o.getDouble("loHz"), o.getDouble("hiHz"), o.getDouble("thd"), o.getDouble("trustLo"), o.getDouble("trustHi")) }.getOrNull()
    private fun writeCalMaker() {
        val m = _state.value.calMaker
        fun arr(a: DoubleArray?) = a?.let { org.json.JSONArray(it.toList()) } ?: JSONObject.NULL
        settings.calMaker = JSONObject().put("step", m.step).put("freqs", arr(m.freqs)).put("ref", arr(m.ref)).put("refNoise", arr(m.refNoise))
            .put("refInput", m.refInput ?: JSONObject.NULL).put("refFile", m.refFile ?: JSONObject.NULL).put("refText", m.refText ?: JSONObject.NULL)
            .put("mine", arr(m.mine)).put("mineNoise", arr(m.mineNoise)).put("mineInput", m.mineInput ?: JSONObject.NULL).put("result", arr(m.result))
            .put("lo", m.lo).put("hi", m.hi).put("caution", m.caution ?: JSONObject.NULL).put("saved", m.savedName ?: JSONObject.NULL)
            .put("phone", m.phone).put("sigma", arr(m.sigma)).put("refLo", m.refLo).put("refHi", m.refHi).put("sweep", true).toString()
    }
    private fun readCalMaker(): CalMaker = runCatching { val o = JSONObject(settings.calMaker ?: return CalMaker())
        fun arr(k: String) = if (o.isNull(k)) null else o.getJSONArray(k).let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
        fun str(k: String) = if (o.isNull(k)) null else o.getString(k)
        // spectra from before 0.4.0 (pink noise) cannot be compared with a sweep: only the reference file is kept
        if (!o.optBoolean("sweep")) return CalMaker(refFile = str("refFile"), refText = str("refText"))
        CalMaker(o.optInt("step", 0), arr("freqs"), arr("ref"), arr("refNoise"), str("refInput"), str("refFile"), str("refText"), arr("mine"), arr("mineNoise"),
            str("mineInput"), arr("result"), o.optInt("lo", -1), o.optInt("hi", -1), str("caution"), savedName = str("saved"),
            phone = o.optBoolean("phone"), sigma = arr("sigma"), refLo = o.optInt("refLo", -1), refHi = o.optInt("refHi", -1)) }.getOrDefault(CalMaker())
    init { set { it.copy(calMaker = readCalMaker()) } }

    private val levelWatch = LevelWatch()
    fun setNoise(on: Boolean) {
        levelJob?.cancel(); levelWatch.feed(-1, 0); set { it.copy(auto = it.auto.copy(levelCaution = 0)) }
        if (!on) { signal.stop(); set { it.copy(auto = it.auto.copy(noise = false, levelPct = -1)) }; onMicInUse?.invoke(false); return }
        if (runJob?.isActive == true) return
        if (!signal.start(-12.0)) { set { it.copy(auto = it.auto.copy(error = Msg.SOUND_REFUSED)) }; return }
        onMicInUse?.invoke(true)
        set { it.copy(auto = it.auto.copy(noise = true, error = null, levelOk = false)) }
        levelJob = scope.launch(Dispatchers.IO) {
            var fails = 0
            try {
                cleanOutput(true)
                while (isActive) {
                    val m = Rta.measure(0.4, cal()) { !isActive }
                    if (m == null) {
                        if (++fails >= 3) { set { it.copy(auto = it.auto.copy(error = noSignalNext(), levelPct = -1)) }; break }
                        delay(500); continue
                    }
                    fails = 0
                    val lvl = Rta.level(m.second, m.first)   // dBFS, about −70…−10
                    val pct = ((lvl + 70) / 60 * 100).roundToInt().coerceIn(0, 100)
                    val was = _state.value.auto.levelCaution
                    val now = levelWatch.feed(pct, System.currentTimeMillis())
                    if (was == 0 && now != 0) warningShown("W24") else if (was != 0 && now == 0) warningAccepted("W24")
                    set { it.copy(auto = it.auto.copy(levelPct = pct, levelCaution = now, levelOk = it.auto.levelOk || pct in 55..77)) }
                }
            } finally { withContext(NonCancellable) { signal.stop(); if (runJob?.isActive != true) cleanOutput(false); set { it.copy(auto = it.auto.copy(noise = false)) }; onMicInUse?.invoke(false) } }
        }
    }


    /** The level of the sweeps: 6 dB lower after a position clipped. */
    private var sweepLevel = Sweep.LEVEL_DBFS
    /**
     * Measures one place (10.42): L, R, L, R. Repeats that differ by more than ±[Place.STEADY] dB are measured again, up to
     * 2 times, and the closest pair counts; a clipped recording is measured again 6 dB lower; a recording with lost samples
     * or with no sweep is measured again once. Null when the run was paused.
     */
    private suspend fun measurePlace(first: Boolean, name: String): Place? {
        val paused = { _state.value.auto.paused != null }
        fun say(q: Pair<Mark, String>?) = set { it.copy(auto = it.auto.copy(quality = q)) }
        var shots = emptyList<Pair<Sweep.Shot, Sweep.Shot>>(); var steps: Sweep.Steps? = null; var lost = 0; var again = 0
        if (!first) say(null)                                                // position 1: the verdict of the microphone stays
        while (true) {
            val slots = if (first && steps == null) Sweep.PLACE_FIRST else Sweep.PLACE
            val x = sweepRun(slots, sweepLevel, paused) ?: return null
            if (paused()) return null
            val (r, all) = try { Sweep.position(x, slots, sweepLevel, shots) } catch (e: Sweep.Lost) { if (++lost > 1) throw e; say(Mark.WAIT to "Test sound not clear: measuring $name again"); continue }
            if (r.peakDbfs >= CLIP_AT && sweepLevel > Sweep.LEVEL_DBFS - 12) { sweepLevel -= 6; shots = emptyList(); say(Mark.WAIT to "Too loud: measuring $name again, 6\u00A0dB lower"); continue }
            if (first && steps == null) steps = Sweep.steps(x, slots, sweepLevel)
            shots = all
            if (r.spreadDb > Place.STEADY && again < 2) { again++; say(Mark.WAIT to "Not steady: measuring $name again"); continue }
            if (first) stepError = steps?.error
            val cap = name.replaceFirstChar { it.uppercase() }
            say(when {
                (steps?.stepErr ?: 0.0) > MicMath.STEP_MAX -> Mark.CAUTION to MicMath.CHANGES_LEVEL
                r.spreadDb > Place.STEADY -> Mark.CAUTION to "$cap is not steady: it counts less"
                else -> Mark.OK to "$cap is steady to ±${"%.1f".format(java.util.Locale.ROOT, maxOf(r.spreadDb, 0.1))}\u00A0dB" })
            return Place(r.both, r.left, r.right, r.noise, r.repeat, minOf(r.spreadDb, 10.0), r.rightLateMs)
        }
    }

    fun measurePositions() {
        if (running || _state.value.auto.micDead) return
        refreshMicFacts(); val mic = micKey()
        // positions of two microphones are not mixed (10.42)
        val other = places.isNotEmpty() && placesMic != null && placesMic != mic
        if (other) set { it.copy(auto = it.auto.copy(positionsDone = 0)) }
        // a Stop keeps the positions measured so far: Start goes on from the next one (STATE-05)
        val from = if (_state.value.auto.positionsDone in 1..4 && places.size == _state.value.auto.positionsDone) places.size else 0
        if (from == 0) { places.clear(); placesMic = mic; stepError = null; sweepLevel = Sweep.LEVEL_DBFS }
        val usb = Mic.device != null || (usbForTest == true && _state.value.auto.usbMic)
        val old = _state.value.auto
        set { it.copy(auto = it.auto.copy(positionsDone = from, measuring = true, paused = null, error = null, waitingNext = false, savedAs = null, stopNote = null, quality = if (other) Mark.NONE to Msg.OTHER_MIC else null, result = null, effect = null, verifyNote = null)) }
        // measure the car, not the current settings: the equalizer is flat while Auto-tune measures (owner 2026-12-17)
        val flat = flatForMeasure(); val (dl, dr) = delaysOn()
        startRun {
            try {
                flat.apply()
                var pos = from
                // a microphone with no result is checked first, at position 1 (10.42)
                while (pos == 0 && mic != null && micChecks[mic] == null) {
                    while (_state.value.auto.paused != null) delay(300)
                    set { it.copy(auto = it.auto.copy(checking = true)) }
                    val r = checkMic { _state.value.auto.paused != null }
                    set { it.copy(auto = it.auto.copy(checking = false)) }
                    val (mark, text) = r?.verdict ?: continue                // interrupted: checked again
                    // a danger stops the run once; the result is kept, so the next start measures
                    if (mark == Mark.DANGER) { set { it.copy(auto = it.auto.copy(quality = mark to text.trimEnd('.') + ". Start again to measure anyway.")) }; return@startRun }
                    set { it.copy(auto = it.auto.copy(quality = mark to text)) }
                }
                while (pos < 5) {
                    while (_state.value.auto.paused != null) delay(300)
                    places += measurePlace(pos == 0, "position ${pos + 1}") ?: continue      // interrupted: this position is measured again
                    pos++
                    set { it.copy(auto = it.auto.copy(positionsDone = pos)) }
                    writeAutoProgress()                                    // a restart resumes at the next position (A11Y-36)
                    // the driver moves the microphone and says when (STATE-39): no timer
                    if (pos < 5) { set { it.copy(auto = it.auto.copy(waitingNext = true)) }; while (_state.value.auto.waitingNext) delay(150) }
                }
                val f = Sweep.freqs; val all = places.toList(); val raw = Place.average(all); val noise = Place.noise(all)
                val sigma0 = Trust.measured(f, raw, noise, Place.repeat(all), stepError, Sweep.limits(raw, noise)); val place = Place.differ(f, all)
                val cal = calFor(usb); val sigma = Trust.total(f, sigma0, cal)
                val c = cal?.at(f); val avg = DoubleArray(f.size) { raw[it] - (c?.get(it) ?: 0f) }
                val late = all[0].rightLateMs
                // no frequency can be trusted: no result, not a wrong one
                if (Trust.range(f, sigma) == null) { places.clear(); throw IllegalStateException("range") }
                val (bands, before, after) = AutoEq.solve(f, avg, _state.value.auto.target, sigma = sigma, place = place, wholeDb = wholeDb())
                // the measurement time goes with the result (TELL-28)
                set { it.copy(auto = it.auto.copy(freqs = f, measured = avg, raw = raw, sigma0 = sigma0, sigma = sigma, place = place, usbMic = usb, result = bands, errBefore = before, errAfter = after,
                    measuredAt = System.currentTimeMillis(), savedAs = null, rightLateMs = late, lateOwnMs = late?.plus((dl - dr) * DELAY_STEP_MS), leftLouderDb = Place.leftLouder(f, all), delaySet = false, verifying = true)) }
                writeAutoResult(_state.value.auto); settings.autoProgress = null
                places.clear()
                checkResult(all[4])
            } catch (e: Exception) {
                set { it.copy(auto = it.auto.copy(error = if (e.message == "range") Msg.NO_RANGE else runError(e, it.auto.error), positionsDone = if (e.message == "range") 0 else it.auto.positionsDone)) }
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                withContext(NonCancellable) { flat.restore() }
                // a run that ended with no new result leaves the old one on Review (STATE-07, 10.43)
                set { if (it.auto.result == null && old.result != null) it.copy(auto = it.auto.copy(result = old.result, effect = old.effect, verifyNote = old.verifyNote, savedAs = old.savedAs)) else it }
                // a result is there: Review shows it, also when the check of it was stopped
                set { it.copy(auto = it.auto.copy(measuring = false, checking = false, paused = null, waitingNext = false, step = if (it.auto.verifying && it.auto.result != null) 3 else it.auto.step, verifying = false)) }
            }
        }
    }

    /**
     * Measures the result (10.42): the new EQ goes on, and the same place is measured again. [off]: that place without it.
     * What the EQ changed ([AutoTune.effect]) goes on top of the average of the positions. When it is not what the bands
     * promise (over [REFINE_DB]), the place is measured without the EQ once more: that shows whether the microphone moved or
     * the EQ does something else. Only in the second case the bands are solved again and measured; the better ones stay.
     */
    private suspend fun checkResult(off: Place) {
        val f = Sweep.freqs; val a = _state.value.auto; val m = a.measured ?: return; val sigma = a.sigma; val first = a.result ?: return
        val ok = AutoEq.scored(f, sigma); val mid = ok.filter { f[it] in 200.0..3000.0 }.ifEmpty { ok }
        fun note(t: String) = set { it.copy(auto = it.auto.copy(effect = null, verifyNote = t)) }
        fun less(x: Place, y: Place) = DoubleArray(f.size) { x.both[it] - y.both[it] }
        fun curve(b: List<Band>) = DoubleArray(f.size) { Eq.curveDb(b, f[it]) }
        /** 1/3 octave, its middle at 0 dB. */
        fun shape(d: DoubleArray): DoubleArray { val x = MicMath.smooth(f, d, 3.0); val o = mid.map { x[it] }.sorted()[mid.size / 2]; return DoubleArray(f.size) { x[it] - o } }
        fun miss(e: DoubleArray, b: List<Band>): DoubleArray { val c = curve(b); return shape(DoubleArray(f.size) { e[it] - c[it] }) }
        fun max(d: DoubleArray) = ok.maxOf { kotlin.math.abs(d[it]) }
        fun after(e: DoubleArray) = AutoEq.error(f, DoubleArray(f.size) { m[it] + e[it] }, a.target, sigma)
        fun keep(b: List<Band>, e: DoubleArray) { set { it.copy(auto = it.auto.copy(result = b, effect = e, errAfter = after(e), verifyNote = null)) }; writeAutoResult(_state.value.auto) }
        suspend fun with(b: List<Band>): Place? { override = b; push(); if (sweepForTest == null) delay(600)
            while (true) { while (_state.value.auto.paused != null) delay(300); val p = measurePlace(false, "the result") ?: continue; return p.takeIf { it.spreadDb <= Place.STEADY } } }
        try {
            val on = with(first) ?: return note(Msg.CHECK_UNSTEADY)
            var e1 = less(on, off)
            if (max(miss(e1, first)) <= REFINE_DB) return keep(first, e1)
            val off2 = with(emptyList()) ?: return note(Msg.CHECK_UNSTEADY); val e1b = less(on, off2)
            val moved = max(shape(less(off2, off))) > Place.STEADY
            if (max(miss(e1b, first)) < max(miss(e1, first))) e1 = e1b
            val d1 = miss(e1, first)
            if (max(d1) <= REFINE_DB) return keep(first, e1)
            if (moved || kotlin.math.sqrt(ok.sumOf { d1[it] * d1[it] } / ok.size) > MISS_MAX_DB) return note(Msg.CHECK_MOVED)
            keep(first, e1)
            val (second, _, _) = AutoEq.solve(f, DoubleArray(f.size) { m[it] + d1[it] }, a.target, sigma = sigma, place = a.place, wholeDb = wholeDb())
            if (second == first) return
            val e2 = less(with(second) ?: return, off2); val d2 = miss(e2, second)
            // the EQ does what it says after all: the first difference was a disturbance
            if (max(d2) <= REFINE_DB) { val c = curve(first); keep(first, DoubleArray(f.size) { c[it] + d2[it] }) }
            else if (after(e2) < after(e1) - 0.05) keep(second, e2)
        } catch (e: Sweep.Lost) { if (_state.value.auto.effect == null) note(Msg.CHECK_UNSTEADY) }
    }

    /** "Measure the result" (10.42): after a new target or calibration, at one place: with the EQ flat, then with the result. */
    fun verifyResult() {
        val a = _state.value.auto
        if (running || a.micDead || a.result == null || a.measured == null || a.freqs?.size != Sweep.freqs.size) return
        refreshMics(); Mic.configure(ctx, a.usbMic); sweepLevel = Sweep.LEVEL_DBFS
        set { it.copy(auto = it.auto.copy(measuring = true, verifying = true, paused = null, error = null, verifyNote = null, quality = null)) }
        val flat = flatForMeasure()
        startRun {
            try {
                flat.apply()
                var off: Place? = null; while (off == null) { while (_state.value.auto.paused != null) delay(300); off = measurePlace(false, "the car") }
                checkResult(off)
            } catch (e: Exception) { set { it.copy(auto = it.auto.copy(error = runError(e, it.auto.error))) }; if (e is kotlinx.coroutines.CancellationException) throw e
            } finally { withContext(NonCancellable) { flat.restore() }; set { it.copy(auto = it.auto.copy(measuring = false, verifying = false, paused = null)) } }
        }
    }

    /** The delays that are on now, in 0.08 ms steps (left, right). */
    private fun delaysOn(): Pair<Int, Int> = _state.value.speakers.let { if (it.surround == true) it.delaySteps() else 0 to 0 }
    /** The measured delay (10.42): the distances that make both sides arrive together at the driver's head; Undo puts the old ones back. */
    fun setMeasuredDelay() {
        val ms = _state.value.auto.lateOwnMs ?: return
        val old = _state.value.speakers; val (l, r) = distancesFor(old.distL, ms)
        fun put(dl: Int, dr: Int, entered: Boolean, driver: Boolean) {
            settings.distL = dl; settings.distR = dr; settings.distEntered = entered
            set { it.copy(speakers = it.speakers.copy(distL = dl, distR = dr, distEntered = entered)) }; setSeat(driver) }
        put(l, r, true, true)
        set { it.copy(auto = it.auto.copy(delaySet = true)) }; writeAutoResult(_state.value.auto)
        toast("Set the measured delay") { put(old.distL, old.distR, old.distEntered, old.seatDriver); set { it.copy(auto = it.auto.copy(delaySet = false)) }; writeAutoResult(_state.value.auto) }
    }

    /**
     * Everything that changes the sound on top of the car: the preset (both banks), the app's loudness and road-noise
     * bands, the chip loudness and the HK amp tone. Auto-tune sets these flat while it measures and puts them back after,
     * so the result is not corrected twice.
     */
    private inner class FlatForMeasure(private val chipLoud: Boolean?, private val tone: List<Pair<Int, Int>>) {
        suspend fun apply() {
            override = emptyList(); push(); delay(40)
            if (chipLoud == true) { syu.cmd(Syu.SOUND, Syu.CMD_LOUDNESS, 0); delay(40) }
            for ((item, v) in tone) if (v != HK_TONE_FLAT) { syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, item, HK_TONE_FLAT); delay(40) }
            delay(400)
        }
        suspend fun restore() {
            for ((item, v) in tone) if (v != HK_TONE_FLAT) { syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, item, v); delay(40) }
            if (chipLoud == true) { syu.cmd(Syu.SOUND, Syu.CMD_LOUDNESS, 1); delay(40) }
            override = null; push()
        }
    }
    private fun flatForMeasure(): FlatForMeasure {
        val s = _state.value
        val tone = listOf(Syu.HK_ITEM_BASS, Syu.HK_ITEM_MID, Syu.HK_ITEM_TREBLE).filter { s.hk.itemKnown(it) }.map { it to s.hk.item(it) }
        return FlatForMeasure(s.fx.chipLoudness, tone)
    }
    /** The positions measured so far, and the level-step error of the first one (10.42). */
    private val places = ArrayList<Place>()
    /** The microphone that measured [places] (10.42). */
    private var placesMic: String? = null
    private var stepError: DoubleArray? = null
    init { restoreAutoProgress() }
    /** The microphone is at the next position (STATE-39). */
    fun nextPosition() { if (_state.value.auto.paused != null) return; set { it.copy(auto = it.auto.copy(waitingNext = false)) } }
    /** The cause, by the microphone in use (COPY-07). */
    private fun noSignal() = if (_state.value.auto.usbMic && _state.value.auto.usbPresent) "No signal from the USB microphone" else "No signal from the head-unit microphone"
    /** The cause and the next step, for Auto-tune and the volume check (COPY-07). */
    private fun noSignalNext() = noSignal() + if (_state.value.auto.usbMic && _state.value.auto.usbPresent) ". Check the cable. Then try again." else ". Try again."
    private fun pauseMeasure(why: String) = set { s -> if (s.auto.measuring) s.copy(auto = s.auto.copy(paused = why)) else s }
    /** "Measure again" after a pause; not during a call: the call audio never goes into a measurement (J4, STATE-32). */
    fun resumeMeasure() { if (_state.value.inCall) return; set { it.copy(auto = it.auto.copy(paused = null)) } }

    // ================= system check (capabilities the app can test by itself)
    fun runSystemCheck() = scope.launch(Dispatchers.IO) {
        val s = _state.value
        val am = ctx.getSystemService(AudioManager::class.java)
        val usb = am.getDevices(AudioManager.GET_DEVICES_INPUTS).any { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
        val rows = listOfNotNull(
            accRow(),
            // the software and the day it changed (J9, STATE-20)
            s.software?.let { sw -> CheckRow("Head-unit software", sw + if (s.softwareChangedAt > 0) "; changed on ${dayText(s.softwareChangedAt)}" else "", Mark.OK) },
            CheckRow("Head-unit service", if (syu.state.value == LinkState.CONNECTED) "Connected" else "Not connected", if (syu.state.value == LinkState.CONNECTED) Mark.OK else Mark.DANGER),
            CheckRow("Sound chip", if (chipId == Syu.CHIP_C32107) "C32107" else if (chipId < 0) "Not read" else "Not the C32107 (reports $chipId)", if (chipId == Syu.CHIP_C32107) Mark.OK else Mark.CAUTION),
            // "Checking" until the probe answers (J9, TELL-67)
            CheckRow("Direct chip access", when { s.chipWritable -> "Writable"; _state.value.probing -> "Checking"; else -> "Not writable: 1\u00A0dB steps" },
                when { s.chipWritable -> Mark.OK; _state.value.probing -> Mark.WAIT; else -> Mark.CAUTION }),
            CheckRow("Factory Harman Kardon (HK) amp", if (s.hk.present) "Found" else "Not found", if (s.hk.present) Mark.OK else Mark.NONE),
            CheckRow("Car protocol", if (s.carProtocol == 439) "Subaru, 439" else if (s.carProtocol < 0) "Not read" else s.carProtocol.toString(), if (s.carProtocol == 439) Mark.OK else Mark.NONE),
            CheckRow("Media effects", when (s.fx.effectsAvailable) { true -> "Available"; false -> "Refused by Android"; null -> "Not checked" }, if (s.fx.effectsAvailable == true) Mark.OK else Mark.CAUTION),
            CheckRow("Media spectrum", if (projection != null) "Allowed" else "Asks when you choose Media", if (projection != null) Mark.OK else Mark.NONE),
            CheckRow("Microphone", if (usb) "USB microphone" else "Head-unit microphone only", if (usb) Mark.OK else Mark.NONE))
        set { it.copy(checks = rows) }
    }

    /** How the app ended last time, from Android's own record (owner 2026-12-15: the head unit stops the app at ACC off). */
    private fun accRow(): CheckRow {
        if (Build.VERSION.SDK_INT < 30) return stopRow(null, 0L, null, settings.autoStartAt)
        val e = runCatching { ctx.getSystemService(android.app.ActivityManager::class.java).getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull() }.getOrNull()
            ?: return stopRow(null, 0L, null, settings.autoStartAt)
        return stopRow(e.reason, e.timestamp, e.description, settings.autoStartAt)
    }

    // ================= spectrum
    /** From the service: the new capture, or null when it stopped or was refused. */
    fun onProjection(p: MediaProjection?) {
        projection = p
        set { it.copy(captureAllowed = p != null) }
        if (p == null) set { it.copy(spectrumNote = null) }
        if (_state.value.screen == Screen.EQ) restartSpectrum()
    }
    val needsProjection get() = projection == null
    /** The screen shows the spectrum (Tune in front): a call stops the source, and the end of the call starts it again. */
    @Volatile private var spectrumWanted = false
    /**
     * The spectrum source opens and closes its recorder on this one worker, in call order: a recorder start or stop can take
     * 100–300 ms on the head unit, and the main thread must draw the new page at once (PLAT-51, STATE-02).
     */
    private val spectrumIo = Dispatchers.IO.limitedParallelism(1)
    /** Counts the source starts and stops: a frame of a stopped source is not drawn. */
    @Volatile private var spectrumGen = 0
    /** Tests only: the spectrum worker has done every start and stop that was asked. */
    @androidx.annotation.VisibleForTesting internal fun spectrumSettled() = runBlocking { withContext(spectrumIo) {} }

    fun restartSpectrum() {
        spectrumWanted = true
        scope.launch(spectrumIo) { restartSpectrumNow() }
    }
    private fun restartSpectrumNow() {
        if (!spectrumWanted) return
        stopSourceNow()
        val k = _state.value.spectrum
        // during a call the Mic and Media spectrum stay off (the call audio is never analysed)
        val paused = _state.value.inCall && (k == SpectrumKind.MIC || k == SpectrumKind.MEDIA)
        set { it.copy(spectrumPaused = if (paused) Msg.CALL_PAUSED else null) }
        if (paused) return
        val src: SpectrumSource? = when (k) {
            SpectrumKind.OFF -> null
            // no consent: no spectrum; Tune shows the caution with "Allow capture" (the 8-bit Visualizer fallback was
            // removed: 47 Hz steps, normalised to full height, before the chip; 2026-12-06)
            SpectrumKind.MEDIA -> projection?.let { MediaCaptureSource(it, chip, onBlocked = { b -> set { s -> s.copy(spectrumNote = if (b) "This app blocks capture: sound chip spectrum shown." else null) } }) }
            // digital silence for 1 s: Android gives the microphone to a call (or another app); say so, not an empty graph
            SpectrumKind.MIC -> if (!_state.value.auto.usbPresent) { set { it.copy(spectrumNote = Msg.MIC_NO_USB) }; null } else { Mic.configure(ctx, true); MicSource(cal(), onSilent = { q -> set { s -> s.copy(spectrumNote = if (q) Msg.MIC_SILENT else if (s.spectrumNote == Msg.MIC_SILENT) null else s.spectrumNote) } }) }
            SpectrumKind.CHIP -> ChipSpectrumSource(chip)
        }
        val gen = spectrumGen
        if (src != null && !src.start { f -> if (gen == spectrumGen) onFrame(f) }) {
            // plain words and what to do (second review T12)
            set { it.copy(spectrumNote = when (k) { SpectrumKind.CHIP -> Msg.CHIP_NO_DATA
                SpectrumKind.MIC -> "No microphone. Connect one, or allow the microphone for the app."; else -> "Capture refused. Tap Media to ask again." }) }
            return
        }
        spectrumSource = src
        if (src != null) watchIdle()
    }
    /** No frame for 1 s: clear the trace and say so (audit T1). */
    private fun watchIdle() {
        lastFrameAt = System.currentTimeMillis()
        idleJob?.cancel()
        idleJob = scope.launch {
            while (isActive) {
                delay(300)
                if (System.currentTimeMillis() - lastFrameAt > 1000 && !_state.value.spectrumIdle && !_state.value.spectrumHold) { set { it.copy(spectrumIdle = true) } }      // the last frame stays, faded (MOT-15)
            }
        }
    }
    /** Tests only: one frame from a source, then the source goes quiet. */
    @androidx.annotation.VisibleForTesting internal fun frameForTest(f: SpectrumFrame) { watchIdle(); onFrame(f) }
    @Volatile private var lastFrameAt = 0L
    private var idleJob: Job? = null
    /** Reduced motion (Android "Remove animations"): the cabin light holds still. */
    private val reducedMotion get() = _state.value.reducedMotion
    private var lastDrawn = 0L
    private fun onFrame(f: SpectrumFrame) {
        val now = System.currentTimeMillis()
        lastFrameAt = now
        if (_state.value.spectrumHold) {
            hiddenFrames++
            if (now - hiddenShownAt >= 1000) { hiddenShownAt = now; val n = hiddenFrames; set { it.copy(spectrumHidden = n) } }
            return
        }
        // reduced motion: the spectrum redraws 4 times a second (MOT-35)
        // each frame eases in from the one before (about 80 ms at the data rate; MOT-14); reduced motion: 4 a second, no easing
        if (!reducedMotion || now - lastDrawn >= 250) {
            val prev = _frame.value
            _frame.value = if (!reducedMotion && prev != null && prev.source == f.source && prev.db.size == f.db.size)
                SpectrumFrame(f.source, f.freqs, FloatArray(f.db.size) { k -> prev.db[k] + (f.db[k] - prev.db[k]) * 0.7f }) else f
            lastDrawn = now }
        if (_state.value.spectrumIdle) set { it.copy(spectrumIdle = false) }
        _ambient.value = if (reducedMotion || _state.value.cabinStill) 0.6f else nextAmbient(_ambient.value, frameLevel(f.db))
    }
    /** The screen no longer shows the spectrum (another screen, the app in the background). */
    fun stopSpectrum() { spectrumWanted = false; stopSource() }
    /** The trace clears at once; the recorder closes on the spectrum worker. */
    private fun stopSource() { spectrumGen++; idleJob?.cancel(); idleJob = null; _frame.value = null
        scope.launch(spectrumIo) { stopSourceNow() }
        if (_state.value.spectrumIdle) set { it.copy(spectrumIdle = false) } }
    private fun stopSourceNow() { spectrumGen++; idleJob?.cancel(); idleJob = null; spectrumSource?.stop(); spectrumSource = null; _frame.value = null
        if (_state.value.spectrumIdle) set { it.copy(spectrumIdle = false) } }

    // ================= this car
    /** The owner's amplifier choice (COMP-30): stored; the radio group never shows a default as a choice. */
    fun setAmp(a: String) { settings.ampChoice = a; set { it.copy(amp = a, ampChoice = a) }; schedulePush() }
    fun setPfSel(k: String) = set { it.copy(pfSel = k) }
    fun setPf(m: PassiveModel) { set { it.copy(pf = it.pf + (it.pfSel to m)) }; savePf() }
    private fun savePf() = runCatching {
        settings.pf = JSONObject().apply { _state.value.pf.forEach { (k, m) -> put(k, JSONObject().put("c", m.cUf).put("l", m.lMh).put("re", m.re).put("fs", m.fs).put("qts", m.qts).put("le", m.leMh)) } }.toString()
    }
    private fun loadPf(): Map<String, PassiveModel> {
        val def = UiState().pf
        val o = runCatching { JSONObject(settings.pf ?: return def) }.getOrNull() ?: return def
        return def.mapValues { (k, d) -> o.optJSONObject(k)?.let { j -> runCatching { PassiveModel(j.getDouble("c"), j.getDouble("l"), j.getDouble("re"), j.getDouble("fs"), j.getDouble("qts"), j.getDouble("le")) }.getOrNull() } ?: d }
    }

    // ================= acoustic system check (the design's 8 tests; microphone at the driver's head)
    /** Everything the check can change, taken before it starts and restored in `finally`. */
    private data class Snapshot(val vol: Int, val balFade: Pair<Int, Int>, val subOn: Boolean?, val subLevel: Int, val surround: Boolean?,
                                val delays: Map<Int, Int>, val hkBal: Int, val hkFade: Int)

    fun startAcousticCheck() {
        if (_state.value.dialog == Dialog.SystemCheckWarning) warningOverridden("W03")
        if (running) { set { it.copy(dialog = null, acousticResult = Msg.BUSY) }; return }
        if (_state.value.source == 2) { set { it.copy(dialog = null, acousticResult = Msg.CALL) }; return }
        val hkAmp = _state.value.amp == "hk"
        val names = listOf("Left and right routing", if (hkAmp) "Harman Kardon (HK) amp fade" else "Head-unit fade", "Head-unit sub output", "Step size of the HK amp", "Volume chain",
            "Effects on CarPlay and Android Auto", "Delay calibration", "Equalizer model check")
        Mic.configure(ctx, _state.value.auto.usbMic)
        // the head-unit microphone runs through the head unit's noise reduction (2026-12-06 log): level results are not repeatable
        val usb = Mic.device != null
        stopReason = null
        set { it.copy(dialog = null, acousticRunning = true, acousticResult = null, acoustic = names.map { n -> CheckRow(n, "Not checked", Mark.NONE) },
            acousticProgress = Progress(1, names.size, System.currentTimeMillis(), ACOUSTIC_SECONDS)) }
        val s0 = _state.value
        val snap = Snapshot(s0.volume.huVol, s0.balFade, s0.speakers.subOn, s0.speakers.subLevel, s0.speakers.surround, s0.speakers.delays,
            if (s0.hk.itemKnown(Syu.HK_ITEM_BAL)) s0.hk.bal else -1, if (s0.hk.itemKnown(Syu.HK_ITEM_FADE)) s0.hk.fade else -1)
        startRun {
            fun row(i: Int, v: String, m: Mark) = set { s -> s.copy(acoustic = s.acoustic.mapIndexed { j, r -> if (j == i) r.copy(value = v, mark = m) else r },
                acousticProgress = if (m == Mark.WAIT) s.acousticProgress?.copy(step = i + 1) else s.acousticProgress) }
            suspend fun cmd(vararg a: Int) { syu.cmd(Syu.SOUND, a[0], *a.copyOfRange(1, a.size)); delay(40) }
            suspend fun level(seconds: Double = 2.0, ch: Char = 'B', lowOnly: Boolean = false): Double {
                if (!signal.start(-12.0, channel = ch)) throw IllegalStateException("player")
                delay(1200)                     // the head unit un-mutes the app about 0.9 s after the sound starts (2026-12-06 log)
                val m = Rta.measure(seconds, cal()) { false } ?: throw IllegalStateException("mic")
                signal.stop()
                val (f, d) = m
                return if (lowOnly) 10 * kotlin.math.log10(f.indices.filter { f[it] in 35.0..90.0 }.sumOf { Math.pow(10.0, d[it] / 10) } + 1e-12) else Rta.level(d, f)
            }
            try {
                // 1 routing
                // The first sound after the source change starts muted, and the microphone is not at the driver's head: a warm-up,
                // then left, right, left (the louder of the two left values), and a side is silent only when it is near the
                // quiet level AND far below the other side. (2026-12-06: "only the right side plays" twice, both sides worked.)
                row(0, "Measuring", Mark.WAIT)
                val quiet = Rta.measure(1.0, cal()) { false }?.let { Rta.level(it.second, it.first) } ?: throw IllegalStateException("mic")
                level(1.0)
                val l1 = level(ch = 'L'); val r = level(ch = 'R'); val l = maxOf(l1, level(ch = 'L'))
                fun silent(a: Double, b: Double) = a < quiet + 6 && b - a > 15
                row(0, when { silent(l, r) -> "Only the right side plays"; silent(r, l) -> "Only the left side plays"
                    else -> "Both sides play, %.1f\u00A0dB apart".format(abs(l - r)) }, if (silent(l, r) || silent(r, l)) Mark.CAUTION else Mark.OK)
                // 2 fader. HK amp: only its fade moves sound front/rear (module 7 item 3; 1 = front, 19 = rear); the head-unit
                // fader only turns the fronts down. Other amps: the head-unit fader (cmd 3 [bal, fade], 0 = front).
                row(1, "Measuring", Mark.WAIT)
                if (hkAmp) {
                    if (snap.hkFade >= 1) {
                        syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, Syu.HK_ITEM_FADE, 1); delay(800); val front = level()
                        syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, Syu.HK_ITEM_FADE, 19); delay(800); val rear = level()
                        syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, Syu.HK_ITEM_FADE, snap.hkFade); delay(40)
                        row(1, if (abs(front - rear) < 2) "No change measured between front and rear" else "Fades %.1f\u00A0dB between front and rear".format(abs(front - rear)), if (abs(front - rear) < 2) Mark.CAUTION else Mark.OK)
                    } else row(1, "HK fade not read", Mark.NONE)
                } else {
                    cmd(Syu.CMD_BAL_FADE, 8, 0); delay(400); val front = level()
                    cmd(Syu.CMD_BAL_FADE, 8, 16); delay(400); val rear = level()
                    cmd(Syu.CMD_BAL_FADE, snap.balFade.first, snap.balFade.second)
                    // what was measured, not a cause (COPY-53)
                    row(1, if (abs(front - rear) < 2) "No change measured between front and rear" else "Fades %.1f\u00A0dB between front and rear".format(abs(front - rear)), Mark.OK)
                }
                // 3 head-unit sub output, low band level with the sub output at 10 and at 0
                row(2, "Measuring", Mark.WAIT)
                cmd(Syu.CMD_SUB_ON, 1); cmd(Syu.CMD_SUB_LEVEL, 10); delay(400); val subOn = level(lowOnly = true)
                cmd(Syu.CMD_SUB_LEVEL, 0); delay(400); val subOff = level(lowOnly = true)
                row(2, if (subOn - subOff < 1.5) "No change measured below 90\u00A0Hz" else "Adds %.1f\u00A0dB below 90\u00A0Hz".format(subOn - subOff), Mark.OK)
                // 4 HK amp step: balance 3 steps away from the driver, level change at the driver's head / 3
                if (!usb) row(3, "Needs the USB microphone", Mark.NONE)
                else if (snap.hkBal >= 1 && hkAmp) {
                    row(3, "Measuring", Mark.WAIT)
                    val b0 = level(); syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, Syu.HK_ITEM_BAL, (snap.hkBal + 3).coerceIn(1, 19)); delay(800)
                    val b1 = level(); syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, Syu.HK_ITEM_BAL, snap.hkBal)
                    row(3, "About %.1f\u00A0dB per step".format(abs(b0 - b1) / 3), Mark.OK)
                } else row(3, if (_state.value.amp != "hk") "No HK amp chosen" else "HK balance not read", Mark.NONE)
                // 5 volume chain: the result of the volume check
                val v = _state.value.vcheck
                // the same words as Loudness, Volume chain (J7, COPY-12)
                row(4, volumeChainRow(v), 
                    if (v.done && (v.clipAbove != null && !v.applied || v.rattleHz != null)) Mark.CAUTION else if (v.done) Mark.OK else Mark.NONE)
                // 6 effects on the output mix
                // the effects are off during the check: on for this row only
                cleanOutput(false); applyEffects(); cleanOutput(true)
                row(5, if (_state.value.fx.effectsAvailable == true) "Yes: Android effects reach the output" else "No: Android refused effects on the output", if (_state.value.fx.effectsAvailable == true) Mark.OK else Mark.CAUTION)
                // 7 delay: left clicks and right clicks (a third of a period later) in one recording; left delay 0, then 25 steps
                // (surround on). The left/right order comes from the click spacing, so it does not matter when the recording
                // starts (0.1.2 assumed it started with the clicks: 1.136 and 0.648 ms per step on 2026-12-06). Median of 3.
                row(6, "Measuring", Mark.WAIT)
                cmd(Syu.CMD_SURROUND, 1); cmd(Syu.CMD_DELAY, Syu.CH_FL, 0); cmd(Syu.CMD_DELAY, Syu.CH_RL, 0); delay(400)
                if (!signal.start(-12.0, channel = 'X', clickMs = 250)) throw IllegalStateException("player")
                delay(1200)
                fun median(v: List<Double>) = v.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
                val d0 = median(List(3) { Mic.record(96_000)?.let { leftRightOffsetMs(it, 12_000) } }.filterNotNull())
                cmd(Syu.CMD_DELAY, Syu.CH_FL, 25); cmd(Syu.CMD_DELAY, Syu.CH_RL, 25); delay(600)
                val d1 = median(List(3) { Mic.record(96_000)?.let { leftRightOffsetMs(it, 12_000) } }.filterNotNull())
                signal.stop()
                if (d0 != null && d1 != null) { val perStep = (d1 - d0) / 25
                    row(6, "%.3f\u00A0ms per step".format(perStep), if (abs(perStep - 0.08) < 0.02) Mark.OK else Mark.CAUTION) }
                else row(6, "No clicks detected", Mark.CAUTION)
                // 8 EQ model: flat, then +6 dB at 1 kHz on chip band 8; the change against the service's bell model
                if (!usb) { row(7, "Needs the USB microphone", Mark.NONE); throw Done() }
                row(7, "Measuring", Mark.WAIT)
                override = emptyList(); push(); delay(800)
                if (!signal.start(-12.0)) throw IllegalStateException("player")
                delay(600)
                val m0 = Rta.measure(3.0, cal()) { false } ?: throw IllegalStateException("mic")
                val bell = ChipBell(1000, 18, Eq.qRaw(Eq.serviceQ(1.0, 6)))
                cmd(Syu.CMD_EQ_FREQ, 8, bell.freq); delay(120); cmd(Syu.CMD_EQ_Q, 8, bell.qRaw); delay(120); cmd(Syu.CMD_EQ_GAIN, 8, bell.gainRaw); delay(800)
                val m1 = Rta.measure(3.0, cal()) { false } ?: throw IllegalStateException("mic")
                signal.stop()
                val f = m0.first; val idx = f.indices.filter { f[it] in 700.0..1400.0 }
                val err = idx.maxOf { abs((m1.second[it] - m0.second[it]) - Coeffs.rbj('p', 1000.0, 6.0, bell.stdQ).dbAt(f[it])) }
                row(7, "1 measurement: the model agrees to ±%.1f\u00A0dB".format(err), if (err <= 1.0) Mark.OK else Mark.CAUTION)
                set { it.copy(acousticResult = micNote(usb)) }
            } catch (e: Done) {
                set { it.copy(acousticResult = micNote(usb)) }
            } catch (e: Exception) {
                // the owner's own Stop is not a fault (CALM-03): it says how far the check came
                set { it.copy(acousticResult = when (e.message) { "mic" -> noSignalNext(); "player" -> Msg.SOUND_REFUSED
                    else -> stopReason ?: "Stopped after ${it.acoustic.count { r -> r.mark != Mark.NONE && r.mark != Mark.WAIT }} of 8 checks" }) }
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                withContext(NonCancellable) {
                    signal.stop()
                    // restore everything the check may have changed
                    syu.cmd(Syu.SOUND, Syu.CMD_BAL_FADE, snap.balFade.first, snap.balFade.second); delay(40)
                    snap.subOn?.let { syu.cmd(Syu.SOUND, Syu.CMD_SUB_ON, if (it) 1 else 0); delay(40) }
                    if (snap.subLevel >= 0) { syu.cmd(Syu.SOUND, Syu.CMD_SUB_LEVEL, snap.subLevel); delay(40) }
                    if (snap.hkBal >= 1) { syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, Syu.HK_ITEM_BAL, snap.hkBal); delay(40) }
                    if (snap.hkFade >= 1) { syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, Syu.HK_ITEM_FADE, snap.hkFade); delay(40) }
                    snap.surround?.let { syu.cmd(Syu.SOUND, Syu.CMD_SURROUND, if (it) 1 else 0); delay(40) }
                    for (ch in listOf(Syu.CH_FL, Syu.CH_FR, Syu.CH_RL, Syu.CH_RR)) snap.delays[ch]?.let { syu.cmd(Syu.SOUND, Syu.CMD_DELAY, ch, it); delay(40) }
                    override = null; push()
                    if (snap.vol >= 0) setVolumeConfirmed(snap.vol)
                    set { it.copy(acousticRunning = false, acousticProgress = null) }
                }
            }
        }
    }

    private class Done : Exception()
    private fun micNote(usb: Boolean) = if (usb) "Measured with the USB microphone at the driver’s head." else "Measured with the head-unit microphone."

    // ================= navigation and small things
    /**
     * Changing section stops any test sound or measurement (they belong to their sheet or section) and closes the sheet: the
     * sidebar is the one way to a section (DESIGN.md 10.29.3).
     */
    fun go(s: Screen) = go(s, null)
    /** A row or a button that opens another section ("Open Settings"): Back returns to the section it was in (NAV-29, 10.43). */
    fun goFrom(s: Screen) = go(s, _state.value.screen.takeIf { it != s })
    /** Back with no sheet open: the section the owner came from, else EQ. */
    fun back() { val b = _state.value.backTo; go(b ?: Screen.EQ) }
    private fun go(s: Screen, from: Screen?) {
        sheetFrom = null
        if (s != _state.value.screen && running) stopForLeave()
        settings.screen = s.name
        set { it.copy(screen = s, backTo = from, sheet = if (it.screen != s) null else it.sheet, autoPage = if (it.screen != s) null else it.autoPage, imported = if (it.screen != s) null else it.imported, importError = if (it.screen != s) null else it.importError, exported = if (it.screen != s) null else it.exported) }
        if (s == Screen.SETTINGS) runSystemCheck()
        // read here, not while drawing (P2-7), and off the main thread: the page shows first (PLAT-51)
        if (s == Screen.SOUND) scope.launch(Dispatchers.IO) { val mv = mediaVolume(); set { it.copy(volume = it.volume.copy(media = mv)) }; refreshMics() }
    }
    /** A run that a section change or the sheet's Close stopped says so on return, with the positions kept (J4). */
    private fun stopForLeave() {
        val a = _state.value.auto
        if (a.measuring) set { it.copy(auto = it.auto.copy(stopNote = stopNote(a.positionsDone))) }
        stopRun()
    }
    /**
     * Opens a page sheet (DESIGN.md 10.29.4): Auto-tune reads the microphones first, the volume check the media stream. A
     * sheet belongs to its section: opening one shows that section behind it.
     */
    fun openSheet(sh: Sheet) {
        // from a sheet of another section (System check, "Open volume check"): Close returns to that section (10.43)
        val from = _state.value.takeIf { it.sheet != null }?.screen
        val home = when (sh) { Sheet.AUTO -> Screen.EQ; Sheet.SYSTEM_CHECK -> Screen.SETTINGS; Sheet.VOLUME_CHECK, Sheet.ROAD_NOISE -> Screen.SOUND; Sheet.RATTLE -> Screen.SPEAKERS }
        if (_state.value.screen != home) go(home, null)
        sheetFrom = from?.takeIf { it != home }
        set { it.copy(sheet = sh) }
        when (sh) {
            Sheet.AUTO -> { refreshMics(); set { it.copy(micGranted = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) } }
            Sheet.VOLUME_CHECK -> { set { it.copy(volume = it.volume.copy(media = mediaVolume())) }; refreshMics() }
            Sheet.SYSTEM_CHECK -> Unit
            Sheet.ROAD_NOISE -> refreshMics()
            // the first test volume is the volume now: how loud the owner listens
            Sheet.RATTLE -> { refreshMics(); if (_state.value.rattle.testVol < 0) _state.value.volume.huVol.takeIf { it >= 0 }?.let { setRattleVol(it) } }
        }
    }
    /** Close on a sheet, or Back: a run of the sheet stops, as a section change stops it (J4). */
    fun closeSheet() {
        if (_state.value.sheet == null) return
        if (running || _state.value.auto.measuring) stopForLeave()
        set { it.copy(sheet = null, autoPage = null) }
        sheetFrom?.let { sheetFrom = null; go(it) }
    }
    private var sheetFrom: Screen? = null
    /** Opens or closes the rows of [key] ([Adv]) in place; the state is kept over a restart (DESIGN.md 10.29.4). */
    fun setAdvanced(key: String, open: Boolean) {
        val now = if (open) _state.value.advanced + key else _state.value.advanced - key
        settings.advanced = now; set { it.copy(advanced = now) }
    }
    /** Balance and fade "Reset" (DESIGN.md 10.29.7): both to the centre in one step, with Undo (STATE-07). */
    fun centreBalanceFade() = centreHkItems(listOf(Syu.HK_ITEM_FADE, Syu.HK_ITEM_BAL), "Balance and fade centred")
    /** Tone "Reset": bass, mid and treble to 0 in one step, with Undo (STATE-07). */
    fun resetTone() = centreHkItems(listOf(Syu.HK_ITEM_BASS, Syu.HK_ITEM_MID, Syu.HK_ITEM_TREBLE), "Tone reset")
    private fun centreHkItems(items: List<Int>, text: String) {
        val hk = _state.value.hk
        val old = items.filter { hk.itemKnown(it) && hk.item(it) != 10 }.associateWith { hk.item(it) }
        if (old.isEmpty()) return
        old.keys.forEach { setHk(it, 10) }
        toast(text) { old.forEach { (i, v) -> setHk(i, v) } }
    }
    /**
     * The sound image point on the car drawing (front at the top), dragged to [bal] and [fade] (amp steps 1..19, 10 the
     * centre; fade 1 = front 9): through the same writes as the steppers, only the items that change (NAV-19).
     */
    fun setBalanceFade(bal: Int, fade: Int) {
        val hk = _state.value.hk
        if (hk.itemKnown(Syu.HK_ITEM_BAL) && bal.coerceIn(1, 19) != hk.bal) setHk(Syu.HK_ITEM_BAL, bal)
        if (hk.itemKnown(Syu.HK_ITEM_FADE) && fade.coerceIn(1, 19) != hk.fade) setHk(Syu.HK_ITEM_FADE, fade)
    }
    fun setLights(on: Boolean) = set { it.copy(lightsOn = on) }
    fun setTheme(t: ThemeMode) { settings.theme = t.name.lowercase(); set { it.copy(theme = t) } }
    fun setDriverRight(r: Boolean) { settings.driverRight = r; set { it.copy(driverRight = r) } }
    private var toastJob: Job? = null
    private fun toast(text: String, undo: (() -> Unit)?) {
        toastJob?.cancel()
        // no timer: Undo stays until the next Undo, a preset load, a bank change or Close (A11Y-26, STATE-07)
        set { it.copy(toast = Toast(text, undo?.let { u -> { u(); set { s -> s.copy(toast = null) } } })) }
    }

    companion object {
        /** HK amp tone centre (1–19): the flat setting. */
        const val HK_TONE_FLAT = 10
        /**
         * The part of "<system build> / ms <service version>" that changed, in words (audit N2): "System <old> to <new>" or
         * "Service <old> to <new>"; both when both changed.
         */
        fun firmwareChange(old: String, new: String, oldTime: Long = 0, newTime: Long = 0): Pair<String, String> {
            fun parts(f: String) = f.split(" / ms ").let { (it.getOrNull(0) ?: f).trim() to (it.getOrNull(1) ?: "").trim() }
            // the system software by its build date when both dates are known (second review N2), else by its build id
            val fmt = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH)
            val (os0, ov) = parts(old); val (ns0, nv) = parts(new)
            val sys = os0 != ns0; val svc = ov != nv
            val dated = oldTime > 0 && newTime > 0
            val os = if (dated) "built " + fmt.format(java.util.Date(oldTime)) else os0
            val ns = if (dated) "built " + fmt.format(java.util.Date(newTime)) else ns0
            return when {
                sys && svc -> "system $os, service $ov" to "system $ns, service $nv"
                svc -> "service $ov" to "service $nv"
                else -> "system $os" to "system $ns"
            }
        }
        /** The Loudness tab that Basic hides (Media effects). */
        /** "Connecting" ends after this time with the "not connected" view (J1). */
        const val CONNECT_LIMIT_MS = 10_000L
        /** "Trying again" shows at least this long (J1, STATE-02). */
        const val RETRY_MIN_MS = 600L
        const val AUTO_TRIES = 6
        const val AUTO_RETRY_MS = 10_000L
        /** After ACC on: the service setup takes a few seconds before it answers. */
        const val WAKE_READ_MS = 3_000L
        /** The HK amp wait (J6): "Read again" from 5 s, the end state from 15 s. */
        const val HK_READ_AGAIN_S = 5; const val HK_END_S = 15
        /** "Built 4 Dec 2026" from a build time (J9). */
        fun softwareText(buildTime: Long): String = "Built " + java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH).format(java.util.Date(buildTime))
        /** "13 Dec 2026". */
        /**
         * The "Start after ACC on" row: the app started by itself after its last end, or how it ended ([reason] is an
         * ApplicationExitInfo reason), with the system's own note in quotes.
         */
        fun stopRow(reason: Int?, at: Long, note: String?, autoAt: Long): CheckRow {
            if (autoAt > 0 && autoAt >= at) return CheckRow(ROW_ACC, "Starts by itself; last start ${dayTime(autoAt)}", Mark.OK)
            if (reason == null) return CheckRow(ROW_ACC, "Not known yet. Switch the car off and on", Mark.NONE)
            val what = when (reason) {
                10 -> "Force stop by the head unit"                 // REASON_USER_REQUESTED: a force stop
                2, 12, 13, 14 -> "Ended by the head unit"           // signalled, dependency died, other, freezer
                3 -> "Ended for low memory"
                4, 5, 6 -> "The app stopped with an error"
                1 -> "The app closed itself"
                21 -> "Ended for an app update"
                else -> "Ended (Android reason $reason)"
            }
            val n = note?.trim()?.takeIf { it.isNotEmpty() }?.let { " System note: \u201C$it\u201D." } ?: ""
            return CheckRow(ROW_ACC, "$what at ${dayTime(at)}. The app starts again only when you open it.$n", Mark.CAUTION)
        }
        /** The volume chain row of the system check while the volume check has no result; the row has its button (10.43). */
        const val VOLUME_NOT_RUN = "Volume check not run"
        const val ROW_ACC = "Start after ACC on"
        const val ALIGN_AGAIN_MS = 30_000L
        /** The caution of the calibration maker when the level changed much or the input is the same (10.30.2). */
        /** One step of the chip's channel delay. */
        const val DELAY_STEP_MS = 0.08
        /** A recording is clipped from this peak (dBFS). */
        const val CLIP_AT = -1.0
        /** The check of the result (10.42): solve again above this miss; above the second one the microphone moved (dB, guessed). */
        const val REFINE_DB = 0.7
        const val MISS_MAX_DB = 3.0
        /** The distances (cm, 30 to 300) whose difference is a right side [ms] later: the left one stays when it can. */
        fun distancesFor(left: Int, ms: Double): Pair<Int, Int> { val d = (ms * 34.3).roundToInt().coerceIn(-270, 270)
            val l = left.coerceIn(maxOf(30, 30 - d), minOf(300, 300 - d)); return l to l + d }
        const val SAME_MIC = "Same microphone as the reference?"
        fun dayText(at: Long): String = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH).format(java.util.Date(at))
        /** The notification permission now: "allowed", or "unasked", "refused", "refused2" by the refusals stored (PLAT-26). */
        fun notifState(ctx: Context, refusals: Int): String =
            if (Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) "allowed"
            else when { refusals >= 2 -> "refused2"; refusals == 1 -> "refused"; else -> "unasked" }
        /** The Measure step is open: positions measured already, or the level has been right (J4, NAV-01). */
        fun measureOpen(a: AutoTune) = a.positionsDone > 0 || a.result != null || (a.levelOk && !a.micDead)
        /** "Measurement stopped. Positions 1 to 3 are kept." (J4; "to", not a dash: TELL-47). */
        fun stopNote(done: Int): String = "Measurement stopped. " + when (done) { 0 -> "No position is measured yet."; 1 -> "Position 1 is kept."; else -> "Positions 1 to $done are kept." }
        /**
         * The volume check result in the words of Loudness and of the system check (J7, COPY-12): it names what the check can
         * tell and what it cannot.
         */
        fun volumeChainRow(v: VolumeCheck): String = when {
            v.done && v.clipAbove != null && v.hkApplied && v.sugHk != null -> "No clipping up to volume 36 (measured)."
            v.done && v.clipAbove != null && v.applied && v.sugOffset != null -> "No clipping up to volume 36 (calculated)."
            v.done && v.clipAbove != null && v.stage == ClipStage.AMP -> "The amp or the speakers distort above volume ${v.clipAbove}."
            v.done && v.clipAbove != null && v.stage == ClipStage.HU -> "The head unit clips above volume ${v.clipAbove}."
            v.done && v.clipAbove != null && v.slow -> "Distortion passes 3% above volume ${v.clipAbove}."
            v.done && v.clipAbove != null -> "The whole chain clips above volume ${v.clipAbove}."
            v.done && v.rattleHz != null -> "Something rattles above volume ${v.measuredTo ?: 0}, so clipping cannot be seen."
            v.done && v.micOverAt != null -> "Measured up to volume ${v.measuredTo ?: 0}: the microphone overloads above."
            v.done && v.measuredTo == null && v.noisy.isNotEmpty() -> "Too noisy to measure"
            v.done -> "No clipping up to volume ${v.measuredTo ?: 36}."
            else -> VOLUME_NOT_RUN
        }
        /** A level check is silent when the samples are digital silence or below about −90 dBFS RMS (rms 0 on 2026-12-12). */
        fun micSilent(x: FloatArray): Boolean { if (x.isEmpty()) return true; var e = 0.0; for (v in x) e += v * v; return Math.sqrt(e / x.size) < 3e-5 }
        /** Music level of a frame, 0..1: the power mean of the columns, −60 dB → 0, −10 dB → 1. */
        fun frameLevel(db: FloatArray): Float {
            if (db.isEmpty()) return 0f
            var sum = 0.0; for (v in db) sum += Math.pow(10.0, v / 10.0)
            return ((10 * kotlin.math.log10(sum / db.size + 1e-12) + 60) / 50).toFloat().coerceIn(0f, 1f)
        }
        /** One step of the cabin light: slow attack 0.08, slower release 0.02 (DESIGN.md, depth). */
        /**
         * The end of the system check in one line and one next step (STATE-20): "6 of 8 pass, 2 need attention", and what to
         * do about the first row that needs it.
         */
        fun checkSummary(rows: List<CheckRow>): Pair<String, String?> {
            val pass = rows.count { it.mark == Mark.OK }; val att = rows.count { it.mark == Mark.CAUTION || it.mark == Mark.DANGER }
            val skipped = rows.count { it.mark == Mark.NONE }
            val head = "$pass of ${rows.size} pass" + (if (att > 0) ", $att ${if (att == 1) "needs" else "need"} attention" else "") + if (skipped > 0) ", $skipped not checked" else ""
            val first = rows.indexOfFirst { it.mark == Mark.CAUTION || it.mark == Mark.DANGER }
            val next = when {
                first >= 0 -> "Next: look at check ${first + 1}, ${rows[first].label.replaceFirstChar { it.lowercase() }}."
                rows.any { it.value == "Needs the USB microphone" } -> "Next: connect the USB microphone, then check again."
                else -> null
            }
            return head to next
        }
        fun nextAmbient(cur: Float, target: Float) = cur + (target - cur) * (if (target > cur) 0.08f else 0.02f)
        val DEFAULT_FC = intArrayOf(30, 50, 80, 125, 200, 320, 500, 800, 1000, 1250, 2000, 3000, 5000, 8000, 12000, 16000)
        /** 8 volumes, closer near the top where clipping starts (DESIGN.md 10.34). */
        val VOLS = listOf(12, 20, 24, 28, 30, 32, 34, 36)
        /** Band edits kept for Undo in a session (STATE-07: at least 20). */
        const val UNDO_STEPS = 50
        /** Expected seconds of the 8 system checks, for "About N minutes left" (STATE-05). */
        val ACOUSTIC_SECONDS = listOf(16, 10, 10, 10, 1, 1, 16, 12)
        /** What a volume step shows: its measured distortion ("0.8%"; the section header names it, 10.43); above 3% it clips and has the caution (DATA-13). */
        fun volumeStep(thd: Double, toneHz: Double? = null, slow: Boolean = false): Pair<String, Mark> =
            if (thd > 3) "${if (slow) "Distorts" else "Clips"}${toneHz?.let { " at " + hz(it) } ?: ""}: ${pct(thd, 0)}" to Mark.CAUTION
            else pct(thd, 1) to Mark.OK
        /** Volume register per head-unit step (C32107_DSP §2.1); lower = louder. */
        /** The test volumes of the rattle check, and how long a tone holds (DESIGN.md 10.45). */
        val RATTLE_VOL = 10..36
        const val RATTLE_TONE_MS = 60_000L
        /** The default volume of the HK amp, 0 to 63 (owner 2026-12-22, DESIGN.md 10.44). */
        const val HK_VOL_DEFAULT = 50
        /** The writes of the amp volume after a start (DESIGN.md 10.49): the gaps before them, × 3 s: at 0, 3, 9, 21, 45 and 81 s. */
        val HK_WRITES = intArrayOf(0, 1, 2, 4, 8, 12)
        const val HK_FIX_TRIES = 8
        /** The service sends its present values within this time after a new link; a "wake" in it is not a start of the car. */
        const val LINK_PUSH_MS = 5000L
        /** The stage test (DESIGN.md 10.37): the amp volume goes this many steps lower; then at most this many tries, 2 steps apart. */
        const val HK_TEST_DROP = 6
        const val HK_SEARCH_TRIES = 8
        val MAIN_VOL_TOB = intArrayOf(0, 180, 168, 158, 150, 143, 137, 131, 126, 122, 118, 114, 112, 110, 108, 106, 104, 102, 100, 98, 96, 94, 92, 90, 88, 86, 84, 82, 80, 78, 76, 74, 72, 70, 68, 66, 64)
    }
}

/**
 * Messages that screens compare or show (COPY-07: each gives the next step; COPY-01: one instruction per sentence).
 * A screen may test a result line against these, never against a copy of the text.
 */
object Msg {
    const val BUSY = "Another measurement is running. Stop it first."
    const val CALL = "Not during a call. Run the check after the call."
    /** The result line of a volume check or system check that a call stopped (section 0 of the HB17 fix spec). */
    const val CALL_STOPPED = "Stopped: a call started. Run the check again after the call."
    const val CALL_PAUSED = "Paused during the call"
    const val CALL_SOUND_STOPPED = "Test sound stopped: a call started. Play it again after the call."
    const val VOLUME_UNKNOWN = "The head-unit volume is not known yet. Change the volume once, then run the check."
    const val FILE_REFUSED = "The file cannot be read or is larger than 1\u00A0MB. Choose a smaller text file."
    const val CHIP_NO_DATA = "The sound chip sends no data. Choose Media or Microphone."
    const val NO_SWEEP = "The microphone does not hear the test sound clearly. Turn the volume up. Then try again."
    const val NO_RANGE = "The microphone cannot be trusted at any frequency. Check the microphone. Then measure again."
    const val CHECK_UNSTEADY = "Not measured with the EQ on: a noise or a movement disturbed the check."
    const val OTHER_MIC = "Another microphone: measuring from position 1"
    const val CHECK_MOVED = "Not measured with the EQ on: the microphone moved."
    const val RECORDING_UNREAD = "Android cannot read the recording. Use an M4A or WAV file of at least 20\u00A0seconds."
    const val RECORDING_NO_SWEEP = "The test sound is not in the recording. Record again, nearer to the speakers."
    const val RECORDING_GAIN = "The phone changes the level, so its recording is no reference. Use another recording app."
    const val SOUND_REFUSED = "Android refused the test sound. Close other audio apps. Then try again."
    /** The Mic spectrum gets only digital silence for 1 s (Android silences the microphone during a call). */
    const val MIC_SILENT = "No sound from the microphone"
    /** No USB microphone for the Mic spectrum: the head-unit microphone gives silence to apps (test 2026-12-12). */
    const val MIC_NO_USB = "No sound from the microphone. Connect a USB microphone."
    const val MIC_INT_DEAD = "No sound from the head-unit microphone. Connect a USB microphone."
    const val MIC_USB_MISSING = "Connect a USB microphone."
    const val RATTLE_OVERLOAD = "The microphone overloads. Lower the test volume, then check again."
    const val RATTLE_NOT_HEARD = "The microphone did not hear the sweep. Raise the test volume, then check again."
    const val TOO_NOISY = "Too noisy to measure. Stop the engine and close the doors, then check again."
    const val VOLUME_NO_MIC = "Needs the USB microphone. Connect one, then run the check again."
}
