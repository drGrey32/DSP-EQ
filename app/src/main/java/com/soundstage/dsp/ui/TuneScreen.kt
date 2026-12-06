package com.soundstage.dsp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.onClick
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private fun xOf(f: Double) = (log10(f / 20) / 3).toFloat()          // 0..1 over 20 Hz–20 kHz
private fun yOf(db: Double) = (0.5 - db / 30).toFloat()             // ±15 dB
private val PTS = DoubleArray(281) { 20 * 1000.0.pow(it / 280.0) }

fun fmtHz(f: Double) = if (f >= 1000) "%.${if (f >= 10_000) 0 else 1}f".format(f / 1000).removeSuffix(".0") + " kHz" else "${f.roundToInt()} Hz"
fun fmtF(f: Double) = if (f >= 1000) "%.${if (f >= 10_000) 0 else 1}f".format(f / 1000).removeSuffix(".0") + "k" else "${f.roundToInt()}"
fun sgn(v: Double, d: Int = 1) = (if (v > 0) "+" else if (v < 0) "−" else "") + "%.${d}f".format(kotlin.math.abs(v))

@Composable
fun ColumnScope.TuneScreen(c: Controller, s: UiState, host: Host) {
    val p = LocalPal.current
    val bands = s.shownBands
    val editing = s.ab == Ab.A || (s.ab == Ab.B && s.presetB == null)
    val chipBells = remember(bands, s.exact, s.chipWritable) { if (!s.exact || !s.chipWritable) Eq.toChipBells(bands) to Eq.lowCut(bands) else null }
    // ---- graph well
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(start = 48.dp, bottom = 28.dp)) {
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        val edit by rememberUpdatedState(s.editBands)
        val grab = with(LocalDensity.current) { 32.dp.toPx() }
        fun shownY(b: Band) = yOf(if (b.type == BandType.LOW_CUT || b.type == BandType.NOTCH) 0.0 else b.gain) * hPx
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(Rad.r2)).background(p.well)
            // one handler for touch and drag: a touch on (or near) a band point selects it and drags it
            .pointerInput(editing, wPx, hPx) {
                if (!editing) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val o = down.position
                    var cur = edit.indices.minByOrNull { i -> val dx = xOf(edit[i].freq) * wPx - o.x; val dy = shownY(edit[i]) - o.y; dx * dx + dy * dy }
                        ?.takeIf { i -> val dx = xOf(edit[i].freq) * wPx - o.x; val dy = shownY(edit[i]) - o.y; dx * dx + dy * dy < grab * grab } ?: return@awaitEachGesture
                    c.select(cur); down.consume()
                    drag(down.id) { change ->
                        change.consume()
                        val b = edit.getOrNull(cur) ?: return@drag
                        val fx = (change.position.x / wPx).coerceIn(0f, 1f); val fy = (change.position.y / hPx).coerceIn(0f, 1f)
                        val step = if (s.exact && s.chipWritable) 10.0 else 1.0
                        val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
                        cur = c.updateBand(cur, b.copy(freq = (20 * 1000.0.pow(fx.toDouble())).roundToInt().toDouble(),
                            gain = if (flat) b.gain else ((0.5 - fy) * 30 * step).roundToInt() / step))
                    }
                }
            }) {
            Canvas(Modifier.fillMaxSize()) { grid(p) }
            SpectrumLayer(c, bands)
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "EQ curve" }) {
                if (editing) bands.forEachIndexed { i, b -> if (b.on) bandFill(b, p.bands[i % 8]) }
                chipBells?.let { (bells, lc) -> chipCurve(bells, lc, p.text3) }
                curve(bands, p.text1)
            }
            // cautions only (no legend)
            Column(Modifier.padding(start = 16.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (s.chipError > 1) Status(Mark.CAUTION, "Chip error ±%.1f dB".format(s.chipError))
                if (!s.chipWritable && s.exact) Status(Mark.CAUTION, "Exact filters off: no direct chip access")
                if (s.dynamicDropped) Status(Mark.CAUTION, "Loudness or road EQ left out: the 16 chip bands are full")
                s.spectrumNote?.let { Status(Mark.CAUTION, it) }
                // no consent yet (or refused, or stopped): say so at the spectrum, with the way to give it
                if (s.spectrum == SpectrumKind.MEDIA && !s.captureAllowed) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Status(Mark.CAUTION, "Media spectrum needs the capture consent"); Pill("Allow capture") { host.askCapture() } }
            }
            Seg(listOf("Off", "Media", "Mic", "Chip"), when (s.spectrum) { SpectrumKind.OFF -> 0; SpectrumKind.MIC -> 2; SpectrumKind.CHIP -> 3; else -> 1 },
                { c.setSpectrum(listOf(SpectrumKind.OFF, SpectrumKind.MEDIA, SpectrumKind.MIC, SpectrumKind.CHIP)[it]) },
                Modifier.align(Alignment.TopEnd).padding(8.dp), name = "Spectrum")
            // band points: drawn above the curve; touches go to the handler above (no pointer input here)
            if (editing) bands.forEachIndexed { i, b ->
                val d = LocalDensity.current
                val x = xOf(b.freq) * wPx; val y = shownY(b)
                val big = i == s.sel; val sz = if (big) 34.dp else 26.dp
                val half = with(d) { (sz / 2).roundToPx() }
                Box(Modifier.offset { IntOffset(x.roundToInt() - half, y.roundToInt() - half) }.size(sz).clip(CircleShape)
                    .background(p.bands[i % 8].copy(alpha = if (b.on) 1f else 0.4f))
                    .semantics { contentDescription = "Band ${i + 1}, ${b.type.label}, ${fmtHz(b.freq)}"; selected = big; onClick { c.select(i); true } },
                    contentAlignment = Alignment.Center) {
                    Txt("${i + 1}", if (big) T.body else T.cap, p.onBand, W.strong)
                }
            }
        }
        // axis labels
        val d = LocalDensity.current
        listOf(12, 6, 0, -6, -12).forEach { db ->
            Txt(if (db == 0) "0 dB" else sgn(db.toDouble(), 0), T.cap, p.text3, modifier = Modifier.offset { IntOffset(with(d) { -44.dp.roundToPx() }, (yOf(db.toDouble()) * hPx).roundToInt() - with(d) { 10.dp.roundToPx() }) })
        }
        listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0).forEach { f ->
            Txt(fmtF(f), T.cap, p.text3, modifier = Modifier.offset { IntOffset((xOf(f) * wPx).roundToInt() - with(d) { 12.dp.roundToPx() }, hPx.roundToInt() + with(d) { 4.dp.roundToPx() }) })
        }
    }
    Hairline()
    // ---- bands area (133 dp; taller with a larger Android font size, so the values are not cut)
    Row(Modifier.fillMaxWidth().height(121.dp + 120.dp * (fsk() - 1)), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        if (!editing) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Txt(if (s.ab == Ab.BYPASS) "Bypass: the EQ is off" else "B: ${s.presetB?.name}", T.head, modifier = Modifier.weight(1f))
                Pill("Back to A") { c.setAb(Ab.A) }
            }
            return@Row
        }
        val edit = s.editBands
        val grid = rememberLazyGridState()
        LaunchedEffect(s.sel, edit.size) { if (s.sel in edit.indices) grid.scrollToItem(s.sel) }       // the selected band stays in view
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.width(344.dp).fillMaxHeight(), grid, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(edit) { i, b ->
                Bordered(i == s.sel, Modifier.height(48.dp * fsk()).tap { c.select(i) }.semantics { contentDescription = "Band ${i + 1}, ${fmtHz(b.freq)}"; selected = i == s.sel }) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(14.dp).clip(CircleShape).background(p.bands[i % 8]))
                        Txt(fmtF(b.freq), T.body, if (b.on) p.text1 else p.text3, W.medium, maxLines = 1, modifier = Modifier.weight(1f))
                        Txt(if (!b.on) "off" else if (b.type == BandType.LOW_CUT || b.type == BandType.NOTCH) b.type.label.lowercase() else sgn(b.gain), T.body, p.text2, maxLines = 1)
                    }
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val b = edit.getOrNull(s.sel)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (b != null) Seg(BandType.entries.map { it.label }, b.type.ordinal, { c.setType(s.sel, BandType.entries[it]) }, name = "Filter type of band ${s.sel + 1}")
                else Txt("No bands", T.head)
                Spacer(Modifier.weight(1f))
                if (b != null) {
                    Toggle(s.fine, "Fine steps", "Fine") { c.setFine(it) }
                    Toggle(b.on, "Band on") { c.toggleBand(s.sel) }
                    RoundBtn(Ic.trash, "Delete band") { c.deleteBand(s.sel) }
                }
                RoundBtn(Ic.plus, "Add band", c.canAddBand(s)) { c.addBand() }
            }
            if (b != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val flat = b.type == BandType.LOW_CUT || b.type == BandType.NOTCH
                val unconf = if (s.sel in s.unconfirmed) "Not confirmed" else null
                ValueTile("Frequency", fmtF(b.freq), "Hz", true, null, { c.step(s.sel, 'f', -1) }, { c.step(s.sel, 'f', 1) }, Modifier.weight(1f))
                ValueTile("Gain", sgn(b.gain), "dB", !flat, unconf, { c.step(s.sel, 'g', -1) }, { c.step(s.sel, 'g', 1) }, Modifier.weight(1f))
                ValueTile(if (b.type == BandType.LOW_CUT) "Slope" else "Q", if (b.type == BandType.LOW_CUT) "24" else "%.${if (s.fine) 2 else 1}f".format(b.q),
                    if (b.type == BandType.LOW_CUT) "dB/oct" else "", b.type != BandType.LOW_CUT, null, { c.step(s.sel, 'q', -1) }, { c.step(s.sel, 'q', 1) }, Modifier.weight(1f))
            }
        }
    }
}

/** The spectrum in its own layer: only this layer redraws at the data rate; the EQ curve for "after EQ" is cached. */
@Composable
private fun SpectrumLayer(c: Controller, bands: List<Band>) {
    val p = LocalPal.current
    val frame by c.frame.collectAsState()
    val fr = frame ?: return
    val eqAtBins = remember(bands, fr.freqs.size) { DoubleArray(fr.freqs.size) { Eq.curveDb(bands, fr.freqs[it]) } }
    Canvas(Modifier.fillMaxSize()) { spectrum(fr, eqAtBins, p) }
}

private fun DrawScope.chipCurve(bells: List<com.soundstage.dsp.dsp.ChipBell>, lowCut: Double?, color: Color) {
    val path = Path()
    PTS.forEachIndexed { i, f -> val x = xOf(f) * size.width; val y = yOf(Eq.chipCurveDb(bells, lowCut, f)).coerceIn(-0.05f, 1.05f) * size.height
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    drawPath(path, color, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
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
    drawPath(path, Brush.verticalGradient(listOf(p.specTop, p.specBottom)))
    drawPath(line, p.specEdge.copy(alpha = 0.9f), style = Stroke(1.25.dp.toPx()))
}
