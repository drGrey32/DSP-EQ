package com.soundstage.dsp.state

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.DynamicsProcessing
import android.media.projection.MediaProjection
import android.os.Build
import android.util.Log
import com.soundstage.dsp.audio.AutoEq
import com.soundstage.dsp.audio.Calibration
import com.soundstage.dsp.audio.ChipSpectrumSource
import com.soundstage.dsp.audio.Fft
import com.soundstage.dsp.audio.MediaCaptureSource
import com.soundstage.dsp.audio.MicSource
import com.soundstage.dsp.audio.Rta
import com.soundstage.dsp.audio.SpectrumFrame
import com.soundstage.dsp.audio.SpectrumKind
import com.soundstage.dsp.audio.SpectrumSource
import com.soundstage.dsp.audio.TestSignal
import com.soundstage.dsp.audio.VisualizerSource
import com.soundstage.dsp.audio.thdPercent
import com.soundstage.dsp.audio.recordPcm
import com.soundstage.dsp.audio.clickPhase
import com.soundstage.dsp.chip.ChipAccess
import com.soundstage.dsp.data.ImportResult
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetJson
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.data.Settings
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.ChipBell
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.ipc.LinkState
import com.soundstage.dsp.ipc.Syu
import com.soundstage.dsp.ipc.SyuClient
import com.soundstage.dsp.ipc.SyuUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The app's logic. Screens read [state] and call the functions below; nothing in the UI talks to the head unit.
 * Rules from docs/APP_INTEGRATION.md: read every value through register(…, 1) echoes, keep commands in order and paced,
 * confirm each EQ write by its echo, re-apply direct chip writes after head-unit events, release the app mute on exit.
 */
class Controller(private val ctx: Context) {
    private val tag = "Controller"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val syu = SyuClient(ctx)
    val chip = ChipAccess()
    private val store = PresetStore(ctx)
    private val settings = Settings(ctx)

    private val _state = MutableStateFlow(UiState(
        presets = store.load(), activeId = settings.activeId ?: "rec", theme = ThemeMode.valueOf(settings.theme.uppercase()),
        driverRight = settings.driverRight, exact = settings.exact,
        spectrum = runCatching { SpectrumKind.valueOf(settings.spectrum.uppercase()) }.getOrDefault(SpectrumKind.MEDIA),
        speakers = SpeakerState(seatDriver = settings.seatDriver, distL = settings.distL, distR = settings.distR),
        fx = FxState(loudMode = settings.loudMode, loudAmt = settings.loudAmt, refVol = settings.refVol,
            limiter = settings.limiter, compressor = settings.compressor, exactMedia = settings.exactMedia,
            roadOn = settings.roadOn, roadAmt = settings.roadAmt, roadMax = settings.roadMax),
        amp = settings.amp))
    val state: StateFlow<UiState> = _state
    private val _frame = MutableStateFlow<SpectrumFrame?>(null)
    val frame: StateFlow<SpectrumFrame?> = _frame

    // ---------- chip mirror: what the service reports for each of 32 chip bands (freq, gain raw, Q raw)
    private val chipFreq = IntArray(32) { -1 }
    private val chipGain = IntArray(32) { -1 }
    private val chipQ = IntArray(32) { -1 }
    private var chipMode = -1                          // 0 linked, 1 front/rear, as the service reports it
    private val owner = IntArray(32) { -1 }            // chip band → user band index (−1: none)
    private val pending = HashMap<Int, Long>()        // chip band → time of the last write waiting for its echo
    private var pushJob: Job? = null
    private var startJob: Job? = null
    private var reapplyJob: Job? = null
    private var setupUntil = 0L                         // no direct chip writes before this time (service setup)
    private var spectrumSource: SpectrumSource? = null
    private var projection: MediaProjection? = null
    private var dynamics: DynamicsProcessing? = null
    private val signal = TestSignal()
    private var calibration: Calibration? = settings.calibration?.let { Calibration.parse(it) }

    fun start() {
        scope.launch { syu.state.collect(::onLink) }
        scope.launch { syu.updates.collect(::onUpdate) }
        scope.launch(Dispatchers.IO) { val ok = chip.probe(); _state.update { it.copy(chipWritable = ok, exact = it.exact && ok) } }
        syu.connect()
        applyEffects()
        if (settings.roadOn) startSpeed()
    }

    fun stop() {
        signal.stop(); stopSpectrum(); syu.releaseMute(); syu.disconnect(); chip.close()
        dynamics?.release(); dynamics = null
    }

    private fun set(block: (UiState) -> UiState) = _state.update(block)

    /** Tests only: puts the controller in a known state without a head unit. */
    @androidx.annotation.VisibleForTesting internal fun setStateForTest(s: UiState) { _state.value = s }

    // ================= start states (J1, J9)
    private fun onLink(s: LinkState) {
        when (s) {
            LinkState.MISSING -> set { it.copy(start = Start.NoService) }
            LinkState.CONNECTED -> {
                set { it.copy(linkLost = false) }
                if (_state.value.start !is Start.Ready) beginReading()
                else { setupUntil = System.currentTimeMillis() + 1500; schedulePush(); scheduleReapply() }
            }
            LinkState.DISCONNECTED -> set { if (it.start is Start.Ready) it.copy(linkLost = true) else it }
            LinkState.CONNECTING -> Unit
        }
    }

    /** "Try again" on a start view. */
    fun retry() { set { it.copy(start = Start.Reading(0)) }; syu.connect(); if (syu.state.value == LinkState.CONNECTED) beginReading() }

    private var chipId = -1
    private fun beginReading() {
        startJob?.cancel()
        set { it.copy(start = Start.Reading(0)) }
        startJob = scope.launch {
            val t0 = System.currentTimeMillis()
            while (isActive && chipId < 0 && System.currentTimeMillis() - t0 < 5000) delay(100)
            when {
                chipId < 0 -> { set { it.copy(start = Start.NoReply) }; return@launch }
                chipId != Syu.CHIP_C32107 -> { set { it.copy(start = Start.OtherChip(chipId)) }; return@launch }
            }
            val t1 = System.currentTimeMillis()
            while (isActive && readCount() < 16 && System.currentTimeMillis() - t1 < 3000) { set { it.copy(start = Start.Reading(readCount())) }; delay(100) }
            if (readCount() < 16) { set { it.copy(start = Start.NoReply) }; return@launch }
            onSettingsRead()
        }
    }

    private fun readCount() = (0 until 16).count { chipFreq[it] > 0 && chipGain[it] >= 0 && chipQ[it] > 0 }

    private fun stockBands() = (0 until 16).map { Band(BandType.BELL, chipFreq[it].toDouble(), (chipGain[it] - 12).toDouble(), (chipQ[it] + 6) / 10.0) }

    private fun onSettingsRead() {
        val stock = Preset("stock", "Current head-unit EQ", PresetKind.STOCK, stockBands())
        val fp = firmware()
        val old = settings.firmware
        set { s -> s.copy(presets = listOf(stock) + s.presets.filter { it.kind == PresetKind.USER }) }
        when {
            !settings.firstRunDone -> set { it.copy(start = Start.Read, activeId = "stock", bands = stock.bands, savedBands = stock.bands) }
            old != null && old != fp -> {
                val tune = _state.value.presets.firstOrNull { it.id == settings.activeId && it.kind == PresetKind.USER }
                if (tune != null) set { it.copy(start = Start.Updated(old.substringAfterLast('/'), fp.substringAfterLast('/'), tune.name, _state.value.chipWritable)) }
                else enterReady("stock")
            }
            else -> enterReady(settings.activeId ?: "stock")
        }
        settings.firmware = fp
    }

    private fun firmware(): String {
        val ms = runCatching { ctx.packageManager.getPackageInfo(Syu.PKG, 0).versionName }.getOrDefault("?")
        return "${Build.DISPLAY} / ms $ms"
    }

    /** Leaves the start view with a preset in use. */
    private fun enterReady(presetId: String) {
        settings.firstRunDone = true
        val p = _state.value.presets.firstOrNull { it.id == presetId } ?: _state.value.presets.first()
        settings.activeId = p.id
        set { it.copy(start = Start.Ready, activeId = p.id, bands = p.bands, bandsRear = p.rear ?: p.bands, savedBands = p.bands, sel = 0) }
        schedulePush()
        runSystemCheck()
    }

    fun showCurrentEq() = enterReady("stock")
    fun keepHeadUnitSettings() = enterReady("stock")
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
            Syu.UP_CHIP_ID -> chipId = u.int(0)
            Syu.UP_EQ_GAIN -> echo(u.int(0), chipGain, u.int(1))
            Syu.UP_EQ_FREQ -> echo(u.int(0), chipFreq, u.int(1))
            Syu.UP_EQ_Q -> echo(u.int(0), chipQ, u.int(1))
            Syu.UP_EQ_MODE -> { chipMode = u.int(0); set { it.copy(linked = u.int(0) != 1) } }
            Syu.UP_VOLUME -> { set { it.copy(volume = it.volume.copy(huVol = u.int(0))) }; scheduleReapply() }
            Syu.UP_MUTE -> scheduleReapply()
            Syu.UP_VOL_OFFSET -> if (u.ints.isNotEmpty()) set { it.copy(volume = it.volume.copy(offsetUi = u.ints.last())) }
            Syu.UP_LOUDNESS -> set { it.copy(fx = it.fx.copy(chipLoudness = u.int(0) == 1)) }
            Syu.UP_SURROUND -> set { it.copy(speakers = it.speakers.copy(surround = u.int(0) == 1)) }
            Syu.UP_HPF -> {
                val ch = u.int(0); val hz = u.int(1)
                if (ch == Syu.FACE_FRONT || ch == 65552) set { it.copy(speakers = it.speakers.copy(hpfFront = hz)) }
                if (ch == Syu.FACE_REAR || ch == 131088) set { it.copy(speakers = it.speakers.copy(hpfRear = hz)) }
            }
            Syu.UP_SUB_ON -> set { it.copy(speakers = it.speakers.copy(subOn = u.int(0) == 1)) }
            Syu.UP_SUB_LEVEL -> set { it.copy(speakers = it.speakers.copy(subLevel = u.int(0))) }
            Syu.UP_SUB_FILTER -> set { it.copy(speakers = if (u.int(0) == 256) it.speakers.copy(subHpf = u.int(1)) else if (u.int(0) == 0) it.speakers.copy(subLpf = u.int(1)) else it.speakers) }
            Syu.UP_P2B_ON -> set { it.copy(fx = it.fx.copy(p2bOn = u.int(0) == 1)) }
            Syu.UP_P2B_GAIN -> set { it.copy(fx = if (u.int(0) == Syu.FACE_REAR) it.fx.copy(p2bGainR = u.int(1)) else it.fx.copy(p2bGainF = u.int(1))) }
            Syu.UP_P2B_FREQ -> if (u.int(0) != Syu.FACE_REAR) set { it.copy(fx = it.fx.copy(p2bFreq = u.int(1))) }
            Syu.UP_SPEED_VOL -> set { it.copy(fx = it.fx.copy(speedVol = u.int(0))) }
            Syu.UP_BAL_FADE -> if (u.ints.size >= 2) set { it.copy(balFade = u.int(0) to u.int(1)) }
        }
    }

    private fun echo(band: Int, arr: IntArray, v: Int) {
        if (band !in 0 until 32) return
        arr[band] = v
        synchronized(pending) { pending.remove(band) }
        val user = owner[band]
        set { s -> if (user in s.unconfirmed) s.copy(unconfirmed = s.unconfirmed - user) else s }
        scheduleReapply()
    }

    private fun onMain(u: SyuUpdate) {
        when (u.code) {
            Syu.UP_SOURCE -> { set { it.copy(source = u.int(0)) }; if (u.int(0) == 2) pauseMeasure("Paused during the call"); scheduleReapply() }
            Syu.UP_WAKE, Syu.UP_ACC -> if (u.int(0) == 1) {
                setupUntil = System.currentTimeMillis() + 4000          // the service runs its setup now
                syu.cmd(Syu.CANBUS, Syu.CMD_CAN_REFRESH, 49, 0)
                scheduleReapply(4500)
            }
            Syu.UP_REVERSE -> scheduleReapply()
        }
    }

    private fun onCan(u: SyuUpdate) {
        val v = u.int(0)
        set { s ->
            when (u.code) {
                Syu.UP_CAR_ID -> s.copy(carProtocol = v and 0xFFFF)
                Syu.UP_HK_PRESENT -> s.copy(hk = s.hk.copy(present = v == 1))
                Syu.UP_HK_VOL -> s.copy(hk = s.hk.copy(vol = v))
                Syu.UP_HK_FADE -> s.copy(hk = s.hk.copy(fade = v))
                Syu.UP_HK_BAL -> s.copy(hk = s.hk.copy(bal = v))
                Syu.UP_HK_BASS -> s.copy(hk = s.hk.copy(bass = v))
                Syu.UP_HK_MID -> s.copy(hk = s.hk.copy(mid = v))
                Syu.UP_HK_TREBLE -> s.copy(hk = s.hk.copy(treble = v))
                else -> s
            }
        }
    }

    // ================= EQ: service (layer A) and exact slots (layer C)
    /** Debounced: sends the shown curve to the chip after 120 ms without edits. */
    private fun schedulePush() {
        pushJob?.cancel()
        pushJob = scope.launch { delay(120); push() }
    }

    private suspend fun push() {
        val s = _state.value
        if (s.start !is Start.Ready) return
        val exact = s.exact && s.chipWritable
        val banks = if (s.linked || s.ab != Ab.A) listOf(0 to s.shownBands) else listOf(0 to s.bands, 16 to s.bandsRear)
        // EQ mode first, so the band numbers mean the right bank
        val mode = if (s.linked || s.ab != Ab.A) 0 else 1
        if (mode != chipMode) { syu.cmd(Syu.SOUND, Syu.CMD_EQ_MODE, mode); chipMode = mode; delay(300) }   // a mode change rewrites every band
        for ((base, bands) in banks) {
            val bells = serviceBells(bands + dynamicBands(s), exact)
            // which user band each chip band carries (a shelf needs two chip bands without exact filters)
            var k = base
            bands.forEachIndexed { j, b -> if (b.on && b.type != BandType.LOW_CUT) repeat(if (!exact && (b.type == BandType.LOW_SHELF || b.type == BandType.HIGH_SHELF)) 2 else 1) { if (k < base + 16) owner[k++] = j } }
            while (k < base + 16) owner[k++] = -1
            for (i in 0 until 16) {
                val b = bells.getOrNull(i) ?: ChipBell(DEFAULT_FC[i], 12, 14)
                val ch = base + i
                if (chipFreq[ch] != b.freq) { send(ch, Syu.CMD_EQ_FREQ, b.freq) }
                if (chipQ[ch] != b.qRaw) { send(ch, Syu.CMD_EQ_Q, b.qRaw) }
                if (chipGain[ch] != b.gainRaw) { send(ch, Syu.CMD_EQ_GAIN, b.gainRaw) }
            }
            Eq.lowCut(bands)?.let { syu.cmd(Syu.SOUND, Syu.CMD_HPF, if (base == 0) Syu.FACE_FRONT else Syu.FACE_REAR, it.roundToInt()) }
        }
        set { it.copy(chipError = if (exact) 0.0 else Eq.chipError(s.shownBands)) }
        applyEffects()
        watchEchoes()
        scheduleReapply(400)
    }

    /** With exact filters each user band gets its own chip band (the slot is then overwritten); otherwise shelves use two. */
    private fun serviceBells(bands: List<Band>, exact: Boolean): List<ChipBell> =
        if (!exact) Eq.toChipBells(bands)
        else bands.filter { it.on && it.type != BandType.LOW_CUT }.map { ChipBell(it.freq.roundToInt(), Eq.gainRaw(if (it.type == BandType.NOTCH) -12.0 else it.gain), Eq.qRaw(it.q)) }

    private suspend fun send(ch: Int, cmd: Int, v: Int) {
        synchronized(pending) { pending[ch] = System.currentTimeMillis() }
        syu.cmd(Syu.SOUND, cmd, ch, v)
        delay(20)                                    // APP_INTEGRATION §1 rule 5
    }

    /** A band whose echo has not come back in 1.5 s is shown as not confirmed (finding A8). */
    private fun watchEchoes() = scope.launch {
        delay(1500)
        val late = synchronized(pending) { pending.filterValues { System.currentTimeMillis() - it >= 1400 }.keys.toSet() }
        val users = late.map { owner[it] }.filter { it >= 0 }.toSet()
        if (users.isNotEmpty()) set { it.copy(unconfirmed = it.unconfirmed + users) }
    }

    /**
     * Bands the app adds on top of the tune: loudness that follows the head-unit volume (ISO 226 trend, scaled by the
     * amount) and the road-noise bass boost that follows the GPS speed.
     */
    private fun dynamicBands(s: UiState): List<Band> {
        val out = ArrayList<Band>()
        if (s.fx.loudMode == "app" && s.volume.huVol >= 0) {
            val k = ((s.fx.refVol - s.volume.huVol).coerceAtLeast(0) / 10.0) * (s.fx.loudAmt / 100.0)
            if (k > 0) { out += Band(BandType.LOW_SHELF, 100.0, (9.4 * k).coerceAtMost(12.0), 0.7); out += Band(BandType.HIGH_SHELF, 10_000.0, (3.2 * k).coerceAtMost(6.0), 0.7) }
        }
        val road = s.fx.roadBoost()
        if (road >= 0.5) out += Band(BandType.LOW_SHELF, 120.0, Math.round(road * 2) / 2.0, 0.7)
        return out
    }

    // ---------- road noise: the speed comes from the head unit's GPS (no speed signal from the car is known)
    private var lastRoad = 0.0
    private val speedListener = android.location.LocationListener { loc ->
        val kmh = if (loc.hasSpeed()) loc.speed * 3.6 else null
        set { it.copy(fx = it.fx.copy(speedKmh = kmh, speedNote = null)) }
        val b = _state.value.fx.roadBoost()
        if (kotlin.math.abs(b - lastRoad) >= 0.5) { lastRoad = b; schedulePush() }
    }
    @android.annotation.SuppressLint("MissingPermission")
    fun startSpeed() {
        val lm = ctx.getSystemService(android.location.LocationManager::class.java)
        try {
            lm.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER, 1000L, 0f, speedListener, android.os.Looper.getMainLooper())
        } catch (e: Exception) {
            set { it.copy(fx = it.fx.copy(speedNote = "No GPS speed: allow location for the app")) }
        }
    }
    private fun stopSpeed() = runCatching { ctx.getSystemService(android.location.LocationManager::class.java).removeUpdates(speedListener) }
    fun setRoad(on: Boolean? = null, amount: Int? = null, max: Int? = null) {
        on?.let { settings.roadOn = it; if (it) startSpeed() else { stopSpeed(); set { s -> s.copy(fx = s.fx.copy(speedKmh = null)) } } }
        amount?.let { settings.roadAmt = it.coerceIn(0, 100) }; max?.let { settings.roadMax = it.coerceIn(0, 10) }
        set { it.copy(fx = it.fx.copy(roadOn = settings.roadOn, roadAmt = settings.roadAmt, roadMax = settings.roadMax)) }
        schedulePush()
    }

    /** Re-writes the exact biquads after the service has rewritten the chip (events in C32107_DSP §4). */
    private fun scheduleReapply(afterMs: Long = 250) {
        val s = _state.value
        if (!(s.exact && s.chipWritable) || s.start !is Start.Ready) return
        reapplyJob?.cancel()
        reapplyJob = scope.launch(Dispatchers.IO) {
            delay(afterMs)
            val wait = setupUntil - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            val st = _state.value
            val banks = if (st.linked || st.ab != Ab.A) listOf(false to st.shownBands) else listOf(false to st.bands, true to st.bandsRear)
            var ok = true
            for ((rear, bands) in banks) {
                bands.filter { it.on && it.type != BandType.LOW_CUT }.forEachIndexed { i, b ->
                    Eq.exactCoeffs(b)?.let { c -> ok = chip.writeEqSlot(ChipAccess.slot(i, st.linked || st.ab != Ab.A, rear), c) && ok }
                }
            }
            if (!ok) set { it.copy(chipWritable = false, exact = false) }
        }
    }

    // ================= Tune actions
    private fun editBands(f: (List<Band>) -> List<Band>) {
        set { s -> val nb = f(s.editBands).map { it.clamped() }.sortedBy { it.freq }
            if (!s.linked && s.rear) s.copy(bandsRear = nb) else s.copy(bands = nb) }
        schedulePush()
    }

    fun select(i: Int) = set { it.copy(sel = i) }
    fun updateBand(i: Int, b: Band) {
        val target = b.clamped()
        editBands { l -> l.mapIndexed { j, x -> if (j == i) target else x } }
        set { s -> s.copy(sel = s.editBands.indexOf(target).coerceAtLeast(0)) }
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
    fun setType(i: Int, t: BandType) { val b = _state.value.editBands.getOrNull(i) ?: return
        updateBand(i, b.copy(type = t, q = when (t) { BandType.BELL -> 1.4; BandType.NOTCH -> 4.0; else -> 0.7 })) }
    fun toggleBand(i: Int) { val b = _state.value.editBands.getOrNull(i) ?: return; updateBand(i, b.copy(on = !b.on)) }
    fun addBand() { val s = _state.value; if (Eq.chipCount(s.editBands, s.exact && s.chipWritable) >= 16) return
        val nb = Band(); editBands { it + nb }; set { st -> st.copy(sel = st.editBands.indexOf(nb)) } }
    fun deleteBand(i: Int) {
        val before = _state.value.editBands; if (i !in before.indices) return
        editBands { l -> l.filterIndexed { j, _ -> j != i } }
        set { it.copy(sel = (i - 1).coerceAtLeast(0)) }
        toast("Deleted band ${i + 1}") { editBands { before } }
    }
    fun setFine(on: Boolean) = set { it.copy(fine = on) }
    fun setEqBank(linked: Boolean, rear: Boolean) {
        set { s -> s.copy(linked = linked, rear = rear && !linked, sel = 0, bandsRear = if (!linked && s.linked) s.bands else s.bandsRear) }
        schedulePush()
    }
    /** B with nothing on it opens Presets and says what to do. */
    fun setAb(ab: Ab) {
        if (ab == Ab.B && _state.value.presetB == null) { set { it.copy(screen = Screen.PRESETS, bHint = true) }; return }
        set { it.copy(ab = ab) }; schedulePush()
    }

    /**
     * The head unit keeps the last EQ it receives. When the app leaves the screen with B or Bypass on, put the tune (A)
     * back on the chip, so the car never stays flat or on B after the app closes.
     */
    fun returnToA() { if (_state.value.ab != Ab.A) { set { it.copy(ab = Ab.A) }; schedulePush() } }
    fun setSpectrum(k: SpectrumKind) { settings.spectrum = k.name.lowercase(); set { it.copy(spectrum = k, spectrumNote = null) }; restartSpectrum() }
    fun setExact(on: Boolean) { if (!_state.value.chipWritable) return; settings.exact = on; set { it.copy(exact = on) }; schedulePush() }

    // ================= presets
    private fun persist() = scope.launch(Dispatchers.IO) { runCatching { store.save(_state.value.presets) }.onFailure { Log.e(tag, "save presets", it) } }

    fun save() {
        val s = _state.value; val a = s.active ?: return
        if (a.readOnly) { set { it.copy(dialog = Dialog.SaveAs("My tune")) }; return }
        set { st -> st.copy(presets = st.presets.map { if (it.id == a.id) it.copy(bands = st.bands, rear = if (st.linked) null else st.bandsRear) else it }, savedBands = st.bands) }
        persist()
    }

    fun requestLoad(id: String) {
        val s = _state.value
        if (id == s.activeId && !s.dirty) return
        if (s.dirty) set { it.copy(dialog = Dialog.Unsaved(id)) } else load(id)
    }

    fun load(id: String) {
        val p = _state.value.presets.firstOrNull { it.id == id } ?: return
        settings.activeId = id
        set { it.copy(activeId = id, bands = p.bands, bandsRear = p.rear ?: p.bands, savedBands = p.bands, sel = 0, dialog = null, ab = Ab.A) }
        schedulePush()
    }

    fun saveThenLoad(id: String) { save(); load(id) }
    fun loadToB(id: String) = set { it.copy(bId = id, bHint = false) }

    fun saveAs(name: String, bands: List<Band>? = null, toB: Boolean = false): Boolean {
        val n = name.trim(); if (n.isEmpty()) return false
        val id = "p" + System.currentTimeMillis()
        val s = _state.value
        val p = Preset(id, n, PresetKind.USER, bands ?: s.bands, if (s.linked || bands != null) null else s.bandsRear)
        set { it.copy(presets = it.presets + p, dialog = null) }
        persist()
        if (toB) loadToB(id) else load(id)
        return true
    }

    fun rename(id: String, name: String): Boolean {
        val n = name.trim(); if (n.isEmpty()) return false
        set { s -> s.copy(presets = s.presets.map { if (it.id == id && !it.readOnly) it.copy(name = n) else it }, dialog = null) }
        persist(); return true
    }

    fun delete(id: String) {
        val s = _state.value; val idx = s.presets.indexOfFirst { it.id == id }; val p = s.presets.getOrNull(idx) ?: return
        if (p.readOnly || id == s.activeId) return
        set { it.copy(presets = it.presets.filter { x -> x.id != id }, bId = if (it.bId == id) null else it.bId) }
        persist()
        toast("Deleted \"${p.name}\"") { set { st -> st.copy(presets = st.presets.toMutableList().apply { add(idx.coerceAtMost(size), p) }) }; persist() }
    }

    fun exportJson(id: String, compact: Boolean = false): String? = _state.value.presets.firstOrNull { it.id == id }?.let { PresetJson.toJson(it).let { j -> if (compact) j.toString() else j.toString(2) } }

    fun importJson(text: String) {
        when (val r = PresetJson.import(text, "p" + System.currentTimeMillis())) {
            is ImportResult.Ok -> { set { it.copy(presets = it.presets + r.preset, importError = null) }; persist() }
            is ImportResult.Refused -> set { it.copy(importError = r.reason) }
        }
    }

    fun dialog(d: Dialog?) = set { it.copy(dialog = d) }

    // ================= speakers and HK amp
    fun setSurround(on: Boolean) { syu.cmd(Syu.SOUND, Syu.CMD_SURROUND, if (on) 1 else 0); set { it.copy(speakers = it.speakers.copy(surround = on)) }; sendDelays() }
    fun setSeat(driver: Boolean) { settings.seatDriver = driver; set { it.copy(speakers = it.speakers.copy(seatDriver = driver)) }; sendDelays() }
    fun setDistance(left: Boolean, cm: Int) {
        val v = cm.coerceIn(30, 300)
        if (left) settings.distL = v else settings.distR = v
        set { it.copy(speakers = if (left) it.speakers.copy(distL = v) else it.speakers.copy(distR = v)) }
        sendDelays()
    }
    private fun sendDelays() = scope.launch {
        val (l, r) = _state.value.speakers.delaySteps()
        for ((ch, v) in listOf(Syu.CH_FL to l, Syu.CH_RL to l, Syu.CH_FR to r, Syu.CH_RR to r)) { syu.cmd(Syu.SOUND, Syu.CMD_DELAY, ch, v); delay(20) }
    }
    fun setHpf(front: Boolean, hz: Int) {
        val v = hz.coerceIn(20, 500)
        syu.cmd(Syu.SOUND, Syu.CMD_HPF, if (front) Syu.FACE_FRONT else Syu.FACE_REAR, v)
        set { it.copy(speakers = if (front) it.speakers.copy(hpfFront = v) else it.speakers.copy(hpfRear = v)) }
    }
    fun setSub(on: Boolean? = null, level: Int? = null, lpf: Int? = null, hpf: Int? = null) {
        on?.let { syu.cmd(Syu.SOUND, Syu.CMD_SUB_ON, if (it) 1 else 0) }
        level?.let { syu.cmd(Syu.SOUND, Syu.CMD_SUB_LEVEL, it.coerceIn(0, 10)) }
        lpf?.let { syu.cmd(Syu.SOUND, Syu.CMD_SUB_FILTER, 0, it.coerceIn(0, 15)) }
        hpf?.let { syu.cmd(Syu.SOUND, Syu.CMD_SUB_FILTER, 256, it.coerceIn(0, 15)) }
        set { s -> s.copy(speakers = s.speakers.copy(subOn = on ?: s.speakers.subOn, subLevel = level ?: s.speakers.subLevel, subLpf = lpf ?: s.speakers.subLpf, subHpf = hpf ?: s.speakers.subHpf)) }
    }
    /** HK amp over CAN (module 7 cmd 1). Values are clamped here: the service checks nothing. Never sends item 1. */
    fun setHk(item: Int, value: Int) {
        if (!_state.value.hk.known) return                 // never send a step from an unknown value
        val v = if (item == Syu.HK_ITEM_VOL) value.coerceIn(0, 63) else value.coerceIn(1, 19)
        syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, item, v)
        set { s -> s.copy(hk = when (item) { Syu.HK_ITEM_VOL -> s.hk.copy(vol = v); Syu.HK_ITEM_FADE -> s.hk.copy(fade = v); Syu.HK_ITEM_BAL -> s.hk.copy(bal = v)
            Syu.HK_ITEM_BASS -> s.hk.copy(bass = v); Syu.HK_ITEM_MID -> s.hk.copy(mid = v); else -> s.hk.copy(treble = v) }) }
    }

    // ================= processing
    fun setLoudMode(mode: String) {
        settings.loudMode = mode
        syu.cmd(Syu.SOUND, Syu.CMD_LOUDNESS, if (mode == "chip") 1 else 0)
        set { it.copy(fx = it.fx.copy(loudMode = mode, chipLoudness = mode == "chip")) }; schedulePush()
    }
    fun setLoud(amount: Int? = null, refVol: Int? = null) {
        amount?.let { settings.loudAmt = it.coerceIn(0, 100) }; refVol?.let { settings.refVol = it.coerceIn(10, 36) }
        set { it.copy(fx = it.fx.copy(loudAmt = settings.loudAmt, refVol = settings.refVol)) }; schedulePush()
    }
    fun setP2b(on: Boolean? = null, gainF: Int? = null, gainR: Int? = null, freq: Int? = null) {
        on?.let { syu.cmd(Syu.SOUND, Syu.CMD_P2B_ON, if (it) 1 else 0) }
        gainF?.let { syu.cmd(Syu.SOUND, Syu.CMD_P2B_GAIN, Syu.FACE_FRONT, it.coerceIn(0, 12)) }
        gainR?.let { syu.cmd(Syu.SOUND, Syu.CMD_P2B_GAIN, Syu.FACE_REAR, it.coerceIn(0, 12)) }
        freq?.let { f -> listOf(Syu.FACE_FRONT, Syu.FACE_REAR).forEach { syu.cmd(Syu.SOUND, Syu.CMD_P2B_FREQ, it, f.coerceIn(0, 7)) } }
        set { s -> s.copy(fx = s.fx.copy(p2bOn = on ?: s.fx.p2bOn, p2bGainF = gainF?.coerceIn(0, 12) ?: s.fx.p2bGainF,
            p2bGainR = gainR?.coerceIn(0, 12) ?: s.fx.p2bGainR, p2bFreq = freq?.coerceIn(0, 7) ?: s.fx.p2bFreq)) }
    }
    fun setSpeedVol(v: Int) { val x = v.coerceIn(0, 10); syu.cmd(Syu.SOUND, Syu.CMD_SPEED_VOL, x); set { it.copy(fx = it.fx.copy(speedVol = x)) } }
    fun setEffect(limiter: Boolean? = null, compressor: Boolean? = null) {
        limiter?.let { settings.limiter = it }; compressor?.let { settings.compressor = it }
        set { it.copy(fx = it.fx.copy(limiter = settings.limiter, compressor = settings.compressor)) }; applyEffects()
    }

    /**
     * Android effects on the output mix (DynamicsProcessing, session 0): exact gain for media (the part of the curve the
     * 1 dB chip steps miss, as a 24-band pre-EQ; only while exact filters on the chip are off), limiter at −1 dBFS,
     * night compressor. Not every firmware allows a global effect; then the screen says so.
     */
    private val mediaEdges = FloatArray(24) { (20 * Math.pow(1000.0, (it + 1) / 24.0)).toFloat() }
    @Synchronized private fun applyEffects() {
        val s = _state.value; val fx = s.fx
        val residual = fx.exactMedia && !(s.exact && s.chipWritable) && s.start is Start.Ready
        try {
            if (!fx.limiter && !fx.compressor && !residual) { dynamics?.release(); dynamics = null; set { it.copy(fx = it.fx.copy(effectsAvailable = true)) }; return }
            val dp = dynamics ?: DynamicsProcessing(0, 0, DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, true, mediaEdges.size, true, 1, false, 0, true).build()).also { dynamics = it }
            val bands = s.shownBands; val bells = Eq.toChipBells(bands); val lc = Eq.lowCut(bands)
            for (ch in 0 until 2) {
                mediaEdges.forEachIndexed { k, edge ->
                    val fc = edge / Math.pow(1000.0, 0.5 / 24).toFloat()
                    val g = if (residual) (Eq.curveDb(bands, fc.toDouble()) - Eq.chipCurveDb(bells, lc, fc.toDouble())).toFloat().coerceIn(-6f, 6f) else 0f
                    dp.setPreEqBandByChannelIndex(ch, k, DynamicsProcessing.EqBand(true, edge, g))
                }
                dp.setLimiterByChannelIndex(ch, DynamicsProcessing.Limiter(true, fx.limiter, 0, 1f, 60f, 10f, -1f, 0f))
                dp.setMbcBandByChannelIndex(ch, 0, DynamicsProcessing.MbcBand(fx.compressor, 20_000f, 3f, 80f, 2f, -30f, 3f, -90f, 1f, 0f, 6f))
            }
            dp.enabled = true
            set { it.copy(fx = it.fx.copy(effectsAvailable = true)) }
        } catch (e: Exception) {
            Log.w(tag, "global effects refused", e); dynamics = null
            set { it.copy(fx = it.fx.copy(effectsAvailable = false)) }
        }
    }
    fun setExactMedia(on: Boolean) { settings.exactMedia = on; set { it.copy(fx = it.fx.copy(exactMedia = on)) }; applyEffects() }

    // ================= volume chain check (J7)
    fun startVolumeCheck() {
        if (_state.value.volume.huVol < 0) { set { it.copy(dialog = null, vcheck = VolumeCheck(error = "The head-unit volume is not known yet")) }; return }
        set { it.copy(dialog = null, vcheck = VolumeCheck(running = true, rows = VOLS.map { v -> CheckRow("Volume $v", "Not measured", Mark.NONE) })) }
        scope.launch(Dispatchers.IO) {
            val s0 = _state.value; val origVol = s0.volume.huVol
            val results = mutableListOf<Pair<Int, Double>>()
            try {
                signal.start(-6.0, 63.0)
                for ((i, v) in VOLS.withIndex()) {
                    mark(i, "Measuring", Mark.WAIT)
                    syu.cmd(Syu.SOUND, Syu.CMD_VOLUME, v); delay(1500)
                    val thd = measureThd(63.0) ?: throw IllegalStateException("No microphone")
                    results += v to thd
                    mark(i, if (thd > 3) "Clips: ${"%.0f".format(thd)} % distortion" else "Clean", if (thd > 3) Mark.CAUTION else Mark.OK)
                }
                val clip = results.firstOrNull { it.second > 3 }?.first
                val lastClean = results.lastOrNull { it.second <= 3 }?.first ?: 0
                val steps = if (clip == null) 0 else 36 - lastClean
                set { it.copy(vcheck = it.vcheck.copy(running = false, done = true, clipAbove = clip?.let { lastClean },
                    sugOffset = if (steps > 0 && s0.volume.offsetUi >= 0) (s0.volume.offsetUi - steps).coerceAtLeast(0) else null,
                    sugHk = if (steps > 0 && s0.hk.vol >= 0) (s0.hk.vol + (steps + 1) / 2).coerceAtMost(63) else null,
                    before = s0.volume.offsetUi to s0.hk.vol)) }
            } catch (e: Exception) {
                set { it.copy(vcheck = it.vcheck.copy(running = false, error = if (e.message == "No microphone") "No microphone signal" else "The check stopped")) }
            } finally {
                signal.stop()
                if (origVol >= 0) syu.cmd(Syu.SOUND, Syu.CMD_VOLUME, origVol)
            }
        }
    }
    private fun mark(i: Int, v: String, m: Mark) = set { s -> s.copy(vcheck = s.vcheck.copy(rows = s.vcheck.rows.mapIndexed { j, r -> if (j == i) r.copy(value = v, mark = m) else r })) }

    @android.annotation.SuppressLint("MissingPermission")
    private fun measureThd(f0: Double): Double? {
        val n = 16_384; val rate = 48_000
        val rec = try { android.media.AudioRecord.Builder().setAudioSource(android.media.MediaRecorder.AudioSource.UNPROCESSED)
            .setAudioFormat(android.media.AudioFormat.Builder().setEncoding(android.media.AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate)
                .setChannelMask(android.media.AudioFormat.CHANNEL_IN_MONO).build()).setBufferSizeInBytes(n * 8).build() } catch (e: Exception) { return null }
        if (rec.state != android.media.AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
        return try {
            val buf = FloatArray(n); rec.startRecording(); var got = 0
            while (got < n) { val r = rec.read(buf, got, n - got, android.media.AudioRecord.READ_BLOCKING); if (r <= 0) return null; got += r }
            thdPercent(Fft(n).magnitudeDb(buf), rate, n, f0)
        } finally { runCatching { rec.stop() }; rec.release() }
    }

    fun applyVolumeSuggestion() {
        val v = _state.value.vcheck
        v.sugOffset?.let { syu.cmd(Syu.SOUND, Syu.CMD_VOL_OFFSET, it) }
        v.sugHk?.let { setHk(Syu.HK_ITEM_VOL, it) }
        set { it.copy(vcheck = it.vcheck.copy(applied = true)) }
    }
    fun restoreVolume() {
        val b = _state.value.vcheck.before ?: return
        if (b.first >= 0) syu.cmd(Syu.SOUND, Syu.CMD_VOL_OFFSET, b.first)
        if (b.second >= 0) setHk(Syu.HK_ITEM_VOL, b.second)
        set { it.copy(vcheck = it.vcheck.copy(applied = false)) }
    }

    // ================= auto-tune (J4)
    private var measureJob: Job? = null
    fun refreshMics() {
        val am = ctx.getSystemService(AudioManager::class.java)
        val usb = am.getDevices(AudioManager.GET_DEVICES_INPUTS).any { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
        set { s -> s.copy(auto = s.auto.copy(usbPresent = usb, usbMic = s.auto.usbMic && usb)) }
    }
    fun autoStep(step: Int) { if (step == 1) refreshMics(); set { it.copy(auto = it.auto.copy(step = step.coerceIn(0, 3), error = null)) }; if (step != 1) setNoise(false) }
    fun setMic(usb: Boolean) = set { it.copy(auto = it.auto.copy(usbMic = usb && it.auto.usbPresent)) }
    fun setTarget(t: String) = set { it.copy(auto = it.auto.copy(target = t)) }
    fun loadCalibration(name: String, text: String) {
        val c = Calibration.parse(text)
        if (c == null) { set { it.copy(auto = it.auto.copy(error = "Not a calibration file")) }; return }
        calibration = c; settings.calibration = text
        set { it.copy(auto = it.auto.copy(calibrationName = name, error = null)) }
    }

    private var levelJob: Job? = null
    fun setNoise(on: Boolean) {
        levelJob?.cancel()
        if (!on) { signal.stop(); set { it.copy(auto = it.auto.copy(noise = false, levelPct = 0)) }; return }
        signal.start(-12.0)
        set { it.copy(auto = it.auto.copy(noise = true)) }
        levelJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val m = Rta.measure(0.4, calibration) { !isActive } ?: run { set { it.copy(auto = it.auto.copy(error = "No microphone signal")) }; null }
                if (m != null) { val lvl = Rta.level(m.second, m.first)   // dBFS, about −70…−10
                    set { it.copy(auto = it.auto.copy(levelPct = ((lvl + 70) / 60 * 100).roundToInt().coerceIn(0, 100))) } }
            }
        }
    }

    private val sums = ArrayList<DoubleArray>()
    fun measurePositions() {
        if (measureJob?.isActive == true) return
        setNoise(false); sums.clear()
        set { it.copy(auto = it.auto.copy(positionsDone = 0, measuring = true, paused = null, error = null)) }
        measureJob = scope.launch(Dispatchers.IO) {
            var freqs: DoubleArray? = null
            for (pos in 0 until 5) {
                while (_state.value.auto.paused != null && isActive) delay(300)
                signal.start(-12.0); delay(800)
                val m = Rta.measure(6.0, calibration) { !isActive || _state.value.auto.paused != null }
                signal.stop()
                if (m == null) { set { it.copy(auto = it.auto.copy(measuring = false, error = "No microphone signal")) }; return@launch }
                freqs = m.first; sums += m.second
                set { it.copy(auto = it.auto.copy(positionsDone = pos + 1)) }
                if (pos < 4) delay(4000)    // time to move the microphone
            }
            val f = freqs!!
            val avg = DoubleArray(f.size) { i -> 10 * kotlin.math.log10(sums.sumOf { Math.pow(10.0, it[i] / 10) } / sums.size) }
            val (bands, before, after) = AutoEq.solve(f, avg, _state.value.auto.target)
            set { it.copy(auto = it.auto.copy(measuring = false, step = 3, freqs = f, measured = avg, result = bands, errBefore = before, errAfter = after)) }
        }
    }
    private fun pauseMeasure(why: String) = set { s -> if (s.auto.measuring) s.copy(auto = s.auto.copy(paused = why)) else s }
    fun resumeMeasure() = set { it.copy(auto = it.auto.copy(paused = null)) }

    // ================= system check (capabilities the app can test by itself)
    fun runSystemCheck() = scope.launch(Dispatchers.IO) {
        val s = _state.value
        val am = ctx.getSystemService(AudioManager::class.java)
        val usb = am.getDevices(AudioManager.GET_DEVICES_INPUTS).any { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
        val rows = listOf(
            CheckRow("Head-unit service", if (syu.state.value == LinkState.CONNECTED) "Connected" else "Not connected", if (syu.state.value == LinkState.CONNECTED) Mark.OK else Mark.DANGER),
            CheckRow("Sound chip", if (chipId == Syu.CHIP_C32107) "C32107" else "Sound id $chipId", if (chipId == Syu.CHIP_C32107) Mark.OK else Mark.CAUTION),
            CheckRow("Direct chip access", if (s.chipWritable) "Writable" else "Not writable: 1 dB steps", if (s.chipWritable) Mark.OK else Mark.CAUTION),
            CheckRow("Factory HK amp", if (s.hk.present) "Found" else "Not found", if (s.hk.present) Mark.OK else Mark.NONE),
            CheckRow("Car protocol", if (s.carProtocol == 439) "Subaru, 439" else if (s.carProtocol < 0) "Not reported" else s.carProtocol.toString(), if (s.carProtocol == 439) Mark.OK else Mark.NONE),
            CheckRow("Effects on media", when (s.fx.effectsAvailable) { true -> "Available"; false -> "Refused by Android"; null -> "Not checked" }, if (s.fx.effectsAvailable == true) Mark.OK else Mark.CAUTION),
            CheckRow("Media spectrum", if (projection != null) "Allowed" else "Asks when you choose Media", if (projection != null) Mark.OK else Mark.NONE),
            CheckRow("Microphone", if (usb) "USB microphone" else "Built-in only", if (usb) Mark.OK else Mark.NONE))
        set { it.copy(checks = rows) }
    }

    // ================= spectrum
    fun onProjection(p: MediaProjection?) { projection = p; if (p == null) set { it.copy(spectrumNote = "Capture not allowed: coarse analyser") }; restartSpectrum() }
    val needsProjection get() = projection == null
    fun restartSpectrum() {
        stopSpectrum()
        val k = _state.value.spectrum
        val src: SpectrumSource? = when (k) {
            SpectrumKind.OFF -> null
            SpectrumKind.MEDIA, SpectrumKind.MEDIA_COARSE -> projection?.let { MediaCaptureSource(it) } ?: VisualizerSource()
            SpectrumKind.MIC -> MicSource(calibration)
            SpectrumKind.CHIP -> ChipSpectrumSource(chip)
        }
        if (src != null && !src.start { _frame.value = it }) {
            set { it.copy(spectrumNote = when (k) { SpectrumKind.CHIP -> "Chip spectrum needs direct chip access"; SpectrumKind.MIC -> "No microphone"; else -> "Media spectrum not allowed" }) }
            return
        }
        spectrumSource = src
    }
    fun stopSpectrum() { spectrumSource?.stop(); spectrumSource = null; _frame.value = null }

    // ================= this car
    fun setAmp(a: String) { settings.amp = a; set { it.copy(amp = a) } }
    fun setPfSel(k: String) = set { it.copy(pfSel = k) }
    fun setPf(m: com.soundstage.dsp.dsp.PassiveModel) = set { it.copy(pf = it.pf + (it.pfSel to m)) }

    // ================= acoustic system check (the design's 8 tests; microphone at the driver's head)
    private var acousticJob: Job? = null
    fun startAcousticCheck() {
        if (acousticJob?.isActive == true) return
        val names = listOf("Left and right routing", "Head-unit fader", "Head-unit sub output", "HK amp step size", "Volume chain",
            "Effects on CarPlay and Android Auto", "Delay calibration", "EQ model check")
        set { it.copy(dialog = null, acousticRunning = true, acousticResult = null, acoustic = names.map { n -> CheckRow(n, "Not checked", Mark.NONE) }) }
        acousticJob = scope.launch(Dispatchers.IO) {
            val s0 = _state.value
            fun row(i: Int, v: String, m: Mark) = set { s -> s.copy(acoustic = s.acoustic.mapIndexed { j, r -> if (j == i) r.copy(value = v, mark = m) else r }) }
            suspend fun level(seconds: Double = 2.0, ch: Char = 'B', lowOnly: Boolean = false): Double? {
                signal.start(-12.0, channel = ch); delay(600)
                val m = Rta.measure(seconds, calibration) { !isActive }; signal.stop()
                return m?.let { (f, d) -> if (lowOnly) 10 * kotlin.math.log10(f.indices.filter { f[it] in 35.0..90.0 }.sumOf { Math.pow(10.0, d[it] / 10) } + 1e-12) else Rta.level(d, f) }
            }
            try {
                // 1 routing
                row(0, "Measuring", Mark.WAIT)
                val quiet = Rta.measure(1.0, calibration) { false }?.let { Rta.level(it.second, it.first) } ?: throw IllegalStateException("mic")
                val l = level(ch = 'L') ?: throw IllegalStateException("mic"); val r = level(ch = 'R') ?: throw IllegalStateException("mic")
                row(0, when { l < quiet + 10 -> "Only the right side plays"; r < quiet + 10 -> "Only the left side plays"; else -> "Both sides play, %.1f dB apart".format(l - r) },
                    if (l < quiet + 10 || r < quiet + 10) Mark.CAUTION else Mark.OK)
                // 2 fader: front only, then rear only (cmd 3 [bal, fade], 0 = front)
                row(1, "Measuring", Mark.WAIT)
                syu.cmd(Syu.SOUND, Syu.CMD_BAL_FADE, 8, 0); delay(400); val front = level()
                syu.cmd(Syu.SOUND, Syu.CMD_BAL_FADE, 8, 16); delay(400); val rear = level()
                syu.cmd(Syu.SOUND, Syu.CMD_BAL_FADE, s0.balFade.first, s0.balFade.second)
                if (front != null && rear != null) row(1, if (kotlin.math.abs(front - rear) < 2) "Mutes nothing apart: the head unit feeds a factory amp" else "Fades %.1f dB between front and rear".format(kotlin.math.abs(front - rear)), Mark.OK)
                // 3 head-unit sub output, low band level with the sub output at 10 and at 0
                row(2, "Measuring", Mark.WAIT)
                syu.cmd(Syu.SOUND, Syu.CMD_SUB_ON, 1); syu.cmd(Syu.SOUND, Syu.CMD_SUB_LEVEL, 10); delay(400); val subOn = level(lowOnly = true)
                syu.cmd(Syu.SOUND, Syu.CMD_SUB_LEVEL, 0); delay(400); val subOff = level(lowOnly = true)
                syu.cmd(Syu.SOUND, Syu.CMD_SUB_ON, if (s0.speakers.subOn) 1 else 0); syu.cmd(Syu.SOUND, Syu.CMD_SUB_LEVEL, s0.speakers.subLevel)
                if (subOn != null && subOff != null) row(2, if (subOn - subOff < 1.5) "No change: the HK amp makes the sub signal" else "Adds %.1f dB below 90 Hz".format(subOn - subOff), Mark.OK)
                // 4 HK amp step: balance 3 steps away from the driver, level change at the driver's head / 3
                if (s0.hk.known) {
                    row(3, "Measuring", Mark.WAIT)
                    val b0 = level(); setHkRaw(Syu.HK_ITEM_BAL, s0.hk.bal + 3); delay(800); val b1 = level(); setHkRaw(Syu.HK_ITEM_BAL, s0.hk.bal)
                    if (b0 != null && b1 != null) row(3, "About %.1f dB per step".format(kotlin.math.abs(b0 - b1) / 3), Mark.OK)
                } else row(3, "No HK amp", Mark.NONE)
                // 5 volume chain: the result of the volume check
                val v = _state.value.vcheck
                row(4, when { v.done && v.clipAbove != null -> "Clips above volume ${v.clipAbove}"; v.done -> "Clean up to volume 36"; else -> "Run the volume check in Processing" },
                    if (v.done && v.clipAbove != null) Mark.CAUTION else if (v.done) Mark.OK else Mark.NONE)
                // 6 effects on the output mix
                applyEffects()
                row(5, if (_state.value.fx.effectsAvailable == true) "Yes: Android effects reach the output" else "No: Android refused effects on the output", if (_state.value.fx.effectsAvailable == true) Mark.OK else Mark.CAUTION)
                // 7 delay: click phase with the left delay at 0, then at 25 steps (surround on during the test)
                row(6, "Measuring", Mark.WAIT)
                syu.cmd(Syu.SOUND, Syu.CMD_SURROUND, 1); syu.cmd(Syu.SOUND, Syu.CMD_DELAY, Syu.CH_FL, 0); syu.cmd(Syu.SOUND, Syu.CMD_DELAY, Syu.CH_RL, 0)
                signal.start(-12.0, channel = 'L', clickMs = 250); delay(800)
                val p0 = recordPcm(2.0)?.let { clickPhase(it, 12_000) }
                syu.cmd(Syu.SOUND, Syu.CMD_DELAY, Syu.CH_FL, 25); syu.cmd(Syu.SOUND, Syu.CMD_DELAY, Syu.CH_RL, 25); delay(600)
                val p1 = recordPcm(2.0)?.let { clickPhase(it, 12_000) }
                signal.stop()
                syu.cmd(Syu.SOUND, Syu.CMD_SURROUND, if (s0.speakers.surround) 1 else 0); sendDelays()
                if (p0 != null && p1 != null) { val ms = (((p1 - p0) + 12_000) % 12_000) / 48.0
                    row(6, "%.3f ms per step".format(ms / 25), if (kotlin.math.abs(ms / 25 - 0.08) < 0.02) Mark.OK else Mark.CAUTION) }
                else row(6, "No clicks heard", Mark.CAUTION)
                // 8 EQ model: flat, then +6 dB at 1 kHz (Q 1) on chip band 8; compare the change with the model
                row(7, "Measuring", Mark.WAIT)
                val ab0 = s0.ab; set { it.copy(ab = Ab.BYPASS) }; push(); delay(800)
                val flat = Rta.measure(3.0, calibration) { false }.also { signal.stop() }
                signal.start(-12.0); delay(600)
                val m0 = Rta.measure(3.0, calibration) { false }
                syu.cmd(Syu.SOUND, Syu.CMD_EQ_FREQ, 8, 1000); syu.cmd(Syu.SOUND, Syu.CMD_EQ_Q, 8, Eq.qRaw(1.0)); syu.cmd(Syu.SOUND, Syu.CMD_EQ_GAIN, 8, 18); delay(800)
                val m1 = Rta.measure(3.0, calibration) { false }
                signal.stop(); set { it.copy(ab = ab0) }; push()
                if (flat != null && m0 != null && m1 != null) {
                    val f = m0.first; val idx = f.indices.filter { f[it] in 700.0..1400.0 }
                    val err = idx.maxOf { kotlin.math.abs((m1.second[it] - m0.second[it]) - com.soundstage.dsp.dsp.Coeffs.rbj('p', 1000.0, 6.0, 1.0).dbAt(f[it])) }
                    row(7, "The model agrees to ±%.1f dB".format(err), if (err <= 1.0) Mark.OK else Mark.CAUTION)
                }
                set { it.copy(acousticResult = "Measured with the microphone at the driver's head.") }
            } catch (e: Exception) {
                signal.stop()
                set { it.copy(acousticResult = if (e.message == "mic") "No microphone signal" else "The check stopped") }
            } finally {
                set { it.copy(acousticRunning = false) }
            }
        }
    }
    private fun setHkRaw(item: Int, v: Int) = syu.cmd(Syu.CANBUS, Syu.CMD_CAN_ITEM, item, if (item == Syu.HK_ITEM_VOL) v.coerceIn(0, 63) else v.coerceIn(1, 19))

    // ================= small things
    fun go(s: Screen) { set { it.copy(screen = s) }; if (s == Screen.AUTO) refreshMics(); if (s == Screen.SYSTEM) runSystemCheck() }
    fun setLights(on: Boolean) = set { it.copy(lightsOn = on) }
    fun setTheme(t: ThemeMode) { settings.theme = t.name.lowercase(); set { it.copy(theme = t) } }
    fun setDriverRight(r: Boolean) { settings.driverRight = r; set { it.copy(driverRight = r) } }
    private var toastJob: Job? = null
    private fun toast(text: String, undo: (() -> Unit)?) {
        toastJob?.cancel()
        set { it.copy(toast = Toast(text, undo?.let { u -> { u(); set { s -> s.copy(toast = null) } } })) }
        toastJob = scope.launch { delay(6000); set { it.copy(toast = null) } }
    }

    companion object {
        val DEFAULT_FC = intArrayOf(30, 50, 80, 125, 200, 320, 500, 800, 1000, 1250, 2000, 3000, 5000, 8000, 12000, 16000)
        val VOLS = listOf(12, 20, 28, 36)
    }
}
