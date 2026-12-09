package com.soundstage.dsp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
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
 * onBand text on a band colour; edge the outline of a control (3:1).
 */
data class Pal(
    val bg: Color, val layer: Color, val control: Color, val raised: Color, val well: Color, val track: Color, val knob: Color, val sep: Color,
    val scrim: Color, val grid: Color, val gridZero: Color, val text1: Color, val text2: Color, val muted: Color,
    val accent: Color, val accentFill: Color, val onAccent: Color, val caution: Color, val danger: Color,
    val amb1: Color, val amb2: Color, val amb3: Color, val specTop: Color, val specBottom: Color, val specEdge: Color,
    val bands: List<Color>, val onBand: Color,
    /** Edge of a control: at least 3:1 on the page and on control (COMP-43). */
    val edge: Color,
)

val NightPal = Pal(
    bg = Color(0xFF0A0B0D),          // oklch(0.149 0.005 264)
    layer = Color(0xEB18191D),          // oklch(0.214 0.008 275 / 0.92)
    control = Color(0xFF24262B),          // oklch(0.269 0.010 268)
    raised = Color(0xFF33353B),          // oklch(0.329 0.011 271)
    well = Color(0xFF14161A),        // oklch(0.200 0.008 265): one level above the page, ΔE2000 3.2 (2.2 with 1 % flare) and a sep edge (SURF-08, SURF-28)
    track = Color(0xFF45484D),         // oklch(0.401 0.009 261)
    knob = Color(0xFFF1F2F4),        // oklch(0.961 0.003 265)
    sep = Color(0x1AFFFFFF),         // oklch(1.000 0.000 90 / 0.10): 1.2:1 on the page (COL-35)
    scrim = Color(0x9E010203),       // oklch(0.082 0.008 241 / 0.62)
    grid = Color(0xFF24262B),        // oklch(0.270 0.010 265): visible on the lighter well
    gridZero = Color(0xFF404248),    // oklch(0.379 0.011 271)
    text1 = Color(0xFFEAEBED),       // oklch(0.940 0.003 265): at most L 0.95 on dark (COL-36)
    text2 = Color(0xFFBCBEC1),       // oklch(0.801 0.005 258)
    muted = Color(0xFFA3A5A8),       // oklch(0.721 0.005 258)
    accent = Color(0xFF51A2F8),      // oklch(0.700 0.150 252)
    accentFill = Color(0xFF006AD9),  // oklch(0.540 0.189 257)
    onAccent = Color(0xFFFCFCFC),    // oklch(0.991 0.000 90)
    caution = Color(0xFFF0BA59),     // oklch(0.820 0.130 80): Night chroma not above Day (COL-15)
    danger = Color(0xFFFA6863),      // oklch(0.699 0.180 25)
    amb1 = Color(0x523186E9),        // oklch(0.620 0.170 255 / 0.32)
    amb2 = Color(0x298F5FC0),        // oklch(0.579 0.150 305 / 0.16)
    amb3 = Color(0x1A0D9298),        // oklch(0.601 0.100 200 / 0.10)
    specTop = Color(0xB214BBC2),     // oklch(0.721 0.120 200 / 0.70)
    specBottom = Color(0x0514BBC2),  // oklch(0.721 0.120 200 / 0.02)
    specEdge = Color(0xFF85E3E8),    // oklch(0.859 0.090 200)
    onBand = Color(0xFF0B0B0B),      // oklch(0.150 0.000 90)
    bands = listOf(
        Color(0xFFFE8B83),   // b1 oklch(0.760 0.141 25)
        Color(0xFFF9B64F),   // b2 oklch(0.821 0.140 75)
        Color(0xFF99D973),   // b3 oklch(0.819 0.149 135)
        Color(0xFF52D0B3),   // b4 oklch(0.779 0.119 175)
        Color(0xFF41BAE4),   // b5 oklch(0.740 0.121 225)
        Color(0xFF9C96F8),   // b6 oklch(0.719 0.140 285)
        Color(0xFFE282DA),   // b7 oklch(0.739 0.160 330)
        Color(0xFFCBC07B),   // b8 oklch(0.801 0.090 100)
    ),
    edge = Color(0xFF72747B),        // oklch(0.560 0.011 273)
)

val DayPal = Pal(
    bg = Color(0xFFEAEBEE),          // oklch(0.940 0.004 271)
    layer = Color(0xF0FDFDFF),          // oklch(0.995 0.003 286 / 0.94)
    control = Color(0xFFD9DBDF),          // oklch(0.891 0.006 265)
    raised = Color(0xFFF8F9FB),          // oklch(0.982 0.003 265)
    well = Color(0xFFF9FAFB),        // oklch(0.985 0.002 248)
    track = Color(0xFFA8ABB0),         // oklch(0.740 0.008 261)
    knob = Color(0xFFFFFFFF),        // oklch(1.000 0.000 90)
    sep = Color(0x1A14161B),         // oklch(0.200 0.010 268 / 0.10)
    scrim = Color(0x732B2E33),       // oklch(0.300 0.010 261 / 0.45)
    grid = Color(0xFFE3E4E8),        // oklch(0.919 0.006 275)
    gridZero = Color(0xFF9C9EA4),    // oklch(0.699 0.009 271)
    text1 = Color(0xFF101214),       // oklch(0.181 0.005 248)
    text2 = Color(0xFF3B3D41),       // oklch(0.360 0.007 264)
    muted = Color(0xFF56585D),       // oklch(0.460 0.008 268)
    accent = Color(0xFF006EDC),      // oklch(0.551 0.188 256)
    accentFill = Color(0xFF0063D8),  // oklch(0.525 0.196 258)
    onAccent = Color(0xFFFCFCFC),    // oklch(0.991 0.000 90)
    caution = Color(0xFFB46E00),     // oklch(0.601 0.133 67)
    danger = Color(0xFFC52B30),      // oklch(0.540 0.190 25)
    amb1 = Color(0x598CC3FC),        // oklch(0.801 0.100 250 / 0.35)
    amb2 = Color(0x40DEC0F5),        // oklch(0.850 0.079 310 / 0.25)
    amb3 = Color(0x3399DFE3),        // oklch(0.859 0.070 200 / 0.20)
    specTop = Color(0x73008E96),     // oklch(0.589 0.100 202 / 0.45)
    specBottom = Color(0x05008E96),  // oklch(0.589 0.100 202 / 0.02)
    specEdge = Color(0xFF006F76),    // oklch(0.493 0.084 202)
    onBand = Color(0xFFFCFCFC),      // oklch(0.991 0.000 90)
    bands = listOf(
        Color(0xFFB63132),   // b1 oklch(0.519 0.170 25)
        Color(0xFF975800),   // b2 oklch(0.521 0.118 64)
        Color(0xFF2F751D),   // b3 oklch(0.499 0.140 140)
        Color(0xFF007565),   // b4 oklch(0.503 0.092 179)
        Color(0xFF006DA6),   // b5 oklch(0.513 0.122 242)
        Color(0xFF5D4DBE),   // b6 oklch(0.499 0.170 285)
        Color(0xFF9F268D),   // b7 oklch(0.500 0.191 335)
        Color(0xFF6F641D),   // b8 oklch(0.500 0.090 100)
    ),
    edge = Color(0xFF777A80),        // oklch(0.579 0.010 264)
)

val LocalPal = staticCompositionLocalOf { NightPal }

@OptIn(ExperimentalTextApi::class)
private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Inter = FontFamily(inter(450), inter(560), inter(700))
@OptIn(ExperimentalTextApi::class)
private fun interDisplay(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.Setting("opsz", 32f)))
/** The same face at optical size 32, for 22 sp and larger (TYPE-24). */
val InterDisplay = FontFamily(interDisplay(560), interDisplay(700))

object W { val normal = FontWeight(450); val medium = FontWeight(560); val strong = FontWeight(700) }

/**
 * Type scale: caption 15, body 18, heading 22, sub-value 28, title 36, value 40; Inter cv05 cv08 ss03. Tabular figures only
 * on numbers ([num]): in prose, `tnum` gives the hyphen a figure width ("head - unit"; TYPE-15, TELL-47).
 */
object T {
    // line heights in sp (TYPE-14): copy 1.45, labels 1.25 to 1.35, values 1.15 (TYPE-20); the display sizes use the optical
    // size of the large cut (TYPE-24, Inter opsz 14–32); headings break balanced, copy as paragraphs (TYPE-22)
    private val base = TextStyle(fontFamily = Inter, fontFeatureSettings = "cv05, cv08, ss03", lineBreak = LineBreak.Paragraph)
    private val display = base.copy(fontFamily = InterDisplay, fontWeight = W.strong, lineBreak = LineBreak.Heading)
    val cap = base.copy(fontSize = 15.sp, lineHeight = 20.sp)
    /** A caption of more than one line: the copy line height 1.45 (TYPE-11). */
    val capCopy = cap.copy(lineHeight = 22.sp)
    val body = base.copy(fontSize = 18.sp, lineHeight = 26.sp)
    val head = display.copy(fontSize = 22.sp, lineHeight = 28.sp)
    val sub = display.copy(fontSize = 28.sp, letterSpacing = (-0.02).em(), lineHeight = 32.sp)
    val title = display.copy(fontSize = 36.sp, letterSpacing = (-0.02).em(), lineHeight = 42.sp)
    val value = display.copy(fontSize = 40.sp, letterSpacing = (-0.03).em(), lineHeight = 46.sp)
    // the strong member of each pair (TYPE-40): the same size and line height, weight 700
    val capStrong = cap.copy(fontWeight = W.strong)
    val bodyStrong = body.copy(fontWeight = W.strong)
    // the medium member of each pair: labels of controls, names in lists, values in text (weight 560)
    val capMedium = cap.copy(fontWeight = W.medium)
    val bodyMedium = body.copy(fontWeight = W.medium)
    /** A status of more than one line: the copy line height, medium. */
    val capCopyMedium = capCopy.copy(fontWeight = W.medium)
}
/** The same style with tabular figures, for values, counts and axis labels. */
fun TextStyle.num() = copy(fontFeatureSettings = "tnum, cv05, cv08, ss03")
/** A control label: the line box trimmed to the glyphs and centred, so the label sits in the middle of its control (LAYOUT-22). */
fun TextStyle.trim() = copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both))
private fun Double.em() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)

/** Motion tokens (MOT-18): 0 ms for frequent actions; dialogs 150 ms; the one signature moment 400 ms; app-made scrolls 250 ms. */
object Motion { const val dialog = 150; const val sig = 400; const val scroll = 250
    /** A stale spectrum fades to 35 % over this time; at once with reduced motion (MOT-15). */
    const val fade = 200
    /** The signature reveal plays at full length this many times, then at the dialog length (MOT-51). */
    const val sigPlays = 10 }

/** An off band on its colour: 40 % of the band mixed into the page, solid (COL-33: no alpha on text or its ground). */
fun Pal.bandMuted(i: Int): Color = androidx.compose.ui.graphics.lerp(bg, bands[i % bands.size], 0.4f)
/** Gradient stops with a mid stop interpolated in OKLab (COL-10); Compose's lerp mixes colours in OKLab. */
fun oklabStops(a: Color, b: Color): List<Color> = listOf(a, androidx.compose.ui.graphics.lerp(a, b, 0.5f), b)

/**
 * Space 4 8 12 16 24 32; radii 12 18 24 28; targets 48. The role names say where each step is used (SPACE-02, SPACE-10):
 * [controlInset] inside a control (label to its edge); [relatedGap] between items of one group; [groupGap] between groups;
 * [panelInset] between the two regions of a pane and at the pane edge; [sectionGap] between the header and the work area.
 * Control heights come in 4 steps of 8 (SPACE-07): [h40] small, [h48] target, [h56] list row, [h64] large (driving); [hSeg]
 * is a segment inside a 48 dp track (the brief: "segments 44 inside a 48 track"), [segInset] the track's inset around it.
 * [axisGutter] holds the value labels at the left of a plot (56 dp labels and a 4 dp gap), times the font size.
 */
object S { val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp; val s6 = 24.dp; val s8 = 32.dp; val target = 48.dp
    val controlInset = s4; val relatedGap = s2; val groupGap = s4; val panelInset = s6; val sectionGap = s3
    val h40 = 40.dp; val h48 = 48.dp; val h56 = 56.dp; val h64 = 64.dp
    val hSeg = 44.dp; val segInset = (h48 - hSeg) / 2
    val axisGutter = s8 * 2 }
object Rad { val r1 = 12.dp; val r2 = 18.dp; val r3 = 24.dp; val r4 = 28.dp }

@Composable
fun NightDrive(night: Boolean, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalPal provides if (night) NightPal else DayPal, content = content)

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
