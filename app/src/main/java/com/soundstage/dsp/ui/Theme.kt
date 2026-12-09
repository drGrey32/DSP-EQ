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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundstage.dsp.R

/**
 * Night drive tokens (DESIGN.md; design/nightdrive/style.css), OKLCH converted to sRGB. Each token has one job (COL-01, COL-03):
 * bg page; s1 floating layer; s2 control fill; s3 selected fill and toast; well plot background; trk switch track (off);
 * knob switch knob; sep hairline; scrim behind a dialog; grid / gridZero plot lines; text1 values and labels; text2
 * secondary text; text3 captions and units; accent selection, focus, data line; accentFill the one primary button;
 * onAccent text on it; caution / danger with a triangle / octagon; amb* cabin light; spec* spectrum; bands EQ bands only;
 * onBand text on a band colour; edge the outline of a control (3:1).
 */
data class Pal(
    val bg: Color, val s1: Color, val s2: Color, val s3: Color, val well: Color, val trk: Color, val knob: Color, val sep: Color,
    val scrim: Color, val grid: Color, val gridZero: Color, val text1: Color, val text2: Color, val text3: Color,
    val accent: Color, val accentFill: Color, val onAccent: Color, val caution: Color, val danger: Color,
    val amb1: Color, val amb2: Color, val amb3: Color, val specTop: Color, val specBottom: Color, val specEdge: Color,
    val bands: List<Color>, val onBand: Color,
    /** Edge of a control: at least 3:1 on the page and on s2 (COMP-43). */
    val edge: Color,
)

val NightPal = Pal(
    bg = Color(0xFF0A0B0D), s1 = Color(0xEB18191D), s2 = Color(0xFF24262B), s3 = Color(0xFF33353B), well = Color(0xFF030305),
    trk = Color(0xFF45484D), knob = Color(0xFFF1F2F4), sep = Color(0x14FFFFFF), scrim = Color(0x9E010203), grid = Color(0xFF14161B),
    gridZero = Color(0xFF404248), text1 = Color(0xFFF1F2F4), text2 = Color(0xFFBCBEC1), text3 = Color(0xFFA3A5A8),
    accent = Color(0xFF51A2F8), accentFill = Color(0xFF006AD9), onAccent = Color(0xFFFCFCFC), caution = Color(0xFFF3B94C), danger = Color(0xFFFA6863),
    amb1 = Color(0x523186E9), amb2 = Color(0x298F5FC0), amb3 = Color(0x1A0D9298), specTop = Color(0xB214BBC2), specBottom = Color(0x0514BBC2), specEdge = Color(0xFF85E3E8),
    bands = listOf(Color(0xFFFE8B83), Color(0xFFF9B64F), Color(0xFF99D973), Color(0xFF52D0B3), Color(0xFF41BAE4), Color(0xFF9C96F8), Color(0xFFE282DA), Color(0xFFCBC07B)),
    onBand = Color(0xFF0B0B0B), edge = Color(0xFF72747B))

val DayPal = Pal(
    bg = Color(0xFFEAEBEE), s1 = Color(0xF0FDFDFF), s2 = Color(0xFFD9DBDF), s3 = Color(0xFFF9FAFB), well = Color(0xFFF9FAFB),
    trk = Color(0xFFA8ABB0), knob = Color(0xFFFFFFFF), sep = Color(0x1A14161B), scrim = Color(0x732B2E33), grid = Color(0xFFE3E4E8),
    gridZero = Color(0xFF9C9EA4), text1 = Color(0xFF101214), text2 = Color(0xFF3B3D41), text3 = Color(0xFF56585D),
    accent = Color(0xFF006EDC), accentFill = Color(0xFF0063D8), onAccent = Color(0xFFFCFCFC), caution = Color(0xFFB46E00), danger = Color(0xFFC52B30),
    amb1 = Color(0x598CC3FC), amb2 = Color(0x40DEC0F5), amb3 = Color(0x3399DFE3), specTop = Color(0x73008E96), specBottom = Color(0x05008E96), specEdge = Color(0xFF006F76),
    bands = listOf(Color(0xFFB63132), Color(0xFF975800), Color(0xFF2F751D), Color(0xFF007565), Color(0xFF006DA6), Color(0xFF5D4DBE), Color(0xFF9F268D), Color(0xFF6F641D)),
    onBand = Color(0xFFFCFCFC), edge = Color(0xFF777A80))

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
    // a line height for each size: copy 1.45, labels 1.25, values 1.15 (TYPE-20); the display sizes use the optical size
    // of the large cut (TYPE-24, Inter opsz 14–32)
    private val base = TextStyle(fontFamily = Inter, fontFeatureSettings = "cv05, cv08, ss03", lineHeight = 1.45.em())
    val cap = base.copy(fontSize = 15.sp, lineHeight = 1.35.em())
    val body = base.copy(fontSize = 18.sp)
    val head = base.copy(fontFamily = InterDisplay, fontSize = 22.sp, fontWeight = W.strong, lineHeight = 1.25.em())
    val sub = base.copy(fontFamily = InterDisplay, fontSize = 28.sp, fontWeight = W.strong, letterSpacing = (-0.02).em(), lineHeight = 1.15.em())
    val title = base.copy(fontFamily = InterDisplay, fontSize = 36.sp, fontWeight = W.strong, letterSpacing = (-0.02).em(), lineHeight = 1.15.em())
    val value = base.copy(fontFamily = InterDisplay, fontSize = 40.sp, fontWeight = W.strong, letterSpacing = (-0.03).em(), lineHeight = 1.15.em())
}
/** The same style with tabular figures, for values, counts and axis labels. */
fun TextStyle.num() = copy(fontFeatureSettings = "tnum, cv05, cv08, ss03")
private fun Double.em() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)

/** Space 4 8 12 16 24 32; radii 12 18 24 28; targets 48. */
object S { val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp; val s6 = 24.dp; val s8 = 32.dp; val target = 48.dp }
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
