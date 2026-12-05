# com.syu.ms audio pipeline (subagent A + live verification)

## Chip selection (VERIFIED on device)
customer_config.properties: audio_module = AUTO -> ro.sys.audio_ic (empty) -> persist.sys.syu.audio = 32107
=> active class module/sound/C32107 (module id 6), NOT C7738. Selection code: m0/c4.java:1627-1690.
DSP written by Android over I2C /dev/i2c-4 (crw-rw-rw- system:system), slave 0x40, frames [regHi, regLo, data];
volume regs 0x0900-0x0904. (C7738 would be slave 0x1C reg 0x0008.)

## IPC
ToolkitService -> IRemoteToolkit (tx1 getRemoteModule(id)). ModuleService actions: main=0, sound=4, canbus=7, amp=15 (ModuleService.java:19-37; a/g.java:21-66).
IRemoteModule (y/c.java): tx1 cmd(int,int[],float[],String[]) oneway, tx2 get, tx3 register(cb,updateCode,sendNow), tx4 unregister. IModuleCallback.update = tx1.

## Volume path
Master x0.f.f18325c, 0..36 (vendor may be 31/40), step 1. x0.h.x0(v) (x0/h.java:1502): -1 up, -2 down, -3 mute, -4 unmute, -5 toggle, >=0 absolute.
-> update 2 -> AudioDevice.S() mixer (reverse atten, nav/voice mix, mute) -> C32107.B1 -> I2C.
Live: vol index -> table mainVolTob (e.g. 1->0xB4 +offset ->0xC2, 2->0xA8->0xB6); "total 60, offset 46" = volume offset (cmd 52) changed by Settings slider.
MCU only informed: 88 55 00 03 E7 vol 00 XOR on /dev/ttyS2 (checksum XOR of len bytes+payload, z/k.java:103). MCU vol reports ignored (ARM-local, x0.f.Z0=1).
Mute: frames 01 00 A1/A0 + ToolsJni.cmd_6_mute_amp. Boot vol ro.fyt.defvol_boot=18 + store keys 380/381/388 (l1/c.java:215).
Nav duck: setParameters("lsecVol=N"), sys.lsec.volume_duck.
Android streams: set only at boot (App.java:288) or sound cmd 86; STREAM_MUSIC pinned 25/25. No VOLUME_CHANGED hook.
Keys: MCU 01 00 21 07/08/09 = VOL+/VOL-/MUTE (z/i.java:2399) -> t0.d.O1/M1/N1 -> x0(-1/-2/-5).

## Sound cmd IDs (x0/j.java:124)
0 volume | 1 EQ band gain | 2 EQ mode | 3 balance/fade 0..16 | 5 loudness | 6 per-source trim 0..20 | 9/10 nav mix on/level |
12/14 boot vol enable/value | 23 sub gain | 25 sub filter freq | 36 sub on | 52 volume offset % | 67 per-app volume |
69/70/71 delay mixer / listening position / position preset | 86 Android stream level
Updates: 2 vol, 3 mute, 8 bal/fade, 11 loudness, 14/15 nav mix, 67 per-app vol.
