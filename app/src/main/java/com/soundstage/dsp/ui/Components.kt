package com.soundstage.dsp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.material3.Text
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundstage.dsp.state.Mark

// ---------- icons: 24 dp stroke icons from the design's SVG paths
object Ic {
    private fun icon(name: String, vararg d: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        d.forEach { addPath(addPathNodes(it), stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
    }.build()
    val tune = icon("tune", "M3 15c3-8 5-8 7 0s4 7 7-1 3-4 4-3")
    // every gap between strokes is 2 px or more (ICON-02): body 5..19 × 2..22, tweeter r1 at y 7, woofer r3 at y 15
    val speaker = icon("speaker", "M8 2h8a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3h-8a3 3 0 0 1-3-3v-14a3 3 0 0 1 3-3z", "M12 12a3 3 0 1 0 0 6a3 3 0 1 0 0-6", "M12 6a1 1 0 1 0 0 2a1 1 0 1 0 0-2")
    val mic = icon("mic", "M12 2.5a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3z", "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M8.5 21h7")
    val fx = icon("fx", "M5 4v16M12 4v16M19 4v16M3 14.5h4M10 8.5h4M17 12.5h4")
    val presets = icon("presets", "M12 3 3 7.5l9 4.5 9-4.5L12 3zM3 12l9 4.5 9-4.5M3 16.5 12 21l9-4.5")
    // a chip outline: the System screen is about the head unit and the car, not about sliders (ICON-12)
    val system = icon("system", "M7 7h10v10H7z", "M10 3.5V7M14 3.5V7M10 17v3.5M14 17v3.5M3.5 10H7M3.5 14H7M17 10h3.5M17 14h3.5")
    /** "Not checked": an empty circle, not the minus of the steppers (ICON-12). */
    val ring = icon("ring", "M12 5.5a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13")
    val moon = icon("moon", "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z")
    val sun = icon("sun", "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8", "M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4")
    val plus = icon("plus", "M12 5v14M5 12h14")
    val minus = icon("minus", "M5 12h14")
    val trash = icon("trash", "M5 7h14M10 7V4.5h4V7M7 7l1 13h8l1-13")
    val chevron = icon("chevron", "M10 7l5 5-5 5")
    val check = icon("check", "M5 12.5l4.5 4.5L19 7")
    val caution = icon("caution", "M12 3.5 22 20.5H2z", "M12 10v4.5M12 17.5v.2")
    val danger = icon("danger", "M8 2.5h8L21.5 8v8L16 21.5H8L2.5 16V8z", "M12 7.5v6M12 16.5v.2")
    val wait = icon("wait", "M12 3a9 9 0 1 0 9 9")
}

@Composable
fun Icon(v: ImageVector, tint: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    Image(v, null, modifier.size(size), colorFilter = ColorFilter.tint(tint))

/** Text in one of the [T] styles; the weight comes with the style (T.bodyMedium, T.capStrong...), never ad hoc (TYPE-40). */
@Composable
fun Txt(text: String, style: TextStyle = T.body, color: Color = LocalPal.current.text1, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, cut: Boolean = true) =
    Text(text, modifier, color = color, style = style, maxLines = maxLines,
        overflow = if (cut) TextOverflow.Ellipsis else TextOverflow.Visible, softWrap = cut)

/**
 * Why the controls that change the sound are off now: the link to the head unit is lost (every such control is off and
 * the values are old, DATA-07) or the car moves (only A/B/Bypass, preset Load, the rail and tabs stay on, PLAT-30).
 */
data class Hold(val reason: String, val driving: Boolean)
val LocalHold = compositionLocalOf<Hold?> { null }

/** [enabled], and not held: a control that is allowed while driving passes [whileDriving]. */
@Composable
fun live(enabled: Boolean, whileDriving: Boolean = false): Boolean { val h = LocalHold.current
    return enabled && (h == null || (h.driving && whileDriving)) }

/**
 * The control that opened the dialog now open, so focus goes back to it when the dialog closes (COMP-09, A11Y-21). Set by
 * every [tap]; read by the app root when a dialog opens.
 */
object Opener { var last: androidx.compose.ui.focus.FocusRequester? = null }

/** Click without the Material ripple (0 ms feedback is a colour change on press, handled by the caller's colours). */
fun Modifier.tap(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier = this.composed {
    // a press shows in the first frame: a flat overlay in the text colour, 0 ms (MOT-23, audit T15)
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    // a pointer over the control (a mouse on the head unit's USB port): a fainter overlay than the press (COMP-40)
    val hovered by src.collectIsHoveredAsState()
    val tint = LocalPal.current.text1
    val me = remember { androidx.compose.ui.focus.FocusRequester() }
    // the focus ring for a rotary knob, a D-pad or a keyboard is drawn by [focusRing], which each control puts before its
    // clip, so the ring sits 2 dp outside the control's edge (A11Y-03, COMP-40)
    // pressed: the overlay and the content sit 1 dp lower (SURF-30)
    Modifier.graphicsLayer { translationY = if (pressed) 1.dp.toPx() else 0f }
        .drawWithContent { drawContent(); if (pressed) drawRect(tint.copy(alpha = 0.12f)) else if (hovered && enabled) drawRect(tint.copy(alpha = 0.06f)) }
        .focusRequester(me)
        .clickable(enabled = enabled, role = role, interactionSource = src, indication = null) { Opener.last = me; onClick() }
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
fun Pill(label: String, primary: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier, whileDriving: Boolean = false,
         /** The other label this button takes while its action runs: the button keeps the wider width (COMP-41). */
         alt: String? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled, whileDriving)
    // a minimum height, so a label at a large font size wraps instead of being cut (A11Y-13, LAYOUT-07); at least 120 dp wide
    // (COMP-39); a secondary button has an edge at 3:1 (COMP-43); an off one keeps its edge and dims its label (COMP-02)
    Box(modifier.heightIn(min = S.h48).defaultMinSize(minWidth = 120.dp).focusRing(Rad.r3).clip(RoundedCornerShape(Rad.r3))
        .background(when { primary && on -> p.accentFill; !on -> Color.Transparent; else -> p.control })
        .then(if (primary && on) Modifier else Modifier.border(1.dp, p.edge, RoundedCornerShape(Rad.r3)))
        .tap(on, onClick = onClick).padding(horizontal = S.controlInset, vertical = S.s1), contentAlignment = Alignment.Center) {
        // the primary's emphasis is the strong style of the pair, not an ad hoc weight (TYPE-40)
        val st = (if (primary) T.bodyStrong else T.bodyMedium).trim().copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (alt != null) Txt(alt, st, Color.Transparent, maxLines = 2, modifier = Modifier.clearAndSetSemantics {})
        Txt(label, st, color = when { !on -> p.muted; primary -> p.onAccent; else -> p.text1 }, maxLines = 2)
    }
}

/** A quiet text button: no fill and no edge, for an action set apart from the others (TELL-37). */
@Composable
fun TextBtn(label: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled)
    Box(modifier.heightIn(min = S.h48).focusRing(Rad.r3).clip(RoundedCornerShape(Rad.r3)).semantics { if (!on) disabled() }.tap(on, onClick = onClick)
        .padding(end = S.controlInset), contentAlignment = Alignment.CenterStart) {
        Txt(label, T.bodyMedium.trim(), if (on) p.text1 else p.muted, maxLines = 2)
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
        val gap = S.relatedGap.roundToPx()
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
fun RoundBtn(icon: ImageVector, label: String, enabled: Boolean = true, whileDriving: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled, whileDriving)
    // rests on control; raised is only the selected fill (COL-05)
    Box(Modifier.size(S.h48).focusRing(S.h48 / 2).clip(CircleShape).background(if (on) p.control else Color.Transparent).border(1.dp, p.edge, CircleShape)
        .semantics { contentDescription = label; if (!on) disabled() }.tap(on, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, if (on) p.text1 else p.muted)
    }
}

/** Segmented control and tabs: 44 dp segments ([S.hSeg]) in a 48 dp track. */
@Composable
fun Seg(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, disabled: Set<Int> = emptySet(), fill: Boolean = false, name: String = "", tabs: Boolean = false,
        whileDriving: Boolean = tabs, height: Dp = S.hSeg) {
    val p = LocalPal.current
    val held = !live(true, whileDriving)
    // the track has an edge at 3:1; the selected segment has a text-coloured edge, not a tone step only (COMP-43, SURF-12)
    // the track insets its segments 4 dp at the sides; 2 dp above and below keep the 44 dp segments in the 48 dp track (SPACE-01)
    // a tab row moves with Left and Right, Home and End; the new tab is chosen and takes the focus (A11Y-21, A11Y-22)
    val reqs = remember(options.size) { List(options.size) { androidx.compose.ui.focus.FocusRequester() } }
    val keys = if (!tabs || held) Modifier else Modifier.onPreviewKeyEvent { e ->
        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val n = tabKey(e.key, selected, options.size, disabled) ?: return@onPreviewKeyEvent false
        if (n != selected) onSelect(n); runCatching { reqs[n].requestFocus() }; true }
    Row(modifier.background(p.control, RoundedCornerShape(Rad.r3)).border(1.dp, p.edge, RoundedCornerShape(Rad.r3)).then(keys).padding(horizontal = S.s1, vertical = S.segInset)
        .semantics { contentDescription = name }.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(S.s1)) {
        options.forEachIndexed { i, o ->
            val on = i == selected; val dis = i in disabled || held
            Box((if (fill) Modifier.weight(1f) else Modifier).heightIn(min = height).defaultMinSize(minWidth = S.h48).focusRing(Rad.r3).focusRequester(reqs[i]).clip(RoundedCornerShape(Rad.r3))
                .background(if (on) p.raised else Color.Transparent).then(if (on) Modifier.border(1.dp, p.text2, RoundedCornerShape(Rad.r3)) else Modifier)
                .semantics { this.selected = on; if (dis) disabled() }
                .tap(!dis, if (tabs) Role.Tab else Role.Button) { onSelect(i) }.padding(horizontal = S.s3), contentAlignment = Alignment.Center) {
                // tabs inside a screen in the caption size, medium: below the rail and the controls (NAV-55)
                Txt(o, (if (tabs) T.capMedium else T.bodyMedium).trim().copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), color = if (dis) p.muted else if (on) p.text1 else p.text2, maxLines = 2)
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
fun Toggle(on: Boolean, name: String, word: String = if (on) "On" else "Off", enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    Row(Modifier.heightIn(min = S.h48).focusRing().semantics { contentDescription = name; toggleableState = ToggleableState(on); role = Role.Switch }
        .tap(enabled, Role.Switch) { onChange(!on) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.relatedGap)) {
        SwitchTrack(on, enabled); SwitchWord(on, enabled, word)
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
            .border(1.dp, p.text1.copy(alpha = 0.12f), CircleShape))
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
        Row(Modifier.fillMaxWidth().heightIn(min = S.h56).focusRing().semantics(mergeDescendants = true) { contentDescription = name; toggleableState = ToggleableState(on); role = Role.Switch; if (!enabled) disabled() }
            .tap(enabled, Role.Switch) { onChange(!on) }.padding(vertical = S.s1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.groupGap)) {
            Column(Modifier.weight(1f)) { Txt(label, color = if (enabled) p.text1 else p.text2); sub?.invoke() }
            extra?.invoke(this)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.relatedGap)) { SwitchTrack(on, enabled); SwitchWord(on, enabled, word) }
        }
    }
}

/**
 * A state in a list: a normal state is plain text, with no mark; only an exception has its mark (CALM-31).
 */
@Composable
fun StateText(mark: Mark, text: String) = if (mark == Mark.OK) Txt(text, T.capMedium, LocalPal.current.text1) else Status(mark, text)

/** Status: shape + word. Caution = triangle, danger = octagon. */
/** A sentence ends with a full stop; a short label of one to three words has none (COPY-30). */
fun sentence(t: String): String = if (t.isBlank() || t.trim().split(Regex("\\s+")).size <= 3 || t.trimEnd().last() in ".…?!") t else "$t."

@Composable
fun Status(mark: Mark, text: String, oneLine: Boolean = false, label: Boolean = false) {
    val p = LocalPal.current
    val (ic, tint) = when (mark) {
        Mark.OK -> Ic.check to p.text2; Mark.CAUTION -> Ic.caution to p.caution; Mark.DANGER -> Ic.danger to p.danger
        Mark.WAIT -> Ic.wait to p.text1; Mark.NONE -> Ic.ring to p.muted
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.relatedGap)) {
        Icon(ic, tint, 20.dp)                                   // icons only at 20 and 24 dp (ICON-06)
        Txt(if (label) text else sentence(text), if (oneLine) T.capMedium else T.capCopyMedium, color = if (mark == Mark.NONE) p.muted else p.text1, maxLines = if (oneLine) 1 else Int.MAX_VALUE)
    }
}

/** A list row with a hairline above (not on the first row). */
@Composable
fun ListRow(first: Boolean = false, minHeight: Dp = S.h56, gap: Dp = S.groupGap, content: @Composable RowScope.() -> Unit) {
    val p = LocalPal.current
    Column {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(p.sep))
        Row(Modifier.fillMaxWidth().heightIn(min = minHeight).padding(vertical = S.s1), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap), content = content)
    }
}

/**
 * A label and its value in a list: side by side ([labelWidth], or the label takes the room left), or, at a very large font
 * size, the value under the label over the full width, so neither breaks inside a word (A11Y-13).
 */
@Composable
fun LabelRow(label: String, first: Boolean = false, labelWidth: Dp? = null, style: TextStyle = T.bodyMedium, value: @Composable () -> Unit) {
    if (large()) Column {
        if (!first) Hairline()
        Column(Modifier.fillMaxWidth().heightIn(min = S.h56).padding(vertical = S.s1), verticalArrangement = Arrangement.Center) { Txt(label, style); value() }
    } else ListRow(first) {
        if (labelWidth != null) { Txt(label, style, modifier = Modifier.width(labelWidth)); Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { value() } }
        else { Txt(label, style, modifier = Modifier.weight(1f)); value() }
    }
}

private val UNITS = listOf("cm", "Hz", "dB", "ms", "%", "µF", "mH", "Ω")
/** A value and its unit are joined by a no-break space (DATA-01); a plain space is still read. */
private fun unitOf(value: String) = UNITS.firstOrNull { value.endsWith("\u00A0$it") || value.endsWith(" $it") }
/** Why a value is "Not read": said once under its label (COPY-10). */
const val NOT_READ_WHY = "The head unit has not sent it yet"

/** Label, − value +. [name] is the spoken name of the steppers when the label is short (Le, Re). */
@Composable
fun StepperRow(label: String, value: String, first: Boolean = false, sub: String? = null, enabled: Boolean = true, small: Boolean = false, name: String? = null, valueWidth: Dp? = null, onDec: () -> Unit, onInc: () -> Unit) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    // a value that is not read says why under the label, unless the label has its own line (COPY-10)
    val why = sub ?: if (value == "Not read") NOT_READ_WHY else null
    // at a very large font size the label and its line go above the steppers, over the full width (A11Y-13)
    if (large()) {
        Column {
            if (!first) Hairline()
            Column(Modifier.fillMaxWidth().padding(vertical = S.s1)) {
                Txt(label); if (why != null) Txt(why, T.cap, p.muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (small) S.relatedGap else S.groupGap, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    StepperControls(label, value, enabled, small, name, valueWidth, onDec, onInc)
                }
            }
        }
        return
    }
    ListRow(first, gap = if (small) S.relatedGap else S.groupGap) {
        Column(Modifier.weight(1f)) { Txt(label); if (why != null) Txt(why, T.cap, p.muted) }
        StepperControls(label, value, enabled, small, name, valueWidth, onDec, onInc)
    }
}

/** − value +, with one fixed value column per list. */
@Composable
private fun StepperControls(label: String, value: String, enabled: Boolean, small: Boolean, name: String?, valueWidth: Dp?, onDec: () -> Unit, onInc: () -> Unit) {
    val p = LocalPal.current
    RoundBtn(Ic.minus, "${name ?: label} down", enabled, onClick = onDec)
    // one fixed, right-aligned value column per list, so the − buttons line up (audit P17, N16); the unit is smaller
    // than the value (P16); "Not read" is a quiet caption (P9); an off row shows its value dimmed (P15)
    val unit = unitOf(value)
    // the value and its smaller unit on one baseline (DATA-02, LAYOUT-17)
    Row(Modifier.width((valueWidth ?: if (small) 84.dp else 148.dp) * fsk()), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        when {
            value == "Not read" -> Txt(value, T.cap, p.muted, maxLines = 1)
            unit != null -> { Txt(value.dropLast(unit.length + 1), (if (small) T.head else T.sub).num(), if (enabled) p.text1 else p.muted, maxLines = 1, modifier = Modifier.alignByBaseline())
                Spacer(Modifier.width(S.s1)); Txt(unit, T.body, p.muted, maxLines = 1, modifier = Modifier.alignByBaseline()) }
            else -> Txt(value, (if (small) T.head else T.sub).num(), if (enabled) p.text1 else p.muted, maxLines = 1)
        }
    }
    RoundBtn(Ic.plus, "${name ?: label} up", enabled, onClick = onInc)
}

/** Value tile: −, label over value, +. */
@Composable
fun ValueTile(label: String, value: String, unit: String, enabled: Boolean, caution: String?, onDec: () -> Unit, onInc: () -> Unit, modifier: Modifier = Modifier,
              decName: String = "Less ${label.lowercase()}", incName: String = "More ${label.lowercase()}", canDec: Boolean = true, canInc: Boolean = true, onEdit: (() -> Unit)? = null) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    // at a very large font size the label goes above the steppers, over the full tile width, so it is not cut (A11Y-13)
    val above = large()
    @Composable fun label(m: Modifier = Modifier) {
        if (caution != null) Row(m, verticalAlignment = Alignment.CenterVertically) { Icon(Ic.caution, p.caution, 20.dp); Spacer(Modifier.width(S.s1)); Txt(caution, T.cap, p.text1, maxLines = 1) }
        else Txt(label, T.cap.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), p.muted, maxLines = 1, modifier = m)          // never broken inside a word
    }
    @Composable fun number(m: Modifier) = Row(m) {
        // the unit is never cut (DATA-45): a long unit is set smaller; value and unit on one baseline (DATA-02)
        Txt(value, T.sub.num(), if (enabled) p.text1 else p.muted, maxLines = 1, cut = false, modifier = Modifier.alignByBaseline()); Spacer(Modifier.width(S.s1))
        Txt(unit, if (unit.length > 3) T.cap else T.body, p.muted, maxLines = 1, cut = false, modifier = Modifier.alignByBaseline().semantics { contentDescription = spokenUnit(unit) })
    }
    // a tap on the value opens a number field for an exact value (COMP-27)
    val edit = if (onEdit != null && enabled) Modifier.focusRing().tap(onClick = onEdit).semantics { contentDescription = "Enter ${label.lowercase()}: $value $unit" } else Modifier
    // radius 18 with 8 dp padding: the round buttons inside stay circles (SURF-21)
    Column(modifier.heightIn(min = S.h64 * fsk()).background(p.control, RoundedCornerShape(Rad.r2)).padding(horizontal = S.s2, vertical = S.s1), verticalArrangement = Arrangement.Center) {
    if (above) {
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
        Column(Modifier.weight(1f).then(edit), horizontalAlignment = Alignment.CenterHorizontally) { label(); number(Modifier) }
        RoundBtn(Ic.plus, incName, enabled && canInc, onClick = onInc)
    }
    }
}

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
fun RadioRow(label: String, checked: Boolean, first: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    // the whole row responds, circle included
    Box(Modifier.fillMaxWidth().focusRing().semantics(mergeDescendants = true) { selected = checked; role = Role.RadioButton; if (!enabled) disabled() }.tap(enabled, Role.RadioButton, onClick)) {
        ListRow(first) {
            // the chosen item: an accent ring and dot; the accent fill is only for the rail tile and the primary (LAYOUT-32)
            Box(Modifier.size(28.dp).clip(CircleShape).border(2.dp, if (checked) p.accent else p.edge, CircleShape), contentAlignment = Alignment.Center) {
                if (checked) Box(Modifier.size(12.dp).clip(CircleShape).background(p.accent))
            }
            Txt(label, T.bodyMedium.trim(), if (enabled) p.text1 else p.muted, Modifier.weight(1f))
        }
    }
}

/** A group of radio rows under its heading; the group is named by the heading (COMP-30). */
@Composable
fun RadioGroup(title: String, content: @Composable () -> Unit) {
    Txt(title, T.head, modifier = Modifier.semantics { heading() })
    Column(Modifier.semantics { contentDescription = title }.selectableGroup()) { content() }
}

@Composable
fun Note(text: String) = Txt(text, T.body, LocalPal.current.text2)       // instructions in body size (TYPE-42)

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier.padding(vertical = S.s2)) { content() }

@Composable
fun Bordered(selected: Boolean, modifier: Modifier = Modifier, fill: Boolean = true, content: @Composable () -> Unit) {
    val p = LocalPal.current
    // the selection is a fill and a 4 dp accent bar at the left edge; the full ring is for focus only (COMP-20)
    Box(modifier.clip(RoundedCornerShape(Rad.r1)).background(if (selected) p.raised else if (fill) p.control else androidx.compose.ui.graphics.Color.Transparent)
        .then(if (selected) Modifier.drawWithContent { drawContent(); drawRect(p.accent, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) } else Modifier)) { content() }
}
