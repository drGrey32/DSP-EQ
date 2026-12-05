# FYT/SYU UIS7865 – three volume controls (static analysis, subagent B)
See conversation summary; key table:

| Control | Widget | IPC | Range | Changes |
|---|---|---|---|---|
| Settings stock Sound sliders / SystemUI vol dialog | SeekBarPreference | AudioManager.setStreamVolume | music 0..25 | Android stream gain (pre-DSP) |
| Settings FYT Sound pages | dialogs | ms module 4 cmd 6 {src,v} (+cmd 9,10,14,20,52,57) | 0..20 | per-source DSP offset |
| SystemUI FYT quick-settings slider | VerticalSeekBar max 36 | ms module 4 cmd 0 {v} | 0..36 | ms master volume |
| Steering keys | MCU frame 0xC4 -> z0.c.j -> e.g.D/C -> t0.d.O1/M1 -> x0.h.x0(-1/-2) | ±1 | ms master volume |
| canbus "The car volume" (SuburuCarEQInfo) | -/+ buttons | ms module 7 cmd 1 {2,v} -> bj.Z0 -> z.k.t(227,0x84,2,2,v) | 0..63 | factory Subaru amp over CAN (state in canbox frame 0x31 -> DATA[112..118]) |

Key code refs: src_ms/sources/x0/j.java:193 (cmd 0), x0/h.java x0()/y0():1569, x0/f.java:166 (max), x0/h.java:904 (cmd 6),
app/App.java:288 (Android streams pinned at boot), z/i.java:981 (0xC4 key frame), t0/d.java:1255/1463, j0/bj.java:322,487,596,
src_SystemUI/sources/com/syu/view/CustomQuickStatusBarLayout.java:758,967,
src_Settings/.../volume/SoundBalanceSettingsDialogFragment.java:135-225,
src_canbus/sources/com/syu/carinfo/xp/suburu/SuburuCarEQInfo.java.
Fade/Balance/Bass/Treble/Middle items 3/4/5/6/7 range 1..19 on the factory amp.
