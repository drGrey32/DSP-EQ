package com.soundstage.dsp

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.soundstage.dsp.state.hz
import com.soundstage.dsp.state.hzParts
import com.soundstage.dsp.state.hzRange
import com.soundstage.dsp.state.db
import com.soundstage.dsp.state.pct
import com.soundstage.dsp.ui.DayPal
import com.soundstage.dsp.ui.NightPal
import com.soundstage.dsp.ui.Pal
import com.soundstage.dsp.ui.T
import com.soundstage.dsp.ui.errorChange
import com.soundstage.dsp.ui.imageAt
import com.soundstage.dsp.ui.isNumeric
import com.soundstage.dsp.ui.measureHeading
import com.soundstage.dsp.ui.num
import com.soundstage.dsp.ui.numberProblem
import com.soundstage.dsp.ui.textPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The rows of the 2026-12-12 recheck that needed a test (COL-17, COL-18, DATA-03, DATA-45) and the review fixes of the same
 * day. The colour tests measure the compiled tokens (TokensGen.kt through Theme.kt), not the CSS.
 */
class RuleTestsY {
    private fun lin(v: Float): Double = if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
    private fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    private fun over(c: Color, under: Color) = Color(c.red * c.alpha + under.red * (1 - c.alpha), c.green * c.alpha + under.green * (1 - c.alpha), c.blue * c.alpha + under.blue * (1 - c.alpha))
    private fun wcag(a: Color, b: Color): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    /** APCA 0.0.98G, the magnitude of Lc. */
    private fun apca(text: Color, bg: Color): Double {
        fun y(c: Color) = 0.2126729 * Math.pow(c.red.toDouble(), 2.4) + 0.7151522 * Math.pow(c.green.toDouble(), 2.4) + 0.0721750 * Math.pow(c.blue.toDouble(), 2.4)
        fun clamp(v: Double) = if (v < 0.022) v + Math.pow(0.022 - v, 1.414) else v
        val yt = clamp(y(text)); val yb = clamp(y(bg))
        if (Math.abs(yb - yt) < 0.0005) return 0.0
        return if (yb > yt) { val s = (Math.pow(yb, 0.56) - Math.pow(yt, 0.57)) * 1.14; if (s < 0.1) 0.0 else (s - 0.027) * 100 }
        else { val s = (Math.pow(yb, 0.65) - Math.pow(yt, 0.62)) * 1.14; if (s > -0.1) 0.0 else -(s + 0.027) * 100 }
    }
    private val themes = listOf("Night" to NightPal, "Day" to DayPal)
    /** The surfaces text sits on: the page, the control fill, the selected fill, the plot well (translucent ones on the page). */
    private fun surfaces(p: Pal) = listOf("page" to p.bg, "control" to over(p.control, p.bg), "raised" to over(p.raised, p.bg), "well" to over(p.well, p.bg))

    // ======================================================== colour

    @Test fun `COL-17 every text token on every surface at 4,5 to 1 or more, in both themes`() {
        themes.forEach { (th, p) -> surfaces(p).forEach { (sn, s) ->
            listOf("text 1" to p.text1, "text 2" to p.text2, "text 3" to p.muted).forEach { (tn, t) ->
                val r = wcag(t, s); assertTrue("$th $tn on $sn: ${"%.2f".format(r)}", r >= 4.5) } } }
        themes.forEach { (th, p) -> val r = wcag(p.onAccent, p.accentFill); assertTrue("$th text on the primary fill: $r", r >= 4.5) }
    }

    @Test fun `COL-17 non-text parts at 3 to 1 or more - control edge, focus ring, status marks, band colours, primary fill`() {
        themes.forEach { (th, p) ->
            val page = p.bg; val control = over(p.control, p.bg); val well = over(p.well, p.bg)
            listOf("edge on page" to wcag(p.edge, page), "edge on control" to wcag(p.edge, control),
                "focus ring on page" to wcag(p.accent, page), "focus ring on control" to wcag(p.accent, control),
                "caution mark on page" to wcag(p.caution, page), "caution mark on control" to wcag(p.caution, control),
                "danger mark on page" to wcag(p.danger, page), "danger mark on control" to wcag(p.danger, control),
                "primary fill on page" to wcag(p.accentFill, page)).forEach { (n, r) -> assertTrue("$th $n: ${"%.2f".format(r)}", r >= 3.0) }
            p.bands.forEachIndexed { i, b -> val r = wcag(b, well); assertTrue("$th band ${i + 1} on the well: $r", r >= 3.0) }
        }
    }

    /**
     * COL-18 APCA by size, the second test after WCAG (above). Values, labels and titles are text 1: Lc 75 or more on every
     * surface (body 16–18 px). The primary label (18 px, 700) is "other content text": Lc 60 or more. Text 2 (secondary
     * sentences, 18 px) and text 3 (captions, 15 px) do not reach the rule's body levels (75 and 90) in every pair: the pairs
     * below are the known shortfall, recorded for the owner in notes-Y (2026-12-12); this test keeps the list from growing
     * and holds the floors text 2 Lc 60 and text 3 Lc 45.
     */
    @Test fun `COL-18 APCA by size on the compiled tokens, the known shortfall does not grow`() {
        val short = HashSet<String>()
        themes.forEach { (th, p) -> surfaces(p).forEach { (sn, s) ->
            val t1 = apca(p.text1, s); assertTrue("$th text 1 on $sn Lc $t1", t1 >= 75)
            val t2 = apca(p.text2, s); assertTrue("$th text 2 on $sn Lc $t2 (floor 60)", t2 >= 60); if (t2 < 75) short += "$th text2/$sn"
            val t3 = apca(p.muted, s); assertTrue("$th text 3 on $sn Lc $t3 (floor 45)", t3 >= 45); if (t3 < 90) short += "$th text3/$sn" } }
        themes.forEach { (th, p) -> val lc = apca(p.onAccent, p.accentFill); assertTrue("$th primary label Lc $lc", lc >= 60) }
        val known = setOf("Night text2/page", "Night text2/control", "Night text2/raised", "Night text2/well", "Day text2/control",
            "Night text3/page", "Night text3/control", "Night text3/raised", "Night text3/well",
            "Day text3/page", "Day text3/control", "Day text3/raised", "Day text3/well")
        assertTrue("new APCA shortfall: ${short - known}", (short - known).isEmpty())
    }

    // ======================================================== data

    @Test fun `DATA-03 one formatter per quantity - frequency, gain, percent and range`() {
        // frequency: whole Hz below 10 kHz, kHz with 2 decimals from 10 kHz; the same in the chip, the tile and the dialog
        assertEquals("1059 Hz", hz(1059.4)); assertEquals("12.50 kHz", hz(12_500.0)); assertEquals("20 kHz", hz(20_000.0, true))
        assertEquals("16.00" to "kHz", hzParts(16_000.0)); assertEquals("16.00k", com.soundstage.dsp.ui.chipHz(16_000.0))
        // gain: always one decimal, the U+2212 minus, a sign on a delta
        assertEquals("−1.0 dB", db(-1.0)); assertEquals("+4.5 dB", db(4.5)); assertEquals("2.1 dB", db(2.1, false))
        // percent with no space (en), and the one range form "to"
        assertEquals("78%", pct(78)); assertEquals("20 Hz to 20 kHz", hzRange(20.0, 20_000.0))
        // the number dialog says its range with the same formatter
        assertEquals("Use 20 Hz to 20 kHz.", numberProblem("5", 'f'))
        // no hand-typed decimal format for these quantities outside Format.kt
        val ui = File("src/main/java/com/soundstage/dsp/ui").walk().filter { it.extension == "kt" }.map { it.readText() }.joinToString("\n")
        assertTrue("no \"%.1f dB\" typed in ui/", !Regex("""%\.\df\\u00A0dB|%\.\df dB""").containsMatchIn(ui))
    }

    @Test fun `DATA-45 a number style never ends in an ellipsis and never loses digits`() {
        assertTrue(T.cap.num().isNumeric()); assertTrue(!T.cap.isNumeric())
        listOf(1, 2, Int.MAX_VALUE).forEach { n ->
            val (lines, overflow, wrap) = textPolicy(numeric = true, cut = true, maxLines = n)
            assertNotEquals("max $n: no ellipsis on a number", TextOverflow.Ellipsis, overflow)
            assertEquals("max $n: no line limit on a number", Int.MAX_VALUE, lines); assertTrue(wrap)
        }
        // cut = false: one line, nothing cut, the parent gives it room
        assertEquals(Triple(Int.MAX_VALUE, TextOverflow.Visible, false), textPolicy(numeric = false, cut = false, maxLines = 1))
        // a name keeps its line limit and its ellipsis (LAYOUT-06)
        assertEquals(Triple(1, TextOverflow.Ellipsis, true), textPolicy(numeric = false, cut = true, maxLines = 1))
    }

    // ======================================================== review 2026-12-12

    @Test fun `DATA-49 the auto-tune error change is said without a sign to read the wrong way`() {
        assertEquals("2.1 dB less error", errorChange(1.1 - 3.2))
        assertEquals("0.4 dB more error", errorChange(0.4)); assertEquals("No change in error", errorChange(0.01))
    }

    @Test fun `STATE-05 the Measure heading says the state the button does not`() {
        assertEquals("2 of 5 measured", measureHeading(2, measuring = true, waiting = true))
        assertEquals("Measuring position 3 of 5", measureHeading(2, measuring = true, waiting = false))
        assertEquals("Checking the microphone", measureHeading(0, measuring = true, waiting = false, newMic = true))
        assertEquals("All 5 measured", measureHeading(5, measuring = false, waiting = false))
    }

    @Test fun `TELL-91 the sound image follows fade and balance`() {
        assertEquals(300f, imageAt(240f, 360f, 0.0), 0.01f)
        val rear3 = imageAt(240f, 360f, 3 * 1.5); assertTrue("Rear 3 moves the image at least 25 units back: $rear3", rear3 - 300f >= 25f)
        assertTrue(imageAt(240f, 360f, -3 * 1.5) < 300f); assertTrue(imageAt(243f, 57f, 2 * 1.5) < 150f)
        // the drawing turns 90° clockwise (front at the top): the image point follows, up is the front (DESIGN.md 10.29.5)
        val (_, yFront) = com.soundstage.dsp.ui.imagePoint(10, 7); val (_, yRear) = com.soundstage.dsp.ui.imagePoint(10, 13)
        assertTrue("Front 3 is above Rear 3", yFront < yRear)
        val (xLeft, _) = com.soundstage.dsp.ui.imagePoint(8, 10); val (xRight, _) = com.soundstage.dsp.ui.imagePoint(12, 10)
        assertTrue("Left 2 is left of Right 2", xLeft < xRight)
    }

    @Test fun `COPY-04 button labels of 3 words at most, the volume and system checks`() {
        val ui = File("src/main/java/com/soundstage/dsp/ui").walk().filter { it.extension == "kt" }.map { it.readText() }.joinToString("\n")
        assertTrue(!ui.contains("\"Run the volume check\"") && !ui.contains("\"Run the system check\""))
        assertTrue(ui.contains("\"Run volume check\"") && ui.contains("\"Run system check\""))
    }

    @Test fun `COPY-01 the start view says one instruction per sentence`() {
        val app = File("src/main/java/com/soundstage/dsp/ui/App.kt").readText()
        assertTrue(!app.contains("Make sure the head unit has its stock FYT software, then try again"))
        // 3 sentences, one instruction; "Try again" is the button (COPY-28, fix pass 2026-12-13)
        assertTrue(app.contains("Check that the head unit has its stock FYT software.\""))
    }
}
