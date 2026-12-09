package com.soundstage.dsp.ui

import com.soundstage.dsp.ipc.Syu
import com.soundstage.dsp.state.CheckRow
import com.soundstage.dsp.state.FxState
import com.soundstage.dsp.state.Mark
import com.soundstage.dsp.state.SpeakerState

/** Speaker values as the head unit reports them after the start (the app shows "Not read" until then). */
val KNOWN_SPEAKERS = SpeakerState(surround = false, hpfFront = 20, hpfRear = 20, subOn = false, subLevel = 0, subLpf = 11, subHpf = 2,
    delays = mapOf(Syu.CH_FL to 0, Syu.CH_FR to 0))

/** Processing values as the chip reports them (the app shows "Not read" until then). */
val KNOWN_FX = FxState(chipLoudness = true, p2bOn = false, p2bGainF = 0, p2bGainR = 0, p2bFreq = 4, speedVol = 0)

/** What System, Head unit reads on the owner's head unit. */
val KNOWN_CHECKS = listOf(CheckRow("Head-unit service", "Connected", Mark.OK), CheckRow("Sound chip", "C32107", Mark.OK),
    CheckRow("Direct chip access", "Writable", Mark.OK), CheckRow("Factory Harman Kardon (HK) amp", "Found", Mark.OK), CheckRow("Car protocol", "Subaru, 439", Mark.OK),
    CheckRow("Media effects", "Available", Mark.OK), CheckRow("Media spectrum", "Allowed", Mark.OK), CheckRow("Microphone", "Head-unit microphone only", Mark.NONE))
