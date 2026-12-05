# Soundstage DSP · design specification

Design system: **Judge's seat**. Colour themes: **Dusk** (dark, for night) and **Noon** (light, for day).

This file says what Soundstage DSP looks like and how it behaves. It follows HighBar 1.1.0
(https://github.com/drGrey32/HighBar, commit `e4a48d7`). HighBar is cloned next to this repository (`../highbar`),
because a submodule was not possible in the cloud session (HighBar `ADOPT.md` §1). The evidence for the audio content
is in `docs/`. This file is binding for every person and agent that changes the interface.

## 1. The idea

At a sound-quality competition (EMMA, MECA), a judge sits in the driver's seat, plays reference tracks and scores
tonal balance, stage and image. The car is the listening room, and only one place in it counts: the seat. Soundstage
DSP is a tool for that seat. The owner tunes the car parked, at arm's length from a 9" head unit, often at night. The
main object on every screen is the response at the seat (the EQ curve, the measurement, the spectrum). Everything
else is a quiet note next to it.

**Personality:** calm, exact, critical listening, in the car.

| We want | We do not want |
|---|---|
| The curve and its numbers as the loudest thing on the screen | Cards, tiles and boxes around every control |
| Values with units and their source (DSP read-back, model, measured) | Numbers that look exact but are guesses |
| Plain words, safe defaults, undo | "Pro", "studio-grade", "AI tune" as selling words |
| Car conventions that carry meaning: day/night dimming, driver side | Car costume: carbon fibre, gauges, chrome, cockpit cyan, glow |

**Feeling.** In control and unhurried. The user must never feel that the app changed the car by itself, or that a
number is more exact than it is.

## 2. Principles

1. **The seat is the centre.** One focal point per screen: the response graph or the one task of the step.
2. **Honest values.** Every value says where it comes from: read from the DSP, calculated, measured, or entered.
   Calculated values say "calculated" until the EQ model check confirms them (HighBar DATA, principle 6).
3. **Quiet chrome.** Neutrals for the frame. The accent only marks what the user touches or selected.
4. **A normal state is quiet.** No green "OK". Caution (amber) and danger (red) only for real risks: clipping,
   excess boost, a speaker past its limit. Each one has a shape and a word.
5. **Night first.** The app lives in a dark dash. Dusk follows the head-unit lights. No glare, no bright surfaces.
6. **Undo, not "Are you sure?"** Deleting a preset gives Undo. A dialog only before data is lost.
7. **Reach from the driver's side.** Navigation is on the edge nearest the driver; it moves for right-hand drive.

Boldness is spent in one place: **the response graph** on Tune (the white curve and its numbered band nodes).

## 3. Foundations

### 3.1 The five decisions

| Decision | Choice | Reason from the domain |
|---|---|---|
| Themes | **Dusk** (dark) and **Noon** (light). Default "Automatic": Dusk when the head-unit lights are on (FYT illumination input), Noon when off | The head unit dims with the dash lights at night; a light screen in sun is easier to read than a dark one with glare. |
| Neutral hue | OKLCH hue 70, chroma 0.006 (warm grey) | The dash around the screen is warm black grained plastic and cloth. A blue-black UI looks foreign in it, and blue light at night hurts dark adaptation. |
| Accent | Green-teal, OKLCH hue 160. Jobs: selection, focus, the active band node, links. Nothing else | The eye is most sensitive to green-yellow at night, so the accent stays dim and still reads. It is far from the caution and danger hues and from the data colours. |
| Typefaces | **Atkinson Hyperlegible Next** (UI and numbers, `tnum`), **Atkinson Hyperlegible Mono** (protocol codes only). Shipped with the app (SIL OFL 1.1) | Made by the Braille Institute for low-vision readers: 1/l/I and 0/O differ, which matters for "1.0 kHz", "Q 1.4", "−10 dB" read at arm's length on a dash. Not a template default. |
| Layout | Rail on the driver's side + one work area; on Tune: graph + band inspector, split by one hairline | The rail is the shortest reach for the driver (left in LHD cars, right in RHD). |
| Tone of voice | ASD-STE100, matter of fact, like a judge's score sheet | The owner reads it parked, in a car, often tired. |

Check: a tool asked for "a car EQ app" makes near-black + cyan or orange glow, gauges, Inter, cards. Each choice above
is different from that and has a reason.

### 3.2 Colour

All colours are tokens in the `<style>` block of `design/Main.dc.html` (`.app[data-theme=…]`). Components use only
`var(--…)`.

| Token | Job | Dusk | Noon |
|---|---|---|---|
| `--bg` | Work area | oklch(0.19 0.006 70) | oklch(0.97 0.006 70) |
| `--bg-rail` | Rail, plot well | oklch(0.165 0.006 70) | oklch(0.93 0.006 70) |
| `--bg-raise` | Controls | oklch(0.24 0.006 70) | oklch(0.995 0.003 70) |
| `--bg-sel` | Selected segment, hover | oklch(0.30 0.006 70) | oklch(0.88 0.006 70) |
| `--line` | Hairlines (decorative) | oklch(0.28 0.006 70) | oklch(0.88 0.006 70) |
| `--line-ctl` | Control borders (≥ 3:1) | oklch(0.54 0.006 70) | oklch(0.58 0.006 70) |
| `--fg` | Text, the EQ curve | oklch(0.94 0.006 70) | oklch(0.20 0.006 70) |
| `--fg-2` | Secondary text | oklch(0.80 0.006 70) | oklch(0.36 0.006 70) |
| `--fg-3` | Muted text, axis labels (≥ 4.5:1) | oklch(0.68 0.006 70) | oklch(0.46 0.006 70) |
| `--accent` | Selection, focus, active node | oklch(0.78 0.10 160) | oklch(0.48 0.10 160) |
| `--on-accent` | Text on accent | oklch(0.18 0.02 160) | oklch(0.98 0.01 160) |
| `--caution` | Caution mark (triangle + word) | oklch(0.80 0.13 75) | oklch(0.60 0.13 75) |
| `--danger` | Danger mark (octagon + word) | oklch(0.70 0.16 25) | oklch(0.52 0.18 25) |
| `--d-dsp` | Data: DSP result line | oklch(0.74 0.06 240) | oklch(0.50 0.08 240) |
| `--d-meas` | Data: measured response | oklch(0.74 0.07 320) | oklch(0.50 0.10 320) |
| `--d-spec` | Data: spectrum bars | `--fg` at 16 % | `--fg` at 9 % |

Data lines also differ by weight and dash and carry a legend word, so they read in grayscale: EQ 2 px solid, DSP
1.5 px solid, target 1.5 px dashed (the REW convention for a target), measured 2 px solid.

### 3.3 Type

| Token | Size | Use |
|---|---|---|
| `--fs-13` | 13 px | Axis labels, secondary notes. The minimum: the screen is ≈ 70 cm from the eye. |
| `--fs-14` | 14 px | Body, row details |
| `--fs-16` | 16 px | Row titles, controls |
| `--fs-18` | 18 px | Section titles, values in steppers |
| `--fs-22` | 22 px | Screen title |
| `--fs-28` | 28 px | Display: one readout per screen (band value, match) |

Weights 400 and 600 only. Numbers: `font-feature-settings: "tnum"`, a space before each unit ("140 Hz", "−3.0 dB").
Minus is "−" (U+2212). Sentence case everywhere. No all caps, no letter spacing.

### 3.4 Space, size, shape

- Space on a 4 px grid: 4, 8, 12, 16, 24, 32. Inside a group 8–12, between groups 24.
- Touch targets 48 px for every control (HighBar A11Y-02, touch). The rail items are 88 × 64.
- Radii: `--r-1` 4 px (small marks), `--r-2` 8 px (controls), `--r-3` 12 px (dialog). Child ≤ parent.
- Shadows: `--shadow-1` (toast), `--shadow-2` (dialog). Nothing else has a shadow; layers by tone.
- Hairlines: 1 px `--line`.

### 3.5 Icons

One set of inline SVG icons on a 24 px grid, 1.75 px stroke, round caps, `currentColor`. Each rail icon has a word
under it. Status marks: triangle (caution), octagon (danger), check (done). No Unicode glyphs as icons.

### 3.6 Motion

None in the interface: navigation, selection and steps change at once (frequent actions are instant, MOT-02). The live
spectrum and the level meter are data, not decoration; they update at the analyser rate (≈ 25 per second) and never
interpolate between values (TELL-43). With reduced motion on, they update 4 times per second.

## 4. Components

- **Buttons.** One filled button per view and per dialog (`.btn.pri`: `--fg` fill, `--bg` text). Others are outlined
  (`.btn`). Dialog footer: secondary buttons left of the primary.
- **Segmented control** for modes (A / B / Bypass, filter type, spectrum Off / Before / After).
- **Tabs** for pages in a panel (Speakers: Alignment, HK amp, Crossovers; System: This car, Compatibility, Display).
- **Switch** (`role="switch"`) for on/off settings, with the word "On"/"Off" next to it. No pill buttons.
- **Stepper**: − value + with 48 px buttons; the value has its unit.
- **Rows on hairlines** for every list (presets, speakers, checks, detected values). One pattern.
- **Label/value grid** for facts (head-unit facts, filter results, auto-tune result).
- **Radio rows** for one-of-many choices with a description (microphone, target curve).
- **Dialog** 480 px, title, one or two sentences, actions. Only for unsaved changes and names.
- **Toast** for a short confirmation, or Undo after a delete. Never for errors.

## 5. Layout

- Target: 1280 × 720 (most 9"–10" FYT units), also 1024 × 600 (7" units). Check 150 % font scale.
- Regions: rail (88 px, driver side) + header (64 px) + work area. On Tune the inspector is 320 px.
- The rail moves to the right for right-hand-drive cars (System → Display → Driver side).

## 6. Feedback and alerts

- **States.** Not connected to the DSP: the header says "DSP not connected" with the reason and "Connect again"; the
  graph shows the curve, the DSP line is hidden and labelled "not read". Calculated values say "calculated".
- **Alert levels.** Caution: DSP match worse than ±1 dB, boost above the protection limit, measurement level too low
  or too high. Danger: clipping into the amp. Each with its shape and a sentence that says what to do.
- **Undo.** Delete preset, Flat, Delete band: a toast with Undo for 6 s.
- **Errors** stay on screen until solved.

## 7. Engagement, honestly

The app shows real progress only: measurement positions done, system-check steps done, the DSP match error. No
streaks, no badges, no "Your car sounds 98 % better". Results say their range ("±1.3 dB, 60 Hz–12 kHz").

## 8. Voice

- ASD-STE100. One name per thing: "band" (not filter/node), "preset" (not tune file/profile), "DSP" (the head-unit
  chip), "HK amp" (the factory amplifier), "microphone position" (not point/spot).
- Units: Hz, kHz, dB, ms, cm, %. "1.2 kHz", "−3.0 dB", "Q 1.4", "0.08 ms".
- No middle-dot strings: HighBar TELL-11, the OBD rule (no "·" anywhere). Use commas, a label/value grid, or a sentence.
- Error pattern: what happened, then what to do. "DSP not connected. Check that com.syu.ms runs, then connect again."

## 9. Checklist

HighBar `checklists/screen.md` and `checklists/done.md`, plus:

- [ ] Every value on the screen says its source when it is not read from the DSP.
- [ ] Dusk at night brightness: no surface lighter than `--bg-sel` larger than a control.
- [ ] Rail on the driver's side in both driver-side settings.

## 10. Deviations from HighBar

None.

## 11. Decision log

| Date | Decision | Rule changed | Why |
|---|---|---|---|
| 2026-12-05 | First design "Judge's seat" (TELL-60). Replaces the earlier graphite + gold look: Inter + IBM Plex Mono from Google Fonts, gradient cards, tracked caps labels, pill toggles, card grids, middle-dot strings, 353 static check errors | All | Owner asked to redesign the UI/UX with HighBar. |
| 2026-12-05 | HighBar cloned next to the app, not a submodule | ADOPT §1 | The session did not allow `git submodule add`. |
