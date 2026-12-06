package com.soundstage.dsp

import android.app.Application
import com.soundstage.dsp.state.Controller

/** One controller for the process: the activity and the foreground service share it. */
class SoundstageApp : Application() {
    val controller: Controller by lazy { Controller(this).also { it.start() } }
}
