package com.soundstage.dsp.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/*
 * Glass components (DESIGN.md 10.29.4, the iPadOS 26 model): the inset grouped section and its rows, the Advanced row, the
 * iOS stepper and switch, the pop-up button and its menu. The gallery (design/Gallery.dc.html) shows each one; the tokens
 * are the Night drive tokens (10.2), the motion the Glass springs (10.29.6).
 */

/** Motion "Off" (MOT-09): no animation at all; provided by the app root. [LocalReduced] is true for "Reduced" and "Off". */
val LocalMotionOff = compositionLocalOf { false }

/**
 * The spring for what moves after the first frame has shown the result (the segmented thumb, the switch knob, the press
 * scale, the chevron): [Motion.snap]; with reduced motion or Motion "Off" no movement (DESIGN.md 10.29.6).
 */
@Composable
fun <T> snapSpec(): AnimationSpec<T> = if (LocalReduced.current) androidx.compose.animation.core.snap() else Motion.snap()

/**
 * The spring for what comes and goes (the sheet, the menu, Advanced): [Motion.smooth]; with reduced motion a 150 ms
 * crossfade, with Motion "Off" none (DESIGN.md 10.29.6).
 */
@Composable
fun <T> smoothSpec(): AnimationSpec<T> = when { LocalMotionOff.current -> androidx.compose.animation.core.snap()
    LocalReduced.current -> tween(Motion.reducedFade, easing = Motion.easeInOut); else -> Motion.smooth() }

/** The fill of a section box: `--s1` on a page, one step up (`--s2`) inside a sheet, which is `--s1` itself. */
val LocalSectionFill = compositionLocalOf { Color.Unspecified }

/** A capsule: radius round (DESIGN.md 10.29.4). */
val Capsule = RoundedCornerShape(percent = 50)

/**
 * The focus ring of a control inside a clipped box (a row of a section, a stepper half): 2 dp accent, drawn 2 dp inside the
 * edge, so the box's clip never cuts it (A11Y-03).
 */
fun Modifier.focusRingInside(radius: Dp = Rad.r1): Modifier = composedRing(radius)
@Suppress("UnnecessaryComposedModifier")
private fun Modifier.composedRing(radius: Dp): Modifier = this.composed {
    var focused by remember { mutableStateOf(false) }
    val ring = LocalPal.current.accent
    Modifier.onFocusChanged { focused = it.isFocused }.drawWithContent { drawContent()
        if (focused) { val w = 2.dp.toPx(); val o = w * 1.5f
            drawRoundRect(ring, Offset(o, o), Size(size.width - 2 * o, size.height - 2 * o), CornerRadius((radius.toPx() - o).coerceAtLeast(0f)), style = Stroke(w)) } }
}

/**
 * Rows stacked with a hairline `--sep` between two rows that show, inset 16 dp at the leading side (DESIGN.md 10.29.4). A row
 * of height 0 (a dependent row while its switch is off) has no hairline.
 */
@Composable
fun Rows(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val p = LocalPal.current
    val lines = remember { IntArray(64) }
    val count = remember { IntArray(1) }
    Layout(content, modifier.drawWithContent { drawContent()
        val inset = S.group.toPx(); val h = 1.dp.toPx()
        for (i in 0 until count[0]) drawRect(p.sep, Offset(inset, lines[i].toFloat()), Size(size.width - inset, h)) }) { ms, c ->
        val cc = c.copy(minHeight = 0)
        val ps = ms.map { it.measure(cc) }
        val w = if (c.hasBoundedWidth) c.maxWidth else (ps.maxOfOrNull { it.width } ?: 0)
        val h = ps.sumOf { it.height }.coerceIn(c.minHeight, c.maxHeight)
        layout(w, h) {
            var y = 0; var n = 0; var any = false
            ps.forEach { pl -> if (pl.height > 0) { if (any && n < lines.size) lines[n++] = y; any = true }; pl.place(0, y); y += pl.height }
            count[0] = n
        }
    }
}

/**
 * An inset grouped list (DESIGN.md 10.29.4): an optional header (15 sp, weight 560, `--text-2`, 16 dp from the box edge, 8 dp
 * above the box) with an optional trailing text button ([action], "Reset"); a box with `--s1` fill, radius 24, no edge and no
 * shadow; [footer] a caption under the box. The header names the group for TalkBack (COMP-30).
 */
@Composable
fun Section(header: String? = null, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null, footer: (@Composable () -> Unit)? = null,
            content: @Composable () -> Unit) {
    val p = LocalPal.current
    Column(modifier.fillMaxWidth()) {
        // the header 8 dp above the box; a trailing text button (48 dp) sits on the header line: its centre is moved down to the
        // centre of the header text, and its target hangs into the 8 dp under it, never above the section (A11Y-02)
        if (header != null || action != null) Row(Modifier.fillMaxWidth().padding(start = S.group), verticalAlignment = Alignment.Bottom) {
            Txt(header ?: "", T.capMedium, p.text2, modifier = Modifier.weight(1f).padding(bottom = S.related).semantics { heading() })
            if (action != null) Box(Modifier.layout { m, k -> val pl = m.measure(k.copy(minHeight = 0))
                // the button's centre on the header text's centre: half the 48 dp less half a caption line and the 8 dp gap
                val down = (pl.height / 2 - (T.capMedium.lineHeight.toPx() / 2 + S.related.toPx())).toInt().coerceAtLeast(0)
                layout(pl.width, pl.height - down) { pl.place(0, 0) } }) { action() }
        }
        val fill = LocalSectionFill.current.takeIf { it != Color.Unspecified } ?: p.layer
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Rad.r3)).background(fill)) { Rows(Modifier.fillMaxWidth()) { content() } }
        if (footer != null) Box(Modifier.fillMaxWidth().padding(start = S.group, end = S.group, top = S.related)) { footer() }
    }
}

/** A caption under a section (a caution, an example note): `--text-2`. */
@Composable
fun FooterText(text: String) = Txt(text, T.cap, LocalPal.current.text2)

/**
 * A row of a section (DESIGN.md 10.29.4): 48 dp (64 with [sub]), 16 dp inside; the label at the left (18 sp, weight 450,
 * `--text-1`), [value] in `--text-2`, then [trailing] (the row's control). With [onClick] the whole row is the target and ends
 * with a chevron when [chevron]. At a very large font size the control goes under the label (A11Y-13).
 */
@Composable
fun GroupRow(label: String, modifier: Modifier = Modifier, sub: String? = null, value: String? = null, chevron: Boolean = false, enabled: Boolean = true,
             name: String? = null, onClick: (() -> Unit)? = null, labelColor: Color = Color.Unspecified, subColor: Color = Color.Unspecified,
             trailing: (@Composable RowScope.() -> Unit)? = null) {
    val p = LocalPal.current
    val on = if (onClick != null) live(enabled) else enabled
    val tapM = if (onClick == null) Modifier else Modifier.focusRingInside(Rad.r1).semantics(mergeDescendants = true) { if (name != null) contentDescription = name; if (!on) disabled() }
        .tap(on, ground = Ground.LAYER, onClick = onClick)
    val lc = if (labelColor != Color.Unspecified) labelColor else if (on) p.text1 else p.muted
    @Composable fun labelCol(m: Modifier) = Column(m) { Txt(label, T.label, lc); if (sub != null) Txt(sub, T.cap, if (subColor != Color.Unspecified) subColor else p.text2) }
    @Composable fun RowScope.ends() {
        if (value != null) Txt(value, T.label.numIn(value), if (on) p.text2 else p.muted, cut = false)
        trailing?.invoke(this)
        if (chevron) Icon(Ic.chevron, p.muted, 20.dp)
    }
    if (large() && (trailing != null || value != null)) Column(modifier.fillMaxWidth().heightIn(min = S.rowTwo).then(tapM).padding(horizontal = S.group, vertical = S.related), verticalArrangement = Arrangement.spacedBy(S.tight)) {
        labelCol(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset, Alignment.End)) { ends() }
    }
    else SideOrStack(modifier.fillMaxWidth().heightIn(min = if (sub != null) S.rowTwo else S.rowOne).then(tapM).padding(horizontal = S.group, vertical = S.tight),
        { labelCol(Modifier) }, { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) { ends() } })
}

/**
 * The label and the row's control side by side; when the control leaves the label less than its words need (a segmented
 * control in a narrow column at font size 1.25), the control goes under the label, at the end, so no word breaks inside
 * itself (A11Y-13, LAYOUT-06).
 */
@Composable
fun SideOrStack(modifier: Modifier, label: @Composable () -> Unit, control: @Composable () -> Unit) {
    Layout({ Box { label() }; Box { control() } }, modifier) { ms, k ->
        val gap = S.inset.roundToPx()
        val free = k.copy(minWidth = 0, minHeight = 0)
        val ctl = ms[1].measure(free)
        val need = minOf(ms[0].maxIntrinsicWidth(k.maxHeight), 160.dp.roundToPx())
        val side = ctl.width + gap + need <= k.maxWidth || ctl.width == 0
        if (side) {
            val lab = ms[0].measure(free.copy(maxWidth = (k.maxWidth - gap - ctl.width).coerceAtLeast(0)))
            val h = maxOf(lab.height, ctl.height, k.minHeight)
            layout(k.maxWidth, h) { lab.place(0, (h - lab.height) / 2); ctl.place(k.maxWidth - ctl.width, (h - ctl.height) / 2) }
        } else {
            val lab = ms[0].measure(free)
            val h = maxOf(lab.height + S.tight.roundToPx() + ctl.height, k.minHeight)
            layout(k.maxWidth, h) { lab.place(0, 0); ctl.place(k.maxWidth - ctl.width, lab.height + S.tight.roundToPx()) }
        }
    }
}

/** A row that is one control over the full width (a segmented control the section header names: Loudness). */
@Composable
fun ControlRow(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = S.rowOne).padding(horizontal = S.group, vertical = S.tight),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset), content = content)

/** A row action in the accent (an iOS action row: "Load", "Read again"); [destructive] in `--danger` ("Delete preset"). */
@Composable
fun ActionRow(label: String, enabled: Boolean = true, destructive: Boolean = false, name: String? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled)
    Box(Modifier.fillMaxWidth().heightIn(min = S.rowOne).focusRingInside(Rad.r1).semantics(mergeDescendants = true) { role = Role.Button; if (name != null) contentDescription = name; if (!on) disabled() }
        .tap(on, ground = Ground.LAYER, onClick = onClick).padding(horizontal = S.group, vertical = S.tight), contentAlignment = Alignment.CenterStart) {
        Txt(label, T.label, if (!on) p.muted else if (destructive) p.danger else p.accent)
    }
}

/**
 * The iOS switch (DESIGN.md 10.29.4): a 52 × 32 dp capsule, on `--accent-fill`, off `--trk`; a white 28 dp knob with its shadow
 * that slides on [Motion.snap] after the first frame shows the new state (MOT-03).
 */
@Composable
fun IosSwitch(on: Boolean, enabled: Boolean) {
    val p = LocalPal.current
    val x by androidx.compose.animation.core.animateDpAsState(if (on) 22.dp else 2.dp, snapSpec(), label = "knob")
    Box(Modifier.size(52.dp, 32.dp)) {
        Box(Modifier.matchParentSize().clip(Capsule).background(if (on) (if (enabled) p.accentFill else p.edge) else p.track))
        // only the track is clipped, so the knob's shadow is whole (SURF-27)
        Box(Modifier.offset(x = x, y = 2.dp).size(28.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(p.knob))
    }
}

/**
 * The iOS stepper (DESIGN.md 10.29.4): one capsule 104 × 48 dp of two 52 dp halves, − and +, a hairline between, fill `--s2`.
 * A half at its limit is off (J5). Each half is its own 48 dp target with its spoken name.
 */
@Composable
fun IosStepper(decName: String, incName: String, enabled: Boolean, canDec: Boolean = true, canInc: Boolean = true, onDec: () -> Unit, onInc: () -> Unit) {
    val p = LocalPal.current
    // the hairline is drawn over the join of the two 52 dp halves, so each half keeps its 52 dp
    Row(Modifier.size(104.dp, S.h48).drawWithContent { drawContent(); val w = 1.dp.toPx(); val h = 24.dp.toPx()
        drawRect(p.sep, Offset(size.width / 2 - w / 2, (size.height - h) / 2), Size(w, h)) }, verticalAlignment = Alignment.CenterVertically) {
        StepHalf(Ic.minus, decName, enabled && canDec, RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50), onDec)
        StepHalf(Ic.plus, incName, enabled && canInc, RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50), onInc)
    }
}

@Composable
private fun RowScope.StepHalf(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, enabled: Boolean, shape: RoundedCornerShape, onClick: () -> Unit) {
    val p = LocalPal.current
    val on = live(enabled)
    Box(Modifier.weight(1f).fillMaxHeight().focusRing(Rad.r1).clip(shape).background(p.control).semantics { contentDescription = name; if (!on) disabled() }
        .tap(on, onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, if (on) p.text1 else p.muted, 20.dp) }
}

/**
 * The Advanced row (DESIGN.md 10.29.4): the last row of a section, "Advanced" with a chevron that turns 90° on [Motion.snap];
 * the less-used rows open under it in place (expand and fade on [Motion.smooth]). Emits the row and the rows under it.
 */
@Composable
fun Advanced(section: String, open: Boolean, onToggle: (Boolean) -> Unit, content: @Composable () -> Unit) {
    val p = LocalPal.current
    val turn by animateFloatAsState(if (open) 90f else 0f, snapSpec(), label = "chevron")
    Row(Modifier.fillMaxWidth().heightIn(min = S.rowOne).focusRingInside(Rad.r1)
        .semantics(mergeDescendants = true) { contentDescription = "$section, advanced"; stateDescription = if (open) "Expanded" else "Collapsed" }
        .tap(ground = Ground.LAYER) { onToggle(!open) }.padding(horizontal = S.group, vertical = S.tight), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(S.inset)) {
        Txt("Advanced", T.label, p.text1, modifier = Modifier.weight(1f))
        Icon(Ic.chevron, p.muted, 20.dp, Modifier.graphicsLayer { rotationZ = turn })
    }
    Reveal(open, instantWhenReduced = false) { Rows(Modifier.fillMaxWidth()) { content() } }
}

/**
 * Rows that show only while [visible] (a dependent row under its switch, the Advanced rows): they open and close on
 * [Motion.smooth] (expand and fade, MOT-48); with reduced motion at once or with a 150 ms fade, with Motion "Off" at once
 * (DESIGN.md 10.29.6).
 */
@Composable
fun Reveal(visible: Boolean, instantWhenReduced: Boolean = true, content: @Composable () -> Unit) {
    val reduced = LocalReduced.current; val off = LocalMotionOff.current
    val enter: EnterTransition = when { off || (reduced && instantWhenReduced) -> EnterTransition.None
        reduced -> fadeIn(tween(Motion.reducedFade, easing = Motion.easeOut))
        else -> expandVertically(Motion.smooth(), Alignment.Top) + fadeIn(Motion.smooth()) }
    val exit: ExitTransition = when { off || (reduced && instantWhenReduced) -> ExitTransition.None
        reduced -> fadeOut(tween(Motion.reducedFade, easing = Motion.easeInOut))
        else -> shrinkVertically(Motion.smooth(), Alignment.Top) + fadeOut(Motion.smooth()) }
    AnimatedVisibility(visible, enter = enter, exit = exit) { content() }
}

/**
 * The layer of a menu that grows from its button (DESIGN.md 10.29.4): scale 0.92 → 1 and fade on [Motion.smooth]; with reduced
 * motion a 150 ms fade, with Motion "Off" at once. Returns whether it is drawn and its progress 0..1.
 */
@Composable
fun growLayer(open: Boolean): Pair<Boolean, androidx.compose.runtime.State<Float>> {
    val a = remember { Animatable(0f) }
    var present by remember { mutableStateOf(open) }
    if (open && !present) present = true
    val spec = smoothSpec<Float>()
    LaunchedEffect(open) {
        if (open) a.animateTo(1f, spec) else { a.animateTo(0f, spec); present = false }
    }
    return present to a.asState()
}

/**
 * A menu: a floating plate `--float`, radius 24, ring and shadow, that grows from its button ([growLayer]); Back, Escape or a
 * tap outside closes it. [content] gets whether the menu is live (no tap acts while it closes).
 */
@Composable
fun GlassMenu(open: Boolean, close: () -> Unit, name: String, minWidth: Dp = 240.dp, maxWidth: Dp = 600.dp, gap: Dp = S.tight,
              content: @Composable ColumnScope.(live: Boolean) -> Unit) {
    val p = LocalPal.current
    val (present, k) = growLayer(open)
    if (!present) return
    val reduced = LocalReduced.current
    val gapPx = with(androidx.compose.ui.platform.LocalDensity.current) { gap.roundToPx() }
    val first = remember { FocusRequester() }
    val shape = RoundedCornerShape(Rad.r3)
    Popup(popupPositionProvider = MenuPosition(gapPx), onDismissRequest = { if (open) close() },
        properties = PopupProperties(focusable = open, dismissOnBackPress = true, dismissOnClickOutside = true)) {
        Column(Modifier.graphicsLayer { val v = k.value; alpha = v.coerceIn(0f, 1f); val sc = if (reduced) 1f else 0.92f + 0.08f * v
                scaleX = sc; scaleY = sc; transformOrigin = TransformOrigin(0.5f, 0f) }
            .widthIn(min = minWidth * fsk(), max = maxWidth * fsk()).heightIn(max = 480.dp).shadow(6.dp, shape, clip = false).background(p.float, shape).border(1.dp, p.ring, shape)
            .onPreviewKeyEvent { e -> if (e.key == androidx.compose.ui.input.key.Key.Escape) { close(); true } else false }
            .focusRequester(first).verticalScroll(rememberScrollState()).padding(S.tight).semantics { contentDescription = name }.selectableGroup()) { content(open) }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }
}

/** The menu under its button, or above it when there is no room below; kept inside the window. */
private class MenuPosition(val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = anchorBounds.left.coerceAtMost(windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val below = anchorBounds.bottom + gap
        val y = if (below + popupContentSize.height <= windowSize.height) below else (anchorBounds.top - gap - popupContentSize.height).coerceAtLeast(0)
        return IntOffset(x, y)
    }
}

/** A menu row (DESIGN.md 10.29.4): 48 dp with a leading check on the chosen item; [sub] a caption (why an item is off). */
@Composable
fun MenuItem(label: String, checked: Boolean, live: Boolean, enabled: Boolean = true, sub: String? = null, radio: Boolean = true, name: String? = null,
             trailing: (@Composable RowScope.() -> Unit)? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().heightIn(min = S.h48).focusRing(Rad.r1).clip(RoundedCornerShape(Rad.r1))
        .semantics(mergeDescendants = true) { if (radio) { selected = checked; role = Role.RadioButton }; if (name != null) contentDescription = name; if (!enabled) disabled() }
        .tap(enabled && live, if (radio) Role.RadioButton else Role.Button, ground = Ground.RAISED, onClick = onClick)
        .padding(start = S.inset), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.inset)) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { if (checked) Icon(Ic.check, p.accent, 20.dp) }
        Column(Modifier.weight(1f).padding(top = S.tight, bottom = S.tight, end = S.inset)) {
            Txt(label, if (checked) T.labelMedium else T.label, if (enabled) p.text1 else p.muted)
            if (sub != null) Txt(sub, T.cap, p.text2) }
        trailing?.invoke(this)
    }
}

/**
 * The pop-up button (DESIGN.md 10.29.4): a capsule with the current value and an up-down chevron; it opens a menu of
 * [options] with a check on the chosen one. [prefix] names the value on the button ("Spectrum: Media"); [subs] says why an
 * option is off.
 */
@Composable
fun PopupButton(name: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, prefix: String = "",
                enabled: Boolean = true, disabled: Set<Int> = emptySet(), subs: Map<Int, String> = emptyMap()) {
    val p = LocalPal.current
    var open by remember { mutableStateOf(false) }
    val on = live(enabled)
    val value = options.getOrNull(selected) ?: ""
    val me = remember { FocusRequester() }
    Box {
        Row(modifier.heightIn(min = S.h48).focusRequester(me).focusRing(S.h48 / 2).clip(Capsule).background(if (open) p.selFill else p.control)
            .semantics(mergeDescendants = true) { contentDescription = "$name: $value"; role = Role.DropdownList; stateDescription = if (open) "Expanded" else "Collapsed"; if (!on) disabled() }
            .tap(on, scale = true) { open = !open }.padding(start = S.group, end = S.inset), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Txt(prefix + value, T.labelMedium.trim(), if (on) p.text1 else p.muted, maxLines = 2)
            Icon(Ic.upDown, if (on) p.text2 else p.muted, 20.dp)
        }
        GlassMenu(open, { open = false }, name, minWidth = 200.dp) { live ->
            options.forEachIndexed { i, o -> MenuItem(o, i == selected, live, enabled = i !in disabled, sub = subs[i]) { open = false; onSelect(i); runCatching { me.requestFocus() } } }
        }
    }
}

/** A plain menu of actions under a capsule button ("Import": File, QR image). */
@Composable
fun MenuButton(label: String, items: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Pill(label, enabled = enabled, icon = Ic.chevronDown, iconEnd = true, modifier = Modifier.semantics { stateDescription = if (open) "Expanded" else "Collapsed" }) { open = !open }
        GlassMenu(open, { open = false }, label, minWidth = 200.dp) { live ->
            items.forEach { (l, go) -> MenuItem(l, false, live, radio = false) { open = false; go() } }
        }
    }
}

/** A Glass row with a switch: the whole row, label included, is the target (COMP-42). */
@Composable
fun SwitchGroupRow(label: String, on: Boolean, name: String = label, enabled: Boolean = true, sub: String? = null, onChange: (Boolean) -> Unit) =
    SwitchRow(label, on, name = name, enabled = enabled, sub = sub?.let { t -> { Txt(t, T.cap, LocalPal.current.text2) } }, onChange = onChange)

/**
 * The sheet's bar (DESIGN.md 10.29.4): "Close" (a plain button) at the left, the title in the middle (18 sp, weight 700), the
 * sheet's primary at the right. The one message of the toolbar (10.28) takes the title's place while it shows, so a lost link or
 * an Undo is never under the sheet.
 */
@Composable
fun SheetBar(c: com.soundstage.dsp.state.Controller, s: com.soundstage.dsp.state.UiState, title: String, close: () -> Unit, primary: (@Composable () -> Unit)?,
             /** "Back" on a page pushed inside the sheet (DESIGN.md 10.30, the iPadOS push). */
             closeLabel: String = "Close") {
    val msg = headerMessage(s, unconf = unconfCount(s)) != null
    Row(Modifier.fillMaxWidth().heightIn(min = S.h48 + S.related), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(S.related)) {
        Pill(closeLabel, plain = true, icon = if (closeLabel == "Back") Ic.back else null, onClick = close)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            // the title keeps its room, so nothing moves when a message comes (LAYOUT-14)
            Txt(title, T.bodyStrong, if (msg) Color.Transparent else LocalPal.current.text1, modifier = if (msg) Modifier.clearAndSetSemantics {} else Modifier.semantics { heading() }, maxLines = 1)
            if (msg) MessageSlot(c, s, Modifier.fillMaxWidth())
        }
        if (primary != null) primary()
    }
}

/** No semantics and no room: a twin that only keeps a height (shared by the bands area). */
@Composable
fun Gone(modifier: Modifier = Modifier) = Box(modifier.clearAndSetSemantics {})
