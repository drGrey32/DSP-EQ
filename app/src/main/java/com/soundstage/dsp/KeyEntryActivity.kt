package com.soundstage.dsp

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import com.soundstage.dsp.data.Settings
import com.soundstage.dsp.service.DspService

/**
 * The launcher entry (DESIGN.md 10.35, docs/MUTE_FADE.md §2). The head unit opens the app's launch activity when the
 * steering-wheel key learned as Custom is pressed. When the head-unit service opened it and the Mute button fade is on,
 * this sends the toggle to the running service and shows nothing; otherwise it opens the app. It has no window of its own.
 */
class KeyEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pressAt = SystemClock.elapsedRealtime()
        val fromHeadUnit = referrer?.let { it.host == HEAD_UNIT || it.schemeSpecificPart?.contains(HEAD_UNIT) == true } == true
        if (fromHeadUnit && Settings(this).muteFade) {
            runCatching { startService(Intent(this, DspService::class.java).setAction(DspService.ACTION_MUTE_TOGGLE).putExtra(DspService.EXTRA_PRESS_AT, pressAt)) }
        } else {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }

    companion object { const val HEAD_UNIT = "com.syu.ms" }
}
