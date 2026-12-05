# Tuning reference: 2021 Subaru WRX (Harman Kardon) + Idoing head unit

Status tags: **[V]** primary source read, **[S]** secondary source / snippet,
**[U]** unverified or estimate. Measure before you trust a [U] value.

---

## 1. The owner's system

| Part | Model | Key data | Source |
|---|---|---|---|
| Head unit | Idoing 9", UIS7865, AK7738 DSP (module 15) | 36-band EQ ±10 dB/1 dB, Q 0.7–8, delay 0–8 ms/0.08 ms | `PROTOCOL.md` [V] |
| Factory amp | Harman Kardon "Gen 3" (2019–21 WRX) | 440 W, 9 speakers, **2 inputs (stereo L/R)**, 8 outputs: dash L/R, front door L/R, rear door L/R, sub ×2 (DVC) | spec sheet [V]; pinout of 2014–18 amp [S]; 2019+ map [U] |
| Front door | JL Audio C1-650x (2017– gen.) | 6.5" coax, **4 Ω, 90.5 dB @1 W/1 m** (93 dB @2.83 V), 48 Hz–24 kHz ±3 dB, 0.75" Al dome, 2nd-order HPF on tweeter, 50 W RMS | JL manual [V] |
| Dash corners | Kicker KSC270 (47/51KSC2704) | 2.75" one-way (no separate tweeter), **4 Ω, 85 dB @1 W/1 m**, 300 Hz–20 kHz | Kicker manual [V] |
| Dash filter | Crutchfield Bass Blocker 600 Hz | ≈66 µF, 1st order (6 dB/oct). Cut-off moves with the real impedance: 600 Hz @4 Ω, ≈400 Hz @6 Ω | Crutchfield [S], formula |
| Rear door | JL Audio C1-650x | as above (factory was a stacked dual cone) | [V] / [S] |
| Sub | Factory HK 8" DVC, rear deck, trunk as enclosure | driven by 2 amp channels | Crutchfield [S] |

Car: wheelbase 2649 mm, front shoulder room 1.41 m [S].

### What this means for the signal path

```
Head unit DSP (AK7738)            HK amp (internal DSP, fixed factory tune)
  global 36-band EQ                 ┌─ dash L/R   → Kicker KSC270 (+600 Hz cap)
  L/R delay, balance   ── L/R ──►   ├─ door L/R   → JL C1-650x
  (front/rear/sub split            ├─ rear L/R   → JL C1-650x
   probably not used)              └─ sub ×2     → HK 8" sub
                         volume, fade: over CAN
```

- The HK amp takes **only a stereo pair** [S, 2014–18 pinout; 2019+ U]. The
  amp makes the dash / door / rear / sub split itself.
- **Consequences** (to confirm on the car, see §5):
  - Works: global EQ, **left vs right** delay, balance.
  - Probably no effect: front/rear fader, rear delays, rear/sub crossovers,
    sub level (head unit), any front/rear difference.
  - **Do not use a head-unit high-pass**: it removes bass from the whole stereo
    feed, so the HK sub loses it too.
  - Volume and fade are applied in the amp over CAN [V: TSB 15-221-18R].
    Speed-dependent volume is not offered on HK cars [V: TechTIPS Oct 2019].
- The amp still applies its **factory EQ and crossovers**, tuned for the
  factory speakers. Owners call the stock HK bass "drone-y" in the mid/high
  bass [S, ClubWRX/Forester forums].
- 4 Ω aftermarket speakers on an amp built for higher-impedance factory
  speakers play louder and load the amp more [S, Crutchfield]. Keep the
  volume below clipping.
- Front door vs dash: the JL door coax has its own tweeter, and the KSC270
  plays from ~400–600 Hz up. So the front has **two treble sources per side**
  at different distances → comb filtering above ~500 Hz that EQ cannot fix.
  The dash is ~5.5 dB less sensitive, so the door speaker dominates.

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
a low shelf (and a small high shelf) with it. In a car, road noise already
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
- Crossovers (only where the hardware path allows): LR4 24 dB/oct; sub LPF
  ~½ octave below the main HPF.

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

## 3. Recommended starting tune (before measurement)

This tune is **relative to the stock HK sound with the head-unit EQ flat**.
It corrects known problems only. Auto-tune replaces it with a measured tune.

### Parametric EQ (global)

| # | Type | Freq | Gain | Q | Why |
|---|---|---|---|---|---|
| 1 | Low shelf | 45 Hz | +2.0 dB | 0.7 | Keep deep bass against road noise |
| 2 | Peak | 125 Hz | −3.0 dB | 1.0 | HK mid/high-bass drone (owner reports) |
| 3 | Peak | 1.0 kHz | −2.0 dB | 1.0 | Door + dash overlap, louder 4 Ω speakers |
| 4 | Peak | 3.5 kHz | −1.5 dB | 2.0 | Upper-mid glare from two treble sources |
| 5 | High shelf | 10 kHz | −3.0 dB | 0.7 | Car treble tilt (−3…−6 dB at 20 kHz) |

### Same tune as DSP commands (solver output, Q = 2.5 → raw 19, max error 0.76 dB)

```
band  Hz    dB   raw      band  Hz     dB   raw
 0    20    +2   12        18   700    −1   9
 1    24     0   10        19   850     0   10
 2    29    +1   11        20   1000   −1   9
 3    36    +1   11        21   1300   −1   9
 4    45     0   10        22   1600    0   10
 5    53     0   10        23   1900    0   10
 6    65     0   10        24   2300    0   10
 7    80    −1   9         25   2800    0   10
 8    100   −1   9         26   3400   −2   8
 9    120    0   10        27   4100    0   10
10    140   −2   8         28   5000    0   10
11    170   −1   9         29   6100    0   10
12    210    0   10        30   7500   −1   9
13    260   −1   9         31   9000    0   10
14    320    0   10        32   11000  −1   9
15    390    0   10        33   14000  −2   8
16    470    0   10        34   17000  −3   7
17    570    0   10        35   20000  −6   4
```
`cmd 1 [band, raw]`, then `cmd 16 [band, 19]`, 20 ms apart, then `cmd 73 [0]`.

### Other settings

| Setting | Value | Command | Why |
|---|---|---|---|
| Delay FL (and RL) | 1.44 ms (raw 18) | `cmd 32 [69632, 18]`, `[135168, 18]` | Left speakers ≈0.5 m closer to the driver [U: measure] |
| Delay FR, RR | 0 | `cmd 32 [73728, 0]`, `[139264, 0]` | Farthest side = reference |
| Balance / fade | 8 / 8 (centre) | `cmd 3 [8, 8]` | Image by level later, after measurement |
| All high/low-pass | Off (pass-through) | `cmd 84 [g*4+1, 0]`, `[g*4+3, 0]` | Head-unit HPF would cut the HK sub |
| Loudness, DTS, surround, expand, bass boost, stereo | Off | `cmd 5 [0]`, `68 [14,0]`, `30 [0]` … | Clean, uncoloured feed into the HK amp |

A "Both seats" preset sets all delays to 0.

---

## 4. "Studio" features the app can give on this hardware

| Feature | Where | Note |
|---|---|---|
| Parametric EQ (≤8 bands → 36 DSP bands) | AK7738 | Solver, all sources |
| Target curves + RTA overlay | App | Reference car / Flat / Warm / Custom |
| Volume-tracking loudness (ISO 226) | AK7738 EQ | Re-sends bass bands on volume change |
| L/R time alignment, distance entry | AK7738 | 0.08 ms steps |
| A/B/Bypass, snapshots, undo | App | |
| Multi-point auto-tune, mic calibration | App | USB mic preferred |
| True parametric EQ, preamp, multiband compressor, limiter | Android `DynamicsProcessing` | **Android playback only** (Spotify, USB, BT via phone app); not radio |
| Tune sharing with speaker profile | App | |

Not possible on this hardware: per-channel EQ, per-speaker crossovers behind
the HK amp, sub delay, FIR/linear-phase filters.

---

## 5. Checks on the car (by ear, no tools)

1. Move a stock-EQ slider (e.g. 1 kHz to max). **Does the sound change?**
   If not, the HK harness bypasses the head-unit DSP (reported for some kits).
2. Move the **fader** fully to the front and to the rear. Does anything change?
3. Move **balance** fully left and right.
4. Does the sub change when you set a front high-pass to 250 Hz in the stock app?
