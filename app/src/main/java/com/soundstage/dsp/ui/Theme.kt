package com.soundstage.dsp.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundstage.dsp.R

/**
 * Night drive tokens (DESIGN.md; design/nightdrive/style.css), OKLCH converted to sRGB. Each token has one job (COL-01, COL-03):
 * bg page; layer floating layer; control control fill; raised selected fill and toast; well plot background (one level
 * above the page in Night, with a sep edge: SURF-08, SURF-28); track switch track (off); knob switch knob; sep hairline;
 * scrim behind a dialog; grid / gridZero plot lines; text1 values and labels; text2 secondary text; muted captions and
 * units; accent selection, focus, data line; accentFill the one primary button;
 * onAccent text on it; caution / danger with a triangle / octagon; amb* cabin light; spec* spectrum; bands EQ bands only;
 * onBand text on a band colour; edge the outline of a control (3:1); hover / press the next and the following solid step of
 * the control ramp under a pointer and a press (COL-05).
 */
data class Pal(
    val bg: Color, val layer: Color, val control: Color, val raised: Color, val well: Color, val track: Color, val knob: Color, val sep: Color,
    val scrim: Color, val grid: Color, val gridZero: Color, val text1: Color, val text2: Color, val muted: Color,
    val accent: Color, val accentFill: Color, val onAccent: Color, val caution: Color, val danger: Color,
    val amb1: Color, val amb2: Color, val amb3: Color, val specTop: Color, val specBottom: Color, val specEdge: Color,
    val bands: List<Color>, val onBand: Color,
    /** Edge of a control: at least 3:1 on the page and on control (COMP-43). */
    val edge: Color,
    /** Hover and pressed: solid ramp steps, the next and the following step after the control fill (COL-05). */
    val hover: Color = Color.Unspecified, val press: Color = Color.Unspecified,
    /** The same steps for a control on the page ([hoverPage]) and on the raised fill ([hoverRaised]). */
    val hoverPage: Color = Color.Unspecified, val pressPage: Color = Color.Unspecified,
    val hoverRaised: Color = Color.Unspecified, val pressRaised: Color = Color.Unspecified,
    /** Hover and pressed of the one primary button: the next darker steps of the accent fill, white text stays above 4.5:1. */
    val accentHover: Color = Color.Unspecified, val accentPress: Color = Color.Unspecified,
    /** The 1 px ring of a floating layer (dialog, toast, plate, menu; SURF-09, SURF-23, SURF-28): a light edge in Night, a dark one in Day. */
    val ring: Color = Color.Unspecified,
    /**
     * The three jobs the old raised fill had, one token each (COL-01; the same values): [selFill] the selected segment, tab,
     * step, band chip, preset row and the open chooser; [float] a floating layer (menu, toggletip, header message); [diagPart]
     * the trim and seats of the car drawing.
     */
    val selFill: Color = Color.Unspecified, val float: Color = Color.Unspecified, val diagPart: Color = Color.Unspecified,
    /** The QR code (COL-37): the light modules not pure white in Night (L 0.88), the dark modules the page ink. */
    val qrLight: Color = Color.Unspecified, val qrDark: Color = Color.Unspecified,
)

// The values come from design/nightdrive/style.css through design/tokens-to-kotlin.py (TokensGen.kt; COL-11): neutrals on
// hue 265, Night page C 0.004, Day page L 0.95 (COL-07, COL-08, COL-39, COL-47). No colour is typed by hand here.
private fun c(argb: Long) = Color(argb)

val NightPal = Pal(
    bg = c(Tok.Night.bg), layer = c(Tok.Night.s1), control = c(Tok.Night.s2), raised = c(Tok.Night.s3), well = c(Tok.Night.well),
    track = c(Tok.Night.trk), knob = c(Tok.Night.knob), sep = c(Tok.Night.sep), scrim = c(Tok.Night.scrim), grid = c(Tok.Night.grid), gridZero = c(Tok.Night.gridZero),
    text1 = c(Tok.Night.text1), text2 = c(Tok.Night.text2), muted = c(Tok.Night.text3),
    accent = c(Tok.Night.accent), accentFill = c(Tok.Night.accentFill), onAccent = c(Tok.Night.onAccent), caution = c(Tok.Night.caution), danger = c(Tok.Night.danger),
    amb1 = c(Tok.Night.amb1), amb2 = c(Tok.Night.amb2), amb3 = c(Tok.Night.amb3), specTop = c(Tok.Night.specTop), specBottom = c(Tok.Night.specBottom), specEdge = c(Tok.Night.specEdge),
    bands = listOf(Tok.Night.b1, Tok.Night.b2, Tok.Night.b3, Tok.Night.b4, Tok.Night.b5, Tok.Night.b6, Tok.Night.b7, Tok.Night.b8).map(::c), onBand = c(Tok.Night.onBand),
    edge = c(Tok.Night.edge),
    hover = c(Tok.Night.hv2), press = c(Tok.Night.pr2), hoverPage = c(Tok.Night.hv0), pressPage = c(Tok.Night.pr0), hoverRaised = c(Tok.Night.hv3), pressRaised = c(Tok.Night.pr3),
    accentHover = c(Tok.Night.aHv), accentPress = c(Tok.Night.aPr), ring = c(Tok.Night.dlgRing),
    selFill = c(Tok.Night.selFill), float = c(Tok.Night.float), diagPart = c(Tok.Night.diagPart), qrLight = c(Tok.Night.qrLight), qrDark = c(Tok.Night.qrDark),
)

val DayPal = Pal(
    bg = c(Tok.Day.bg), layer = c(Tok.Day.s1), control = c(Tok.Day.s2), raised = c(Tok.Day.s3), well = c(Tok.Day.well),
    track = c(Tok.Day.trk), knob = c(Tok.Day.knob), sep = c(Tok.Day.sep), scrim = c(Tok.Day.scrim), grid = c(Tok.Day.grid), gridZero = c(Tok.Day.gridZero),
    text1 = c(Tok.Day.text1), text2 = c(Tok.Day.text2), muted = c(Tok.Day.text3),
    accent = c(Tok.Day.accent), accentFill = c(Tok.Day.accentFill), onAccent = c(Tok.Day.onAccent), caution = c(Tok.Day.caution), danger = c(Tok.Day.danger),
    amb1 = c(Tok.Day.amb1), amb2 = c(Tok.Day.amb2), amb3 = c(Tok.Day.amb3), specTop = c(Tok.Day.specTop), specBottom = c(Tok.Day.specBottom), specEdge = c(Tok.Day.specEdge),
    bands = listOf(Tok.Day.b1, Tok.Day.b2, Tok.Day.b3, Tok.Day.b4, Tok.Day.b5, Tok.Day.b6, Tok.Day.b7, Tok.Day.b8).map(::c), onBand = c(Tok.Day.onBand),
    edge = c(Tok.Day.edge),
    hover = c(Tok.Day.hv2), press = c(Tok.Day.pr2), hoverPage = c(Tok.Day.hv0), pressPage = c(Tok.Day.pr0), hoverRaised = c(Tok.Day.hv3), pressRaised = c(Tok.Day.pr3),
    accentHover = c(Tok.Day.aHv), accentPress = c(Tok.Day.aPr), ring = c(Tok.Day.dlgRing),
    selFill = c(Tok.Day.selFill), float = c(Tok.Day.float), diagPart = c(Tok.Day.diagPart), qrLight = c(Tok.Day.qrLight), qrDark = c(Tok.Day.qrDark),
)

/**
 * Contrast "More" (COL-19; Car setup, Display, or Android's contrast setting above 0.5 on API 34+): secondary text and captions
 * move one step to text1, the control edge one step away from the page (Night lighter, Day darker), the floating layer is solid.
 */
fun Pal.more(night: Boolean): Pal = copy(text2 = text1, muted = text2, layer = layer.copy(alpha = 1f),
    edge = if (night) Color(0xFF8F9299) else Color(0xFF5B5E63))     // oklch(0.66 0.010 265) / oklch(0.48 0.010 265)


val LocalPal = staticCompositionLocalOf { NightPal }

@OptIn(ExperimentalTextApi::class)
private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Inter = FontFamily(inter(450), inter(560), inter(700))
@OptIn(ExperimentalTextApi::class)
private fun interDisplay(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("opsz", 32f)))
/** The same face at optical size 32, for 22 sp and larger (TYPE-24). */
val InterDisplay = FontFamily(interDisplay(560), interDisplay(700))

/**
 * Weights 450 / 560 / 700 (`--fw-*`), and the content widths (LAYOUT-05): [narrow] a side column or a small dialog, [pane] a
 * pane of two, [wide] a dialog or a wide pane, [form] a settings column. Times [fsk] where the text sets the width.
 */
object W { val normal = FontWeight(450); val medium = FontWeight(560); val strong = FontWeight(700)
    val narrow = 360.dp; val pane = 440.dp; val wide = 540.dp; val form = 720.dp }

/**
 * Type scale: caption 15, body 18, heading 22, sub-value 28, value 40; Inter cv05 cv08 ss03. Tabular figures only on numbers
 * ([num]): in prose, `tnum` gives the hyphen a figure width ("head - unit"; TYPE-15, TELL-47). No synthetic bold or italic:
 * the face has the weights (TYPE-10). Text spacing (A11Y-35, A11Y-15; design `.app[data-text]`): Normal; Wider: label line
 * height 1.4, copy 1.74, letter spacing +0.06 em; Widest (WCAG 1.4.12): label line height 1.5, copy 1.8, letter spacing
 * +0.12 em. Values keep their line height 1.15. Compose has no word spacing (recorded in DESIGN.md); line height 2.0 is not
 * reached: the fixed 48 dp rows and controls and the 157 dp bands area would cut two-line labels.
 */
object T {
    /** Text spacing step 0 Normal, 1 Wider, 2 Widest (A11Y-35). Set by the app root from the stored setting; a snapshot state, so every text redraws. */
    var spacing by mutableIntStateOf(0)
    @Deprecated("A11Y-35: three steps; use T.spacing") var wide: Boolean get() = spacing > 0; set(v) { spacing = if (v) 1 else 0 }
    /** The line height of each role per step (design --lh-label, --lh-copy) and the letter spacing added (--tr-add). */
    private val LABEL_LH = floatArrayOf(0f, 1.4f, 1.5f); private val COPY_LH = floatArrayOf(0f, 1.74f, 1.8f); private val TR_ADD = floatArrayOf(0f, 0.06f, 0.12f)
    private const val VALUE = 0; private const val LABEL = 1; private const val COPY = 2
    private class Steps(std: TextStyle, role: Int) {
        val all: List<TextStyle> = List(3) { i -> if (i == 0) std else {
            val lh = when (role) { LABEL -> LABEL_LH[i]; COPY -> COPY_LH[i]; else -> 0f }
            val ls = (if (std.letterSpacing == androidx.compose.ui.unit.TextUnit.Unspecified) 0f else std.letterSpacing.value) + TR_ADD[i]
            std.copy(lineHeight = if (lh > 0f) (std.fontSize.value * lh).coerceAtLeast(std.lineHeight.value).sp else std.lineHeight, letterSpacing = ls.toDouble().em()) } }
    }
    private fun p(st: TextStyle, role: Int = LABEL) = Steps(st, role)
    private fun Steps.get() = all[spacing.coerceIn(0, 2)]
    // line heights in sp (TYPE-14): copy 1.45, labels 1.25 to 1.35, values 1.15 (TYPE-20); the display sizes use the optical
    // size of the large cut (TYPE-24, Inter opsz 14–32); headings break balanced, copy as paragraphs (TYPE-22)
    private val base = TextStyle(fontFamily = Inter, fontFeatureSettings = "cv05, cv08, ss03", lineBreak = LineBreak.Paragraph, fontSynthesis = FontSynthesis.None)
    private val display = base.copy(fontFamily = InterDisplay, fontWeight = W.strong, lineBreak = LineBreak.Heading)
    private val cap0 = base.copy(fontSize = 15.sp, lineHeight = 20.sp)
    private val body0 = base.copy(fontSize = 18.sp, lineHeight = 26.sp)
    private val label0 = body0.copy(lineHeight = 22.5.sp, lineBreak = LineBreak.Heading)
    private val pCap = p(cap0)
    // a caption of more than one line: the copy line height 1.45 (TYPE-11)
    private val pCapCopy = p(cap0.copy(lineHeight = 22.sp), COPY)
    // the note style (TYPE-11; design .note, .tipbox, .st): 15 sp, line height 1.5
    private val pNote = p(cap0.copy(lineHeight = 22.5.sp), COPY)
    private val pNoteMedium = p(cap0.copy(lineHeight = 22.5.sp, fontWeight = W.medium), COPY)
    private val pBody = p(body0, COPY)
    private val pLabel = p(label0)
    private val pHead = p(display.copy(fontSize = 22.sp, lineHeight = 28.sp))
    private val pSub = p(display.copy(fontSize = 28.sp, letterSpacing = (-0.02).em(), lineHeight = 36.sp), VALUE)
    private val pTitle = p(display.copy(fontSize = 36.sp, letterSpacing = (-0.02).em(), lineHeight = 42.sp), VALUE)
    private val pValue = p(display.copy(fontSize = 40.sp, letterSpacing = (-0.03).em(), lineHeight = 46.sp), VALUE)
    private val pCapStrong = p(cap0.copy(fontWeight = W.strong))
    private val pBodyStrong = p(body0.copy(fontWeight = W.strong), COPY)
    private val pCapMedium = p(cap0.copy(fontWeight = W.medium))
    private val pBodyMedium = p(body0.copy(fontWeight = W.medium), COPY)
    private val pLabelMedium = p(label0.copy(fontWeight = W.medium))
    private val pCapCopyMedium = p(cap0.copy(lineHeight = 22.sp, fontWeight = W.medium), COPY)
    val cap get() = pCap.get()
    /** A caption of more than one line: the copy line height 1.45 (TYPE-11). */
    val capCopy get() = pCapCopy.get()
    /** The note style (TYPE-11): toggletips and status sentences, 15 sp, line height 1.5. */
    val note get() = pNote.get()
    val noteMedium get() = pNoteMedium.get()
    /** Sentences at body size: the copy line height 1.44 (TYPE-11, TYPE-20). */
    val body get() = pBody.get()
    /** A one-line label at body size: line height 1.25 (TYPE-11, TYPE-20). Use [body] for sentences. */
    val label get() = pLabel.get()
    val head get() = pHead.get()
    /** The sub-value 28: line height 1.30 (TYPE-20). */
    val sub get() = pSub.get()
    @Deprecated("TYPE-33, TYPE-16: one display size only. Use T.value for a display value, T.head for a title.")
    val title get() = pTitle.get()
    val value get() = pValue.get()
    // the strong member of each pair (TYPE-40): the same size and line height, weight 700
    val capStrong get() = pCapStrong.get()
    val bodyStrong get() = pBodyStrong.get()
    // the medium member of each pair: labels of controls, names in lists, values in text (weight 560)
    val capMedium get() = pCapMedium.get()
    val bodyMedium get() = pBodyMedium.get()
    /** A one-line label at body size, medium (names of controls and rows). */
    val labelMedium get() = pLabelMedium.get()
    /** A status of more than one line: the note line height, medium (TYPE-11). */
    val capCopyMedium get() = pNoteMedium.get()
}
/** The same style with tabular figures, for values, counts and axis labels. */
fun TextStyle.num() = copy(fontFeatureSettings = "tnum, cv05, cv08, ss03")
/** A control label: the line box trimmed to the glyphs and centred, so the label sits in the middle of its control (LAYOUT-22). */
fun TextStyle.trim() = copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both))
internal fun Double.em() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)

/**
 * Motion tokens, named by intent (MOT-18, MOT-46): 0 ms for frequent actions; a dialog 200 ms in and 150 ms out (75 %,
 * MOT-33); the one signature moment 400 ms; app-made scrolls 250 ms. Curves (MOT-04): [easeOut] for what comes in,
 * [easeInOut] for what moves or leaves. Each tween names its duration and its curve token.
 */
object Motion { const val dialog = 200; const val dialogOut = 150; const val sig = 400; const val scroll = 250
    /** A stale spectrum fades to 35 % over this time; at once with reduced motion (MOT-15). */
    const val fade = 200
    /** The menu and the toggletip fade in and out (MOT-05; design --dur-menu); at once with reduced motion. */
    const val menu = 150
    /** A pressed fill returns over this time on [easeOut] (MOT-23; design --dur-release); it shows at once. */
    const val release = 120
    /** A changed live value keeps its cue this long, then it fades over [cueFade] (DATA-40; design --cue-hold, --dur-cue-fade). */
    const val cueHold = 1100L; const val cueFade = 400
    /** The signature reveal plays at full length this many times, then at the dialog length (MOT-51). */
    const val sigPlays = 10
    /** cubic-bezier(0.2, 0, 0, 1), `--ease-out`: entering, decelerating to rest. */
    val easeOut = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** cubic-bezier(0.4, 0, 0.2, 1), `--ease-io`: moving on screen and leaving. */
    val easeInOut = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    /**
     * Glass springs (DESIGN.md 10.29.6, MOT-06): damping ratio 1, no overshoot. [snap] (response 0.25 s, `--spring-snap`): the
     * segmented thumb, the switch knob, the press scale, the chevron turn. [smooth] (response 0.35 s, `--spring-smooth`): the
     * sheet, the menu, the rows that open in place, the alert scale. The result shows in the first frame; the spring only moves
     * the thumb or the knob after it (MOT-03, PLAT-51).
     */
    fun <T> snap(): androidx.compose.animation.core.SpringSpec<T> = androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 632f)
    fun <T> smooth(): androidx.compose.animation.core.SpringSpec<T> = androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 322f)
    /** A section change: 0 ms, the new page shows in the first frame, as the iPadOS sidebar (`--dur-page`; MOT-03, MOT-25). */
    const val page = 0
    /** Reduce motion: a spring becomes this crossfade (DESIGN.md 10.29.6). */
    const val reducedFade = 150 }

/** An off band on its colour: 40 % of the band mixed into the page, solid (COL-33: no alpha on text or its ground). */
fun Pal.bandMuted(i: Int): Color = androidx.compose.ui.graphics.lerp(bg, bands[i % bands.size], 0.4f)
/** Gradient stops with a mid stop interpolated in OKLab (COL-10); Compose's lerp mixes colours in OKLab. */
fun oklabStops(a: Color, b: Color): List<Color> = listOf(a, androidx.compose.ui.graphics.lerp(a, b, 0.5f), b)

/**
 * Space 4 8 12 16 24 32; radii 12 18 24 28; targets 48. UI code uses the role names only (SPACE-02, SPACE-10):
 * [tight] 4 inside a small group (an icon and its word, a value and its unit); [related] 8 between items of one group;
 * [inset] 12 inside a control or a list row; [group] 16 between groups (and from the header to the work area, SPACE-03);
 * [section] 24 between the two regions of a pane and between sections of one region; [loose] 32 a large break;
 * [window] the one window inset of every screen, the start view included (SPACE-06): 24 at the sides, 16 above and below.
 * Control heights come in steps of 8 (SPACE-07): [h40] small, [h48] target, [h64] large (rail tiles, tiles); list rows are [rowOne] 48
 * (one line) and [rowTwo] 64 (two lines; COMP-19); [hSeg] is a segment inside a 48 dp track (the brief: "segments 44
 * inside a 48 track"), [segInset] the track's inset around it. [axisGutter] holds the value labels at the left of a plot
 * (56 dp labels and a 4 dp gap), times the font size.
 */
object S {
    val tight = 4.dp; val related = 8.dp; val inset = 12.dp; val group = 16.dp; val section = 24.dp; val loose = 32.dp
    /** The window inset (SPACE-06): 24 dp at the sides, 16 dp above and below. */
    object window { val side = 24.dp; val top = 16.dp; val bottom = 16.dp }
    val target = 48.dp
    val h40 = 40.dp; val h48 = 48.dp; val h64 = 64.dp
    val rowOne = h48; val rowTwo = h64
    val hSeg = 44.dp; val segInset = (h48 - hSeg) / 2
    val axisGutter = loose * 2
    // the old names: S migrates to the role names; a test bans them outside Theme.kt once it has (SPACE-10)
    @Deprecated("SPACE-10: use S.tight", ReplaceWith("S.tight")) val s1 = tight
    @Deprecated("SPACE-10: use S.related", ReplaceWith("S.related")) val s2 = related
    @Deprecated("SPACE-10: use S.inset", ReplaceWith("S.inset")) val s3 = inset
    @Deprecated("SPACE-10: use S.group", ReplaceWith("S.group")) val s4 = group
    @Deprecated("SPACE-10: use S.section", ReplaceWith("S.section")) val s6 = section
    @Deprecated("SPACE-10: use S.loose", ReplaceWith("S.loose")) val s8 = loose
    @Deprecated("SPACE-10: use S.group (pill and row padding) or S.inset (inside a control)") val controlInset = group
    @Deprecated("SPACE-10: use S.related", ReplaceWith("S.related")) val relatedGap = related
    @Deprecated("SPACE-10: use S.group", ReplaceWith("S.group")) val groupGap = group
    @Deprecated("SPACE-10: use S.section", ReplaceWith("S.section")) val panelInset = section
    @Deprecated("SPACE-03: the header-to-work gap is S.group; between sections S.section") val sectionGap = inset
    @Deprecated("COMP-19: list rows are S.rowOne (48) or S.rowTwo (64)") val h56 = 56.dp
}
object Rad { val r1 = 12.dp; val r2 = 18.dp; val r3 = 24.dp; val r4 = 28.dp }

/**
 * The theme: Night or Day, with Contrast "More" ([more], COL-19) and Text spacing "Wider" ([wide], A11Y-35) as variants of
 * the same tokens.
 */
@Composable
fun NightDrive(night: Boolean, more: Boolean = false, spacing: Int = 0, content: @Composable () -> Unit) {
    androidx.compose.runtime.SideEffect { if (T.spacing != spacing) T.spacing = spacing }
    val base = if (night) NightPal else DayPal
    CompositionLocalProvider(LocalPal provides if (more) base.more(night) else base, content = content)
}

/**
 * The Android font size (Settings, Display), at least 1. The owner's head unit uses 1.25 (2026-12-06). The few boxes that
 * hold one line of text (rail tiles, band chips, value tiles, the bands area) grow with it; everything else wraps or scrolls.
 */
@androidx.compose.runtime.Composable
@androidx.compose.runtime.ReadOnlyComposable
fun fsk(): Float = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)

/**
 * A very large Android font size (above 1.5): a label goes above its value or control, a slot goes to its own line, so no
 * word breaks inside itself and no label is cut (A11Y-13, A11Y-14, A11Y-15).
 */
@androidx.compose.runtime.Composable
@androidx.compose.runtime.ReadOnlyComposable
fun large(): Boolean = fsk() > 1.5f
