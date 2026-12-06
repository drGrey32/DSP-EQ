# Tuning reference: Subaru WRX VA (Harman Kardon) + FYT head unit

Status tags: **[V]** primary source read or measured on the car, **[S]** secondary source / snippet,
**[C]** calculated, **[U]** unverified or estimate. Measure before you trust a [U] value.

Updated 2026-12-06 with the owner's tests on the car (`evidence/2026-12-06/`, `AUDIT.md` D1–D13).

---

## 1. The owner's system

| Part | Model | Key data | Source |
|---|---|---|---|
| Head unit | Idoing 9", FYT UIS7865, Android 14 | Service `com.syu.ms`, sound module 4; screen 2000 × 1200, density 240, font size 1.25 | ADB 2026-12-06 [V] |
| DSP chip | C32107 (sound id 6) | 16 parametric EQ bands (any frequency, Q 0.7–100; 1 dB steps through the service, exact biquads through direct chip access), front and rear banks, delays 0–8 ms (only with surround on), high-pass per pair, 16-band spectrum at 0xA000 | `C32107_DSP.md` [V] |
| Factory amp | Harman Kardon "Gen 3" (2019–21 WRX) | 440 W, 9 speakers, **one stereo input pair**, 8 outputs: dash L/R, front door L/R, rear door L/R, sub ×2 (DVC). Volume, fade, balance, bass, mid, treble over CAN (module 7) | spec sheet [V]; owner tests [V] |
| Front door | JL Audio C1-650x (2017– gen.) | 6.5" coax, **4 Ω, 90.5 dB @1 W/1 m** (93 dB @2.83 V), 48 Hz–24 kHz ±3 dB, 0.75" Al dome, 2nd-order HPF on tweeter, 50 W RMS | JL manual [V] |
| Dash corners | Kicker KSC270 (47/51KSC2704) | 2.75" one-way (no separate tweeter), **4 Ω, 85 dB @1 W/1 m**, 300 Hz–20 kHz | Kicker manual [V] |
| Dash filter | Crutchfield Bass Blocker 600 Hz | ≈66 µF, 1st order (6 dB/oct). Cut-off moves with the real impedance: 600 Hz @4 Ω, ≈400 Hz @6 Ω | Crutchfield [S], formula |
| Rear door | JL Audio C1-650x | as above (factory was a stacked dual cone) | [V] / [S] |
| Sub | Factory HK 8" DVC, rear deck, trunk as enclosure | driven by 2 amp channels; the amp makes the sub signal from the stereo pair | system check 3 [V] |

Car: wheelbase 2649 mm, front shoulder room 1.41 m [S].

### What this means for the signal path

```
Head unit, C32107 DSP                  HK amp (internal DSP, fixed factory tune)
  EQ (16 bands), L/R delay,              ┌─ dash L/R   → Kicker KSC270 (+600 Hz cap)
  high-pass         ── front L/R ──►     ├─ door L/R   → JL C1-650x
  (rear outputs: not connected)          ├─ rear L/R   → JL C1-650x
                                         └─ sub ×2     → HK 8" sub
                          volume, fade, balance, tone: over CAN
```

Confirmed on the car (owner, 2026-12-06) [V]:
- The head-unit EQ changes the sound: the DSP is in the path.
- Left and right both play; balance works.
- The **head-unit fader only turns the fronts down**. Its rear outputs do not reach the rear speakers.
- The **HK amp fade** (module 7, item 3) moves the sound front/rear. Front/rear is the HK amp's job.
- The **head-unit sub output has no effect**: the HK amp makes the sub signal itself.

Consequences:
- Works: the EQ (linked: one curve), **left vs right** delay, the front high-pass, balance.
- No effect: rear-bank EQ, rear high-pass, rear delays, head-unit sub output and its filter codes.
- **Keep the head-unit high-pass at its lowest (20–25 Hz)**: it filters the only feed to the amp, so the sub loses that
  bass too.
- The amp still applies its **factory EQ and crossovers**, tuned for the factory speakers. Owners call the stock HK bass
  "drone-y" in the mid/high bass [S, ClubWRX/Forester forums].
- 4 Ω aftermarket speakers on an amp built for higher-impedance factory speakers play louder and load the amp more
  [S, Crutchfield]. Keep the volume below clipping (Processing, Volume chain).
- Front door vs dash: the JL door coax has its own tweeter, and the KSC270 plays from ~400–600 Hz up. So the front has
  **two treble sources per side** at different distances → comb filtering above ~500 Hz that EQ cannot fix. The dash is
  ~5.5 dB less sensitive, so the door speaker dominates.

---

## 2. What "best" means in a car

| Context | Bass | Treble | Source |
|---|---|---|---|
| Home, in-room | ≈1 dB/oct downward tilt, 20 Hz→20 kHz | follows tilt | Olive 2022 [V] |
| Headphones (Harman) | +5–6 dB shelf below ~200 Hz | — | Olive 2022 [V] |
| **Car (Audiofrog)** | **≈ +10 dB below 60 Hz**, transition to flat by 160 Hz | **−3 to −6 dB at 20 kHz** | Audiofrog [V] |
| Car, listener choice | +13 dB bass, −2 dB treble vs flat | | Dennis, AES 139 (2015) [S] |

Why cars want more bass: road/tyre noise sits at 20–200 Hz, most energy at
31.5–80 Hz [V], so it masks low bass. Vibration lowers the preferred bass a
little (−1.5 dB per +4 dB vibration) [V, Olive 2009].

**Our default target ("Reference car")**: +9 dB shelf below 60 Hz, flat
160 Hz–1 kHz, −1.5 dB/oct above 1 kHz (−5 dB at 20 kHz).

**Loudness vs volume (ISO 226:2003/2023)**, boost needed vs an 80-phon reference:

| Level | 31.5 Hz | 63 Hz | 100 Hz | 200 Hz | 4 kHz | 12.5 kHz |
|---|---|---|---|---|---|---|
| 70 phon | +4.7 | +3.8 | +3.1 | +2.0 | −0.4 | +1.6 |
| 60 phon | +9.4 | +7.6 | +6.2 | +3.9 | −0.7 | +3.2 |
| 50 phon | +14.0 | +11.2 | +9.1 | +5.8 | −1.2 | +4.7 |

Rule: below 100 Hz, about +0.5 dB bass per dB of volume reduction; almost no
change at 1–5 kHz. The app tracks the head-unit volume (update `2`) and moves
a low shelf (and a small high shelf) with it. Default: the chip's own loudness (Processing, Loudness: Chip). In a car, road noise already
masks part of the low bass, so the app uses 60 % of the ISO value by default.

**Tuning rules used by the app**
- Order: gain → polarity → crossovers → delays → EQ to target → L/R level → rears.
- Measure 5 mic positions within a 7" (18 cm) circle at the driver's head;
  1/6-octave smoothing. Positions agree below 200 Hz and differ by 25 dB+ above 1 kHz.
- Above ~500 Hz do not correct narrow dips. Max Q 6. Cut rather than boost;
  max boost +6 dB (bass), +3 dB (above 200 Hz).
- Time-align to the driver: farthest speaker 0 ms, others delayed by the
  path difference (0.0737 ms per inch; 2.92 ms per metre).
- Fix the image with level, not delay. Never combine a delay change with a polarity flip.
- Crossovers: not usable here. The HK amp makes its own split from one stereo pair
  (see §1); a head-unit high-pass removes bass from the sub too.

Sources: Audiofrog (learn.audiofrog.com, audiofrog.com: target curves, time
alignment, crossovers, multi-mic averaging); Olive, *Acoustics Today* 2022;
Olive 2009 (seanolive.blogspot.com); Dennis, AES conv. 139 paper 9393;
ISO 226:2023; Archives of Acoustics 44(2) 2019; Kicker RTA tech paper;
EMMA 2024 judge book; REW EQ help.
Car data: 2021 WRX STI At-A-Glance (Subaru); TSB 15-221-18R, 15-235-18,
TechTIPS Oct 2019 (NHTSA); pinoutguide.com (2014–18 HK amp);
autoharnesshouse.com; Crutchfield WRX guide; ClubWRX threads.
Speakers: JL C1-650x manual (static.garmin.com); Kicker 51KSC manual.

---

## 3. Recommended tune — v3 (before measurement)

Based on `ACOUSTICS.md` and the owner's taste (2026-12-06): **bass you feel in the chest, but not loud enough to hurt
and not muddy; clear, accurate vocals; less harshness, especially the "s" sounds; soft, easy highs.**

This tune is **relative to the stock HK sound with the head-unit EQ flat**. It keeps the acoustic cuts of v2 and adds the
taste bands.

### Parametric EQ (linked, both seats)

| # | Type | Freq | Gain | Q | Why |
|---|---|---|---|---|---|
| 1 | Bell | 55 Hz | **+4.5 dB** | 0.9 | Chest punch: kick drum and bass-guitar fundamentals (about 36–85 Hz). A bell, not a shelf: the cabin already adds +10–18 dB at 20–30 Hz, so a shelf would add rumble and sub excursion, not punch |
| 2 | Bell | 140 Hz | −3.5 dB | 1.2 | Mud and drone: width (122 Hz) and height (156 Hz) cabin modes + the HK mid-bass. Slightly deeper and wider than v2, so the boosted low bass stays clean |
| 3 | Bell | 900 Hz | −2.5 dB | 0.9 | Boxy "in the dash" sound: dash/windshield boundary hump + door/dash overlap. Makes vocals clearer without a boost |
| 4 | Bell | 3.5 kHz | −2.0 dB | 1.4 | Upper-mid harshness from two treble sources per side. Wide and shallow, so vocals keep their detail |
| 5 | Bell | 7 kHz | −3.0 dB | 2.5 | "s" sounds (sibilance, about 6–8 kHz). Narrow, so cymbals and air stay |
| 6 | High shelf | 10 kHz | −2.5 dB | 0.7 | Soft, easy highs; the door tweeters are already off-axis, so not more |

What the tune does not do:
- **No boost of the 66–75 Hz front-seat dip or the ≈280/410 Hz notches** (cancellations at the seat; a boost only costs
  power). The 55 Hz bell is wide, so it lifts the area around the dip without aiming at it.
- **No presence boost for vocals** (2–4 kHz): it would bring the harshness back. Vocal clarity comes from cuts 2 and 3.
- The "s" cut is static: the chip has no de-esser. If "s" sounds are still sharp, try −4 dB on band 5, not a wider band.

Protection, because band 1 is a boost:
- **Run the volume check** (Processing, Volume chain) after you load the tune: +4.5 dB at 55 Hz uses 4.5 dB of headroom,
  and the check finds the volume where the head unit starts to clip.
- The loudness (below) adds bass only at low volume, so the bass does not grow at high volume.
- If the bass is too strong at high volume, lower band 1 to +3 dB before you touch the HK amp bass.

### Other settings

| Setting | Value | Where | Why |
|---|---|---|---|
| EQ mode | Linked | Tune (no choice with the HK amp) | The rear bank does not reach the speakers |
| Delay | **0 ms** (both seats) | Speakers, Alignment | Owner choice: both seats equal. Driver seat: left 1.20 ms (raw 15), the near side is 0.41 m closer [C] |
| Head-unit fader / balance | 8 / 8 (centre) | not in the app | The head-unit fader only turns the fronts down |
| Head-unit high-pass | lowest (20–25 Hz) | Speakers, High-pass | Higher values also cut the sub |
| HK amp balance / fade | Centre (10 of 19) | Speakers, HK amp | Owner choice: centred for both seats |
| HK amp bass / mid / treble | 10 / 10 / 10 (flat) | Speakers, HK amp | All tone shaping in the head-unit EQ |
| Loudness | Chip, 60 % | Processing, Loudness and bass | Low-volume balance (ISO 226, scaled for road noise) |
| Road-noise compensation | **On**, 50 %, maximum +6 dB | Processing, Road noise | Low shelf at 120 Hz from the GPS speed: above 30 km/h, 20·log10(speed/30) × amount, at most +6 dB. Road noise masks the low bass |
| Limiter | On, −1 dBFS | Processing, Media effects | Android playback only (not radio, not the chip) |
| Stock effects (surround, DTS), bass enhance | Off | | Clean feed |

v2 (2026-12-05) for comparison: 140 Hz −3.0/1.4, 900 Hz −2.5/0.9, 3.5 kHz −1.5/1.4, high shelf 12 kHz −1.5/0.7; no boost.

## 4. "Studio" features the app can give on this hardware

| Feature | Where | Note |
|---|---|---|
| Parametric EQ, up to 16 bands | C32107 | Exact filters with direct chip access; 1 dB steps through the service otherwise. All sources |
| Target curves + spectrum | App | Reference car / Flat / Warm. Spectrum: Media (capture + EQ curve, 20 Hz–20 kHz), Mic, Chip (16 bands after the DSP) |
| Volume-tracking loudness (ISO 226) | Chip or app | The app mode follows the head-unit volume |
| Road-noise compensation | App | GPS speed (no speed signal from the car known yet) |
| L/R time alignment, distance entry | C32107 | 0.08 ms steps (to confirm: system check 7) |
| A/B/Bypass, presets, undo | App | |
| Multi-point auto-tune, mic calibration | App | USB microphone preferred |
| Limiter, compressor | Android `DynamicsProcessing` | **Android playback only** (Spotify, Android Auto, USB, BT); not radio. CarPlay: to confirm |
| Tune sharing (file, QR) | App | |

Not possible on this hardware: per-speaker EQ or crossovers behind the HK amp, front/rear EQ, sub level or delay,
FIR/linear-phase filters, a dynamic de-esser on the chip.

---

## 5. Checks on the car (by ear, no tools)

| # | Check | Result (owner, 2026-12-06) |
|---|---|---|
| 1 | Move a stock-EQ slider (e.g. 1 kHz to max). Does the sound change? | **Yes**: the DSP is in the path |
| 2 | Move the head-unit fader fully to the front and to the rear | **Only the fronts change**; the rears never play from the head unit |
| 3 | Move the HK amp fade (vehicle app) to the rear | **The rears get louder**: front/rear is the HK amp |
| 4 | Move balance fully left and right | **Both sides play** |
| 5 | Head-unit sub output on and off (system check 3) | **No change**: the HK amp makes the sub signal |

Still to check: the delay step size (system check 7, after the fix in `AUDIT.md` D6), and the tune itself by ear with
A/B against "Current head-unit EQ".
