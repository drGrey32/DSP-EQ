package com.soundstage.dsp

import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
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
        assertEquals("Custom 1", StockBackup.name(StockBackup.SNAPSHOT_AT))
        // the design shows the same curve (design/nightdrive/_script.part)
        val script = listOf(File("design/nightdrive/_script.part"), File("../design/nightdrive/_script.part")).first { it.exists() }.readText()
        assertTrue(script.contains("name:'Custom 1'"))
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

    @Test fun autoTune17DecIsTheOwnersPresetAndTheStartDefault() {
        val d = PresetStore.AUTOTUNE_17_DEC
        // the owner's export: the same id, so the head unit's own copy is kept and not doubled
        assertEquals("p1797536897502", d.id); assertEquals("Auto-tune 17 Dec", d.name); assertEquals(PresetKind.USER, d.kind)
        assertEquals(listOf(4.5, -4.5, 3.0, -3.5, -3.0, -2.2, -6.6, -2.3), d.bands.map { it.gain })
        assertEquals(PresetStore.DEFAULT_ID, d.id)
        assertTrue(PresetStore.defaults().any { it.id == PresetStore.DEFAULT_ID })
        val script = listOf(File("design/nightdrive/_script.part"), File("../design/nightdrive/_script.part")).first { it.exists() }.readText()
        assertTrue(script.contains("activeId:'dec17'") && script.contains("name:'Auto-tune 17 Dec'"))
        val src = listOf(File("src/main/java/com/soundstage/dsp/state/Controller.kt"), File("app/src/main/java/com/soundstage/dsp/state/Controller.kt")).first { it.exists() }.readText()
        assertTrue("the one-time switch never risks unsaved changes or the preset on B", src.contains("!unsaved && settings.bId != PresetStore.DEFAULT_ID"))
    }

    @Test fun aAndBNeverHoldTheSamePreset() {
        val src = listOf(File("src/main/java/com/soundstage/dsp/state/Controller.kt"), File("app/src/main/java/com/soundstage/dsp/state/Controller.kt")).first { it.exists() }.readText()
        assertTrue("Load to B refuses the preset on A", src.contains("fun loadToB(id: String) { if (id == _state.value.activeId) return;"))
        assertTrue("the preset on B cannot go to A, and B is never emptied by a load", src.contains("if (id == _state.value.bId) return") && !src.contains("clearB()"))
        assertTrue("a start never puts the B preset on A", src.contains("_state.value.presets.filter { it.id != _state.value.bId }"))
        assertTrue("the last preset in use comes back at a start", src.contains("enterReady(settings.activeId ?: PresetStore.DEFAULT_ID)"))
        assertTrue("Flat stays after the read", src.contains("s.presets.filter { it.id != StockBackup.ID }"))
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
