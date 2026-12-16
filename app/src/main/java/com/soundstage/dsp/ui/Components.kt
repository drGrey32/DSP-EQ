package com.soundstage.dsp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.material3.Text
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.soundstage.dsp.state.Mark
import kotlinx.coroutines.launch

// ---------- icons: 24 dp stroke icons from the design's SVG paths
object Ic {
    private fun icon(name: String, vararg d: String, stroke: Float = 2f): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        d.forEach { addPath(addPathNodes(it), stroke = SolidColor(Color.White), strokeLineWidth = stroke, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
    }.build()
    private val pTune = arrayOf("M3 15c3-8 5-8 7 0s4 7 7-1 3-4 4-3")
    // every gap between strokes is 2 px or more (ICON-02): body 5..19 × 2..22, tweeter r1 at y 7, woofer r3 at y 15
    private val pSpeaker = arrayOf("M8 2h8a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3h-8a3 3 0 0 1-3-3v-14a3 3 0 0 1 3-3z", "M12 12a3 3 0 1 0 0 6a3 3 0 1 0 0-6", "M12 6a1 1 0 1 0 0 2a1 1 0 1 0 0-2")
    private val pMic = arrayOf("M12 2.5a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3z", "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M8.5 21h7")
    private val pFx = arrayOf("M5 4v16M12 4v16M19 4v16M3 14.5h4M10 8.5h4M17 12.5h4")
    private val pPresets = arrayOf("M12 3 3 7.5l9 4.5 9-4.5L12 3zM3 12l9 4.5 9-4.5M3 16.5 12 21l9-4.5")
    // a chip outline: the Car setup screen is about the head unit and the car, not about sliders (ICON-12); the body has
    // 2 px corners (ICON-02)
    private val pSystem = arrayOf("M9 7h6a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2h-6a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z", "M10 3.5V7M14 3.5V7M10 17v3.5M14 17v3.5M3.5 10H7M3.5 14H7M17 10h3.5M17 14h3.5")
    private val pMoon = arrayOf("M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z")
    // the rays end 2 units or more from the disc (ICON-02; design: shortened rays)
    private val pSun = arrayOf("M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8", "M12 2v1.5M12 20.5v1.5M2 12h1.5M20.5 12h1.5M4.6 4.6l1.1 1.1M18.3 18.3l1.1 1.1M4.6 19.4l1.1-1.1M18.3 5.7l1.1-1.1")
    val tune = icon("tune", *pTune)
    val speaker = icon("speaker", *pSpeaker)
    val mic = icon("mic", *pMic)
    val fx = icon("fx", *pFx)
    val presets = icon("presets", *pPresets)
    val system = icon("system", *pSystem)
    /** "Not checked": an empty circle, not the minus of the steppers (ICON-12). */
    val ring = icon("ring", "M12 5.5a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13")
    val moon = icon("moon", *pMoon)
    val sun = icon("sun", *pSun)
    val plus = icon("plus", "M12 5v14M5 12h14")
    val minus = icon("minus", "M5 12h14")
    // the body's bottom corners round at 2 px (ICON-02)
    val trash = icon("trash", "M5 7h14M10 7V4.5h4V7", "M7 7L7.85 18Q8 20 10 20H14Q16 20 16.15 18L17 7")
    val chevron = icon("chevron", "M10 7l5 5-5 5")
    val check = icon("check", "M5 12.5l4.5 4.5L19 7")
    /** The toggletip button (COMP-35): a ring with an "i". */
    val info = icon("info", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18", "M12 12.2v4.3M12 7.4v.2")
    val chevronDown = icon("chevronDown", "M7 10l5 5 5-5")
    // the triangle and the octagon have 2 px corners (ICON-02)
    val caution = icon("caution", "M13.01 5.22L20.99 18.78Q22 20.5 20 20.5H4Q2 20.5 3.01 18.78L10.99 5.22Q12 3.5 13.01 5.22z", "M12 9.5v3.5M12 17.5v.2")
    // the design's octagon: eight straight sides with small rounded corners, so it reads as an octagon at 20 dp, not a
    // circle (review 2026-12-12; ICON-02)
    val danger = icon("danger", "M8.83 2.5H15.17Q16 2.5 16.59 3.09L20.91 7.41Q21.5 8 21.5 8.83V15.17Q21.5 16 20.91 16.59L16.59 20.91Q16 21.5 15.17 21.5H8.83Q8 21.5 7.41 20.91L3.09 16.59Q2.5 16 2.5 15.17V8.83Q2.5 8 3.09 7.41L7.41 3.09Q8 2.5 8.83 2.5z", "M12 7v5M12 16.5v.2")
    val wait = icon("wait", "M12 3a9 9 0 1 0 9 9")
    /** Close (the header message, COMP-60: an icon button with the spoken name "Close"). */
    val close = icon("close", "M6.5 6.5l11 11M17.5 6.5l-11 11")
    /** The caution mark of a band chip (design .bchip .cw): the "!" with a 2 px gap (ICON-02). */
    val chipCaution = icon("chipCaution", "M13.01 5.22L20.99 18.78Q22 20.5 20 20.5H4Q2 20.5 3.01 18.78L10.99 5.22Q12 3.5 13.01 5.22z", "M12 9v3M12 17.6v.1")
    /**
     * The rail icons: drawn at 20 dp beside the 15 sp label with a 1.75 dp stroke (ICON-03): 2.1 units of the 24 unit box.
     * Use them only at [RAIL_ICON].
     */
    object Rail { private const val w = 2.1f
        val tune = icon("rail-tune", *pTune, stroke = w); val speaker = icon("rail-speaker", *pSpeaker, stroke = w)
        val mic = icon("rail-mic", *pMic, stroke = w); val fx = icon("rail-fx", *pFx, stroke = w)
        val presets = icon("rail-presets", *pPresets, stroke = w); val system = icon("rail-system", *pSystem, stroke = w)
        val moon = icon("rail-moon", *pMoon, stroke = w); val sun = icon("rail-sun", *pSun, stroke = w) }
}
/** The rail icon size (ICON-03). */
val RAIL_ICON = 20.dp

@Composable
fun Icon(v: ImageVector, tint: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    Image(v, null, modifier.size(size), colorFilter = ColorFilter.tint(tint))

/**
 * Text in one of the [T] styles; the weight comes with the style (T.bodyMedium, T.capStrong...), never ad hoc (TYPE-40).
 * A number or a value is never cut (DATA-45): pass `cut = false`; it then neither wraps nor ellipsizes, so the parent puts it
 * on its own line when it does not fit. [onOverflow] says whether a cut text lost characters (a long name: LAYOUT-06).
 */
@Composable
fun Txt(text: String, style: TextStyle = T.body, color: Color = LocalPal.current.text1, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, cut: Boolean = true,
        onOverflow: ((Boolean) -> Unit)? = null) {
    val (lines, overflow, wrap) = textPolicy(style.isNumeric(), cut, maxLines)
    Text(text, modifier, color = color, style = style, maxLines = lines, overflow = overflow, softWrap = wrap,
        onTextLayout = if (onOverflow == null) ({}) else ({ r -> onOverflow(r.hasVisualOverflow) }))
}

/** A style with tabular figures ([num]): it sets numbers, so its text is never cut (DATA-45). */
fun TextStyle.isNumeric(): Boolean = fontFeatureSettings?.contains("tnum") == true

/**
 * How [Txt] lays out a text: the line count, the overflow and the wrap (DATA-45). A text in a number style ([numeric]) never
 * ends in an ellipsis and has no line limit: it wraps between words, so no digit is ever cut; with `cut = false` it does not
 * wrap either, and the parent gives it its own line. Any other text keeps [maxLines] and ends in an ellipsis.
 */
fun textPolicy(numeric: Boolean, cut: Boolean, maxLines: Int): Triple<Int, TextOverflow, Boolean> = when {
    !cut -> Triple(Int.MAX_VALUE, TextOverflow.Visible, false)
    numeric -> Triple(Int.MAX_VALUE, TextOverflow.Visible, true)
    else -> Triple(maxLines, TextOverflow.Ellipsis, true)
}

/**
 * A region that scrolls, with its [MoreBelow] cue under it ([modifier] is the region's own: size and padding). The
 * content is a column with [arrangement].
 */
@Composable
fun ScrollPane(modifier: Modifier, st: androidx.compose.foundation.ScrollState, arrangement: Arrangement.Vertical = Arrangement.Top,
               content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(modifier) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(st), verticalArrangement = arrangement, content = content)
        MoreBelow(st)
    }
}

/**
 * The scroll cue under a region that scrolls (review 2026-12-12: rows were cut at the bottom with no cue): a hairline and
 * "More below" with a down chevron while more content is below. A link-style action: a tap moves one view down, at once
 * (MOT-03). The line is reserved while the content is taller than the region, so nothing moves when the cue goes.
 */
@Composable
fun MoreBelow(st: androidx.compose.foundation.ScrollState, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    if (st.maxValue <= 0) return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(if (st.canScrollForward) p.sep else Color.Transparent))
        Row(Modifier.fillMaxWidth().height(S.section), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.tight)) {
            if (st.canScrollForward) {
                Icon(Ic.chevron, p.text2, 20.dp, Modifier.graphicsLayer { rotationZ = 90f })
                LinkBtn("More below", modifier = Modifier.semantics { contentDescription = "More below: scroll down" }) {
                    scope.launch { st.scrollTo((st.value + st.viewportSize * 3 / 4).coerceAtMost(st.maxValue)) } }
            }
        }
    }
}

/**
 * A value and its unit on one baseline (DATA-02, TYPE-13): the unit has the value's colour and weight and changes only its
 * size; a no-break space's width ([S.tight]) apart; neither is ever cut (DATA-45). [style] is the value's style ([T.sub],
 * [T.head], [T.value]); tabular figures are added. Spoken as one: "12.5 kHz".
 */
@Composable
fun ValueUnit(value: String, unit: String, style: TextStyle = T.sub, color: Color = LocalPal.current.text1, modifier: Modifier = Modifier) {
    // a unit one role smaller, in the value's weight: 28 and 40 take the body size, 22 the caption size; a long unit
    // ("dB/oct") the caption size
    val w = style.fontWeight?.weight ?: 700; val big = style.fontSize.value >= 28f && unit.length <= 3
    val u = when { w >= 700 -> if (big) T.bodyStrong else T.capStrong; w >= 560 -> if (big) T.bodyMedium else T.capMedium; else -> if (big) T.body else T.cap }
    // the value and its unit on one baseline; when both do not fit, the unit goes under the value, so the number is
    // never cut or covered (DATA-45)
    val gap = with(LocalDensity.current) { S.tight.roundToPx() }
    androidx.compose.ui.layout.Layout({
        Txt(value, style.num(), color, cut = false)
        if (unit.isNotEmpty()) Txt(unit, u, color, cut = false)
    }, modifier.semantics(mergeDescendants = true) { contentDescription = "$value ${spokenUnit(unit)}" }) { ms, c ->
        val free = c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity, minHeight = 0)
        val v = ms[0].measure(free); val un = ms.getOrNull(1)?.measure(free)
        if (un == null) return@Layout layout(v.width.coerceAtMost(c.maxWidth), v.height) { v.place(0, 0) }
        val vb = v[androidx.compose.ui.layout.FirstBaseline]; val ub = un[androidx.compose.ui.layout.FirstBaseline]
        if (v.width + gap + un.width <= c.maxWidth) {
            val top = maxOf(vb, ub); val h = maxOf(top - vb + v.height, top - ub + un.height)
            layout(v.width + gap + un.width, h) { v.place(0, top - vb); un.place(v.width + gap, top - ub) }
        } else {
            val w = maxOf(v.width, un.width).coerceAtMost(c.maxWidth)
            layout(w, v.height + un.height) { v.place((w - v.width) / 2, 0); un.place((w - un.width) / 2, v.height) }
        }
    }
}

/**
 * One tolerant number parser for every number field (COMP-26): spaces, no-break and thin spaces, "," or "." as the decimal
 * mark ("," is a thousands mark when both are there), U+2212 or "-" minus, a leading "+", and a unit suffix (Hz, kHz, k, dB).
 * "1 000", "1,06 kHz", "1.2k", "−3 dB" all read. Null when it is not a number.
 */
fun parseNumber(text: String): Double? {
    var t = text.trim().replace("\u2212", "-").replace("\u2013", "-").replace(Regex("[\\s\u00A0\u2009\u202F']"), "")
    var k = 1.0
    val low = t.lowercase()
    when { low.endsWith("khz") -> { k = 1000.0; t = t.dropLast(3) }; low.endsWith("hz") -> t = t.dropLast(2)
        low.endsWith("db") -> t = t.dropLast(2); low.endsWith("k") -> { k = 1000.0; t = t.dropLast(1) } }
    t = if (t.contains(',') && t.contains('.')) t.replace(",", "") else t.replace(',', '.')
    if (t.startsWith("+")) t = t.drop(1)
    if (t.isEmpty() || !Regex("-?(\\d+\\.?\\d*|\\.\\d+)").matches(t)) return null
    return t.toDoubleOrNull()?.times(k)
}

/**
 * Why the controls that change the sound are off now: the link to the head unit is lost (every such control is off and
 * the values are old, DATA-07). No driving lock (owner 2026-12-13): a moving car changes nothing.
 */
data class Hold(val reason: String)
val LocalHold = compositionLocalOf<Hold?> { null }

/** Reduced motion (MOT-08, MOT-09): Android "Remove animations" or the app's Motion setting; provided by the app root. */
val LocalReduced = compositionLocalOf { false }

/**
 * A layer that fades in and out over [Motion.menu] (150 ms) on the curve tokens (MOT-05): the menu and the toggletip. With
 * reduced motion it comes and goes at once. Returns whether it is drawn and its alpha; while it leaves it takes no input
 * (the caller passes `open` as the layer's live state).
 */
@Composable
fun fadeLayer(open: Boolean): Pair<Boolean, androidx.compose.runtime.State<Float>> {
    val reduced = LocalReduced.current
    val a = remember { androidx.compose.animation.core.Animatable(0f) }
    var present by remember { androidx.compose.runtime.mutableStateOf(open) }
    if (open && !present) present = true
    androidx.compose.runtime.LaunchedEffect(open, reduced) {
        if (open) { if (reduced) a.snapTo(1f) else a.animateTo(1f, androidx.compose.animation.core.tween(Motion.menu, easing = Motion.easeOut)) }
        else { if (reduced) a.snapTo(0f) else a.animateTo(0f, androidx.compose.animation.core.tween(Motion.menu, easing = Motion.easeInOut)); present = false }
    }
    return present to a.asState()
}

/** [enabled], and not held (the link is lost). */
@Composable
fun live(enabled: Boolean): Boolean = enabled && LocalHold.current == null

/**
 * The control that opened the dialog now open, so focus goes back to it when the dialog closes (COMP-09, A11Y-21). Set by
 * every [tap]; read by the app root when a dialog opens.
 */
object Opener { var last: androidx.compose.ui.focus.FocusRequester? = null }

/** The fill a control rests on, for its hover and pressed steps (COL-05): the page, the control fill, the raised (selected) fill. */
enum class Ground { PAGE, CONTROL, RAISED }

/**
 * Click without the Material ripple. A press shows in the first frame, 0 ms (MOT-23): hover and pressed are the next and the
 * following solid step of the ramp from the [ground] the control rests on, drawn under the content (`--hv-*`, `--pr-*`;
 * COL-05), so the label keeps its contrast; [primary] takes the accent steps. [onLongClick]: a long press (the full preset
 * name, LAYOUT-06).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.tap(enabled: Boolean = true, role: Role = Role.Button, primary: Boolean = false, ground: Ground = Ground.CONTROL, onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = this.composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    // a pointer over the control (a mouse on the head unit's USB port): one step, the press two steps (COMP-40)
    val hovered by src.collectIsHoveredAsState()
    val p = LocalPal.current
    val (hover, press) = when { primary -> p.accentHover to p.accentPress; ground == Ground.PAGE -> p.hoverPage to p.pressPage
        ground == Ground.RAISED -> p.hoverRaised to p.pressRaised; else -> p.hover to p.press }
    val me = remember { androidx.compose.ui.focus.FocusRequester() }
    // the pressed fill shows at once (0 ms) and returns over 120 ms on ease-out (MOT-23); at once with reduced motion
    val reduced = LocalReduced.current
    val pressA by androidx.compose.animation.core.animateFloatAsState(if (pressed && enabled) 1f else 0f,
        if (pressed || reduced) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(Motion.release, easing = Motion.easeOut), label = "press")
    // the focus ring for a rotary knob, a D-pad or a keyboard is drawn by [focusRing], which each control puts before its
    // clip, so the ring sits 2 dp outside the control's edge (A11Y-03, COMP-40)
    // pressed: the step and the content sit 1 dp lower, two cues (SURF-30)
    Modifier.graphicsLayer { translationY = if (pressed && enabled) 1.dp.toPx() else 0f }
        .drawWithContent { if (enabled && hovered) drawRect(hover); if (pressA > 0f) drawRect(press.copy(alpha = press.alpha * pressA)); drawContent() }
        .focusRequester(me)
        .then(if (onLongClick == null) Modifier.clickable(enabled = enabled, role = role, interactionSource = src, indication = null) { Opener.last = me; onClick() }
            else Modifier.combinedClickable(enabled = enabled, role = role, interactionSource = src, indication = null, onLongClick = onLongClick) { Opener.last = me; onClick() })
}

/**
 * The focus ring of every control and of the dialog title: 2 dp accent, 2 dp outside the element's edge (A11Y-03). Put it
 * before the control's clip and before [tap] or `focusable()`; [radius] is the control's corner radius.
 */
fun Modifier.focusRing(radius: Dp = Rad.r1): Modifier = this.composed {
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val ring = LocalPal.current.accent
    Modifier.onFocusChanged { focused = it.isFocused }.drawWithContent { drawContent()
        if (focused) { val w = 2.dp.toPx(); val o = w * 1.5f
            drawRoundRect(ring, androidx.compose.ui.geometry.Offset(-o, -o), androidx.compose.ui.geometry.Size(size.width + 2 * o, size.height + 2 * o), CornerRadius(radius.toPx() + o), style = Stroke(w)) } }
}

// ---------- buttons
@Composable
fun Pill(label: String, primary: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier,
         /** The other label this button takes while its action runs: the button keeps the wider width (COMP-41). */
         alt: String? = null,
         /** More labels the button can take (Save: "Save preset", "Preset saved", "Saving"): it keeps the widest. */
         alts: List<String> = emptyList(),
         /** An icon before the label (design .btn .ic, 20 dp, 8 dp gap; ICON-06): only where the design shows one (Delete band). */
         icon: ImageVector? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled)
    // a minimum height, so a label at a large font size wraps instead of being cut (A11Y-13, LAYOUT-07); at least 120 dp wide
    // (COMP-39); side padding 24 dp, 0.5 × the 48 dp height (COMP-38); a secondary button has an edge at 3:1 (COMP-43); an off one keeps its edge and dims its label (COMP-02)
    Box(modifier.heightIn(min = S.h48).defaultMinSize(minWidth = 120.dp).focusRing(Rad.r3).clip(RoundedCornerShape(Rad.r3))
        .background(when { primary && on -> p.accentFill; !on -> Color.Transparent; else -> p.control })
        // an off button keeps an edge, in the quiet hairline step, so it does not look like the buttons that act (COMP-02;
        // review 2026-12-12: "Delete preset" looked on)
        .then(if (primary && on) Modifier else Modifier.border(1.dp, if (on) p.edge else p.sep, RoundedCornerShape(Rad.r3)))
        .semantics { if (!on) disabled() }
        .tap(on, primary = primary && on, onClick = onClick).padding(horizontal = S.section, vertical = S.tight), contentAlignment = Alignment.Center) {
        // the primary's emphasis is the strong style of the pair, not an ad hoc weight (TYPE-40)
        val st = (if (primary) T.bodyStrong else T.bodyMedium).trim().copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        // the reserved width is the other label in the strong style, so the button keeps one width when it turns primary and
        // back (owner 2026-12-13: "Saved" to "Save" moved the controls beside it)
        val reserve = listOfNotNull(alt) + alts
        reserve.forEach { Txt(it, T.bodyStrong.trim().copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), Color.Transparent, maxLines = 2, modifier = Modifier.clearAndSetSemantics {}) }
        if (reserve.isNotEmpty()) Txt(label, T.bodyStrong.trim().copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), Color.Transparent, maxLines = 2, modifier = Modifier.clearAndSetSemantics {})
        val fg = when { !on -> p.muted; primary -> p.onAccent; else -> p.text1 }
        if (icon == null) Txt(label, st, color = fg, maxLines = 2)
        // a 20 dp icon 8 dp from its word in a 48 dp button (ICON-06, Android)
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) { Icon(icon, fg, 20.dp); Txt(label, st, color = fg, maxLines = 2) }
    }
}

/**
 * A quiet text button: no fill and no edge, underlined as a link-style action (COMP-43, COMP-32), only in a toolbar; elsewhere
 * the bordered [Pill] (COMP-02).
 */
@Composable
fun TextBtn(label: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled)
    Box(modifier.heightIn(min = S.h48).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1)).semantics { if (!on) disabled() }.tap(on, ground = Ground.PAGE, onClick = onClick)
        .padding(horizontal = S.tight), contentAlignment = Alignment.CenterStart) {
        Txt(label, T.bodyMedium.trim().copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline), if (on) p.text1 else p.muted, maxLines = 2)
    }
}

/**
 * The buttons of one footer (COMP-03, COMP-08, COMP-39): in the order given (secondary first, the primary last), right-aligned,
 * 8 dp apart and all as wide as the widest; when that does not fit, at their own widths; when that does not fit either, they
 * wrap, right-aligned.
 */
@Composable
fun Footer(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, modifier.fillMaxWidth()) { ms, c ->
        val gap = S.related.roundToPx()
        val nat = ms.map { it.maxIntrinsicWidth(c.maxHeight.coerceAtMost(10_000)).coerceAtMost(c.maxWidth) }
        val wide = nat.maxOrNull() ?: 0
        val same = ms.size * wide + (ms.size - 1).coerceAtLeast(0) * gap <= c.maxWidth
        val ps = ms.mapIndexed { i, m -> val w = if (same) wide else nat[i]; m.measure(androidx.compose.ui.unit.Constraints(w, w, 0, c.maxHeight)) }
        // lines from the end: each line takes as many buttons as fit
        val lines = ArrayList<List<androidx.compose.ui.layout.Placeable>>(); var cur = ArrayList<androidx.compose.ui.layout.Placeable>(); var used = 0
        ps.forEach { pl -> val add = (if (cur.isEmpty()) 0 else gap) + pl.width
            if (cur.isNotEmpty() && used + add > c.maxWidth) { lines += cur; cur = ArrayList(); used = 0 }
            used += (if (cur.isEmpty()) 0 else gap) + pl.width; cur += pl }
        if (cur.isNotEmpty()) lines += cur
        val h = lines.sumOf { l -> l.maxOf { it.height } } + (lines.size - 1).coerceAtLeast(0) * gap
        layout(c.maxWidth, h) {
            var y = 0
            lines.forEach { l -> var x = c.maxWidth - (l.sumOf { it.width } + (l.size - 1) * gap); val lh = l.maxOf { it.height }
                l.forEach { pl -> pl.place(x, y); x += pl.width + gap }; y += lh + gap }
        }
    }
}

/** The safe choice of a risk dialog, with "Recommended" under it (STATE-29). */
@Composable
fun Recommended(content: @Composable (Modifier) -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    content(Modifier.fillMaxWidth()); Txt("Recommended", T.cap, LocalPal.current.muted, maxLines = 1)
}

@Composable
fun RoundBtn(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled)
    // rests on control; raised is only the selected fill (COL-05)
    Box(Modifier.size(S.h48).focusRing(S.h48 / 2).clip(CircleShape).background(if (on) p.control else Color.Transparent).border(1.dp, p.edge, CircleShape)
        .semantics { contentDescription = label; if (!on) disabled() }.tap(on, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, if (on) p.text1 else p.muted)
    }
}

/** Segmented control and tabs: 44 dp segments ([S.hSeg]) in a 48 dp track. */
@Composable
fun Seg(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, disabled: Set<Int> = emptySet(), fill: Boolean = false, name: String = "", tabs: Boolean = false,
        /** Caption size and 4 dp side padding (design .seg.compact; 10.26: the band row fits in Full at font scale 1.25): the filter type in the band row, so the row fits at font scale 1.25. */
        compact: Boolean = false,
        /** Caption-size labels with the normal padding (design: the spectrum source control, so equal widths fit; COMP-15). */
        caption: Boolean = false) {
    val p = LocalPal.current
    val held = !live(true)
    // the track has an edge at 3:1; the selected segment has a text-coloured edge, not a tone step only (COMP-43, SURF-12)
    // the track (r4 28) insets its segments (r3 24) 4 dp at the sides: concentric corners (SURF-21); 2 dp above and below keep the 44 dp segments in the 48 dp track (SPACE-01)
    // a tab row moves with Left and Right, Home and End; the new tab is chosen and takes the focus (A11Y-21, A11Y-22)
    val reqs = remember(options.size) { List(options.size) { androidx.compose.ui.focus.FocusRequester() } }
    val keys = if (!tabs || held) Modifier else Modifier.onPreviewKeyEvent { e ->
        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val n = tabKey(e.key, selected, options.size, disabled) ?: return@onPreviewKeyEvent false
        if (n != selected) onSelect(n); runCatching { reqs[n].requestFocus() }; true }
    // every segment as wide as the widest label (COMP-15): the track takes its intrinsic width and the segments share it
    Row(modifier.then(if (fill) Modifier else Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)).background(p.control, RoundedCornerShape(Rad.r4)).border(1.dp, p.edge, RoundedCornerShape(Rad.r4)).then(keys).padding(horizontal = S.tight, vertical = S.segInset)
        .semantics { contentDescription = name }.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(if (compact) 0.dp else S.tight)) {
        options.forEachIndexed { i, o ->
            val on = i == selected; val dis = i in disabled || held
            Box(Modifier.weight(1f).heightIn(min = S.hSeg).defaultMinSize(minWidth = if (compact) 44.dp else S.h48).focusRing(Rad.r3).focusRequester(reqs[i]).clip(RoundedCornerShape(Rad.r3))
                .background(if (on) p.selFill else Color.Transparent).then(if (on) Modifier.border(1.dp, p.text2, RoundedCornerShape(Rad.r3)) else Modifier)
                .semantics { this.selected = on; if (dis) disabled() }
                .tap(!dis, if (tabs) Role.Tab else Role.Button, ground = if (on) Ground.RAISED else Ground.CONTROL) { onSelect(i) }.padding(horizontal = if (compact) S.tight else S.related), contentAlignment = Alignment.Center) {
                // tabs inside a screen in the caption size, medium: below the rail and the controls (NAV-55)
                // a compact segment whose name breaks between its words (the filter type, 2026-12-14) keeps 2 lines in its 44 dp at
                // font size 1.25: the value line height 1.15 (design .btype .seg button)
                Txt(o, (if (tabs || compact || caption) T.capMedium else T.bodyMedium).let { if (compact) it.copy(lineHeight = it.fontSize * 1.15f) else it }.trim()
                    .copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = if (dis) p.muted else if (on) p.text1 else p.text2, maxLines = 2)
            }
        }
    }
}

/**
 * The tab a key moves to in a row of [count] tabs from [from]: Left and Right step over the off tabs and stop at the ends;
 * Home and End go to the first and the last tab that is on. Null for any other key (A11Y-21, A11Y-22).
 */
fun tabKey(key: androidx.compose.ui.input.key.Key, from: Int, count: Int, off: Set<Int> = emptySet()): Int? {
    val on = (0 until count).filter { it !in off }; if (on.isEmpty()) return null
    return when (key) {
        androidx.compose.ui.input.key.Key.DirectionRight -> on.firstOrNull { it > from } ?: from
        androidx.compose.ui.input.key.Key.DirectionLeft -> on.lastOrNull { it < from } ?: from
        androidx.compose.ui.input.key.Key.MoveHome -> on.first()
        androidx.compose.ui.input.key.Key.MoveEnd -> on.last()
        else -> null
    }
}

/** Switch with its word (On/Off or a name); the knob carries the only shadow on the control. */
@Composable
fun Toggle(on: Boolean, name: String, word: String = if (on) "On" else "Off", enabled: Boolean = true,
           /** The other word it takes: the word keeps the wider width, so the switch never moves (review 2026-12-13). */
           alt: String? = null, onChange: (Boolean) -> Unit) {
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    Row(Modifier.heightIn(min = S.h48).focusRing().clip(RoundedCornerShape(Rad.r1)).semantics { contentDescription = name; toggleableState = ToggleableState(on); role = Role.Switch; if (!enabled) disabled() }
        .tap(enabled, Role.Switch, ground = Ground.PAGE) { onChange(!on) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
        SwitchTrack(on, enabled)
        if (alt == null) SwitchWord(on, enabled, word)
        else Box { Txt(alt, T.bodyMedium.trim(), Color.Transparent, modifier = Modifier.clearAndSetSemantics {}); SwitchWord(on, enabled, word) }
    }
}

@Composable
private fun SwitchWord(on: Boolean, enabled: Boolean, word: String) { val p = LocalPal.current
    Txt(word, T.bodyMedium.trim(), color = if (!enabled) p.muted else if (on) p.text1 else p.text2) }

@Composable
private fun SwitchTrack(on: Boolean, enabled: Boolean) {
    val p = LocalPal.current
    // only the track is clipped, so the knob's shadow is whole (SURF-27); the knob has the 1 px ring of a floating layer (SURF-09)
    Box(Modifier.width(48.dp).height(28.dp)) {
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(Rad.r2)).background(if (on) (if (enabled) p.text1 else p.muted) else p.track)
            .border(1.dp, if (on) Color.Transparent else p.edge, RoundedCornerShape(Rad.r2)))
        Box(Modifier.offset(x = if (on) 23.dp else 3.dp, y = 3.dp).size(22.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(if (on) p.bg else p.knob)   // on: a neutral track, not the accent (COL-21)
            .border(1.dp, p.ring, CircleShape))
    }
}

/**
 * A list row with a switch: the whole row, label included, is the target (COMP-42). [sub] is a caption under the label;
 * [extra] sits between the label and the switch (a status, or an action such as "Allow location").
 */
@Composable
fun SwitchRow(label: String, on: Boolean, first: Boolean = false, name: String = label, word: String = if (on) "On" else "Off", enabled: Boolean = true,
              sub: (@Composable () -> Unit)? = null, extra: (@Composable RowScope.() -> Unit)? = null, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    Column {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(p.sep))
        // one line 48 dp, with a caption under the label 64 dp (COMP-19)
        Row(Modifier.fillMaxWidth().heightIn(min = if (sub != null) S.rowTwo else S.rowOne).focusRing().semantics(mergeDescendants = true) { contentDescription = name; toggleableState = ToggleableState(on); role = Role.Switch; if (!enabled) disabled() }
            .tap(enabled, Role.Switch, ground = Ground.PAGE) { onChange(!on) }.padding(vertical = S.tight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.group)) {
            Column(Modifier.weight(1f)) { Txt(label, T.label, color = if (enabled) p.text1 else p.text2); sub?.invoke() }
            extra?.invoke(this)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) { SwitchTrack(on, enabled); SwitchWord(on, enabled, word) }
        }
    }
}

/**
 * A state in a list: a normal state is plain text, with no mark; only an exception has its mark (CALM-31). [large]: the
 * value is what the row is for (Car setup, Head unit): a normal state at the label size, above its quieter label.
 */
@Composable
fun StateText(mark: Mark, text: String, large: Boolean = false) = if (mark == Mark.OK) Txt(text, (if (large) T.labelMedium else T.capMedium).numIn(text), LocalPal.current.text1)
    else Status(mark, text)       // an exception keeps the caption size with its mark, so a long one never squeezes its label

/**
 * Tabular figures for a text with a changing number in it ("Link lost 12 s ago", "Reading: 3 of 16 bands"; DATA-06). Not
 * for a text with a hyphen: `tnum` gives the hyphen a figure width (TYPE-15).
 */
fun TextStyle.numIn(text: String): TextStyle = if (text.any { it.isDigit() } && '-' !in text) num() else this

/** Status: shape + word. Caution = triangle, danger = octagon. */
/** A sentence ends with a full stop; a short label of one to three words has none (COPY-30). */
fun sentence(t: String): String = if (t.isBlank() || t.trim().split(Regex("\\s+")).size <= 3 || t.trimEnd().last() in ".…?!") t else "$t."

/**
 * [instruction]: the line tells the user what to do (the number dialog: "Not in the range: enter 30 to 300 cm."): body
 * size (TYPE-42). Numbers in the text get tabular figures (DATA-06).
 */
@Composable
fun Status(mark: Mark, text: String, oneLine: Boolean = false, label: Boolean = false, instruction: Boolean = false,
           /** Caption lines at the caption line height (20 sp): a caution in the row at the top of the Tune graph, where 2 lines fit a 48 dp control row (head unit 2026-12-14). */
           tight: Boolean = false) {
    val p = LocalPal.current
    val (ic, tint) = when (mark) {
        Mark.OK -> Ic.check to p.text2; Mark.CAUTION -> Ic.caution to p.caution; Mark.DANGER -> Ic.danger to p.danger
        Mark.WAIT -> Ic.wait to p.text1; Mark.NONE -> Ic.ring to p.muted
    }
    val st = when { instruction -> if (oneLine) T.labelMedium else T.bodyMedium; oneLine || tight -> T.capMedium; else -> T.capCopyMedium }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
        Icon(ic, tint, 20.dp)                                   // icons only at 20 and 24 dp (ICON-06)
        Txt(if (label) text else sentence(text), st.numIn(text), color = if (mark == Mark.NONE) p.muted else p.text1, maxLines = if (oneLine) 1 else Int.MAX_VALUE)
    }
}

/** A list row with a hairline above (not on the first row): 48 dp for one line, [S.rowTwo] 64 for two (COMP-19). */
@Composable
fun ListRow(first: Boolean = false, minHeight: Dp = S.rowOne, gap: Dp = S.group, content: @Composable RowScope.() -> Unit) {
    val p = LocalPal.current
    Column {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(p.sep))
        Row(Modifier.fillMaxWidth().heightIn(min = minHeight).padding(vertical = S.tight), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap), content = content)
    }
}

/**
 * A label and its value in a list: side by side ([labelWidth], or the label takes the room left), or, at a very large font
 * size, the value under the label over the full width, so neither breaks inside a word (A11Y-13).
 */
@Composable
fun LabelRow(label: String, first: Boolean = false, labelWidth: Dp? = null, style: TextStyle = T.labelMedium, labelColor: Color = LocalPal.current.text1,
             /** A long value goes under its label, so the label is never squeezed (LAYOUT-06). */
             stacked: Boolean = false, value: @Composable () -> Unit) {
    if (large() || stacked) Column {
        if (!first) Hairline()
        Column(Modifier.fillMaxWidth().heightIn(min = S.rowTwo).padding(vertical = S.tight), verticalArrangement = Arrangement.Center) { Txt(label, style, labelColor); value() }
    } else ListRow(first) {
        if (labelWidth != null) { Txt(label, style, labelColor, modifier = Modifier.width(labelWidth)); Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { value() } }
        else { Txt(label, style, labelColor, modifier = Modifier.weight(1f)); value() }
    }
}

private val UNITS = listOf("cm", "Hz", "dB", "ms", "%", "µF", "mH", "Ω")
/** A value and its unit are joined by a no-break space (DATA-01); a plain space is still read. */
private fun unitOf(value: String) = UNITS.firstOrNull { value.endsWith("\u00A0$it") || value.endsWith(" $it") }
/** Why a value is "Not read": said once under its label (COPY-10). */
const val NOT_READ_WHY = "The head unit has not sent it yet"

/** Label, − value +. [name] is the spoken name of the steppers when the label is short (Le, Re). */
@Composable
fun StepperRow(label: String, value: String, first: Boolean = false, sub: String? = null, enabled: Boolean = true, small: Boolean = false, name: String? = null, valueWidth: Dp? = null,
               /** Keeps the room of a sub line that comes and goes, so the rows under it never move (review 2026-12-13). */
               reserveSub: Boolean = false,
               /** An action after the steppers, such as "Centre"; a row without one passes a twin with no alpha, so the steppers line up. */
               trailing: (@Composable () -> Unit)? = null,
               /** The steppers at their limits are off (J5). */
               canDec: Boolean = true, canInc: Boolean = true,
               /** A tap on the value opens a number field for an exact value (COMP-27, J5): its spoken name. */
               editName: String? = null, onEdit: (() -> Unit)? = null,
               /** A caption under the value, with its room kept ("Sent, not confirmed", J6); null keeps no room. */
               valueSub: String? = null,
               /** "Not read" says why under the label; false where a block under the rows says it once (J6). */
               explainNotRead: Boolean = true,
               onDec: () -> Unit, onInc: () -> Unit) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    // a value that is not read says why under the label, unless the label has its own line (COPY-10)
    val why = sub ?: if (value == "Not read" && explainNotRead) NOT_READ_WHY else null
    val ctl = StepCtl(canDec, canInc, editName, onEdit, valueSub)
    // at a very large font size the label and its line go above the steppers, over the full width (A11Y-13)
    if (large()) {
        Column {
            if (!first) Hairline()
            Column(Modifier.fillMaxWidth().padding(vertical = S.tight)) {
                Txt(label, T.label); if (why != null) Txt(why, T.cap, p.muted) else if (reserveSub) Txt(" ", T.cap, Color.Transparent, modifier = Modifier.clearAndSetSemantics {})
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (small) S.related else S.group, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    StepperControls(label, value, enabled, small, name, valueWidth, onDec, onInc, ctl)
                    trailing?.invoke()
                }
            }
        }
        return
    }
    ListRow(first, minHeight = if (why != null || reserveSub) S.rowTwo else S.rowOne, gap = if (small) S.related else S.group) {
        Column(Modifier.weight(1f)) { Txt(label, T.label); if (why != null) Txt(why, T.cap, p.muted) else if (reserveSub) Txt(" ", T.cap, Color.Transparent, modifier = Modifier.clearAndSetSemantics {}) }
        StepperControls(label, value, enabled, small, name, valueWidth, onDec, onInc, ctl)
        trailing?.invoke()
    }
}

/** The extras of a stepper row: limits, exact entry and the line under the value. */
private class StepCtl(val canDec: Boolean, val canInc: Boolean, val editName: String?, val onEdit: (() -> Unit)?, val valueSub: String?)

/** − value +, with one fixed value column per list. */
@Composable
private fun StepperControls(label: String, value: String, enabled: Boolean, small: Boolean, name: String?, valueWidth: Dp?, onDec: () -> Unit, onInc: () -> Unit,
                            ctl: StepCtl = StepCtl(true, true, null, null, null)) {
    val p = LocalPal.current
    RoundBtn(Ic.minus, "${name ?: label} down", enabled && ctl.canDec, onClick = onDec)
    // one fixed, right-aligned value column per list, so the − buttons line up (audit P17, N16); the unit is smaller
    // than the value and keeps its colour and weight (P16, TYPE-13); "Not read" is a quiet caption (P9); an off row shows its
    // value dimmed (P15); a value is never cut (DATA-45)
    val unit = unitOf(value)
    // the value and its smaller unit on one baseline (DATA-02, LAYOUT-17)
    val edit = if (ctl.onEdit != null && enabled) Modifier.focusRing().clip(RoundedCornerShape(Rad.r1)).tap(onClick = ctl.onEdit)
        .semantics(mergeDescendants = true) { contentDescription = "${name ?: label} $value. ${ctl.editName ?: "Enter value"}" } else Modifier
    Column(Modifier.widthIn(min = (valueWidth ?: if (small) 84.dp else 148.dp) * fsk()).then(edit), horizontalAlignment = Alignment.End) {
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            val c = if (enabled) p.text1 else p.muted
            when {
                value == "Not read" -> Txt(value, T.cap, p.muted, maxLines = 1)
                unit != null -> ValueUnit(value.dropLast(unit.length + 1), unit, if (small) T.head else T.sub, c)
                else -> Txt(value, (if (small) T.head else T.sub).num(), c, cut = false)
            }
        }
        // the line under the value keeps its room (J6: "Sent, not confirmed")
        if (ctl.valueSub != null) Box { Unseen { Txt("Sent, not confirmed", T.cap) }; if (ctl.valueSub.isNotEmpty()) Txt(ctl.valueSub, T.cap, p.muted) }
    }
    RoundBtn(Ic.plus, "${name ?: label} up", enabled && ctl.canInc, onClick = onInc)
}

/** Value tile: −, label over value, +. */
@Composable
fun ValueTile(label: String, value: String, unit: String, enabled: Boolean, caution: String?, onDec: () -> Unit, onInc: () -> Unit, modifier: Modifier = Modifier,
              decName: String = "Less ${label.lowercase()}", incName: String = "More ${label.lowercase()}", canDec: Boolean = true, canInc: Boolean = true, onEdit: (() -> Unit)? = null,
              /** One 56 dp row: the steppers, the label and the value in the body size (the Tune bands area up to font size 1.3, owner 2026-12-14). */
              compact: Boolean = false) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    // at a very large font size the label goes above the steppers, over the full tile width, so it is not cut (A11Y-13)
    val above = large()
    @Composable fun label(m: Modifier = Modifier) {
        if (caution != null) Row(m, verticalAlignment = Alignment.CenterVertically) { Icon(Ic.caution, p.caution, 20.dp); Spacer(Modifier.width(S.tight)); Txt(caution, T.cap, p.text1, maxLines = 1) }
        else Txt(label, T.cap.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), p.muted, maxLines = 1, modifier = m)          // never broken inside a word
    }
    // the unit is never cut (DATA-45): a long unit is set smaller; value and unit on one baseline (DATA-02, TYPE-13)
    @Composable fun number(m: Modifier) = ValueUnit(value, unit, if (compact) tileValueStyle(fsk()).trim() else T.sub, if (enabled) p.text1 else p.muted, m)
    // a tap on the value opens a number field for an exact value (COMP-27)
    val edit = if (onEdit != null && enabled) Modifier.focusRing().clip(RoundedCornerShape(Rad.r1)).tap(onClick = onEdit).semantics { contentDescription = "Enter ${label.lowercase()}: $value $unit" } else Modifier
    // radius 18 with 8 dp padding: the round buttons inside stay circles (SURF-21)
    // compact: 56 dp, the 48 dp steppers and 4 dp above and under them; the label and the value in the body size fit 2 caption
    // lines at font size 1.25 (owner 2026-12-14)
    Column(modifier.heightIn(min = if (compact) S.h48 + S.related else S.h64 * fsk()).background(p.control, RoundedCornerShape(Rad.r2))
        .padding(horizontal = S.related, vertical = if (compact) 0.dp else S.tight), verticalArrangement = Arrangement.Center) {
    if (above && !compact) {
        // the label and the value over the full tile width, the steppers under them: a kHz value or "dB/oct" never runs
        // into a button (DATA-45, A11Y-13)
        label(Modifier.fillMaxWidth())
        Box(Modifier.fillMaxWidth().then(edit), contentAlignment = Alignment.Center) { number(Modifier) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundBtn(Ic.minus, decName, enabled && canDec, onClick = onDec); Spacer(Modifier.weight(1f)); RoundBtn(Ic.plus, incName, enabled && canInc, onClick = onInc)
        }
    } else Row(verticalAlignment = Alignment.CenterVertically) {
        // a stepper at its limit is off (audit T15)
        RoundBtn(Ic.minus, decName, enabled && canDec, onClick = onDec)
        // the value is the 48 dp target of the number entry (A11Y-02)
        Column(Modifier.weight(1f).heightIn(min = S.h48).then(edit), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (compact && caution == null) Txt(label, T.cap.trim(), p.muted, maxLines = 1) else label(); number(Modifier) }
        RoundBtn(Ic.plus, incName, enabled && canInc, onClick = onInc)
    }
    }
}

/** The font size (sp × font size) a value that must be read without error needs: a cap height of 16 arcmin at 60 cm (TYPE-36, DESIGN.md 1). */
const val READ_SP = 26f
/**
 * The value style of a compact tile (Tune up to font size 1.3, owner 2026-12-14): the heading size where it reaches [READ_SP]
 * at the font size (1.25: 27.5 dp), else the sub-value size; so the value is read without error (TYPE-36) and the tile keeps
 * 56 dp at the owner's font size.
 */
fun tileValueStyle(fsk: Float) = if (T.head.fontSize.value * fsk >= READ_SP) T.head else T.sub

/** A unit as it is said: "dB/oct" is "dB per octave" (COPY-36). */
fun spokenUnit(u: String) = when (u) { "dB/oct" -> "dB per octave"; else -> u }

/**
 * A loading state shows only after 500 ms, and then for at least 500 ms, so a quick read does not flash (STATE-03).
 */
@Composable
fun delayedLoading(loading: Boolean): Boolean {
    var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(loading) {
        if (loading) { kotlinx.coroutines.delay(500); shown = true }
        else if (shown) { kotlinx.coroutines.delay(500); shown = false }
    }
    return shown
}

/**
 * A plot well: the well fill and a hairline edge in [Pal.sep], so the well reads as its own level on the page (SURF-08,
 * SURF-28). Every graph uses it: Tune, Speakers, the auto-tune measure and result, the passive filter.
 */
fun Modifier.well(radius: Dp = Rad.r2): Modifier = this.composed { val p = LocalPal.current; val sh = RoundedCornerShape(radius)
    Modifier.clip(sh).background(p.well).border(1.dp, p.sep, sh) }

@Composable
fun Hairline(vertical: Boolean = false) {
    val p = LocalPal.current
    Box(if (vertical) Modifier.width(1.dp).fillMaxHeight().background(p.sep) else Modifier.fillMaxWidth().height(1.dp).background(p.sep))
}

/** Radio row (a filled ring for the chosen item). */
@Composable
fun RadioRow(label: String, checked: Boolean, first: Boolean, enabled: Boolean = true, sub: String? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    // the whole row responds, circle included
    Box(Modifier.fillMaxWidth().focusRing().semantics(mergeDescendants = true) { selected = checked; role = Role.RadioButton; if (!enabled) disabled() }.tap(enabled, Role.RadioButton, ground = Ground.PAGE, onClick = onClick)) {
        ListRow(first) {
            // the chosen item: an accent ring and dot; the accent fill is only for the rail tile and the primary (LAYOUT-32)
            Box(Modifier.size(28.dp).clip(CircleShape).border(2.dp, if (checked) p.accent else p.edge, CircleShape), contentAlignment = Alignment.Center) {
                if (checked) Box(Modifier.size(12.dp).clip(CircleShape).background(p.accent))
            }
            // a sub line under the name: the result of a real check (TELL-67), e.g. "Connected"
            if (sub == null) Txt(label, T.labelMedium, if (enabled) p.text1 else p.muted, Modifier.weight(1f))
            else Column(Modifier.weight(1f)) { Txt(label, T.labelMedium, if (enabled) p.text1 else p.muted); Txt(sub, T.cap, p.text2) }
        }
    }
}

/** A group of radio rows under its heading; the group is named by the heading (COMP-30). */
@Composable
fun RadioGroup(title: String, lead: String? = null, content: @Composable () -> Unit) {
    Txt(title, T.head, modifier = Modifier.semantics { heading() })
    // a sentence about the choice comes under its heading, not above it
    if (lead != null) Txt(lead, T.body, LocalPal.current.text2)
    Column(Modifier.semantics { contentDescription = title }.selectableGroup()) { content() }
}

@Composable
fun Note(text: String) = Txt(text, T.body, LocalPal.current.text2)       // instructions in body size (TYPE-42)

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier.padding(vertical = S.related)) { content() }

/**
 * A selectable row or chip. The selection is a fill and a 4 dp accent bar at the left edge; the full ring is for focus only
 * (COMP-20, A11Y-03: the ring shows when the [modifier]'s [tap] has the focus). With no [fill] given it is a band chip
 * ([Chip]); with [fill] it is a list row (the preset list) that is filled when [fill] is true.
 */
@Composable
fun Bordered(selected: Boolean, modifier: Modifier = Modifier, fill: Boolean? = null, content: @Composable () -> Unit) {
    if (fill == null) { Chip(selected, modifier, content); return }
    val p = LocalPal.current
    Box(Modifier.focusRing(Rad.r1).then(modifier).clip(RoundedCornerShape(Rad.r1)).background(if (selected) p.selFill else if (fill) p.control else Color.Transparent)
        .then(if (selected) Modifier.drawWithContent { drawContent(); drawRect(p.accent, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) } else Modifier)) { content() }
}

/**
 * A band chip (COMP-43, COMP-32): a 1 px [Pal.edge] border at radius 12 (r1: the radius set has no 8; recorded in DESIGN.md),
 * no fill at rest; the selected chip only has the fill and the 4 dp accent bar. The focus ring 2 dp outside (A11Y-03).
 */
@Composable
fun Chip(selected: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val p = LocalPal.current; val sh = RoundedCornerShape(Rad.r1)
    Box(Modifier.focusRing(Rad.r1).then(modifier).clip(sh).background(if (selected) p.selFill else Color.Transparent).border(1.dp, if (selected) p.text2 else p.edge, sh)
        .then(if (selected) Modifier.drawWithContent { drawContent(); drawRect(p.accent, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) } else Modifier)) { content() }
}

/**
 * The add item at the end of a chip list (design .bchip.add): the band chip's shape with a dashed 1 px edge, a "+" and the
 * label in text 2, no fill (COMP-43). Off: the label in the muted step; the line under the list says why (COMP-06).
 */
@Composable
fun AddChip(label: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current; val sh = RoundedCornerShape(Rad.r1)
    val on = live(enabled)
    val fg = if (on) p.text2 else p.muted
    Box(Modifier.focusRing(Rad.r1).then(modifier).clip(sh)
        .drawBehind { val w = 1.dp.toPx(); drawRoundRect(p.edge, androidx.compose.ui.geometry.Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
            CornerRadius(Rad.r1.toPx() - w / 2), style = Stroke(w, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))) }
        .semantics(mergeDescendants = true) { contentDescription = label; if (!on) disabled() }
        .tap(on, ground = Ground.PAGE, onClick = onClick).padding(horizontal = S.inset), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
            Icon(Ic.plus, fg, 20.dp); Txt(label, T.body.trim(), fg, maxLines = 1) }
    }
}

/**
 * A link-style action in a caption line (design .lnk): caption size, medium, underlined, no fill and no edge. Its target is
 * 44 dp tall and at least 48 dp wide, but it reports only [lineHeight] to its line, so the line keeps its height; the rest of
 * the target hangs over the space above and below (A11Y-02, the design's negative margins).
 */
@Composable
fun LinkBtn(label: String, enabled: Boolean = true, lineHeight: Dp = S.section, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled)
    Box(modifier.layout { m, c -> val pl = m.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
            val h = minOf(pl.height, lineHeight.roundToPx()); layout(pl.width, h) { pl.place(0, (h - pl.height) / 2) } }
        .heightIn(min = S.hSeg).defaultMinSize(minWidth = S.h48).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1)).semantics { if (!on) disabled() }
        .tap(on, ground = Ground.PAGE, onClick = onClick).padding(horizontal = S.tight), contentAlignment = Alignment.Center) {
        Txt(label, T.capMedium.trim().copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline), if (on) p.text1 else p.muted, maxLines = 1)
    }
}


/** The one open toggletip (COMP-35): one at a time; provided by AppRoot. */
val LocalTip = compositionLocalOf { androidx.compose.runtime.mutableStateOf<String?>(null) }

/**
 * A toggletip (COMP-35, NAV-10): an info button (48 dp target) or a "Details" link ([link]) that opens [text] (at most 2
 * sentences) on a floating plate with its ring and shadow (SURF-23). A second tap, a tap outside, Back or Escape closes it;
 * one is open at a time. [name] is the spoken name of the info button ("About loudness").
 */
@Composable
fun Toggletip(id: String, text: String, name: String = "Details", link: String? = null, above: Boolean = false) {
    val p = LocalPal.current
    val tip = LocalTip.current
    val open = tip.value == id
    // a tap outside closes the popup first; the same tap on this button must not open it again at once
    var closedAt by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val toggle = { if (open) tip.value = null else if (System.currentTimeMillis() - closedAt > 300) tip.value = id }
    var h by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    Box(Modifier.onSizeChanged { h = it.height }) {
        if (link != null) LinkBtn(link, modifier = Modifier.semantics { stateDescription = if (open) "Open" else "Closed" }) { toggle() }
        else Box(Modifier.size(S.h48).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1)).background(if (open) p.control else Color.Transparent)
            .semantics { contentDescription = name; stateDescription = if (open) "Open" else "Closed" }.tap(ground = Ground.PAGE) { toggle() },
            contentAlignment = Alignment.Center) { Icon(Ic.info, if (open) p.text1 else p.text2, 20.dp) }
        // a 150 ms fade in and out (MOT-05), at once with reduced motion
        val (present, alpha) = fadeLayer(open)
        if (present) {
            val gap = with(androidx.compose.ui.platform.LocalDensity.current) { S.tight.roundToPx() }
            androidx.compose.ui.window.Popup(
                popupPositionProvider = TipPosition(above, h + gap),
                onDismissRequest = { if (open) { tip.value = null; closedAt = System.currentTimeMillis() } },
                properties = androidx.compose.ui.window.PopupProperties(focusable = open, dismissOnBackPress = true, dismissOnClickOutside = true)) {
                Box(Modifier.graphicsLayer { this.alpha = alpha.value }.widthIn(max = W.wide * fsk()).shadow(6.dp, RoundedCornerShape(Rad.r1), clip = false).background(p.float, RoundedCornerShape(Rad.r1))
                    .border(1.dp, p.ring, RoundedCornerShape(Rad.r1)).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                    .onPreviewKeyEvent { e -> if (e.key == androidx.compose.ui.input.key.Key.Escape) { tip.value = null; true } else false }
                    .padding(horizontal = S.group, vertical = S.inset)) { Txt(text, T.note) }
            }
        }
    }
}

/** The toggletip plate under its button (or above it), kept inside the window. */
private class TipPosition(val above: Boolean, val dy: Int) : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize,
                                   layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize): androidx.compose.ui.unit.IntOffset {
        val x = anchorBounds.left.coerceAtMost(windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val down = anchorBounds.top + dy
        val y = if (above || down + popupContentSize.height > windowSize.height) anchorBounds.top - popupContentSize.height - (dy - anchorBounds.height).coerceAtLeast(0) else down
        return androidx.compose.ui.unit.IntOffset(x, y.coerceAtLeast(0))
    }
}


/**
 * An unseen twin that keeps the room of a control that shows in another state or view, so nothing beside it moves
 * (NAV-43, 10.26). Pass the twin off (enabled = false): it takes no tap and no focus, and a screen reader skips it.
 */
@Composable
fun Unseen(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {}) { content() }
