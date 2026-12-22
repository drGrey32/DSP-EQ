package com.soundstage.dsp.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.soundstage.dsp.data.Preset
import com.soundstage.dsp.data.PresetKind
import com.soundstage.dsp.data.PresetStore
import com.soundstage.dsp.data.Settings
import com.soundstage.dsp.dsp.Band
import com.soundstage.dsp.dsp.BandType
import com.soundstage.dsp.state.Controller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Owner 2026-12-21: "Make sure doing any updates preserves all settings and presets". The data as 0.3.8 stores it on the
 * head unit goes through the new version: every preset and every setting stays (DESIGN.md 10.40).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UpgradeKeepsDataTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val night = Preset("p1797000000001", "Night drive", PresetKind.USER, listOf(Band(BandType.BELL, 80.0, 3.0, 1.0)))
    private val auto5 = Preset("p1797000000002", "Auto-tune 5 Dec", PresetKind.USER, listOf(Band(BandType.BELL, 250.0, -4.0, 2.0)), rear = listOf(Band(BandType.BELL, 300.0, -2.0, 2.0)))

    @Before fun clean() {
        File(ctx.filesDir, "presets.json").delete()
        ctx.getSharedPreferences("soundstage", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** 0.3.8 wrote the owner's presets and its defaults list ("rec3" deleted by the owner). */
    private fun old038(vararg own: Preset) {
        PresetStore(ctx).save(own.toList())
        ctx.getSharedPreferences("soundstage", Context.MODE_PRIVATE).edit().putStringSet("defaultsAdded", setOf("rec", "flat", "rec3")).commit()
    }

    @Test fun theOwnersAutoTuneIsKeptAsItIsAndNotCopied() {
        // the head unit holds "Auto-tune 17 Dec" with a later edit; the update must not replace or copy it
        val edited = PresetStore.AUTOTUNE_17_DEC.copy(bands = PresetStore.AUTOTUNE_17_DEC.bands.map { it.copy(gain = it.gain + 0.5) })
        old038(night, edited, auto5)
        val after = PresetStore(ctx).load()
        assertEquals("one copy only", 1, after.count { it.id == PresetStore.DEFAULT_ID || it.name == "Auto-tune 17 Dec" })
        assertEquals("the owner's edit stays", edited, after.first { it.id == PresetStore.DEFAULT_ID })
        assertEquals("other presets unchanged, rear bank too", listOf(night, auto5), after.filter { it.id == night.id || it.id == auto5.id })
        assertTrue("a deleted default does not come back", after.none { it.id == "rec3" })
        assertTrue("Flat is there", after.any { it.id == "flat" })
    }

    @Test fun theAutoTuneComesOnceWhereItIsMissing() {
        old038(night)
        val first = PresetStore(ctx).load()
        assertEquals(PresetStore.AUTOTUNE_17_DEC, first.first { it.id == PresetStore.DEFAULT_ID })
        assertTrue(first.contains(night))
        // the owner deletes it: it does not come back at the next start
        PresetStore(ctx).save(first.filter { it.kind == PresetKind.USER && it.id != PresetStore.DEFAULT_ID })
        assertTrue(PresetStore(ctx).load().none { it.id == PresetStore.DEFAULT_ID })
    }

    @Test fun exportedFileIsTheSamePreset() {
        // the owner's export (docs/eq-history) reads back as the built-in preset, value for value
        val f = listOf(File("../docs/eq-history/Auto-tune_17_Dec.soundstage.json"), File("docs/eq-history/Auto-tune_17_Dec.soundstage.json")).first { it.exists() }
        val p = com.soundstage.dsp.data.PresetJson.fromJson(org.json.JSONObject(f.readText()))
        assertEquals(PresetStore.AUTOTUNE_17_DEC.id, p.id); assertEquals(PresetStore.AUTOTUNE_17_DEC.name, p.name)
        assertEquals(PresetStore.AUTOTUNE_17_DEC.bands, p.bands)
    }

    @Test fun settingsStayOverTheUpdate() {
        old038(night, auto5)
        val st = Settings(ctx)
        st.activeId = auto5.id; st.bId = night.id; st.theme = "night"; st.driverRight = true; st.firstRunDone = true
        val before = ctx.getSharedPreferences("soundstage", Context.MODE_PRIVATE).all.filterKeys { it != "defaultsAdded" }
        val c = Controller(ctx)
        assertEquals("A as before", auto5.id, c.state.value.activeId)
        assertEquals("B as before", night.id, c.state.value.bId)
        val now = ctx.getSharedPreferences("soundstage", Context.MODE_PRIVATE).all
        before.forEach { (k, v) -> assertEquals("setting $k kept", v, now[k]) }
    }

    /** DESIGN.md 10.41: an update from a version with no room effect starts with the room Off; a chosen room stays over a restart. */
    @Test fun roomIsOffAfterTheUpdateAndKeptOverARestart() {
        old038(night)
        val c = Controller(ctx)
        assertEquals("off", c.state.value.fx.room)
        c.setRoom(key = "stadium", amount = 70, size = 120)
        val again = Controller(ctx).state.value.fx
        assertEquals("stadium", again.room); assertEquals(70, again.roomAmt); assertEquals(120, again.roomSize)
        c.setRoom(amount = 500, size = 1)
        assertEquals(100, Settings(ctx).roomAmt); assertEquals(50, Settings(ctx).roomSize)
    }
}
