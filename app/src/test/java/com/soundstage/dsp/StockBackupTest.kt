package com.soundstage.dsp

import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.StockBackup
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.dsp.ChipBell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The read-only preset is the stock equalizer app's curve, kept once, not the last read (DESIGN.md 10.39). */
class StockBackupTest {
    @Test fun snapshotIsTheStockEqualizerOf5Dec() {
        val raw = StockBackup.SNAPSHOT_RAW
        assertEquals(16, raw.size)
        // docs/HEADUNIT_AUDIO.md 8.2: the centres and the gains in dB (raw 12 = 0 dB)
        assertEquals(listOf(30, 50, 80, 125, 200, 320, 500, 800, 1000, 1250, 2000, 3000, 5000, 8000, 12000, 16000), raw.map { it.first })
        assertEquals(listOf(-4, -3, -2, -1, -2, -2, -1, -2, -3, -3, -2, -2, -3, -2, -4, -3), raw.map { ChipBell(it.first, it.second, it.third).gainDb })
        assertEquals("Stock equalizer, 5 Dec", StockBackup.name(StockBackup.SNAPSHOT_AT))
        // the design shows the same curve (design/nightdrive/_script.part)
        val script = listOf(File("design/nightdrive/_script.part"), File("../design/nightdrive/_script.part")).first { it.exists() }.readText()
        assertTrue(script.contains("name:'Stock equalizer, 5 Dec'"))
        assertTrue(script.contains("g:[-4,-3,-2,-1,-2,-2,-1,-2,-3,-3,-2,-2,-3,-2,-4,-3]"))
    }

    @Test fun backupKeepsItsBandsOverARestart() {
        val bands = listOf(Band(BandType.BELL, 30.0, -4.0, 2.0), Band(BandType.BELL, 500.0, -1.0, 4.0))
        val b = StockBackup(StockBackup.SNAPSHOT_AT, bands, null)
        val back = StockBackup.fromJson(b.toJson())!!
        assertEquals(b, back)
        val p = back.preset()
        assertEquals("stock", p.id); assertEquals(PresetKind.STOCK, p.kind); assertTrue(p.readOnly)
        assertEquals(bands, p.bands); assertNull(p.rear)
        val split = StockBackup(1L, bands, bands.map { it.copy(gain = 0.0) })
        assertEquals(split, StockBackup.fromJson(split.toJson()))
    }

    @Test fun damagedOrEmptyBackupIsNotUsed() {
        assertNull(StockBackup.fromJson(null))
        assertNull(StockBackup.fromJson("{"))
        assertNull(StockBackup.fromJson("""{"at":1,"bands":[]}"""))
    }

    @Test fun laterReadsDoNotReplaceTheBackup() {
        // the controller stores the backup only when none is stored (first read, or the 5 Dec read for an older install)
        val src = listOf(File("src/main/java/com/soundstage/dsp/state/Controller.kt"), File("app/src/main/java/com/soundstage/dsp/state/Controller.kt")).first { it.exists() }.readText()
        assertTrue(src.contains("StockBackup.fromJson(settings.stockBackup)\n            ?: "))
        assertTrue(!src.contains("\"Head-unit equalizer\", PresetKind.STOCK"))
    }
}
