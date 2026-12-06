package com.soundstage.dsp.ui

import com.soundstage.dsp.state.SpeakerState

/** Speaker values as the head unit reports them after the start (the app shows "Not read" until then). */
val KNOWN_SPEAKERS = SpeakerState(surround = false, hpfFront = 20, hpfRear = 20, subOn = false, subLevel = 0, subLpf = 11, subHpf = 2)
