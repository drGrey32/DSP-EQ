# Acoustics of the owner's car: answers with numbers

Car: 2021 Subaru WRX sedan, factory Harman Kardon amp (stereo input), JL C1-650x
in 4 doors, Kicker KSC270 + 600 Hz cap in the dash corners, factory HK 8" DVC sub
in the rear deck. Owner's treatment: butyl deadener on all 4 door cards, under
the rear seat and around the spare well; foam baffles behind the 4 door speakers.

Tags: **[S]** from a cited source, **[C]** calculated here from physics,
**[U]** unverified / assumed geometry. Geometry is estimated from the official
dimensions; the app replaces it with measurements (tape distances + mic).

---

## 1. Does a speaker's frequency response change with volume?

Yes, in two ways. Both are small at normal levels and large near the limits.

**Thermal (power) compression.** The voice coil heats, its resistance rises
(+0.39 %/°C), and output falls [S: Button AES 1992; sound-au.com].

| Coil temperature rise | Output loss |
|---|---|
| +20 °C | 0.7 dB |
| +60 °C | 1.8 dB |
| +100 °C | 2.9 dB |
| +150 °C | 4.0 dB |

- Pro drivers at rated power lose 3.7–6.4 dB [S: AES Melbourne 2021].
- Small car drivers at full rated power: about 2–4 dB [U]. At normal music levels (a few watts average): under 0.5–1 dB [C].
- It builds over 5–30 s of loud play (coil) and drifts over minutes (magnet) [S: patents US10219074, EP3291577].
- It also raises Qts, so bass gets looser, not only quieter [S: T/S formula].

**Excursion limits (Xmax).** At the same SPL, cone movement grows ×4 per octave
down [S: Linkwitz, sound-au]. Near Xmax, Bl(x) and Kms(x) cut bass output and add
distortion; a loud bass note can lower a midrange note by 4–10 dB [S: Klippel].

| Driver | Assumed Xmax | Max SPL at 1 m (half space) |
|---|---|---|
| JL C1-650x | ≈3 mm [U] | 40 Hz 84 dB · 63 Hz 92 dB · 100 Hz 100 dB · 150 Hz 107 dB [C] |
| Kicker KSC270 | ≈1 mm [U] | 150 Hz 80 dB · 300 Hz 92 dB · 600 Hz 104 dB [C] |

The JL door speaker is excursion-limited below about 80–100 Hz and
power-limited above (≈107 dB at its 50 W rating) [C].

## 2. Do all speakers change volume identically?

At normal levels, yes: each keeps a fixed offset. JL 90.5 dB vs Kicker 85 dB
@1 W = **5.5 dB** [S: manuals]. The HK amp sends the same signal ratio at all
volumes.

At high levels, **no: they separate**, in this order [C/U]:
1. **Kicker KSC270 first.** It needs ≈3.5× the power for the same SPL and has a
   small coil, so it compresses first: the dash speakers fade back as you turn up.
2. **JL woofer next**, in 100–300 Hz (thermal) and below 80 Hz (excursion).
3. **JL tweeter last.** Music has little energy above 3 kHz.

Result at sustained high volume: **thinner and brighter**, with less upper-mid
from the dash, within 10–30 s. The 66 µF cap itself is linear; a hot coil only
moves its corner down a little (≈600 → 500 Hz) [C].

## 3. Do all speakers have the same frequency response?

No.

| Speaker | Range | Notes |
|---|---|---|
| JL C1-650x | 48 Hz–24 kHz ±3 dB | 0.75" aluminium dome on a 2nd-order HPF. No published graph or T/S data [S] |
| KSC270 | 300 Hz–20 kHz | One-way. Resonance ≈320 Hz, Qts ≈1.7–2.3 (high) [S: BestCarAudio KSS365 test]. With the cap: about 600 Hz upwards, with a bump near 300–400 Hz because the impedance peak weakens the cap [S: sound-au] |
| HK sub | not published | 8" DVC, trunk as an infinite baffle |

Front sides therefore have **three sources per side**: JL woofer, JL tweeter
and the dash speaker. They overlap from ≈500 Hz up.

### 3a. Dash speaker + Bass Blocker: modelled together

The "600 Hz, 6 dB/oct" label assumes a resistive 4 Ω load. The KSC270 is not
resistive. Model: series 66 µF with the driver's electromechanical circuit
(Re 3.3 Ω, Le 0.05 mH, Fs 320 Hz, Qms 4, Qes 4 → Qts 2.0) [C; Fs and Qts from
the BestCarAudio KSS365 test, Re/Le/Qms assumed U]. Script: `tools/bassblocker.py`.

Driver impedance (no cap): 3.3–3.6 Ω, **peak 6.1 Ω at ≈300 Hz**.
The real corner on 3.3 Ω is ≈730 Hz, not 600 Hz.

Acoustic output, dB relative to 5 kHz (driver's own response included):

| Hz | 150 | 200 | 250 | 300 | 350 | 400 | 500 | 700 | 1000 | 1600 | 3000 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Driver alone | −10.6 | −4.1 | +1.6 | +5.9 | +7.1 | +6.3 | +4.3 | +2.5 | +1.6 | +1.1 | +0.6 |
| **Driver + 66 µF** | −24.4 | −14.8 | −5.6 | **+2.3** | +1.8 | 0.0 | −1.3 | −1.3 | −0.6 | +0.2 | +0.5 |
| Driver + 47 µF | −27.5 | −17.9 | −8.6 | −0.1 | −0.2 | −2.2 | −3.4 | −3.1 | −2.0 | −0.5 | +0.3 |
| Driver + 33 µF | −30.7 | −21.1 | −11.9 | −3.1 | −2.7 | −4.7 | −6.0 | −5.5 | −4.0 | −1.8 | 0.0 |

Findings:
1. **The acoustic high-pass is ≈250 Hz, not 600 Hz.** The driver's high-Q
   resonance (+6–7 dB at 300–400 Hz) cancels most of the cap's roll-off there.
   Below 250 Hz the combination falls ≈3rd order (−15 dB at 200 Hz).
2. **A resonance hump stays at ≈300 Hz** (+2.3 dB over the mid band), and the
   dash speaker gives a slight dip of about −1.3 dB at 500–800 Hz. A smaller
   cap does not remove the hump: the impedance peak lets current through.
   Only a 2nd-order passive filter (cap + parallel coil) or an impedance
   (notch) network would.
3. **Overlap with the doors starts at ≈250 Hz**, where the floor-reflection
   dip (≈280 Hz) and the L/R interference notch (≈410 Hz) already are. Add the
   dash/windshield boundary gain (+6…12 dB, 300 Hz–2 kHz) and expect a
   **lower-midrange build-up around 250–500 Hz** from the dash.
4. **Phase:** the cap makes the dash speaker lead by **+40–46° from 350 to
   800 Hz** (+36° at 1 kHz, +21° at 2 kHz) relative to the uncapped door
   woofer. Together with the path difference this sets where the door and dash
   add or cancel.
5. **Excursion near Fs:** the cap protects poorly at 300 Hz (the impedance peak),
   so loud content near 300 Hz drives the 2.75" cone hardest. That supports the
   rule: no boost below 500 Hz.
6. **Sensitivity to unknowns:**
   - Cap tolerance ±10–20 % changes the result by ±1–1.5 dB.
   - A hot coil (+30 % Re) softens the cap's effect by ≈1 dB.
   - Qts 1.7 instead of 2.0 shifts the curve by up to ±3 dB.
   → **measure**.
7. **Biggest open question: the HK dash channel.** Subaru calls the factory dash
   speakers "tweeters", so the HK amp may already high-pass that channel (often
   2–5 kHz in factory systems) [U]. If so, the KSC270 gets only treble and
   points 1–5 matter little. The test: a mic 2–3 cm from the dash grille,
   pink noise, compare with the door woofer. The app's auto-tune does this
   near-field step.

Consequence for the tune: v2 does not cut 250–500 Hz, because the floor dip
(280 Hz) and the L/R notch (410 Hz) sit in the same range and a global cut
would deepen them for the doors. Decide after the near-field measurement.

## 4. Windshield reflections (dash speakers)

The 2.75" speaker fires up into the glass. The ear is almost in the plane of the
glass, so the path difference is small [C]:

| Gap grille→glass | Delay | First comb notches |
|---|---|---|
| 3 cm | 0.04–0.05 ms | 9–13 kHz |
| 6 cm (likely) | 0.09–0.12 ms | **4.3–5.7 kHz**, 13–17 kHz |
| 10 cm | 0.17–0.21 ms | 2.4–3.0 and 7–9 kHz |

- Between about 2 and 5 kHz the direct and reflected sound are similar in level, so dips can exceed 20 dB [C]. Above 6–8 kHz you hear mostly the reflection [S: Audiofrog].
- Dash + glass boundaries add a **broad hump of ≈+6 to +12 dB** in the low part of the speaker's band (≈300 Hz–2 kHz) [S: Audiofrog]. **This hump can and should be cut with EQ.**
- The narrow notches move with your head (25 dB+ variation within 18 cm above 1 kHz) [S: Audiofrog]. **They must not be boosted.** Linkwitz and Audiofrog agree.
- Aiming a 2.75" speaker does not change the reflection below about 10 kHz [S: Audiofrog]. Felt around the grille reduces dash-top re-reflections [U].
- Benefit: the reflection raises the image to dash height [S: BestCarAudio].

## 5. Door speaker placement

Woofers low in the doors, about 0.6 m below the ear [U]:

| Door | Angle to driver's ear | Loss at 2 kHz | Loss at 3 kHz |
|---|---|---|---|
| Driver (near) | ≈70° off-axis | −6 dB | −19 dB |
| Passenger (far) | ≈42° off-axis | −3 dB | −7 dB |

[C, piston model]

- Above ≈1.5 kHz the far door can be louder than the near door at your ear. The door tweeters fire across your knees.
- Legs shadow above ≈0.8–1 kHz. Below 500 Hz they are transparent [C].
- Floor reflection: first dip near **280 Hz**, −6 to −9 dB [C].
- **Near/far path difference ≈0.41 m = 1.2 ms** for doors and for the dash pair [C]. Without delay, the centre image has holes at ≈410 Hz and ≈1.2 kHz. **Delay fixes this, EQ cannot.**
- **Your foam baffles:** they are for water and dust, not sound [S: Crutchfield, Parts Express]. A full cup can cut output below ≈200–250 Hz [U: forum reports]. Test: measure a door woofer near-field with and without the back of the cup cut open. If 60–250 Hz rises by a few dB, use ring baffles.
- **Your door deadening:** it damps panel resonance and rattles, so mid-bass is tighter. It does not block sound [S: Dynamat].

## 6. Interior shape: cabin modes and cabin gain

| Mode | Size | Frequency | Effect at the front seats [C/U] |
|---|---|---|---|
| Length 1st | 2.3–2.6 m | **66–75 Hz** | Front seats near the node → **dip** up to −10 dB |
| Width 1st | 1.4 m | **≈122 Hz** | Excited when L and R differ |
| Height 1st | 1.1 m | **≈156 Hz** | Heads near the roof → **peak** |
| Length via trunk | 3.3–3.6 m | 48–52 Hz | If seatback/pass-through leaks |

Box-model values, ±20 % [S: Honda R&D (40–50 Hz in wagons), COMSOL sedan model].

**Cabin gain.** Below the first mode the closed cabin acts as a pressure chamber:
up to +12 dB/oct (often 8–9 dB/oct measured). The corner is ≈60–75 Hz, so
expect **+10 to +18 dB at 30 Hz**. The sub needs little bass boost [S: Linkwitz,
True Audio, Cuadra; C].

Typical untuned response at the driver's seat [composite]:
- below 60–80 Hz: strong rise
- 40–250 Hz: ±6–10 dB modal peaks and dips
- 400 Hz–1 kHz: fairly smooth
- 1–10 kHz: ragged with one mic, broad trends when averaged
- above 8–10 kHz: roll-off

**Windows open:** the pressure field collapses; >10 dB lost below ≈33 Hz [S: Cuadra].
**Passenger aboard:** a few dB less upper-mid/treble from the passenger door [U].

## 7. Road, tyre, wind and engine noise

| Condition | WRX interior level |
|---|---|
| Idle | ≈48 dBA (WRX), 56 dBA (STI) [S: FastestLaps, C/D-derived] |
| 50 km/h | ≈65 dBA (STI) [S] |
| 70 mph | **≈68–71 dBA** [S: Edmunds 67.7, C/D 70] |
| Full throttle | ≈78–85 dBA [U] |

Spectrum (A-weighting hides 15–25 dB of the low end [U]):

| Source | Frequencies | Notes |
|---|---|---|
| Body boom | 30–80 Hz | |
| **Engine 2nd order** | **83 Hz at 70 mph** | ≈2,500 rpm in 6th gear [C]. The boxer cancels the force but keeps the torque pulse and the exhaust drone |
| Booming | 100–200 Hz | Cabin modes × engine |
| **Tyre cavity resonance** | **≈200–250 Hz** | [S: Purdue] |
| Tyre/road | 250–500 Hz | [S: SAE 2024-28-0005] |
| Wind | above 500 Hz | Dominates above ≈100 km/h [S] |

- Scaling: interior level rises ≈5–7.5 dB per doubling of speed (≈20–30·log v) [C from S data].
- Your deadening: realistic **2–4 dBA overall**, more at panel resonances (100–1000 Hz). Little effect on 30–80 Hz boom and on wind [S: Crutchfield 2 dB for doors only; owner tests 2–3 dB; U].

**Masking.** Noise masks upward in frequency. Road noise mainly hides bass and
low mids, not treble [S: Harman Becker US8170221; spreading +25/−10 dB/Bark].
Bose AudioPilot (US5434922): a mic estimates noise; bass below ≈200 Hz is
boosted only when music nears the masked threshold. Attack ≈3 s, release ≈0.5 s
[S]. Speed-volume (Audi GALA min): +1/+2/+3 dB at 30/50/60 mph [S].

## 8. Left vs right at the driver's seat

| Band | Left/right difference |
|---|---|
| Timing | Far side +1.1–1.3 ms |
| Below 300 Hz | ≈0–1 dB |
| 300 Hz–1 kHz | Near side ≈+1–3 dB |
| Above 1.5 kHz | ±10 dB, can flip sign |

[C]

With one global EQ [S: Audiofrog method]:
- **Measure each side alone** at 5 mic positions in an 18 cm circle.
- **Power-average them.** Do not measure with mono: that bakes in the L/R notches.
- **EQ only what both sides share**: modal peaks below 200 Hz, broad boundary humps, the overall tilt.
- **Skip features where L and R differ in sign.**
- **Fix the rest with delay (≈1.2 ms on the near side) and balance (near side −1 to −3 dB).**

---

## 9. What this changes in the tune

See `TUNING.md` §3 (v2). In short:
- Remove the static bass boost. Cabin gain and the HK tune already give it, and at speed a dynamic boost covers road noise.
- Cut the 120–160 Hz mode/drone region and the broad dash boundary hump at ≈900 Hz.
- Keep only gentle, wide cuts above 1 kHz. Do not touch the comb notches.
- Left delay 1.2 ms. Near side 1–3 dB down by balance.
- Speed compensation: bass shelf ≈+0.5 dB per dB of noise rise, max +6 dB, attack 3 s, release 1 s.
- Protection: no boost below 500 Hz into the dash (the global EQ feeds the dash too), max boost +3 dB, taper bass boosts to 0 at high volume.
- Re-tune with the mic. Every [U] above becomes a measured value.
