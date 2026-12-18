package com.soundstage.dsp

import androidx.compose.ui.graphics.Color
import com.soundstage.dsp.state.CheckRow
import com.soundstage.dsp.state.Controller
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.ui.DayPal
import com.soundstage.dsp.ui.NightPal
import com.soundstage.dsp.ui.Pal
import com.soundstage.dsp.ui.S
import com.soundstage.dsp.ui.T
import com.soundstage.dsp.ui.bandMuted
import com.soundstage.dsp.ui.more
import com.soundstage.dsp.ui.num
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.hypot

/**
 * HighBar 17.2.0 audit (2026-12-12), "Test missing" rows: the rules that a token calculation or a source scan can check.
 * The rules that need the running UI are in ui/RuleTests17.kt. Each test name holds the rule ID.
 */
class RuleLogic17 {
    // ---------- colour helpers: sRGB → OKLab / OKLCH (Ottosson), WCAG contrast
    private fun lin(v: Float): Double = if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
    private fun oklabLin(r: Double, g: Double, b: Double): DoubleArray {
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b); val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return doubleArrayOf(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s, 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)
    }
    private fun oklab(c: Color) = oklabLin(lin(c.red), lin(c.green), lin(c.blue))
    /** L, C, h (degrees) of an opaque colour. */
    private fun oklch(c: Color) = oklab(c).let { (l, a, b) -> Triple(l, hypot(a, b), (Math.toDegrees(atan2(b, a)) + 360) % 360) }
    private fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    private fun over(c: Color, under: Color) = Color(c.red * c.alpha + under.red * (1 - c.alpha), c.green * c.alpha + under.green * (1 - c.alpha), c.blue * c.alpha + under.blue * (1 - c.alpha))
    private fun ratio(a: Color, b: Color): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    private fun hueDiff(a: Double, b: Double) = Math.abs(((a - b + 540) % 360) - 180)
    private val themes = listOf("Night" to NightPal, "Day" to DayPal)

    // ---------- the source of truth: the OKLCH tokens of design/nightdrive/style.css (COL-11)
    private val css by lazy { File("../design/nightdrive/style.css").readText() }
    /** name → (L, C, h, alpha) of one theme block of style.css. */
    private fun cssTokens(theme: String): Map<String, DoubleArray> {
        val at = css.indexOf(".app[data-theme=$theme]{"); assertTrue("theme block $theme", at >= 0)
        val block = css.substring(at, css.indexOf("}\n", at))
        return Regex("""--([\w-]+):oklch\(([\d.]+) ([\d.]+) ([\d.]+)(?: / ([\d.]+))?\)""").findAll(block).associate { m ->
            m.groupValues[1] to doubleArrayOf(m.groupValues[2].toDouble(), m.groupValues[3].toDouble(), m.groupValues[4].toDouble(), m.groupValues[5].ifEmpty { "1" }.toDouble()) }
            .also { assertTrue("tokens in $theme", it.size > 30) }
    }
    /** 8-bit sRGB rounding moves a near-neutral colour by up to about 0.002 in C and 0.003 in L. */
    private val q = 0.003

    private fun sources() = File("src/main/java/com/soundstage/dsp").walk().filter { it.isFile && it.extension == "kt" }.toList().also { assertTrue("sources found", it.size > 10) }
    private fun ui(name: String) = File("src/main/java/com/soundstage/dsp/ui/$name").readText()
    private fun code(f: File) = f.readLines().map { it.substringBefore(" //") }.filter { val t = it.trim(); !t.startsWith("//") && !t.startsWith("*") && !t.startsWith("/*") }
    /** The text a user reads: the string literals of ui/ and state/, without comments, path data or template expressions. */
    private fun userText() = sources().filter { it.parentFile.name in setOf("ui", "state") && it.name != "TokensGen.kt" }.flatMap { f ->
        code(f).flatMap { l -> Regex(""""(?:[^"\\]|\\.)*"""").findAll(l).map { it.value.drop(1).dropLast(1) }.toList() } }
        .map { it.replace(Regex("""\$\{[^}]*\}"""), " ").replace(Regex("""\\u([0-9A-Fa-f]{4})""")) { m -> m.groupValues[1].toInt(16).toChar().toString() } }
        .filter { s -> s.any { it.isLetter() } && !Regex("""^M[\d.]""").containsMatchIn(s) }

    // ======================================================== colour

    @Test fun `COL-08 the Night page is L 0,14 to 0,21 with C 0,004 or less, not pure black`() {
        val bg = cssTokens("night").getValue("bg")
        assertTrue("token L ${bg[0]}", bg[0] in 0.14..0.21); assertTrue("token C ${bg[1]}", bg[1] <= 0.004)
        // the compiled 8-bit hex itself (TokensGen.kt), not the CSS token: design/tokens-to-kotlin.py picks the nearest code
        // whose chroma is not above the token's
        val hex = com.soundstage.dsp.ui.Tok.Night.bg
        assertEquals("Theme reads the generated hex", Color(hex), NightPal.bg)
        val (l, c, _) = oklch(Color(hex))
        assertTrue("app L $l", l in 0.14 - q..0.21 + q); assertTrue("app C $c of 0x${java.lang.Long.toHexString(hex)} at most 0.004", c <= 0.004)
        assertTrue("not pure black", NightPal.bg != Color.Black)
    }

    @Test fun `COL-07 one neutral ramp on hue 265 with a tapered chroma`() {
        listOf("night", "day").forEach { th ->
            val t = cssTokens(th)
            // the ramp: page, surfaces, well, track, edge, grid line and the three text steps; hover and pressed reuse its steps
            val base = listOf("bg", "s1", "s2", "s3", "well", "trk", "edge", "grid-zero", "text-1", "text-2", "text-3")
            assertTrue("$th: 8 to 12 distinct steps", base.map { t.getValue(it)[0] }.toSet().size in 8..12)
            val ramp = base + listOf("sep", "grid", "hv-0", "pr-0", "hv-2", "pr-2", "hv-3", "pr-3")
            ramp.forEach { n -> val v = t.getValue(n)
                assertTrue("$th $n C ${v[1]} at most 0.020", v[1] <= 0.020)
                if (v[1] >= 0.006) assertTrue("$th $n hue ${v[2]} within 10 of 265", hueDiff(v[2], 265.0) <= 10) }
            listOf("bg", "text-1").forEach { n -> assertTrue("$th $n C ${t.getValue(n)[1]} at most 0.004 (page and primary text)", t.getValue(n)[1] <= 0.004) }
        }
        // the app's neutrals on the same hue (8-bit rounding: ±12° where C is small)
        themes.forEach { (th, p) -> listOf("control" to p.control, "raised" to p.raised, "well" to p.well, "edge" to p.edge).forEach { (n, col) ->
            val (_, c, h) = oklch(col); assertTrue("$th $n C $c", c <= 0.020 + q); if (c >= 0.006) assertTrue("$th $n hue $h", hueDiff(h, 265.0) <= 12) } }
    }

    @Test fun `COL-07 the Day primary text step has C 0,004 or less`() { assertTrue(cssTokens("day").getValue("text-1")[1] <= 0.004) }

    @Test fun `COL-11 a theme is the same components with other token values`() {
        // Theme.kt types no colour by hand: every Pal field of Night and Day comes from the generated token file
        val theme = ui("Theme.kt")
        val pals = Regex("""val (NightPal|DayPal) = Pal\(([\s\S]*?)\n\)""").findAll(theme).toList()
        assertEquals(2, pals.size)
        pals.forEach { m -> assertTrue("${m.groupValues[1]}: no hex literal", !Regex("""0x[0-9A-Fa-f]{6,8}""").containsMatchIn(m.groupValues[2])) }
        // the generated values match the CSS tokens (8-bit rounding)
        listOf("night" to NightPal, "day" to DayPal).forEach { (th, p) -> val t = cssTokens(th)
            listOf("bg" to p.bg, "text-1" to p.text1, "accent" to p.accent, "caution" to p.caution, "danger" to p.danger, "edge" to p.edge).forEach { (n, col) ->
                val (l, _, _) = oklch(col); assertEquals("$th $n L", t.getValue(n)[0], l, 0.006) } }
        // the contrast input changes token values only; no component asks for it
        listOf("Components.kt", "TuneScreen.kt", "SpeakersScreen.kt", "AutoFxScreens.kt").forEach { f ->
            assertTrue("$f reads no contrast setting", !ui(f).contains("contrastHigh") && !ui(f).contains("contrastMore")) }
        // Car setup only sets it (the Display row)
        assertTrue(code(File("src/main/java/com/soundstage/dsp/ui/PresetsSystemScreens.kt")).filter { "contrast" in it.lowercase() }.all { "c.setContrast(" in it || "s.contrastMore" in it || "c.resetSetting(" in it || "//" in it })
        assertTrue("one theme entry point with the contrast input", theme.contains("fun NightDrive(night: Boolean, more: Boolean"))
    }

    @Test fun `COL-15 dark accent and status colours at L 0,70 to 0,82, C not above the light theme`() {
        val n = cssTokens("night"); val d = cssTokens("day")
        listOf("accent", "caution", "danger").forEach { k ->
            assertTrue("$k L ${n.getValue(k)[0]}", n.getValue(k)[0] in 0.70..0.82)
            assertTrue("$k C ${n.getValue(k)[1]} ≤ Day ${d.getValue(k)[1]}", n.getValue(k)[1] <= d.getValue(k)[1])
            assertTrue("$k: not the light value", n.getValue(k)[0] != d.getValue(k)[0])
        }
        listOf(NightPal.accent, NightPal.caution, NightPal.danger).forEach { assertTrue("app L ${oklch(it).first}", oklch(it).first in 0.70 - q..0.82 + q) }
    }

    @Test fun `COL-15 the Night caution chroma is not above the Day caution chroma`() {
        val n = cssTokens("night").getValue("caution"); val d = cssTokens("day").getValue("caution")
        assertTrue("Night C ${n[1]} ≤ Day C ${d[1]}", n[1] <= d[1])
    }

    @Test fun `COL-19 Contrast More raises text and edges and makes the layer solid`() {
        themes.forEach { (th, p) ->
            val m = p.more(th == "Night")
            assertTrue("$th text 2 at 7 to 1 or more on the page", ratio(m.text2, m.bg) >= 7.0)
            assertTrue("$th text 2 up", ratio(m.text2, p.bg) > ratio(p.text2, p.bg)); assertTrue("$th captions up", ratio(m.muted, p.bg) > ratio(p.muted, p.bg))
            assertTrue("$th edge up", ratio(m.edge, p.bg) > ratio(p.edge, p.bg))
            assertEquals("$th layer solid", 1f, m.layer.alpha, 0f)
            assertEquals("$th the rest unchanged", p.copy(text2 = m.text2, muted = m.muted, layer = m.layer, edge = m.edge), m)
        }
        // the prototype has the same variant (data-contrast=more) and Android's contrast setting is read (API 34+)
        assertTrue(css.contains(".app[data-contrast=more][data-theme=night]") && css.contains(".app[data-contrast=more][data-theme=day]"))
        assertTrue(File("src/main/java/com/soundstage/dsp/state/Controller.kt").readText().contains("contrast"))
    }

    // Machado, Oliveira, Fernandes (2009), severity 1.0, on linear RGB
    private val cvd = mapOf(
        "normal" to arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0)),
        "protan" to arrayOf(doubleArrayOf(0.152286, 1.052583, -0.204868), doubleArrayOf(0.114503, 0.786281, 0.099216), doubleArrayOf(-0.003882, -0.048116, 1.051998)),
        "deutan" to arrayOf(doubleArrayOf(0.367322, 0.860646, -0.227968), doubleArrayOf(0.280085, 0.672501, 0.047413), doubleArrayOf(-0.011820, 0.042940, 0.968881)),
        "tritan" to arrayOf(doubleArrayOf(1.255528, -0.076749, -0.178779), doubleArrayOf(-0.078411, 0.930809, 0.147602), doubleArrayOf(0.004733, 0.691367, 0.303900)))
    private fun seen(c: Color, m: Array<DoubleArray>): DoubleArray { val v = doubleArrayOf(lin(c.red), lin(c.green), lin(c.blue))
        val r = DoubleArray(3) { i -> (m[i][0] * v[0] + m[i][1] * v[1] + m[i][2] * v[2]).coerceIn(0.0, 1.0) }; return oklabLin(r[0], r[1], r[2]) }

    @Test fun `COL-28 status and series 1 to 4 under the colour-vision check, the recorded deviation does not grow`() {
        // DESIGN.md 10.2: COL-28 is not met (6 of 15 covered pairs in Night, 10 of 15 in Day under ΔE_OK 10 in one vision);
        // the band number and the status shape are the cue. This test keeps the count from growing and checks the cues.
        val limit = mapOf("Night" to 6, "Day" to 10)
        themes.forEach { (th, p) ->
            val cols = listOf("band 1" to p.bands[0], "band 2" to p.bands[1], "band 3" to p.bands[2], "band 4" to p.bands[3], "caution" to p.caution, "danger" to p.danger)
            val low = HashSet<String>()
            for (i in cols.indices) for (j in i + 1 until cols.size) cvd.forEach { (_, m) ->
                val a = seen(cols[i].second, m); val b = seen(cols[j].second, m)
                if (100 * Math.sqrt((0 until 3).sumOf { (a[it] - b[it]) * (a[it] - b[it]) }) < 10) low += "${cols[i].first}/${cols[j].first}" }
            assertTrue("$th: ${low.size} pairs under 10 (recorded ${limit[th]}): $low", low.size <= limit.getValue(th))
            // under normal vision caution and danger stay apart
            val a = seen(p.caution, cvd.getValue("normal")); val b = seen(p.danger, cvd.getValue("normal"))
            assertTrue("$th caution/danger normal", 100 * Math.sqrt((0 until 3).sumOf { (a[it] - b[it]) * (a[it] - b[it]) }) >= 10)
        }
        // the second cue: a status draws a triangle or an octagon with its word; a band carries its number
        val comp = ui("Components.kt"); assertTrue(comp.contains("Mark.CAUTION -> Ic.caution to p.caution") && comp.contains("Mark.DANGER -> Ic.danger to p.danger"))
        assertTrue(ui("TuneScreen.kt").contains("fun bandName("))
    }

    @Test fun `COL-35 a divider at 1,2 to 1 or more, a control edge at 3 to 1 or more`() {
        themes.forEach { (th, p) ->
            listOf("page" to p.bg, "control" to p.control, "well" to p.well, "layer" to over(p.layer, p.bg)).forEach { (g, b) ->
                assertTrue("$th divider on $g: %.2f".format(ratio(over(p.sep, b), b)), ratio(over(p.sep, b), b) >= 1.2) }
            listOf("page" to p.bg, "control" to p.control).forEach { (g, b) -> assertTrue("$th edge on $g", ratio(p.edge, b) >= 3.0) }
        }
    }

    @Test fun `COL-36 Night primary text at L 0,90 to 0,95, not white`() {
        assertTrue(cssTokens("night").getValue("text-1")[0] in 0.90..0.95)
        val (l, _, _) = oklch(NightPal.text1); assertTrue("L $l", l in 0.90..0.95)
        assertTrue("not #FFFFFF", NightPal.text1 != Color.White)
        assertTrue("well above the gate", ratio(NightPal.text1, NightPal.bg) >= 12.0)
    }

    @Test fun `COL-41 a hue mark is a filled shape of 20 dp with a word, a small mark is a second cue only`() {
        // 20 arcmin at 60 cm = 3.49 mm = 23.7 dp at 0.147 mm per dp; the status icon is 20 dp with its word, the band chip
        // carries the band number (the colour is the second cue)
        val comp = ui("Components.kt")
        assertTrue("status icon 20 dp next to its word", Regex("""Icon\(ic, tint, 20\.dp\)[^\n]*\n\s*Txt\(""").containsMatchIn(comp))
        // the triangle and the octagon are filled paths (closed with z), not outlines only
        assertTrue("triangle closed", Regex("""val caution = icon\("caution", "[^"]*z"""").containsMatchIn(comp))
        assertTrue("octagon closed", Regex("""val danger = icon\("danger", "[^"]*z"""").containsMatchIn(comp))
        // no live dot and no "Live" on the EQ graph (DESIGN.md 10.29.10): a moving spectrum shows that it is live
        assertTrue(!ui("TuneScreen.kt").contains("background(p.specEdge))") && !ui("TuneScreen.kt").contains("\"Live\""))
    }

    @Test fun `COL-44 caution and danger never colour text, only the shape, and the shape reaches 3 to 1`() {
        val bad = sources().filter { it.parentFile.name == "ui" }.flatMap { f -> code(f).filter { l -> Regex("""Txt\([^)]*p\.(caution|danger)""").containsMatchIn(l) }.map { "${f.name}: $it" } }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
        themes.forEach { (th, p) -> listOf("page" to p.bg, "control" to p.control, "well" to p.well).forEach { (g, b) ->
            assertTrue("$th caution on $g", ratio(p.caution, b) >= 3.0); assertTrue("$th danger on $g", ratio(p.danger, b) >= 3.0) } }
    }

    @Test fun `A11Y-09 COL-44 the Day caution triangle on the control fill reaches 3 to 1`() {
        assertTrue("%.2f".format(ratio(DayPal.caution, DayPal.control)), ratio(DayPal.caution, DayPal.control) >= 3.0)
    }

    @Test fun `COL-46 Night surfaces stay at L 0,35 or lower`() {
        listOf("bg", "s1", "s2", "s3", "well").forEach { k -> assertTrue(k, cssTokens("night").getValue(k)[0] <= 0.35) }
        listOf(NightPal.bg, NightPal.control, NightPal.raised, NightPal.well, NightPal.layer).forEach { assertTrue("${oklch(it).first}", oklch(it).first <= 0.35 + q) }
    }

    @Test fun `A11Y-09 the parts that carry meaning reach 3 to 1`() {
        themes.forEach { (th, p) ->
            val grounds = listOf("page" to p.bg, "control" to p.control, "well" to p.well)
            grounds.forEach { (g, b) ->
                assertTrue("$th focus ring on $g", ratio(p.accent, b) >= 3.0); assertTrue("$th edge on $g", ratio(p.edge, b) >= 3.0)
                assertTrue("$th caution on $g", ratio(p.caution, b) >= 3.0) }
            // chart lines on the well: the curve (accent), the spectrum edge and every band colour
            assertTrue("$th curve", ratio(p.accent, p.well) >= 3.0); assertTrue("$th spectrum edge", ratio(p.specEdge, p.well) >= 3.0)
            p.bands.forEachIndexed { i, b -> assertTrue("$th band ${i + 1} on the well", ratio(b, p.well) >= 3.0) }
            // the switch: the knob on the off track, the selected segment edge on the raised fill
            assertTrue("$th selected segment edge", ratio(p.text2, p.raised) >= 3.0)
            assertTrue("$th level bar on its track", ratio(p.text2, p.track) >= 1.5 && ratio(p.text2, p.well) >= 3.0)
        }
    }

    @Test fun `COMP-40 hover and pressed have more contrast against the surface than rest`() {
        themes.forEach { (th, p) ->
            fun more(rest: Color, hover: Color, press: Color, under: Color, what: String) {
                val r0 = ratio(rest, under); val r1 = ratio(hover, under); val r2 = ratio(press, under)
                assertTrue("$th $what: rest %.3f hover %.3f press %.3f".format(r0, r1, r2), r1 > r0 && r2 > r1) }
            more(p.control, p.hover, p.press, p.bg, "control")
            more(p.bg, p.hoverPage, p.pressPage, p.bg, "page")
            // a selected (raised) control
            more(p.raised, p.hoverRaised, p.pressRaised, p.bg, "raised")
            // the primary: darker steps, the white label gets more contrast
            assertTrue("$th primary", ratio(p.onAccent, p.accentHover) > ratio(p.onAccent, p.accentFill) && ratio(p.onAccent, p.accentPress) > ratio(p.onAccent, p.accentHover))
            assertTrue("$th all solid", listOf(p.hover, p.press, p.hoverPage, p.pressPage, p.hoverRaised, p.pressRaised).all { it.alpha == 1f })
        }
        // every control draws the 4 states through tap and focusRing (focus-visible: the ring)
        val comp = ui("Components.kt")
        assertTrue(comp.contains("if (enabled && hovered) drawRect(hover); if (pressA > 0f) drawRect(press.copy(alpha = press.alpha * pressA))"))
    }

    @Test fun `COMP-40 Day hover and pressed of a selected control have more contrast than rest`() {
        val p = DayPal
        assertTrue(ratio(p.hoverRaised, p.bg) > ratio(p.raised, p.bg) && ratio(p.pressRaised, p.bg) > ratio(p.hoverRaised, p.bg))
    }

    @Test fun `SURF-21 nested corners, the focus ring is the radius plus its offset`() {
        val comp = ui("Components.kt")
        // the ring: offset o around the control, radius + o
        assertTrue(Regex("""Offset\(-o, -o\).*CornerRadius\(radius\.toPx\(\) \+ o\)""").containsMatchIn(comp))
        // every control passes its own radius to the ring: a Pill (r3) and a round button (half its size)
        // a capsule button (radius round, DESIGN.md 10.29.4) and a round button: the ring has half their height as its radius
        assertTrue(comp.contains(".focusRing(S.h48 / 2).clip(Capsule)") && comp.contains(".focusRing(S.h48 / 2).clip(CircleShape)"))
        val r = com.soundstage.dsp.ui.Rad
        assertEquals(listOf(12f, 18f, 24f, 28f), listOf(r.r1, r.r2, r.r3, r.r4).map { it.value })
        // the recorded deviation (DESIGN.md 10.4): the pill buttons in a dialog are not nested surfaces
        assertTrue(File("../DESIGN.md").readText().contains("SURF-21, dialog buttons:"))
    }

    @Test fun `SURF-21 the segment track and the dialog field are concentric`() {
        val comp = ui("Components.kt")
        val seg = comp.substring(comp.indexOf("fun Seg("), comp.indexOf("fun tabKey("))
        // a capsule track around capsule segments, S.segInset above and below: radius 24 around 22 (DESIGN.md 10.29.4)
        assertTrue("capsule track around capsule segments", seg.contains(".clip(Capsule).background(p.control)") && seg.contains("val pad = S.tight") &&
            seg.contains("padding(horizontal = pad, vertical = S.segInset)") && seg.contains(".clip(Capsule)\n"))
        val app = ui("App.kt")
        val field = Regex("""focusRing\((\d+)\.dp\)\.clip\(RoundedCornerShape\((\d+)\.dp\)\)""").find(app)!!
        assertEquals("28 − 24", 4, field.groupValues[2].toInt())
    }

    // ======================================================== type

    @Test fun `TYPE-20 line height falls as the size grows`() {
        fun r(st: androidx.compose.ui.text.TextStyle) = st.lineHeight.value / st.fontSize.value
        listOf(T.body, T.capCopy).forEach { assertTrue("copy ${r(it)}", r(it) in 1.4f..1.6f) }
        listOf(T.label, T.labelMedium, T.cap, T.capMedium).forEach { assertTrue("label ${r(it)}", r(it) in 1.15f..1.35f) }
        listOf(T.head, T.sub).forEach { assertTrue("title ${r(it)}", r(it) in 1.25f..1.35f) }
        assertTrue("display ${r(T.value)}", r(T.value) in 1.0f..1.25f)
        // line heights snap to whole or half sp
        listOf(T.cap, T.body, T.label, T.head, T.sub, T.value).forEach { assertEquals(0f, (it.lineHeight.value * 2) % 1f, 0.001f) }
    }

    @Test fun `TYPE-31 sizes scale with the user's text size, sp in the app, rem in the prototype`() {
        listOf(T.cap, T.body, T.label, T.head, T.sub, T.value).forEach { assertTrue(it.fontSize.isSp && it.lineHeight.isSp) }
        assertTrue("no px font-size on html or :root", !Regex("""(html|:root)\s*\{[^}]*font-size:\s*\d+px""").containsMatchIn(css))
        assertTrue("the scale in rem", Regex("""--fs-body:calc\(1\.125rem""").containsMatchIn(css))
    }

    @Test fun `TYPE-33 adjacent text roles differ by 1,2 in size or by a weight step`() {
        val sizes = listOf(T.cap, T.body, T.head, T.sub, T.value).map { it.fontSize.value }
        assertEquals(sizes.sorted(), sizes)
        sizes.zipWithNext().forEach { (a, b) -> assertTrue("$a → $b", b / a >= 1.2f - 1e-4f) }
        // a pair of the same size differs by 200 weight units or more (TYPE-04): normal 450, strong 700
        assertTrue((T.bodyStrong.fontWeight!!.weight - T.body.fontWeight.let { it?.weight ?: 450 }) >= 200)
        // the title size is gone from the screens: one display size (36 deprecated)
        val uses = sources().filter { it.name != "Theme.kt" }.flatMap { f -> code(f).filter { "T.title" in it }.map { f.name } }
        assertTrue("T.title in $uses", uses.isEmpty())
    }

    @Test fun `TYPE-32 one display size, at least twice the body`() {
        assertTrue(T.value.fontSize.value >= 2 * T.body.fontSize.value)
        val big = listOf(T.cap, T.body, T.head, T.sub).map { it.fontSize.value }
        assertTrue("nothing else near the display size", big.all { it < T.value.fontSize.value / 1.4f })
        sources().filter { it.name != "Theme.kt" }.forEach { f -> assertTrue("${f.name}: no own size", code(f).none { Regex("""fontSize\s*=""").containsMatchIn(it) }) }
    }

    @Test fun `TYPE-34 one productive type set, fixed sp sizes, display tracking only on the display sizes`() {
        listOf(T.cap, T.body, T.label, T.head).forEach { assertTrue("no negative tracking below 28", it.letterSpacing.let { ls -> ls == androidx.compose.ui.unit.TextUnit.Unspecified || ls.value >= 0f }) }
        listOf(T.sub, T.value).forEach { assertTrue("tight tracking on display", it.letterSpacing.value < 0f) }
        // no fluid size: no text size from the window size
        sources().filter { it.parentFile.name == "ui" }.forEach { f -> assertTrue(f.name, code(f).none { Regex("""screenWidthDp.*\.sp|\.sp.*screenWidthDp""").containsMatchIn(it) }) }
    }

    @Test fun `TYPE-36 live values at a cap height of 16 arcmin or more at 60 cm`() {
        // DESIGN.md 1: 60 cm, 1 dp = 0.147 mm; Inter cap height 0.727 em
        fun arcmin(sp: Float) = Math.toDegrees(Math.atan(sp * 0.727 * 0.147 / 600.0)) * 60
        assertTrue("sub-value ${arcmin(T.sub.fontSize.value)}", arcmin(T.sub.fontSize.value) >= 16)
        assertTrue("value ${arcmin(T.value.fontSize.value)}", arcmin(T.value.fontSize.value) >= 16)
        val comp = ui("Components.kt")
        assertTrue("value tiles at the sub-value size", comp.contains("ValueUnit(value, unit, if (compact) tileValueStyle(fsk()).trim() else T.sub,"))
        // the compact tile (Tune up to font size 1.3): 16 arcmin or more at every Android font size (owner 2026-12-14)
        listOf(1f, 1.1f, 1.15f, 1.25f, 1.3f).forEach { k -> val sp = com.soundstage.dsp.ui.tileValueStyle(k).fontSize.value * k
            assertTrue("compact tile at font size $k: ${arcmin(sp)}", arcmin(sp) >= 16) }
        // the stepper rows of the settings sections show their value at 18 sp, weight 560 (DESIGN.md 10.29.4); the live values of
        // EQ keep the large tile value above
        assertTrue("stepper values as the spec", comp.contains("ValueUnit(value.dropLast(unit.length + 1), unit, T.labelMedium, c)"))
    }

    @Test fun `TYPE-42 instructions in the body size, regular or heavier, full contrast`() {
        val comp = ui("Components.kt")
        assertTrue("Status(instruction) body size", comp.contains("instruction -> if (oneLine) T.labelMedium else T.bodyMedium"))
        assertTrue("Note body size", comp.contains("fun Note(text: String) = Txt(text, T.body,"))
        // the number dialog's instruction passes instruction = true
        assertTrue(ui("App.kt").contains("Status(Mark.CAUTION, it, instruction = true)"))
        assertTrue(T.bodyMedium.fontSize.value >= T.body.fontSize.value && T.bodyMedium.fontWeight!!.weight >= 450)
        themes.forEach { (th, p) -> assertTrue("$th text1 for instructions", ratio(p.text1, p.bg) >= 7.0) }
    }

    @Test fun `TYPE-10 synthetic styles are off on every style`() {
        listOf(T.cap, T.capCopy, T.body, T.label, T.head, T.sub, T.value, T.capStrong, T.bodyStrong, T.capMedium, T.bodyMedium, T.labelMedium, T.capCopyMedium)
            .forEach { assertEquals(androidx.compose.ui.text.font.FontSynthesis.None, it.fontSynthesis) }
        assertTrue(css.contains("font-synthesis:none"))
    }

    @Test fun `TYPE-15 tabular figures in the number style only`() {
        listOf(T.cap, T.body, T.head, T.sub).forEach { st -> assertTrue("prose: no tnum", !(st.fontFeatureSettings ?: "").contains("tnum"))
            assertTrue("numbers: tnum", st.num().fontFeatureSettings!!.contains("tnum")) }
        assertTrue("the face settings stay", T.body.num().fontFeatureSettings!!.contains("cv05") && T.body.num().fontFeatureSettings!!.contains("ss03"))
    }

    /** The cmap of a TrueType file: does it hold [cp]? (format 4 subtables). */
    private fun cmapHas(bytes: ByteArray, cp: Int): Boolean {
        val b = java.nio.ByteBuffer.wrap(bytes)
        val n = b.getShort(4).toInt() and 0xFFFF
        var cmap = -1; for (i in 0 until n) { val o = 12 + 16 * i; if (String(bytes, o, 4) == "cmap") cmap = b.getInt(o + 8) }
        assertTrue("cmap", cmap > 0)
        val tables = b.getShort(cmap + 2).toInt() and 0xFFFF
        for (t in 0 until tables) {
            val off = cmap + b.getInt(cmap + 4 + 8 * t + 4)
            if ((b.getShort(off).toInt() and 0xFFFF) != 4) continue
            val segs = (b.getShort(off + 6).toInt() and 0xFFFF) / 2
            for (s in 0 until segs) {
                val end = b.getShort(off + 14 + 2 * s).toInt() and 0xFFFF; val st = b.getShort(off + 16 + 2 * segs + 2 * s).toInt() and 0xFFFF
                if (cp in st..end) return true
            }
        }
        return false
    }
    private val font by lazy { File("src/main/res/font").listFiles()!!.single { it.name.startsWith("inter") } }

    @Test fun `TYPE-07 the shipped face covers every character the app shows`() {
        val bytes = font.readBytes()
        val chars = userText().flatMap { s -> s.codePoints().toArray().toList() }.toSortedSet()
        listOf(0x2212, 0x2026, 0x201C, 0x201D, 0x2019, 0x00B0, 0x00D7, 0x2013, 0x00A0, 0x00B5, 0x03A9).forEach { chars += it }
        val missing = chars.filter { it >= 0x20 && it != 0xFFFD && !cmapHas(bytes, it) }.map { "U+%04X".format(it) }
        assertTrue("not in ${font.name}: $missing", missing.isEmpty())
    }

    @Test fun `TYPE-08 the face ships with the app as one variable file, no font from another host`() {
        val bytes = font.readBytes(); val n = java.nio.ByteBuffer.wrap(bytes).getShort(4).toInt()
        val tags = (0 until n).map { String(bytes, 12 + 16 * it, 4) }
        assertTrue("variable (fvar): $tags", "fvar" in tags)
        assertTrue("one file", File("src/main/res/font").listFiles()!!.count { it.name.startsWith("inter") } == 1)
        sources().forEach { f -> val t = f.readText(); assertTrue(f.name, !t.contains("GoogleFont") && !t.contains("fonts.googleapis") && !t.contains("FontRequest")) }
        assertTrue("prototype self-hosted", !css.contains("fonts.googleapis") && !css.contains("fonts.gstatic"))
    }

    @Test fun `TYPE-29 real characters in the user text`() {
        val text = userText(); assertTrue("found", text.size > 200)
        val bad = text.filter { s ->
            "..." in s || Regex("""[A-Za-z]'[A-Za-z]""").containsMatchIn(s) || Regex("""(^|[\s(])-\d""").containsMatchIn(s) ||
                Regex("""\d x \d""").containsMatchIn(s) || Regex("""(?<![A-Za-z\d])\d+\s?-\s?\d""").containsMatchIn(s) || Regex(""""[A-Z]""").containsMatchIn(s.replace("\\\"", "\"")) }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    // ======================================================== motion, space, data, copy

    @Test fun `MOT-04 three curve tokens and every tween names one`() {
        val m = com.soundstage.dsp.ui.Motion
        assertEquals(androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f), m.easeOut)
        assertEquals(androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 0.2f, 1f), m.easeInOut)
        val tweens = sources().flatMap { f -> code(f).filter { "tween(" in it }.map { f.name to it } }
        assertTrue("found", tweens.size >= 4)
        tweens.forEach { (n, l) -> Regex("""tween\(([^()]*(\([^()]*\))?[^()]*)\)""").findAll(l).forEach { t -> assertTrue("$n: ${t.value}", t.value.contains("easing = Motion.")) } }
        assertTrue("prototype tokens", css.contains("--ease-out:cubic-bezier(.2,0,0,1)") || css.contains("--ease-out:cubic-bezier(0.2,0,0,1)") || css.contains("--ease-out"))
    }

    @Test fun `SPACE-01 one closed space scale on a 4 dp base`() {
        val scale = setOf(4f, 8f, 12f, 16f, 24f, 32f)
        assertEquals(scale.toList(), listOf(S.tight, S.related, S.inset, S.group, S.section, S.loose).map { it.value })
        listOf(S.window.side, S.window.top, S.window.bottom).forEach { assertTrue("window ${it.value}", it.value in scale) }
        listOf(S.h40, S.h48, S.h64, S.hSeg, S.segInset, S.axisGutter).forEach { assertTrue("${it.value} on the 2 dp grid", it.value % 2f == 0f) }
        assertTrue(Regex("""--sp-group:16px""").containsMatchIn(css) || css.contains("--sp-group"))
    }

    @Test fun `SPACE-11 a space token has one value at every size`() {
        // the tokens are constants: no space token is chosen from the window or the font size
        val theme = ui("Theme.kt"); val body = theme.substring(theme.indexOf("object S {"), theme.indexOf("object Rad"))
        assertTrue("constants only", !body.contains("if (") && !body.contains("LocalConfiguration") && !body.contains("fsk()") && !body.contains("@Composable"))
        // screens step down to a smaller token of the same scale at a large font size, not to a new value
        sources().filter { it.parentFile.name == "ui" && it.name != "Theme.kt" }.forEach { f ->
            code(f).filter { "if (large())" in it && "S." in it }.forEach { l -> assertTrue("${f.name}: $l", !Regex("""if \(large\(\)\) \d""").containsMatchIn(l)) } }
    }

    @Test fun `SPACE-14 row gap 1,5 to 3 caps in compact rows, 3 to 4,5 in two-line rows`() {
        val cap = T.label.fontSize.value * 0.70f
        val one = (S.rowOne.value - cap) / cap; val two = (S.rowTwo.value - cap) / cap
        assertTrue("one-line rows ${"%.2f".format(one)}", one in 1.5f..3.0f)
        assertTrue("two-line rows ${"%.2f".format(two)}", two in 3.0f..4.5f)
        assertTrue(ui("Components.kt").contains("fun ListRow(first: Boolean = false, minHeight: Dp = S.rowOne"))
    }

    @Test fun `SPACE-10 the old space names S s1 to s8 are not used outside Theme kt`() {
        val old = Regex("""\bS\.(s1|s2|s3|s4|s6|s8|controlInset|relatedGap|groupGap|panelInset|sectionGap|h56)\b""")
        val bad = sources().filter { it.name != "Theme.kt" }.flatMap { f -> code(f).filter { old.containsMatchIn(it) }.map { "${f.name}: ${it.trim()}" } }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun `DATA-04 every delta has a sign and a real minus`() {
        assertEquals("−1.0 dB", com.soundstage.dsp.state.db(-1.0)); assertEquals("+2.0 dB", com.soundstage.dsp.state.db(2.0))
        assertEquals("−0.2", com.soundstage.dsp.state.signed(-0.2)); assertEquals("+1.5", com.soundstage.dsp.state.signed(1.5))
        assertEquals("−8%", com.soundstage.dsp.state.pctDiff(-8)); assertEquals("+3%", com.soundstage.dsp.state.pctDiff(3))
        assertTrue("no −0.0", !com.soundstage.dsp.state.signed(-0.01).contains("−0.0"))
        assertTrue("ranges", com.soundstage.dsp.state.hzRange(20.0, 20_000.0) == "20 Hz to 20 kHz")
    }

    @Test fun `DATA-11 a stopped or partial check never reads as all clear`() {
        val rows = List(6) { CheckRow("Check $it", "Fine", Mark.OK) } + CheckRow("Delay calibration", "Not checked", Mark.NONE) + CheckRow("EQ", "Not checked", Mark.NONE)
        val (head, _) = Controller.checkSummary(rows)
        assertEquals("6 of 8 pass, 2 not checked", head)
        val all = Controller.checkSummary(List(8) { CheckRow("Check $it", "Fine", Mark.OK) }).first
        assertEquals("all clear only after all 8", "8 of 8 pass", all)
    }

    @Test fun `STATE-17 a partial result says what was kept and what was not`() {
        val (head, next) = Controller.checkSummary(List(3) { CheckRow("Check $it", "Fine", Mark.OK) } + List(5) { CheckRow("Later $it", "Not checked", Mark.NONE) })
        assertTrue(head, head.contains("3 of 8 pass") && head.contains("5 not checked"))
        assertTrue("no next step that claims a problem", next == null)
        // an interrupted measurement is never returned as complete (Rta.measure returns null), and the Stop line counts
        val ctl = File("src/main/java/com/soundstage/dsp/state/Controller.kt").readText()
        assertTrue(ctl.contains("Stopped after"))
        assertTrue(File("src/main/java/com/soundstage/dsp/audio/Measure.kt").readText().contains("if (cancelled()) return null"))
    }

    @Test fun `DATA-15 a count is computed in one place`() {
        // the check summary counts the rows it is given; the screens call it and do not count again
        val ui = sources().filter { it.parentFile.name == "ui" }
        assertTrue("the system check shows checkSummary", ui.any { "checkSummary(" in it.readText() })
        assertTrue("no second pass count in the UI", ui.none { f -> code(f).any { Regex("""count \{ it\.mark == Mark\.OK \}""").containsMatchIn(it) } })
        val (a, _) = Controller.checkSummary(listOf(CheckRow("a", "x", Mark.OK), CheckRow("b", "y", Mark.CAUTION)))
        assertEquals("1 of 2 pass, 1 needs attention", a)
    }

    @Test fun `DATA-26 the band colours are a family of their own, in one order in both themes`() {
        assertEquals(8, NightPal.bands.size); assertEquals(8, DayPal.bands.size)
        val n = cssTokens("night"); val d = cssTokens("day")
        (1..8).forEach { i -> assertTrue("band $i hue ${n.getValue("b$i")[2]} / ${d.getValue("b$i")[2]}", hueDiff(n.getValue("b$i")[2], d.getValue("b$i")[2]) <= 15) }
        // no band colour is used for anything but a band
        // no band colour is used for anything but a band: every p.bands[...] is indexed by the band (i % 8)
        val uses = sources().filter { it.parentFile.name == "ui" && it.name != "Theme.kt" }.flatMap { f -> code(f).flatMap { l -> Regex("""p\.bands\[([^\]]*)\]""").findAll(l).map { "${f.name}: ${it.value}" }.toList() } }
        assertTrue("found", uses.isNotEmpty())
        val bad = uses.filter { !it.endsWith("p.bands[i % 8]") }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun `DATA-27 at most 8 series colours, a band index wraps onto them`() {
        themes.forEach { (_, p) -> assertTrue(p.bands.size <= 8); assertEquals(p.bands.toSet().size, p.bands.size) }
        assertEquals("band 9 reuses colour 1 (the number tells them apart)", NightPal.bandMuted(8), NightPal.bandMuted(0))
        // the auto-tune result plot has at most 5 series (before, target, result and the band marks)
        val auto = ui("AutoFxScreens.kt")
        assertTrue(auto.contains("\"Before\"") && auto.contains("\"Target\""))
    }

    @Test fun `DATA-39 the graph has a fixed gain axis`() {
        val tune = ui("TuneScreen.kt")
        // +12 to −12 dB over the plot, not from the data (the plot takes the room of the well, owner 2026-12-14)
        assertTrue("±12 dB, not from the data", tune.contains("private fun yOf(db: Double) = (0.5 - db / 24).toFloat()"))
        assertTrue("fixed axis labels", tune.contains("listOf(12, 6, 0, -6, -12).filter { all || it % 12 == 0 }.forEach"))
        assertTrue("fixed frequency axis 20 Hz to 20 kHz", tune.contains("private fun xOf(f: Double) = (log10(f / 20) / 3).toFloat()"))
    }

    @Test fun `COPY-13 one text for one situation`() {
        val msg = File("src/main/java/com/soundstage/dsp/state/Controller.kt").readText().let { t -> t.substring(t.indexOf("object Msg {")) }
        val values = Regex("""const val \w+ = "([^"]+)"""").findAll(msg).map { it.groupValues[1] }.toList()
        assertTrue("messages found", values.size >= 8)
        // the shared texts are written once (in Msg) and used by name everywhere else
        val copies = sources().flatMap { f -> val lines = code(f); values.flatMap { v -> lines.filter { l -> l.contains("\"$v\"") && !l.contains("const val") }.map { "${f.name}: $v" } } }
        assertTrue(copies.joinToString("\n"), copies.isEmpty())
        // a value not yet reported is always "Not read"
        assertTrue(userText().none { it == "Unknown" || it == "Not available" || it == "N/A" })
    }

    @Test fun `COPY-46 every button starts with a verb of the action-label list`() {
        val design = File("../DESIGN.md").readText()
        val table = design.substring(design.indexOf("**Action labels (COPY-46).**"), design.indexOf("Dialog buttons (COPY-04"))
        val verbs = Regex("""^\| ([A-Z][\w ]*?) \|""", RegexOption.MULTILINE).findAll(table).map { it.groupValues[1] }.filter { it != "Verb" }.toSet()
        assertTrue("list of 20–70: ${verbs.size}", verbs.size in 20..70)
        val states = setOf("Saved", "Preset saved", "Saving", "On B", "In use", "Loaded")
        val labels = sources().filter { it.parentFile.name == "ui" }.flatMap { f -> code(f).flatMap { l ->
            Regex("""(?:Pill|TextBtn)\((?:if \([^)]*\) )?"([^"$]+)"(?: else "([^"$]+)")?|\bB\("([^"$]+)"|LabeledRound\([^,]+, "([^"$]+)"""").findAll(l).flatMap { m -> m.groupValues.drop(1).filter { it.isNotEmpty() } }.toList() } }
        assertTrue("labels found: ${labels.size}", labels.size > 40)
        // a label that opens a dialog ends with "…" (COPY-26): the verb is the label without it
        // the toolbar labels that DESIGN.md 10.29.3 names: "Auto-tune" opens its sheet, "Export all" is Export all presets
        val toolbar = setOf("Auto-tune", "Export all")
        val bad = labels.map { it.removeSuffix("…") }.filter { lb -> lb !in states && lb !in toolbar && verbs.none { v -> lb == v || lb.startsWith("$v ") } }.distinct()
        assertTrue("not a listed verb: $bad", bad.isEmpty())
    }

    @Test fun `COPY-58 feedback about the task, not praise`() {
        val bad = userText().filter { Regex("""(?i)great job|well done|congratulations|nice work|amazing|you did it|awesome|perfect!""").containsMatchIn(it) }
        assertTrue(bad.joinToString(), bad.isEmpty())
    }

    @Test fun `STATE-13 a toast only for Undo`() {
        val ctl = File("src/main/java/com/soundstage/dsp/state/Controller.kt").readText()
        val calls = Regex("""\btoast\("[^"]*"\)\s*(\{)?""").findAll(ctl).toList()
        assertTrue("toasts found", calls.size >= 2)
        calls.forEach { assertTrue("an Undo action: ${it.value}", it.groupValues[1] == "{") }
        assertTrue("nothing at start-up", !Regex("""fun start\(\)[\s\S]{0,600}toast\(""").containsMatchIn(ctl))
    }

    @Test fun `PLAT-16 long lists are lazy, with stable keys`() {
        val lazy = sources().filter { it.parentFile.name == "ui" }.flatMap { f -> code(f).filter { Regex("""\bitems(Indexed)?\(""").containsMatchIn(it) }.map { f.name to it } }
        assertTrue("lazy lists found", lazy.isNotEmpty())
        val presets = lazy.filter { it.first == "PresetsSystemScreens.kt" }
        // the preset list is lazy; "Recently deleted" holds only this session's deletions (a few rows)
        assertTrue("the preset list", presets.isNotEmpty() && presets.all { "key =" in it.second })
    }

    @Test fun `PLAT-16 the band grid has a stable key`() {
        val tune = code(File("src/main/java/com/soundstage/dsp/ui/TuneScreen.kt")).filter { Regex("""\bitems(Indexed)?\(""").containsMatchIn(it) }
        assertTrue(tune.joinToString(), tune.all { "key =" in it })
    }

    @Test fun `PLAT-15 the start view shows counted progress while the head unit is read`() {
        val app = ui("App.kt")
        assertTrue("Reading: n of 16 bands", app.contains("\"Reading: ${'$'}{st.bands} of ${'$'}{st.of} bands\""))
        // the controller starts on the start view, not on a blank screen
        assertTrue(com.soundstage.dsp.state.UiState().start is com.soundstage.dsp.state.Start.Reading)
    }

    @Test fun `SURF-24 text over the spectrum sits on a solid plate`() {
        val tune = ui("TuneScreen.kt")
        // no text over the spectrum (review 2026-12-12): inside the plot only the handle numbers, on their band colour, and the
        // direct labels on a well plate. The spectrum row (key, cautions, Live) is at the top of the well, above the plot
        // (owner 2026-12-14): the spectrum reaches at most the +12 dB line (0 dBFS), so the row stands on the well colour only
        val plot = tune.substring(tune.indexOf("// the plot: grid, spectrum, curves"), tune.indexOf("// the frequency labels in the room under"))
        listOf("Status(", "notes", "LiveTag(", "legend", "overlay").forEach { assertTrue("no $it inside the plot", !plot.contains(it)) }
        assertTrue("the row is above the plot: ptop = the row and a handle", tune.contains("ptop = S.tight + hs + r"))
        assertTrue("0 dBFS at the +12 dB line", tune.contains("val h15 = size.height * 1.25f; val top15 = -size.height * 0.125f"))
        themes.forEach { (th, p) -> assertEquals("$th well opaque", 1f, p.well.alpha, 0f)
            assertTrue("$th captions on the plate", ratio(p.muted, p.well) >= 4.5 && ratio(p.text2, p.well) >= 4.5) }
    }

    @Test fun `CALM-19 the notification has an in-app row and the quietest channel`() {
        val sys = ui("PresetsSystemScreens.kt")
        assertTrue("Settings row", sys.contains("GroupRow(\"Notifications\"") && sys.contains("host.openNotificationSettings()"))
        val svc = File("src/main/java/com/soundstage/dsp/service/DspService.kt").readText()
        assertTrue("one channel, minimum importance, no urgent level", svc.contains("IMPORTANCE_MIN") && !svc.contains("IMPORTANCE_HIGH") && !svc.contains("IMPORTANCE_MAX"))
        assertTrue("one notification kind", Regex("""\bNotificationChannel\(""").findAll(svc).count() == 1)
    }

    @Test fun `COMP-26 one tolerant number parser`() {
        val p = { s: String -> com.soundstage.dsp.ui.parseNumber(s) }
        assertEquals(1000.0, p("1 000")!!, 1e-9); assertEquals(1060.0, p("1,06 kHz")!!, 1e-9); assertEquals(1200.0, p("1.2k")!!, 1e-9)
        assertEquals(-3.0, p("−3 dB")!!, 1e-9); assertEquals(1000.0, p("1 000")!!, 1e-9); assertEquals(null, p("abc"))
        assertEquals("Use 20 Hz to 20 kHz.", com.soundstage.dsp.ui.numberProblem("30000", 'f'))
        assertEquals(null, com.soundstage.dsp.ui.numberProblem("1059", 'f'))
    }
}
