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
    val system = icon("system", "M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12", "M16 4a2 2 0 1 0 0 4a2 2 0 1 0 0-4", "M10 10a2 2 0 1 0 0 4a2 2 0 1 0 0-4", "M18 16a2 2 0 1 0 0 4a2 2 0 1 0 0-4")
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
fun Txt(text: String, style: TextStyle = T.body, color: Color = LocalPal.current.text1, weight: FontWeight? = null, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
    Text(text, modifier, color = color, style = if (weight != null) style.copy(fontWeight = weight) else style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/** Click without the Material ripple (0 ms feedback is a colour change on press, handled by the caller's colours). */
fun Modifier.tap(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier = this.composed {
    // a press shows in the first frame: a flat overlay in the text colour, 0 ms (MOT-23, audit T15)
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val tint = LocalPal.current.text1
    Modifier.drawWithContent { drawContent(); if (pressed) drawRect(tint.copy(alpha = 0.12f)) }
        .clickable(enabled = enabled, role = role, interactionSource = src, indication = null, onClick = onClick)
}

// ---------- buttons
@Composable
fun Pill(label: String, primary: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(modifier.height(S.target).defaultMinSize(minWidth = 48.dp).clip(RoundedCornerShape(Rad.r3))
        .background(when { !enabled -> Color.Transparent; primary -> p.accentFill; else -> p.s2 })
        .tap(enabled, onClick = onClick).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        Txt(label, T.body, color = when { !enabled -> p.text3; primary -> p.onAccent; else -> p.text1 }, weight = if (primary) W.strong else W.medium, maxLines = 1)
    }
}

@Composable
fun RoundBtn(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(Modifier.size(S.target).alpha(if (enabled) 1f else 0.35f).clip(CircleShape).background(p.s3)
        .semantics { contentDescription = label; if (!enabled) disabled() }.tap(enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, p.text1)
    }
}

/** Segmented control and tabs: 44 dp segments in a 48 dp track. */
@Composable
fun Seg(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, disabled: Set<Int> = emptySet(), fill: Boolean = false, name: String = "", tabs: Boolean = false) {
    val p = LocalPal.current
    Row(modifier.clip(RoundedCornerShape(Rad.r3)).background(p.s2).padding(2.dp).semantics { contentDescription = name },
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected; val dis = i in disabled
            Box((if (fill) Modifier.weight(1f) else Modifier).height(44.dp).defaultMinSize(minWidth = 48.dp).clip(RoundedCornerShape(Rad.r3))
                .background(if (on) p.s3 else Color.Transparent).semantics { this.selected = on; if (dis) disabled() }
                .tap(!dis, if (tabs) Role.Tab else Role.Button) { onSelect(i) }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Txt(o, T.body, color = if (dis) p.text3.copy(alpha = 0.6f) else if (on) p.text1 else p.text2, weight = W.medium, maxLines = 1)
            }
        }
    }
}

/** Switch with its word (On/Off or a name); the knob carries the only shadow on the control. */
@Composable
fun Toggle(on: Boolean, name: String, word: String = if (on) "On" else "Off", enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.height(S.target).semantics { contentDescription = name; toggleableState = ToggleableState(on); role = Role.Switch }
        .tap(enabled, Role.Switch) { onChange(!on) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(48.dp).height(28.dp).clip(RoundedCornerShape(Rad.r2)).background(if (on) p.accentFill else p.trk).alpha(if (enabled) 1f else 0.45f)) {
            Box(Modifier.offset(x = if (on) 23.dp else 3.dp, y = 3.dp).size(22.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(p.knob))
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
        Mark.WAIT -> Ic.wait to p.text1; Mark.NONE -> Ic.minus to p.text3
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(ic, tint, 22.dp)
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
    ListRow(first, gap = if (small) 8.dp else 16.dp) {
        Column(Modifier.weight(1f)) { Txt(label); if (sub != null) Txt(sub, T.cap, p.text3) }
        RoundBtn(Ic.minus, "${name ?: label} down", enabled, onDec)
        // one fixed, right-aligned value column per list, so the − buttons line up (audit P17, N16); the unit is smaller
        // than the value (P16); "Not read" is a quiet caption (P9); an off row shows its value dimmed (P15)
        val unit = UNITS.firstOrNull { value.endsWith(" $it") }
        Row(Modifier.width((valueWidth ?: if (small) 84.dp else 148.dp) * fsk()), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
            when {
                value == "Not read" -> Txt(value, T.cap, p.text3, maxLines = 1)
                unit != null -> { Txt(value.removeSuffix(" $unit"), if (small) T.head else T.sub, if (enabled) p.text1 else p.text3, maxLines = 1)
                    Spacer(Modifier.width(4.dp)); Txt(unit, T.body, p.text3, maxLines = 1) }
                else -> Txt(value, if (small) T.head else T.sub, if (enabled) p.text1 else p.text3, maxLines = 1)
            }
        }
        RoundBtn(Ic.plus, "${name ?: label} up", enabled, onInc)
    }
}

/** Value tile: −, label over value, +. */
@Composable
fun ValueTile(label: String, value: String, unit: String, enabled: Boolean, caution: String?, onDec: () -> Unit, onInc: () -> Unit, modifier: Modifier = Modifier,
              decName: String = "Less ${label.lowercase()}", incName: String = "More ${label.lowercase()}", canDec: Boolean = true, canInc: Boolean = true) {
    val p = LocalPal.current
    Row(modifier.height(64.dp * fsk()).clip(RoundedCornerShape(Rad.r1)).background(p.s2).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // a stepper at its limit is off (audit T15)
        RoundBtn(Ic.minus, decName, enabled && canDec, onDec)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (caution != null) Row(verticalAlignment = Alignment.CenterVertically) { Icon(Ic.caution, p.caution, 15.dp); Spacer(Modifier.width(4.dp)); Txt(caution, T.cap, p.text1, maxLines = 1) }
            else Txt(label, T.cap, p.text3)
            Row(verticalAlignment = Alignment.Bottom) {
                Txt(value, T.sub, if (enabled) p.text1 else p.text3, maxLines = 1); Spacer(Modifier.width(4.dp)); Txt(unit, T.body, p.text3)
            }
        }
        RoundBtn(Ic.plus, incName, enabled && canInc, onInc)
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
    // the whole row responds, circle included
    Box(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { selected = checked; role = Role.RadioButton; if (!enabled) disabled() }.tap(enabled, Role.RadioButton, onClick)) {
        ListRow(first) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(if (checked) p.accentFill else p.s3), contentAlignment = Alignment.Center) {
                if (checked) Box(Modifier.size(12.dp).clip(CircleShape).background(p.onAccent))
            }
            Txt(label, T.body, if (enabled) p.text1 else p.text3, W.medium, Modifier.weight(1f))
        }
    }
}

@Composable
fun Note(text: String) = Txt(text, T.cap, LocalPal.current.text2)

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Box(modifier.padding(vertical = 8.dp)) { content() }

@Composable
fun Bordered(selected: Boolean, modifier: Modifier = Modifier, fill: Boolean = true, content: @Composable () -> Unit) {
    val p = LocalPal.current
    Box(modifier.clip(RoundedCornerShape(Rad.r1)).background(if (selected) p.s3 else if (fill) p.s2 else androidx.compose.ui.graphics.Color.Transparent)
        .then(if (selected) Modifier.border(2.dp, p.accent, RoundedCornerShape(Rad.r1)) else Modifier)) { content() }
}
