# Project notes

## Open task: pull the com.syu.ms APK

`com.syu.ms` is the system service that the DSP commands go through. Its APK
holds the full server-side command table, so it can show DSP controls that
the stock EQ app hides (for example a subwoofer delay, a per-channel trim or
a settable band frequency).

To get it (head unit awake, ADB connected):

```bash
adb shell pm path com.syu.ms
adb pull <path from the command above> syu.ms.apk
```

Upload `syu.ms.apk` as an asset to the `v0-source` GitHub release
(not into the repository).
Also useful: `adb shell dumpsys package com.syu.ms` (shows whether the
`com.syu.ms.toolkit` service needs a permission).

## Reference vehicle (owner's car)

| Output | Speakers | Notes |
|---|---|---|
| Front L/R | JL Audio C1-650x (door, 6.5" coaxial) **+** Kicker KSC270 (dash, 2.75") | Both on one channel. Dash speaker has an inline Crutchfield Bass Blocker, 600 Hz (passive 1st-order high-pass, 6 dB/oct). |
| Rear L/R | JL Audio C1-650x (door, 6.5" coaxial) | |
| Sub | Stock Harman Kardon, rear shelf | |

Amplification: factory Harman Kardon amp, still in use (see below).

Tuning consequences:
- Front channel: door woofer + coax tweeter play full range, dash speaker adds
  output from about 600 Hz up. Expect extra level and comb filtering above
  600 Hz on the front channel. The global EQ must cut this region; the rear
  channel gets the same EQ, so rear level and rear LPF must compensate.
- The passive 600 Hz high-pass already splits the dash speaker from the bass.
  No new parts are needed for that.

## Head unit (owner's)

Idoing 9" Android head unit for Subaru WRX/STI/XV/Forester 2016–2022
(product page lists UIS7870SC / Android 13; the device itself reports
UIS7865 / Android 14). Screen: 1280×720 or 2000×1200 (page lists both).
"36-Bands Equalisation", 4 × 48–50 W built-in amp, built-in mic, USB 2.0.
Sold in three variants: "without harman kardon", "2016-2018 with harman
kardon", "2019-2022 with harman kardon". The HK variants come with a harness
for the factory HK amp, so on those the HK amp (and its fixed factory EQ)
is still in the signal path.

**Owner's variant: 2019–2022 with Harman Kardon (2021 car).** So the factory
HK amp powers all speakers and the sub, and applies its fixed factory EQ.

Tuning consequences:
- The HK amp probably derives the sub signal from the front/rear inputs.
  Then a head-unit high-pass on front/rear also removes bass from the sub.
  Auto-tune must check this (measure sub output with and without a front HPF)
  before it sets any front/rear high-pass.
- Head-unit sub crossover and sub level (cmd 84 group 3, cmd 23) may have no
  effect if the HK harness does not use the head unit's sub output. Check by
  measurement.
- The HK amp's own EQ and crossovers were tuned for the factory speakers. The
  new speakers get that EQ too; auto-tune measures and corrects the total.
- Check later whether `MODULE_CODE_AMP = 15` / `U_USE_AMP_EQ` exposes HK amp
  settings over CAN.

## Open tasks for the owner (needed for high accuracy)

1. **Name of the app that controls the car's fade and balance** (Android
   Settings → Apps). It confirms which CAN protocol the car uses (Hiworld XP,
   Raise RZC or WC2; see `PROTOCOL.md` §6). If possible, also pull its APK
   (`adb shell pm path <package>`, then `adb pull <path>`) and upload it to the
   `v0-source` GitHub release.
2. **Tape-measure distances** from the driver's head (normal seating position,
   ear height) to each speaker: front-left door, front-right door, left dash,
   right dash, rear-left door, rear-right door, and the sub (rear deck centre).
   These replace the estimated 41 cm / 1.20 ms left-right difference.
3. **A measurement microphone** (USB, with a calibration file, e.g. miniDSP
   UMIK-1). With it, auto-tune replaces every estimate in `ACOUSTICS.md` and
   `TUNING.md` with the car's measured response.
