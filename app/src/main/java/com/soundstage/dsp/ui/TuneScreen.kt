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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.soundstage.dsp.audio.SpectrumKind
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.Eq
import com.soundstage.dsp.state.Ab
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.UiState
import kotlin.math.abs
import kotlin.math.log10
import androidx.compose.foundation.gestures.animateScrollBy
import kotlin.math.pow
import kotlin.math.roundToInt

private fun xOf(f: Double) = (log10(f / 20) / 3).toFloat()          // 0..1 over 20 Hz–20 kHz
private fun yOf(db: Double) = (0.5 - db / 30).toFloat()             // ±15 dB
/** The width the spectrum controls (Hold, Off/Media/Mic/Chip) take at the top right of the well: the cautions keep clear of it. */
private val SPECTRUM_CONTROLS = 440.dp
private val PTS = DoubleArray(281) { 20 * 1000.0.pow(it / 280.0) }

/** kHz with 3 significant figures (1059 Hz → "1.06"), so each stepper press shows a new number (audit T5). */
private fun kilo(f: Double): String {
    val k = f / 1000
    val t = "%.${if (k < 10) 2 else if (k < 100) 1 else 0}f".format(java.util.Locale.ROOT, k)
    return if ('.' in t) t.trimEnd('0').trimEnd('.') else t
}
/** Rounded, never cut (602.9 → "603 Hz"); a kHz value that was rounded says "about" (DATA-05). */
fun fmtHz(f: Double): String { if (f < 1000) return "${f.roundToInt()}\u00A0Hz"
    val k = kilo(f); return (if (abs(k.toDouble() * 1000 - f) >= 0.5) "about " else "") + k + "\u00A0kHz" }

/** Scrolls a grid of [cols] columns so item [i] is in view: 250 ms ease-in-out, or at once with reduced motion (MOT-30). */
suspend fun androidx.compose.foundation.lazy.grid.LazyGridState.glideTo(i: Int, cols: Int, reduced: Boolean) {
    val first = layoutInfo.visibleItemsInfo.firstOrNull()
    if (reduced || first == null) { scrollToItem(i); return }
    val step = first.size.height + layoutInfo.mainAxisItemSpacing
    val target = (i / cols) * step; val now = (firstVisibleItemIndex / cols) * step + firstVisibleItemScrollOffset
    animateScrollBy((target - now).toFloat(), androidx.compose.animation.core.tween(Motion.scroll, easing = androidx.compose.animation.core.FastOutSlowInEasing))
}
fun fmtF(f: Double) = if (f >= 1000) kilo(f) + "k" else "${f.roundToInt()}"
fun sgn(v: Double, d: Int = 1) = (if (v > 0) "+" else if (v < 0) "−" else "") + "%.${d}f".format(kotlin.math.abs(v))

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.TuneScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    val bands = s.shownBands
    val editing = s.ab == Ab.A || (s.ab == Ab.B && s.presetB == null)
    val chipBells = remember(bands, s.exact, s.chipWritable) { if (!s.exact || !s.chipWritable) Eq.toChipBells(bands) to Eq.lowCut(bands) else null }
    // the dashed chip curve and its label only on A, and only when it differs from the curve (second review T2-7)
    val showDashed = editing && chipBells != null && s.chipError > 0.05
    // no drag while the link is lost or the car moves (DATA-07, PLAT-30)
    val dragOk = editing && LocalHold.current == null
    // ---- graph well
    // the value labels in a gutter at the left, the frequency labels in one caption line under the well
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(start = S.axisGutter * fsk(), bottom = S.s6 * fsk())) {
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        val edit by rememberUpdatedState(s.editBands)
        val grab = with(LocalDensity.current) { 32.dp.toPx() }
        fun shownY(b: Band) = yOf(if (b.type == BandType.LOW_CUT || b.type == BandType.NOTCH) 0.0 else b.gain) * hPx
        Box(Modifier.fillMaxSize().well()
            // one handler for touch and drag: a touch on (or near) a band point selects it and drags it
            .pointerInput(dragOk, wPx, hPx) {
                if (!dragOk) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val o = down.position
                    var cur = edit.indices.minByOrNull { i -> val dx = xOf(edit[i].freq) * wPx - o.x; val dy = shownY(edit[i]) - o.y; dx * dx + dy * dy }
                        ?.takeIf { i -> val dx = xOf(edit[i].freq) * wPx - o.x; val dy = shownY(edit[i]) - o.y; dx * dx + dy * dy < grab * grab } ?: return@awaitEachGesture
                    down.consume()
                    // the point keeps its offset from the finger, and moves only after the touch slop (MOT-27); a touch selects
                    // on release when no drag starts, never on touch-down (A11Y-24); a drag selects the band it moves
                    val b0 = edit[cur]; val gx = xOf(b0.freq) * wPx - o.x; val gy = shownY(b0) - o.y
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        if (!ch.pressed) { ch.consume(); c.select(cur); return@awaitEachGesture }
                        if ((ch.position - o).getDistance() > slop) break
                    }
                    c.select(cur)
                    drag(down.id) { change ->
                        change.consume()
                        val b = edit.getOrNull(cur) ?: return@drag
                        val fx = ((change.position.x + gx) / wPx).coerceIn(0f, 1f); val fy = ((change.position.y + gy) / hPx).coerceIn(0f, 1f)
                        val step = if (s.exact && s.chipWritable) 10.0 else 1.0
                        val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
                        cur = c.updateBand(cur, b.copy(freq = (20 * 1000.0.pow(fx.toDouble())).roundToInt().toDouble(),
                            gain = if (flat) b.gain else ((0.5 - fy) * 30 * step).roundToInt() / step), resort = false)
                    }
                    c.sortBands()
                }
            }) {
            Canvas(Modifier.fillMaxSize()) { grid(p) }
            SpectrumLayer(c, bands, chipBells)
            // the curve is named with its content and range, band by band (A11Y-18, DATA-32)
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = curveSummary(bands) }) {
                if (editing) bands.forEachIndexed { i, b -> if (b.on) bandFill(b, p.bands[i % 8]) }
                if (editing) bands.forEachIndexed { i, b -> if (b.on) bandLine(b, p.bands[i % 8]) }
                if (showDashed) chipBells?.let { (bells, lc) -> chipCurve(bells, lc, p.text2) }
                curve(bands, p.text1)
            }
            // cautions only (no legend)
            // cautions only (no legend), in order of what the owner can act on; at most two lines, then "and N more", so
            // they never cover the graph (second review T2-11)
            val notes = ArrayList<@Composable () -> Unit>()
            val unconfHere = s.editBands.indices.count { s.unconfKey(it) in s.unconfirmed }
            // a caution and its button: the button keeps its width, the caution wraps (A11Y-13)
            // writes the head unit did not echo: one line with the way to send them again (audit T4)
            if (editing && unconfHere > 0) notes += { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s3)) {
                Box(Modifier.weight(1f, false)) { Status(Mark.CAUTION, if (unconfHere == 1) "1 band not confirmed by the head unit" else "$unconfHere bands not confirmed by the head unit") }; Pill("Send again") { c.resendUnconfirmed() } } }
            // no consent yet (or refused, or stopped): say so at the spectrum, with the way to give it
            if (s.spectrum == SpectrumKind.MEDIA && !s.captureAllowed) notes += { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s3)) {
                Box(Modifier.weight(1f, false)) { Status(Mark.CAUTION, "Media spectrum needs the capture consent") }; Pill("Allow capture") { host.askCapture() } } }
            if (s.chipError > 1) notes += { Status(Mark.CAUTION, "The head unit rounds this EQ by up to %.1f\u00A0dB".format(s.chipError)) }
            if (!s.chipWritable && s.exact) notes += { Status(Mark.CAUTION, "Exact filters are off: the head unit refused direct access to the sound chip. 1\u00A0dB steps.") }
            if (s.dynamicDropped) notes += { Status(Mark.CAUTION, "Loudness or road-noise bands left out: 16 bands are in use. Delete a band.") }
            s.spectrumNote?.let { n -> notes += { Status(Mark.CAUTION, n) } }
            if (s.spectrum == SpectrumKind.MIC && s.micRefusals > 0) notes += { MicRefused(c, s, host) }
            // a Low cut below the Speakers high-pass does nothing: the higher one is sent (audit T6); the bank's own high-pass
            val lc = Eq.lowCut(s.editBands); val hp = if (!s.linked && s.rear) s.speakers.hpfRear else s.speakers.hpfFront
            if (editing && lc != null && hp > lc) notes += { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s3)) {
                Box(Modifier.weight(1f, false)) { Status(Mark.CAUTION, "The Speakers high-pass ($hp\u00A0Hz) is higher than the Low cut") }; Pill("Open Speakers") { c.go(com.soundstage.dsp.state.Screen.SPEAKERS); c.setTab(com.soundstage.dsp.state.Screen.SPEAKERS, 1) } } }
            // no frame for 1 s: the trace is cleared, never left frozen (audit T1)
            // "No sound" only for Media and Mic; the chip sends data or not (DATA-11)
            if (s.spectrumIdle && s.spectrumNote == null && s.spectrum != SpectrumKind.OFF)
                notes += { Status(Mark.NONE, when (s.spectrum) { SpectrumKind.MEDIA -> "No sound, or the app that plays blocks capture."; SpectrumKind.CHIP -> "The sound chip sends no data."; else -> "No sound" }) }
            // the cautions sit on an opaque plate, never on the spectrum or band fills (SURF-24)
            // at a very large font size the plate goes under the spectrum controls, over the full width, and scrolls, so no
            // word breaks inside itself (A11Y-13)
            // above the band handles: a handle never hides a caution (SURF-24)
            if (notes.isNotEmpty()) Column(Modifier.zIndex(2f).then(if (large()) Modifier.padding(start = S.s3, top = S.h48 + S.s4, end = S.s3).verticalScroll(rememberScrollState())
                else Modifier.padding(start = S.s3, top = S.s2, end = SPECTRUM_CONTROLS * fsk())).clip(RoundedCornerShape(Rad.r1)).background(p.well).padding(horizontal = S.s2, vertical = S.s1),
                verticalArrangement = Arrangement.spacedBy(S.s1)) {
                notes.take(2).forEach { it() }
                if (notes.size > 2) Txt("and ${notes.size - 2} more", T.cap, p.muted)
            }
            // the chip curve is dotted, not dashed like a value line (DATA-29)
            if (showDashed) Txt("Dotted line: what the sound chip runs", T.cap, p.text2, modifier = Modifier.align(Alignment.BottomEnd).padding(S.s3).clip(RoundedCornerShape(Rad.r1)).background(p.well).padding(horizontal = S.s2, vertical = S.s1))
            // live data has a steady dot and the word (DATA-17); Media adds this EQ to the capture, and says so (DATA-08)
            LiveTag(c, s, Modifier.align(Alignment.TopEnd).padding(top = (if (s.chipWritable) S.s8 * 2 else S.s8 * 3) * fsk(), end = S.s3))
            // the source and Hold (pause) next to it; Off removes the trace (DATA-54)
            Column(Modifier.align(Alignment.TopEnd).padding(S.s2), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(S.s1)) {
            Row(horizontalArrangement = Arrangement.spacedBy(S.relatedGap), verticalAlignment = Alignment.CenterVertically) {
                if (s.spectrum != SpectrumKind.OFF) Pill(if (s.spectrumHold) "Resume" else "Hold", alt = "Resume", whileDriving = true,
                    modifier = Modifier.semantics { stateDescription = if (s.spectrumHold) "Held" else "Live" }) { c.setSpectrumHold(!s.spectrumHold) }
                Seg(listOf("Off", "Media", "Mic", "Chip"), when (s.spectrum) { SpectrumKind.OFF -> 0; SpectrumKind.MIC -> 2; SpectrumKind.CHIP -> 3; else -> 1 },
                    { val k = listOf(SpectrumKind.OFF, SpectrumKind.MEDIA, SpectrumKind.MIC, SpectrumKind.CHIP)[it]
                        // the microphone is asked for on this tap, never when the screen opens (NAV-26, A11Y-20)
                        if (k == SpectrumKind.MIC) host.askMicPermission { c.micAllowed(); c.setSpectrum(k) } else c.setSpectrum(k) },
                    disabled = if (s.chipWritable) emptySet() else setOf(3), name = "Spectrum", whileDriving = true)
            }
            // the off segment says why, under the control (COMP-06)
            if (!s.chipWritable) Txt("Chip: needs exact filters", T.cap, p.text2, maxLines = 1, modifier = Modifier.zIndex(2f).clip(RoundedCornerShape(Rad.r1)).background(p.well).padding(horizontal = S.s2, vertical = S.s1))
            }
            // band points: drawn above the curve; touches go to the handler above (no pointer input here)
            if (editing) bands.forEachIndexed { i, b ->
                val d = LocalDensity.current
                val x = xOf(b.freq) * wPx; val y = shownY(b)
                val big = i == s.sel; val sz = (if (big) 40.dp else 30.dp) * fsk()
                val warn = s.unconfKey(i) in s.unconfirmed
                val half = with(d) { (sz / 2).roundToPx() }
                // a well-coloured ring keeps overlapping handles apart; the selected one has a text-coloured ring (design .node)
                Box(Modifier.offset { IntOffset(x.roundToInt() - half, y.roundToInt() - half) }.size(sz).clip(CircleShape)
                    // an off band: a solid muted band colour, no alpha (COL-33); the ring is a border, not a padding (SPACE-01)
                    .background(if (b.on) p.bands[i % 8] else p.bandMuted(i)).border(if (big) S.s1 else 2.dp, if (big) p.text1 else p.well, CircleShape)
                    // the drag has a TalkBack path: four actions on the handle, off while driving or with the link lost (A11Y-18)
                    .semantics { contentDescription = bandName(i, b) + if (warn) ", not confirmed" else ""; selected = big; onClick { c.select(i); true }
                        if (dragOk) customActions = handleActions(b).map { (l, prm, dir) -> CustomAccessibilityAction(l) { c.step(i, prm, dir); true } } },
                    contentAlignment = Alignment.Center) {
                    Txt("${i + 1}", if (big) T.bodyStrong else T.capStrong, if (b.on) p.onBand else p.text1)
                }
                // an unconfirmed band has the caution triangle on its handle, not a colour alone (COL-24)
                if (warn) Box(Modifier.offset { IntOffset(x.roundToInt() + half - with(d) { 10.dp.roundToPx() }, y.roundToInt() - half - with(d) { 10.dp.roundToPx() }) }
                    .size(20.dp).clip(CircleShape).background(p.well), contentAlignment = Alignment.Center) { Icon(Ic.caution, p.caution, 20.dp) }
            }
        }
        // axis labels
        val d = LocalDensity.current
        val k = fsk()
        listOf(12, 6, 0, -6, -12).forEach { db ->
            // the unit on the top label (DATA-24)
            Txt(if (db == 12) "+12\u00A0dB" else if (db == 0) "0" else sgn(db.toDouble(), 0), T.cap.num().copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), p.muted, maxLines = 1,
                modifier = Modifier.width((S.axisGutter - S.s1) * k).offset { IntOffset(with(d) { -(S.axisGutter * k).roundToPx() }, (yOf(db.toDouble()) * hPx).roundToInt() - with(d) { (10.dp * k).roundToPx() }) })
        }
        // centred on the grid line; the first starts at the well edge and the last ends at it, so no label is cut (audit T7)
        val axis = listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0)
        axis.forEachIndexed { i, f ->
            val lw = with(d) { (56.dp * fsk()).roundToPx() }
            val x = (xOf(f) * wPx).roundToInt()
            val left = when (i) { 0 -> x; axis.lastIndex -> x - lw; else -> x - lw / 2 }
            Txt(if (i == 0) "20\u00A0Hz" else fmtF(f), T.cap.num().copy(textAlign = when (i) { 0 -> androidx.compose.ui.text.style.TextAlign.Start; axis.lastIndex -> androidx.compose.ui.text.style.TextAlign.End
                else -> androidx.compose.ui.text.style.TextAlign.Center }), p.muted, maxLines = 1,
                modifier = Modifier.width(56.dp * fsk()).offset { IntOffset(left, hPx.roundToInt() + with(d) { 4.dp.roundToPx() }) })
        }
    }
    Hairline()
    // ---- bands area (133 dp; taller with a larger Android font size, so the values are not cut)
    // two rows of band chips and a count under them, so a cut row never looks like a fault (audit T19)
    Row(Modifier.fillMaxWidth().heightIn(min = (S.h48 * 2 + S.s2 + S.s6) * fsk()), horizontalArrangement = Arrangement.spacedBy(S.s6)) {
        // driving: large A / B / Bypass and the preset name; editing waits for a stop (PLAT-30, PLAT-29, A11Y-36)
        if (s.moving) { DrivingPanel(c, s); return@Row }
        if (!editing) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Txt(if (s.ab == Ab.BYPASS) "Bypass: the EQ is off" else "B: ${s.presetB?.name?.takeIf { it.isNotBlank() } ?: "this preset"}", T.head, modifier = Modifier.weight(1f))
                Pill("Back to A") { c.setAb(Ab.A) }
            }
            return@Row
        }
        val edit = s.editBands
        val grid = rememberLazyGridState()
        val held = LocalHold.current?.driving == false
        // the selected band stays in view; the list moves only when it is not (second review T2-10)
        val cols = if (fsk() > 1.5f) 1 else 2
        // an app-made scroll glides in 250 ms, at once with reduced motion (MOT-30)
        LaunchedEffect(s.sel, edit.size) { if (s.sel in edit.indices && grid.layoutInfo.visibleItemsInfo.none { it.index == s.sel && it.offset.y >= 0 &&
            it.offset.y + it.size.height <= grid.layoutInfo.viewportEndOffset }) grid.glideTo(s.sel, cols, s.reducedMotion) }
        // the column grows when the count takes two lines at a large font size (A11Y-13)
        Column(Modifier.width(344.dp).heightIn(min = (S.h48 * 2 + S.s2 + S.s6) * fsk()), verticalArrangement = Arrangement.SpaceBetween) {
        LazyVerticalGrid(GridCells.Fixed(cols), /* one column at a very large font size (A11Y-13) */ Modifier.fillMaxWidth().height((S.h48 * 2 + S.s2) * fsk()), grid, verticalArrangement = Arrangement.spacedBy(S.s2), horizontalArrangement = Arrangement.spacedBy(S.s2)) {
            itemsIndexed(edit) { i, b ->
                val warn = s.unconfKey(i) in s.unconfirmed
                Bordered(i == s.sel, Modifier.height(S.h48 * fsk()).tap { c.select(i) }.semantics { contentDescription = bandName(i, b) + if (warn) ", not confirmed" else ""; selected = i == s.sel }) {
                    // a larger font size takes the inset and the gap down one step and drops a ".0" from the gain, so the frequency and
                    // the gain both fit (DATA-45)
                    val roomy = fsk() <= 1f
                    Row(Modifier.fillMaxSize().padding(horizontal = if (roomy) S.s3 else S.s2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (roomy) S.s2 else S.s1)) {
                        // the number links the chip to its handle in the graph, not the colour alone (audit T10); an
                        // unconfirmed band keeps its number and adds the triangle (second review T2-3)
                        // the triangle sits on the number as a badge, so the gain keeps its room (COL-24, T2-3)
                        Box {
                            // the number in the caption size (TYPE-02); an off band on a solid muted colour (COL-33)
                            Box(Modifier.size(24.dp * fsk()).clip(CircleShape).background(if (b.on) p.bands[i % 8] else p.bandMuted(i)), contentAlignment = Alignment.Center) {
                                Txt("${i + 1}", T.capStrong, if (b.on) p.onBand else p.text1, maxLines = 1) }
                            if (warn) Box(Modifier.offset(x = 12.dp * fsk(), y = (-8).dp).size(20.dp).clip(CircleShape).background(p.control), contentAlignment = Alignment.Center) { Icon(Ic.caution, p.caution, 20.dp) }
                        }
                        // the frequency is never cut (DATA-45, second review T2-1): it takes its full width; the gain is a
                        // whole number when it has no tenth, and Notch and Low cut show no gain (the tile names the type)
                        // held values (link lost) are muted (DATA-18)
                        Txt(fmtF(b.freq), T.bodyMedium.num(), if (b.on && !held) p.text1 else p.muted, maxLines = 1)
                        Spacer(Modifier.weight(1f))
                        val flatB = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
                        Txt(if (!b.on) "off" else if (flatB) "" else if (!roomy && b.gain % 1.0 == 0.0) sgn(b.gain, 0) else sgn(b.gain), T.body.num(), if (held) p.muted else p.text2, maxLines = 1)
                    }
                }
            }
        }
        // the count says which bands are in view, and why Add is off when the chip is full (audit T11, T19, DATA-44)
        val canAdd = c.canAddBand(s)
        val inView by remember(grid) { androidx.compose.runtime.derivedStateOf { grid.layoutInfo.visibleItemsInfo.filter { it.offset.y >= 0 && it.offset.y + it.size.height <= grid.layoutInfo.viewportEndOffset + 1 }.map { it.index } } }
        val shown = if (inView.isEmpty() || inView.size >= edit.size) null else "${inView.min() + 1}–${inView.max() + 1}"
        val count = when { shown != null -> "Bands $shown of ${edit.size}"; edit.size == 1 -> "1 band"; else -> "${edit.size} bands" }
        Txt(if (!canAdd) "$count: the sound chip is full" else count, T.cap.num(), p.muted, maxLines = 2)
        }
        // the type row and the tile row are two groups: 16 dp apart (SPACE-03)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.s4)) {
            val b = edit.getOrNull(s.sel)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.s2), verticalArrangement = Arrangement.spacedBy(S.s2)) {
                if (b != null) Seg(BandType.entries.map { it.label }, b.type.ordinal, { c.setType(s.sel, BandType.entries[it]) }, name = "Filter type of band ${s.sel + 1}")
                // no bands: the way out, with a labelled button (STATE-16)
                else { Txt("No bands. Add the first band", T.head); Pill("Add band", primary = false, enabled = c.canAddBand(s)) { c.addBand() } }   // not primary: Save is the one primary on Tune (TELL-37)
                Spacer(Modifier.weight(1f))
                if (b != null) {
                    // the band switch says what it is, not only its state (audit T9); Fine sits with the steppers it changes
                    Toggle(b.on, "Band ${s.sel + 1} on", if (b.on) "Band on" else "Band off") { c.toggleBand(s.sel) }
                    RoundBtn(Ic.trash, "Delete band ${s.sel + 1}") { c.deleteBand(s.sel) }
                    // Add stays 16 dp away from Delete: a slip in a moving car (audit T14)
                    Spacer(Modifier.width(S.s4))
                    RoundBtn(Ic.plus, "Add band", c.canAddBand(s)) { c.addBand() }
                }
            }
            if (b != null) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(S.s2), verticalArrangement = Arrangement.spacedBy(S.s2)) {
                // Notch and Low cut have no gain: "—", not the old value (audit T6)
                val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
                val khz = b.freq >= 1000
                // at a very large font size the three tiles keep a width that holds their values; Fine goes to the next line
                val tileM = Modifier.weight(1f).widthIn(min = if (fsk() > 1.5f) 230.dp else 0.dp)
                ValueTile("Frequency", if (khz) fmtF(b.freq).removeSuffix("k") else fmtF(b.freq), if (khz) "kHz" else "Hz", true, null, { c.step(s.sel, 'f', -1) }, { c.step(s.sel, 'f', 1) }, tileM,
                    "Lower frequency", "Higher frequency", b.freq > 20.0, b.freq < 20_000.0, onEdit = { c.dialog(com.soundstage.dsp.state.Dialog.Number('f', s.sel)) })
                ValueTile("Gain", if (flat) "—" else sgn(b.gain), if (flat) "" else "dB", !flat, null, { c.step(s.sel, 'g', -1) }, { c.step(s.sel, 'g', 1) }, tileM,
                    "Less gain", "More gain", b.gain > -12.0, b.gain < 12.0, onEdit = if (flat) null else ({ c.dialog(com.soundstage.dsp.state.Dialog.Number('g', s.sel)) }))
                // the slope is inferred from the service (C32107_DSP.md), so it is marked as approximate
                ValueTile(if (b.type == BandType.LOW_CUT) "Slope" else "Q", if (b.type == BandType.LOW_CUT) "≈24" else "%.2f".format(b.q).let { if (it.endsWith("0")) it.dropLast(1) else it },
                    if (b.type == BandType.LOW_CUT) "dB/oct" else "", b.type != BandType.LOW_CUT, null, { c.step(s.sel, 'q', -1) }, { c.step(s.sel, 'q', 1) }, tileM,
                    "Wider", "Narrower", b.q > 0.7, b.q < 100.0, onEdit = if (b.type == BandType.LOW_CUT) null else ({ c.dialog(com.soundstage.dsp.state.Dialog.Number('q', s.sel)) }))
                Toggle(s.fine, "Fine steps", "Fine") { c.setFine(it) }
            }
        }
    }
}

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
        if (st.reducedMotion) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(Motion.fade), label = "stale")
    // named with its content: the source and the loudest band (A11Y-18)
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade }.semantics { contentDescription = spectrumSummary(fr, st.spectrumIdle) }) { spectrum(fr, eqAtBins, p) }
}

private fun DrawScope.chipCurve(bells: List<com.soundstage.dsp.dsp.ChipBell>, lowCut: Double?, color: Color) {
    val path = Path()
    PTS.forEachIndexed { i, f -> val x = xOf(f) * size.width; val y = yOf(Eq.chipCurveDb(bells, lowCut, f)).coerceIn(-0.05f, 1.05f) * size.height
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    // dotted, 2 dp dots (DATA-29): a zero-length dash with a round cap
    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.01f, 5.dp.toPx()))))
}

private fun DrawScope.grid(p: Pal) {
    listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0).forEach { f ->
        val x = xOf(f) * size.width; drawLine(p.grid, Offset(x, 0f), Offset(x, size.height), 1f) }
    listOf(12.0, 6.0, 0.0, -6.0, -12.0).forEach { db ->
        val y = yOf(db) * size.height; drawLine(if (db == 0.0) p.gridZero else p.grid, Offset(0f, y), Offset(size.width, y), 1f) }
}

private fun DrawScope.curve(bands: List<Band>, color: Color) {
    val path = Path()
    PTS.forEachIndexed { i, f -> val x = xOf(f) * size.width; val y = yOf(Eq.curveDb(bands, f)).coerceIn(-0.05f, 1.05f) * size.height
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    drawPath(path, color, style = Stroke(3.dp.toPx()))
}

private fun DrawScope.bandLine(b: Band, color: Color) {
    val path = Path()
    PTS.forEachIndexed { i, f -> val x = xOf(f) * size.width; val y = yOf(Eq.bandDb(b, f)).coerceIn(-0.05f, 1.05f) * size.height
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    drawPath(path, color.copy(alpha = 0.8f), style = Stroke(2.dp.toPx()))          // lines at least 2 dp (DATA-28)
}

private fun DrawScope.bandFill(b: Band, color: Color) {
    val path = Path(); val zero = yOf(0.0) * size.height
    path.moveTo(0f, zero)
    PTS.forEach { f -> path.lineTo(xOf(f) * size.width, yOf(Eq.bandDb(b, f)).coerceIn(-0.05f, 1.05f) * size.height) }
    path.lineTo(size.width, zero); path.close()
    drawPath(path, color.copy(alpha = 0.18f))
}

/** Spectrum at the data rate. Media "after EQ" adds the curve on the chip (the capture is before the chip). */
private fun DrawScope.spectrum(fr: com.soundstage.dsp.audio.SpectrumFrame, eqAtBins: DoubleArray, p: Pal) {
    val yy = { db: Double -> ((40 + (-db.coerceIn(-90.0, 0.0) / 84) * 360) / 400 * size.height).toFloat() }
    val addEq = fr.source == SpectrumKind.MEDIA
    if (fr.source == SpectrumKind.CHIP) {
        val fc = fr.freqs
        fc.indices.forEach { i ->
            val lo = if (i == 0) 20.0 else kotlin.math.sqrt(fc[i - 1] * fc[i]); val hi = if (i == fc.size - 1) 20_000.0 else kotlin.math.sqrt(fc[i] * fc[i + 1])
            val top = yy(fr.db[i].toDouble())
            drawRect(p.specTop, Offset(xOf(lo) * size.width + 3, top), androidx.compose.ui.geometry.Size((xOf(hi) - xOf(lo)) * size.width - 6, size.height - top))
        }
        return
    }
    val path = Path(); val line = Path()
    fr.freqs.forEachIndexed { i, f ->
        val db = fr.db[i] + if (addEq && i < eqAtBins.size) eqAtBins[i] else 0.0
        val x = xOf(f) * size.width; val y = yy(db)
        if (i == 0) { path.moveTo(x, size.height); path.lineTo(x, y); line.moveTo(x, y) } else { path.lineTo(x, y); line.lineTo(x, y) }
    }
    path.lineTo(size.width, size.height); path.close()
    drawPath(path, Brush.verticalGradient(oklabStops(p.specTop, p.specBottom)))         // a mid stop in OKLab (COL-10)
    drawPath(line, p.specEdge.copy(alpha = 0.9f), style = Stroke(2.dp.toPx()))          // lines at least 2 dp (DATA-28)
}

/** "Band 3, Bell, 1.06 kHz, −2 dB" (A11Y-18): the spoken name of a band, the same on the handle and the chip (A11Y-30). */
fun bandName(i: Int, b: Band): String {
    val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
    return "Band ${i + 1}, ${b.type.label}, ${fmtHz(b.freq)}" + (if (flat) "" else ", ${sgn(b.gain)}\u00A0dB") + if (!b.on) ", off" else ""
}

/** The EQ curve in words: the band count, the range of the curve, and each band (A11Y-18, DATA-32). */
fun curveSummary(bands: List<Band>): String {
    if (bands.isEmpty()) return "EQ curve, flat: no bands"
    val db = PTS.map { Eq.curveDb(bands, it) }
    return "EQ curve, ${bands.size} ${if (bands.size == 1) "band" else "bands"}, from ${sgn(db.min())} to ${sgn(db.max())}\u00A0dB. " +
        bands.mapIndexed { i, b -> bandName(i, b) }.joinToString(". ")
}

/** The spectrum in words: the source and where it is loudest (A11Y-18). */
fun spectrumSummary(fr: com.soundstage.dsp.audio.SpectrumFrame, stale: Boolean): String {
    val src = when (fr.source) { SpectrumKind.MEDIA -> "media"; SpectrumKind.MIC -> "microphone"; else -> "sound chip" }
    val top = fr.db.indices.maxByOrNull { fr.db[it] } ?: return "Spectrum, $src: no data"
    return "Spectrum, $src" + (if (stale) ", no new sound" else "") + ": loudest at ${fmtHz(fr.freqs[top])}, ${"%.0f".format(java.util.Locale.ROOT, fr.db[top].toDouble()).replace('-', '−')}\u00A0dB"
}

/** While the car moves: the preset, and A / B / Bypass at 64 dp; the graph stays, read only (PLAT-30, PLAT-29). */
@Composable
private fun DrivingPanel(c: Controller, s: UiState) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.s6)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(S.s2)) {
            Txt(s.active?.name ?: "", T.sub, maxLines = 1)
            Status(Mark.CAUTION, "Stop the car to edit bands")
        }
        Seg(listOf("A", "B", "Bypass"), s.ab.ordinal, { c.setAb(com.soundstage.dsp.state.Ab.entries[it]) }, Modifier.width(420.dp), fill = true,
            name = "Compare A, B or bypass", whileDriving = true, height = S.h64)
    }
}

/** "Live" with a steady dot while frames come in; "Media, with this EQ" names what the trace adds (DATA-17, DATA-08). */
@Composable
private fun LiveTag(c: Controller, s: UiState, modifier: Modifier) {
    val p = LocalPal.current
    val frame by c.frame.collectAsState()
    if (frame == null || (s.spectrumIdle && !s.spectrumHold)) return
    Row(modifier.clip(RoundedCornerShape(Rad.r1)).background(p.well).padding(horizontal = S.s2, vertical = S.s1), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(S.s2)) {
        if (!s.spectrumHold) Box(Modifier.size(8.dp).clip(CircleShape).background(p.specEdge))
        Txt((if (s.spectrumHold) "Held: " else "Live: ") + when (s.spectrum) { SpectrumKind.MEDIA -> "media, with this EQ"; SpectrumKind.MIC -> "microphone"; else -> "sound chip" }, T.cap, p.text2, maxLines = 1)
    }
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
