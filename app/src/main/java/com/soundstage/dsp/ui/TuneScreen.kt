package com.soundstage.dsp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.soundstage.dsp.audio.SpectrumKind
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.state.Ab
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.UiState
import com.soundstage.dsp.state.Msg
import com.soundstage.dsp.state.hz
import com.soundstage.dsp.state.hzParts
import com.soundstage.dsp.state.db
import com.soundstage.dsp.state.num
import com.soundstage.dsp.state.signed
import kotlin.math.abs
import kotlin.math.log10
import androidx.compose.foundation.gestures.animateScrollBy
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map

private fun xOf(f: Double) = (log10(f / 20) / 3).toFloat()          // 0..1 over 20 Hz–20 kHz
/** The plot: 0 at +12 dB, 1 at −12 dB (the well keeps room above and under it for a handle and the labels). */
private fun yOf(db: Double) = (0.5 - db / 24).toFloat()
private val PTS = DoubleArray(281) { 20 * 1000.0.pow(it / 280.0) }

/** kHz with 3 significant figures, for the axis labels only ("1k", "2k", "10k"). */
private fun kilo(f: Double): String {
    val k = f / 1000
    val t = "%.${if (k < 10) 2 else if (k < 100) 1 else 0}f".format(java.util.Locale.ROOT, k)
    return if ('.' in t) t.trimEnd('0').trimEnd('.') else t
}
/** A frequency with its unit, from the one formatter (DATA-03, DATA-05): "1059 Hz", "12.50 kHz". */
fun fmtHz(f: Double): String = hz(f)
/** A band chip's frequency (DATA-05): whole Hz below 10 kHz ("1059"), kHz with 2 decimals from 10 kHz ("10.00k"). */
fun chipHz(f: Double): String = hzParts(f).let { (v, u) -> if (u == "kHz") v + "k" else v }

/** Scrolls a grid of [cols] columns so item [i] is in view: 250 ms on the ease-in-out curve, or at once with reduced motion (MOT-30, MOT-46). */
suspend fun androidx.compose.foundation.lazy.grid.LazyGridState.glideTo(i: Int, cols: Int, reduced: Boolean) {
    val first = layoutInfo.visibleItemsInfo.firstOrNull()
    if (reduced || first == null) { scrollToItem(i); return }
    val step = first.size.height + layoutInfo.mainAxisItemSpacing
    val target = (i / cols) * step; val now = (firstVisibleItemIndex / cols) * step + firstVisibleItemScrollOffset
    animateScrollBy((target - now).toFloat(), androidx.compose.animation.core.tween(Motion.scroll, easing = Motion.easeInOut))
}
/** Axis labels: "50", "1k", "20k". */
fun fmtF(f: Double) = if (f >= 1000) kilo(f) + "k" else "${f.roundToInt()}"
/** A sign and [d] decimals with U+2212 (DATA-04); the one formatter is [signed]. */
fun sgn(v: Double, d: Int = 1) = signed(v, d)

/** Counts one appearance of warning [id] each time [on] becomes true (STATE-50); stored on the head unit only. */
@Composable
fun CountShown(c: Controller, id: String, on: Boolean) { LaunchedEffect(on) { if (on) c.warningShown(id) } }

/** [v], but held at its last value while [hold] is true: a caution does not come or go during a drag (review 2026-12-13). */
@Composable
fun frozenWhile(v: Boolean, hold: Boolean): Boolean { val last = remember { BooleanArray(1) { v } }; if (!hold) last[0] = v; return last[0] }

/**
 * Tune (head unit 2026-12-14: the graph was 60 to 145 dp tall at font size 1.25). Up to font size 1.3 the screen fits the
 * 640 dp app area and never scrolls: the graph well takes all the room the bands area leaves (the plot is at least 300 dp at
 * font size 1.25), and the spectrum key, its cautions and its controls are one row at the top of the well, above the plot
 * (STATE-30: a message in the component it is about). From font size 1.3 the screen scrolls (A11Y-13), the plot keeps 300 dp,
 * and "More below" says that the bands follow. A drag on the graph never scrolls anything (owner 2026-12-14).
 */
@Composable
fun ColumnScope.TuneScreen(c: Controller, s: UiState, host: Host) {
    if (tuneScrolls()) {
        val st = LocalMemory.current.tuneScroll
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(st)) { TuneBody(c, s, host, compact = false) }
    } else Column(Modifier.weight(1f).fillMaxWidth()) { TuneBody(c, s, host, compact = true) }
}

/** Tune scrolls only from this Android font size (A11Y-13); up to it, everything fits the app area (owner 2026-12-14). */
const val TUNE_SCROLL_FS = 1.3f
@Composable fun tuneScrolls() = fsk() > TUNE_SCROLL_FS
/** The handles keep 30 and 40 dp up to [TUNE_SCROLL_FS] (design .node); from there they grow with the font, so the number fits. */
@Composable fun handleScale() = if (tuneScrolls()) fsk() else 1f
/** The plot (+12 to −12 dB) where the screen scrolls: the size the owner asked for at font size 1.25 (A11Y-13). */
val TUNE_PLOT_LARGE = 300.dp
/** The gutter of the gain labels at the left of the well, times the font size: room for "+12 dB" (DESIGN.md 10.29.5). */
val TUNE_GUTTER = S.axisGutter
/** The height of [n] caption lines (T.cap, 20 sp) in dp at the current font size. */
@Composable fun capLines(n: Int) = with(LocalDensity.current) { (T.cap.lineHeight * n).toDp() }

/**
 * The row at the top of the graph well (compact EQ): a control (48 dp) or 2 caption lines, whichever is more. It depends only
 * on the font size, never on a caution or a message, so the plot never moves when one comes or goes (LAYOUT-14).
 */
@Composable fun overlayRowHeight(@Suppress("UNUSED_PARAMETER") s: UiState): androidx.compose.ui.unit.Dp = maxOf(S.h48, capLines(2))

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.TuneBody(c: Controller, s: UiState, host: Host, compact: Boolean) {
    val p = LocalPal.current
    val bands = s.shownBands
    val editing = s.ab == Ab.A || (s.ab == Ab.B && s.presetB == null)
    val chipBells = remember(bands, s.exact, s.chipWritable) { if (!s.exact || !s.chipWritable) Eq.toChipBells(bands) to Eq.lowCut(bands) else null }
    // the sound chip curve and its label only on A, and only when it differs from the curve (second review T2-7)
    val showDashed = editing && chipBells != null && s.chipError > 0.05
    // no drag while the link is lost (DATA-07)
    val dragOk = editing && LocalHold.current == null
    // ---- the spectrum key, every caution, Live or Held, the source and Hold. Compact: one row at the top of the well, above
    // the plot, so they take no height from it (owner 2026-12-14); from font size 1.3 a block above the well. Nothing is drawn
    // over a handle (SURF-24)
    val notes = ArrayList<@Composable () -> Unit>()
    // a caution that a drag can cause comes or goes only when the drag ends (review 2026-12-13): nothing on the screen
    // changes under the finger
    var dragging by remember { mutableStateOf(false) }
    // cautions only, in order of what the owner can act on; at most two, then "and N more" (second review T2-11)
    val unconfHere = s.editBands.indices.count { s.unconfKey(it) in s.unconfirmed }
    // each caution is counted once per appearance (STATE-50; DESIGN.md 10.10)
    val askCapture = s.spectrum == SpectrumKind.MEDIA && !s.captureAllowed && s.spectrumPaused == null
    val lc = Eq.lowCut(s.editBands); val hp = if (!s.linked && s.rear) s.speakers.hpfRear else s.speakers.hpfFront
    val lcOver = frozenWhile(editing && lc != null && hp > lc, dragging)
    val roundOver = frozenWhile(s.chipError > 1, dragging)
    CountShown(c, "W13", editing && unconfHere > 0); CountShown(c, "W14", s.chipError > 1); CountShown(c, "W15", !s.chipWritable && s.exact && !s.probing)
    CountShown(c, "W18", lcOver); CountShown(c, "W21", s.dynamicDropped); CountShown(c, "W25", askCapture)
    // a caution and its button: the button keeps its width, the caution wraps between words (A11Y-13). No consent yet (or
    // refused, or stopped): said at the spectrum, with the way to give it; where the sound goes is in "Details" (COPY-61, 10.26)
    if (askCapture) notes += { CautionAction(Ic.caution, CAPTURE_OFF) { Pill("Allow capture") { c.warningAccepted("W25"); host.askCapture() } } }
    // a call: the spectrum stops, said in words where the trace was (section 0)
    s.spectrumPaused?.let { why -> if (s.spectrum != SpectrumKind.OFF) notes += { Status(Mark.NONE, why, tight = true) } }
    if (roundOver) notes += { Status(Mark.CAUTION, "The head unit rounds this equalizer by up to ${db(s.chipError, false)}", tight = true) }
    // the limit in plain words; the technical cause closed in a toggletip (CALM-12, NAV-10)
    // while the probe runs the limit is not a fact yet: "Checking direct chip access" (J1, TELL-67)
    if (!s.chipWritable && s.exact && s.probing) notes += { Status(Mark.WAIT, "Checking direct chip access", tight = true) }
    else if (!s.chipWritable && s.exact) notes += { CautionAction(Ic.caution, CHIP_STEPS) { Toggletip("exact", CHIP_DETAILS, link = "Details") } }
    if (s.dynamicDropped) notes += { Status(Mark.CAUTION, "Loudness or road-noise bands left out: 16 bands are in use. Delete a band.", tight = true) }
    // digital silence from the microphone is a state, not a fault (section 0); the others are cautions
    s.spectrumNote?.let { n -> notes += { Status(if (n == Msg.MIC_SILENT) Mark.NONE else Mark.CAUTION, n, tight = true) } }
    if (s.spectrum == SpectrumKind.MIC && s.micRefusals > 0) notes += { MicRefused(c, s, host) }
    // a Low cut below the Speakers high-pass does nothing: the higher one is sent (audit T6); the bank's own high-pass
    if (lcOver) notes += { CautionAction(Ic.caution, "The Speakers high-pass (${hz(hp.toDouble())}) is higher than the Low cut") {
        Pill("Open Speakers") { c.warningAccepted("W18"); c.go(com.soundstage.dsp.state.Screen.SPEAKERS) } } }
    // no frame for 1 s: the trace is cleared, never left frozen (audit T1); each source says what to do (COPY-07)
    if (s.spectrumIdle && s.spectrumNote == null && s.spectrumPaused == null && s.spectrum != SpectrumKind.OFF)
        notes += { Status(Mark.NONE, when (s.spectrum) { SpectrumKind.MEDIA -> "No sound, or the app that plays blocks capture."; SpectrumKind.CHIP -> Msg.CHIP_NO_DATA; else -> Msg.MIC_SILENT }, tight = true) }
    // the spectrum is named by its pop-up button; no key box (DESIGN.md 10.29.5): the curves have their direct labels
    // the cautions at the left (with Linked / Front / Rear before them, not with the HK amp), the spectrum controls at the
    // right, both from the top
    val left = @Composable { m: Modifier ->
        Row(m, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(S.group)) {
            if (s.amp != "hk") EqModeSeg(c, s)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.tight)) {
                // "Show N more" opens the rest, with their buttons, in place (review 2026-12-13)
                var allNotes by remember { mutableStateOf(false) }
                (if (allNotes) notes else notes.take(2)).forEach { it() }
                if (notes.size > 2) Box(Modifier.heightIn(min = S.h48).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1)).semantics(mergeDescendants = true) { stateDescription = if (allNotes) "Expanded" else "Collapsed" }
                    .tap(ground = Ground.PAGE) { allNotes = !allNotes }.padding(horizontal = S.tight), contentAlignment = Alignment.CenterStart) {
                    Txt(if (allNotes) "Show fewer" else "Show ${notes.size - 2} more", T.capMedium, p.accent, maxLines = 1) }
            }
        }
    }
    // the source as a pop-up button (DESIGN.md 10.29.5); Off removes the trace. No Hold: the owner removed it (10.33)
    val right = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(S.related), verticalAlignment = Alignment.CenterVertically) {
            val kinds = spectrumKinds(s)
            val chipAt = kinds.indexOf(SpectrumKind.CHIP)
            // the words in full: "Microphone", "Sound chip" (COPY-12, COPY-44); the sound chip needs exact filters: said at the
            // off item of the menu (COMP-06)
            PopupButton("Spectrum", kinds.map { SPEC_LABEL.getValue(it) }, kinds.indexOf(s.spectrum).coerceAtLeast(0), { i -> val k = kinds[i]
                    // the microphone is asked for on this tap, never when the section opens (NAV-26, A11Y-20)
                    if (k == SpectrumKind.MIC) host.askMicPermission { c.micAllowed(); c.setSpectrum(k) } else c.setSpectrum(k) },
                Modifier.width(popupWidth(kinds.map { "Spectrum: " + SPEC_LABEL.getValue(it) })), prefix = "Spectrum: ",
                disabled = if (s.chipWritable || chipAt < 0) emptySet() else setOf(chipAt), subs = if (s.chipWritable || chipAt < 0) emptyMap() else mapOf(chipAt to "Needs exact filters"))
        }
    }
    val r = 20.dp * handleScale()
    // the frequency labels sit inside the well, under the −12 dB line; the room under the line holds them and a handle
    val pbot = maxOf(r, capLines(1) + S.tight / 2)
    if (compact) {
        val hs = overlayRowHeight(s)
        GraphWell(c, s, Modifier.weight(1f), bands, chipBells, showDashed, editing, dragOk, ptop = S.tight + hs + r, pbot = pbot, onDrag = { dragging = it }) {
            Row(Modifier.fillMaxWidth().padding(S.tight), horizontalArrangement = Arrangement.spacedBy(S.group), verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f).heightIn(min = maxOf(S.h48, capLines(2))), contentAlignment = Alignment.CenterStart) { left(Modifier.fillMaxWidth()) }
                right()
            }
        }
        Spacer(Modifier.height(S.inset)); Hairline(); Spacer(Modifier.height(S.inset))
        BandsCompact(c, s, editing, dragging)
    } else {
        // from font size 1.3 the spectrum controls, then the cautions, above the well (A11Y-13)
        Column(Modifier.fillMaxWidth().padding(start = TUNE_GUTTER * fsk()), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(S.related)) {
            right(); left(Modifier.fillMaxWidth()) }
        Spacer(Modifier.height(S.group))
        GraphWell(c, s, Modifier.height(S.tight + r + TUNE_PLOT_LARGE + pbot), bands, chipBells, showDashed, editing, dragOk, ptop = S.tight + r, pbot = pbot, onDrag = { dragging = it }, overlay = null)
        Spacer(Modifier.height(S.inset)); Hairline(); Spacer(Modifier.height(S.inset))
        BandsLarge(c, s, editing, dragging)
    }
}

/**
 * The graph well: the plot (+12 to −12 dB) [ptop] under the top of the well and [pbot] over its bottom; the frequency labels
 * in the room under the plot, the gain labels in the gutter at the left; [overlay] (the spectrum row) at the top, over the
 * room above the plot. One handler takes every touch on the well that no control in it took: a touch on (or near) a band
 * point selects it and drags it, 1:1 with the finger; any other touch is taken and does nothing, so no drag on the graph
 * ever scrolls the screen (owner 2026-12-14).
 */
@Composable
private fun GraphWell(c: Controller, s: UiState, modifier: Modifier, bands: List<Band>, chipBells: Pair<List<com.soundstage.dsp.dsp.ChipBell>, Double?>?,
                      showDashed: Boolean, editing: Boolean, dragOk: Boolean, ptop: androidx.compose.ui.unit.Dp, pbot: androidx.compose.ui.unit.Dp,
                      onDrag: (Boolean) -> Unit, overlay: (@Composable () -> Unit)?) {
    // road noise (DESIGN.md 10.35): the low shelf that the GPS speed adds now, while it is sent and the EQ is not bypassed
    val road = roadLine(s)
    val p = LocalPal.current
    val k = fsk()
    BoxWithConstraints(modifier.fillMaxWidth().padding(start = TUNE_GUTTER * k)) {
        val dens = LocalDensity.current
        val wellH = maxHeight
        val plotH = (wellH - ptop - pbot).coerceAtLeast(0.dp)
        val wPx = constraints.maxWidth.toFloat(); val hPx = with(dens) { plotH.toPx() }; val topPx = with(dens) { ptop.toPx() }
        val edit by rememberUpdatedState(s.editBands)
        val sNow by rememberUpdatedState(s)
        val dragFlag by rememberUpdatedState(onDrag)
        val grab = with(dens) { 32.dp.toPx() }
        fun shownY(b: Band) = yOf(if (b.type == BandType.LOW_CUT || b.type == BandType.NOTCH) 0.0 else b.gain) * hPx
        Box(Modifier.fillMaxSize().well()
            .pointerInput(dragOk, wPx, hPx, topPx) {
                awaitEachGesture {
                    // a control in the well (the spectrum row) takes its own touch first
                    val down = awaitFirstDown(requireUnconsumed = true)
                    down.consume()
                    // every later change of this touch is taken here, so no parent ever scrolls (owner 2026-12-14)
                    val o = down.position - Offset(0f, topPx)
                    val near = { i: Int -> val dx = xOf(edit[i].freq) * wPx - o.x; val dy = shownY(edit[i]) - o.y; dx * dx + dy * dy }
                    var cur = if (!dragOk) null else edit.indices.minByOrNull(near)?.takeIf { near(it) < grab * grab }
                    if (cur == null) { swallowAll(); return@awaitEachGesture }
                    // the point keeps its offset from the finger, and moves only after the touch slop (MOT-27); a touch selects
                    // on release when no drag starts, never on touch-down (A11Y-24); a drag selects the band it moves
                    val b0 = edit[cur]; val gx = xOf(b0.freq) * wPx - o.x; val gy = shownY(b0) - o.y
                    val slop = viewConfiguration.touchSlop
                    fun move(pos: Offset) {
                        val b = edit.getOrNull(cur!!) ?: return
                        // 1:1: the point is where the finger is, plus the offset it was taken at (no jump on touch-down)
                        val fx = ((pos.x + gx) / wPx).coerceIn(0f, 1f); val fy = ((pos.y - topPx + gy) / hPx).coerceIn(0f, 1f)
                        val step = if (sNow.exact && sNow.chipWritable) 10.0 else 1.0
                        val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
                        cur = c.updateBand(cur!!, b.copy(freq = (20 * 1000.0.pow(fx.toDouble())).roundToInt().toDouble(),
                            gain = if (flat) b.gain else (gainAt(fy) * step).roundToInt() / step), resort = false)
                    }
                    var start: Offset? = null
                    while (true) {
                        val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (ch == null) { swallowAll(); return@awaitEachGesture }
                        ch.consume()
                        if (!ch.pressed) { c.select(cur!!); return@awaitEachGesture }
                        if ((ch.position - down.position).getDistance() > slop) { start = ch.position; break }
                    }
                    c.select(cur!!)
                    dragFlag(true)
                    try {
                        move(start!!)
                        drag(down.id) { change -> change.consume(); move(change.position) }
                    } finally { dragFlag(false) }
                    c.sortBands()
                }
            }) {
            // the plot: grid, spectrum, curves, labels and handles, in plot coordinates
            Box(Modifier.fillMaxWidth().height(plotH).offset { IntOffset(0, topPx.roundToInt()) }) {
                Canvas(Modifier.fillMaxSize()) { grid(p) }
                // a call stops the Media and Microphone spectrum: no trace, the reason in words (section 0)
                if (s.spectrumPaused == null) SpectrumLayer(c, bands, chipBells)
                // the live well has no inset highlight: a moving spectrum shows that it is live (SURF-31, DESIGN.md 10.29.10)
                // the curve is named with its content and range, band by band (A11Y-18, DATA-32)
                Canvas(Modifier.fillMaxSize().semantics { contentDescription = curveSummary(bands) + roadSummary(road, s.fx.speedKmh) }) {
                    if (editing) bands.forEachIndexed { i, b -> if (b.on) bandFill(b, p.bands[i % 8]) }
                    if (editing) bands.forEachIndexed { i, b -> if (b.on) bandLine(b, p.bands[i % 8]) }
                    if (showDashed) chipBells?.let { (bells, lc) -> chipCurve(bells, lc, p.muted) }
                    road?.let { roadCurve(it, p.text2) }
                    curve(bands, p.text1)
                }
                // direct labels at the right end of the Total and the sound chip curves, kept 26 dp apart (DATA-22, DATA-29)
                DirectLabels(bands, if (showDashed) chipBells else null, hPx)
                road?.let { RoadLabel(it, hPx) }
                // band points: drawn above the curve; touches go to the handler above (no pointer input here)
                if (editing) bands.forEachIndexed { i, b -> Handle(c, s, i, b, wPx, hPx, ptop, dragOk) }
            }
            // the frequency labels in the room under the −12 dB line; the first starts at the well edge and the last ends at it,
            // so no label is cut (audit T7); centred on the grid line
            val axis = listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0)
            val ly = with(dens) { (wellH - capLines(1) - S.tight / 2).roundToPx() }
            val lw = with(dens) { (56.dp * k).roundToPx() }
            axis.forEachIndexed { i, f ->
                val x = (xOf(f) * wPx).roundToInt()
                val lx = when (i) { 0 -> x + with(dens) { S.related.roundToPx() }; axis.lastIndex -> x - lw - with(dens) { S.related.roundToPx() }; else -> x - lw / 2 }
                Txt(if (i == 0) "20 Hz" else fmtF(f), T.cap.num().copy(textAlign = when (i) { 0 -> androidx.compose.ui.text.style.TextAlign.Start; axis.lastIndex -> androidx.compose.ui.text.style.TextAlign.End
                    else -> androidx.compose.ui.text.style.TextAlign.Center }), p.muted, maxLines = 1,
                    modifier = Modifier.width(56.dp * k).offset { IntOffset(lx, ly) })
            }
            overlay?.invoke()
        }
        // the gain labels in the gutter; a short plot keeps +12, 0 and −12 only, so no label covers another (head unit 2026-12-14)
        val labelPx = with(dens) { (22.dp * k).toPx() }
        val all = abs(yOf(6.0) - yOf(12.0)) * hPx >= labelPx
        listOf(12, 6, 0, -6, -12).filter { all || it % 12 == 0 }.forEach { db ->
            // the unit on the top label (DATA-24)
            Txt(if (db == 12) "+12\u00A0dB" else if (db == 0) "0" else sgn(db.toDouble(), 0), T.cap.num().copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), p.muted, maxLines = 1,
                modifier = Modifier.width((TUNE_GUTTER - S.related) * k).offset { IntOffset(with(dens) { -(TUNE_GUTTER * k).roundToPx() }, (yOf(db.toDouble()) * hPx + topPx).roundToInt() - with(dens) { (10.dp * k).roundToPx() }) })
        }
    }
}

/** A band point on the graph: 30 dp, the selected one 40 dp with a text-coloured ring (design .node); its keys and its TalkBack actions. */
@Composable
private fun Handle(c: Controller, s: UiState, i: Int, b: Band, wPx: Float, hPx: Float, ptop: androidx.compose.ui.unit.Dp, dragOk: Boolean) {
    val p = LocalPal.current
    val d = LocalDensity.current
    val x = xOf(b.freq) * wPx; val y = yOf(if (b.type == BandType.LOW_CUT || b.type == BandType.NOTCH) 0.0 else b.gain) * hPx
    val big = i == s.sel; val sz = (if (big) 40.dp else 30.dp) * handleScale()
    val warn = s.unconfKey(i) in s.unconfirmed
    val half = with(d) { (sz / 2).roundToPx() }
    val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
    // a keyboard, D-pad or rotary path for the drag: the handle takes the focus (with the ring) and the arrow keys step it,
    // Left/Right the frequency, Up/Down the gain, through the same steps as the tiles; off with the link lost, as the drag
    // (A11Y-18, A11Y-03)
    val keys = if (!dragOk) Modifier else Modifier.focusRing(S.h48 * handleScale() / 2).onFocusChanged { if (it.isFocused && s.sel != i) c.select(i) }
        .onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key) {
                Key.DirectionLeft -> { if (b.freq > 20.0) c.step(i, 'f', -1); true }
                Key.DirectionRight -> { if (b.freq < 20_000.0) c.step(i, 'f', 1); true }
                Key.DirectionUp -> { if (!flat && b.gain < 12.0) c.step(i, 'g', 1); !flat }
                Key.DirectionDown -> { if (!flat && b.gain > -12.0) c.step(i, 'g', -1); !flat }
                else -> false
            } }.focusable()
    // the target is 48 dp (design .node; A11Y-02), the point in it 30 or 40 dp; a well-coloured ring keeps overlapping handles
    // apart; the selected one has a text-coloured ring
    val tgt = S.h48 * handleScale(); val th = with(d) { (tgt / 2).roundToPx() }
    Box(Modifier.offset { IntOffset(x.roundToInt() - th, y.roundToInt() - th) }.size(tgt).then(keys)
        // the drag has a TalkBack path: four actions on the handle, off with the link lost (A11Y-18)
        .semantics { contentDescription = bandName(i, b) + if (warn) ", not confirmed" else ""; selected = big; role = androidx.compose.ui.semantics.Role.Button; onClick { c.select(i); true }
            if (dragOk) customActions = handleActions(b).map { (l, prm, dir) -> CustomAccessibilityAction(l) { c.step(i, prm, dir); true } } },
        contentAlignment = Alignment.Center) {
        // an off band: a solid muted band colour, no alpha (COL-33); the ring is a border, not a padding (SPACE-01)
        Box(Modifier.size(sz).clip(CircleShape).background(if (b.on) p.bands[i % 8] else p.bandMuted(i)).border(if (big) S.tight else 2.dp, if (big) p.text1 else p.well, CircleShape),
            contentAlignment = Alignment.Center) { Txt("${i + 1}", if (big) T.bodyStrong else T.capStrong, if (b.on) p.onBand else p.text1) }
    }
    // an unconfirmed band has the caution triangle on its handle, not a colour alone (COL-24)
    // above the handle, or under it near the top: it never covers the band number (review 2026-12-12)
    if (warn) { val tri = with(d) { 20.dp.roundToPx() }; val gap = with(d) { 2.dp.roundToPx() }
        val ty = if (y.roundToInt() - half - gap - tri >= -with(d) { ptop.roundToPx() }) y.roundToInt() - half - gap - tri else y.roundToInt() + half + gap
        Box(Modifier.offset { IntOffset(x.roundToInt() - tri / 2, ty) }.size(20.dp).clip(CircleShape).background(p.well), contentAlignment = Alignment.Center) { Icon(Ic.caution, p.caution, 20.dp) } }
}

/** Takes every change of the touch until the last finger is up, so no parent sees a drag (no scroll; owner 2026-12-14). */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.swallowAll() {
    while (true) { val ev = awaitPointerEvent(); ev.changes.forEach { it.consume() }; if (ev.changes.none { it.pressed }) return }
}

/** The gain at [fy] (0 at +12 dB, 1 at −12 dB): the inverse of [yOf]. */
private fun gainAt(fy: Float) = (0.5 - fy) * 24

/** "Bypass: the equalizer is off" or "B: name", with the way back (A/B, J3). */
@Composable
private fun NotEditing(c: Controller, s: UiState, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Txt(if (s.ab == Ab.BYPASS) "Bypass: the equalizer is off" else "B: ${s.presetB?.name?.takeIf { it.isNotBlank() } ?: "this preset"}", T.head, modifier = Modifier.weight(1f))
        Pill("Back to A") { c.setAb(Ab.A) }
    }
}

/**
 * The bands area up to font size 1.3 (owner 2026-12-14: the graph takes the room): 2 rows (DESIGN.md 10.29.5). Row 1: the band
 * chips in one row that scrolls sideways, Undo of band edits, Band on, the filter type (a pop-up button) and Delete (a trash
 * icon button). Row 2: the Frequency, Gain and Width tiles and Fine.
 */
@Composable
private fun BandsCompact(c: Controller, s: UiState, editing: Boolean, dragging: Boolean) {
    val row1 = S.h48; val row2 = S.h48 + S.related
    if (!editing) { NotEditing(c, s, Modifier.height(row1 + S.related + row2)); return }
    val edit = s.editBands
    val held = LocalHold.current != null
    val canAdd = c.canAddBand(s)
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // the selected band stays in view; the list moves only when it is not (second review T2-10), and never during a drag:
    // nothing moves under the finger (owner 2026-12-14)
    LaunchedEffect(s.sel, edit.size, dragging) { if (!dragging && s.sel in edit.indices && list.layoutInfo.visibleItemsInfo.none { it.index == s.sel && it.offset >= 0 &&
        it.offset + it.size <= list.layoutInfo.viewportEndOffset }) list.glideTo(s.sel, s.reducedMotion) }
    val b = edit.getOrNull(s.sel)
    val chipW = bandChipWidth()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(S.related)) {
        Row(Modifier.fillMaxWidth().heightIn(min = row1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
            // one row of chips that scrolls sideways; each chip has one width, so no chip moves when a value changes, and the row
            // shows whole chips only: no chip is cut at the edge (LAYOUT-06)
            BoxWithConstraints(Modifier.weight(1f)) {
                val n = ((maxWidth + S.related) / (chipW + S.related)).toInt().coerceAtLeast(1)
                androidx.compose.foundation.lazy.LazyRow(Modifier.width((chipW + S.related) * n - S.related).height(S.h48), list, horizontalArrangement = Arrangement.spacedBy(S.related)) {
                    // the key is the band number: a chip is "Band n" in the frequency order, the same as its handle (PLAT-16)
                    itemsIndexed(edit, key = { i, _ -> "band$i" }) { i, bb -> BandChip(c, s, i, bb, held, Modifier.width(chipW).height(S.h48)) }
                    // Add band ends the list, as the next chip; off when the sound chip is full, said in its spoken name
                    if (edit.isNotEmpty()) item(key = "add") { AddChip("Add band", canAdd, Modifier.width(chipW).height(S.h48), offReason = CHIP_FULL) { c.addBand() } }
                }
            }
            BandControls(c, s, b)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = row2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
            // no bands: the way out, with a labelled button (STATE-16); not primary: Save is the one primary on EQ (TELL-37)
            if (b == null) { Txt("No bands. Add the first band.", T.head); Pill("Add band", primary = false, enabled = canAdd) { c.addBand() }; return@Row }
            BandTiles(c, s, b, compact = true)
        }
    }
}

/**
 * Undo of band edits (its room kept, NAV-43), Band on (a switch), the filter type (a pop-up button) and Delete (a trash icon
 * button named "Delete band"), for the selected band.
 */
@Composable
private fun BandControls(c: Controller, s: UiState, b: Band?) {
    // the room of Undo is kept (a twin with no text in the tree), so nothing moves when it comes (NAV-43)
    Box { Txt("Undo", T.capMedium.trim(), Color.Transparent, maxLines = 1, modifier = Modifier.clearAndSetSemantics {}.padding(horizontal = S.tight).widthIn(min = S.h48))
        if (s.undoCount > 0) LinkBtn("Undo", lineHeight = S.h48, modifier = Modifier.semantics { contentDescription = "Undo band edit" }) { c.undoBand() } }
    if (b == null) return
    // the band switch says what it is, not only its state (audit T9); the word keeps its width (review 2026-12-13)
    Toggle(b.on, "Band ${s.sel + 1} on", if (b.on) "Band on" else "Band off", alt = if (b.on) "Band off" else "Band on") { c.toggleBand(s.sel) }
    val types = BandType.entries.map { it.label }
    PopupButton("Filter type of band ${s.sel + 1}", types, b.type.ordinal, { c.setType(s.sel, BandType.entries[it]) }, Modifier.width(popupWidth(types)))
    Spacer(Modifier.width(S.related))
    RoundBtn(Ic.trash, "Delete band") { c.deleteBand(s.sel) }
}

/** The width of a pop-up button that holds the longest of [labels]: it keeps one width, so nothing beside it moves (NAV-43). */
@Composable
fun popupWidth(labels: List<String>): androidx.compose.ui.unit.Dp {
    val m = androidx.compose.ui.text.rememberTextMeasurer(); val d = LocalDensity.current
    val w = remember(labels, d.fontScale, d.density) { labels.maxOf { m.measure(it, T.labelMedium).size.width } }
    return with(d) { w.toDp() } + S.group + S.inset + S.related + 20.dp + 2.dp
}

/** The value tiles of the selected band and Fine (both bands areas). */
@Composable
private fun androidx.compose.foundation.layout.RowScope.BandTiles(c: Controller, s: UiState, b: Band, compact: Boolean) {
    // Notch and Low cut have no gain: "—", not the old value (audit T6)
    val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
    val (fv, fu) = hzParts(b.freq)
    // at a very large font size the three tiles keep a width that holds their values; Fine goes to the next line
    val tileM = Modifier.weight(1f).widthIn(min = if (fsk() > 1.5f) 230.dp else 0.dp)
    // the same frequency rule as the chips and the dialog (DATA-03, DATA-05)
    ValueTile("Frequency", fv, fu, true, null, { c.step(s.sel, 'f', -1) }, { c.step(s.sel, 'f', 1) }, tileM,
        "Lower frequency", "Higher frequency", b.freq > 20.0, b.freq < 20_000.0, onEdit = { c.dialog(com.soundstage.dsp.state.Dialog.Number('f', s.sel)) }, compact = compact)
    ValueTile("Gain", if (flat) "—" else signed(b.gain, 1), if (flat) "" else "dB", !flat, null, { c.step(s.sel, 'g', -1) }, { c.step(s.sel, 'g', 1) }, tileM,
        "Less gain", "More gain", b.gain > -12.0, b.gain < 12.0, onEdit = if (flat) null else ({ c.dialog(com.soundstage.dsp.state.Dialog.Number('g', s.sel)) }), compact = compact)
    // the slope is inferred from the service (C32107_DSP.md): the label says "estimate", not a symbol (DATA-09);
    // "Width (Q)": the plain word first, the short name once (COPY-02, COPY-44)
    val lowCut = b.type == BandType.LOW_CUT
    ValueTile(if (lowCut) "Slope (estimate)" else WIDTH_Q, if (lowCut) "24" else num(b.q, 2).let { if (it.endsWith("0")) it.dropLast(1) else it },
        if (lowCut) "dB/oct" else "", !lowCut, null, { c.step(s.sel, 'q', -1) }, { c.step(s.sel, 'q', 1) }, tileM,
        "Wider", "Narrower", b.q > 0.7, b.q < 100.0, onEdit = if (lowCut) null else ({ c.dialog(com.soundstage.dsp.state.Dialog.Number('q', s.sel)) }), compact = compact)
    Box(Modifier.align(Alignment.CenterVertically)) { Toggle(s.fine, "Fine steps", "Fine") { c.setFine(it) } }
}

/** One width for every band chip: room for "20.00k" and "−12.0" at the current font size, so no chip moves when a value changes. */
@Composable
private fun bandChipWidth(): androidx.compose.ui.unit.Dp {
    val m = androidx.compose.ui.text.rememberTextMeasurer(); val d = LocalDensity.current
    val roomy = fsk() <= 1f
    val text = remember(d.fontScale, d.density) { m.measure("20.00k", T.bodyMedium.num()).size.width + m.measure("−12.0", T.body.num()).size.width }
    return with(d) { text.toDp() } + 24.dp * fsk() + (if (roomy) S.inset else S.related) * 2 + (if (roomy) S.related else S.tight) * 3 + S.tight
}

/** A band chip: the number on its band colour, the frequency and the gain (or "Off"); the caution triangle when not confirmed. */
@Composable
private fun BandChip(c: Controller, s: UiState, i: Int, b: Band, held: Boolean, modifier: Modifier) {
    val p = LocalPal.current
    val warn = s.unconfKey(i) in s.unconfirmed
    // a 1 px edge and no fill at rest, the fill only on the selected chip (COMP-43, COMP-32); the hover and pressed steps from
    // the page or from the selected fill (COL-05); the focus ring (A11Y-03)
    Bordered(i == s.sel, modifier.tap(ground = if (i == s.sel) Ground.RAISED else Ground.PAGE) { c.select(i) }
        .semantics { contentDescription = bandName(i, b) + if (warn) ", not confirmed" else ""; selected = i == s.sel }) {
        // a larger font size takes the inset and the gap down one step, so the frequency and the gain both fit (DATA-45)
        val roomy = fsk() <= 1f
        Row(Modifier.fillMaxSize().padding(horizontal = if (roomy) S.inset else S.related), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (roomy) S.related else S.tight)) {
            // the number links the chip to its handle in the graph, not the colour alone (audit T10), in the caption size
            // (TYPE-02); an off band on a solid muted colour (COL-33)
            Box(Modifier.size(24.dp * fsk()).clip(CircleShape).background(if (b.on) p.bands[i % 8] else p.bandMuted(i)), contentAlignment = Alignment.Center) {
                Txt("${i + 1}", T.capStrong, if (b.on) p.onBand else p.text1, maxLines = 1) }
            // whole Hz below 10 kHz, kHz with 2 decimals above (DATA-05); never cut (DATA-45); the gain always with one decimal
            // (DATA-03); Notch and Low cut show no gain (the tile names the type); held values (link lost) are muted (DATA-18)
            Txt(chipHz(b.freq), T.bodyMedium.num(), if (b.on && !held) p.text1 else p.muted, cut = false)
            Spacer(Modifier.weight(1f))
            val flatB = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
            Txt(if (!b.on) "Off" else if (flatB) "" else signed(b.gain, 1), T.body.num(), if (held) p.muted else p.text2, cut = false)
        }
        // after the value, in the corner, under the text line (design .bchip .cw); 20 dp, the smallest Android icon size
        // (ICON-06); 4 dp down, so the drawn triangle ends on the chip edge and keeps a 4 dp gap under the digits
        if (warn) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) { Icon(Ic.chipCaution, p.caution, 20.dp, Modifier.offset(x = (-6).dp, y = 4.dp)) }
    }
}

/** The bands area from font size 1.3, where the page scrolls: the chips in a grid of 2 columns (1 from 1.5) and the inspector beside it. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BandsLarge(c: Controller, s: UiState, editing: Boolean, dragging: Boolean) {
    if (!editing) { NotEditing(c, s, Modifier); return }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(S.section)) {
        val edit = s.editBands
        val grid = rememberLazyGridState()
        val held = LocalHold.current != null
        val cols = if (fsk() > 1.5f) 1 else 2
        val canAdd = c.canAddBand(s)
        // an app-made scroll glides in 250 ms, at once with reduced motion (MOT-30); never during a drag
        LaunchedEffect(s.sel, edit.size, dragging) { if (!dragging && s.sel in edit.indices && grid.layoutInfo.visibleItemsInfo.none { it.index == s.sel && it.offset.y >= 0 &&
            it.offset.y + it.size.height <= grid.layoutInfo.viewportEndOffset }) grid.glideTo(s.sel, cols, s.reducedMotion) }
        LazyVerticalGrid(GridCells.Fixed(cols), Modifier.width(W.narrow).height((S.h48 * 2 + S.related) * fsk()), grid, verticalArrangement = Arrangement.spacedBy(S.related), horizontalArrangement = Arrangement.spacedBy(S.related)) {
            itemsIndexed(edit, key = { i, _ -> "band$i" }) { i, b -> BandChip(c, s, i, b, held, Modifier.height(S.h48 * fsk())) }
            if (edit.isNotEmpty()) item(key = "add") { AddChip("Add band", canAdd, Modifier.height(S.h48 * fsk()), offReason = CHIP_FULL) { c.addBand() } }
        }
        // the controls row and the tile row are two groups: 16 dp apart (SPACE-03)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.group)) {
            val b = edit.getOrNull(s.sel)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                if (b == null) { Txt("No bands. Add the first band.", T.head); Pill("Add band", primary = false, enabled = canAdd) { c.addBand() } }
                else BandControls(c, s, b)
            }
            if (b != null) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.related), verticalArrangement = Arrangement.spacedBy(S.related)) {
                BandTiles(c, s, b, compact = false)
            }
        }
    }
}

/** The caution of a capture, the chip limit or a high-pass: the text wraps between words in the room its buttons leave (head unit 2026-12-14). */
const val CAPTURE_OFF = "Media capture not allowed"

/** The sound of the spectrum and the measurement stays on the head unit: said at each choice that opens it (COPY-61). */
const val ANALYSED_HERE = "The sound is analysed on this head unit. Nothing is recorded or sent."

/** The spectrum in its own layer: only this layer redraws at the data rate; the EQ curve for "after EQ" is cached. */
@Composable
private fun SpectrumLayer(c: Controller, bands: List<Band>, chipBells: Pair<List<com.soundstage.dsp.dsp.ChipBell>, Double?>?) {
    val p = LocalPal.current
    val frame by c.frame.collectAsState()
    val fr = frame ?: return
    // "after EQ" adds what the chip runs: the 1 dB bells when exact filters are off (audit T13)
    val eqAtBins = remember(bands, chipBells, fr.freqs.size) { DoubleArray(fr.freqs.size) { k -> chipBells?.let { (b, lc) -> Eq.chipCurveDb(b, lc, fr.freqs[k]) } ?: Eq.curveDb(bands, fr.freqs[k]) } }
    // no new frame for 1 s: the last one stays, faded over 200 ms (at once with reduced motion), with "No sound" (MOT-15)
    val st = c.state.collectAsState().value
    val fade by androidx.compose.animation.core.animateFloatAsState(if (st.spectrumIdle) 0.35f else 1f,
        if (st.reducedMotion) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(Motion.fade, easing = Motion.easeOut), label = "stale")
    // named with its content: the source and the loudest band (A11Y-18)
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade }.semantics { contentDescription = spectrumSummary(fr, st.spectrumIdle) }) { spectrum(fr, eqAtBins, p) }
}

private fun DrawScope.chipCurve(bells: List<com.soundstage.dsp.dsp.ChipBell>, lowCut: Double?, color: Color) {
    val path = Path()
    PTS.forEachIndexed { i, f -> val x = xOf(f) * size.width; val y = yOf(Eq.chipCurveDb(bells, lowCut, f)).coerceIn(-0.2f, 1.2f) * size.height
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    // solid, thinner than Total, in text 3, with its direct label (DATA-29; design .l-chip 1.5 dp)
    drawPath(path, color, style = Stroke(1.5.dp.toPx()))
}

/** The road-noise shelf to draw on the EQ graph, or null: road noise adds 0.5 dB or more, it is on the chip, no bypass (10.35). */
fun roadLine(s: UiState): Band? = if (s.ab == Ab.BYPASS || s.dynamicDropped) null else s.fx.roadBand()

/** The road-noise shelf in words for the graph's summary (A11Y-18): " Road noise adds +4.0 dB below 120 Hz at 62 km/h." */
fun roadSummary(b: Band?, kmh: Double?): String = if (b == null) "" else " Road noise adds ${sgn(b.gain)}\u00A0dB below 120\u00A0Hz" + (kmh?.let { " at ${it.roundToInt()}\u00A0km/h" } ?: "") + "."

/** The road-noise label: the gain and the range, in the words of the design ("Road noise +4.0 dB below 120 Hz"). */
fun roadLabel(b: Band) = "Road noise ${sgn(b.gain)}\u00A0dB below 120\u00A0Hz"

/** The road-noise shelf from 0 dB, a fine dashed line (1.5 dp, dashes 3 and 3) where it adds 0.1 dB or more (10.35). */
private fun DrawScope.roadCurve(b: Band, color: Color) {
    val path = Path(); var started = false
    PTS.forEach { f -> val g = Eq.bandDb(b, f); if (g < 0.1) return@forEach
        val x = xOf(f) * size.width; val y = yOf(g).coerceIn(-0.2f, 1.2f) * size.height
        if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y) }
    drawPath(path, color, style = Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))))
}

/** The road-noise label under the +12 dB line at the left, with a short dashed sample; not spoken (the curve summary says it). */
@Composable
private fun RoadLabel(b: Band, hPx: Float) {
    val p = LocalPal.current; val d = LocalDensity.current
    val y = (yOf(12.0) * hPx + with(d) { 4.dp.toPx() }).roundToInt()
    Row(Modifier.offset { IntOffset(with(d) { S.related.roundToPx() }, y) }.clip(RoundedCornerShape(Rad.r1)).background(p.well).padding(horizontal = S.tight).clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
        Canvas(Modifier.size(24.dp, 8.dp)) { drawLine(p.text2, androidx.compose.ui.geometry.Offset(0f, size.height / 2), androidx.compose.ui.geometry.Offset(size.width, size.height / 2), 1.5.dp.toPx(),
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))) }
        Txt(roadLabel(b), T.cap.num(), p.text2, maxLines = 1)
    }
}

private fun DrawScope.grid(p: Pal) {
    listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0).forEach { f ->
        val x = xOf(f) * size.width; drawLine(p.grid, Offset(x, 0f), Offset(x, size.height), 1f) }
    listOf(12.0, 6.0, 0.0, -6.0, -12.0).forEach { db ->
        val y = yOf(db) * size.height; drawLine(if (db == 0.0) p.gridZero else p.grid, Offset(0f, y), Offset(size.width, y), 1f) }
}

private fun DrawScope.curve(bands: List<Band>, color: Color) {
    val path = Path()
    PTS.forEachIndexed { i, f -> val x = xOf(f) * size.width; val y = yOf(Eq.curveDb(bands, f)).coerceIn(-0.2f, 1.2f) * size.height
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    drawPath(path, color, style = Stroke(3.dp.toPx()))
}

private fun DrawScope.bandLine(b: Band, color: Color) {
    val path = Path()
    PTS.forEachIndexed { i, f -> val x = xOf(f) * size.width; val y = yOf(Eq.bandDb(b, f)).coerceIn(-0.2f, 1.2f) * size.height
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    drawPath(path, color.copy(alpha = 0.8f), style = Stroke(2.dp.toPx()))          // lines at least 2 dp (DATA-28)
}

private fun DrawScope.bandFill(b: Band, color: Color) {
    val path = Path(); val zero = yOf(0.0) * size.height
    path.moveTo(0f, zero)
    PTS.forEach { f -> path.lineTo(xOf(f) * size.width, yOf(Eq.bandDb(b, f)).coerceIn(-0.2f, 1.2f) * size.height) }
    path.lineTo(size.width, zero); path.close()
    drawPath(path, color.copy(alpha = 0.18f))
}

/** Spectrum at the data rate. Media "after EQ" adds the curve on the chip (the capture is before the chip). */
private fun DrawScope.spectrum(fr: com.soundstage.dsp.audio.SpectrumFrame, eqAtBins: DoubleArray, p: Pal) {
    // the spectrum box is the +15 to −15 dB box (the plot and 1/8 of it above and under, as the design): 0 dBFS at +12 dB
    val h15 = size.height * 1.25f; val top15 = -size.height * 0.125f; val bottom = top15 + h15
    val yy = { db: Double -> (top15 + (40 + (-db.coerceIn(-90.0, 0.0) / 84) * 360) / 400 * h15).toFloat() }
    val addEq = fr.source == SpectrumKind.MEDIA
    if (fr.source == SpectrumKind.CHIP) {
        val fc = fr.freqs
        fc.indices.forEach { i ->
            val lo = if (i == 0) 20.0 else kotlin.math.sqrt(fc[i - 1] * fc[i]); val hi = if (i == fc.size - 1) 20_000.0 else kotlin.math.sqrt(fc[i] * fc[i + 1])
            val top = yy(fr.db[i].toDouble())
            drawRect(p.specTop, Offset(xOf(lo) * size.width + 3, top), androidx.compose.ui.geometry.Size((xOf(hi) - xOf(lo)) * size.width - 6, bottom - top))
        }
        return
    }
    val path = Path(); val line = Path()
    fr.freqs.forEachIndexed { i, f ->
        val db = fr.db[i] + if (addEq && i < eqAtBins.size) eqAtBins[i] else 0.0
        val x = xOf(f) * size.width; val y = yy(db)
        if (i == 0) { path.moveTo(x, bottom); path.lineTo(x, y); line.moveTo(x, y) } else { path.lineTo(x, y); line.lineTo(x, y) }
    }
    path.lineTo(size.width, bottom); path.close()
    drawPath(path, Brush.verticalGradient(oklabStops(p.specTop, p.specBottom)))         // a mid stop in OKLab (COL-10)
    drawPath(line, p.specEdge.copy(alpha = 0.9f), style = Stroke(2.dp.toPx()))          // lines at least 2 dp (DATA-28)
}

/** "Band 3, Bell, 1059 Hz, −2.0 dB" (A11Y-18): the spoken name of a band, the same on the handle and the chip (A11Y-30). */
fun bandName(i: Int, b: Band): String {
    val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
    return "Band ${i + 1}, ${b.type.label}, ${fmtHz(b.freq)}" + (if (flat) "" else ", ${db(b.gain)}") + if (!b.on) ", off" else ""
}

/** The equalizer curve in words: the band count, the range of the curve, and each band (A11Y-18, DATA-32). */
fun curveSummary(bands: List<Band>): String {
    if (bands.isEmpty()) return "Equalizer curve, flat: no bands"
    val g = PTS.map { Eq.curveDb(bands, it) }
    return "Equalizer curve, ${bands.size} ${if (bands.size == 1) "band" else "bands"}, from ${sgn(g.min())} to ${db(g.max())}. " +
        bands.mapIndexed { i, b -> bandName(i, b) }.joinToString(". ")
}

/** The spectrum in words: the source and where it is loudest (A11Y-18). */
fun spectrumSummary(fr: com.soundstage.dsp.audio.SpectrumFrame, stale: Boolean): String {
    val src = when (fr.source) { SpectrumKind.MEDIA -> "media"; SpectrumKind.MIC -> "microphone"; else -> "sound chip" }
    val top = fr.db.indices.maxByOrNull { fr.db[it] } ?: return "Spectrum, $src: no data"
    return "Spectrum, $src" + (if (stale) ", no new sound" else "") + ": loudest at ${fmtHz(fr.freqs[top])}, ${num(fr.db[top].toDouble(), 0)}\u00A0dB"
}

/**
 * The actions of a band handle, for a screen reader or a switch (A11Y-18): label, parameter ('f' or 'g') and direction.
 * No gain actions for Low cut and Notch (no gain), none past a limit.
 */
fun handleActions(b: Band): List<Triple<String, Char, Int>> {
    val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
    return listOfNotNull(
        if (b.freq < 20_000.0) Triple("Higher frequency", 'f', 1) else null, if (b.freq > 20.0) Triple("Lower frequency", 'f', -1) else null,
        if (!flat && b.gain < 12.0) Triple("More gain", 'g', 1) else null, if (!flat && b.gain > -12.0) Triple("Less gain", 'g', -1) else null)
}


/** The spectrum sources: every source is offered (DESIGN.md 10.29: no Basic view). */
@Suppress("UNUSED_PARAMETER")
fun spectrumKinds(s: UiState): List<SpectrumKind> = listOf(SpectrumKind.OFF, SpectrumKind.MEDIA, SpectrumKind.MIC, SpectrumKind.CHIP)
val SPEC_LABEL = mapOf(SpectrumKind.OFF to "Off", SpectrumKind.MEDIA to "Media", SpectrumKind.MIC to "Microphone", SpectrumKind.CHIP to "Sound chip")
const val WIDTH_Q = "Width (Q)"
/** Why Add band is off: said in its spoken name (COMP-06). */
const val CHIP_FULL = "the sound chip is full"
const val CHIP_STEPS = "Steps of 1\u00A0dB: the head unit limits the equalizer."
const val CHIP_DETAILS = "The head unit refused direct access to the sound chip, so exact filters are off. Bands use the head-unit equalizer: bells only, a shelf as two bells."
const val TYPE_TIP = "Bell changes the sound near one frequency; a shelf changes all the sound below (low) or above (high) it. A higher width number (Q) makes a narrower band."
const val LOUD_TIP = "Loudness adds bass and treble at low volume. Sound chip: the head unit does it; App: this app does it, with the amount below."

/**
 * The direct labels "Total" and "Sound chip" at the right end of their curves (y at 19 kHz), on a plate of the well colour,
 * kept at least 26 dp apart (DATA-22, DATA-29). Not read by a screen reader: the curve has its own spoken summary.
 */
@Composable
private fun DirectLabels(bands: List<Band>, chip: Pair<List<com.soundstage.dsp.dsp.ChipBell>, Double?>?, hPx: Float) {
    val p = LocalPal.current; val d = LocalDensity.current
    val gap = with(d) { 26.dp.toPx() }
    val yTot = (yOf(Eq.curveDb(bands, 19_000.0)).coerceIn(0.04f, 0.96f)) * hPx
    val yChip0 = chip?.let { (b, lc) -> yOf(Eq.chipCurveDb(b, lc, 19_000.0)).coerceIn(0.04f, 0.96f) * hPx }
    val yChip = yChip0?.let { y -> if (kotlin.math.abs(y - yTot) >= gap) y else if (y >= yTot) minOf(hPx * 0.96f, yTot + gap) else maxOf(hPx * 0.04f, yTot - gap) }
    @Composable fun label(t: String, y: Float, color: Color, style: androidx.compose.ui.text.TextStyle) {
        var h by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
            Txt(t, style, color, maxLines = 1, modifier = Modifier.onSizeChanged { h = it.height }.offset { IntOffset(-with(d) { S.related.roundToPx() }, (y - h / 2f).roundToInt().coerceIn(0, (hPx - h).roundToInt().coerceAtLeast(0))) }
                .clip(RoundedCornerShape(Rad.r1)).background(p.well).padding(horizontal = S.tight).clearAndSetSemantics {})
        }
    }
    label("Total", yTot, p.text1, T.capMedium)
    if (yChip != null) label("Sound chip", yChip, p.text2, T.cap)
}


/** A caution and its actions on one line: the buttons keep their width and the text wraps between words in the room they
 *  leave, so it fits the row at the top of the graph at font size 1.25 (head unit 2026-12-14: one word per line). */
@Composable
private fun CautionAction(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
            Icon(icon, p.caution, 20.dp); Txt(sentence(text), T.capMedium, p.text1) }
        actions()
    }
}
