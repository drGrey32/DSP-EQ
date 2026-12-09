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
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
    val speaker = icon("speaker", "M9 2.5h6a3 3 0 0 1 3 3v13a3 3 0 0 1-3 3h-6a3 3 0 0 1-3-3v-13a3 3 0 0 1 3-3z", "M12 11a3.5 3.5 0 1 0 0 7a3.5 3.5 0 1 0 0-7", "M12 5.7a1.3 1.3 0 1 0 0 2.6a1.3 1.3 0 1 0 0-2.6")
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

@Composable
fun Txt(text: String, style: TextStyle = T.body, color: Color = LocalPal.current.text1, weight: FontWeight? = null, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, cut: Boolean = true) =
    Text(text, modifier, color = color, style = if (weight != null) style.copy(fontWeight = weight) else style, maxLines = maxLines,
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

/** Click without the Material ripple (0 ms feedback is a colour change on press, handled by the caller's colours). */
fun Modifier.tap(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier = this.composed {
    // a press shows in the first frame: a flat overlay in the text colour, 0 ms (MOT-23, audit T15)
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val focused by src.collectIsFocusedAsState()
    val tint = LocalPal.current.text1; val ring = LocalPal.current.accent
    // a focus ring for a rotary knob, a D-pad or a keyboard: 2 dp accent, inside the clip (A11Y-03, COMP-40)
    Modifier.drawWithContent { drawContent(); if (pressed) drawRect(tint.copy(alpha = 0.12f))
        if (focused) { val w = 2.dp.toPx(); val r = minOf(size.minDimension / 2, 24.dp.toPx())
            drawRoundRect(ring, androidx.compose.ui.geometry.Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), CornerRadius(r - w / 2), style = Stroke(w)) } }
        .clickable(enabled = enabled, role = role, interactionSource = src, indication = null, onClick = onClick)
}

// ---------- buttons
@Composable
fun Pill(label: String, primary: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier, whileDriving: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled, whileDriving)
    // a minimum height, so a label at a large font size wraps instead of being cut (A11Y-13, LAYOUT-07); a secondary
    // button has an edge at 3:1 (COMP-43); an off one keeps its edge and dims its label (COMP-02)
    Box(modifier.heightIn(min = S.target).defaultMinSize(minWidth = 48.dp).clip(RoundedCornerShape(Rad.r3))
        .background(when { primary && on -> p.accentFill; !on -> Color.Transparent; else -> p.s2 })
        .then(if (primary && on) Modifier else Modifier.border(1.dp, p.edge, RoundedCornerShape(Rad.r3)))
        .tap(on, onClick = onClick).padding(horizontal = 20.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        Txt(label, T.body, color = when { !on -> p.text3; primary -> p.onAccent; else -> p.text1 }, weight = if (primary) W.strong else W.medium, maxLines = 2)
    }
}

@Composable
fun RoundBtn(icon: ImageVector, label: String, enabled: Boolean = true, whileDriving: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled, whileDriving)
    Box(Modifier.size(S.target).clip(CircleShape).background(if (on) p.s3 else Color.Transparent).border(1.dp, p.edge, CircleShape)
        .semantics { contentDescription = label; if (!on) disabled() }.tap(on, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, if (on) p.text1 else p.text3)
    }
}

/** Segmented control and tabs: 44 dp segments in a 48 dp track. */
@Composable
fun Seg(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, disabled: Set<Int> = emptySet(), fill: Boolean = false, name: String = "", tabs: Boolean = false,
        whileDriving: Boolean = tabs, height: Dp = 44.dp) {
    val p = LocalPal.current
    val held = !live(true, whileDriving)
    // the track has an edge at 3:1; the selected segment has a text-coloured edge, not a tone step only (COMP-43, SURF-12)
    Row(modifier.clip(RoundedCornerShape(Rad.r3)).background(p.s2).border(1.dp, p.edge, RoundedCornerShape(Rad.r3)).padding(2.dp)
        .semantics { contentDescription = name }.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected; val dis = i in disabled || held
            Box((if (fill) Modifier.weight(1f) else Modifier).heightIn(min = height).defaultMinSize(minWidth = 48.dp).clip(RoundedCornerShape(Rad.r3))
                .background(if (on) p.s3 else Color.Transparent).then(if (on) Modifier.border(1.dp, p.text2, RoundedCornerShape(Rad.r3)) else Modifier)
                .semantics { this.selected = on; if (dis) disabled() }
                .tap(!dis, if (tabs) Role.Tab else Role.Button) { onSelect(i) }.padding(horizontal = 12.dp, vertical = 2.dp), contentAlignment = Alignment.Center) {
                Txt(o, T.body, color = if (dis) p.text3 else if (on) p.text1 else p.text2, weight = W.medium, maxLines = 2)
            }
        }
    }
}

/** Switch with its word (On/Off or a name); the knob carries the only shadow on the control. */
@Composable
fun Toggle(on: Boolean, name: String, word: String = if (on) "On" else "Off", enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    Row(Modifier.heightIn(min = S.target).semantics { contentDescription = name; toggleableState = ToggleableState(on); role = Role.Switch }
        .tap(enabled, Role.Switch) { onChange(!on) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(48.dp).height(28.dp).clip(RoundedCornerShape(Rad.r2)).background(if (on) p.text1 else p.trk).border(1.dp, if (on) Color.Transparent else p.edge, RoundedCornerShape(Rad.r2)).alpha(if (enabled) 1f else 0.45f)) {
            Box(Modifier.offset(x = if (on) 23.dp else 3.dp, y = 3.dp).size(22.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(if (on) p.bg else p.knob))   // on: a neutral track, not the accent (COL-21)
        }
        Txt(word, T.body, color = if (!enabled) p.text3 else if (on) p.text1 else p.text2, weight = W.medium)
    }
}

/** Status: shape + word. Caution = triangle, danger = octagon. */
@Composable
fun Status(mark: Mark, text: String, oneLine: Boolean = false) {
    val p = LocalPal.current
    val (ic, tint) = when (mark) {
        Mark.OK -> Ic.check to p.text2; Mark.CAUTION -> Ic.caution to p.caution; Mark.DANGER -> Ic.danger to p.danger
        Mark.WAIT -> Ic.wait to p.text1; Mark.NONE -> Ic.ring to p.text3
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(ic, tint, 20.dp)                                   // icons only at 20 and 24 dp (ICON-06)
        Txt(text, T.cap, color = if (mark == Mark.NONE) p.text3 else p.text1, weight = W.medium, maxLines = if (oneLine) 1 else Int.MAX_VALUE)
    }
}

/** A list row with a hairline above (not on the first row). */
@Composable
fun ListRow(first: Boolean = false, minHeight: Dp = 56.dp, gap: Dp = 16.dp, content: @Composable RowScope.() -> Unit) {
    val p = LocalPal.current
    Column {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(p.sep))
        Row(Modifier.fillMaxWidth().heightIn(min = minHeight).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap), content = content)
    }
}

private val UNITS = listOf("cm", "Hz", "dB", "ms", "%", "µF", "mH", "Ω")

/** Label, − value +. [name] is the spoken name of the steppers when the label is short (Le, Re). */
@Composable
fun StepperRow(label: String, value: String, first: Boolean = false, sub: String? = null, enabled: Boolean = true, small: Boolean = false, name: String? = null, valueWidth: Dp? = null, onDec: () -> Unit, onInc: () -> Unit) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    ListRow(first, gap = if (small) 8.dp else 16.dp) {
        Column(Modifier.weight(1f)) { Txt(label); if (sub != null) Txt(sub, T.cap, p.text3) }
        RoundBtn(Ic.minus, "${name ?: label} down", enabled, onClick = onDec)
        // one fixed, right-aligned value column per list, so the − buttons line up (audit P17, N16); the unit is smaller
        // than the value (P16); "Not read" is a quiet caption (P9); an off row shows its value dimmed (P15)
        val unit = UNITS.firstOrNull { value.endsWith(" $it") }
        Row(Modifier.width((valueWidth ?: if (small) 84.dp else 148.dp) * fsk()), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
            when {
                value == "Not read" -> Txt(value, T.cap, p.text3, maxLines = 1)
                unit != null -> { Txt(value.removeSuffix(" $unit"), (if (small) T.head else T.sub).num(), if (enabled) p.text1 else p.text3, maxLines = 1)
                    Spacer(Modifier.width(4.dp)); Txt(unit, T.body, p.text3, maxLines = 1) }
                else -> Txt(value, (if (small) T.head else T.sub).num(), if (enabled) p.text1 else p.text3, maxLines = 1)
            }
        }
        RoundBtn(Ic.plus, "${name ?: label} up", enabled, onClick = onInc)
    }
}

/** Value tile: −, label over value, +. */
@Composable
fun ValueTile(label: String, value: String, unit: String, enabled: Boolean, caution: String?, onDec: () -> Unit, onInc: () -> Unit, modifier: Modifier = Modifier,
              decName: String = "Less ${label.lowercase()}", incName: String = "More ${label.lowercase()}", canDec: Boolean = true, canInc: Boolean = true, onEdit: (() -> Unit)? = null) {
    val p = LocalPal.current
    @Suppress("NAME_SHADOWING") val enabled = live(enabled)
    Row(modifier.heightIn(min = 64.dp * fsk()).clip(RoundedCornerShape(Rad.r1)).background(p.s2).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // a stepper at its limit is off (audit T15)
        RoundBtn(Ic.minus, decName, enabled && canDec, onClick = onDec)
        // a tap on the value opens a number field for an exact value (COMP-27)
        Column(Modifier.weight(1f).then(if (onEdit != null && enabled) Modifier.tap(onClick = onEdit).semantics { contentDescription = "Enter ${label.lowercase()}: $value $unit" } else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (caution != null) Row(verticalAlignment = Alignment.CenterVertically) { Icon(Ic.caution, p.caution, 20.dp); Spacer(Modifier.width(4.dp)); Txt(caution, T.cap, p.text1, maxLines = 1) }
            else Txt(label, T.cap, p.text3, maxLines = 1)          // never broken inside a word
            Row(verticalAlignment = Alignment.Bottom) {
                // the unit is never cut (DATA-45): a long unit is set smaller
                Txt(value, T.sub.num(), if (enabled) p.text1 else p.text3, maxLines = 1, cut = false); Spacer(Modifier.width(4.dp))
                Txt(unit, if (unit.length > 3) T.cap else T.body, p.text3, maxLines = 1, cut = false)
            }
        }
        RoundBtn(Ic.plus, incName, enabled && canInc, onClick = onInc)
    }
}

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
    Box(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { selected = checked; role = Role.RadioButton; if (!enabled) disabled() }.tap(enabled, Role.RadioButton, onClick)) {
        ListRow(first) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(if (checked) p.accentFill else Color.Transparent).then(if (checked) Modifier else Modifier.border(2.dp, p.edge, CircleShape)), contentAlignment = Alignment.Center) {
                if (checked) Box(Modifier.size(12.dp).clip(CircleShape).background(p.onAccent))
            }
            Txt(label, T.body, if (enabled) p.text1 else p.text3, W.medium, Modifier.weight(1f))
        }
    }
}

@Composable
fun Note(text: String) = Txt(text, T.body, LocalPal.current.text2)       // instructions in body size (TYPE-42)

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier.padding(vertical = 8.dp)) { content() }

@Composable
fun Bordered(selected: Boolean, modifier: Modifier = Modifier, fill: Boolean = true, content: @Composable () -> Unit) {
    val p = LocalPal.current
    // the selection is a fill and a 4 dp accent bar at the left edge; the full ring is for focus only (COMP-20)
    Box(modifier.clip(RoundedCornerShape(Rad.r1)).background(if (selected) p.s3 else if (fill) p.s2 else androidx.compose.ui.graphics.Color.Transparent)
        .then(if (selected) Modifier.drawWithContent { drawContent(); drawRect(p.accent, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) } else Modifier)) { content() }
}
