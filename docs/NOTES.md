# Project notes

## Done: com.syu.ms pulled and decompiled (2026-12-05)

`com.syu.ms` (installed under `/data/app`, signed with the platform key, `sharedUserId android.uid.system`,
targetSdk 24), `com.syu.canbus` and `com.syu.eq` were pulled and decompiled; findings are in
`HEADUNIT_AUDIO.md`. The APKs are not in the repository.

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

1. ~~Name of the app that controls the car's fade and balance~~ **Done:**
   `com.syu.canbus` → `SuburuCarEQInfo`, protocol 439 (XinPu/XP). See
   `HEADUNIT_AUDIO.md` §3.
2. **Tape-measure distances** from the driver's head (normal seating position,
   ear height) to each speaker: front-left door, front-right door, left dash,
   right dash, rear-left door, rear-right door, and the sub (rear deck centre).
   These replace the estimated 41 cm / 1.20 ms left-right difference.
3. **A measurement microphone** (USB, with a calibration file, e.g. miniDSP
   UMIK-1). With it, auto-tune replaces every estimate in `ACOUSTICS.md` and
   `TUNING.md` with the car's measured response.

## Main source: CarPlay

- CarPlay audio is played by the head unit's CarPlay app (Android side), so it
  goes through the C32107 DSP like all sources: the global EQ, delays and
  HK-amp settings apply to it.
- The app's Android post-processing (true parametric EQ, limiter, compressor)
  needs a global audio effect on the output mix. Check on first connect whether
  this firmware allows it for the CarPlay app's audio.
- On the iPhone: Settings → Music → EQ **Off**, Sound Check **Off**, and set
  the volume limit off, so the phone sends a flat, full-level signal.
- CarPlay audio is compressed (AAC). Expect no difference above ~16 kHz.

## Auto-tune measurement method (for the build)

1. Microphone: USB measurement mic (with calibration file) or the head unit mic.
2. The app plays a logarithmic sine sweep (20 Hz–20 kHz, ~6 s) from its own
   Android player through the full chain: DSP → HK amp → speakers. The sweep
   is in the **left** channel only, then the **right** only (a stereo file), so
   each side is measured without touching the HK balance.
3. The recording is deconvolved to an impulse response → frequency response
   and arrival time per side (also used to check the delay).
4. Repeat at 5 microphone positions within 18 cm of the head; power-average
   L and R; 1/6-octave smoothing.
5. Extra steps: dash near-field (mic 2–3 cm from the grille) and door
   near-field, to get each driver's own response; one step with an HK
   fade/balance change to measure the size of one HK step.
6. Solver: target curve − measured average → parametric bands (cuts first,
   Q ≤ 6, max boost per the protection settings) → up to 16 chip bands (2 × 16 front and rear).

## Live spectrum (for the build)

Owner's settings: **highest resolution, real-time, no peak hold, no smoothing, 0 dB/oct display slope.** The design
opens on Media (`DESIGN.md`, Night drive). Chip: C32107 (sound id 6); older AK7738 notes do not apply.

| Source | Tap | Analysis | Display |
|---|---|---|---|
| Media, preferred | `AudioPlaybackCapture` (Android 10+, MediaProjection consent, once per session) of CarPlay / Android Auto / player apps: 16-bit PCM, 48 kHz, the app's own FFT | 16384 points (2.9 Hz bins), Hann, 75 % overlap, new frame each 85 ms | One point per pixel column, log frequency 20 Hz–20 kHz, no octave smoothing, no peak hold |
| Media, fallback | Android `Visualizer` on the output mix, when the source app does not allow capture | ≤ 1024 points, 8-bit | Same layout; bass below about 200 Hz is coarse |
| Mic | `AudioRecord` from the USB or built-in microphone, with the calibration file | 16384 points, as Media | Same layout; shows the sound in the car, all sources |
| Chip | Direct chip access (`/dev/i2c-4`, 0x40): read 32 bytes at register **0xA000** every 80 ms = 16 big-endian u16 levels after the DSP (`C32107_DSP.md` §1) | None: the chip gives 16 bands | 16 bars at the 16 chip band edges; all sources, also radio |

Not confirmed on the head unit (`ADB_NEXT.md` S13, S14): whether CarPlay and Android Auto allow playback capture, and
whether 0xA000 gives live levels while music plays.

**Media after EQ is calculated** (Android cannot read back the chip output):
post(f) = pre(f) + EQ(f) + dynamic(f), in dB, where
- EQ(f) = the bands as the chip holds them: with exact filters, the biquads written to the EQ slots; without, the
  16 (or 2 × 16) bell bands read back from the service (centre, Q, gain in 1 dB steps), as RBJ peaking biquads at
  48 kHz;
- dynamic(f) = loudness and road-noise offsets that the app sends at that moment.

**EQ model check** (system check step 8, once per head unit): mic, pink noise,
flat EQ against a test EQ (±6 dB at 100 Hz, 1 kHz, 5 kHz; Q 1.0 and 4.0). Difference of the two 5-position averages
against the model. If the error is more than 1 dB, fit the C32107's real band shape (Q mapping, filter type, gain
law) and store it in the device profile.


## ADB to the head unit (wireless debugging)

The Mac sees the head unit on an IPv6-only hotspot network; its `192.0.0.x` addresses are 464XLAT and
cannot be reached. Connect by IPv6 link-local address; the port changes whenever wireless debugging
restarts:

```bash
adb mdns services                                   # current port
adb connect "[fe80::f4ae:5fff:fe1a:24da%en0]:PORT"
```

## 2026-12-06: front/rear is the HK amp's job (owner test)
- The head-unit fader (sound cmd 3) only changes the fronts; its rear outputs are not connected to the rear speakers.
  The HK amp fade (module 7 cmd 1 item 3) moves sound front/rear. So:
  - Fade in the app must drive the HK amp item 3, not sound cmd 3 fade. Keep head-unit fade centred (8).
  - Head-unit rear-channel EQ, rear HPF (250 Hz) and rear delays have no audible effect. Front-vs-rear time alignment
    is not possible from the head unit.
  - System check #2 should test the HK fade, or be removed.
- System check #1 (left/right) reported "only right" while both sides work: needs a fix (mic too far from the left side,
  or test each side against its own reference level).
- Mic-based numbers from the head-unit mic are not repeatable (delay 1.136 vs 0.648 ms/step). Average several runs or
  require an external mic before using them. Evidence: `evidence/2026-12-06/`.
