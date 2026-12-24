# Soundstage DSP · design specification

Design system: **Night drive** (approved by the owner on 2026-12-06), revision 12 (2026-12-12). Colour themes:
**Night** (dark, default when the head-unit lights are on) and **Day** (light). It replaces **Cockpit strip** (direction A, 2026-12-05), which the
owner rejected as "outdated and cheap". Sections 4.1 to 4.6 keep the Cockpit strip record; the binding values are in
the section "Night drive" below. Revision 10 (2026-12-09, HighBar 13.4.2 audit) replaces the Cockpit colour, type,
icon and motion tables of sections 4.2 to 4.6 with Night drive tables, and records the plan, the reasons and the
process deviations that the audit asked for. Revision 11 (2026-12-12, HighBar 17.2.0 audit, section 10.22) regenerates
the colour table from `design/nightdrive/style.css`, and records the type, space, motion, data, word and platform
decisions of that audit. Revision 12 (2026-12-12, section 10.24) adds the Basic and Full views, the toggletip and the
microphone facts of the head-unit test. Where a newer revision and an older row disagree, the newer revision wins.

This file says what Soundstage DSP looks like and how it behaves. It follows HighBar 19.0.0
(https://github.com/drGrey32/HighBar, a git submodule in `highbar/`; `highbar/VERSION` names the version; the design
was made with HighBar 4.0.1, commit `64efd86`, and audited with 13.4.2, 17.2.0 and 19.0.0). The device facts are in
`docs/HEADUNIT_AUDIO.md`, `docs/C32107_DSP.md` and `docs/APP_INTEGRATION.md`. This file is binding for every person
and agent that changes the interface.

## 1. The idea

At a sound-quality competition (EMMA, MECA), a judge sits in the driver's seat, plays reference tracks and scores
tonal balance, stage and image. The car is the listening room, and only one place in it counts: the seat. Soundstage
DSP is a tool for that seat. The owner tunes the car parked, about 60 cm from a 9" head unit, often at night. The main
object on every screen is the response at the seat (the EQ curve, the measurement, the spectrum). Everything else is a
quiet note next to it.

**Audience:** the owner first (2021 WRX with the factory Harman Kardon amp, FYT head unit with the C32107 DSP), then
other owners of FYT/SYU and other Android head units. North America first, English, ages 18–65, car-audio hobbyists
from beginner to expert. Stress cases: (1) night, dash lights on, eyes adapted to the dark; (2) sun on the screen;
(3) parked with a measurement mic, long sessions; (4) a quick change while driving (preset, A/B, volume);
(5) a firmware update that breaks the DSP connection.

**Citation:** Soundstage DSP turns a cheap Android head unit into a measured, honest car-audio tuner. It reads the
real settings from the DSP chip, shows the exact response that the chip makes at the driver's seat, and labels every
value with its source: read from the chip, calculated or measured. It measures the car with a microphone, explains
which controls do nothing in a car with a factory amplifier, and never claims more precision than the chip has.
(72 words; PROC-24.)

**Personality:** exact, calm, nocturnal.

| Choose | Avoid |
|---|---|
| The curve and its numbers as the strongest element on the screen | Cards, tiles and boxes around every control |
| Values with units and their source (read from the chip, calculated, measured, entered) | Numbers that look exact but are guesses |
| Plain words, safe defaults, undo | "Pro", "studio-grade", "AI tune" as selling words |
| Car conventions that carry meaning: day/night dimming, driver side | Car costume: carbon fibre, gauges, chrome, cockpit cyan, glow |

**Feeling.** In control and unhurried. The user must never feel that the app changed the car by itself, or that a
number is more exact than it is.

**Posture (SPACE-09; replaced in revision 10):**

| Screen | Posture | What it sets |
|---|---|---|
| Tune, Speakers, Auto-tune, Processing, System | Sovereign, parked | Persistent navigation (rail), quiet chrome, controls and rows of 48 dp (touch), dense values |
| Presets | Sovereign | Rail, 48 dp controls and 48 dp rows |

No screen has driving rules: owner decision 2026-12-13, no driving lock (10.9). The rows "Presets and A/B while
driving: Transient" (before revision 10) and "Tune while driving (the driving panel): Transient" (revision 10 to
2026-12-12) are removed.

**Viewing geometry (TYPE-36).** Design distance 60 cm (parked, hand on the screen). Panel: 9", **2000 × 1200 px**
(5:3; measured from the 8 head-unit screenshots in `docs/evidence/screens/`, which are 1000 × 600 half-size copies;
1280 × 720 is ruled out by the ratio), 259 ppi, 0.098 mm per pixel. The FYT status bar takes 100 px at the top and the
FYT dock 140 px at the bottom, so the app area is **2000 × 960 px**. At density 240 (the FYT default for this panel
class; confirm with `adb shell wm density`) that is **1333 × 640 dp** and 1 dp = 0.147 mm: the design frame. If the unit
reports density 320 (1000 × 480 dp), the app sets its own density to 240 with a configuration override, so the frame
and the physical sizes stay the same. A cap height of 16 arcmin = 2.79 mm = 19 dp; 20 arcmin = 24 dp. So a value that
the user must read without error is at least 25–28 dp font size, by face (section 4.3).

## 2. Principles

1. **The seat is the centre.** One focal point per screen: the response graph or the one task of the step.
2. **Honest values.** Every value has one quality state: read from the chip, calculated, measured, entered by hand
   or not read (DATA-41). Calculated values say so until the EQ model check confirms them.
3. **Quiet chrome.** Neutrals for the frame (C ≤ 0.020, COL-32). At most one accent fill per view (COL-04).
4. **A normal state is quiet.** No green "OK". Caution and danger only for real risks (clipping, excess boost, a
   setting that removes bass the owner did not ask to remove). Each with a shape and a word (COL-24).
5. **Night first.** The app lives in a dark dash. The dark theme follows the head-unit lights.
6. **Undo, not "Are you sure?"** (STATE-07). A dialog only before a loss that cannot be undone, with the outcome named
   on both buttons (COMP-12).
7. **Say what the car ignores.** In a car with a factory amp, some head-unit controls do nothing. The app finds them
   (system check) and says so in place (STATE-28).

## 3. Essential journeys (PROC-03)

| ID | Journey | Persona and goal | Error paths | Last score | Date |
|---|---|---|---|---|---|
| J1 | First open: connect, read the current settings from the chip, see them as a curve | Owner, wants to see what the car does now | `com.syu.ms` missing; chip id not 6; no update 1 | 4 | 2026-12-13 |
| J2 | Change one EQ band and hear it | Owner, parked, music playing | Debounce drops a value; echo update does not arrive | 4 | 2026-12-13 |
| J3 | Compare A and B while listening | Owner, parked or driving | B empty; source changes during compare | 3 | 2026-12-13 |
| J4 | Auto-tune with a USB mic at 5 positions, save as a named preset | Owner with a UMIK-1 | No mic; call or nav prompt during a sweep; level too low | 3 | 2026-12-13 |
| J5 | Time-align left and right for the driver seat | Owner with a tape measure | Surround off (delays not applied) | 3 | 2026-12-13 |
| J6 | Set the HK amp fade, balance and tone | Owner | Amp page absent (update 112 = 0); CAN read-back late | 4 | 2026-12-13 |
| J7 | Find the volume stage that clips | Owner hears distortion at high volume | Three stages out of step (head unit, offset, HK amp) | 3 | 2026-12-13 |
| J8 | Share a preset with another car, open it there | Another FYT owner | Different chip; different speakers | 2 | 2026-12-13 |
| J9 | Restore after a firmware update | Owner | IPC changes; I2C node not writable | 3 | 2026-12-13 |

Scores: walk of the app by three model walkers who did not build the screens, 2026-12-13 (not a review by people).
Friction logs: `highbar-audits/2026-12-13-ux-flow.md` (the 2026-12-06 walk of the design: `docs/JOURNEYS.md`). Six
journeys are below the target of 4; the next work is J8, J9, J3, J4, J7, J5.

## 4. Foundations

### 4.0 Product facts that every direction must show (C32107)

From `docs/HEADUNIT_AUDIO.md`, `docs/C32107_DSP.md`, `docs/APP_INTEGRATION.md` (2026-12-05). These replace the
AK7738 facts of design 1.0.

| Area | Fact | Interface consequence |
|---|---|---|
| EQ | 16 bands; each band any centre (cmd 15 honoured), Q 0.7–100, gain −12…+12 dB in 1 dB steps | Each user band maps to one chip band. The "DSP result" differs from the user curve only by the 1 dB gain rounding. Band limit 16 (was 8). No least-squares fit. |
| EQ mode | 0 = one curve for all ("All"); 1 = 32 bands, two banks of 16 (front and rear [I]) | "Linked" and "Separate front and rear" in Tune. Separate shows two curves. Note in place: the HK amp may use only the front pair [V]. |
| Gain finer than 1 dB, shelves | Layer C (direct I2C) writes any biquad into an EQ slot: exact gain, real shelves, one chip band each. Layer D (Android playback) only for media | "Exact filters" switch on Tune (default on when the probe works). Each exact value says "kept by the app": `com.syu.ms` rewrites the slots on volume, source, call and wake events, and the app writes them again. With it off, the chip rounds gain to 1 dB and makes a shelf from two bells (up to 2 dB off for a large shelf; the readout shows the error). |
| Spectrum | The chip reports 16 bands after the DSP at 0xA000, every 80 ms (layer C) | New source "Chip": measured, after the DSP, 16 bars, all sources. Media (before EQ, 1/24 octave) and Mic stay. |
| Time alignment | Delays FL, FR, RL, RR 0–8 ms in 0.08 ms steps; **applied only while surround is on** | Alignment shows "Delays need the surround stage" with a switch; the surround effect strength stays at −10 dB. Owner now: RL/RR 1.75 ms set but not applied (surround off). |
| High-pass | Per channel pair, cmd 29, any Hz ≥ 20, fixed Q 0.5, ≈ 24 dB/octave | High-pass rows for front and rear; no slope control. Owner now: front 25 Hz, **rear 250 Hz** (caution: removes rear bass; check that this is intended). |
| Low-pass, crossovers | AK7738 commands 83/84 are no-ops; only the head-unit sub output has LPF/HPF codes (Hz unknown) | Remove the main crossover low-pass and slopes. Sub output rows say "the HK wiring may not use this output". |
| Bass enhance | On/off, gain 0–12 front/rear, frequency 54, 68, 86, 108, 134, 172 or 214 Hz | Processing → Bass enhance. Owner now: on, gain 0. |
| Loudness | Stock loudness (chip boost registers) is on now | One loudness only: stock or the app's ISO 226 loudness, never both. |
| Volume | Three stages: head-unit master 0–36 (steering wheel), offset 46 of 60 (Settings "78 %"), HK amp 0–63 (now 38). Android stream pinned at 25/25 | A "Volume chain" view: the three stages, which one clips first, and a gain-staging suggestion. |
| Per source | Source id: 1 radio, 2 phone, 3 BT audio, 8 player, 10 third-party (CarPlay, Android Auto) | Presets per source (optional). Measurements pause during calls, nav prompts and reverse. |
| HK amp | Volume 0–63, fade, balance, bass, mid, treble 1–19 (10 = centre). Owner now: volume 38, **fade R3** | Show the values read from the amp, not the 1.0 assumption "centred". |
| Persistence | Layer A (IPC) settings are saved by `com.syu.ms` and restored at boot. Layer C (I2C) settings are lost on volume, source, call and wake events | State per setting: "Saved in the head unit" or "Kept by the app". |
| No-ops on C32107 | Commands 17, 18, 63–66, 68–72, 74–78, 83, 84, 89 | Not shown (STATE-28: say why once, in System). |

### 4.1 The five decisions (Cockpit strip; replaced in revision 10)

Replaced in revision 10 by "Night drive plan" (TELL-61). Kept as history.

| Decision | Choice | Reason from the domain | Source era |
|---|---|---|---|
| Themes | Night (dark) and Day (light); "Automatic" follows the head-unit lights | The head unit dims with the dash lights; a light screen reads better in sun | Car instrument dimming, 1980s to now |
| Neutral hue and accent | Warm grey h 70, page C 0.004, chrome C ≤ 0.006; accent green-teal h 160 for selection and focus only | Dash plastic is warm black; the eye is most sensitive to green at night | Night-cockpit lighting, 1990s |
| Typefaces | B612 (400, 700) for UI and numbers; B612 Mono for codes | Airbus display face, made to be read at a glance on a cockpit screen; tabular figures by default | 2012 |
| Layout model | The response strip on top of every screen; the work area below; tabs at the bottom, Tune at the driver's end | The response at the seat is the subject of every screen; the bottom edge is the shortest reach on a dash | Flight-deck displays, 1990s to now |
| Tone of voice | ASD-STE100, matter of fact, like a judge's score sheet | The owner reads it parked and often tired | |

### 4.2 Colour (Cockpit strip; replaced in revision 10)

Replaced in revision 10 by the Night drive colour table (COL-39). Kept as history; not binding.

Tokens: `design/cockpit/style.css` (`.app[data-theme=night]`, `.app[data-theme=day]`). Neutral hue 70, lean warm.

| Token | Role (one job) | Night (OKLCH) | Day (OKLCH) |
|---|---|---|---|
| `--page` | Page | 0.18 0.004 70 | 0.97 0.004 70 |
| `--well` | Plot well, tab bar | 0.14 0.004 70 | 0.93 0.004 70 |
| `--raise` | Controls | 0.23 0.006 70 | 0.995 0.003 70 |
| `--seg-on` | Selected segment, pressed toggle | 0.34 0.006 70 | 0.86 0.006 70 |
| `--line`, `--line-ctl` | Hairlines; control borders (≥ 3:1) | 0.27 / 0.55 | 0.88 / 0.58 |
| `--text-1`, `-2`, `-3` | Text, the EQ curve; secondary; muted (≥ 4.5:1) | 0.94 / 0.80 / 0.72 | 0.20 / 0.36 / 0.46 |
| `--accent` | Selected band point (the one accent fill), focus, the selection marks | 0.78 0.10 160 | 0.48 0.10 160 |
| `--caution`, `--danger` | Triangle and octagon marks only, always with a word | 0.80 0.13 75 / 0.70 0.16 25 | 0.60 0.13 75 / 0.52 0.18 25 |
| `--d-chip`, `--d-meas`, `--d-spec` | Data: chip result, measured, spectrum bars | 0.74 0.06 240 / 0.74 0.07 320 / text at 14 % | 0.50 0.08 240 / 0.50 0.10 320 / text at 9 % |

Every text pair passes WCAG 2.2 AA in both themes (HighBar browser audit, 2026-12-05: 0 findings). Selected
segments use a neutral fill with an accent underline, so a view has at most one accent fill (COL-04).

### 4.3 Type (Cockpit strip; replaced in revision 10)

Replaced in revision 10 by the Inter 4.1 type table (TYPE-25). B612 is not used. Kept as history; not binding.

| Property | B612 | B612 Mono |
|---|---|---|
| Version, licence | Fontsource 5.3.0, SIL OFL 1.1 | same |
| Cap height per em | 0.75 | |
| Figures | Tabular by default | Fixed width |
| Weights shipped | 400, 700 | 400 |

| Role | Size | Weight | Use |
|---|---|---|---|
| Axis | 13 px | 400 | Plot ticks only (repeated minor labels) |
| Label | 14 px | 400/700 | Row details, tags, legends |
| Body | 16 px | 400/700 | Rows, controls |
| Title | 20 px | 700 | Screen title, band title, secondary values |
| Value | 32 px | 700 | Values read without error: cap height 24 px = 20.6 arcmin at 60 cm (TYPE-36) |

B612 ships only 400 and 700, so titles use 700 (TELL-81 reason: the face has no 600). No letter spacing.

### 4.4 Space, size, shape (Cockpit strip; replaced in revision 10)

Replaced: the frame, space scale and targets stay; the radii (12, 18, 24, 28 and round), the layout and the insets
are in the Night drive section and revision 10. Kept as history.

Frame 1333 × 640 dp: top bar 56, response strip 80 (232 on Tune and on the auto-tune result), tab bar 56.
Space 4, 8, 12, 16, 24, 32. Touch targets 48 px (44 px inside segmented controls). Radii 2, 4, 8 px: soft keys and
display frames of cockpit screens (this replaces the drawn 4/8/12, which matched the twins with no domain reason).
Shadows: `--shadow-1` (toast), `--shadow-2` (dialog), each two ink layers.

### 4.5 Icons (replaced in revision 10)

Replaced in revision 10 by "Icons and illustration": the stroke is 2 px at 24 dp (the code value), sizes 20 and 24 dp
only. Old text, kept as history: Inline SVG on a 24 px grid, 1.75 px stroke, round caps, `currentColor`, always with a word.

### 4.6 Motion: action frequency (MOT-03)

Still valid. The motion tokens and the reduced-motion values are in revision 10 (MOT-18); the row "4/s with reduced
motion" is now done in the app and the design.

| Action | Times per day | Started by | Motion |
|---|---|---|---|
| Drag a band, step a value, switch A/B, change screen | ≥ 100 | touch | 0 ms |
| Live spectrum and level meter | data | system | Redraw at the data rate (Chip 12.5/s, Media 25/s); 0 frames at rest (PLAT-39); 4/s with reduced motion |
| Open a dialog or a sheet | 1–9 | touch | 200 ms in, 150 ms out, ease-out, opacity only (10.7) |
| Open a menu or a toggletip | 1–9 | touch | 150 ms fade in and 150 ms fade out on the curve tokens (`--ease-out` in, `--ease-io` out); 0 ms with reduced motion (10.7, MOT-05) |
| Auto-tune result (signature moment, if chosen) | rare | system | ≤ 400 ms, off with reduced motion |

## 5. Signature moment

**Auto-tune result (M2).** When the Review step opens, the response strip shows the measured curve, the target and the
corrected curve; the measured curve dims to 35 % in 400 ms (`--dur-sig`), and the strip readout shows the error before
and after. Off with reduced motion. Everything else uses the gallery components (`design/Gallery.dc.html`).

**Identity carriers (TELL-79), all directions (replaced in revision 10: carrier 2, the source tag, was removed in
revision 6; the current carriers are in revision 10):** (1) the seat marker (the dashed ring at the driver's head, used in
the car diagram and the measurement positions); (2) the source tag beside every value (Read, Calculated, Measured,
Entered); (3) the direction's face. Logo-off test: not done yet.

## 6–10

Components, layout, feedback, engagement and voice from design 1.0 stay valid and move into the chosen direction:
one filled button per view, segmented controls for modes, tabs for pages, switches with a word, rows on hairlines,
label/value grids, undo toasts, no middle-dot strings, one name per thing ("band", "preset", "DSP", "HK amp",
"microphone position"). Dash style: no spaced em dash; "—" only as the mark for an empty value (TELL-47).

## Night drive (approved 2026-12-06; binding)

The owner found Cockpit strip "outdated and cheap" and asked for "CarPlay style mixed with modern car OEM, with a hint
of pro audio plugin on the EQ and spectrum". The owner approved the Tune concept
(`design/NightDrive-Tune.dc.html`). The full prototype is `design/Main.dc.html` and the component gallery is
`design/Gallery.dc.html`, built from `design/nightdrive/` by `python3 design/assemble.py`. The Cockpit strip record is
`design/Cockpit-Main.dc.html` and `design/Cockpit-Gallery.dc.html`.

| Field | Night drive | Reason |
|---|---|---|
| Palette | Page L 0.15 C 0.004 h 265 (Day L 0.95, revision 11); tonal surfaces L 0.215 / 0.27 / 0.33 (C ≤ 0.010); blue accent L 0.70 C 0.15 h 252 for rings and lines, fill L 0.54 h 256 (white text 5.0:1); text L 0.94 / 0.80 / 0.72. The values are in the table of 10.2 | CarPlay dark: black, tonal cards, one blue |
| Face | Inter 4.1, optical size auto, `cv05` `cv08` `ss03` `tnum`; weights 450 / 560 / 700 (tokens `--fw-normal`, `--fw-medium`, `--fw-strong`) | Closest open face to SF Pro; the character variants separate 1, l and I at a glance |
| Title weight (TELL-81) | Large titles and value numbers 700; labels 560; text 450 | CarPlay and iOS large titles are bold; values read at a glance |
| Layout | Rail on the driver side: plain icons, only the current screen in a filled tile; large title and one header row; the work area is open on the page, at most two regions split by one hairline and 24 dp of space; no card fills | CarPlay rail; modern car-OEM screens (minimal) |
| Radius | 12 bands and value tiles, 18 wells and the rail tile, 24 segments, 28 buttons and the segment track; round buttons | Modern car UIs; concentric (SURF-21) |
| Graph | One colour per band (point with its number, chip, own band curve), white sum curve, spectrum with a soft vertical fill | Pro-audio plugins (FabFilter-like) |
| Speaker marks | Left circle, right diamond, sub square, each with its colour | Colour plus shape (COL-24), readable in grayscale |

Replaced in revision 10: the Face row (`tnum` only on numbers; optical size 32 for 22 sp and larger), the Palette
reason "CarPlay dark: black, tonal cards, one blue" (tonal cards were removed in revision 3; the reasons are now in the
colour table, COL-31), the Face reason "closest open face to SF Pro" (now measured properties, TYPE-01), and the
Speaker marks colours (now neutral text colours and shapes; band colours mark bands only, DATA-26). Accent and
spectrum: the spectrum hue is 200 (was 240).

Revision 2 (owner, 2026-12-06: "spectrum at the highest resolution the DSP takes; sizes do not fit the theme; the page
is too plain and dark, give it depth and life; more engaging; use the psychology in HighBar"):

| Change | Value | Psychology rule (effect size or status) |
|---|---|---|
| Spectrum resolution | Chip: all 16 bands the chip reports (the stock app uses 7). Media and Mic: 48 kHz (the chip's rate), 16384-point FFT, 2.9 Hz bins, drawn at one point per pixel column; the display column keeps the highest bin of its bins (revision 11, DATA-25) and the line is smoothed over 1/24 octave, said at the chart ("Smoothed 1/24 octave", DATA-14). The first revision said "no octave smoothing": that was wrong | PSY-33 credibility: the resolution is stated next to the spectrum |
| Type scale | 15, 18, 22, 28 + display 36 (title), 40 (values); ratio about 1.25 | TYPE-33; TYPE-36 values ≥ 20 arcmin |
| Control sizes | 56 dp pills and round buttons; value buttons 52 dp next to their value | PSY-02 Fitts's law (replicated law): frequent targets large and near the value |
| Corners | 28 cards, 24 segments inside 4 dp padding, 12 children inside 16 dp padding, 18 tiles | SURF-21 concentric corners |
| Depth | Cards float on two soft shadows with a 1 px top light edge; graph well with a vertical gradient | PSY-08 beauty and perceived usability (d = 0.86; performance g = 0.29) |
| Life: cabin ambient light | Blue light from the driver's corner, violet from the far corner; its strength follows the music loudness with a slow attack (0.08 per frame) and slower release (0.02), never the beat; still with reduced motion; still when there is no music | PSY-19 agency (lab evidence): the light follows the user's own music; TELL-66 a theme value that follows a live measurement; CALM-22 no flashing |
| One stand-out per view | Save (blue fill) and the selected band (ring); everything else tonal | PSY-09 isolation effect (20–30 ms per item saved in search) |
| Familiar structure | CarPlay rail and title; standard EQ graph with band inspector | PSY-36 prototypicality (η²p .66 at 50 ms; +0.69 of 7 in attitude) |
| Fewer regions | Spectrum and Exact controls inside the graph; EQ mode and bank in one control (Linked, Front, Rear) | PSY-32 complexity first (inverted U, peak 4.2 of 10); PSY-31 no hidden modes |

Revision 3 (owner, 2026-12-06: "more modern, clean and minimal; too much card shadows; fewer cards, keep the
separation"):

| Change | Value | Rule |
|---|---|---|
| Cards | Removed. The page holds the content; two regions are split by one hairline (`--sep`) and 24 dp; the bands area sits under the graph after one hairline | SURF-01, SURF-02, TELL-13, TELL-23 |
| Shadows | Only on the dialog, the toast and the switch knob (layers that float or move); none on regions, buttons, segments or tiles; no top light edges | SURF-04 |
| Wells | Graph well and car diagram are solid `--well`, radius 18, no gradient | TELL-01 |
| Rail | Plain icons; only the current screen keeps the filled tile | TELL-34 |
| Ambient light | About 40 % weaker | CALM |
| Day | Segment track L 0.905, selected segment and round buttons L 0.985 (white); switch track and knob have own tokens | COL-27 |

Revision 4 (owner, 2026-12-06: "move the toast so it does not cover any buttons; only a toast for important or
critical info"):

| Change | Value | Rule |
|---|---|---|
| Toast place | A slot in the header row, between the preset chooser and the controls on the right. It is a flex item, so it never covers a control; the chooser text shortens with "…" while the toast shows | STATE-13, STATE-27 |
| Toast use | Only Undo after a destructive action: delete a band, reset all bands, delete a preset | STATE-13, TELL-54 |
| Inline in place of toasts | Save shows "Saved" (no fill) when the head unit holds the tune; "Load to B" shows "On B"; a split front/rear EQ shows a caution line (triangle + words) in the graph legend; the add-band button is off at 16 of 16 chip bands; exact-filter state shows in the value-tile tags | STATE-12 (message at its cause) |
| Removed | "Loaded", "Saved as", "Renamed", "No changes", the share sheet, file picker and camera messages (the system UI opens) | TELL-54 |

Revision 5 (owner, 2026-12-06: "do all" of the next UI/UX items):

| Change | Value | Rule |
|---|---|---|
| Start view (J1) | Before the rail and header: title, a lead sentence that says what happened and the next step, check rows (service, chip, settings, direct chip access) each with a code source and a status mark, one primary action. No rail, because nothing can be controlled yet | STATE-02, STATE-04, PROC-23, COMP-01 |
| Start error paths | Service missing (octagon "Not found"), other chip (triangle "Sound id 3, not 6"), no reply in 5 seconds (triangle). Each says "Nothing was changed" | STATE-12, PROC-23 |
| First start after an update (J9) | Start view "The head-unit software changed": software dates, service version, chip, direct access "Not writable", "Your tune: Not in the head unit". Two outcomes named on the buttons: "Keep the head-unit settings" and "Apply “Recommended v3, WRX HK”". Then the Tune legend shows "Exact is off" (triangle) and the Exact switch is off and disabled; System, Head unit shows "Not writable since the update" | COMP-12, STATE-12 |
| Volume guide (J7) | Processing, Volume chain: the four stages on the left; on the right "Find the stage that clips": 4 volumes measured with the microphone, a triangle at the one that clips, suggested offset and HK amp values, "Apply these values", then "Applied" and "Restore 78 % and 38". The stage values say "Set by the app" after Apply. The header Save is not filled on this tab, so the view has one primary | STATE-12, COMP-01, DATA |
| New status marks | Waiting (open ring) and not checked (dash, text-3), in the gallery | STATE-02, TELL-82 |
| Design-review control | System, Display and driving, "Start state" (design review only, not in the app): opens each start view | Prototype only |

Revision 6 (owner, 2026-12-06: "make the EQ bigger and the buttons smaller; remove redundant info; clear labels need
no description; clean up the screens"):

| Change | Value | Rule |
|---|---|---|
| Graph | About 380 dp tall (was about 260): header 48 (was 64), no visible title, bands area 157 dp (was 212; 133 until 2026-12-13, when the count line took 2 lines); `157 + 150 × (font scale − 1)` dp at a larger font (194.5 at 1.25). The graph well has a minimum of 88 dp × font scale (was 120) | owner |
| Controls | Buttons, steppers and switches 48 dp (were 56 and 52); segments 44 in a 48 track; rail tiles 76 with 44 icon tiles | A11Y-02 (48 dp kept) |
| Tune text | No legend, no readout line, no source tags in the value tiles; only cautions in the graph (chip error over 1 dB, front/rear, exact filters off). Exact filters moved to System, Head unit | owner, TELL-54 |
| Value tile | One row: −, label over value (28), + | owner |
| Other screens | Removed descriptions under clear labels, source tags, help notes, preset details, speaker details, check method lines (a result shows after the check), code sources | owner |
| Title | The screen title is for screen readers only (`.vh`); the rail names the screen | owner |

Deviations from HighBar (domain reasons; the owner approved them on 2026-12-06):
- TELL-01, TELL-26: the cabin ambient light behind the page and the soft fill under the spectrum (owner: "give it depth
  and life"). Never on buttons, text or wells.
- TELL-05: Inter, configured with four settings (allowed by the rule).
- PLAT-08: no visible scroll bars (owner: "scroll bars are an eye sore"). Areas still scroll by touch; a list that
  continues shows its next row cut at the edge.
- COL-04 and TELL-22: eight band colours. They identify bands (each with its number); status uses only shape + word.
- PLAT-30 (and PLAT-29 for the driving panel): owner decision 2026-12-13: no driving lock. Deviation from PLAT-30 (and
  PLAT-29 for the driving panel), with the owner's agreement. Every screen, control and dialog works the same while the
  car moves as when it is parked (10.9).

The Cockpit strip files (`Cockpit-*.dc.html`, `cockpit/`) and the archived directions are excluded from the check:
the owner rejected that look, and its type sizes would be counted with Night drive's otherwise.

### HighBar review of the full prototype (2026-12-06)

- Static check, `node highbar/checks/highbar-check.mjs --root design`: 0 errors, 0 warnings.
- Browser audit (`highbar-page` audit at 1333 × 640) on 25 views in Night and Day (Tune 4, Speakers 5, Auto-tune 4,
  Processing 4, Presets 4 with the dialog, System 4) and on the gallery: only the ambient light (recorded). Run again
  after revision 3: the same result. With the rename
  dialog open, the Save button under the scrim is a normal button, so each layer has one primary.
- Screenshots and grayscale looked at for each screen. Fixed in this review: the value-tile number took the step-circle
  style (class collision, now `.vnum`); the passive-filter rows in one column; speaker marks with shapes; page chroma
  0.006 to 0.004 (TELL-19); text-3 L 0.72 and the toast Undo underlined (contrast).
- Stacking test, per screen: Tune, Speakers, Auto-tune, Processing, Presets, System, Gallery. Tells seen after
  revision 3: TELL-01/26 (ambient light, spectrum fill), TELL-05, TELL-22, each with the reason above; 0 tells without
  a reason. Revision 3 removed TELL-13, TELL-23, TELL-33 and TELL-34 and the SURF-04 deviation. A reviewer who
  did not make the screens must still accept these reasons (TELL-59); until then the owner's approval is the record.
  Independent review: 10.23 (2026-12-12).
- Revision 5 (2026-12-06): static check 0 errors, 0 warnings. Browser audit (`scratchpad/hb/run-main3.cjs`) on 27 views
  in Night and Day, with the start views (reading, read, service missing, other chip, no reply, after update), the
  volume check (run, applied, restored) and Tune after the update; and on the gallery: only the ambient light
  (recorded). Fixed in the review: a code label in words in the mono face (TYPE-05), the "Apply" label too long for
  its button, a source tag on two lines, no visible reason for the disabled Exact switch.
- Known limit: the static checker cannot see that a dialog is a separate layer. (Revision 4 moved the toast into the
  header row, so it no longer covers a control.)

### Revision 9: HighBar audit of the app (2026-12-07)

Three reviewers who did not build the app found 69 findings (`docs/AUDIT.md`, "HighBar audit of the app"). The owner
asked to fix all, with the recommendations. Design changes:

- **Truth.** The spectrum never freezes: no frame for 1 s clears it and the well says "No sound" (Media: "No sound,
  or the app that plays blocks capture"). Every band the head unit did not confirm has a triangle on its chip, and
  one line in the well says how many, with "Send again". Processing values the chip reports (loudness, bass
  enhance, stock speed volume) and the front delays show "Not read" until the chip answers; the delay shows the
  chip's value and "Target" when it differs. "Applied" (volume offset) only after the head unit echoes it.
  Notch and Low cut show "—" for gain; the Low cut slope is "≈24" (inferred). A Low cut below the Speakers high-pass
  gets a caution. The Media "after EQ" spectrum adds the curve the chip runs (dashed line, now labelled "Dashed line:
  what the chip runs").
- **Data safety.** Unsaved Tune edits are kept over a restart and come back as "changed". A failed preset write says
  "Not saved" in the header slot and turns Save on again: Save is the retry (second review: a longer text and a
  second button did not fit next to Linked/Front/Rear at font size 1.25).
- **Second review** (3 new reviewers): band chips never cut the frequency (the gain is a whole number when it has no
  tenth; Notch and Low cut show no gain in the chip); an unconfirmed band keeps its number and adds the triangle, and
  its handle gets a caution ring; at most two cautions in the well, then "and N more"; the update view shows build
  dates; on Presets the chooser has no arrow and no tap; only the selected preset row has a fill.
- **Cabin light** follows the music level from the spectrum frames (attack 0.08, release 0.02 per frame), holds when
  no music plays or the spectrum is off, and holds at 0.6 with reduced motion. This keeps the reason for the
  TELL-01/26 deviation true in the app, not only in the prototype.
- **Bands area.** Band chips carry the band number (not colour alone); during a drag a band keeps its number and
  colour and the list is sorted on release. Two rows of chips and a count line under them ("6 bands: scroll for
  more"; "16 bands: the chip is full" gives the reason Add is off). The band switch says "Band on" / "Band off".
  Fine moved to the end of the value-tile row (it changes those steppers), so Add stays 16 dp away from Delete.
  Steppers are off at their limits. A press shows at once (a flat overlay, 0 ms).
- **Axis labels:** the first starts at the well edge, the last ends at it ("20k" was cut at font size 1.25).
- **Header.** The state words stand apart from the preset name ("changed", "on B"), because a name can hold commas.
  The chooser has a right arrow: it opens Presets. B with nothing on it says "B is empty: load a preset to B in
  Presets" in the header slot instead of jumping to Presets. Back goes to Tune first, then leaves the app.
- **Presets.** One Save (the header). The panel's copy action names the preset in use. An import says "Imported" and
  selects the new preset; a failure says what to do.
- **Speakers.** The key uses the diagram's shapes. Distances are off with "Both seats" ("Used with Driver seat").
- **Processing.** With the HK amp, bass enhance has one gain (front); the rear face is not written. "Full range" for
  the lowest bass-enhance step; "Flat at head-unit volume" for the loudness reference. The volume check says
  "Distortion goes above 3 % after volume N" (an acoustic test cannot say which stage). "Stock effects (surround,
  DTS)" is removed: no command for it is known on this head unit.
- **Auto-tune.** "Head-unit microphone" with a caution (noise reduction, AUDIT D7). The calibration file is named,
  can be removed and is used with the USB microphone only. The result has axes and "Predicted after correction".
- **System.** "Amplifier" label over "Built-in / Factory HK / Other". Head unit tab: found items left, "Control
  paths" right, "Read again". System check failures are cautions with the next step. Passive filter: axes, a key,
  and the Thiele–Small names spelled out.
- **Terms** (COPY-12): "sound chip" (not DSP chip); "preset" for a saved EQ (not tune); "head-unit EQ" for what the
  chip holds; "Automatic" theme; "Read again" (Head unit) and "Check again" (system check).
- **Design review states** (System, Display and driving): "Media capture" adds "No sound"; "Faults" shows Not confirmed, Save
  fails and Check fails.

### Revision 10: HighBar 13.4.2 audit (2026-12-09)

The HighBar 13.4.2 release audit found 248 findings and 43 "test missing" rows
(`highbar-audits/2026-12-09-release.md`). The owner said "fix all". Two change packs change the design
(`design/nightdrive/`, the gallery) and the app in the same way. This revision records each pack decision that changes
a token, a component or a rule, and each record that the audit asked for. Where a record needs a test or a measurement
that was not done, it says "Not done" and why. No result in this revision is invented.

#### 10.1 Changes to tokens, components and rules (packs 1 and 2)

| Change | Value | Rule |
|---|---|---|
| Control edge token | New token `--edge` (app `Pal.edge`): Night oklch(.56 .010 265), Day oklch(.58 .010 265). 1 px on secondary pills, round buttons, the segment track, the switch track (off), the text field; 2 px on the unchecked radio ring. The primary button (accent fill) has no edge. A disabled pill keeps its edge and dims its label | COMP-43, COMP-02, COMP-30, A11Y-09, SURF-12, COL-35 |
| Selected segment | s3 fill and a 1 px `--text-2` border (not a tone step only) | A11Y-09, SURF-12 |
| Selection bar | A selected list row and a selected band chip: `--sel-fill` (the s3 value) and a 4 dp accent bar at the left edge (`--sel-bar`). No full accent ring | COMP-20, COMP-40 |
| Focus ring | Every control and the dialog title (it takes the focus when a dialog opens): 2 dp accent ring at 2 dp offset, outside the control's edge, when focus is visible; never clipped by the control or its scroll area (round 3, 10.20). It is the only full ring | A11Y-03, COMP-40 |
| Switch track | On: a neutral track in `--text-1` with the knob in the page colour, and the word. The accent stays for selection, focus and the one primary button | COL-21, COL-25 |
| Figures | `tnum` only on number styles (values, axis labels, band chips, steppers, counts; class `.num`, app `TextStyle.num()`). Body text and labels keep proportional figures (cv05 cv08 ss03 stay) | TYPE-15, TELL-47 |
| Line height | Copy 1.45, caption 1.35, labels and headings 1.25, values and display sizes 1.15 (`--lh-copy`, `--lh-label`, `--lh-value`). Note style (toggletips, `.note`, status lines `.st`): 15 sp at 1.5 (`--lh-note`; 1.74 with Wider and 1.8 with Widest text spacing) | TYPE-20, TYPE-11 |
| Optical size | Inter `opsz` 32 for 22 sp and larger (heading, sub-value, title, value); the text cut (14) below | TYPE-24 |
| Dialog body | Dialog bodies and instructions in body size 18 and `--text-1` (were caption 15 in `--text-2`) | TYPE-42 |
| Spectrum hue | 200 (cyan-teal), 52° from the accent (252); was 240 | COL-26 |
| Night well | L 0.20, a step above the page, with a 1 px `--sep` edge (round 3, 10.20; was L 0.10, before that 0.12). See 10.4 for the ΔE result | SURF-08, SURF-28 |
| Day s2 | L 0.89 (was 0.905) | SURF-08, SURF-28 |
| Day scrim | Alpha 0.45 (was 0.35) | SURF-14 |
| Night dialog ring | 1 px, white at 12 % (`--dlg-ring`); Day: none (the scrim separates it) | SURF-14, SURF-09 |
| Graph text plates | Graph cautions and "Dashed line: what the chip runs" sit on an opaque well-coloured plate, radius 12 | SURF-24 |
| Icons | Only 20 dp (status marks, caution in tiles) and 24 dp (rail, buttons). "Not checked" is an empty circle (not the minus). System has a chip-outline icon; Processing keeps the sliders | ICON-06, ICON-12 |
| Work-area inset | 24 dp at the left and right of the work area, 12 dp above and below (`--inset-win`). Reason: the frame is only 640 dp high, and the graph needs the height. One padding level only | LAYOUT-07, SPACE-06 |
| Text size | Fixed heights become minimum heights. Labels of pills, segments and rail tiles can wrap to 2 lines. The rail scrolls when it does not fit | A11Y-13, A11Y-14, A11Y-15, LAYOUT-07 |
| Value tile unit | A tile never cuts its unit ("≈24" with "dB/oct" in full; the unit can go under the value) | DATA-45 |
| Header slot | A polite live region (state text only, not figures) | A11Y-19 |
| Undo | The Undo toast has no timer. It stays until the next edit, a preset load, or "Close" (a second, quiet button in the toast). A bank change does not clear a band Undo: it restores into its own bank | A11Y-26, STATE-07, STATE-08 |
| Recently deleted | A deleted preset also goes to "Recently deleted" at the end of the Presets list for the session, each row with "Restore" | A11Y-26, STATE-07 |
| Link lost | Header slot: caution triangle and "Link lost 12 s ago: reconnecting" (the age counts). Chip values show in `--text-3` (held, not current). Every control that writes to the chip is off until the link is back. Save stays on (it writes a file) | DATA-07, STATE-18, DATA-18 |
| Start view | Rows come from the real state: "Head-unit service" with the wait mark and "Connecting", "Sound chip" with "Reading", then "Connected" and "C32107" | DATA-12 |
| Motion setting | System, Display and driving: "Motion" with "System" and "Reduced". Reduced (or Android "Remove animations"): the auto-tune result shows at once, the spectrum redraws at 4 per second, the cabin light holds still | MOT-08, MOT-09, MOT-35 |
| No driving lock | See 10.9 (owner decision 2026-12-13; deviation) | PLAT-30, PLAT-29 |
| Microphone permission | One line before the Android request: "The app asks for the microphone to measure the sound in the car." Refused: inline caution "Microphone not allowed. The app cannot measure." with "Ask again"; after 2 refusals "Open app settings". The Mic spectrum segment does the same | PLAT-26 |
| No request on load | No permission or consent request when a screen opens. Media capture is asked only from "Allow capture", the microphone only from its button or the Mic segment | NAV-26, A11Y-20 |
| Chart names | Each plot has a text name with its content and range ("EQ curve, 6 bands, from −6 to +4.5 dB. Band 1 Bell 55 Hz +4.5 dB, …"). A band handle names its gain ("Band 3, 1.06 kHz, −2 dB"). The level bar has a range value ("40 %, target 55 to 77 %") | A11Y-18, A11Y-30, DATA-32 |
| Level bar | Empty with "—" before the first reading; cleared after "No microphone signal"; the number at its end and "55" and "77" at the marks; a steady dot and "Live" while readings come in | DATA-07, DATA-19, DATA-42, DATA-17 |
| Spectrum | A steady dot and "Live" next to the source while frames come in. Each frame eases to its values (critically damped, about 80 ms). After 1 s with no frame, the last frame fades to `--text-3` in 200 ms and "No sound" shows | DATA-17, MOT-14, MOT-15 |
| Band drag | Keeps the grab offset; starts after the touch slop | MOT-27 |
| Unconfirmed band | A caution-triangle badge on the graph handle (not a coloured ring) | COL-24, COL-21 |
| Speaker marks | Text colours and shapes (no accent, no band colours). Caption under the diagram: "Drawing, not a measurement" | COL-25, DATA-26, DATA-08 |
| Plot lines | At least 2 dp. Day "Measured" line at 3:1 or more | DATA-28 |
| Number formats | A non-breaking space between a number and its unit. One formatter for each quantity: chips "1.06k" and "−1.0", tiles "1.06" "kHz" and "−1.0" "dB"; "16k" only on the axis | DATA-01, DATA-03 |
| Value quality | "Estimate" (passive filter), "Example" (default driver values and speaker names, until the owner changes one), "Entered" (System, This car and Speakers, Distance), "Not read" with its reason ("The head unit has not sent it yet") | DATA-09, DATA-10, DATA-13, DATA-41, TELL-12, COPY-10 |
| Auto-tune review | "Predicted error after"; under it "8 bands at most, boost at most +3 dB, scored 60 Hz to 12 kHz". Step 1 says first "5 positions, about 4 minutes. A USB measurement microphone is best."; the target curve has the default Reference. The next position waits for "Measure position 4" (no timer). Stop keeps the measured positions; Start continues | DATA-16, A11Y-32, STATE-39, STATE-05 |
| Name dialog | The primary button stays on. Empty name: inline caution "Name: 1 to 40 characters" under the field; at 40 characters "40 of 40 characters". No autocorrect, capital first letter, the Done key presses the primary. The visible label "Name" is the field label (no content description) | COMP-25, COMP-08, COPY-08, COMP-49, A11Y-30 |
| Exact values | A tap on a value in a value tile opens "Enter frequency" / "Enter gain" / "Enter Q" (number field, range under it, "Cancel", "Set") | COMP-27 |
| Filter type | A type change keeps Q and gain; Q changes only when it is outside the new type's range | COMP-59 |
| Off controls | An off control whose reason is not visible gets the reason under its label (caption, `--text-3`) | COMP-06 |
| Groups and dialogs | Radio groups are one selectable group named by their heading; tab rows are a tab list; focus stays in a dialog and goes back to its opener | COMP-30, A11Y-21, A11Y-22, COMP-09 |
| Section titles | Headings for TalkBack ("Microphone", "Target curve", "Control paths", "N presets") | A11Y-16 |
| Failure text | Each failure says the cause and the next step (for example "Not saved: tap Save to try again"). No guessed causes | COPY-07, TELL-46 |
| Own Stop | No caution after the owner's own Stop: "Stopped after 3 of 8 checks" as a plain note, button "Check again" | CALM-03 |
| Dialog bodies | Consequence first; the volume check names the volume it sets back | STATE-46, COPY-60 |
| Apply offset | Two actions: "Apply offset 70 %", then "Tap again to apply 70 %" for 5 s. The before values are stored with the date, so Restore stays after a restart ("Restore offset 78 % from 9 Dec") | STATE-51 |
| Choice pair | The start view "updated" shows "Keep the head-unit EQ" (with "Recommended" under it) and "Load “X”" in the same secondary style | ETHIC-04, STATE-29 |
| Status slots | Status lines in Presets and Auto-tune have a reserved slot (no push-down) | LAYOUT-08, STATE-26 |
| Each name once | Presets shows the active name once in the list tag "In use" and once in the header. Volume chain drops "4 volumes" | LAYOUT-13, TELL-48 |
| Long preset name | Wraps to 2 lines in the chooser; at 3 lines it takes the caption size (changed on 2026-12-13: it was cut in the middle); the full name is in the Presets detail | LAYOUT-06 |
| Theme tile | The rail theme tile switches Night and Day in one tap. "Automatic" is in System, Display and driving | NAV-07, PLAT-31 |
| Delete preset | Always shown; off for read-only and in-use presets, with the reason under it | NAV-43 |
| Palette roles | App palette fields have role comments; band colours are not used for speakers | COL-01, COL-03 |

Kept, no change (reason): NAV-05, Back goes to Tune first (owner decision, 2026-12-09). PLAT-21, no visible title in
the header (design brief: the rail names the screen; the heading is for TalkBack). TELL-65 and TELL-87, the Night
drive look (owner choice of 2026-12-06; the domain reasons are in 10.16). A11Y-29 and A11Y-12 need the head unit
(10.17).

#### 10.2 Colour table (COL-39, COL-31, COL-01, COL-03)

Regenerated on 2026-12-12 (revision 11) from `design/nightdrive/style.css`. The app reads the same values from
`app/.../ui/TokensGen.kt`, which `python3 design/tokens-to-kotlin.py` writes from the style sheet (COL-11); Theme.kt has
no hand-typed colour left except the Contrast "More" edges. The ratios come from `python3 design/check-colours.py`
(OKLCH to sRGB, gamut clipped; WCAG 2 ratio; APCA 0.0.98G Lc as a magnitude; translucent tokens composited on the page).
They are calculated, not measured on the panel. "Page" is `--bg`; "s2" is the control fill. Neutral hue 265 for every
neutral token (COL-07); peak chroma 0.010; Night page C 0.004 (COL-08).

Neutral lean: hue 265°, peak chroma 0.010

**Neutrals against pure grey (COL-40, builder check).** The neutrals have hue 265° and chroma up to 0.010 (the page 0.004). Pure grey has chroma 0. Effect: the neutrals lean a little to blue, as the cool backlight of a head-unit panel does, and the Night page reads as a dimmed dash, not as flat grey. The lean has the hue of the accent family (252), so the accent looks like part of the page. The chroma stays under the limit of COL-32 (0.020), so no neutral shows as a colour. Status: a check by the builder from the token values; no people compared the two on the panel (not done).

| Token | Role | Surface | Night OKLCH | Night: WCAG on page (on s2) | Day OKLCH | Day: WCAG on page (on s2) | APCA Lc on page N / D | Reason (COL-31) |
|---|---|---|---|---|---|---|---|---|
| `--bg` | Page | Page | .15 .004 265 | 1.00 (the base) | .95 .004 265 | 1.00 (the base) | 0 / 0 | Night: dark band of COL-08 for a dimmed dash; Day: 10.3 (COL-47) |
| `--s1` | Car-diagram cabin fill, inside the well (no level of its own, 10.4) | Page | .215 .008 265 / .92 | 1.11 | .995 .002 265 / .94 | 1.13 | 0 / 0 | One tone step over the page (SURF-08) |
| `--s2` | Control fill; dialog | Page | .27 .009 265 | 1.31 | .89 .006 265 | 1.20 | 0 / 9 | Controls read as a step from the page; the edge gives 3:1 |
| `--s3` `--sel-fill` `--float` `--diag-part` | Four roles with one value (COL-01): s3 is the base step; `--sel-fill` is the selected segment, tab, step, band chip, preset row, current measuring position and open chooser; `--float` is the menu, toggletip and header message; `--diag-part` is the car drawing trim and seats | Page | .33 .010 265 | 1.61 | .985 .002 265 | 1.11 | 0 / 0 | One step above s2 for "selected" and "in front". Each role has its own token, so a role can change its value alone. Hover and pressed on them: `--hv-3` and `--pr-3` |
| `--well` | Plot and diagram ground | Page | .20 .008 265 | 1.09 | .985 .002 265 | 1.11 | 0 / 0 | Both themes: a 1 px `--sep` edge (SURF-08, SURF-28); Night: one step above the page; Day: white plot paper (10.4) |
| `--edge` | Outline of a control | Page (s2) | .56 .010 265 | 4.23 (3.24) | .58 .010 265 | 3.70 (3.08) | 29 / 60 | Non-text 3:1 on page and s2 (WCAG 1.4.11) |
| `--trk` | Switch track, off (with `--edge`) | Page | .40 .010 265 | 2.14 | .74 .008 265 | 1.99 | 11 / 36 | The edge gives the 3:1 boundary; the knob gives the state (knob on track 8.20 / 2.31) |
| `--knob` | Switch knob | Page | .96 .003 265 | 17.51 | 1 0 0 | 1.16 | 99 / 9 | Lightest step; the knob has the 1 px `--dlg-ring` and a shadow in both themes (floating) |
| `--sep` | Hairline between regions | Page | .96 .004 265 / .10 | 2.65 | .2 .01 265 / .10 | 1.10 | 16 / 0 | Quiet split; not a control boundary |
| `--scrim` | Behind a dialog. Not text: the cells are the page under the scrim against the page | Page | .08 .01 265 / .50 | 1.03 | .3 .01 265 / .45 | 1.70 | 0 / 28 | Dims the page under a dialog. Night alpha .50 is inside SURF-14 (.30 to .50) since 2026-12-13 (was .62) |
| `--grid` | Plot grid | Well | .27 .010 265 | 1.20 on well | .92 .005 265 | 1.21 on well | 0 / 10 | Faint reference lines; data stays in front |
| `--grid-zero` | 0 dB line | Well | .38 .010 265 | 1.81 on well | .70 .008 265 | 2.56 on well | 8 / 49 | One stronger reference line |
| `--text-1` | Values, labels, the sum curve | Page (s2) | .94 .003 265 | 16.50 (12.64) | .18 .004 265 | 16.25 (13.52) | 95 / 95 | Text at the top of the ramp (L 0.90–0.95, COL-36) |
| `--text-2` | Secondary text | Page (s2) | .845 .005 265 | 12.24 (9.38) | .36 .008 265 | 9.39 (7.81) | 75 / 85 | ≥ 4.5:1 on every surface. Night was .80 (APCA Lc 67): raised on 2026-12-13 (COL-18) |
| `--text-3` | Captions, units, held values | Page (s2) | .765 .006 265 | 9.32 (7.14) | .46 .008 265 | 6.16 (5.12) | 61 / 75 | ≥ 4.5:1 on every surface (on s3: 5.79 / 6.83). Night was .72 (APCA Lc 53): raised on 2026-12-13 (COL-18) |
| `--accent` | Selection bar, focus ring, accent lines | Page (s2) | .70 .15 252 | 7.37 (5.65) | .55 .181 255 | 4.26 (3.55) | 50 / 63 | Blue: the one hue that has no warning meaning in car telltales (ISO 2575: red, amber, green carry status) |
| `--accent-fill` | The one primary button; the current rail tile | Page | .54 .184 256 | 3.81 | .52 .177 256; P3 screens .52 .20 256 | 4.85 | 27 / 67 | Fill at 3:1 on the page; on-accent text on it 5.02 / 5.46 |
| `--on-accent` | Text on the accent fill | Accent fill | .99 .002 265 | 5.02 on fill | .99 .002 265 | 5.46 on fill | 78 / 80 on fill | ≥ 4.5:1 on the fill |
| `--hv-0` `--pr-0` | Hover and pressed of a control on the page (COL-05) | Page | .215 .008 265; .27 .009 265 | 1.12; 1.31 | .91 .005 265; .87 .006 265 | 1.13; 1.28 | 0; 0 / 0; 13 | The next and the following step of the ramp, not a text overlay |
| `--hv-2` `--pr-2` | Hover and pressed of a control on s2 | Page | .33 .010 265; .38 .010 265 | 1.61; 1.96 | .86 .006 265; .82 .007 265 | 1.32; 1.51 | 0; 9 / 15; 22 | The same rule, one step up |
| `--hv-3` `--pr-3` | Hover and pressed of an item on the s3 value (selected, menu, toggletip, header message) | Page | .38 .010 265; .43 .010 265 | 1.96; 2.43 | .995 .001 265; 1.0 0 265 | 1.14; 1.16 | 9; 14 / 8; 9 | The same rule, on s3. Since 2026-12-13 the float fill uses these two, because hv-2 and pr-2 were the same tone as s3 and showed no change. Day: the steps are small (ΔL .01 and .015) because white ends the ramp, and the press keeps its second cue, a 1 dp shift (COMP-40) |
| `--a-hv` `--a-pr` | Hover and pressed of the primary fill | Page | .50 .170 256; .46 .155 256 | on-accent 5.94; 7.04 | .48 .164 256; .44 .15 256 | on-accent 6.47; 7.67 | 83; 87 / 85; 89 (on-accent text on the fill) | Darker than rest: more contrast with the text (COMP-40) |
| `--caution` | Triangle mark, always with a word | Page | .80 .13 72 | 10.33 | .58 .13 62 | 3.84 (3.20 on the control fill s2) | 66 / 61 | Amber: car telltale convention (ISO 2575); mark only, the word is in `--text-1`. Hue 72 (Night) and 62 (Day) are 28° and 38° from band 2 (was 80 in both themes). Day lightness is held by the 3:1 of the mark on s2 |
| `--danger` | Octagon mark, always with a word | Page | .70 .18 25 | 6.79 | .54 .19 25 | 4.82 | 47 / 66 | Red: car telltale convention (ISO 2575) |
| `--dlg-ring` | The 1 px edge of a floating layer: dialog, menu, toggletip, header message, switch knob | Page | .96 .004 265 / .12 | 2.98 | .2 .01 265 / .16 | 1.18 | 19 / 8 | Night: a ring and a tone step (SURF-09). Day (since 2026-12-13, was none): the ring is one of three cues with the tone step of s3 over the page (ΔE 2.48) and the shadow (SURF-28, SURF-08) |
| `--spec-top`, `--spec-bottom`, `--spec-edge` | Live spectrum fill (top, bottom) and line | Page | .72 .11 200 / .70, / .02; .86 .09 200 | edge 13.28 | .60 .10 200 / .45, / .02; .46 .078 200 | edge 5.93 | 81 / 73 (edge) | Hue 200: 52° from the accent, so live data is not read as a selection (COL-26). The fill has a middle stop mixed in OKLab (COL-10) |
| `--amb-1`, `--amb-2`, `--amb-3` | Cabin ambient light. Not text: the cells are the light over the page, against the page | Page | .62 .17 255 / .32; .58 .15 305 / .16; .60 .10 200 / .10 | 2.39; 1.53; 1.42 | .80 .10 250 / .35; .85 .08 310 / .25; .86 .07 200 / .20 | 1.15; 1.08; 1.05 | 14; 0; 0 / 0; 0; 0 | Car ambient lighting (OEM cabin light, 2015 to now); owner deviation TELL-01/26. Text never sits on the raw light: it sits on the page, a plate or a control |
| `--qr-light` `--qr-dark` | QR code ground and modules (COL-37). Not text: the cells are the modules on the ground | QR ground | .88 .004 265; .15 .004 265 | 13.70 | 1 0 0; .15 .004 265 | 19.67 | 83 / 106 | The ground is softer than the Night page light so the code does not glare; both themes keep a scan contrast of 13:1 or more. The modules are the same in both themes |
| `--b1` to `--b8` | EQ band identity only (with the band number) | Page | .76 .14 350; .90 .14 100; .66 .15 140; .78 .12 175; .70 .11 212; .68 .15 295; .79 .14 322; .80 .09 50 | 8.58; 14.71; 6.68; 10.36; 7.65; 6.49; 9.61; 10.27 | .52 .17 350; .55 .105 100; .39 .11 140; .50 .09 180; .47 .08 212; .46 .17 295; .55 .17 322; .50 .09 50 | 5.24; 4.17; 7.95; 4.94; 5.71; 6.67; 4.59; 5.36 | 45–87 / 63–81 | Pro-audio EQ convention: one colour per band; never status (status has a shape and a word). Values of 2026-12-13 (COL-26, COL-28) |
| `--on-band` | Number on a band chip | Page | .15 .004 265 | 6.49–14.71 on the bands | .99 .002 265 | 4.68–8.94 on the bands | 47–87 / 77–93 on the bands | ≥ 4.5:1 on each band colour |

Changes in revision 11 against the table of revision 10: Night `--text-1` .94 (the old table said .96; the code had .94);
every neutral has hue 265 (the app had 275 on `--s1`; `--on-accent`, `--on-band`, `--sep`, `--dlg-ring`, `--inset` and
the shadows had no hue); Day page L .95. `--inset` (an inner shadow) is defined and not used in a rule.

**Changes of 2026-12-13 (revision 12; owner decision, COL-18, COL-26, COL-28, SURF-14, SURF-28).** The table above has
the new values. Night `--text-2` .80 to .845 and `--text-3` .72 to .765 (APCA Lc on the page 67 to 75 and 53 to 61). The
band colours (Night: b2 .90 .14 100, b3 .66 .15 140, b5 .70 .11 212, b6 .68 .15 295, b7 .79 .14 322; Day: b2 .55 .105
100, b3 .39 .11 140, b5 .47 .08 212, b6 .46 .17 295, b7 .55 .17 322). `--caution` Night .80 .13 72, Day .58 .13 62.
Night `--scrim` alpha .62 to .50. Day `--dlg-ring` from none to .2 .01 265 / .16. New tokens `--sel-fill`, `--float`,
`--diag-part` (each with the s3 value), `--qr-light` and `--qr-dark`. The hover and pressed fill of the float layer is
`--hv-3` and `--pr-3`. `design/check-colours.py` and `python3 design/tokens-to-kotlin.py --check` read the same style
sheet.

Gamut (COL-34, HighBar 17): every token is inside sRGB at its L and hue (`python3 design/tokens-to-kotlin.py --check`).
Day `--accent`, `--accent-fill`, `--caution` and `--spec-edge` keep their L and hue, with the chroma lowered to the sRGB
edge. P3 adds 10 % or more chroma only to Day `--accent-fill` (13 %), so only that token has a P3 value, in
`@media (color-gamut: p3)`. The generated Kotlin file holds the sRGB value of that token.

**Band hues and distances (DATA-28, revision 12).** The hues are 350, 100, 140, 175, 212, 295, 322, 50 (Day: 350, 100,
140, 180, 212, 295, 322, 50). Minimum distances, in degrees of hue, from `design/check-colours.py`:

| Pair | Night | Day | Limit (DATA-28, CSW example) |
|---|---|---|---|
| Band to danger (25) | band 1 at 35, band 8 at 25; the others at 63 or more | band 1 at 35, band 8 at 25; the others at 63 or more | 13 or more |
| Band to caution (72 Night, 62 Day) | band 8 at 22, band 2 at 28; the others at 68 or more | **band 8 at 12**, band 2 at 38; the others at 72 or more | no limit in the rule; kept at 20 or more |
| Band to accent (252 Night, 255 Day) | band 5 at 40, band 6 at 43 | band 6 at 40, band 5 at 43 | 22 or more |
| Band to band | 27 (bands 6 and 7), 28 (bands 1 and 7), then 35 | 27 (bands 6 and 7), 28 (bands 1 and 7), then 32 | 24 or more |
| Chroma of a band | 0.09 to 0.15: **bands 5 and 8 are under 0.12** | 0.08 to 0.17: **bands 2, 3, 4, 5 and 8 are under 0.12** | 0.12 or more |

Limits that are not met: Day band 8 is 12° from Day caution (the app's own limit is 20°), and the chroma of some bands is under
0.12 (Day bands 2 to 5 are at the sRGB edge for their lightness; band 8 is a pale orange in both themes). Night band 2
has L .90, above the 0.86 that the script reports for Night bands. Reason to keep them: a band always shows its number
and sits at its place on the curve, and caution always has a triangle and a word, so hue is not the only cue (COL-24).
The accent marks a selection with a bar or a ring (a shape). Each band and each status mark has at least 3:1 on the
well in both themes (non-text, DATA-28): the lowest is Day `--caution` at 4.26:1 and, in Night, band 6 at 5.97:1.

**Colour-vision check (COL-28, revision 12).** `python3 design/check-colours.py` takes the 8 band colours, `--caution`
and `--danger` (10 colours, 45 pairs) in each theme. For each pair it calculates the contrast and ΔE_OK (100 × the OKLab
distance) under normal vision and under Machado (2009) protan, deutan and tritan simulation (severity 1.0, linear RGB).
The rule asks for ΔE_OK of 10 or more for status colours and for series 1 to 4. Result (calculated, not measured):

| Theme | Vision | Smallest ΔE_OK (pair) | Pairs under 10 (of 45) |
|---|---|---|---|
| Night | normal | 5.7 (band 8, caution) | 2 |
| Night | protan | 3.1 (bands 1, 5) | 9 |
| Night | deutan | 2.0 (bands 1, 4) | 12 |
| Night | tritan | 1.1 (band 8, caution) | 9 |
| Day | normal | 5.6 (bands 4, 5) | 5 |
| Day | protan | 0.6 (band 2, caution) | 15 |
| Day | deutan | 0.8 (band 2, danger) | 13 |
| Day | tritan | 3.0 (bands 4, 5) | 14 |

**COL-28 is not met.** The rule covers bands 1 to 4, caution and danger (15 pairs). In Night, 5 of the 15 pairs are
under 10 in at least one of the four visions (before the change: 7); in Day, 9 of 15 (before: 10). Night: band 3 with
caution (protan 7.8) and with danger (protan 9.5, deutan 5.1), bands 1 and 4 (deutan 2.0), band 2 with caution (deutan
9.9), band 1 with caution (tritan 5.6). Day: band 2 with caution (normal 8.6, protan 0.6, deutan 3.8), band 2 with
danger (deutan 0.8), caution with danger (deutan 4.3), and 6 more pairs. Band 2 and band 3 now differ in lightness (Night
.90 and .66, Day .55 and .39): their ΔE_OK is 24 (normal), 18 (protan) and 23 (deutan) in Night, and 17.6, 13.4 and
16.8 in Day. Day band 2 and caution stay close (8.6 normal) because the caution mark must keep 3:1 on s2, and that
limits its lightness. The contrast of lightness between two of the 10 colours is at most 2.27:1 (Night) and 2.07:1 (Day),
so lightness alone does not separate every pair. What keeps the data readable: a band always carries its number (chip,
handle and axis), and status always carries a triangle or an octagon and a word, so colour is never the only cue
(COL-24). Owner decision 2026-12-13: change the colours; this is the result, and the pairs above remain a known
deviation. There is no test in `app/src/test` for this check yet.

The full list of pairs under 10 and the all-pairs contrast are the output of the script (`--short` prints the summary).

Hue distances from the accent (252) (COL-26): spectrum 200: 52°; band 5 (212): 40°; band 6 (295): 43°; band 7 (322):
70°; band 4 (175): 77°; caution (72): 180°; danger (25): 133°. Bands 5 and 6 are 40° or more from the accent (Day
accent 255: 43° and 40°). They mark a band with its number, and the accent marks a selection with a bar or a ring (a
shape).

**Dynamic colour (PLAT-22):** off. Every colour role comes from these tokens. Reason: colour carries status (caution,
danger) and band identity; a wallpaper colour would change them. This is a deliberate departure from the Android
default.

#### 10.3 Page background (COL-48, COL-47, COL-29)

| Step | Answer |
|---|---|
| 1. Where and when | A car, parked, 60 cm from a 9" head unit; often at night with the dash lights on, also in sun. Long sessions with a measurement microphone; short glances while driving. Content: data (the curve, values, a live spectrum) |
| 2. System scheme | "Automatic" follows the head-unit lights (the car's own day/night signal). The rail tile switches Night and Day in one tap |
| 3. Page values from the table | Row "Night use, cars": dark page in the COL-08 band (L 0.14–0.21), C ≤ 0.004: Night L 0.15, C 0.004. Light page: row "Data, tools", L 0.95–1.00: Day L 0.95 (revision 11: raised to the COL-47 band, step 4) |
| 4. White or off-white | Day off-white L 0.95 (was 0.94, which was 0.01 under COL-47 and was a deviation that the owner did not confirm; the fix of 2026-12-12 raises it), C 0.004, hue 265 (no CAT16 test: C ≤ 0.004). Reason (contrast, COL-31): there are no card fills, so the white wells, selected fill and round buttons (L 0.985) are separated from the page by tone only. ΔE2000 (1 % flare, `design/check-colours.py`) from the page to the white well: 2.48 at L 0.95 (3.15 at the old L 0.94). Text-1 on the page: 16.25:1. **Closed (SURF-08):** the Day well has a 1 px `--sep` edge (`style.css` sets it on `.well` in both themes). SURF-08 asks 2.0 with a line, and 2.48 passes (10.4) |
| 5. Behind text | No texture or image behind text. The cabin ambient light (a gradient behind the page) and the spectrum fill are owner deviations (TELL-01, TELL-26); text in the graph sits on a plate (SURF-24) |
| 6. Tests | Page L and C per theme (COL-07, COL-08, COL-47): `design/tokens-to-kotlin.py` writes the app values from the style sheet (COL-11); a test in `app/src/test` that cites COL-07, COL-08, COL-11 and COL-47 is not in this file's scope. CAT16: not needed. Live scheme switch: not tested. Idle CPU of the ambient light (PLAT-39): not measured. Text over media (SURF-24): plates in the design and the app. `dynamic-range-limit`: web only, not applicable |

**Room check (COL-29): Not checked.** It needs the head unit in the car, in sun and at night (13–62 lx). Not done in
this revision.

#### 10.4 Layer plan (SURF-34)

ΔE2000 with 1 % flare, calculated from the tokens with `python3 design/check-colours.py` on 2026-12-13 (not measured on the panel). The plan has 4 tone levels (page, well, s2, s3) plus the overlay. `--s1` is not a level of its own: in the design it is only the fill of the car-diagram cabin (`.cab`, `.car-int`), which sits inside the diagram well, so it shares the well level. The app maps `layer` to `--s1`; the app must use it only inside a well.

| Level | Night token | Night cue | Night ΔE to the page | Day token | Day cue | Day ΔE to the page |
|---|---|---|---|---|---|---|
| Base: page | `--bg` L .15 | Tone (the base) | — | `--bg` L .95 | Tone (the base) | — |
| Well, with the cabin fill `--s1` inside it | `--well` L .20; `--s1` L .225 / .92 (10.43; was .215) | Tone, 1 px `--sep` edge, grid, plot | 2.16 (3.16 without flare); with the edge it passes the 2.0 line limit; `--s1` 3.12 | `--well` L .985; `--s1` L .995 / .94 | Tone, 1 px `--sep` edge, grid | 2.48 (2.51 without flare); `--s1` 2.95 |
| s2: controls | `--s2` L .27 | Tone and `--edge` | 5.85 | `--s2` L .89 | Tone and `--edge` | 4.33 |
| s3: `--sel-fill`, `--float`, `--diag-part` | `--s3` L .33 | Tone (+ selection bar); ring and shadow for the floating roles | 9.83 (4.04 to s2) | `--s3` L .985 | Tone, `--dlg-ring` and shadow for the floating roles (SURF-28) | 2.48 (6.79 to s2) |
| Overlay: dialog | `--s2` over `--scrim` .50 | Ring (white 12 %) and `--shadow-2` | Dialog over the dimmed page: ΔL* 13.6 | `--s2` over `--scrim` .45 | Ring (ink 16 %) and `--shadow-2` | Dialog over the dimmed page: ΔL* 12.2 |

The Night well cannot reach ΔE 2.0 below the page L 0.15 (L 0.10 gave 1.11, and even black gives 1.69). Owner
decision 2026-12-09 (10.19): the well is a step above the page, L 0.20 C 0.008, with a 1 px `--sep` hairline on every
well (Tune graph, Speakers diagram, Auto-tune measure and review, passive filter; the preset thumbnails have no well).
ΔE2000 2.17 with 1 % flare, 3.21 without; SURF-08 asks 2.0 with a line, so it passes; SURF-28 (ring and tone step in a
dark theme) is met. The well sits between the page (.15) and s2 (.27), so controls on the page still read above it.
Day: L .985 with the same 1 px `--sep` edge (2.48 at page L .95, which passes the 2.0 limit with a line).

Revision 12 (2026-12-13): the Day ΔE cells above are calculated again with the page at L .95 and the new colours. The Day
well (L .985), s1 and s3 are separated from the page by tone only, and 2.48 is under the 3.0 that SURF-08 asks without
a line. The Day well has a 1 px `--sep` edge, as in Night, so the 2.0 limit applies and passes. The Day floating roles
(`--float` on s3) gained the 1 px `--dlg-ring`, so a menu, toggletip and header message have a ring, a tone step and a
shadow (SURF-28).

##### Translucent layers (SURF-34)

| Layer | Job (what stays visible behind it) | Alpha | Blur | Share of the viewport area | Fallback |
|---|---|---|---|---|---|
| `--s1` | The cabin light behind the car diagram | .92 / .94 | 0 | under 10 % (car cabin) | Solid s1 |
| Scrim | The page, dimmed, so the place stays known | .50 / .45 (SURF-14: .30 to .50; Night was .62 until 2026-12-13) | 0 | 100 % while a dialog is open | Solid scrim |
| Cabin ambient light | Behind the page, follows the music level | .10–.35 per layer | 0 (radial gradients) | 100 % (behind content) | Holds still with reduced motion and with no music; idle CPU not measured |
| Spectrum fill | In the well under the curve | .70 to .02 | 0 | the graph well only | Line only when "Off" |

##### Radii (SURF-03)

12 (band chips, value tiles, preset rows, text field, plates), 18 (wells, the car diagram, the
rail tile), 24 (buttons, segments, steppers, toast: a capsule at 48 dp height), 28 (dialog and the segment track: 24
segments inside it with 4 dp padding, SURF-21; the field in a dialog has radius 4 = 28 − 24, token `--r-field`), round (round buttons,
switch knob, radio). The role limits of SURF-03 are smaller (chips and tiles 4–8, panels 6–12, dialogs 8–16). The
capsule on 48 dp touch controls is allowed by SURF-03 for touch layouts. The larger chip, well and dialog radii are a
deviation, owner choice of 2026-12-06 (the brief). Domain reason: car-OEM touch screens of 2018 to now use large
radii on touch keys and panels; the radii are concentric with their padding (SURF-21). Owner to confirm.

Revision 11, deviations of radius (owner decision 2026-12-12: fix with the agent's recommendations):
- **COMP-32, band chip:** the chip has radius 12 (r1) and a 1 px `--edge` border; fill only on the selected chip. The rule
  asks for 8. The radius set has no 8, and a chip is a touch key, as the other 12-radius items are. No new radius.
- **SURF-21, dialog buttons:** a dialog has radius 28 and padding 24. Concentric corners would give its buttons a radius
  of 4. The buttons are full-radius capsules (24 at 48 dp height), and a pill button in a dialog is not a nested surface:
  it floats on the dialog fill with 24 dp around it. The rule applies to nested panes and wells, not to a control in a
  footer row. Segments in their track stay concentric (24 inside 28 with 4 dp padding).

#### 10.5 Type (TYPE-25, TYPE-01, TYPE-15, TYPE-20, TYPE-24)

Measured from the shipped file `app/src/main/res/font/inter.ttf` with fontTools, 2026-12-09. The design loads a WOFF2
of the same family; it was not measured separately.

| Property | Inter 4.1 |
|---|---|
| File | Inter Variable, version 4.001 (git `9221beed3`), one variable TTF, 2048 units per em |
| x-height per em | 0.546 |
| Cap height per em | 0.728 |
| Line box per em | 1.21 (ascender 1984 + descender 494, line gap 0; typo metrics used) |
| Characters per `1ch` | 1.29 (mean lowercase advance 0.489 em; "0" advance 0.631 em) |
| Axes | `wght` 100–900 (default 400); `opsz` 14–32 (default 14) |
| Weights used | 450, 560, 700 (`--fw-normal`, `--fw-medium`, `--fw-strong`) |
| Features | `tnum`: yes, used only on numbers. `zero`: yes, not used. `case`: yes, not used. Used everywhere: `cv05` (l with a tail), `cv08` (I with serifs), `ss03` (round quotes and commas). Default figures are proportional ("0" 1292 units, "1" 833 units) |
| Scripts | Latin (with Latin Extended and Vietnamese), Greek, Cyrillic; 2,852 mapped characters. The app text is English |
| Licence | SIL Open Font License 1.1 |

Type roles, revision 11 (replaces the table of revision 10; TYPE-11, TYPE-13, TYPE-16, TYPE-20, TYPE-31, TYPE-33).
Five sizes: 15, 18, 22, 28 and 40.

| Role | Size (sp) | Weight | Line height | Tracking (em) | Optical size | Figures | Use |
|---|---|---|---|---|---|---|---|
| Caption `T.cap` | 15 | 450 / 560 | 20 sp (1.33); 22 sp (1.47) for more than one line | 0 | 14 | proportional; `tnum` on numbers | Units, captions, reasons, axis labels |
| Body `T.body` | 18 | 450 / 560 | 26 sp (1.44) | 0 | 14 | proportional; `tnum` on numbers | Sentences: dialog bodies, instructions, status lines that carry an instruction (TYPE-42) |
| Label `T.label` | 18 | 450 / 560 | 22.5 sp (1.25) | 0 | 14 | proportional; `tnum` on numbers | One-line labels: rows, controls, rail names |
| Heading `T.head` | 22 | 700 | 28 sp (1.27) | 0 | 32 | `tnum` on counts | Section and band titles; the start view title (TYPE-16) |
| Sub-value `T.sub` | 28 | 700 | 36 sp (1.29) | −0.02 | 32 | `tnum` | Value tiles, the preset name in the driving panel |
| Value `T.value` | 40 | 700 | 46 sp (1.15) | −0.03 | 32 | `tnum` | Values read without error (TYPE-36) |

**Heading weight 700 (TELL-81).** The heading `T.head` (22 sp) has weight 700 and the labels have 560. Reason: glance distance in the car. The driver reads the screen at arm's length in a moving car, and a heading must separate from the 560 labels under it at that distance. A step of 140 weight units gives the separation; the size step alone (18 to 22 sp, ratio 1.22) is not enough on a 9" panel (TYPE-33). Only the heading, the sub-value and the value have 700; body text and labels have 450 and 560, so 700 is not a default for every headline.

There is no `T.title` (36 sp) any more: after TYPE-16 nothing used it for a data number, and sizes 36 and 40 were
1.11 apart (TYPE-33). `T.title` stays in the code as `@Deprecated` until the last call is gone; the design has no
`--fs-title`. The one display size is 40. Sizes in the design are rem (root 16 px): 0.9375, 1.125, 1.375, 1.75 and
2.5 rem, times `--fsk` (TYPE-31). Every `T` style sets `fontSynthesis = None` (TYPE-10; the design sets `font-synthesis:
none`): the face has the weights, so the system makes no fake bold or italic.

A unit next to a value changes size only: it keeps the weight and the colour of its value (TYPE-13; the app's
`ValueUnit`, the design's `.u`). A label above a value changes size and colour (two attributes).

Line height: 1.44 for sentences, 1.25 for one-line labels (`T.label`), 1.29 for the sub-value, 1.15 for the value
(TYPE-11, TYPE-20). Optical size 32 for 22 sp and larger (TYPE-24).

**Tracking source (TYPE-18).** Inter ships a tracking curve for its optical-size cut: the dynamic-metrics formula that
the maker publishes, `tracking(size) = a + b × e^(c × size)` in em with a = −0.0223, b = 0.185, c = −0.1745. The
coefficients are copied from the maker's published formula; they are not read from the font file in this repository,
and a check against that file is not done. The formula gives −0.009 em at 15, −0.014 at 18, −0.018 at 22, −0.021 at 28
and −0.022 at 40. The app rounds each token to one value: 0 at 15, 18 and 22 (the formula is within 0.02 em of 0 there), −0.02 at 28 and −0.03 at 40. Every value is inside the bounds of TYPE-18 (−0.03 to +0.05 em at 16 px and below,
−0.04 to +0.02 at 17 to 32 px, −0.06 to +0.02 above 32 px). Text spacing (A11Y-35, 10.22) adds `--tr-add` to each of these values and `--ws-add` to the word spacing: Wider +0.06 em and +0.08 em, Widest +0.12 em and +0.16 em (Widest is the WCAG 1.4.12 level; line height 2.0 is not reached, because fixed 48 dp rows and the 157 dp bands area would cut two-line labels). Since 2026-12-13 the tracking tokens are `--tr-head` 0 em (it was −0.02 em in the CSS, which did not match this table), `--tr-sub` −0.02 em and `--tr-value` −0.03 em; the value tile of the volume check was −0.03 em and is now −0.02 em (sub-value).

**Fallback face (TYPE-28).** The design declares `@font-face "Inter fallback"` with the local face Arial, Roboto or Helvetica and the metrics of Inter: `size-adjust` 107.1 %, `ascent-override` 90.5 %, `descent-override` 22.6 %, `line-gap-override` 0 %. The stack is `"Inter", "Inter fallback", sans-serif`, so nothing moves when Inter arrives. The app ships Inter and needs no fallback face.

**No monospace face (TYPE-35).** The app and the design use one face, Inter. Numbers use `tnum`. The gallery had a
`.code` class with `ui-monospace`; revision 11 removes it (the gallery rows use `.rsub`).

**Face reason (TYPE-01; replaces "closest open face to SF Pro").** Measured properties, for text read at a glance at
60 cm in a car: (1) `cv05` and `cv08` give l, I and 1 three different shapes; (2) "0" (0.631 em) is narrower than "O"
(0.765 em); (3) `tnum` keeps a value still while it changes on a stepper; (4) the `opsz` axis gives a display cut for
the 40 sp values; (5) a large x-height (0.546) for the 15 sp captions. **Comparison (TYPE-01, revision 11): not
measured.** The repository holds the font file of Inter only (`app/src/main/res/font/inter.ttf`). The files of B612,
Atkinson Hyperlegible Next and Roboto Flex are not in the repository, and this revision did not fetch them, so no
number for them is written here (1/l/I, 0/O and the `tnum` width of those faces are open). The one-second personality
test (PROC-13): Not done (it needs people).

#### 10.6 Icons and illustration (ICON-14, ICON-03, ICON-06, ICON-23, TELL-35, TELL-91)

**Icon set.** Own stroke icons, drawn in the design as inline SVG and in the app as `ImageVector` (`Ic` in
`Components.kt`), the same paths. Grid 24 dp. Stroke **2 px at 24 dp** (this is the code value; it replaces the 1.75
px of section 4.5), round caps and joins, `currentColor`, always with a word or a content description. Sizes: 24 dp
(buttons), 20 dp (status marks, the caution mark in tiles and lines; the 24 dp drawing at 20 dp, stroke 1.67 dp, beside
caption text) and, since revision 11, the **rail icon at 20 dp with a 1.75 stroke** (ICON-03: a 24 dp icon sits only
beside a 16 sp medium label or larger; the rail label is 15 sp). No other sizes. Corners (ICON-02): the chip body, the
trash body, the triangle and the octagon have a 2 px corner radius (arcs in the path; 2.4 units on the 24 grid, 2 px at
the 20 px rail size). The weight check of ICON-02 (blur weight against the 450 and 560 text stems): not done. "Not checked" is an empty circle; System is a chip outline; Processing has
the sliders.

Deviation from ICON-14 (Material Symbols on Android): the app needs car-audio metaphors that Material Symbols does
not have (a speaker with a tweeter, an EQ curve, the sound chip), and the app icons must be the same drawings as the
design. Weight and grade: not applicable (one stroke). TELL-35: the 2 px stroke is also the Lucide default; a match of
the stroke to the 450 / 560 text stems was not measured.

**Illustration system (ICON-23).** One illustration only: the car diagram on Speakers (job: explain where the sound
image, the delays and the levels are; a concept). Construction: a top view of the 2021 WRX sedan to the published
dimensions, 1 unit = 8.84 mm. Stroke weights 1, 1.5, 2 and 3 units (4 weights). Palette: neutral tokens only (`--s1`,
`--s2`, `--s3`, `--sep`, `--trk`, `--text-1`, `--text-2`, `--text-3`): no hue, no status hue, no band colour. No light
direction (flat, no gradient, no shadow). No people. Parts that carry meaning use `--text-1` to `--text-3` (≥ 4.5:1 on
the well). Caption: "Drawing, not a measurement". Angles in 15° steps and curves from circle segments: not checked
(the car body follows the real outline).

**Fixed sizes of the diagram (ICON-23, revision 11).** The app draws the diagram at one of three fixed sizes, chosen by
the width of its pane: small, medium and large (not a continuous scale). The stroke is fixed at 1.75 dp at every size, so
it does not grow with the drawing. The prototype keeps its continuous `scale(width/600)` for now (open, 10.22).

**Meaning of the diagram elements (TELL-91):**

| Element | Stands for | Lost without it |
|---|---|---|
| Speaker mark (shape: left circle, right diamond, sub square) and its size | One speaker; size = its level from fade, balance and tone (about 1.5 dB per HK step) | Which speaker is louder after a fade or balance change |
| Sound-image rings | The fade and balance point; their size follows the HK amp volume | Where the sound image sits in the car |
| Seat dot | The listening seat (driver or between the seats) | Which seat the alignment is for |
| Delay rings (dashed) | A speaker that waits (delay); faint while the surround stage is off | Which speakers are delayed, and that the delay is not applied |

The meaning test (TELL-91): one independent reviewer who did not build the app did it on 2026-12-12 (2 match, 2 partial,
1 no; result and changes in 10.23). The 3-reviewer test is **not done**, and a second test after the change is not done.

#### 10.7 Motion tokens (MOT-18, MOT-46, MOT-04, MOT-02, MOT-14, MOT-51)

Revision 11 changes the dialog times and adds the curve tokens. The app holds the values in the `Motion` object
(`Theme.kt`); the design holds them as custom properties in `style.css`. Each tween and each transition names its token
(MOT-46).

| Token | Value | Use |
|---|---|---|
| Instant | 0 ms | Every frequent action: band drag, steppers, A/B, screen change, press (a solid ramp step, COL-05) |
| `--dur-dialog` `Motion.dialog` | 200 ms in, `--ease-out` | Dialog open (opacity only; the scrim fades with it, an opacity transition and no keyframes, MOT-29) |
| `--dur-dialog-out` `Motion.dialogOut` | 150 ms (75 % of the 200 ms), `--ease-io` | Dialog close |
| `--dur-menu` | 150 ms in (`--ease-out`) and 150 ms out (`--ease-io`), opacity only | Menu (preset chooser) and toggletip open and close (MOT-05); 0 ms with reduced motion |
| `--dur-release` | 120 ms, ease-out | The pressed fill returns; the press itself shows at once, with a transition of 0 s (MOT-23) |
| `--dur-cue-fade` `--cue-hold` | Hold 1100 ms (a delay, not motion), then fade 400 ms, ease-out; 1.5 s in all; none with reduced motion | The cue of a changed live value, fill `--sel-fill` (DATA-40, DATA-55) |
| `--dur-fade` | 200 ms, ease-out | Spectrum to the held style after 1 s with no frame |
| Spectrum ease | Critically damped, about 80 ms per frame, retargeted on each frame | Spectrum bars and line between frames |
| `--dur-scroll` | 250 ms, `--ease-io` | Scroll of a tab or list to its place |
| `--dur-sig` | 400 ms, ease-out | Only the auto-tune result, once per session (below) |
| Cabin light | Attack 0.08, release 0.02 per frame | Follows the music level |
| Reduced | 0 ms for all; spectrum 4 redraws per second; cabin light holds still (0.6) | "Motion: Reduced" or Android "Remove animations"; "Off" also |

Curves: `--ease-out` = cubic-bezier(.2, 0, 0, 1) (app `Motion.easeOut` = `CubicBezierEasing(0.2, 0, 0, 1)`); `--ease-io`
= cubic-bezier(.4, 0, .2, 1) (app `Motion.easeInOut`). No spring has an overshoot. A final rule of the design sets
`transition: none` for every element when the user asks for reduced motion, so it wins over each transition above.

**MOT-02 and MOT-04.** The dialog was 150 ms; MOT-02 asks 200 to 300 ms. It is 200 ms in and 150 ms out now. The
prototype has the tokens and the `.scrim.out` class; it removes the dialog at once on close (no 150 ms exit yet, open in
10.22).

**MOT-14 deviation: the spectrum and the level bar redraw only at the data rate.** MOT-14 asks for a damped spring that
retargets on each sample. The brief and PLAT-39 ask for 0 painted frames at rest and a redraw only when data arrives
(Chip 12.5 per second, Media 25 per second). A spring would paint frames between samples. The one-pole smoothing of the
spectrum (0.7 per frame) and the level bar's direct value stay. Owner decision of 2026-12-12 (fix with the agent's
recommendations): kept.

**MOT-51, once per session.** The signature reveal (the auto-tune result, 400 ms) plays in full once per session. A later
result in the same session uses the dialog form (200 ms). The stored count of full plays stays at 10 (`revealMs()` in
the controller; after the tenth full play it returns 200 ms).

**MOT-09, Motion setting.** System, Reduced and Off (the app says "System", "Reduced", "Off"). "Off" also stops the
cabin-light drift and every tween.

#### 10.8 Space and layout (LAYOUT-07, LAYOUT-14, SPACE-08, LAYOUT-01)

- **Window inset (SPACE-06, revision 11):** one token, `S.window` in the app (`--inset-win` 24 and `--inset-top` 16 in
  the design): 24 dp at the left and right, 16 dp above and below, on every screen including the start view. The vertical
  inset is smaller than the side inset to give the graph the height (the frame is 640 dp high). Header to work area
  16 dp; inside the header 8 dp (SPACE-03: 2 × the inner gap).
- **Chrome limit (LAYOUT-14):** at most 80 dp above the first content row on Tune and Presets (inset 16, header 48,
  gap 16), and at most 144 dp (22.5 % of 640) on screens with a tab row (Speakers, Auto-tune, Loudness, Car setup:
  inset 16, header 48, gap 16, tab row 48, gap 16). Calculated from the tokens in revision 11; the earlier limits 72 and
  132 dp were for the inset 12 and the gap 12. Not re-measured in the running app. Folding the tab row into the header:
  not done.
- **No reserved message line (LAYOUT-14, owner decision 2026-12-13).** There is no reserved, empty line under the header
  on any screen, at any font scale, with or without the HK amp; the chrome limits above hold. The header slot holds the
  message where the header row has room: the chooser has its fixed width (font scale under 1.2, and on Tune only with the
  HK amp). Where the chooser takes the room left (font scale 1.2 or more, and Tune with Linked/Front/Rear), the message
  takes, for its duration, a place in the screen that is always there. Nothing moves when a message comes or goes, a
  message never covers a control, it is never cut (2 lines, then the short form; no ellipsis), and a caution stays an
  assertive live region. The places, with the reason:

  | Screen | Place of the message | Reason |
  |---|---|---|
  | Tune | The key line above the graph (the spectrum key, "Smoothed 1/24 octave", "Total" and the sound chip key), left of the spectrum controls. The line keeps its room unseen (invisible twin) while the message shows. "Total" moved from under the spectrum controls into this line, so the line is never empty, also with the spectrum off | The line is always there and is as high as the spectrum controls; the key is not needed to act on the message, and the graph keeps its height |
  | Speakers | The key under the car drawing ("Drawing, not a measurement", the marks, the sizes), with an invisible twin | The only text that is always there; the drawing and the settings pane stay in place |
  | Auto-tune | Columns 1 and 2 of the step reasons row under the steps (48 dp high from font scale 1.2). A step error keeps the place first | The row is always there; columns 3 and 4 keep the reasons of the off steps |
  | Loudness, Car setup | The free end of the tab row | The tab row is always there and is 48 dp high; the tabs do not stretch |
  | Presets | The free end of the list heading ("5 presets, in the order added") | The heading row is always there and is 48 dp high |

  The graph gets back the freed height: the well is 264 dp (was 251) with the HK amp at font scale 1.0, 235 dp (was 195)
  with Linked/Front/Rear at 1.0, and 145 dp (was 137) with the HK amp at 1.25 (design probe, Basic, capture consent not
  given). "N bands not confirmed" is a message at every font scale (the reserved caution line above the graph is
  removed). Design: `.mplace`, `.mrowp`, `.stepwhy.mhost`, one message source `design/nightdrive/_msg.part`. App:
  `MessageOver`, `MessageBeside` and `messageInScreen` in `App.kt`. Tests: `NoReservedLineTest` at font scale 1.0 and
  1.25. The deviation "reserved message line" of the morning of 2026-12-13 is removed. Where the message is in the
  screen, "Not saved" is no longer next to Save (STATE-12): it stays at the top of the work area, under the header, until
  the save works.
- **Chooser width and header rows (LAYOUT-06, owner request 2026-12-13).** The preset chooser is never narrower than the
  longest word of the name, plus the room of a state word ("changed", "on B") and the chevron, so the name wraps only
  between words (at most 2 lines; 3 at the caption size; never an ellipsis). Before, at font scale 1.25 on Tune with
  Linked/Front/Rear the chooser was squeezed to a few letters ("Recommend / ed v3, WRX / HK" in the app, one letter a line
  in the design). To get the room:

  | Font scale | Linked/Front/Rear (Tune, not the HK amp) | Header |
  |---|---|---|
  | Under 1.2 | In the header, after Revert | One row |
  | 1.2 to under 1.5 | Under the spectrum controls, at the right end of the tools row | One row: chooser (room left), Revert, A/B/Bypass, Basic/Full, Save |
  | 1.5 and more | Under the spectrum controls | Two rows: the chooser and Revert, then A/B/Bypass, Basic/Full and Save at the end |

  Reason: the bank choice belongs to the equalizer, next to the spectrum source it changes; the header row has no room for
  it from 1.2. The graph is 145 dp (was 110) at font scale 1.25 with Linked/Front/Rear (design probe, Basic, capture consent
  not given). A message moves nothing. The design builds the 2-row header (`.head.h2`, `.hbr`); the rest of the prototype
  is not laid out for font scale 2.0 (the app is: the Tune screen scrolls there). Design: `.chooser .cname`
  `min-width:min-content` and `overflow-wrap:break-word`. App: `PresetChooser` minimum width, `eqModeInHeader`,
  `EqModeSeg`. Tests: `ChooserNameTest` at font scale 1.0, 1.25 and 2.0, HK amp and Linked/Front/Rear, Basic and Full,
  saved, changed and with a message.
- **Role space tokens (SPACE-10, revision 11).** App code uses role tokens only: `S.tight` 4, `S.related` 8, `S.inset`
  12, `S.group` 16, `S.section` 24, `S.loose` 32, `S.window` (24, 16, 16), `S.rowOne` 48, `S.rowTwo` 64. The raw scale
  names `S.s1` to `S.s8` and the old role names (`controlInset`, `relatedGap`, `groupGap`, `panelInset`, `sectionGap`,
  `h56`) stay in `Theme.kt` as `@Deprecated`; the test that bans literal dp is extended to ban `S.s1` to `S.s8` outside
  `Theme.kt` once the screens are moved. The design has the same roles as `--sp-*` and `--h-*` properties: `--sp-tight` 4 (since 2026-12-13, SPACE-10), `--sp-related` 8, `--sp-control-inset` 12, `--sp-group` 16, `--sp-panel` and `--sp-section` 24, and `--sp-wide` 32 (the app's `S.loose`). On 2026-12-13, 113 gap, padding and margin values of the design moved to these tokens (style.css 79, Main 32, Tune 2); sibling margins became parent gaps. Nudges of 1 to 2 px and negative target margins stay literal.
- **Content-width tokens (LAYOUT-05, revision 11).** `W.narrow` 360 (a side column or a small dialog), `W.pane` 440 (one of
  two panes), `W.wide` 540 (a dialog or a wide pane; the speaker pane), `W.form` 720 (a settings column; the start
  view); the design has `--w-narrow`, `--w-pane`, `--w-wide`, `--w-form`. Widths that depend on text are multiplied by
  the font scale. They replace the literal 344, 380, 420, 440, 480, 520, 540, 560, 720 and 760.
- **Rail width (LAYOUT-07, revision 11).** The rail is as wide as its longest label at the current font scale plus 12 dp
  each side (72 to 160 dp in the app; at most 120 dp × font scale in the design). A label may wrap to two lines. It is no
  longer a fixed 96 or 88 dp.
- **Pane headings (LAYOUT-17).** The headings of two panes use one style and one top inset, so they share a baseline
  (the Presets list count and the detail heading).
- **List rows (COMP-19, revision 11).** One line: 48 dp. Two lines: 64 dp. There is no 56 dp row in the app. The design
  still uses `--h-row` 56 for rows (open, 10.22).
- **Density (SPACE-08):** one density, no setting. Reasons: one device class (a touch head unit at arm's length); the
  48 dp target is the minimum in a car, so a compact level would go under it; a comfortable level would take height
  from the graph in a 640 dp frame.
- **Target sizes (LAYOUT-01):** one head unit only: 1333 × 640 dp (2000 × 1200 panel, density 240; density 320 is
  set back to 240). Phone and tablet widths (360, 412, 600 dp and more) are out of scope: the app needs the FYT
  head-unit service and the C32107 chip. Font scale 1.0, 1.25 (the owner's setting) and 2.0 are captured for every screen
  (`app/build/screens/*-fs200.png`); Day captures exist for every screen (`app/build/screens/*-day.png`) (TELL-51,
  TELL-55, A11Y-12, A11Y-13).
- **Text settings (A11Y-35, revision 11):** the app follows the Android font size (`--fsk`, `fsk()`). Car setup > Display and driving
  has the row **Text spacing** with "Standard" and "Wider". Wider sets the line height × 1.2 and the letter spacing +0.02
  em on every text style. Compose has no word-spacing setting, so the word-spacing step of A11Y-35 is not possible; this
  is a recorded limit of the platform. There is no own text-size setting (the Android setting holds).
- **Contrast setting (COL-19, revision 11).** Car setup > Display and driving has the row **Contrast** with "Standard" and "More".
  "More" moves `--text-2` to the `--text-1` step and `--text-3` to the `--text-2` step, makes the edges one step lighter
  (Night) or darker (Day), and makes the layer (`--s1`) solid. With "Standard", the app follows the Android contrast
  setting on API 34 and later (`UiModeManager.getContrast()` above 0.5). The "More" edge values are written in
  `Theme.kt` (Night oklch .66, Day .48); the style sheet has no contrast block yet.
- **One plot with many lines (DATA-21):** kept. The sum curve, the band curves (each in its band colour with its
  number), the chip curve and the spectrum share one graph: this is the parametric-EQ convention (stock `com.syu.eq`,
  REW, FabFilter Pro-Q), and the owner asked for it (revision 2).
- **Three-button dialog (COMP-08):** the Unsaved dialog puts its three buttons in one right-aligned footer row, one
  width, secondary first and the primary last ("Keep editing" with "Recommended", "Discard", "Save and load").

#### 10.9 Driving: no driving lock (owner decision 2026-12-13; deviation from PLAT-30 and PLAT-29)

Owner decision 2026-12-13: no driving lock. Deviation from PLAT-30 (and PLAT-29 for the driving panel), with the owner's
agreement. Every screen, control and dialog works the same while the car moves as when it is parked.

| Removed | What it was (revision 10 to 2026-12-12) |
|---|---|
| Setting | Car setup, Display and driving: "Lock editing while driving" (On by default, needed location), with its Reset and location rows |
| Tune: driving panel | The bands area became A / B / Bypass at 64 dp, the preset name and the caution "Stop the car to edit bands"; the graph was read only |
| Other screens | The caution line "Stop the car to change settings." under the header (it moved the screen down 47 dp) and the off steppers, switches, radios, text fields, Delete, Import, auto-tune Start, volume check and system check |
| Dialogs | Rename, Save a copy and the number dialog did not open while driving; an open one closed |
| Presets | Rows 64 dp high while driving |
| Warning W12 | "Stop the car to edit bands" / "Stop the car to change settings" (10.10) |
| Design review | The fault "Driving" in the prototype |

Location stays: the road-noise compensation (Loudness, Road noise) uses the head-unit GPS speed. The app asks for
location only from the road-noise row ("Allow location"), never at the start. The speed changes only the road-noise
boost and its live line; it does not change a control.

The km/h unit: owner choice: km/h (ETHIC-16).

**Phone call while the microphone is open (revision 11, owner question).** The head unit reports a call as source 2.
Before revision 11 a call paused only an Auto-tune measurement; the live microphone spectrum, the volume check and the
acoustic check kept running, and the volume check could step the head-unit volume and play its test tone during the call.

| Part | During a call (source 2) | After the call |
|---|---|---|
| Live spectrum, Microphone and Media sources | Stops. The choice is kept. The spectrum shows "Paused during the call" at its place (no graph). The Media capture is paused too: the call audio never goes into an analysis | The spectrum starts again when it was on before the call |
| Volume check or system check (acoustic) that runs | Stops through the normal stop path, which puts the volume and the tune back. The result line says "Stopped: a call started. Run the check again after the call." | A check does not restart by itself |
| Start of a check during a call | Does not start. The line says "Not during a call. Run the check after the call." | — |
| Auto-tune measurement | Pauses ("Paused during the call"), as before; the level-test sound stops | The user starts it again |
| Microphone with digital silence for 1 s (Android silences other apps while a call uses the microphone) | The spectrum shows "No sound from the microphone" (the same path as the media "blocked" note) | — |
| Chip spectrum | Not paused: it reads levels after the DSP and uses no microphone or capture | — |

The prototype shows the same states (System, Display and driving, design-review fault "Phone call"). The unit test CALL-PAUSE (source 2 stops the
Microphone spectrum and the volume check and restores the volume; source back starts the spectrum) is an item for
`app/src/test`.

#### 10.10 Destructive actions, waits and warnings (STATE-09, STATE-48, STATE-49, STATE-50)

**Friction table (STATE-09).** Level 1: reversible or cheap to make again: act at once, with Undo. Level 2:
irreversible but limited: a dialog with outcome buttons. Level 3: irreversible and costly, or a write to a device:
arm and send, or type the name.

| Action | Reversible | Cost to make again | Level | Safeguard |
|---|---|---|---|---|
| Delete band | Yes (Undo) | Seconds | 1 | Acts at once; Undo in the header slot with no timer; a bank change does not clear it |
| Delete preset | Yes in the session (Undo, "Recently deleted") | Minutes to hours (a tuned preset) | 1 | Undo with no timer and "Recently deleted" with "Restore" for the session. After the app closes, the preset is gone: open (a level 1 safeguard only for the session) |
| Revert to saved | Yes (Undo) | Minutes | 1 | Undo "Reverted to saved" |
| Load a preset over unsaved edits | No (the edits are lost) | Minutes | 2 | Dialog: "Keep editing" (Recommended), "Discard", "Save and load" (or "Save copy") |
| Start the volume check | Yes (it sets the volume back) | — | 2 | Dialog, consequence first, then the volume it sets back; "Cancel", "Start volume check" |
| Start the system check | Partly (the radio or Bluetooth source does not come back by itself) | Seconds | 2 | Dialog, consequence first; "Cancel", "Start system check" |
| Apply the volume offset | Yes ("Restore offset 78 % from 9 Dec", kept over a restart) | Seconds | 3 (a write to the head unit) | Arm and send: "Apply offset 70 %", then "Tap again to apply 70 %" for 5 s |
| Apply the preset after a head-unit update | Yes (Load the head-unit EQ again) | Seconds | 2 | Start view choice pair with both outcomes named, the same style |
| Rename, Save a copy | Yes | Seconds | 1 | No dialog needed for safety (the dialog is for text entry) |

**Operations that can take more than 200 ms (STATE-48).** The p50 and p90 times on the head unit are **Not
measured**: it needs the head unit and the link (PLAT-17). The wait class below is the expected class; it must be
checked against the measured p90.

| Operation | Expected class | Indicator now |
|---|---|---|
| Connect to the head-unit service and read the chip (start) | 1–5 s; "No reply in 5 seconds" after 5 s | Start view rows with wait marks ("Connecting", "Reading") |
| Read again (System, Head unit) | 1–5 s | Wait marks in the rows |
| Load a preset to A or B (up to 16 band writes and their echo) | under 1 s | None; an unconfirmed band gets a triangle and "Send again" |
| Send one band change (debounced, then the echo) | under 1 s | None; unconfirmed: triangle |
| Save (file write) | under 200 ms | "Saved" after the write (STATE-02: "Saving" is open) |
| Apply the volume offset (until the echo) | under 1 s | "Sending" until the head unit echoes it |
| Auto-tune: measure one position | 10 s and more | "Position n of 5", the level bar, Stop |
| Volume check; system check (8 checks) | 10 s and more | Rows with wait marks; "Step 3 of 8", a progress bar and "About 2 minutes left" (minutes only, STATE-05); "Stopped after n of 8 checks" on Stop |
| Import a file or a QR image | under 1 s | "Imported" or the failure with its next step |
| Start media capture (consent, first frame) | 1–5 s | "Live" and the steady dot when frames come in |

**Main actions (STATE-49):** change a band (J2), A / B / Bypass (J3), load a preset, Save. Input to the first visible
change (≤ 100 ms) and to the final frame (≤ 1 s): **Not measured**. It needs a video of the head unit.

**Warning list (STATE-50, revision 11).** The app keeps three counts for each warning ID, on the head unit only:
**shown** (the warning appeared), **accepted** (the user did what it asked, or changed the setting) and **overridden**
(the user went on). The counts are stored locally and never sent (the app has no network permission). Settings > Head
unit > Advanced shows them in the table "Warning counts" (since 10.35; before, the System check sheet). `Controller.warningShown(id)`, `warningAccepted(id)` and
`warningOverridden(id)` write them; W01, W02, W03 and W24 are wired in the controller, and the screens call the others
once per appearance. This replaces the earlier deviation "not logged". The share of overridden warnings per release is
for the owner to read; no rate is invented here.

| ID | Warning | Kind |
|---|---|---|
| W01 | Unsaved changes when another preset loads | Blocking dialog |
| W02 | Volume check: sets the volume back to N | Blocking dialog |
| W03 | System check: "The radio or Bluetooth source does not come back by itself" | Blocking dialog |
| W04 | Apply offset: "Tap again to apply N %" | Arm and send |
| W10 | "Link lost N s ago: reconnecting" | Header slot, caution |
| W11 | "Not saved: tap Save to try again" | Header slot, caution |
| W13 | Bands the head unit did not confirm, with "Send again" | Graph and chip caution |
| W14 | "The head unit rounds this EQ by up to N dB" | Graph caution |
| W15 | "Exact filters are off: the head unit refused direct access. 1 dB steps" | Graph caution |
| W16 | Front and rear EQ split (the HK amp may use only the front pair) | Graph caution |
| W17 | "The rear high-pass removes the bass below N Hz from the rear pair" | Speakers caution |
| W18 | "The Speakers high-pass (N Hz) is higher than the Low cut" | Tune caution |
| W19 | "The bass rises twice: the sound chip loudness is also on." (consequence first, COPY-60) | Loudness caution |
| W20 | "Stock speed volume is also on. The bass rises twice with speed." | Processing caution |
| W21 | "Loudness or road-noise bands left out: 16 bands are in use. Delete a band" | Processing caution |
| W22 | "Microphone not allowed. The app cannot measure." | Auto-tune caution at the button |
| W23 | "Measured with the head-unit microphone: not reliable" | Auto-tune caution |
| W24 | "Too loud. Turn the volume down." / "Too quiet. Turn the volume up." | Level caution |
| W25 | "Media spectrum needs the capture consent" | Spectrum caution with "Allow capture" |
| W26 | "The media stream is not at maximum: all app sound is quieter" | Volume chain caution |
| W27 | "The head unit did not confirm the offset. Look in Settings, Sound volume" | Volume check caution |
| W28 | "Not applied: the surround stage is off" | Speakers caution |
| W29 | Start view: service not found, other chip, no reply in 5 seconds | Start view danger / caution |
| W30 | System check results that need attention | Check list caution |

#### 10.11 Notifications (CALM-18, CALM-19, CALM-20)

| Kind | Channel | Importance | Text | Actionable | In-app setting |
|---|---|---|---|---|---|
| Foreground service | "Sound settings" (id `dsp`), the only channel | MIN (no status-bar icon, no sound) | "Soundstage DSP", "Keeps your preset on the head unit"; ongoing | No action buttons; a tap opens the app | System, Display and driving: row "Notification" with "Open notification settings" |

There is no other notification. Why the app cannot turn it off: Android needs a notification while a foreground
service runs, and the service must run. It keeps the head-unit service binding, writes the exact filters again after
each volume, source, call and wake event (direct chip access is lost on these events), and holds the media capture and
the microphone during a measurement (Android 14 service types). Without it, the preset falls back to 1 dB steps. The
owner can hide it in the Android channel settings (the system owns the channel); System, Display and driving links to them with
"Open notification settings" (CALM-20).

#### 10.12 Copy: voice chart and action labels (COPY-38, COPY-46)

##### Voice chart (COPY-38)

ASD-STE100 Simplified Technical English, like a judge's score sheet.

| | Exact, not more exact than the data | Plain, not chatty | Calm, not alarmed |
|---|---|---|---|
| Concepts | Every value has a unit and a quality: read, calculated, measured, entered, example, estimate, not read | One word for one thing; one task per screen | A normal state is quiet; a caution only for a real risk, with its next step |
| Vocabulary (use; avoid → replacement) | Use: "Estimate"; "Predicted error after"; "Not read"; "No clipping heard in 0.3 s". Avoid: "Real" → "Estimate"; "None" / "No filter" for a missing value → "Not read"; "Clean" → "No clipping heard in 0.3 s" | Use: "sound chip", "preset", "head-unit equalizer", "band", "HK amp", "fade", "microphone position", "microphone". Avoid: "DSP chip" → "sound chip"; "tune" (noun) → "preset"; "fader" → "fade"; "Mic" → "microphone"; "Chip" for the sound chip → "sound chip"; "EQ" in a sentence → "equalizer" | Use: "caution". Avoid: "Error!" → the cause and the next step ("Not saved: tap Save to try again"); "Failed" alone → the cause and the next step; "pro" → "Full" (the name of the view with every control); "studio-grade" → the measured value with its unit; "AI tune" → "Auto-tune" |
| Verbosity | A number with its unit and range; no extra decimals | Buttons 1–4 words (a quoted name can add more); a status line is one clause; a message has at most 3 sentences of at most 20 words | A dialog body puts the consequence first |
| Grammar | Present tense; say what was seen, not a guessed cause | Active voice; imperative for an instruction ("Turn the volume up"); "your" for the owner's things; no "we" | Say what to do next, not what went wrong only |
| Punctuation | U+2212 minus for negative values; a non-breaking space between a number and its unit | A colon joins a state to its cause or next step ("Not saved: tap Save to try again"); curly quotes around a name | No "!"; "?" only in a question to confirm |
| Case | Units as SI writes them (Hz, kHz, dB, ms) | Sentence case for buttons, tabs, headings and rail names | Sentence case for cautions |

| App-wide decision | Choice |
|---|---|
| One instruction per sentence (COPY-01) | "Choose a preset. Then tap Load to B." "Close other audio apps. Then try again." |
| Error text (COPY-07) | What happened, then the next step, in two sentences: "The head-unit volume is not known yet. Change the volume once, then run the check." |
| Dash style (TELL-47) | Closed em dash: the one "—" alone, with no words around it, marks an empty value. No dash in sentences; a colon or a new sentence instead. "to" in ranges ("55 to 77 %") |
| Contractions (COPY-21) | None |
| End punctuation (COPY-05) | No end mark on labels, buttons, headings, tabs, status words and one-clause status lines. A full stop after each sentence when a text has two or more sentences |
| Please (COPY-09) | Never |
| We (COPY-17) | Never; the app is "the app" |
| Time and language (COPY-27) | A time shows in the device format (12 or 24 hours, as the head unit sets it). The text of the app is English only; there is no translation |

**Action labels (COPY-46).** Taken from the button labels in `app/src/main` (`Pill("…")`, the dialog `Triple("…")`
buttons, `RoundBtn` names and the toast). Use only these verbs on buttons.

| Verb | One meaning | Not to confuse with |
|---|---|---|
| Add | Make a new band | Import (from a file) |
| Allow | Ask Android for a permission or consent ("Allow capture", "Allow location", "Allow notification") | Ask again (a second request) |
| Apply | Write a calculated value to the head unit ("Apply offset 70 %") | Load (a stored preset); Set (an entered value) |
| Ask again | Repeat a refused permission request | Allow |
| Back to A | Return the comparison to A | Back (system navigation) |
| Cancel | Close a dialog with no change | Close (dismiss something done) |
| Change | Open the name field of an entered value (a speaker model); with an ellipsis, "Change…", because a dialog follows (COPY-26) | Rename (a preset) |
| Check again | Run the system check again | Read again (read the head unit) |
| Clear the search | Remove the text of the preset search, so the list is whole again (shown with "No preset name has “xyz”.") | Delete |
| Close | Dismiss a toast or a done dialog | Cancel |
| Centre | Set an HK amp row (Fade, Balance, Bass, Mid, Treble) back to its centre, with Undo ("Centre fade") | Reset, Restore |
| Delete | Remove a stored band or preset (Undo, "Recently deleted") | Remove (a reference), Discard (unsaved edits) |
| Discard | Drop unsaved edits ("Discard" in the Unsaved dialog; "Discard the name?") | Delete |
| Export all presets | Write all presets to one file ("Soundstage presets 13 Dec.soundstage.json") | Share (one preset) |
| Import | Add a preset from a file or a QR image | Load |
| Keep | Keep the current state ("Keep editing", "Keep the head-unit EQ") | Cancel |
| Load | Put a stored preset on A ("Load"; "Load “X”" on the update start view) or B ("Load to B") | Apply |
| Make | Create a file from a measurement ("Make calibration file": the microphone calibration from a reference microphone, 10.30) | Save (store what is already made), Export |
| Measure | Go to the measuring step ("Measure"); record the next microphone position ("Measure position n"); "Measure again" after a measurement that stopped (a call, a rail tap) | Start |
| Open | Go to a place a text names (COPY-30): an Android page ("Open app settings", "Open sound settings") or a screen or tab of the app ("Open Auto-tune", "Open Processing", "Open Speakers", "Open This car", "Open the volume check", "Open HK amp" in Loudness, stage 4, and "Open Loudness" in the system check row of the volume chain) | Allow |
| Read again | Read the head-unit state again (also on Speakers, HK amp, when the amp does not answer) | Check again |
| Remove | Take away a reference without deleting its file (the calibration file) | Delete |
| Rename | Change a preset name; with an ellipsis, "Rename…", because a dialog follows (COPY-26) | Save a copy… |
| Reset | Set a setting in Car setup, Display and driving back to its default (spoken "Reset <setting>"); shown only with "Changed. Default: <default>" | Restore, Undo, Centre |
| Restore | Bring back a deleted preset or the earlier offset | Undo (the last action only) |
| Revert | The short form of "Revert to saved" in the header, next to the word "changed" (spoken "Revert to saved") | Restore, Undo |
| Revert to saved | Go back to the saved preset | Restore, Undo |
| Run | Start a check from the screen ("Run the system check", "Run the volume check") | Check again |
| Save | Write the preset in use ("Save preset" in the header; its state "Preset saved"); "Save a copy…" opens the dialog "Save a copy" with the primary "Save copy" (copy of the selected preset; of the preset in use, with its changes, when that one is selected); "Save and load" (Auto-tune result, and the Unsaved dialog), "Save to B" and "Save result" keep the auto-tune result; "Save speaker" keeps a model name | Apply |
| Send again | Write unconfirmed bands to the head unit again | Try again |
| Set | Use the entered number ("Set frequency", "Set gain", "Set Q", "Set distance"); "Set the level" goes to the level step of auto-tune | Apply |
| Share | Give a preset to another app or as a QR code ("Share as file") | Import |
| Show | Show something read ("Show the head-unit EQ", "Show the head-unit details": opens Car setup, Head unit) | Load |
| Start | Begin the first measurement ("Start measurement") or a check from its dialog ("Start volume check", "Start system check") | Run, Measure |
| Stop | End a running check or measurement; keeps what is done | Cancel |
| Try again | Repeat a failed start; the busy label is "Trying again" (off for at least 600 ms) | Send again |
| Undo | Reverse the last destructive action, and the last band edit (a session stack of 20 steps or more) | Restore |
| Play | Start the test sound of the level step, or hold the tone of a rattle ("Play tone", 10.45) | Start |
| Turn off | End a setting that works against another one, at its caution ("Turn off chip loudness", 10.43) | Stop (a running check) |

Dialog buttons (COPY-04, revision 11): the primary repeats the title verb and object in at most 3 words: "Start volume
check", "Start system check", "Set frequency", "Set gain", "Set Q", "Set distance", "Save copy", "Save result", "Save speaker", "Rename
preset", "Discard changes" and "Discard name" (secondary). Other row labels: "Delete preset" (Presets detail), "Delete
band" with its icon and "Add band" as the last band chip (COMP-60), "Cancel", "Keep editing".

Labels that start with no verb: "Saved", "On B", "In use" (states shown on a button that is off). COPY-12: one word
for one meaning; the update start view says "Load “X”" (it is a load).

**Glossary (COPY-44, revision 11).** Each term is written in full once, where a reader meets it first. Later text may use
the short form. The glossary is the list of the terms and their first place.

| Term | Written as | First place |
|---|---|---|
| dBFS | "dB full scale (dBFS)" | Loudness > Media effects, the Limiter row |
| CAN | "the car network (CAN)" | Loudness > Volume chain, stage 4 ("over the car network (CAN)") |
| Q | "Width (Q)" (2026-12-12, COPY-02: the plain word first) | The Q stepper label on Tune (Full view); later text says "width (Q)" |
| Equalizer | "equalizer" in labels and sentences ("Equalizer mode", "Head-unit equalizer"); "EQ" is not used in text | Everywhere |
| HK | "Factory Harman Kardon (HK)" | Car setup > This car, Amplifier; later "HK amp" |
| Sound chip | "sound chip" (the C32107); never "Chip" alone on a control | Start view |
| Microphone | "Microphone" on controls and in text; never "Mic" | Auto-tune, spectrum source |
| Head unit | "head unit" (the Android unit in the dash); "head-unit" before a noun | Start view |
| Preset | A saved set of bands and settings; never "tune" as a noun | Presets |
| Band | One of up to 16 chip filters on the curve | Tune |
| Fade | Front to rear balance; "Head-unit fade" for the stock control (not "fader") | Speakers, Car setup |
| Cabin light | The ambient light behind the page that follows the music ("Follow music" or "Still") | Car setup > Display and driving |
| Smoothed 1/24 octave | The averaging of the live line over 1/24 octave | The caption at the Media and Microphone spectrum |
| Estimate | A value that the app infers (the Low cut slope "24 dB/oct (estimate)") | Tune |

The screens follow this table. A term that a screen does not yet spell out is an open item of that screen, not of this record.

#### 10.13 Defaults and option order (NAV-36, ETHIC-21, ETHIC-16)

Changed share: **Not measured** for every default (one owner, no telemetry). Review screenshots from a fresh profile:
not done (the screenshots use the owner's profile).

| Setting | Default | Reason |
|---|---|---|
| Theme | Automatic | Follows the head-unit lights, as the car dims its own displays |
| Driver side | Left | The owner's car (left-hand drive, North America first) |
| Motion | System | Follows Android "Remove animations"; the other two choices are "Reduced" and "Off" (MOT-09) |
| Contrast; text spacing | Standard; Standard | Follows Android contrast on API 34 and later; the owner sets "More" or "Wider" (10.8) |
| Cabin light | Follow music | The owner's brief (depth and life); "Still" holds it (replaces the switch "Calm" of 10.18) |
| EQ mode | Linked | One curve for all; the HK amp may use only the front pair |
| Exact filters | On when direct chip access works | Exact gain and real shelves; off shows the 1 dB error |
| Spectrum source | Media | The highest resolution (16384-point FFT); capture is asked only from "Allow capture" |
| Preset in use | "Recommended v3, WRX HK" | The owner's car; a known good start |
| Amplifier | No choice until the system check finds an HK amp ("Found by the system check"); no check result: nothing selected and "Choose the amplifier" | A default must not state a fact about the car (COMP-30); the owner's car is found by the check |
| Listening seat | Both seats | No delay until the owner chooses the driver seat |
| Speaker distances | 95 and 136 cm, marked "Example" | The owner's car; marked until changed |
| Speaker models | Front and rear doors JL Audio C1-650x, dash Kicker KSC270, sub Harman Kardon factory; "Example" until the owner changes that place's model (a flag for each place, stored), then "Entered, not read from the car" | The owner's car. "Change" on each row opens the dialog "Speaker in the <place>" (one field "Model", "Cancel", "Save"; the model is kept); the passive-filter choice uses the new name |
| Loudness | Chip (the stock loudness) | It is on in the head unit now; the app does not change the car by itself |
| Loudness amount; reference volume | 60; 30 | Middle values; off unless Loudness is App |
| Limiter; compressor | On; off | The limiter protects the speakers; the compressor changes the music |
| Road noise | Off; amount 50, at most +6 dB | Needs location; the owner turns it on |
| Auto-tune microphone | USB measurement microphone | The reliable choice (the head-unit microphone has noise reduction) |
| Auto-tune target curve | Reference car curve | The usual target for a car; step 1 has one decision |

**Option order (ETHIC-21).** Target curve: "Reference car curve" first, the most common choice and the default. The
microphone: USB first, the reliable choice. Theme: "Automatic" first, it follows the car. Loudness: Off, Chip, App,
in the order from none to the most processing. Spectrum: Off, Media, Mic, Chip: Off first (no capture), Chip last
(for the sources that the app cannot capture). The start view "updated": "Keep the head-unit EQ" first, the safe
choice (no change), both in the same style. The Unsaved dialog: "Keep editing" first, the safe choice. Driver side:
Left first, the owner's car. No option is first because it serves the maker.

**Speed unit (ETHIC-16):** owner choice: km/h.

#### 10.14 Ethics (ETHIC-15)

**Ethics line:** the app changes the car only when the owner asks, shows only what it read, calculated or measured
(and says which), and gives each choice the same weight.

Check record, 2026-12-09: the HighBar 13.4.2 release audit (the calm-ethics auditor wrote one line per rule) checked
ETHIC-01 to ETHIC-24, with the mild forms. Findings: ETHIC-04 (choice pair: fixed, both secondary), ETHIC-15 (this
record), ETHIC-16 (km/h: owner choice), ETHIC-21 (order reasons: 10.13). No finding for the other ETHIC rules. Mild
forms: no preselected box that shares, sends, costs or tracks (the app has no network permission); the choice pairs
have equal size, fill and contrast. A/B tests in the product sense: none (the A/B control compares two EQ curves).
Check ETHIC-01 to ETHIC-24 again in every design review.

#### 10.15 Legal base (A11Y-33)

Dated 2026-12-09. Review by 2027-12-09.

| Market | Law | WCAG version and level | Dates |
|---|---|---|---|
| None: one owner, private use on his own head unit (not sold, not a public service) | No accessibility law applies | WCAG 2.2 AA as the target | Target set 2026-12-09 |
| If the app is published later | Check again before publication (for example the European Accessibility Act with EN 301 549 for the EU; the ADA for the US) | WCAG 2.2 AA unless the market needs another base | Before publication |

#### 10.16 Night drive plan, reasons and identity (TELL-61, TELL-73, TELL-65, TELL-76, TELL-87, TELL-75, TELL-79, TELL-83, TELL-92)

**Night drive plan (TELL-61, TELL-73).** Written on 2026-12-09, after the design (TELL-74 asks for it before). Each
field with a domain value, its reason and its era.

| Field | Value | Domain reason | Era |
|---|---|---|---|
| Palette | Neutral h 265, C ≤ 0.010; Night page L 0.15, Day L 0.95; accent blue h 252; caution amber, danger red; 8 band hues | The car dims its displays with the dash lights; blue has no warning meaning among car telltales (ISO 2575), amber and red do; software EQs give each band a colour | Instrument dimming 1980s to now; ISO 2575 telltales 1970s to now; software EQ band colours 2010s to now |
| Faces | Inter 4.1, `cv05` `cv08` `ss03`, `tnum` on numbers, `opsz` 32 for large sizes | Measured properties for text read at a glance (10.5) | 2017 to now (a generator default: configured, TELL-05) |
| Alignment | Rail on the driver side (switches with the driver side); one open work area; Tune: graph on top, bands below | The driver reaches the near side; head-unit projection UIs put the persistent navigation there; the response at the seat is the subject | Car head-unit projection 2014 to now; parametric EQ graph 1990s to now |
| Radius set | 12, 18, 24, 28, round | Large radii on touch keys of car-OEM screens; capsule for 48 dp touch controls (10.4) | 2018 to now (recent trend: owner choice) |
| Space scale | 4, 8, 12, 16, 24, 32 | 48 dp targets and a 157 dp bands area inside a 640 dp frame | A 4 dp base grid with 48 dp touch targets: Android and Material Design, 2014 to now |
| Signature | The auto-tune result: the measured curve dims in 400 ms and the predicted error shows | A judge's before-and-after score | Competition judging (EMMA, MECA), 1980s to now |

**Traits shared with the twins (TELL-65, TELL-76), dated 2026-12-09.** Each shared trait of Night drive with its
domain reason. The generator test (two current AI tools of different makers): **Not done** in this revision; it needs
tools outside this session.

| Shared trait | Domain reason |
|---|---|
| Blue-black page | The dimmed dash at night (instrument dimming); dark band of COL-08 |
| Sky-blue accent | Blue is the free hue among car telltale colours (ISO 2575); 52° or more from the spectrum, 133° and more from the status hues |
| Left rail with a filled current tile | The rail is on the driver's side (it moves to the right with "Driver side: Right"); car head-unit projection UIs put the persistent navigation at the driver; the filled tile is the one selection mark of the rail |
| A / B at the top right | The header is the one place that stays on every screen; A / B is the listening comparison of car-audio judging |
| Graph with numbered points over a spectrum; −/+ steppers | Standard parametric-EQ pattern (stock `com.syu.eq`, REW, FabFilter Pro-Q) |

Standard pattern per screen (TELL-76): Tune: parametric EQ graph with a band inspector. Speakers: time alignment on a
top view of the car (the stock FYT sound app). Auto-tune: a measurement wizard with microphone positions (REW, car
DSP apps). Processing and System: settings tabs. Presets: list and detail.

**One brand (TELL-87).** The face (an SF Pro-like face), the accent (an iOS-like blue), capsule buttons and the rail
match Apple CarPlay: 4 matches, over the limit of 2. Kept: owner choice of 2026-12-06 ("CarPlay style mixed with
modern car OEM"); changing it is a redesign. No Apple design file was used. Each value has its own domain reason in
the plan above. Owner decision 2026-12-13: keep. The car screen sits next to CarPlay, and the rail and the capsule
buttons follow the car convention.

**Portfolio (TELL-75).** Night drive is added to the register in section 11.1. It differs from Pitwall in 5 fields,
from DASHLENS in 6, and from OBD Inject "Apex" in 3 (faces, alignment, signature). It shares the palette with Apex
(blue on blue-black): reason above (ISO 2575 blue; dash dimming). Radius and space of Apex are not in the register, so
they are not compared.

##### Current platform and year check (TELL-95)

Current platform: Android 16 (June 2025) and Material 3 Expressive (May 2025); checked 2026-12-13

The app's own components share the radius family (12 to 28 and round), the type roles (Inter 4.1, 5 sizes) and the one accent use of the current platform (10.4, 10.5). Native system components keep their own look (PLAT-33). No period purpose is recorded: the app is not about a past period, so no dated look is allowed. A gauge or a dial is an old object of the domain and is not a period purpose.

Year check of the key screens. Each row is a model pre-check, not people. It reads the design record (10.16: era of each plan field), not rendered screens. The review by people is the blind comparison of TELL-96, which is not done (10.17).

| Screen | Checked | Look that reviewers could date more than 5 years back | Result | Who |
|---|---|---|---|---|
| Tune | 2026-12-13 | None listed: graph well, rail, capsule controls, Inter 4.1 | Pass (pre-check) | Model pre-check, not people |
| Speakers | 2026-12-13 | None listed: top-view car diagram with stroke icons | Pass (pre-check) | Model pre-check, not people |
| Auto-tune | 2026-12-13 | None listed: step wizard, result graph | Pass (pre-check) | Model pre-check, not people |
| Loudness | 2026-12-13 | None listed: tab row, labelled rows, steppers | Pass (pre-check) | Model pre-check, not people |
| Presets | 2026-12-13 | None listed: list and detail on hairlines | Pass (pre-check) | Model pre-check, not people |
| Car setup | 2026-12-13 | None listed: tab row, labelled rows, radios | Pass (pre-check) | Model pre-check, not people |

##### Identity carriers (TELL-79)

| Carrier | Kind |
|---|---|
| The car diagram: a top view of the owner's car with the seat dot and the sound-image rings | Diagram style |
| The numbered band colours on the curve | Colour |
| The cabin ambient light that follows the music | Motion signature |

##### Logo-off test (TELL-79)

| Date | Release | Reviewers | Picks | Result |
|---|---|---|---|---|
| Not done yet | — | — | — | Not done yet. It needs 3 reviewers outside this repository |

**One action per screen (TELL-83, revision 11).** The check of "first and largest" for every screen, made on 2026-12-12
from the template order and the style sheet of `design/Main.dc.html` (`design/nightdrive/Main.tpl.html`, `style.css`).
`design/support.js` (the artifact runtime) is not in the repository, so the prototype cannot be drawn in this session:
the box sizes and the screenshot check of each screen are **not done**; the result below is a reading of the code.

| Screen | The one action | First and largest element | Check (2026-12-12) |
|---|---|---|---|
| Tune | Change a band and hear it | The graph well (about 380 of 640 dp), then the selected band's value tiles | Passes: the well is the first and the largest box. The one filled button, Save, sits at the end of the header |
| Speakers | Align the sound to the seat | The car diagram and the alignment values | Passes: the diagram pane comes first in the order. No filled button: the steppers and switches act at once |
| Auto-tune | Measure the car at the next position | The step's primary button ("Set the level", "Measure", "Measure position n", "Save and load") | The step primary is last in its pane (`.foot.start` at the foot, left-aligned) and is not the largest box: the choices (microphone, target, level) and the graph are larger. Reason: it is the consequence of the choices above it, as in a dialog (COMP-03); the choices are the work. Kept, not moved |
| Loudness (was Processing) | Set how loudness and bass follow the volume and the speed | The "Loudness and bass" tab and its first control | Passes: the first tab is selected on entry. No filled button except "Apply" in the volume-chain result |
| Presets | Load a preset | The preset list and "Load" | The list is the first and the largest. In the detail row "Load to B" comes before "Load" in the prototype; the revision 11 decision puts the primary first in its row (10.22), the prototype is not yet changed |
| Car setup (was System) | Tell the app about the car and check it | "This car", then the system check | "This car" is the first tab. The check button sits on the third tab ("System check"). Reason: the car facts come before the check |

**Creative budget (TELL-92).** Structure departures (each needs a PROC-57 main-task time test: **Not done** for all;
it needs 5 users):

| Departure | Kind | PROC-57 |
|---|---|---|
| The graph takes most of the Tune height; bands area 157 dp | Hierarchy: the primary object is bigger | Not done |
| The rail on the driver side, switching with the driver side | A domain convention (head-unit projection UIs) | Not done |

Revision 11 (TELL-92): the row "Messages in a header slot, never over a control (revision 4)" is **not** a structure
departure and is removed from this table. It is a rule about where a message goes (STATE-12, STATE-13: a message at its
cause, a toast only for Undo), and the header slot is the platform's own place for a status line in a top bar. It
changes no navigation, no control and no scroll. It stays as the toast rule of the brief. The budget is 3 departures,
the limit of the rule. A PROC-57 task-time test of each needs 5 users: **Not done**; the owner's decision of 2026-12-12
is in the table "Owner decisions" below.

Identity layer: Inter configured, the colour table, the car diagram, the stroke icons, the voice chart. Hero moment:
1, the auto-tune result (400 ms, once per session, 10.7). The function that is new to users (the chip spectrum, the volume chain) keeps a
typical form.

**Process deviations.** This is a single-owner app. The owner is the only user and chose the six sections himself.
Revision 11: the owner's decision of 2026-12-12 ("fix with the agent's recommendations") closes the "to confirm"
state of the rows below; each is recorded in the table "Owner decisions" in 10.22.

| Rule | Not run | Reason |
|---|---|---|
| TELL-62, TELL-63 | A new twin test and three directions for Night drive | Night drive was one concept that the owner asked for after he rejected direction A (2026-12-06). A valid twin test needs 4 twins from 2 AI tools outside this repository and 5 reviewers who have not seen the brief (11.3); this session cannot run them |
| TELL-74 | The plan before the design | The plan above was written after the design, on 2026-12-09 |
| TELL-90 | Avoid and seek before the first sketch | Written now, after the design. Avoid: a card grid with a shadow on each card; seek: one response graph with its controls under it, as on a measurement analyser. Avoid: a gauge-cluster costume (dials, carbon, chrome); seek: the car's own day and night dimming |
| NAV-52 | Tree test | One user; about 50 responses per task are not available |
| NAV-53 | Card sort or top-task vote | One user. The rail order (Tune, Speakers, Auto-tune, Processing, Presets, System) is the builder's ranking of the owner's tasks; owner to confirm |

#### 10.17 Not done or not checked in this revision

- TalkBack run of J1 to J3 and font scale 2.0 (A11Y-29); bold text and high contrast (A11Y-12): they need the head
  unit.
- Room check in sun and at night (COL-29). The colour-vision check of all pairs (COL-28) is done in revision 11 and is
  **not met** (10.2).
- p50 and p90 times (STATE-48); input-to-change times (STATE-49). The warning counts (STATE-50) are logged locally since
  revision 11 (10.10); no rate has been read yet.
- Generator test (TELL-65), logo-off test (TELL-79), meaning test (TELL-91), main-task time tests (PROC-57), twin test
  (TELL-62), tree test (NAV-52), card sort (NAV-53).
- Face comparison with measured values of the other faces (TYPE-01: not measured, 10.5); one-second test (PROC-13).
- The screenshots of each changed screen in Night and Day, in grayscale, and the browser audit: `design/support.js` is not
  in the repository, so the prototype could not be drawn in the session of 2026-12-12 (10.22).
- Folding the tab row into the header (LAYOUT-14).
- The "test missing" rows of the audit are tests in `app/src/test`, not records in this file.

#### 10.18 Re-audit rows (pack 4, 2026-12-09)

A check of every audit finding against the app found rows that the packs said were "recorded in DESIGN.md" but had no
entry, and rows that were only partly done. The design (`design/nightdrive/`, the gallery) and the app change in the
same way.

| Change | Value | Rule |
|---|---|---|
| Calm (replaced in revision 11) | The switch row "Calm" is now the row **Cabin light** with the segments "Follow music" and "Still" (COPY-30: the old name did not say what it does). Still holds the cabin light still; it no longer turns the spectrum off. It does not change the chip, so it stays on while driving | A11Y-34, COPY-30 |
| Role space tokens | `--sp-control-inset` 12 (inside a control or a list row; gaps in a control row), `--sp-related` 8 (related items: footer buttons, band chips, value tiles), `--sp-group` 16 (between groups; row padding), `--sp-panel` 24 (from the hairline to a region's content; the side padding of a button, 0.5 × 48, COMP-38), `--sp-section` 24 (between sections of one region). All on the 4, 8, 12, 16, 24, 32 scale. The rules in `style.css` use them; the app uses the same names | SPACE-02, SPACE-10 |
| Control heights | `--h-compact` 40 (a control inside a control), `--h-control` 48 (buttons, steppers, switches, the header), `--h-row` 56 (list rows, switch rows, radio rows; the app uses 48 and 64 since revision 11, 10.8), Segments are 44 inside a 48 track (brief). Not controls: rail tile 76, switch track 28, the 28 dp step number | SPACE-07 |
| Settings column | System, Display and driving is one column of at most 720 dp (`.setcol`, `--fsk` scaled). The room beside it stays empty: a settings page needs no filler, and a wider row would put the control far from its label | SPACE-13 |
| Accent fill | Only the current rail tile and the one primary button. The checked radio is an accent ring and dot (no fill); the microphone position being measured is s3 with a 3 dp accent ring. The Save button is the primary only on Tune with changes | LAYOUT-32, COL-25 |
| Hover (replaced in revision 11) | Where a pointer can hover: a solid step of the surface ramp (`--hv-N`, 10.2), not a text overlay; pressed is the step after (`--pr-N`) with a 1 dp shift in the app. `--hover` and `--press` are removed. Touch shows none. The selection bar stays under it | COMP-40, COL-05 |
| Primary placement | In a dialog the primary is last in its row, at the right of the footer. On a screen the primary is **first (left) in its button row** in a pane (revision 11, LAYOUT-24; the prototype's Presets detail row still has "Load to B" first), and it sits at the left of its pane (`.foot.start`). The header keeps Save at its end (10.22, deviation). A caution chip ("Sound source does not come back") comes before the primary. Presets detail: "Load to B", then "Load" | COMP-03, LAYOUT-24 |
| Location | One line before the Android request: "Android asks for the location. Only the speed is used." The row says what was seen: "Off: location is not allowed", "Off: location refused", "Off: location refused twice", "Off: GPS off" (no guessed cause). Button: "Allow location"; refused: "Ask again"; after 2 refusals "Open app settings" | PLAT-26, COPY-07 |
| Value quality | Speaker distances say "Example" until the owner changes one, then "Entered". "Not read" always with its reason ("The head unit has not sent it yet", "Not read: other sound chip"). Passive filter: "No −3 dB point from 20 Hz to 20 kHz" for a −3 dB point that is not reached, "No label value: the label shows no filter" (the reason with the value; revision 11, COPY-10); the calculated values are named "Estimated −3 dB point" and "Estimated phase at 700 Hz" | DATA-41, COPY-10 |
| Plot names | The auto-tune result, the spectrum (named with its source in the graph name) and the passive-filter plot each have a text name with content and range | A11Y-18, DATA-32 |
| Copy | "Factory Harman Kardon (HK)" in full at its first use (System, This car, Amplifier). Volume check body: consequence first ("The radio or Bluetooth source stops"), then the volume it sets back. After the offset is applied, the system check row says "No clipping heard up to volume 36". Start view titles do not start with "The". A no-break space between a number and its unit or time word ("2 seconds", "4 minutes") | COPY-44, COPY-60, DATA-13, COPY-51, DATA-01 |
| Volume chain | Values in a list in the heading size (22), so a pane has at most 3 text sizes (15, 18, 22) | LAYOUT-09 |
| Scroll position | Each scroll area keeps its place per screen and tab: Speakers tabs, the Presets list, the System tabs | NAV-04 |
| EQ mode on Tune only | Kept: the EQ-mode segment (Linked / Front / Rear) acts on the Tune bands (the curve, the chips and the inspector), so it shows only on Tune. On another screen it would change bands that are not in view. Not a hidden control: Tune is always one tap away in the rail | NAV-43 |
| Level bar, spectrum, icons, lines | Already in 10.1 and kept: "Live" and a steady dot at the level bar and the spectrum; the stale spectrum fades in 200 ms (`--dur-fade`); step icons 20 dp; plot lines at least 2 dp; chooser start padding 16; "Needs exact filters" under the Chip segment when it is off | DATA-17, MOT-15, ICON-06, DATA-28, SPACE-01, TELL-29, COMP-06 |

#### 10.19 Owner decisions to confirm (pack 4)

| Item | State | Proposal |
|---|---|---|
| Night well ΔE (SURF-08, SURF-28) | Decided 2026-12-09: fix. The Night well is L 0.20, a step above the page, with a 1 px `--sep` edge; the Night grid is L 0.27 (10.2, 10.4, 10.20) | Done |
| Wait and warning times (STATE-09, STATE-48, STATE-49, STATE-50) | Not measurable without the head unit and a timing log: p50 and p90 times, input-to-change times and warning counts stay **Not measured** / **not logged** (10.10). The friction table and the warning list are recorded (10.10) | Owner to confirm a timing log on the next car test |
| Speaker models (TELL-12, DATA-10) | Done. System, This car: each model row has "Change", which opens the dialog "Speaker in the <place>" (one field "Model", "Cancel", "Save"; the model is kept). The passive-filter choice names the same models ("Dash: <model>", "Front doors: <model>", 10.20). A model says "Example" until one is changed, then "Entered" (10.13) | Done |
| Brief in `CLAUDE.md` (TELL-64) | Fixed in `CLAUDE.md` by the owner (2026-12-09) | Done |

#### 10.20 Round 3: the rest of the HighBar 13.4.2 audit (2026-12-09)

The design (`design/nightdrive/`, the gallery first) and the app change in the same way, except the `Pal` rename
(app only).

| Change | Value | Rule |
|---|---|---|
| Night well | `--well` .20 .008 265 (was .10 .010 265), a step above the page, with a 1 px `--sep` hairline on every well: Tune graph, Speakers diagram, Auto-tune measure and review, passive filter (the preset thumbnails have no well). `--grid` .27 .010 265 (was .20) so the lines stay visible; `--grid-zero` stays .38. Day unchanged. sRGB: well #14161A, grid #24262B (page #0A0B0D) | SURF-08, SURF-28 |
| Band handle actions | A handle on the graph is a slider with 4 actions: "Higher frequency", "Lower frequency", "More gain", "Less gain" (the stepper steps: 1/12 octave, 1/48 with Fine; the gain step of the inspector). Keyboard: Left and Right change the frequency, Up and Down the gain (no change for Low cut and Notch); its value text says the frequency and gain ("140 Hz, −3.0 dB", "off", "not confirmed"). Off while driving and with the link lost (the handle is off then) | A11Y-18 |
| Tab rows and dialog | A tab row is one tab stop: Left and Right move to the next tab, Home and End to the first and the last. The dialog layer is a dialog (`role="dialog"`, `aria-modal`; in the app the pane title and the dialog role) | A11Y-21, A11Y-22 |
| Focus ring | 2 dp accent ring, 2 dp outside the control's edge, on every control, as on the dialog title. Scroll areas (band chips, Speakers and System panels, the Presets list) keep 4 dp of room on each side, so no ring is clipped | A11Y-03 |
| Volume check | Each step shows the distortion it measured: "Volume 20: 0.8 % distortion"; a step above 3 % keeps "Clips at 63 Hz: 4 % distortion" with the caution mark ("Distorts at" for a slow rise, 10.34); "Too noisy to measure", "Microphone overloads", "Not played". After the offset is applied the last step says "Calculated: no clipping" | DATA-13 |
| Colour roles in the app | `Pal` fields named by role: layer, control, raised, track, well, muted, accent (selection, focus, data line); speakers use text colours. No change on screen (app only) | COL-01 |
| Passive-filter speakers | The choice names the models entered in System, This car: "Dash: <model>", "Front doors: <model>" (was the fixed "Dash KSC270", "Door C1-650x") | TELL-12, DATA-10 |
| EQ mode | Kept on Tune only (10.18) | NAV-43 |

#### 10.21 Round 4: the rows left after round 3 (2026-12-09)

The design (`design/nightdrive/`) and the app change in the same way.

| Change | Value | Rule |
|---|---|---|
| Buttons to named places | A text that names a place in the app has a button that opens it, next to the text: the System check cause "Another measurement is running: stop it in Auto-tune or Processing, then check again." with "Open Auto-tune" and "Open Processing"; the Tune caution "The Speakers high-pass (25 Hz) is higher than the Low cut." with "Open Speakers" (the High-pass tab); the Speakers caution "No factory Harman Kardon (HK) amp found: check System, then This car, then Amplifier." with "Open This car". A path inside Android Settings ("Settings, then Sound, then Volume", the volume offset) has "Open sound settings". Secondary buttons; the screen keeps its one primary | COPY-30 |
| Space and height tokens | Done with tokens. The app uses the role tokens (`controlInset`, `relatedGap`, `groupGap`, `panelInset`, `sectionGap`) and the height tokens `h40`, `h48`, `h56`, `h64` and `hSeg` 44 (a segment inside its 48 track) in place of literal dp values; the design uses the matching `--sp-*` and `--h-*` tokens in `style.css` (10.18) | SPACE-02, SPACE-07, SPACE-10 |
| Text weight | `Txt` has no weight parameter: a weight comes only from the text-style tokens (for example `capStrong`, `bodyStrong`), so the type scale holds every weight in use | TYPE-40 |
| Presets pane | Kept: the right pane holds the actions of the chosen preset (Load to B, Load, Rename, Share, Delete) and "Save a copy…" at its foot (it copies the selected preset). The room under the actions stays empty on purpose: no filler, and the actions stay in one place for every preset | SPACE-13 |
| Font scale 2.0, System, This car | Each speaker row has the place above the model (label above value), so the model has the full pane width. A model name keeps its hyphen on one line ("C1-650x" with U+2011). Amplifier is a radio group (3 options with long names, COMP-66), so "Factory Harman Kardon (HK)" has a full row. The passive-filter stats sit in a grid of columns at least 200 × font scale wide (one column at 2.0). The two stepper columns wrap to one column below 320 × font scale. Both panes scroll and no row shrinks; the plot gives up height first, to 44 × font scale | A11Y-13, A11Y-14, A11Y-15 |
| Font scale 2.0, plot axes | The axis label room grows with the font scale (y labels 40 × font scale wide, 48 × font scale from the plot; x labels 28 × font scale below it). A plot narrower than 30 caption sizes (the passive filter at font scale 1.5 and more) shows only 20 Hz, 1k and 10k, so no two labels overlap | A11Y-13 |

App tokens added in round 4 (the design has the same values in `style.css`):

| Token | Value | Job |
|---|---|---|
| `S.hSeg` | 44 dp | segment height inside the 48 dp track (brief) |
| `S.segInset` | 2 dp | track inset above and below a segment |
| `S.axisGutter` | 64 dp × font size | room for the dB labels left of a plot |
| `T.bodyMedium`, `T.capMedium`, `T.capCopyMedium` | weight 560 | labels and multi-line statuses; `Txt` has no weight parameter (TYPE-40) |

At font size 1.5 and larger (`large()`), labels stack above their values, the message takes its place in the screen (10.8), and
the graph cautions sit under the spectrum controls. The graph cautions are drawn above the band handles, so a handle
never hides one (SURF-24).

#### 10.22 Revision 11: HighBar 17.2.0 audit (2026-12-12)

The HighBar 17.2.0 audit found 120 findings and 91 rules with no test (`highbar-audits/2026-12-12-hb17.md`; 105 rules
changed in HighBar since 13.4.2). The owner said "fix with the agent's recommendations" on 2026-12-12, so the
recommendations of the fix specification are decisions. The design (`design/nightdrive/`, the gallery first) and the app
change in the same way. The findings that the owner kept on 2026-12-09 stay and are not changed here (`highbar.baseline.json`:
SURF-14 Night scrim .62 (the design has .50 since 2026-12-13; the baseline file is not changed here), PLAT-44 `div` dialog in the prototype, NAV-26 notification permission in `onCreate`, PLAT-53
adaptive icon, PLAT-24 landscape, TYPE-28 fallback face (the design has it since 2026-12-13)). The colour table and the type table are in 10.2 and 10.5, the
motion tokens in 10.7, the space tokens in 10.8, the call behaviour in 10.9, the warning counts in 10.10, the action labels
and the glossary in 10.12. This section holds the rest.

**Facts and data (TELL-12, TELL-28, TELL-48, DATA-xx, COMP-30).**

| Change | Value | Rule |
|---|---|---|
| Example or entered | A stored flag for each place (`modelEntered`). A speaker model says "Example" until the owner changes it, then "Entered, not read from the car". The design had one flag for all places and also switched it on when a passive-filter value changed; both are fixed | TELL-12, DATA-10 |
| Measurement time | The auto-tune result stores its time. "Measured 12 Dec, 21:40" stands next to "Error before" and "Predicted error after"; an old result says "Measured: time not known" | TELL-28, DATA-35 |
| Amplifier | The radio group preselects only from the system check: an HK amp found selects "Factory Harman Kardon (HK)" with the caption "Found by the system check". Without a result nothing is selected and the caption says "Choose the amplifier". Never preselected from a default | COMP-30 |
| Acoustic result text | A result says what was seen ("No change measured between front and rear", "No change measured below 90 Hz"), not a cause | COPY-53 |
| "Used with" line | Only under the first row of each group | TELL-48 |
| Percent | No space: "78%". One formatter `pct()`. A change is signed: "78% to 70% (−8%)", "Target 1.20 ms (−0.16 ms)" | DATA-01, DATA-49 |
| Frequency and dB | One formatter each (`Format.kt`): whole Hz below 10 kHz ("1059 Hz"), kHz with 2 decimals at and above 10 kHz ("12.50 kHz"); dB always with one decimal and U+2212 ("−1.0 dB") at every font scale; a range is "20 Hz to 20 kHz". The dialog fills the field with U+2212 | DATA-03, DATA-04, DATA-05 |
| Value and unit | The value in its style, the unit smaller and in the value's colour and weight, on one baseline (`ValueUnit`) | DATA-02, TYPE-13 |
| Tabular figures | `.num()` on every changing number in Status and counters ("Link lost 12 s ago") | DATA-06 |
| Numbers never cut | A value does not ellipsize (`Txt(cut = false)`); if it does not fit it moves to the next line | DATA-45 |
| Slope | "24 dB/oct (estimate)", label "Slope (estimate)" in the tile | DATA-09 |
| Spectrum column and smoothing | A display column keeps the highest bin of its bins (not the mean), so a spike stays. The line is smoothed over 1/24 octave and the chart says so: "Smoothed 1/24 octave" at the Media and Microphone spectrum. The measurement sums (Auto-tune) are unchanged | DATA-14, DATA-25 |
| Live second cue | The live spectrum has the word "Live" and, while live, a 1 px line along the top edge of the well in `--text-2`; held shows the word "Held" and no line | DATA-17 |
| Held | "Held at 21:40:07" (tabular) and the count of changes not shown ("N changes not shown", updated once a second). The Auto-tune level bar has Hold and Resume | DATA-54 |
| Changed live value | A value that the head unit or the GPS changes gets a 1.5 s highlight (a control-fill step behind the value). It is a tone step, not motion, so it also shows with reduced motion | DATA-55 |
| Line styles and labels | Dashed = target, dotted = before (measured). Each line has a direct label at its right end ("Target", "Before"); the gallery has a `.dl` direct-label component. The rule asks solid value lines; the "Before" line is a measured value, so dotted is a **deviation**: the result graph holds three curves in one well and the style is the second cue with the label, and it reads in grayscale. Owner decision 2026-12-12 | DATA-29 |

**Words (COPY-xx).** The vocabulary, the one-instruction sentences, the two-sentence errors, the dialog buttons and the
glossary are in 10.12. The rail names are **Loudness** (was Processing) and **Car setup** (was System). Each rail tile
has a spoken line: "Loudness: loudness, road noise, volume chain, media effects" and "Car setup: this car, head unit,
system check, display" (NAV-08, NAV-13, COPY-36). The Display row "Calm" is "Cabin light" with "Follow music" and "Still".
The microphone choice and "Allow capture" say "The sound is analysed on this head unit. Nothing is recorded or sent."
(true: frames are not stored and the app has no network permission; COPY-61). The Presets detail says the preset name
once, the state once ("In use") and "Delete preset" on the button (LAYOUT-13). List headings name their order: "3 presets,
in the order added", "Bands, by frequency" (COMP-67).

**Controls and focus.**

| Change | Value | Rule |
|---|---|---|
| First focus in a dialog | A dialog with a field puts the focus in the field. Any other dialog puts it on the safe button ("Cancel", "Keep editing", "Close"). The title is not focusable | COMP-09, STATE-46 |
| Focus ring | On band chips, preset rows, graph handles, the rail, the chooser, toast buttons and every control with `.tap` | A11Y-03 |
| Graph handles | A handle is focusable. Left and Right change the frequency, Up and Down the gain, through the stepper steps. Off while the link is lost (as the touch drag) | A11Y-18 |
| Field checks | A name or a number field is checked when the focus leaves it; the primary stays on. One tolerant number parser: spaces, no-break space, "," or "." as the decimal sign, U+2212, and the suffix Hz, kHz, k or dB. An out-of-range value shows "Use 20 Hz to 20 kHz." under the field; no silent clamp | COMP-25, COMP-26 |
| Band chip | 1 px `--edge` border, radius 12, fill only on the selected chip (deviation from 8: 10.4) | COMP-43, COMP-32 |
| Quiet button | The quiet text button is underlined (it is a link-style action) and is used only in a toolbar; elsewhere the bordered pill | COMP-43, COMP-02 |
| Disabled reason | A disabled control says why next to it ("Measure first."; "Read-only preset: save a copy to rename it.") | COMP-06 |
| Icon with text | "Delete band" shows its word next to the icon (a button with the trash icon). "Add band" is the last item of the band chip grid: the chip shape, a dashed 1 px `--edge`, a 20 dp "+" and the words; it is off when the chip is full, and the count line says "…: the sound chip is full" | COMP-60 |
| Band undo | A session stack of at least 20 steps (the code keeps 50); "Undo" is also a caption link in the count line under the band chips (underlined, 44 dp target, 24 dp reported to the line); the toast Undo stays | STATE-07 |
| Theme control | One control: the rail tile shows the current theme and opens Car setup > Display and driving, where the theme is set. The direct toggle is removed | NAV-07 |
| Preset name cut | Replaced on 2026-12-13: no cut at all. The chooser name wraps to 2 lines (line height 1.15) and takes the caption size when it needs 3 lines (`fitName()`) | LAYOUT-06 |
| Header Save at the end | The screen action of a pane sits first (left) in its button row. The header keeps Save at its end: **deviation from LAYOUT-24**. Reason: the header is the one place that is the same on every screen, and the end of a top bar is the platform's place for the screen action; Save is in the right third of the 1333 dp width. Owner decision 2026-12-12 | LAYOUT-24 |
| Waits | The volume check and the acoustic check show "Step 3 of 8", a progress bar and "About 2 minutes left" (minutes only) | STATE-05 |
| Auto-tune steps | Step 1 asks the microphone only. The target curve (default Reference) and the calibration file move to the Review step, where they re-solve the result. The step, the microphone and the measured positions are stored as they are made; the wizard resumes at the same step | A11Y-32, A11Y-36 |
| OK is plain | An OK result is plain text with no check mark; only a caution or a danger has a mark | CALM-31 |
| Level bar | Drawn in `--text-2` (the 55 to 77 % band stays the track tone), not in the accent | COL-01, COL-25 |
| Motion setting | "System", "Reduced", "Off" | MOT-09 |

**Dialog fields (COMP-48).** Every field that a dialog asks, with the reason for it.

| Dialog | Field | Reason for the field | Limits and checks |
|---|---|---|---|
| Rename preset; Save a copy; Save the auto-tune result | Name | A preset is found by its name in the chooser and the list; nothing else is asked (no description, no tags) | 1 to 40 characters; the count shows at 40; the error stands under the field after the user leaves it |
| Speaker in the (place) | Model | The passive-filter choice and the car diagram name the speaker by this text; free text because there are too many models for a list | One line; no format check (it is not a lookup); kept as typed |
| Set frequency | Frequency in Hz | A step is small; a number jumps to a value at once | 20 Hz to 20 kHz; "1 000", "1,06 kHz" and "1.2k" are read |
| Set gain | Gain in dB | The same | −12.0 dB to +12.0 dB; U+2212 or "-" is read |
| Set Q | Q | The same | The range of the band type: 0.7 to 100 (peak, shelves), 2 to 20 (notch), 0.5 to 1 (low cut) |
| Start volume check; Start system check | Switch "Do not ask again for this check" | A check that the owner runs often should not ask each time; the sound source stop is said in the body first | Off by default; the choice is kept per check |

**Tab rows (COMP-68).** Task content sits behind a tab row only where the tasks are done one at a time and not compared
side by side (LAYOUT-15). The reasons are design reasons; their use was not measured.

| Tab row | Tabs | Reason |
|---|---|---|
| Speakers | Alignment, High-pass, HK amp, Sub (no Sub tab with the HK amp) | Four car-setup tasks, each with its own values; the owner does one, then the next. The diagram stays above the tabs, so the result shows at once |
| Loudness | Loudness and bass, Road noise, Volume chain, Media effects | Four independent processing blocks; they act on one signal in order, and a block is set once per car. A single page would hold more than 10 rows (NAV-58 asks 10 to 15 for a settings page) |
| Car setup | This car, Head unit, System check, Display and driving | Facts about the car and the unit, one check, and the app's own display settings: set once and then rarely opened. Flattening them would put the system-check button among the display rows |
| Auto-tune | (steps, not tabs) | A wizard in a fixed order, not a choice of pages |

**System components that the app uses (PLAT-33).** These keep the colours, shapes, text styles and motion of Android. The
app does not draw them.

| Component | Where | Call |
|---|---|---|
| File picker (open a document) | Import a preset file, load a calibration file, import a QR image | `ActivityResultContracts.OpenDocument` |
| Share chooser | "Share as file" | `Intent.createChooser` with `ACTION_SEND` |
| Screen-capture consent dialog | "Allow capture" for the Media spectrum | `MediaProjectionManager.createScreenCaptureIntent` |
| Runtime permission dialogs | Microphone, location, notifications | `ActivityResultContracts.RequestPermission` |
| Foreground-service notification and its channel "Sound settings" | While the service runs (10.11) | Android notification channel |
| Android settings pages | "Open app settings", "Open sound settings", "Open notification settings" | `ACTION_APPLICATION_DETAILS_SETTINGS`, `ACTION_SOUND_SETTINGS`, `ACTION_CHANNEL_NOTIFICATION_SETTINGS` |
| Plain tooltip (Material 3 `TooltipBox`, `PlainTooltip`) | The name of a sidebar tile on a long press; colours from the tokens `--float` and `--text-1` | `androidx.compose.material3` |
| FYT status bar (67 dp) and dock (93 dp) | Around the app area on the head unit; drawn in the prototype frame only, with generic icons and placeholder tiles (10.28) | Head-unit system UI, not drawn by the app |

The QR code that the app shows for a preset is drawn by the app (`Qr.kt`) in its own dialog, not by a system component.

**Browser floor of the prototype (PLAT-12).** The prototype (`design/Main.dc.html`) runs in the artifact viewer, a current
Chromium; it is a design tool and not shipped. Floor: Baseline widely available on 2026-12-12 (30 months or more in all
core browsers). Features used, as the web-features data stood when this was written (not checked with the `use-baseline`
lint rule in this revision): custom properties, `@layer`, `:has()`, `oklch()`, `color-mix()`, container queries and
`@media (color-gamut: p3)` are at or below the floor. Features above the floor, each with its fallback:

| Feature | Fallback |
|---|---|
| `@starting-style` (the scrim fade-in) | Harmless: a browser without it shows the scrim at once, with no fade (the content is the same) |
| `text-box: trim-both cap alphabetic` | Behind `@supports`; without it the text has its normal line box |
| `scrollbar-width: none` | The `::-webkit-scrollbar` rule hides the bars in a WebKit or Blink browser; owner decision 2026-12-06 hides them (PLAT-08 deviation) |

A test run at the floor: not done. `@layer reset, tokens, base, components, screens;` fixes one cascade order (PLAT-41);
all rules of `style.css` sit in these layers.

**Owner decisions (TELL-58, TELL-62, TELL-63, NAV-52, NAV-53, TELL-92, PROC-57, MOT-14, COL-47; 2026-12-13: TELL-87, COL-18, COL-26, COL-28, COMP-66, SPACE-13, STATE-15).**

| Rule | Decision |
|---|---|
| TELL-58, TELL-62, TELL-63 | Accepted by the owner on 2026-12-12 (fix with the agent's recommendations): the owner chose Night drive on 2026-12-06; no twin test with users and no new three directions are possible in this project. The twin test of 2026-12-05 and the blind pick of 2026-12-06 stay as they are (11.3); they were not valid for Night drive |
| NAV-52 | Accepted by the owner on 2026-12-12 (fix with the agent's recommendations): the owner chose Night drive on 2026-12-06; no tree test with users is possible in this project (one user; about 50 responses per task are not available) |
| NAV-53 | Accepted by the owner on 2026-12-12 (fix with the agent's recommendations): the owner chose Night drive on 2026-12-06; no card sort or top-task vote with users is possible. The rail order (Tune, Speakers, Auto-tune, Loudness, Presets, Car setup) is the builder's ranking of the owner's tasks |
| TELL-92, PROC-57 | Accepted by the owner on 2026-12-12 (fix with the agent's recommendations): the owner chose Night drive on 2026-12-06; no task-time test with users is possible. The 3 departures stay (10.16); "Messages in a header slot" is removed from the budget |
| MOT-14 | The spectrum and the level bar redraw only at the data rate (10.7) |
| COL-47 | Day page L 0.95 (10.3) |
| LAYOUT-24 | Header Save at the end (above) |
| COMP-32 | Band chip radius 12 (10.4) |
| SURF-21 | Pill buttons in dialogs are not nested surfaces (10.4) |
| DATA-29 | Dashed target, dotted before, with direct labels (above) |
| COL-28, DATA-28 | Decided 2026-12-13: change the colours. Bands 2 and 3 move apart in lightness (ΔE_OK 10 or more under deutan and protan simulation where possible), caution moves away from band 2, the band order and the family look stay (10.2). The new values come later |
| COL-26 | Decided 2026-12-13: change the colours. Bands 5 and 6 move at least 40° away from the accent hue 252 (10.2). The new values come later |
| COL-18 | Decided 2026-12-13: change the colours. Night `--text-2` and `--text-3` become lighter, to APCA Lc 75 and Lc 60 on the page, or as near as the token set allows; the values are recorded when they are set (10.23) |
| TELL-87 | Decided 2026-12-13: keep. The car screen sits next to CarPlay; the rail and the capsule buttons follow the car convention (10.16) |
| COMP-66 | Decided 2026-12-13: keep the segmented control for 3 options. One tap, all options visible, 48 dp targets, the same control as A/B/Bypass |
| SPACE-13, STATE-15 (empty-area, HighBar 17 page check) | Decided 2026-12-13: keep. The settings lists are short, and extra content would have no use (10.23) |

The baseline file `highbar.baseline.json` is not changed by these records. NAV-52 and NAV-53 are not in it; the owner can add them.

**Independent review (TELL-59, TELL-91):** 10.23 (2026-12-12).

**Not checked and open after revision 11.**
- The browser audit of the design ran in the artifact emulator on 2026-12-12 (Night, Day, font scale 1.25; 0 page
  errors). Its findings are the empty-area check (10.23), two near-miss edges of 1–2 px, and the recorded gradient.
  The screenshots were read, also in grayscale.
- The Day well has a 1 px `--sep` edge now (SURF-08), closed 2026-12-12.
- COL-28 is not met and Day band 5 is 20° from the Day accent: 10.2.
- Prototype lags: none known. The prototype now has rows of 48 and 64, "Delete band" and the "Add band" chip, the 150 ms
  dialog exit, the primary first in each pane row, the 3 fixed car-diagram sizes, "Save model", "dB full scale (dBFS)",
  the Contrast and Text spacing rows, and Hold and Resume (checked 2026-12-12).
- The `use-baseline` lint run and the test at the browser floor: not done. Every rule that the audit listed as "test
  missing" has a test in `app/src/test` now (458 tests pass).
- p50 and p90 times, input-to-change times, the head unit, TalkBack and the keyboard on a device: not checked.

#### 10.23 Independent review (2026-12-12), COL-18 deviation, empty-area finding and open items

**Independent review (TELL-59).** A reviewer who did not build the app read 33 screenshots in `app/build/screens/` and the
element names and meaning column of the TELL-91 table (10.6); no source code. Scores 1 (bad) to 5 (good): a = one clear
main action, b = values readable at a glance, c = nothing cut, covered or crowded, d = designed for this purpose, not
generic. The scores are of the screens before the fixes below; the screens were not scored again.

| Screen | a | b | c | d | Note of the reviewer |
|---|---|---|---|---|---|
| Tune, Night 1.0 | 4 | 4 | 4 | 5 | Graph and selected band clear; handles 5 and 6 close |
| Tune, font scale 1.25 | 4 | 4 | 2 | 5 | Status plate covers the band 1 handle |
| Tune, font scale 2.0 | 2 | 3 | 1 | 3 | Graph a strip; status over the curve; rail cut |
| Tune, Day | 4 | 4 | 4 | 5 | As Night |
| Tune, driving | 4 | 4 | 3 | 4 | Preset name and A/B/Bypass twice |
| Tune, capture blocked | 4 | 3 | 4 | 4 | Says "chip spectrum shown", nothing drawn, Media chosen |
| Tune, 16 bands | 3 | 3 | 2 | 4 | Triangle over the chip number; Add band offered while full |
| Tune, bypass | 4 | 4 | 5 | 4 | Fine |
| Speakers, Alignment | 3 | 4 | 4 | 4 | "Used with Driver seat" under Both seats |
| Speakers, High-pass | 3 | 4 | 5 | 3 | One stepper, two thirds empty |
| Speakers, HK amp | 3 | 5 | 5 | 4 | Fade Rear 3 but the rings stay at the front seats (see below) |
| Speakers, seat | 4 | 4 | 4 | 4 | Right delay not aligned with the left |
| Speakers, Day | 3 | 4 | 4 | 4 | Fine |
| Speakers, font scale 2.0 | 2 | 4 | 1 | 2 | Car drawing gone; caption one letter a line |
| Auto-tune 1, Microphone | 4 | 4 | 4 | 3 | Wrong closing sentence; "Review: measure first." floats |
| Auto-tune 2, Level | 4 | 3 | 4 | 3 | Marks 55 and 77 without unit; Live far from the bar |
| Auto-tune 3, Measure | 3 | 3 | 4 | 3 | Heading and button disagree; no tick on done positions |
| Auto-tune 4, Review | 4 | 3 | 2 | 4 | Third row cut; Before and Target keys alike; "−2.1 dB better" |
| Auto-tune Review, 1.25 | 4 | 3 | 2 | 4 | List cut, no cue |
| Loudness and bass | 2 | 4 | 5 | 3 | No main action; half empty |
| Road noise | 2 | 4 | 5 | 3 | Right half empty; Stock speed volume as a stepper |
| Volume chain, 1.25 | 4 | 4 | 4 | 4 | Good |
| Presets | 3 | 4 | 5 | 3 | Delete looks on; "Loaded" looks like a button |
| Presets, trash, Day | 3 | 4 | 5 | 3 | Heading covers the trash too |
| Presets, font scale 2.0 | 2 | 3 | 1 | 2 | Heading 5 lines; rail cut |
| Car setup, This car | 2 | 3 | 1 | 4 | Last row cut; dense |
| Car setup, Head unit | 4 | 2 | 5 | 3 | Values in caption, labels in body: hierarchy inverted |
| Car setup, System check error | 4 | 3 | 2 | 4 | Last section cut; error not at its rows |
| Dialog, Rename | 5 | 5 | 5 | 4 | Good |
| Dialog, number, 2.0 | 5 | 5 | 4 | 4 | Range text should be at the field |
| Start, reading and connecting | 1 | 1 | 3 | 1 | Blank: no word, no progress |
| Start, no service, Day | 5 | 5 | 5 | 4 | Danger mark a circle, not the octagon |
| Start, other chip | 2 | 5 | 5 | 4 | No action |

Averages on Night 1.0: Tune 4.3, Speakers 3.8, Auto-tune 3.4, Loudness 3.4, Presets 3.8, Car setup 3.3, Start 2.9. The
reviewer found Tune, Speakers and Presets not usable at font scale 2.0.

**The problems and what was done.** Each fix was made in the design first (`design/nightdrive/`, the gallery first), then in
the app, and was looked at in the final screenshots (Night, Day, font scales 1.25 and 2.0; grayscale of three screens).

| # | Problem | Result |
|---|---|---|
| 1 | Speakers at 2.0: drawing gone, caption one letter a line | Fixed. The settings pane gives up width first; the car keeps 480 dp; at 2.0 the drawing column scrolls with "More below" |
| 2 | Tune at 2.0: graph a strip, status over the curve, handle 1 cut | Fixed. Above scale 1.5 Tune scrolls and the graph is 300 dp high. The source, key, cautions, Live, source segments and Hold are in one line above the well at every size (design: `.gtools`). The plot is inset by the handle radius when +12 dB is nearer the edge, so no handle is cut |
| 3 | Tune at 1.25: status plate covers band 1 | Fixed with the same line above the well; nothing is drawn over the curve (SURF-24) |
| 4 | Start views blank | Fixed. The cause was the 500 ms delay (STATE-03) on the whole start view; the view shows at once |
| 5 | Car setup, Auto-tune review and others cut with no cue | Fixed. New gallery component "More below" (a hairline, a chevron and a link that scrolls) under every region that scrolls: Car setup, Loudness panes, Speakers settings, Auto-tune steps 1, 2 and Review |
| 6 | Speakers, Fade Rear 3: the rings stay at the front seats | Fixed in the formula, and the reading was partly wrong. The image sits at the power share of the louder side (1.5 dB a step) between the door speaker lines (`imageAt`). At Rear 3 the image is 74 % of the way from the front to the rear door speakers; the reviewer read the position as the front seats. Rear 3 moves it 29 units (was 20). The design uses the same formula |
| 7 | 16 bands: triangle over the number; Add band while full | Fixed. The chip triangle is under the number; the handle triangle is above the handle (below it near the top); Add band is off when the chip is full and the count line says why |
| 8 | Capture blocked: "chip spectrum shown" with nothing drawn | Fixed. The key names what is drawn: "Sound chip, after the DSP" while Media stays chosen |
| 9 | Auto-tune words | Fixed. "2 of 5 measured" while waiting; "Measuring position N of 5" only while one is measured; ticks on measured positions; step 1 says "Set the level opens the Android request for the microphone…"; "Measure first" sits under the Review step |
| 10 | "Used with …" mixed with "Example" | Fixed on Speakers: off, only "Used with Driver seat" once; on, only "Example" or "Entered". Loudness rows already show "Used with …" only when off |

Further problems of the reviewer, all fixed unless listed in the open items:

| Problem | Result |
|---|---|
| Head unit: values in caption, labels in body | Label in text 2 at body size, value in text 1 at the medium label size (`StateText(large = true)`); an exception keeps its mark and caption size |
| Presets: Delete looks on; "Loaded" is a button | Every off button has the quiet `--sep` edge and a muted label (COMP-02: an off button keeps an edge); the reason "Off: …" stands next to Delete; no Load button for the preset in use ("Revert to saved" when changed) |
| Review: Before and Target keys alike; "−2.1 dB better"; end labels on the curves | Dotted (round dots) against 12 dp dashes, and the key draws the same strokes; "2.1 dB less error"; direct labels in a 72 dp gutter at the right |
| Level marks 55 and 77 without unit; Live far from the bar | "55%" and "77%" centred on the band edges; the value and Live at the bar end |
| Driving: preset name and A/B twice | The driving panel holds the caution and the large A/B only; the header A/B keeps its room, invisible and out of TalkBack, so Save does not move |
| No-service danger is a circle | The app draws the octagon with straight sides (as the design) |
| Other chip has no action | "Try again" and the primary "Close the app" (`Host.closeApp`) |
| Rail theme tile cut at 2.0 | Compact tiles above scale 1.5 (32 dp icon tile, no inner padding); all 7 fit |
| Presets at 2.0: heading 5 lines | The import buttons are on their own line above scale 1.5 |
| Speakers, seat: right delay lower | The delay pair is top-aligned |
| Start view: "EQ" | "Equalizer" on the start view (the lead's change) |

**Meaning test (TELL-91).** The reviewer wrote a guess from the screenshots, then read the "Stands for" column.

| Element | Guess before reading | Result |
|---|---|---|
| Speaker mark: shape | Which channel, from the legend only | Match (with the legend) |
| Speaker mark: size | The physical driver size | **No** |
| Sound-image rings | Where the sound image sits; ring size the width of the image | Partial: position yes, size no |
| Seat dot | The listening position | Match |
| Delay rings (dashed) | A delayed speaker; radius = the delay. Not in any screenshot (all delays 0.00 ms) | Partial: cannot be checked from the screens |

Result: 2 match, 2 partial, 1 no. Both size encodings failed: a level that looks like a driver size cannot be told apart,
and nothing said that the ring size is the HK volume. Changed: the key now says "Mark size: level" and "Ring size: HK
volume" (app and design); the image position and the formula are in the 10.6 table; a new screenshot, `speakers-delay`,
shows the delay rings with a non-zero delay. **A second meaning test after the change is not done**: until it is done, the
two size encodings have an unproven meaning. The test with 3 reviewers is not done either (10.17).

**COL-18 deviation (APCA by size).** The rule asks Lc 75 for sentences at 18 px and Lc 90 for captions at 15 px. The
test `COL-18 APCA by size` (`RuleTestsY`) measures the compiled tokens on page, control, raised and well:

| Token | Use | Night | Day | Rule |
|---|---|---|---|---|
| `--text-1` | Values, labels, titles | Lc 95 on the page; 75 or more on every surface | Lc 95 | 75: met |
| `--text-2` | Secondary text, 18 px | Lc 67 on the page; **under 75 on all 4 surfaces** (61 to 74) | Lc 85 on the page; under 75 on the control fill only | 75: not met in Night, and in Day on the control fill |
| `--text-3` | Captions, units, 15 px | Lc 53 on the page; **under 90 on all 4 surfaces** (47 to 82) | Lc 75 on the page; under 90 on all 4 surfaces | 90: not met in both themes |
| `--on-accent` | The label on the primary fill, 18 px, 700 | 60 or more | 60 or more | 60: met |

The test holds the list of the pairs that fall short, so it cannot grow, and holds floors: text 2 at Lc 60 and text 3 at
Lc 45. WCAG 2.2 (COL-17) is met for every text token on every surface at 4.5:1 or more (test `COL-17`). **Owner decision
2026-12-13: change the colours.** Night text 2 and text 3 become lighter, to APCA Lc 75 and Lc 60 on the page, or as near
as the token set allows; the values are recorded when they are set. The agent's earlier recommendation was to keep them
(they are secondary and caption text, and a lighter Night text 2 would come near text 1 (.94) and shrink the level step
between the roles, TYPE-33); the owner decided against it. The test moves its list and floors when the values change.

**HighBar 17 page check "empty-area" (new in 17.x): known finding, not fixed.** The check measures the share of the work
area with no content. The settings panes (Loudness, Road noise, Volume chain, the Car setup tabs and Auto-tune Level) are
66 to 81 % empty, and the start view 84 to 92 %. Reason not to fix: a settings pane has a few rows (1 to 4), and
stretching or adding rows to fill the space would add content that is not needed (TELL-13, TELL-91); the start view is a
wait or an error state, not a working screen, and one word and one action are all it needs (STATE-15). Owner decision
2026-12-13 (SPACE-13, STATE-15): keep. The settings lists are short, and extra content would have no use. The choices that
were open: (a) record the finding in `highbar.baseline.json` as a known deviation; (b) join settings panes that have few
rows into one pane with labelled groups (NAV-54, LAYOUT-31); (c) give the start view the car diagram or the last preset
as context. None of them is made. `highbar.baseline.json` is not changed.

**Open items from the review (not fixed).** They are layout or information-architecture changes that the owner has not
asked for.

- Half-empty panes: Loudness and bass, Road noise, Speakers High-pass (kept, owner decision 2026-12-13; see empty-area above).
- "+0 dB" on the loudness row: the reviewer asks for "0 dB" or no sign for zero.
- "Stock speed volume" as a stepper with Off and a level: the reviewer asks for a switch and a stepper.
- The rail label "Loudness" covers four tabs (Loudness, Road noise, Volume chain, Media effects).
- Presets: the "3 presets" heading also covers the trash section.
- Number dialog: the range text is not at the field.
- Car setup, System check error: the error "No microphone signal" is not at the rows that it blocks.
- Auto-tune Measure: the diagram has no car context.
- "Coil" and "Coil inductance (Le)" both exist as labels in Car setup, This car.
- Tune, 16 bands: handles 8 to 10 touch (the data; the bands are close in frequency).
- Auto-tune Review at 1.25: the 10k and 20k labels are close.
- The Frequency value tile at 16 bands and 1.25 shows "16.00 kHz" cut at the unit (DATA-45; not from this review).
- Not checked: the browser audit of the design pages (`design/support.js` is not in the repository), the design in a
  browser after the edits, a screen recording at 0.25 ×, the head unit, and the Undo link in a screenshot (no state with
  band history; checked by a test only).

**Final fixes of the 17.2.0 audit (2026-12-12).** The full check
(`compileDebugKotlin`, `externalNativeBuildDebug`, `testDebugUnitTest`, `lintDebug`) passes: 458 tests, 0 failed, 0
skipped, no `@Ignore`; lint 0 errors. The test exemptions "Day only" and "Night only" in COL-07, COL-15, COL-44, A11Y-09,
COMP-40 and A11Y-04 are removed, so these tests are stricter. Neutral tokens are quantised to the nearest 8-bit code whose
chroma is not above the token's (`design/tokens-to-kotlin.py`, COL-08): Night page `0A0B0C`, C .004 or less; the test
measures the compiled hex.

- Colour: Day `--text-1` .18 .004 265 (COL-07); Day `--hv-3` .995 .001 265 and `--pr-3` 1.0 0 265 (COMP-40); `--caution`
  Night .80 .12 80 (chroma not above Day, COL-15) and Day .58 .12 80 (3.13:1 on the control fill, A11Y-09, COL-44); the CVD
  pair count is unchanged (COL-28). Replaced on 2026-12-13: Night .80 .13 72, Day .58 .13 62 (10.2).
- Shape: segment track radius 28 around segments of 24 (SURF-21); dialog field radius 4 (`--r-field`); button side padding
  24 = 0.5 × 48 (COMP-38; 20 is not on the space scale).
- Car setup, tab "Display and driving" (named so on 2026-12-13; it was "Display"), in labelled groups (LAYOUT-31):
  "Controls, motion and light" (Controls, Motion, Cabin light), "Theme and text" (Theme, Contrast, Text spacing),
  "Driving and notification" (Driver side, Notification; the lock row is removed on 2026-12-13, 10.9) and "Design review only" (the
  prototype only). In the tab "This car" the heading is "Speakers and amplifier". The label is the gallery `.dhead`. A
  changed setting shows "Changed. Default: <default>" under its label and the text button "Reset" (spoken "Reset
  <setting>"); an unchanged row keeps both places, so nothing moves.
- Tune band row: "Add band" is the last band chip; "Undo" is a link in the count line with a 44 dp target; the filter type
  is a compact segment in the caption size; "Delete band" is a button with its icon (A11Y-02, COMP-60, STATE-07). The count
  ignores the Add item (DATA-44). Graph handles have the button role (A11Y-04); the band grid has stable keys (PLAT-16).
- A second start of the volume check while it runs is refused quietly; "Busy" shows only when another measurement runs
  (STATE-23).
- Words: "Run volume check" and "Run system check" (COPY-04); the error "Check that the head unit has its stock FYT
  software. Then try again." (COPY-01).
- Number styles never ellipsize and have no line limit (DATA-45, `textPolicy`); one formatter per quantity is tested
  (DATA-03).
- Tests: the Undo and Add band tests scroll the chip grid first (the Add chip is composed only in view); SURF-24 asserts
  no text inside the well at all. (The PLAT-30 and PLAT-29 driving tests are replaced on 2026-12-13 by "PLAT-30 no
  driving lock, a moving car changes nothing", 10.9.)
- Not done: the browser audit of the design pages, the device check, the APK.

### 10.24 Intuitiveness pass: Basic and Full views (2026-12-12, HighBar 17.2.0)

The owner asked to design the corrected version of three changes ("one sound state", "hide the chip detail", "plain
help"), checked against HighBar 17.2.0, and to use the head-unit data of 2026-12-12 (docs/HEADUNIT_AUDIO.md 8.8).

| Item | Decision | Rule |
|---|---|---|
| Views | Two layers, **Basic** and **Full**, as views, not modes. A new install starts in Basic. A layer never changes what a control does | NAV-11 |
| What Basic hides (10 controls, by task) | Compare: A/B/Bypass, Load to B, Save to B. Band shape: filter type, width (Q), Fine. Spectrum: Microphone, Sound chip, Hold. Sound effects: Media effects tab | NAV-62 |
| Where the controls are in Full | In the same places as before; nothing moved (the A/B/Bypass group keeps its header place) | NAV-43, PROC-47 |
| Count and way back | Header, before Save: a "Basic | Full" switch (label "Controls"), in the same place in both views, so the user can go both ways in 1 action from every screen. To its left, Basic shows the count for this screen ("7 controls hidden" on Tune; Auto-tune, Presets and Loudness 2; Speakers and Car setup 1, for A, B and Bypass) and Full shows A, B and Bypass. Car setup > Display and driving > View has the same switch and the list of the 10 hidden controls by task (owner 2026-12-12: "unable to go back") | NAV-11, NAV-62, NAV-43 |
| Change to Basic | Sets the sound to A, stops Hold, turns Fine off, clears the "B is empty" hint and moves Loudness from Media effects to "Loudness and bass", so Basic has no hidden state that changes what a visible control does | NAV-11 |
| A Full band in Basic | A band that is not a bell shows its type as text ("High shelf") in place of the type segment | NAV-11 |
| Spectrum in Basic | Off / Media; a source chosen in Full (Microphone, Sound chip) stays visible as a third option until the user changes it | NAV-11 |
| Plain labels | "Q (width)" becomes "Width (Q)"; the number entry is "Width (Q)" too | COPY-02 |
| Help | A **toggletip** (gallery): an info button after "Loudness" (both views) and after the filter type (Full). It opens on a tap or Enter and closes on Escape, a second tap or a tap outside. At most 2 sentences. No permanent help line | COMP-35, NAV-23, COPY-28 |
| Chip detail | One plain caution, "Steps of 1 dB: the head unit limits the equalizer.", with a "Details" link that opens the technical cause in a toggletip. The dotted line key is "Rounded by the head unit" (was "What the sound chip runs"). "Needs exact filters" shows only in Full | CALM-12, NAV-10 |
| Microphone step (Auto-tune) | Under each microphone the result of the level check: "Connected" / "Not connected" (USB) and "No sound: checked 12 Dec" (head unit). The lead says "You need a USB measurement microphone". With a silent or missing microphone, a caution names the fix ("Connect a USB microphone"), "Details" opens the test facts, and "Set the level" is off | TELL-67, CALM-12, A11Y-32 |
| Head-unit microphone text | "No sound from the head-unit microphone. Connect a USB microphone." replaces "Not reliable: this microphone has noise reduction." and "Try again" (the 2026-12-12 test proved silence, not noise) | COPY-07 |
| Design review control | Car setup > Display and driving > Design review only: "USB microphone: Connected / Not connected" | STATE-15 |
| Preset chooser | A dropdown menu in place (owner 2026-12-12), not a jump to Presets: the presets with a check on the one in use ("In use" or "In use, changed"), a separator, "Manage presets" (opens Presets). A pick with unsaved changes opens the unsaved-changes dialog. With the link lost, the items are off and the menu says "Link lost: a preset cannot load now." Arrows, Home, End, Escape; a tap outside closes it | COMP-66, STATE-07, NAV-43 |
| Y axis | "+12" with no "dB" (owner 2026-12-12). The unit stays in the Gain value and in the graph's spoken description | Owner decision (DATA-01 deviation for this one label) |
| No microphone | With the head-unit microphone or no USB microphone: the Level and Measure steps are off from the microphone step, the Measure start button is off with the caution, the volume check says "Needs the USB microphone. Connect one, then run the check again.", the system check counts USB only when it is connected, and the microphone spectrum draws no trace and says "No sound from the microphone. Connect a USB microphone." | TELL-67, STATE-28 |
| Level step | "Measure" is on only after the meter was inside 55–77 % once | STATE-28 |
| Microphone result | "No sound in the level check at HH:MM": the time of the check when the step opens | TELL-67, DATA-41 |
| Sound chip spectrum | Exact filters off (by the switch or the head unit) sets the spectrum to Off | COMP-06 |
| Fixed in round 2 (independent review, 14 findings) | "Open This car" and "Open Speakers" did nothing (their handlers were in a comment); number entry "Enter width (Q)", "Set width"; the Display list uses the control labels ("Width (Q)", "Fine", "Sound chip") | review 2026-12-12 |
| Open toggletip over content | An open toggletip is a floating layer (shadow and ring) and may cover the graph's axis labels or a row until it closes. The page check reports this as an overlap only while it is open | SURF-32 |

Checked: HighBar check 0 errors (7 known warnings); browser audit of Main in Night, Day and font scale 1.25 with
Basic views (Tune, a shelf band, Loudness toggletip, microphone step with Details, Display and driving) and the Full views; no page
errors; no new overlap, target or weight finding. Screenshots seen, also in grayscale.

Not done or open:
- App parity: done 2026-12-12 (474 tests). Differences: in Full on Tune with an external amp (Linked/Front/Rear shown), the
  header row has no room, so the header messages (Undo toast, save error) go to a line under the header; the preset menu
  has no arrow-key movement yet (Tab, Escape and Back work); before the microphone permission, the head-unit radio says
  "Not checked: the microphone is not allowed yet". The scripted screenshots show Basic only.
- A task test (PROC-12) and a five-second test (PROC-15) of Basic with 3–5 drivers; the tree test (NAV-52).
- Speakers words ("Surround stage") and the drawing key (TELL-91) are not changed in this pass.
- The Auto-tune target as its own first step (a possible change; the task test decides).
- The gallery page was checked by the HighBar check only; the scripted browser run did not find its frame.
- Old, not caused by this pass: at font scale 1.25 the chip "3500 −2.0" is cut in the chip grid.

### 10.25 Consistency pass: nothing moves, one-step revert (2026-12-13)

Owner: "the Saved button moves the elements beside it when it turns to a blue Save"; "why do I have to press Undo
forever to reset to the preset curve"; "find all little oversights like these". A layout probe (each control's box
before and after each action, at font scale 1 and 1.25, Basic and Full) and an independent review (22 findings) found
the rest.

| Topic | Decision | Rule |
|---|---|---|
| Save width | The reserved width is the widest label ("Saving") in the strong weight, so Save keeps one width in rest, primary and busy states | COMP-41, NAV-43 |
| Preset chooser | One fixed width (300 dp × font scale since 2026-12-13; it was 340); the name wraps to 2 lines (no cut in the middle), and its size drops to the caption size when it needs 3 lines; the chooser names the preset that plays: on B it shows the B name with the muted word "on B" (spoken ", on B"); "changed" shows in it (A, B and Bypass show in their own switch; a screen reader still hears them) | NAV-43, LAYOUT-06 |
| Revert | "Revert" in the header right of the chooser, only while the preset in use has changes; it takes room from the slot, so nothing else moves. One step back to the saved curve with Undo "Reverted to saved". Also "Revert to saved" in the preset menu, and a pick of the preset in use with changes reverts it (no dialog: Undo is the friction) | STATE-07, STATE-09 |
| Presets pane | The first button always holds its place: Load, or Revert to saved (off when nothing changed) | NAV-43 |
| Review fixes | Stale Undo cleared on edit; slot line reserved when it has its own line; cautions above the graph frozen during a drag; Save off for an unchanged read-only preset; "Set to 0 dB" in the gain entry; a new band in the widest free gap; Basic sets the spectrum to Media; rear bank and Linked state count as changes; Auto-tune "Save and use" asks about unsaved edits; reserved sub lines; a Basic line for media effects that are on; Flat read-only; Share says it shares the saved version; "B is empty" stays until the next action; "Check again" after Apply; Band on/off one width; app dialog words as the design; Notch width 2 to 20 in the app | NAV-43, STATE-07, STATE-26, COMP-41, TELL-67 |
| Not changed then | Basic → Full re-flowed the band inspector; Save on every screen; no one-step centre for the HK amp rows. All closed in 10.26 | NAV-43 |

### 10.26 Open items closed: nothing moves between views, one-tap centre (2026-12-13)

Owner: "fix the not-done items too" (the open list of 10.25). Each fix was measured in the design with the layout probe
(the box of each control before and after each action and view change, font scale 1 and 1.25, HK amp and Linked/Front/Rear)
and in the app with tests that compare the bounds.

| Topic | Decision | Rule |
|---|---|---|
| Save on every screen | The header button names its object: "Save preset", busy "Saving", state "Preset saved". On Speakers or Loudness it can no longer read as their settings (they apply at once and are not part of a preset). It keeps the width of its widest label | COPY-04, COMP-41, NAV-43 |
| HK amp rows | "Centre" after Fade, Balance, Bass, Mid and Treble: one tap to 10, with Undo "Fade centred" in the header slot. Off at the centre, never hidden. Volume has no centre; an unseen twin keeps its steppers in line | STATE-07, NAV-43 |
| Bank switch | Front and Rear each keep their own selected band; Linked uses the front one | NAV-43 |
| Basic and Full | Every control that shows in both views keeps its place and size. Basic keeps the room of the controls it hides with unseen twins: the width tile and Fine in the band row, Microphone, Sound chip and Hold next to Off and Media, and A/B/Bypass behind "7 controls hidden". A twin takes no tap, no focus and no screen-reader stop | NAV-43, NAV-11 |
| Header with Linked/Front/Rear | On Tune with Linked/Front/Rear (not the HK amp), in both views: the chooser takes the room left, "Revert" keeps its room unseen while there is nothing to revert, and the slot (Undo, cautions) has its own reserved line (superseded 2026-12-13: no reserved line, the message takes its place in the screen, 10.8). Before, Basic at font size 1.25 cut Save to "S…" in the app | NAV-43, A11Y-13 |
| Header slot from font size 1.25 | The slot has its own reserved line on every screen from font size 1.25 (the owner's setting; superseded 2026-12-13: no reserved line, 10.8). Before, the Undo toast on Speakers wrapped "Undo" to two lines. The toast text gives way first (ellipsis), so Undo and Close always show | NAV-43, A11Y-13, STATE-07 |
| Band row in Full at font size 1.25 | Type, its toggletip, Band on and Delete band fit in one row: compact segments with 4 dp side padding, 44 dp minimum and no gap; the toggletip target hangs into the free room after it; 4 dp from the trash icon to its word; Band on and Delete band are one group. Before, Delete band went to a second row | A11Y-13, COMP-38 |
| HK amp values | One value column for the rows, so "Rear 9", "Centre" and "38 of 63" keep the steppers in place (design) | NAV-43 |
| Kept as is | With Linked/Front/Rear at font size 1.25 the chooser shows only the start of a long name ("Night dri…"); the full name is in the menu and is spoken | — |
| Capture consent | One line: the caution, "Allow capture" and "Details" (a toggletip with "The sound is analysed on this head unit. Nothing is recorded or sent."). The graph no longer moves when the consent comes | NAV-43, COPY-61 |

### 10.27 Fix pass of 2026-12-13: tokens, labels and what was done differently

Source: `design/nightdrive/style.css`, `_script.part`, `Main.tpl.html`, `Tune.src.html` and the gallery, built by
`python3 design/assemble.py`. The token values are in 10.2 (colour), 10.4 (layers), 10.5 (type, tracking, fallback face), 10.7
(motion) and 10.8 (space). This record says what the pass did in a different way than the fix specification, and why.
Where it replaces an earlier record, the old text stays as history and says so.

| Item | Done as | Reason | Rule |
|---|---|---|---|
| Header message "takes all free room" | The text gets the room that the buttons leave; the short form shows when the full text needs more than 2 lines (with Revert shown at font scale 1.0 the room is about 50 to 60 px). Close is an icon button (20 dp X, 44 × 44 target, name "Close") so the text has more room. The full text is always spoken. This replaces "the toast text gives way first (ellipsis)" of 10.26 | A message is never cut (LAYOUT-06) and nothing else in the header moves | LAYOUT-06, STATE-28 |
| "N bands not confirmed" at font scale 1.2 or more | It shows in the header's reserved message line, not in a reserved line above the graph. Below 1.2 it stays in the reserved caution line (with an invisible twin). Superseded 2026-12-13: a message at every font scale, in the message place (10.8); both reserved lines are removed | At 1.25 a reserved line above the graph pushed the graph under its minimum and into the bands area | LAYOUT-14, NAV-43 |
| Caution triangle on a band chip | At the bottom-right corner of the chip (14 × 14 px, right 3, bottom 2), after the value but outside the text line, so badge and value keep one baseline | Inline after the value there is no room at font scale 1.25 without cutting digits | DATA-45, ICON-02 |
| Graph height | The bands area is 157 dp (was 133) because the count line has 2 lines ("Frequency in Hz, gain in dB", then the count and Undo), and the segments are as wide as the widest label. The graph well minimum is 88 dp × font scale (was 120); the well is about 105 to 110 dp high at font scale 1.25 with 2 cautions above it. The driving panel had the same height as the bands area (the panel is removed on 2026-12-13, 10.9) | Nothing may be cut or moved; the graph is smaller by 24 dp | COMP-15, LAYOUT-14 |
| Day band 2 and caution | ΔE_OK 8.6 (target 10) | The caution mark must keep 3:1 on s2, which limits its lightness (10.2) | COL-28, COL-18 |
| Text spacing Widest | Line height 2.0 is not reached; Widest has letter spacing +0.12 em, word spacing +0.16 em, label line 1.5 and copy line 1.8. The Display and driving rows reflow (expected for a text setting); it was looked at on Tune and on Display and driving only | Fixed 48 dp rows and controls and the 157 dp bands area would cut two-line labels at line height 2.0 | A11Y-35 |
| Not seen rendered | The preset search "no match" state (the probe could not type into the field), and the count "Not found (2×)" and "No answer in 10 s (2×)" on a second failed start retry (the design flow never fails twice) were checked in code only. The live-data simulation, the 600 ms "Trying again" and the menu and toggletip fades were checked in code and by screenshots | Not checked in a running view; not claimed | PROC-04 |
| App only, no design part | Share as file (FileProvider), the intent filter for VIEW and SEND, the audio-device callback for a USB microphone plugged in during step 1, the adaptive launcher icon with a monochrome layer, reading the stored software version, the 10 s connect timer, the probe retries | The prototype cannot show them | PLAT-53, NAV-26 |
| Header class `.head.big` | Renamed `.head.hbig`. The value style `.big` (weight 700, tracking −0.03 em) leaked into the whole header at font scale 1.2 or more, and the hidden count was squeezed. The app must check that no header style inherits a value style | A header is not a value | TYPE-04, TYPE-18 |
| Superseded records | The chooser name wraps to 2 lines and does not show an ellipsis (it replaces "Kept as is" of 10.26 and the row "Preset name cut"); the chooser is 300 dp × font scale (was 340) | A name is never cut | LAYOUT-06 |

### 10.28 The head unit as it is, and a graph for fingers (2026-12-14)

Owner, with 2 photos of the head unit (0.1.9, Tune, font size 1.25, no capture consent yet): the published design did not show
what the device shows; the graph was about 60 dp tall in Full (handles in a strip, gain labels on top of each other) and the
capture caution was one word per line. Requests: (1) depict the head unit accurately in the artifact, for tests; (2) a larger
graph, to tune with the fingers precisely; (3) no scroll while a band is moved. Version 0.1.10 had fixed the caution width
and the gain labels, but the plot in Full with no consent was still 38 dp (the well 85 dp) at font size 1.25.

| Topic | Decision | Rule |
|---|---|---|
| Prototype frame | `design/Main.dc.html` (and the Tune concept) show the whole 1333 × 800 dp panel: a plain FYT-like status bar (67 dp: home, battery voltage, clock, Bluetooth, Wi-Fi, volume, recents, back; generic outline icons) and the dock (93 dp, neutral placeholder tiles), around the 1333 × 640 dp app area. The frame is the system's (PLAT-33), review only, hidden from screen readers; its values are examples. Artboard 1333 × 800 | PLAT-33, TELL-12 |
| Start state of the prototype | As the device on first use: font size 1.25 (the owner's setting), no capture consent, Basic; Full one tap away. Design review, "Font size": 1.0, 1.25 or 2.0; the layout follows it (the review tools set it the same way) | A11Y-12, PROC-04 |
| Tune up to font size 1.3 | No scroll. The graph well takes all the room the bands area leaves. The plot (+12 to −12 dB) is at least 300 dp at font size 1.25 in Basic and Full, with and without the consent, with a message (measured from the +12 to the −12 label: app 309 dp in all 6 states, was 54 Basic and 38 Full with no consent, 166 Basic and 149 Full with the consent or with the Undo message; design 302 dp, was 114 with no consent) | LAYOUT-24, A11Y-13, TELL-83 |
| Spectrum row in the well | The spectrum key, the cautions (capture consent, "No sound", chip notes) and the spectrum controls (Live, the source, Hold) are one row at the top of the well, above the plot, not rows above the well (STATE-30: the message in the component it is about). The row has one height for the font size and the car (a control or 2 caption lines; one more control row for Linked/Front/Rear from font size 1.2; one more caption line for the "Sound chip: needs exact filters" reason), so the plot never moves when a caution, the consent or a message comes. With no spectrum and a caution, the caution takes the place of the key (the curves have direct labels); a message takes the place of the whole left part while it shows. The spectrum reaches the +12 dB line at most (0 dBFS), so no text stands on the trace | STATE-30, LAYOUT-14, SURF-24, DATA-22 |
| No consent | No spectrum is drawn, so there is no "Media, with this equalizer" key. The caution reads "Media capture not allowed." (was "Media spectrum needs the capture consent."), with "Allow capture" and "Details"; the text wraps between words in the room the buttons leave (2 lines at font size 1.25 in both views) | COPY-01, COPY-39, LAYOUT-06 |
| Plot geometry | The plot is under the row by the selected handle's radius (20 dp) and 4 dp; the frequency labels are inside the well, under the −12 dB line (the room there is one caption line and 2 dp, at least the handle's radius). The curve box is the +15 to −15 dB box of the plot (as before); the gain labels stay in the 48 dp × font size gutter (the app had 64) | DATA-39, LAYOUT-24 |
| Bands area | 2 rows after one hairline and 12 dp above and under it. Row 1: "Frequency in Hz, gain in dB" with Undo (its room kept), the count; the band chips in one row that scrolls sideways, whole chips only, each chip one width (room for "20.00k" and "−12.0"), so no chip moves when a value changes; the filter type (Full), its names broken between their words in 5 equal segments. Row 2: Band on, Delete band, the 3 value tiles (56 dp: the steppers, the label and the value) and Fine; Basic keeps the room of the width tile and Fine. Visible chips at font size 1.25: 2 in Full, 4 in Basic (was 4 in a 2 × 2 grid) | COMP-15, DATA-44, NAV-43 |
| Value in a compact tile | The heading size (22) where it reaches 26 sp × font size (16 arcmin at 60 cm; font size 1.25: 27.5 dp), else the sub-value size (28) | TYPE-36 |
| Handles | 30 and 40 dp points in a 48 dp target (design `.node`, A11Y-02), the same size up to font size 1.3; from 1.3 they grow with the font | A11Y-02 |
| Drag | The well takes every touch that no control in it took: a touch near a handle (32 dp) drags it 1:1 with the finger (the offset at which it was taken is kept; the point follows the finger after the touch slop); any other touch on the well does nothing and is taken, so no drag on the graph scrolls the screen at any font size. Nothing else moves during a drag: cautions that a drag can cause wait for its end (as before), and the chip row moves to the dragged band only when the drag ends. Fine changes the steps of the steppers and the keys, not the drag (0.1 dB and 1 Hz) | MOT-27, DATA-55, A11Y-24 |
| From font size 1.3 | The screen scrolls (A11Y-13), the controls are above the well, the plot keeps 300 dp, the bands area wraps; "More below" says that the bands follow | A11Y-13 |
| Hold | A toggle in its own segment track in both the design and the app (the app had a 120 dp button "Hold"/"Resume"); pressed while held, "Held at" beside it | COMP-15, DATA-54 |
| Basic spectrum source | Off and Media in their own track over an unseen twin of the Full control (the design showed the twin's empty track) | NAV-43 |
| Header "Controls" | Basic/Full in the caption size in the design too (the app had it; the design had the body size) | NAV-43 |
| Work area start | The work area starts at the rail, which keeps its own 12 dp inset; the 24 dp window inset is at the far side only (as the app; the design had 24 dp more at the rail side) | SPACE-06 |

Remaining differences between the design and the app at font size 1.25 (side by side, `app/build/screens` and the browser shots):

- Text in the browser is about 4 to 7 % wider than on the device: in the design the chooser name wraps to 2 lines when "changed"
  and Revert show (the 2 lines keep the 48 dp header with a line height of 1.0); in the app the name stays on one line. The
  design's header controls are 10 to 20 px wider for the same reason.
- The rail: the app's tiles are about 10 dp taller than the design's (unchanged by this pass).
- The design draws a simulated spectrum and its key "Simulated data"; the app screenshots use a synthetic frame.
- From font size 1.3 the app keeps its 2-column chip grid and the inspector beside it; the design wraps the 2 rows. The design's
  handles do not grow with the font size.
- With Linked/Front/Rear from font size 1.2 the row in the well has 2 control rows: the plot is about 250 dp at 1.25 (not the
  owner's car, which has the HK amp). With the sound chip closed the row has one more caption line (about 275 dp).
- With 2 cautions and a spectrum key, or with the expanded "Show N more", the left part of the row is taller than the row and
  covers the top of the plot at the low frequencies until it is closed (a user-opened layer).

False positive recorded for the owner (PROC-29): the browser audit reports `empty-area` 82 % on Tune B and Tune Bypass at font
size 1.0 (night). There the plot is about 1150 × 313 dp, more than half the 1333 × 640 frame, and the check treats a box of more
than half the frame as a background, so the plot counts as empty. The check is not changed.

### 10.29 Revision 12: Glass, the iPadOS 26 look and a new order (2026-12-16)

Owner, 2026-12-16: "The screens are getting too crowded. Let's minimize redundant info/texts. Remove anything the user
already knows, already being displayed visually, obvious infos. The car in the speakers tab, make its front face the top of
the screen. The app is hard to navigate, hard to find exactly where things are, hard to memorize where things are, its
layout, organization, and order does not make any sense. Make the UI and UX look and feel more like apple's current OS,
including animations." Answers to 3 questions the same day: 5 sections in the order EQ, Presets, Sound, Speakers, Settings;
remove Basic/Full and put the less-used controls under "Advanced"; the model is iPadOS 26.

This revision is binding. Where it and an earlier section disagree, this one wins. The owner agreed to the deviations in the
table "Deviations" below (HighBar AGENT-RULES: DESIGN.md wins where it records a deviation with the owner's agreement).

#### 10.29.1 Name and model

- Name of the design system: **Glass**. Themes: **Night** and **Day** (the token values of 10.2 stay).
- Model: iPadOS 26 (Settings, Music and Files on a landscape iPad): a sidebar of sections, a toolbar with glass capsule
  controls, inset grouped lists, sheets that slide up, menus that grow from their button, spring motion.
- What stays from Night drive: the colour tokens and the cabin ambient light (the owner's signature), Inter with `cv05`
  `cv08` `ss03` (SF Pro may not ship on Android; Inter is the nearest open face), the type sizes 15 / 18 / 22 / 28 / 40, the
  space scale, the radii 12 / 18 / 24 / 28 and round, the 48 dp targets, the graph and its drag rules (10.28), the band
  colours, the marks for caution and danger.

#### 10.29.2 Sections (navigation)

The sidebar has 5 sections, in this fixed order (owner): **EQ, Presets, Sound, Speakers, Settings**. Each control is in
exactly one place. Old place → new place:

| Old | New |
|---|---|
| Tune | EQ |
| Auto-tune (rail) | EQ: toolbar button "Auto-tune" opens the 4 steps in a sheet |
| Presets | Presets |
| Loudness → Loudness and bass, Road noise, Media effects | Sound → Loudness, Bass enhance, Road noise; Media effects under Advanced |
| Loudness → Volume chain | Sound → Volume (amp volume, volume offset, volume check); the chain rows under Advanced |
| Speakers → HK amp: Volume | Sound → Volume: "Amp volume" |
| Speakers → HK amp: Bass, Mid, Treble | Sound → Tone |
| Speakers → HK amp (or head unit): Fade, Balance | Speakers → Balance and fade |
| Speakers → Alignment | Speakers → Time alignment |
| Speakers → High-pass | Speakers → High-pass |
| Car setup → This car: speaker models, passive filter, amplifier | Speakers → Speakers (models); passive filter under Advanced; amplifier type in Settings → Car |
| Car setup → Head unit | Settings → Head unit |
| Car setup → System check | Settings → System check row, opens a sheet |
| Car setup → Display and driving | Settings → Display |
| Rail theme tile (Night/Day) | Settings → Display → Appearance: Automatic, Night, Day |
| Header Basic/Full | Removed. Every control is available; less-used ones are under "Advanced" in their section |

There are no tabs inside a section. A section is one page of inset grouped lists (two columns where the width allows) that
scrolls as one, except EQ, which does not scroll up to font size 1.3 (10.28).

#### 10.29.3 Shell

- **Sidebar** on the driver's side (left in this car). A floating glass panel 8 dp from the app area's edges, radius 28,
  fill `--s1` (translucent; solid with Contrast More or Reduce transparency), a 1 px `--dlg-ring` edge and `--shadow-1`
  (a floating navigation layer: SURF-04, PLAT-32). On top: the app name "Soundstage" at the heading size (22, weight 700),
  linked to EQ (NAV-51). Then one row for each section: icon (22 dp, 1.75 stroke) and label (18 sp, weight 560) side by side,
  48 dp high (more if the label wraps), radius 18, 12 dp inside. The current row: fill `--sel-fill`, icon in `--accent`, label
  `--text-1`. Width: the longest label + icon + insets, at most 232 dp × font size.
- **Toolbar** on top of the content, 48 dp: the title at the left at the heading size (22, weight 700), the free middle for
  the one message (10.28 message rules stay), the section's controls at the right as glass capsules (radius round). The
  toolbar is part of each page; the sidebar is not repeated.
  - EQ: the title is the preset name with a chevron (the document-title menu of iPadOS 26) and the word "Edited" after it
    while there are changes; the menu holds the presets (check on the one in use, "Load to B" on each row), "Revert to
    saved" and "Manage presets". At the right: A | B | Bypass (one segmented control), "Auto-tune" (mic icon and word), and
    "Save" (the primary: accent fill; off with no changes; "Saving" while it writes). No separate Revert button.
  - Presets: title "Presets"; right: "Import" (a menu: File, QR image) and "Export all".
  - Sound, Speakers, Settings: the title only.
- **Content** starts 16 dp right of the sidebar, 24 dp from the far edge, 16 dp below the toolbar.

#### 10.29.4 Components (gallery first, TELL-82)

| Component | Glass look |
|---|---|
| Section (inset grouped list) | An optional header (15 sp, weight 560, `--text-2`, 16 dp from the box edge, 8 dp above the box) with an optional trailing text button ("Reset"); a box with `--s1` fill, radius 24, no edge, no shadow; rows inside |
| Row | 48 dp (one line) or 64 dp (two lines); 16 dp inside; label at the left (18 sp, weight 450, `--text-1`); trailing value in `--text-2` and the row's control; a hairline `--sep` between rows, inset 16 dp at the leading side. A row that opens something ends with a chevron |
| Advanced row | The last row of a section, "Advanced" with a chevron that turns 90° when open; the less-used rows open under it in place (spring, 10.29.6). Open state is kept per section |
| Stepper | iOS stepper: one capsule 104 × 48 dp (two 52 dp halves, − and +, a hairline between), fill `--s2`; the value left of it at 18 sp weight 560 with `tnum` and its unit. Value tiles on EQ keep their large value (10.28) with this capsule under it |
| Switch | 52 × 32 dp capsule, on: `--accent-fill`, off: `--trk`; white knob 28 dp with `--shadow-1`; the knob slides on the spring |
| Segmented control | A capsule track `--s2`; the selected item is a thumb (`--sel-fill`, radius round, `--shadow-1` in Day, the 1 px ring in Night) that slides to the new item on the spring; labels 15–18 sp weight 560 |
| Button | Capsule (radius round), 48 dp. Primary: `--accent-fill`, `--on-accent`, weight 700, at most one per view. Secondary: `--s2` fill, `--text-1`. Destructive: `--s2` fill, `--danger` text. Plain (text) button: `--accent` text, no fill. Pressed: one fill step darker and scale 0.97 (two cues, SURF-30) |
| Pop-up button | A capsule with the current value and an up-down chevron; opens a menu (filter type, spectrum source, amplifier type) |
| Menu | A floating plate `--float`, radius 24, ring and `--shadow-1`; rows 48 dp with a leading check on the chosen item; it grows from its button (scale 0.94 → 1 and fade, spring) |
| Sheet | iPadOS page sheet: a plate 720 dp × font size wide (at most the content width), from 24 dp under the top of the app area to the bottom, radius 28 at the top corners, `--s1` solid, `--shadow-2`; scrim 0.35. Its own bar: "Close" (plain button) at the left, the title in the middle (18 sp, weight 700), the sheet's primary at the right. It slides up from the bottom on the spring. Used by Auto-tune, System check, Volume check |
| Alert | The risk and number dialogs of 10.10 stay as centred alerts (radius 28); they scale from 1.08 to 1 and fade in on the spring |
| Status | The OK / caution / danger / wait marks stay (COL-24); only exceptions have a mark (CALM-31) |

No component of Night drive outside this table is used on a new page; the gallery shows each one in Night and Day.

#### 10.29.5 Pages

- **EQ.** The graph well fills the width; no key box and no axis caption: "dB" after the +12 label and "Hz" after the first
  frequency label. The spectrum source is a pop-up button ("Spectrum: Media") at the
  top right of the well (no Hold since 10.33); the cautions of 10.28 stay in that row. Bands area under one hairline: the band chips (one row,
  scrolls sideways) and, for the selected band, Band on (switch), the filter type (pop-up button), Frequency, Gain and Width
  (value tiles), Fine (switch) and Delete (an icon button with a trash can, named "Delete band"). Linked / Front / Rear stays a
  segmented control above the bands area (not the owner's car). No "Bands 2 to 3 of 6" line and no "Frequency in Hz, gain in
  dB" line.
- **Presets.** Left: one section with a row for each preset (name, small curve, a lock icon for a read-only preset, "In use"
  or "On B" as the trailing value). Right: the selected preset: one section of actions (Load, Load to B, Rename, Share,
  Save a copy) and one with "Delete preset" (destructive). No "N presets, in the order added" line and no reason line under a
  button that is off.
- **Sound.** Column 1: Volume (Amp volume stepper; Volume offset row with the value and a chevron to Android's sound
  settings; Volume check row that opens its sheet; the Mute button fade of 10.35 is removed (10.38);
  Advanced: the Android media stream and head-unit volume rows), Tone (Bass, Mid, Treble steppers; "Reset" in the header),
  Bass enhance (switch; Gain and Frequency only while on; beside Tone since 10.35). Column 2: Loudness (Off | Sound chip |
  App; Amount, only with App; Advanced: Flat above head-unit volume), Road noise (switch; Boost amount, Maximum boost and
  "Measure road noise" only while on; Advanced: stock speed volume and the live value with Hold), Media effects under an
  Advanced row of its own section.
- **Speakers.** Left: the car drawing, **front at the top** (the 10.x drawing turned 90° clockwise: the driver on the left
  for left-hand drive), as tall as the page; the sound image point can be dragged to set balance and fade (an accelerator on
  top of the steppers, NAV-19). No key and no "Drawing, not a measurement" line under it. Right, in 2 columns (10.35):
  column 1 Balance and fade (Fade: "Front 3", "Centre", "Rear 3"; Balance: "Left 2", "Centre", "Right 2"; "Reset" in the
  header) and Time alignment (Listening seat Driver | Both; Left and Right distance steppers in cm; Advanced: the Left side
  and Right side delays in ms; 10.32); column 2 Installed speakers (one row a speaker place with its model and a chevron;
  Advanced: the passive filter; the footer "Example models: tap a speaker to set yours." while the models are the
  examples), High-pass (Head-unit output) and Sub output (not with the HK amp).
- **Settings** (13 rows with Advanced closed, NAV-58; 10.35). Column 1: Car (Amplifier: a pop-up button Built-in /
  Harman Kardon / Other, with "Choose the amplifier" only when none is found; System check: one row with its state, opens
  the sheet), Head unit (Start after ACC on; Exact filters switch; Notifications with its reason and the Android request;
  Advanced: Connection, Car protocol, "Read again", sound chip, direct chip access, media effects, media spectrum,
  microphone, the chip registers and the warning counts of STATE-50). Column 2: Display ("Reset" in the header, with Undo;
  Appearance Automatic | Night | Day; Driver side; Motion System | Reduced | Off; Cabin light Follows music | Still;
  Contrast; Text spacing; the segmented controls at the 18 sp body size), About.
- **Start view.** Unchanged in content; the rows are one inset grouped section and the buttons capsules.

#### 10.29.6 Motion (replaces 10.7 where they differ)

Springs with no overshoot (damping ratio 1, MOT-06), named by intent (MOT-46):

| Token | Spring | CSS | Used for |
|---|---|---|---|
| `--spring-snap` / `Motion.snap` | response 0.25 s (stiffness 632) | 250 ms `linear()` curve of the spring | segmented thumb, switch knob, press scale, chevron turn |
| `--spring-smooth` / `Motion.smooth` | response 0.35 s (stiffness 322) | 350 ms `linear()` curve | sheet in, menu grow, Advanced open and close, alert scale |
| `--dur-page` / `Motion.page` | 0 ms (200 ms until 0.3.6) | none: the new page shows in the first frame | change of section (iPadOS sidebar; MOT-03, MOT-25) |

Every frequent action shows its result in the first frame: the value, the selected label and the switch state change at
once; the thumb or knob then slides (MOT-03, PLAT-51). Drags on the graph stay 1:1 with no animation. Reduce motion (Motion
"Reduced" or Android's setting): springs become a 150 ms crossfade; Motion "Off": no animation.

#### 10.29.7 Words: what goes

Removed, because the screen already shows it or the user knows it: key boxes and the "Drawing, not a measurement" line;
"Frequency in Hz, gain in dB"; "Bands N to M of K"; "Used with …" lines (the dependent rows hide instead); range lines under
labels ("0 to 36", "30 to 300 cm", "From the driver's head to the tweeter"); "Example" under each speaker (one footer
instead); "Centre" buttons (one "Reset" for each section); "Media effects on: …  Show in Full view"; "N presets, in the order
added"; "Read-only" (a lock icon); reasons under off buttons; "Basic hides these 10 controls"; "All controls are shown";
"More below"; privacy reassurance in Auto-tune (COPY-61). The range of a value is said by its stepper ends and in the number
dialog. Cautions, errors, guesses ("guessed") and the age of a held value stay (DATA rules).

#### 10.29.8 Deviations (owner agreement 2026-12-16)

| Rule | Deviation | Reason |
|---|---|---|
| TELL-87 | The look follows another company's design system (iPadOS 26), on Android | The owner asked for it. The app keeps its own colour tokens, face, ambient light and graph |
| PLAT-33 / TELL-95 | The app's own components follow iPadOS 26, not Material 3 Expressive, on Android 14 | Owner request; the system components (status bar, dock, Android dialogs) keep their platform look |
| NAV-43 | A / B / Bypass and Save are on EQ only, not in the same place on every screen | A and B are EQ presets; the other sections apply at once |
| 10.26 "nothing moves between views" | Dependent rows appear and disappear with their switch; Advanced opens in place | iOS pattern; fewer rows on screen (owner) |
| PLAT-31 | The theme is no longer one tap from every screen (Settings → Display) | Owner: less on screen; Automatic is the default |
| MOT-03 | Segmented thumb, switch knob and press scale move for 250 ms after the first frame shows the result | iPadOS 26 motion, owner request; the result is never delayed |


#### 10.29.9 Choices made while building it (2026-12-16)

| Topic | Choice | Rule |
|---|---|---|
| EQ value tiles | The stepper capsule is beside the value, not under it: under it, the plot drops below 300 dp at font size 1.25 | LAYOUT-24 |
| Stepper values | 18 sp, weight 560, as iPadOS rows (below the 16 arcmin of TYPE-36 at 60 cm). The large live values stay on EQ | TYPE-36 (deviation, owner request for the iPadOS look) |
| Action labels | "Auto-tune" and "Export all" are added to the action-label list | COPY-46 |
| Band count line | "Bands N to M of K" is gone; the chip row scrolls sideways and shows whole chips only | DATA-44 (deviation: the chips are the list) |
| Scrim | The existing `--scrim` token (0.50 Night, 0.45 Day) behind sheets and alerts, not a new 0.35 value | SURF-14 |
| Day sidebar | The current row uses `--s2`, because `--sel-fill` is the panel's own white in Day; sections inside a sheet use `--s2` too | SURF-08 |
| Day plain buttons | Text in `--a-hv` (4.5:1 on the page, the sheet and `--s1`); `--accent` gave 4.26:1 | COL-18 |
| Modal layers | While a menu, sheet or alert is open, the sidebar and the page are inert and hidden from screen readers; menus open in one top-level layer at their button; a tap outside closes them | A11Y-21, COMP-09 |
| Help toggletips | Removed on Loudness, the filter type and the capture consent (Android's own consent dialog says what is captured). Kept where a caution has facts behind it (chip limit, microphone) | 10.29.7, CALM-12 |
| Display reset | One "Reset" for the Display section replaces the "Changed. Default" line on each row | 10.29.7 |
| Ellipsis | "Rename…" and "Save a copy…" keep the ellipsis: they open a dialog | COPY-26 |

Not checked in this revision: the app on the head unit, keyboard-only use, a 0.25× motion recording, the HighBar audit
pack, and the blind comparison of TELL-96 (owner to arrange).

#### 10.29.10 Owner changes of 2026-12-16 (second round)

Owner: "remove the 'live' on the eq graph. Clicking auto-tune scrolls the eq page up and down. Put the current version
somewhere. Remove 'Soundstage'. Make the left panel only show icons for more screen space for the main screen."

| Topic | Decision | Rule |
|---|---|---|
| "Live" on the graph | Removed. A moving spectrum shows that it is live; "Held" stays while Hold is on (the age of a held value) | 10.29.7, DATA-41 |
| Sheet opens without a jump | Opening a sheet moves the focus to its title without scrolling anything (`focus({preventScroll: true})`; the app area clips with `overflow: clip`, so a layer that slides in cannot scroll it). In the app, a sheet opens over the page and never moves its scroll | MOT-21, LAYOUT-14 |
| Version | Settings, last section "About": "Version 0.2.1" (the app reads its own version name; the prototype shows the same number) | DATA-59 |
| App name in the sidebar | Removed; the sidebar starts with EQ | owner |
| Sidebar | Icons only: a floating glass column 72 dp wide (8 dp from the edges), one 56 dp tile for each section with a 24 dp icon; the current tile in `--sel-fill` with the icon in the accent. Each tile keeps its section name as its accessible name and shows it as a tooltip on long press (pointer: on hover). The page title in the toolbar names the section (EQ: the preset name) | ICON-27, NAV-06 (deviation, owner request) |

Deviation (owner agreement 2026-12-16): ICON-27 asks for a visible text label on each main section. The sidebar shows icons
only; the toolbar title names the current section, and each icon has its name for screen readers and as a tooltip.

#### 10.29.11 Larger sidebar targets (2026-12-16)

Owner: "make the sidebar icons slightly bigger and more separated for easier touch targets." The sidebar column is 80 dp
wide (8 dp from the edges); each tile is 64 × 64 dp with a 28 dp icon (stroke 1.75), and the tiles are 12 dp apart (5 tiles:
5 × 64 + 4 × 12 = 368 dp, inside the 624 dp column with room at every font size). The current tile keeps `--sel-fill` and
the accent icon; radius 18 (concentric in the 28 dp column: 28 − 8 = 20, the nearest token 18). Replaces the 72 / 56 / 24 dp
values of 10.29.10.

**Changed 2026-12-17 (10.35):** the icons are 32 dp (stroke 1.75) and the tiles 24 dp apart (5 × 64 + 4 × 24 = 416 dp).
Owner: "Make the sidebar icons slightly bigger and more spaced apart". Deviation from ICON-06 (Android icon sizes 20, 24,
40, 48): 32 dp is the owner's size between 24 and 40, only for the 5 sidebar icons; the stroke stays 1.75 (ICON-03, one
recipe for the sidebar set).

### 10.30 Microphone check and calibration from a reference microphone (2026-12-16)

The tests, the verdict and the test sound are replaced by 10.42 (sweeps, level steps, the trusted range).

Owner: "Is there a way to find out the capabilities of the mic first or 'tune' it before using it as a tool for tuning the
eq?" (the owner's microphone: NEEWER LM1, a USB-A voice lapel microphone with no published response and no calibration
file); then "Add both features".

The one task: know whether the microphone can be trusted before Auto-tune, and make it trustworthy with a calibrated
microphone. Worst-case data: a voice microphone with a low cut and noise reduction, no calibration file, a head unit
without the unprocessed input. At a glance: one verdict line ("Good for timing and 200 Hz to 5 kHz", "Ready", or the
problem) and whether a calibration is loaded.

Both are in the Auto-tune sheet, step 1 "Microphone", under the microphone choice, as two rows that open a page inside the
sheet (iPadOS push: the sheet bar shows "Back" at the left and the page title; no new sheet over a sheet):

- **Check microphone** (value: the last verdict and its time, or "Not checked").
- **Make calibration file** (value: the name of the calibration in use, or "None").

One place for each control (10.29.2): the existing "Load calibration file" stays on step 1 and on Review.

#### 10.30.1 Check microphone

A page with one section of facts, then one section of 4 tests, then the verdict. The primary in the sheet bar is "Run
check" ("Check again" after a run). It needs the car quiet: the body says "Close the doors. Engine off." once, above
the tests. About 25 s.

| Row | What it shows | How | Verdict |
|---|---|---|---|
| Microphone | Android's product name, e.g. "LM1" | `AudioDeviceInfo.productName` of the chosen input | — |
| Sample rates | e.g. "48 kHz" or "44.1, 48 kHz" | `sampleRates` (empty: "Any", Android's own words for no list) | — |
| Channels | "Mono" / "Stereo" | `channelCounts` | — |
| Input path | "Unprocessed" or "Voice recognition" | `PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED` | caution with "Voice recognition": "Android may filter this input." |
| Noise floor | e.g. "−71 dBFS, 41 dB under the test sound" | 3 s of silence, RMS 100 Hz–10 kHz; the gap to the test level | OK ≥ 30 dB; caution 20–30 dB "Noisy: measure with the engine off"; danger < 20 dB "Too noisy to measure" |
| Clipping | "None" or "Clips at this level" | peak of the 3 pink-noise runs | caution at ≥ −1 dBFS: "Turn the volume down 4 steps" |
| Repeatability | e.g. "±0.4 dB" | 3 pink-noise runs of 5 s at the same level; per 1/3-octave band 100 Hz–10 kHz, the largest spread | OK ≤ 1 dB; caution 1–2 dB; danger > 2 dB "Not steady: fix the microphone in place" |
| Calibration | the file name, or "None" | — | caution "None": "Not calibrated: bass and treble are not reliable." with "Make calibration file" |

Verdict line (the first thing on the page after a run): "Ready" (calibrated and all OK); "Good for timing and 200 Hz to
5 kHz" (not calibrated, all else OK); else the first problem. The verdict and its time are kept and show on the step-1 row
and, while the microphone is not calibrated, on the Review step as a caution next to the result: "Not calibrated: bass and
treble are not reliable." (DATA-41, PSY-56: the unconfirmed value is marked where it is used).

#### 10.30.2 Make calibration file

A page with 3 steps in one list (the same step style as the Auto-tune steps). Android records from one input at a time, so
the two microphones are measured one after the other at the same place with the same sound:

1. **Reference microphone.** "Connect the calibrated microphone and load its calibration file." Rows: the connected input,
   "Load reference file" (its own file; it does not replace the calibration in use). Then "Measure reference" (primary):
   pink noise, 3 runs averaged.
2. **Your microphone.** "Put your microphone at the same place. Connect it." Then "Measure your microphone" (primary): the
   same sound, 3 runs averaged. A changed level of more than 10 dB, or the same device name as the reference, is a caution
   ("Same microphone as the reference?").
3. **Result.** The difference (your microphone − reference − reference file), smoothed to 1/6 octave, from 20 Hz to
   20 kHz, limited to ±20 dB, drawn as a curve on the graph style of EQ (no new chart style), with the range where both
   microphones had sound 20 dB above their noise (outside it the curve is dashed and the file holds 0 dB: "No data below
   45 Hz" etc.). "Save calibration" (primary) stores it as "<your microphone> from <reference>, <date>.txt" in the
   "Hz dB" text format the app loads, and makes it the calibration in use for that microphone; "Share file" exports it.
   Undo after Save (the earlier calibration comes back).

Copy rules of 10.29.7 apply: no line repeats what the page shows; numbers have units; "Example" on any prototype value.

App: Auto-tune state gains the check result (verdict, time, rows) and the calibration-maker state (step, the two averaged
spectra, the result curve); both are kept over a restart like the auto-tune result. Version 0.3.0.

### 10.31 Chip register reader (2026-12-17)

Purpose: map the sound chip's mixer and surround registers, so a later "Surround" feature can write all 4 channels
directly (owner: "I want real surround using all channels"). The reader only reads; it writes nothing to the chip.

- Place: Settings, Head unit, Advanced, after the detected rows. Off ("No direct chip access", caution) when the chip
  probe fails.
- "Read registers" reads 0x0000–0x0BFF twice (about 2 × 12 bus calls). A register whose two reads differ is unsteady
  (a meter, a volume ramp or a service write in between) and is not compared. The label is "Reading registers" while
  it runs.
- The "Chip registers" row: "Not read", "Read 1 at 14:03:05", or "Read N at …, M changed since read N − 1". Below it,
  up to 8 changed registers as rows ("0x0709", "0x00 to 0x80"); with more, "8 of M shown. The file has all."
- "Share registers": one text file, chip-registers.txt, with the changes between each read and the one before, then
  every read as a hex table (16 registers a line; "--" = failed, "*" = unsteady). The reads live until the app stops.
- Use: read, change one setting in the stock EQ app (for example surround on), read again, share the file.

### 10.32 Time alignment with no stock app (2026-12-17)

- The chip applies delays only while its surround stage is on (`docs/C32107_SURROUND.md`). The app owns that stage: Driver
  turns it on and sends the delays; Both sends 0 and turns it off. No "Surround stage" switch: it had no other audible effect
  on this car, and a switch that is needed for the delays is a step the user must not have to know.
- When the head unit turns the stage off by itself (after a call, a wake or the stock app) while Driver has a delay, the app
  turns it on again after 1.5 s, at most once in 30 s, never during a call.
- One delay a side: with the HK amp the chip's left output feeds the left front and the left rear speaker, and the chip's
  rear outputs reach no speaker. Separate front and rear delays are not possible as wired. The rows say "Left side delay"
  and "Right side delay".
- Seat and distances are kept by the app and by `com.syu.ms` (IPC cmd 30 and 32), so they come back at ACC on.

### 10.33 Road noise with the app closed; no spectrum Hold (2026-12-17)

Owner: "fix the background GPS and remove the hold button".

- **Background GPS.** Android 14 gives a closed app the GPS speed only a few times an hour, unless a foreground service
  of type location holds it. The service adds the location type while road noise is on and the location is allowed.
  After ACC on the app starts in the background; Android then allows the location type only when the location is
  allowed all the time. So the app asks for it, from the row that names it (NAV-26, PLAT-26):
  - Road noise on, location only while the app is open: under the Road noise group, a caution "Road noise stops when
    the app closes: the location is allowed only while the app is open." with the button "Allow all the time".
  - The button sends the Android request (Android opens its own location page). When Android shows nothing (refused
    before), the button opens the app's Android page.
  - The permission is read again each time the app comes back. If Android refuses the location type, the service keeps
    its other types and the caution stays.
- **No spectrum Hold.** The Hold button and the "Held at" tag leave the EQ graph well. A moving trace is enough to set a
  band; the auto-tune measures with the microphone. Hold stays on the road-noise live value and the auto-tune level bar.

### 10.34 A more accurate volume check (2026-12-17)

Owner: "yes, make it more accurate, design first. fyi, i will be using the mic i got" (the USB lavalier microphone).
The earlier check played one 63 Hz tone at −6 dBFS at 4 volumes, with one recording at each. Its limits: a clip between
2 steps 8 volumes apart; music peaks 6 dB above the tone; one frequency only; noise read as distortion; a microphone that
distorts read as clipping.

- **Tones.** 2 tones, one after the other at each volume: 63 Hz and the largest EQ boost between 100 Hz and 4 kHz (the
  curve that plays; 1 kHz when no boost is larger than 1 dB). Both at −1 dBFS, near the peaks of mastered music. The
  text before the run names both tones ("63 Hz and 250 Hz (the largest EQ boost)"). The dialog says the tones are loud.
- **Volumes.** 8: 12, 20, 24, 28, 30, 32, 34, 36. The step is 2 volumes near the top, where clipping starts. About 1 minute.
- **Averaging and noise.** At each tone 3 recordings of 16 384 samples, averaged in power. Before the first tone, the
  same recording with no tone: its power at each harmonic is taken off. When the noise at the harmonics would hide 1 %
  distortion, the step says "Too noisy to measure" (no mark) and the check goes on.
- **Microphone overload.** A sample at −0.2 dBFS or more is the microphone's full scale: the step says "Microphone
  overloads" (caution) and the check stops; nothing louder is played. The result asks to move the microphone away from
  the speakers. A small lavalier microphone can also distort before its full scale; the check cannot see that.
- **Clip or slow rise.** A step above 3 % stops the check, as before. When the step before was already 1.5 % or more and
  the distortion did not reach 2.5 times it, the rise is slow: the row says "Distorts at 63 Hz: 3% distortion" and the
  result says the cause is probably the speakers or the microphone, not clipping (guessed, PSY-56). The offset suggestion
  stays: a lower offset lowers both. A jump says "Clips at 63 Hz: 6% distortion".
- **Rows.** Each step shows the larger distortion of the 2 tones; a clip names its tone. Steps after the stop say
  "Not played". The row on Sound says "Clips above 32", "Distorts above 32", "Measured up to 30" or "No clipping".
- **Offset.** Unchanged: the offset and the volume set the same chip register (C32107_DSP §2.1), so volume 36 after the
  offset equals the last clean volume in register units. The 2-volume steps make the suggestion up to 6 volumes more
  exact than before.
- The prototype has 3 faults for the states: "Volume: slow distortion", "Volume: microphone overloads", "Volume: too
  noisy". The sheet body keeps the height of each part (no part shrinks over the next).

### 10.35 Road-noise measurement, road-noise line, mute fade, a page check (2026-12-17)

Owner: "Build it there. When road noise is active, I want to see its live eq curve change on the eq page. Overlay the
frequency range and gains its adding. Make it a fine- dashed line so it is distinguishable but not distracting. Also
implement the mute fade with adjustable fade time (0s-1s). Check all pages except EQ page. [...] Make the sidebar icons
slightly bigger and more spaced apart".

- **Measure road noise** (Sound, Road noise, a row with its state; opens a page sheet like the volume check). The app
  records the cabin noise with the USB microphone at 30, 50, 70, 90 and 110 km/h. It records a speed by itself when the
  GPS speed stays within 3 km/h of it for 10 s; it plays nothing, and the driver does not touch the screen. Each row
  shows the bass noise (20–200 Hz, the band that the boost acts on) compared with 30 km/h; before a run the rows have no
  value (TELL-48), while a speed records the row says "Recording, 6 s left". With 3 or more speeds the sheet fits the
  rise per doubling of speed (least squares on log2 of speed) and gives the boost amount that puts back half of it
  (0.5 dB per dB, ACOUSTICS.md §7): amount = 0.5 × rise ÷ 6.02 dB × 100 %, rounded to 10 %, 0 to 100 %. "Set boost to
  60%" sets Boost amount, with Undo; the Boost amount row then shows "Measured 17 Dec" (the age of a held value). The
  result says that it is for one road ("Measured on one road. A rougher road is louder."). The measurement goes on when
  the sheet closes; the row on Sound says "Measuring". It needs the microphone and the location; each refusal shows at
  its cause in the sheet.
- **Road-noise line on the EQ graph.** While road noise adds 0.5 dB or more and the EQ is not bypassed, the graph shows
  the low shelf that the app adds (120 Hz, Q 0.7, the live gain) as a fine dashed line (1.5 px, dashes 3 and 3,
  `--text-2`) from 0 dB, drawn only where it adds 0.1 dB or more, so the line shows the range. The label "Road noise
  +4.1 dB below 120 Hz", with a short dashed sample, sits under the +12 dB line at the left, where the curves seldom go.
  The Total curve does not include it (it does not move while the owner edits; AUDIT.md). The graph's spoken summary
  adds "Road noise adds +4.1 dB below 120 Hz at 62 km/h." The line follows the speed like the Sound page value; no band
  colour (those name bands).
- **Mute button fades and pauses** (removed in 10.38) (Sound, Volume, a switch; Fade time 0.0 to 1.0 s in 0.1 s steps while on, default
  0.3 s). The steering-wheel Mute button fades the sound out over the fade time and pauses the source; a second press
  plays and fades in. 0 s is an instant cut. The way: MUTE_FADE.md §2 (the head unit opens the app's key entry on the
  Custom key; the service ramps the chip volume registers, holds silence with cmd 92 and pauses with main cmd 133). On
  turning it on, the app sets itself as the head unit's custom application (main cmd 185) and puts back the earlier one
  when turned off. One line under the group while on: "In the steering-wheel settings, learn the Mute button again as
  Custom." (a step that the app cannot do). Nothing happens during a call or with the reverse camera.
- **Sidebar.** Icons 32 dp, tiles 24 dp apart (10.29.11).
- **Page check** (HighBar 19.0.0 audit pack, all rules, Presets, Sound, Speakers, Settings, System check and Volume check;
  `highbar-audits/2026-12-17-pages.md`). Changes:
  - Sound: Bass enhance moved beside Tone; the Road noise rows stay in the first view at font size 1.25 (LAYOUT-05).
  - Speakers: the right side in 2 columns; labels stay near their values and the speaker models show in the first view;
    the section is "Installed speakers" (not the page title again) (LAYOUT-05, LAYOUT-17, DATA-10).
  - Settings: 13 rows: Connection, Car protocol and "Read again" under Head unit, Advanced; System check in Car;
    Notifications in Head unit; the warning counts move from the System check sheet to Head unit, Advanced (NAV-58,
    CALM-01). The Amplifier line "Found by the system check" goes (it contradicted "Not run"; DATA-08). The Display
    segmented controls use the body size (TYPE-11). Display "Reset" has Undo (STATE-07).
  - Presets: the preset in use has no Load row ("In use" says it; Revert stays in the EQ title menu; NAV-07, TELL-84); the
    curves line up in one column (a fixed trailing slot).
  - Text actions: on = accent at weight 560, off = `--text-3` at 450, so they differ in grayscale (TELL-84).
  - Advanced opens at once and fades in (opacity, 200 ms); no height animation (MOT-17). Menus grow from 0.94 (MOT-05).
  - Volume check rows have no value before a run (TELL-48). Path texts ("Settings, then Car, then Amplifier") go; the
    row or a button opens the place (COPY-30).
- **Not checked:** the app on the head unit, TalkBack, a keyboard, 200 % text and forced colours (A11Y-29, A11Y-12); the
  blind comparison of TELL-96; a GPS run and the microphone on the road; the Mute key entry latency (MUTE_FADE.md §4).

### 10.36 The version in the sidebar (2026-12-18)

Owner: "show on the app the version number. Subtle". The version shows as "v0.3.6" at the foot of the sidebar, on every
section: caption size (15), `--text-3`, tabular figures, centred, no target and no tooltip; spoken as "Version 0.3.6". The
tiles keep their places at the top. (Until 0.4.1 Settings, About also had a Version row; 10.43 removed it.)

### 10.37 The stage that clips; road noise at any speed (2026-12-18)

Owner: "Yes add that" (a Volume check step that finds the stage that clips and suggests an HK amp volume) and "Its going
to be hard hitting and maintaining those speeds when measuring road noise".

- **Stage that clips** (Volume check, only with the HK amp, after a clip, when the amp volume is read and the clip is not
  at the first volume). The check sets the amp volume 6 steps lower and plays the clipping volume again (2 tones).
  - Clean (3 % or less): the amp or the speakers distort first. The check then plays volume 36 at amp volumes 6, 8,
    10 … steps lower (at most 8 tries, never below 0) and stops at the first that is clean. The result: "The amp or the
    speakers distort first: with the amp volume 6 steps lower, volume 34 has no clipping. At amp volume 30, volume 36
    has no clipping (measured)." The Amp volume row of the volume chain gets "Apply this amp volume" (2 taps, as the
    offset; then "Restore 38 from 18 Dec"); the offset row has no suggestion (a lower offset also lowers the head-unit
    signal; the amp volume keeps it high). When no try is clean, the offset suggestion stays.
  - Still clips: the head unit clips first. "The head unit clips first, above volume 32: with the amp volume 6 steps
    lower, volume 34 still clips. Apply the offset." The Amp volume row says "A lower amp volume does not stop this
    clipping."
  - The section "Stage that clips" under the volume rows has the rows "Amp volume 32, volume 34" and "Amp volume 30,
    volume 36" with their distortion, as the volume rows. At the end the check sets the amp volume and the head-unit
    volume back (also on Stop and on an error). The text before the run says so. Progress counts 10 steps with the HK
    amp. The row on Sound says "Amp volume set" after the amp volume is applied.
  - Why 6 steps: the clip is at most 2 volumes (4 register units) above the last clean volume; 6 amp steps are
    probably more than that (guessed: the dB size of one amp step is not published, PROTOCOL.md §6).
  - The prototype fault "Volume: head unit clips" shows the second result.
- **Road noise at any speed.** The driver does not hold a speed. The app sorts each second into 5 speed ranges:
  25–40, 40–60, 60–80, 80–100 and 100–125 km/h. A second counts when the GPS speed at its start and at its end is in
  the same range and at most 3 km/h apart (no hard acceleration: the engine is louder then). 10 s fill a range, in any
  order and not in a row. Each row shows "4 of 10 s" while it fills (the wait mark on the range of the speed now), then
  the rise over the slowest full range ("Reference"). The section is "Bass noise, compared with the slowest range". The
  fit uses the mean speed of each range (least squares on log2 of speed, with a free offset), 3 full ranges or more;
  the amount rule is unchanged (10.35). Text before the run: "Drive as usual: the app records each second at a steady
  speed, 10 s in each speed range below, in any order."
- App 0.3.8.

### 10.38 The Mute button fade is removed (2026-12-18)

Owner, after a test in the car with app 0.3.8: "While on the eq app and i press the mute button, the app disappears and i
have to press the mute button again to mute. When on carplay app and i press mute button, the screen flashes and the mute
fade works. If mute fade cannot be implemented as stock without any issues then we remove the feature".

- Both faults come from the head unit's Custom key, the only way the app gets the key (MUTE_FADE.md §1):
  - The service `com.syu.ms` starts the custom application with `startActivity` on each press, so the screen over the
    current app (CarPlay) changes for a moment: the flash.
  - When the custom application is already on top, `com.syu.ms` switches back to the app before it and starts nothing:
    the app goes away and nothing mutes.
- The app cannot change either: `com.syu.ms` sends no key broadcast and has no key callback. So the feature goes.
- Removed: the switch "Mute button fades and pauses", Fade time and the line about the steering-wheel settings (Sound,
  Volume); the key entry activity (the launcher is MainActivity again); the toggle in the service.
- Once after the update, when the setting was on: the app releases the held silence (cmd 92), turns the setting off and,
  while the head unit still names this app as the custom application, puts back the application from before (main cmd
  185), when one was saved.
- The owner learns the wheel Mute button as Mute again in the steering-wheel settings (the stock mute, with the stock
  ramp and volume bar).
- App 0.3.9.

### 10.39 The read-only preset is the stock equalizer backup (2026-12-21)

Owner: "the read only tune should be the one from the last one from the stock eq app i told you to save before as a
backup".

- Fault: the read-only preset "Head-unit equalizer" was read again at each start. The app writes its own preset into the
  same 16 bands, and the head unit keeps them, so after the first apply the read-only preset was a copy of the owner's
  preset (for example Auto-tune), not a backup.
- Now the read-only preset is "Stock equalizer, <day>". The app stores it once, at the first read, before it writes to the
  head unit, and a later read never replaces it. For an install from before 0.3.10 the first read is lost, so the preset
  is the read of the stock equalizer app on 5 Dec 2026 (`docs/HEADUNIT_AUDIO.md` 8.2: 16 bells, all cut 1 to 4 dB, "All"
  mode). The day in the name is the age of the held value (DATA-18).
- "Show the head-unit equalizer" (first start) and "Keep the head-unit equalizer" (after a software update) still load
  the head-unit equalizer as the last read found it. It shows on top of the stock preset: when it differs, the title says
  ", changed", and Save makes a copy. These changes have their own store, so they never replace the unsaved changes of
  the owner's preset.
- The start view says where the backup is: "The app keeps it as the read-only preset “Stock equalizer, 5 Dec”."
- App 0.3.10.

### 10.40 Custom 1, 17 Dec, the start preset and A/B (2026-12-21)

Owner: "blue dec 5 as the read only and rename is custom 1. leave red dec 17 as it is but make it the default on start
up. the default on start up should be the last one active before shut down. A and B should not contain the same tune."
(The colours are those of `docs/eq-history/eq-curves.png`.)

- The read-only preset of 10.39 is named "Custom 1" (the 5 Dec curve of the stock equalizer app). The owner chose the
  name, so the day is not in it; the day stays in this record and in `docs/HEADUNIT_AUDIO.md` 8.2.
- "Auto-tune 17 Dec" (owner 2026-12-21, App 0.3.13: "Rename 17 dec as Auto-tune 17 dec. Attached is the actual eq
  curve. Make sure doing any updates preserves all settings and presets"): the owner's own auto-tune result, exported from
  the head unit (`docs/eq-history/Auto-tune_17_Dec.soundstage.json`), with its own id (`p1797536897502`). It replaces the
  0.3.11 "17 Dec" curve that was taken from the 17 Dec log. When the head unit holds the preset already, that copy stays
  as it is, with any later edit, and no second copy is made. It is added only where it is missing, once, and does not
  come back after a delete.
- Start: the app loads the preset that was in use before the shut-down (stored at each load, with commit()). At the
  first start after the update it puts "Auto-tune 17 Dec" on A one time, but not when the preset in use has unsaved
  changes and not when "Auto-tune 17 Dec" is on B: then A stays as it was. When the stored preset is gone, A gets
  "Auto-tune 17 Dec", or the first other preset.
- An update keeps every preset and every setting: the presets file and the settings are only added to, never cleared
  (test `UpgradeKeepsDataTest` with the data as 0.3.8 stores it). The APK is signed with the same key, so it installs
  over the old one with the data kept.
- A and B never hold the same preset. The preset on A has no Load to B: the menu shows its check only, and Presets shows
  "On A", off.
- B keeps its preset (owner 2026-12-21, App 0.3.12: "the default should be loaded to A. Anything loaded to B should stay
  in B so i don't have to keep loading presets to B all the time"). B changes only by Load to B or when its preset is
  deleted; it stays over a shut-down. So the preset on B cannot be loaded to A: in the menu its row is off with "On B",
  and in Presets its Load row is off. The start preset always goes to A; when it is the preset on B, A gets "17 Dec", or
  the first other preset. (0.3.11 emptied B instead; that is withdrawn.)
- Fault fixed on the way: after the head unit was read, the read-only "Flat" preset fell out of the list.
- App 0.3.11.

### 10.41 Room effect (2026-12-22)

Owner: "i want the music to sound like it's from a live big, open stadium or a quiet studio or a home theatre, etc... can
it be done?" Then: "For Studio, I want it to sound clean, tight and professional like I'm listening at a playback in a big
expensive recording studio. For stadium, I want to it to sound like I'm actually the the venue listening to a live
concert, seated in the middle, center." Then: "implement them".

- Where: Sound, Media effects, a "Room" row with a pop-up (6 options: a pop-up, COMP-66). Each option has a short sound
  description under its name in the menu. Off at the first start and after an update. Amount (10–100 %, steps of 10,
  default 50 %) and Size (50–150 %, steps of 10, default 100 %) are under the section's Advanced row, only while a room is
  on (10.29.2).
- Options, in a fixed order from small to large (COMP-67):

  | Option | Description in the menu | Decay | Echo level at 100 % | Room size | Diffusion | Tail |
  |---|---|---|---|---|---|---|
  | Off | — | — | — | — | — | — |
  | Studio | Dry and exact, as a control room | 0.25 s | 25 % | 150 | 1000 | bright |
  | Home theatre | A living room, a little wider and softer | 0.6 s | 40 % | 400 | 1000 | a little dark |
  | Club | A small live venue, warm and thick | 1.2 s | 50 % | 550 | 900 | dark |
  | Concert hall | A large hall with a long, smooth tail | 2.2 s | 63 % | 900 | 1000 | smooth |
  | Stadium | A live show from the centre seats | 3.0 s | 80 % | 1000 | 300 (separate echoes) | darkest |

  Amount sets the echo level (−6 dB at 50 %). Size multiplies the decay, the room size and the delays. The values are
  first guesses; the owner tunes them in the car.
- Studio is almost dry: a treated control room has almost no echo. The "clean and tight" sound comes mostly from a
  measured curve (Auto-tune) and the time alignment, not from this effect.
- Engine: the Android insert environmental reverb (NXP, `libreverbwrapper.so`, UUID `c7a511a0-a3bb-11df-860e-0002a5d5c51b`;
  `docs/evidence/state/dumpsys_audio_flinger.txt`) on session 0, the output mix. For session 0 Android takes the
  auxiliary reverb when no implementation is named, and an auxiliary reverb changes nothing; so the app names the insert
  one through the 4-argument `AudioEffect` constructor that the SDK hides (reflection). The insert reverb adds the echo
  to the music, and the music stays at full level.
- Limits of this reverb (AOSP `EffectReverb.cpp`, android14-release): it does not use the reflections level, the
  reflections delay or the reverb delay, and the decay is at most 7 s. So no option has a separate first echo after a
  pre-delay (the "echo back from the stands after about 0.2 s" of the plan is not possible); the app sends these values
  for other reverbs. The output is stereo: with the HK amp each rear speaker plays its front speaker's signal, so no echo
  comes only from behind (10.32).
- Reach: only what plays through the Android mixer (Android apps and CarPlay, source 10). Not the radio and not
  Bluetooth music: they go straight to the sound chip (`docs/HEADUNIT_AUDIO.md` 2). Navigation prompts and Siri get the
  echo too, because the effect is on the whole output. The footnote under the section says this while a room is on.
- Clipping: the music and the echo together can go above full scale. While a room is on, the app lowers the music
  before the reverb with the DynamicsProcessing input gain: up to 1, 2, 3, 4 and 5 dB (Studio to Stadium) at Amount
  100 %, scaled by Amount, in 0.5 dB steps (guessed values). The footnote gives the value ("The music is 2.5 dB lower, so
  the echo does not clip.").
- States: Android refuses the effect → a caution at the section, "The room effect does nothing on this head unit: Android
  refused it on the output." Another app takes the effect → the same caution. Not tested on the head unit.
- No crowd sound is added: it would be a recording that the app adds, not the owner's music.
- App 0.3.14.

### 10.42 Auto-tune with sweeps, a microphone test and a measured result (2026-12-22)

Owner: "do room fix. do all stages. I want the app to be able to figure out what is can about the mic and 'calibrate' is as
best as it can given the mic. Find ways to do precise, accurate, reliable, repeatable, efficient tests of/for the mic to
have alot better result in auto tuning". This section replaces the test table, the verdict and the pink-noise runs of 10.30.

The one task: a result that the owner can trust with the microphone that is there. Worst-case data: a voice microphone with
no calibration file, a gain control in it or in Android, a knock during a position, a head unit clock that differs from the
microphone's. At a glance: the range in which the microphone is trusted, and the error after, measured.

- **Clean output (the "Room fix").** While a test sound plays, the app's own effects on the output are off: the room
  effect, the compressor and the limiter. They come back after the run. Before this, Auto-tune set only the equalizer,
  loudness and tone flat, so a room effect that was on went into the measurement.
- **Sweeps, not pink noise.** One sweep: 20 Hz to 20 kHz in 2.7 s, then 0.75 s of silence, at −15 dBFS peak. The division
  by the sweep gives the impulse response (A. Farina, AES 122: better signal to noise, and the distortion apart from the
  response). Pink noise stays only for the Level step, where a steady sound is needed. Before the first sweep the app plays
  1.5 s of very quiet noise, because the head unit un-mutes the app about 0.9 s after a sound starts.
- **A position** is left, right, left, right (17 s; the first one also 10 and 20 dB lower, 24 s). The app checks each one by
  itself: the repeats differ by more than ±1 dB → measured again, up to 2 times, and the closest pair counts; still not
  steady → it counts less; clipped → again 6 dB lower; samples lost or no sweep → again once. The clock difference of the
  microphone is measured and taken out. The line under the count says it: "Position 2 is steady to ±0.4 dB".
- **Bass and treble of both sides.** Below 120 Hz the two sides are added with their phase (they can cancel at the head);
  above 250 Hz their powers are added.
- **Check microphone**, about 25 s: 3 s of silence, then 3 sweeps at the measuring level, 1 at −10 dB and 1 at −20 dB.

  | Row | What it shows | OK | Caution | Danger |
  |---|---|---|---|---|
  | Noise floor | "−71 dBFS, 41 dB under the test sound" | ≥ 30 dB | 20–30 dB | < 20 dB |
  | Clipping | "None" | under −1 dBFS | from −1 dBFS | — |
  | Repeatability | "±0.4 dB" (1/3 octave, 100 Hz–8 kHz) | ≤ 1 dB | 1–2 dB | > 2 dB |
  | Level steps | "20 dB down reads 19.8 dB" | ≤ 1 dB off | 1–2.5 dB, or hidden by the noise | > 2.5 dB: "The microphone or Android changes the level. Turn off its noise reduction or gain control." |
  | Frequency limits | "38 Hz to 16 kHz" | found | — | none |
  | Distortion | "0.6 %" (300 Hz–3 kHz) | ≤ 3 % | > 3 % | — |
  | Calibration | the file, or "None" | loaded | none: "Bass and treble are not trusted without it." | — |

  When the level steps are more than 1 dB off, the check tries the other Android input path (Unprocessed or Voice
  recognition) and keeps the better one for this microphone. "Voice recognition" by itself is no caution any more: the
  level steps show whether the path changes the sound. The limits and the distortion are of the car and the microphone
  together: the app cannot separate them.
- **Trust.** Each 1/24-octave column has an uncertainty in dB: the calibration (its own table, or a guess for a small
  microphone with no file), the repeats, the noise and the level steps. The range around 1 kHz with 3 dB or less is
  "trusted". With no file this is about 200 Hz to 5 kHz (guessed). The verdict says it: "Trusted from 200 Hz to 5 kHz". The
  correction gets smaller as the uncertainty grows and is 0 from 4 dB; where the positions differ, it is smaller too.
- **What software cannot do:** a test with only one unknown microphone cannot show its bass and treble response, because
  the car's own response is unknown too. That needs a second microphone. So the calibration page has two references:
  - *Calibrated microphone* (as 10.30.2, now with sweeps).
  - *Phone recording*: the phone records the test sound at the driver's head, and the app opens the file (M4A or WAV). The
    level steps in the recording show a gain control in the phone; then it is refused. A phone has no file either, so this
    is a second opinion: half of the difference is corrected, and the uncertainty is the larger of 1.5 dB and about 0.8 of
    the difference (guessed). Where the two agree within about 3 dB, the range is trusted.
- **A calibration belongs to one microphone** (Android's product name). With another USB microphone it is not used: "Not
  used: this file belongs to LM1." A file from an earlier version stays in use with each microphone. A file that the app
  makes has a third column, the uncertainty.
- **Fit.** All bands are fitted together (frequency, gain, width), one more at a time while the result gets better, 8 at
  most, boost at most +3 dB. A dip narrower than half an octave is an interference and is not boosted. With the 1 dB steps
  of the head-unit service the fit uses whole decibels.
- **Checked result.** After position 5 the new EQ goes on and the place is measured again ("Checking the result"). "Error
  after" is then a measured value. When the change is not what the bands promise (over 0.7 dB), the place is measured
  without the EQ again: this shows whether the microphone moved. When it did not, the bands are solved again and measured,
  and the better ones stay. A target or calibration that changes on Review gives other bands: "Predicted after", "Not
  measured with this EQ." and the button "Measure the result".
- **Left and right** (Review): the arrival difference at position 1 ("Left 1.2 ms early") with "Set delay" (the driver seat
  and the distances, with Undo), and the level difference 300 Hz–3 kHz as text. Both need no calibration: the same
  microphone hears both sides.
- **After an update:** the result, the calibration, the presets and all settings stay. Positions of an unfinished pink-noise
  run, an old check and half-made calibrations start again, because they cannot be compared with sweeps.
- The thresholds and the guessed microphone table are first values; nothing here is tested on the head unit yet.
- App 0.4.0.

**One result for each microphone, and the check by itself (2026-12-22, App 0.4.1).** Owner: "Can't the app do that by itself?
What if u use a different usb mic?" and "Add those and do the corrections".

- The app keeps the check result, and the better input path, for each microphone by Android's product name (the newest 8).
  "Check microphone" shows the result of the microphone that is connected and chosen; a microphone with no result is "Not
  checked". Two microphones with the same product name share one result.
- "Start measurement" with a microphone that has no result checks it first, at position 1, about 25 s: "Checking the
  microphone", "The app checks a new microphone first." Then position 1 starts by itself, and the verdict shows under the count.
  Connecting a microphone never starts a sound (PLAT-57).
- A verdict with a danger mark stops the run once and says why: "Too noisy to measure. Start again to measure anyway." The
  result is kept, so the next start measures (the driver decides). A caution does not stop the run.
- Positions that another microphone measured are not mixed: the measurement starts again at position 1 and says "Another
  microphone: measuring from position 1".

### 10.43 Everything in view: one arrangement, no "Advanced", no repeated words (2026-12-22)

Owner: "Audit the whole app against highbar. Do not add irrelevant, obvious, redundant, unnecessary info/text. Check the
arrangement, order, and organization. I should be able to find things intuitively, efficiently, reliably and fast. I don't want
to be clicking or scrolling too much to find something." The audit with all findings: `highbar-audits/2026-12-22-whole-app.md`.
Where this section and an earlier one disagree, this one wins (10.29.2, 10.29.4, 10.29.5, 10.35, 10.36, 10.40, 10.41, 10.42).

The one rule: with the owner's car, at font size 1.25, each section shows all its controls in one view, with no scroll and no tap,
while the switches that add rows are off. No row is named "Advanced". A row shows only while it does something.

**Where things are**

| Section | In view, in this order |
|---|---|
| EQ | Toolbar: preset menu, Undo (an icon, always in the same place), A / B / Bypass, Auto-tune, Save. Graph: the one message or the cautions at the left of its top row, the spectrum source at the right. Row 1, which band: the chips (number and frequency), Add band, Band on, Delete. Row 2, its values: filter type, Frequency, Gain, Width, Fine |
| Presets | Left the list; right the actions, always the same 5 rows (Load, Load to B, Rename…, Share, Save a copy…) and Delete preset, off when not possible. Toolbar: Import (one picker for a file and a QR picture), Export all |
| Sound | Column 1: Volume (Amp volume, Volume offset, Volume check), Tone (Bass, Mid, Treble), Bass enhance. Column 2: Loudness (with App: Amount, Flat above head-unit volume), Road noise (on: Boost amount, Maximum boost, Measure road noise; Stock speed volume while road noise is off or while both are on), Media effects (Room, with a room: Amount, Size; Night compressor; Limiter) |
| Speakers | The car; column 1: Balance and fade, Time alignment (Driver: the 2 distances, each with its delay), High-pass (and Sub output without the HK amp); column 2: Installed speakers, with Passive filter as its last row, then Rattle check |
| Settings | Column 1: Car (Amplifier, Driver side, System check), Head unit (Start after ACC on, Exact filters, Notifications, Diagnostics); column 2: Display (Appearance, Motion, Cabin light, Contrast, Text spacing) |

- **Rows that open rows** are only two, and each says what is inside: "Passive filter" and "Diagnostics".
- **Volume offset** is a stepper (2 % a tap) in the row: it no longer opens Android's settings. The value shown is the head unit's echo.
- **Media gain correction** shows only while exact filters are off: with them on it does nothing.
- **Gone from the screen:** Android media stream (its caution stays), Head-unit volume, the "Now" row of road noise with its Hold
  (the road-noise line on the EQ graph says the boost), Settings About (the version is in the sidebar), the warning counts (they
  are in the shared register file, STATE-50), the gain on the band chips (on the graph and in the Gain tile).
- **Back** goes back one page in a sheet; from a section that a row opened ("Open Settings") it returns to the section before.

**Messages on EQ.** The one message of 10.28 is in the top row of the graph, not in the toolbar: with a long preset name the toolbar
left it one letter per line. A deleted band has one Undo, the one in the toolbar.

**Sheets.** The title stands in the middle of the sheet and never moves. Before a run: what to do in 2 to 4 short sentences, no empty
rows. After a run: the result and what to do next first, the measured rows last. Auto-tune: the calibration in one row (Load, Make,
Remove); Save to B beside Save and load in the bar; the target curve is a segmented control (Car, Flat, Warm); "Set delay" says
the distances that it sets. A new run keeps the old result until it has its own (STATE-07).

**Words.** A line that repeats a label, a button, a mark or a number beside it is not there. The dialogs say only what their sheet does
not.

**Tokens and components.** Night `--s1` L 0.225 (was 0.215): a section is ΔE2000 3.1 from the page with 1 % flare (SURF-08; was 2.6), and
the sections in a sheet 3.2 from the sheet. A secondary button on a `--s2` ground (a dialog, a section in a sheet) has the `--sel-fill`
fill (COMP-43). Menus are as wide as their longest item, 240 dp at least. The app's band chip is the gallery's (TELL-82), an off band
has a ring in place of its disc. Its caution mark has its own room at the end of the chip (until 0.4.1 in the corner). The level bar of
Auto-tune is `--s2`, its target zone `--s3` with a 2 px `--text-3` mark at each end: the marks that the instruction names. The sidebar icons in the app are the design's: equalizer sliders for EQ, a loudspeaker with waves
for Sound (ICON-12).

**Kept, with the reason:** the speaker marks on the car change size with the level (TYPE-38 asks for a key): owner 2026-12-06. A
tap on a value opens the number entry with no visible sign (COMP-43): an accelerator on top of the stepper and the graph (NAV-19).
The preset search takes no typing errors (COMP-64): it shows only from 8 presets on. The empty-area warning of the page check
(limit 65 %) on Sound and Speakers at font size 1.0: fewer rows, as the owner asked.

**Not checked:** the head unit, TalkBack, a keyboard, motion at 0.25× speed, tests with people (TELL-96, NAV-52).
App 0.4.2.

### 10.44 The default amp volume is 50 (2026-12-22)

Owner: "Set default hk amp volume to 50". Until 0.4.2 the app had no default: it showed the amp's own value (38). Now the app sets
the volume of the HK amp to 50 (of 63) one time, when the amp has reported its value. After that the amp's value is the owner's:
a tap on the stepper, "Apply this amp volume" or the car itself; the app does not set 50 again. A write that the amp does not read
back is sent again at the next start. No text on the screen. App 0.4.3.

### 10.45 Rattle check: which bass notes shake the trim (2026-12-22)

Owner: "what about rattling interior plastic trim panels?", then "Go" to the proposal. The volume check cannot answer this: it plays one
bass tone (63 Hz) and looks at harmonics 2 to 5; a rattle is many short impacts, mostly far above them.

- **Place.** Speakers, the row "Rattle check" under the installed speakers: the column with free room, beside High-pass, the setting that
  helps against a bass rattle. A page sheet, as the other checks.
- **Test.** The background noise first, then the same sweep 2 times: 30 to 250 Hz in 12 s, 6 dB under full scale, both sides, at the
  "Test volume" (a stepper, 10 to 36; at first the volume now). The EQ and the high-pass stay on: the check hears what the owner hears.
  The app's media effects are off. The volume goes back at the end, after Stop and after an error.
- **Buzz.** For each moment the energy from 10 times the played frequency (500 Hz at least) up to 8 kHz. A rattle stands out by 10 dB from the noise and
  by 8 dB from the quiet part of the sweep, is over −55 dB from the bass, and is there **both times** at the same frequency (a door slam
  or a passing car is not). At most 5, strongest first. The limits are guesses until a test in the car.
- **Result.** "2 rattles at volume 24, 22 Dec, 18:40.", then a row for each frequency with "Play tone": the tone holds at the test volume
  while the owner presses on the panels; it stops with "Stop tone", with Close, or after 60 s. One microphone cannot say which panel, and a
  speaker can buzz too: the footer says both in 2 sentences.
- **States.** No microphone, microphone overloads, too noisy, sweep not heard, call, stopped. A run with no result keeps the old one (STATE-07).
  The result is kept over a restart.

App 0.4.4.

### 10.46 A rattle or clipping: the two checks tell them apart (2026-12-22)

Owner: "can the rattles be misinterpreted as clipping and/or distortion?", then "Go" to the proposal.

- **The difference.** Clipping is the same in each cycle of a steady tone: all the sound that it adds is on exact multiples of the tone. A loose
  panel hits a little differently each time: a part of its sound is between the multiples. The app adds the energy between them from 500 Hz to
  8 kHz (3 frames of 0.34 s), takes the background noise off, and uses its share of all the added sound: 25 % or more is a rattle,
  5 to 25 % is "cannot tell", less is regular. A rattle must be there two times, the second time against a new recording of the quiet car.
- **Volume check.** A step over 3 % whose irregular sound is strong enough to explain it is "Rattle at 63 Hz", not "Clips". The check stops there.
  It names no stage and no volume to lower: "Something rattles at 63 Hz above volume 30, so the check cannot see clipping there. Repair it,
  then check again.", with "Open rattle check". Clipping at the other tone of the same step counts first, so a rattle never hides it. When the
  app cannot tell, the step is a clip as before and the result ends with "It can also be a rattle."
- **Rattle check.** A third step plays a steady tone for each frequency found. "Probably clipping" or "Rattle or clipping" is under the frequency; a
  rattle has no word. Only rattles count in "2 rattles". With such a row the sheet has "Open volume check".
- **Limits.** A panel that hits exactly the same each time looks like clipping. A speaker whose coil rubs looks like a rattle: the footer of 10.45 says
  it. The shares are guesses until a test in the car.

App 0.4.6.

### 10.47 Rooms that differ, and an amp volume that stays (2026-12-22)

Owner: "the room presets barely sound different? are effects including but not limited to reverb, echo, etc... being used properly? what
about speaker delays? I already told you to default the hk amp volume to 50". This section replaces the values of 10.41 and the
"one time" of 10.44.

**Why the rooms were alike** (read in the AOSP source of the head unit's reverb, android-14.0.0_r1, `EffectReverb.cpp`,
`LVREV_ApplyNewSettings.cpp`; calculated, not measured):

- The reverb turns its level into a share L and gives the echo L / (1 + L)² (its own gain correction). At Amount 50 % Stadium was only 1.8 dB
  under its loudest echo, and Studio only 6 dB under Stadium. Amount did almost nothing.
- It has no pre-delay and no first echoes. The app sent both, without effect (known since 10.41).
- So the rooms differed almost only in the length of a quiet tail, and music and road noise cover a quiet tail.
- The echo of Stadium was cut above 1 kHz, so little of it could be heard.

**Now each room has a tone and an echo.** The tone is in the equalizer of DynamicsProcessing on the media output; its gain is exact. Values at
Amount 100 %; the echo is against the loudest that the reverb gives:

| Room | Tone | Echo | Decay |
|---|---|---|---|
| Studio | −4 dB at 220 Hz (no boom), +3 dB above 5 kHz | −14 dB | 0.2 s |
| Home theatre | +4.5 dB under 90 Hz, −1.5 dB at 1.5 kHz, −4 dB above 6 kHz | −7 dB | 0.5 s |
| Club | +6 dB under 110 Hz, −6 dB at 700 Hz, −3 dB above 8 kHz | −4 dB | 1 s |
| Concert hall | −4 dB under 90 Hz, +3 dB at 400 Hz, −4 dB above 4.5 kHz | −1 dB | 2.6 s |
| Stadium | +4 dB at 85 Hz, −3 dB at 350 Hz, −8 dB above 3 kHz | 0 dB, separate echoes | 5 s |

- Each pair, Off too, differs by 3 dB or more in some octave after the level is taken off (a test).
- **Amount** scales the tone and the echo together, now in true decibels: 50 % is half the tone and 6 dB less echo. The default is 100 % (was 50 %);
  a value that the owner set stays.
- **Level:** see 10.48.
- **Speaker delays are not a room effect here.** The chip has a delay of 8 ms at most for the front left and right, for the time alignment
  (Speakers, driver seat). A delay moves a sound; it does not repeat it. An echo of a stadium needs a repeat after 100 ms or more, and the
  chip has none. Its rear delays reach no speaker (10.32).
- **Not possible with Android's effects:** a separate first echo, sound from behind, and any room on the radio or Bluetooth music.
- The values are for the owner's ear; nothing is measured in the car.

**Amp volume.** The app holds the amp volume at 50, or at the last value that the owner set in the app. After each start and each wake it writes the value
until the amp reads it back (at most 8 times in a minute): the amp can still sleep at the first write, or the car can put its own
value back. After that minute, a change in another app counts as the owner's.

App 0.4.7.

### 10.48 A room does not use the limiter (2026-12-22)

Owner: "Is there a limiter acting on the room presets? Some frequencies volume is constantly adjusting". Yes: 0.4.7 turned the limiter on with
each room, also with the owner's Limiter switch off, and let it take half of the tone's boost. Android's limiter (AOSP `DPFrequency.cpp`) reads the
level of the whole channel and lowers all of it, 1 ms down and 60 ms up, so each bass hit pulled every frequency down (pumping).

- The music now goes down by all of the largest boost and the room for the echo, 1 dB at least. With that no room passes the limiter's −1 dB (a
  test for each room, amount and frequency). The cost is level: about 4 to 9 dB at Amount 100 %; the head-unit volume gives it back.
- The Limiter switch of the owner decides alone.
- Other things that change the level by design stay: Night compressor, Road noise (with the speed) and Loudness (with the volume).

App 0.4.8.

### 10.49 The amp volume is 50 at each start, always (2026-12-24)

Owner, for the third time: "default the amp volume to 50". This section replaces 10.44 and the amp volume of 10.47. What was wrong in 0.4.7 and
0.4.8 (found in the code, not measured in the car):

- More than 60 s after a start, any other value that the amp reported was stored as the owner's choice, and each later start then held that value.
- After a wake, the app compared 50 with the value on its own screen. When the screen still showed 50 from before the sleep, it sent nothing.
- A tap on the stepper or "Apply this amp volume" replaced 50 for all later starts.

Now:

- **Each start (power on, wake, start of the app) sets 50.** No amp volume is stored; the stored one of 0.4.7 and 0.4.8 is removed.
- The app writes 50 at 0, 3, 9, 21, 45 and 81 s after the start, also when the screen already shows 50, and asks the amp for its value after each.
- When the amp reports another value later, the app writes its own again, at most 8 times until the amp reads it back.
- A tap on the stepper and "Apply this amp volume" count until the next start.

App 0.4.9.

## 11. Design record


### 11.1 The design plan and the options table

Written 2026-12-05, before the twin test (TELL-74). Six plan fields, three options each, every option with a reason
from the domain (TELL-61, TELL-73):

| Field | Option 1 | Option 2 | Option 3 |
|---|---|---|---|
| Palette | **P1 Night dash**: warm grey h 70, C ≤ 0.006; accent green-teal h 160 for selection only. Reason: dash plastic is warm black; the eye is most sensitive to green at night (1990s night-cockpit lighting) | **P2 Score-sheet ink**: paper neutral h 95, C ≤ 0.004; accent ink blue h 255. Reason: the judge's score sheet and pen (competition judging, 1980s to now) | **P3 Head-unit LCD**: neutral C ≤ 0.002, no accent hue; selection by inversion. Reason: monochrome head-unit LCD and VFD displays (1990s–2000s) |
| Faces | **F1 Atkinson Hyperlegible Next** (Braille Institute, 2019/2025): 1/l/I and 0/O differ | **F2 B612** (Airbus cockpit display face, 2012): made for displays read at a glance | **F3 Roboto Flex, configured** (wdth 88, opsz by size, tnum, weights 450/650): the head unit's own Android face, so the app sits in the system |
| Alignment | **A1 Driver-side rail** + one work area | **A2 Response strip on top**: the seat response stays visible on every screen; tabs at the bottom | **A3 Controls beside a full-height graph**: controls on the driver side, the graph on the passenger side |
| Radius set | R1 4/8/12 | R2 0/2 (hardware panel) | R3 2/6/10 |
| Space scale | S1 4, 8, 12, 16, 24, 32 | S2 dense 2, 4, 8, 12, 16, 20 | S3 glance 8, 16, 24, 32, 48 |
| Signature moment | M1 first read-back: the stock curve builds band by band as the chip reports each band | M2 auto-tune result: the corrected curve replaces the measured one, with the before/after error | M3 chip spectrum: the first time the chip's own spectrum is read, its 16 bars appear under the curve, tagged "Measured at the chip" |

Portfolio register (TELL-75), field by field (palette, faces, alignment, radius, space, signature):

| Earlier app | Its plan | Differs from A / B / C in |
|---|---|---|
| CAN Signal Workbench "Pitwall" | graphite h 250 + cyan h 205; IBM Plex + Barlow; side panel + plot; 2/4/8/12; 2–24; cursor readout | A 6, B 5, C 6 |
| DASHLENS | neutral grey + amber; IBM Plex; video + timeline; 4/6/8/12; 4–28; evidence workflow | A 6, B 6, C 6 |
| OBD Inject "Apex" | h 258 + blue; Barlow; road-sign status; app radii; Material-like; first connection | A 5, B 6, C 6 |

Night drive (added in revision 10, TELL-75): neutral h 265 + blue h 252; Inter 4.1; driver-side rail + open work
area; 12/18/24/28 + round; 4–32; auto-tune result. It differs from Pitwall in 5 fields, from DASHLENS in 6, from Apex
in 3 (faces, alignment, signature); the shared palette with Apex has a domain reason (revision 10, 10.16).

### 11.2 Three directions

Drawn at random from the options table by `design/directions/draw.py`, seed `990b7c9902749eaf` (2026-12-05), with
the condition that each pair differs in at least 3 fields (result: 4, 5 and 4). The agent that made them does not
choose (TELL-63). Concept screen: Tune, low fidelity, grayscale first, then colour.

| Direction | Idea | Palette | Faces | Alignment | Radius | Space | Signature | Hard constraints |
|---|---|---|---|---|---|---|---|---|
| **A · Cockpit strip** | A flight-deck display: one strip of the seat response is always on top; values in a cockpit face | P1 | F2 B612 | A2 | R1 | S1 | M2 | Values ≥ 20 arcmin at 60 cm; one accent |
| **B · Centre stack** | Native to the head unit: Android's face, controls on the driver's side, the graph fills the passenger side | P1 | F3 Roboto Flex | A3 | R3 | S2 | M2 | Every control in the driver half of the screen; ≤ 6 text sizes |
| **C · Segment** | A monochrome head-unit LCD: no hue except status; the chip's own spectrum under the curve | P3 | F1 Atkinson | A2 | R3 | S2 | M3 | No colour except status; selection by inversion |

| Direction | Screenshot | Chosen by | Reason |
|---|---|---|---|
| A | `design/directions/A.dc.html` | **Owner, 2026-12-05** | No reason given |
| B | `design/directions/B.dc.html` | | |
| C | `design/directions/C.dc.html` | | |

### 11.3 Twin test

| Date | Tool and brief | Twin | Trait shared with the twin | Changed, or domain reason |
|---|---|---|---|---|
| 2026-12-05 | 2 twins, Claude (one maker only; HighBar asks for 4 twins from 2 makers), brief and content only, opened after the directions were drawn | `design/directions/twins/twin1.html`, `twin2.html` | Both twins: blue-black page (`#0F1115`), sky-blue accent (`#5FB3FF`), `system-ui`, radii 8–12, left rail with a filled tile for the current item, spectrum bars under the curve, numbered points, −/+ steppers, A/B at the top right | |
| | | | All directions: graph with numbered points over spectrum bars, −/+ steppers for frequency, gain and Q, A/B in the header | Domain reason (TELL-76): the standard parametric-EQ pattern (stock `com.syu.eq`, REW, FabFilter Pro-Q) |
| | | | A: radius set 8/12 | **No domain reason.** Change if A is chosen |
| | | | B: Roboto Flex is the Android system face (`system-ui` on the head unit) | Domain reason: native to the head unit; configured with wdth 88, optical size, weights 430/640, tabular figures (TELL-05) |
| | | | C: a row of 16 band cells under the graph (same structure as twin 2) | **Changed**: a 16-segment slot meter and a band readout line |
| | | | Not shared: palette, faces of A and C, bottom tabs (A, C), controls column (B), inversion (C), source tags, chip rounding readout | |

| 2026-12-06 | 2 more twins, Claude, brief and content only, 1333 × 640 | `twins/twin3.html`, `twin4.html` | **Invalid as twins.** They copy the Cockpit strip brief (warm grey, green-teal accent, bottom tabs, underline segments, source tags): agents that run in this repository read `CLAUDE.md`, which holds the brief since 2026-12-05 | Not counted |

Night drive (revision 10): no new twin test. The traits that Night drive shares with twins 1 and 2 and their domain
reasons are in revision 10 (10.16, TELL-65, TELL-76); the process deviation is recorded there.

Blind pick test (TELL-62), 2026-12-06: 5 agent reviewers, each saw the app's Tune screen and twins 1–4 in a random
order (seed `29a3af1e`). 3 of 5 picked the app, 2 picked twin 4. **Invalid**: the reviewers also read `CLAUDE.md`, and
one described the brief in its reason; twins 3 and 4 copy the brief. A valid test needs twins and reviewers outside
this repository: at least 4 twins from 2 makers (for example two other AI tools), made from the one-line brief only,
and 5 reviewers who have not seen the brief. Pass: 4 of 5 pick the app.

### 11.5 Tests with people

None yet. Open: one-second test, five-second test, task test (J2, J4, J7). The scripts and the result table are in
`docs/TESTS_WITH_PEOPLE.md`.

##### Tree test (NAV-52)

Not done yet. The owner accepted this on 2026-12-12: the project has one user, and about 50 responses per task are not available (10.22).

##### Lostness (PROC-48)

Not done yet. The journey walks of section 3 give scores, not the counts S, N and R. No measured lostness exists.

## 12. Design brief for the agent instructions

Copied into `CLAUDE.md` (TELL-64). See that file.

## Decision log

| Date | Decision | Rule changed | Why |
|---|---|---|---|
| 2026-12-05 | Design 1.0 "Judge's seat" (TELL-60): Atkinson Hyperlegible, warm grey + green-teal, Dusk and Noon, rail on the driver side | All | Owner asked to redesign the UI/UX with HighBar 1.1.0 |
| 2026-12-05 | HighBar cloned next to the app, not a submodule | ADOPT §1 | The session did not allow `git submodule add` |
| 2026-12-05 | Move to HighBar 4.0.1; plan, options table and three directions drawn at random; owner to choose | TELL-61 to TELL-64, TELL-74, TELL-82 | Owner asked to redesign with HighBar again; HighBar 4 needs three directions chosen by the owner |
| 2026-12-06 | Owner: the Cockpit strip look is outdated and cheap; asked for CarPlay + car OEM + pro-audio graph. Night drive Tune concept built for review | Night drive section | Owner request |
| 2026-12-06 | A/B/Bypass: B with nothing on it opens Presets with "B is empty: choose a preset, then push Load to B" (no disabled button without a reason). The app returns to A when it leaves the screen, because the head unit keeps the last EQ it receives | Night drive | Owner: make the changes to A/B/Bypass |
| 2026-12-06 | Speakers: the car diagram follows the settings. Speaker mark size = level from fade and balance (about 1.5 dB per HK step, from the system check) and tone (treble on the dash speakers, mid on the doors, bass on the sub); marks under −12 dB fade. The sound-image rings show the fade and balance point: at Centre / Centre they sit at the centre of the speakers, and each step moves them 1/9 of the way to that end or side; they grow with the HK amp volume. A dot marks the listening seat. Delays show as dashed accent rings on the speakers that wait, faint while the surround stage is off. Illustration, not a measurement | Night drive | Owner: alignment, fade, balance and the rest change the visual |
| 2026-12-06 | Speakers: the car diagram is a top view of the WRX sedan (hood scoop, glass, dash, steering wheel on the left, bucket seats, console, rear bench, trunk) to the published VA dimensions (4595 × 1795 mm, wheelbase 2650 mm, cabin 2005 × 1490 mm, front shoulder room 1412 mm, 2004 mm over the mirrors, 370 mm steering wheel; 1 unit = 8.84 mm; tyres hidden under the body as in a real top view) and Wikimedia Commons photos; the HK sub on the rear deck; drawn with theme tokens, no photo and no gradient; the listening point shows as accent rings on the driver or between the seats | Night drive | Owner: more realistic, like the stock app, in this design language |
| 2026-12-06 | Scroll bars hidden in the app and the gallery | PLAT-08 (deviation) | Owner request |
| 2026-12-06 | Revision 6: larger graph, 48 dp controls, text only where it is needed | Night drive, `CLAUDE.md` brief | Owner: make the EQ bigger, buttons smaller, clean up the screens |
| 2026-12-07 | Revision 9: fixes from the HighBar audit of the app (truth states, draft over restart, cabin light from the music level, numbered band chips, Fine in the tile row, one Save, terms) | Night drive, revision 9 | Owner: fix all audit findings with the recommendations (`docs/AUDIT.md`) |
| 2026-12-07 | B with nothing on it stays on Tune and says so in the header slot (was: opens Presets) | A/B/Bypass | Audit T23: a segment that changes screen is a surprise |
| 2026-12-07 | "Stock effects (surround, DTS)" removed from Media effects | Processing | Audit P18: no command for it is known on this head unit |
| 2026-12-06 | Revision 8: Media spectrum states at the spectrum: "needs the capture consent" with "Allow capture"; "This app blocks capture: chip spectrum shown" (CarPlay). No coarse Visualizer fallback | Section 4.4 | Owner photos: the fallback started at 47 Hz, did not follow the music and looked glitchy (`docs/AUDIT.md` D11–D13) |
| 2026-12-06 | Revision 7, from the head-unit test of 0.1.2: the layout fits Android font size 1.25 (the owner's setting): `--fsk` scales the text, the rail, band chips, value tiles and the bands area; band chips show the frequency without unit. With the HK amp: no Linked/Front/Rear, no Sub tab, one high-pass row ("Head-unit output"); system check 2 is the HK amp fade; checks 4 and 8 need the USB microphone | Sections 1, 4.4 | Owner's test: font_scale 1.25 cut labels; the HK amp alone moves sound front/rear (`docs/AUDIT.md` D1–D8) |
| 2026-12-06 | Spectrum: the default source is Media (16384-point FFT, 2.9 Hz bins, one point per pixel column), the highest resolution. Chip (16 bands, all sources) is last, for radio and other sources that the app cannot capture | Night drive | Owner: keep the spectrum at its highest resolution |
| 2026-12-06 | Revision 5: start view with its error paths (J1), first start after an update (J9), volume check and suggested values (J7); builder journey walk with scores and friction logs; scripts for the tests with people | Night drive, §3, §11.5 | Owner: "do all" of the next UI/UX items |
| 2026-12-06 | Revision 4: toast in the header row, Undo only; other messages inline at their cause | Night drive | Owner: the toast covered buttons |
| 2026-12-06 | Revision 3: no cards, hairline regions, shadows only on floating layers, solid wells, plain rail icons | Night drive | Owner: more modern, clean and minimal; too many card shadows |
| 2026-12-06 | Design frame 1333 × 640 dp (2000 × 1200 panel, FYT bars, density 240). Exact filters on the chip (direct access) remove the shelf and 1 dB rounding error | Sections 1, 4.4, 4.0 | Screenshots from the head unit; C32107 EQ slots take any biquad |
| 2026-12-05 | Owner chose direction A, Cockpit strip. Radius set changed from 4/8/12 to 2/4/8 (twin match, no domain reason). Component gallery built first (TELL-82); full prototype rebuilt with the C32107 facts | TELL-62, TELL-63, TELL-82 | Owner's choice; twin test |
| 2026-12-05 | Device facts changed: C32107 (16 parametric bands, front/rear banks, delays need surround, per-pair high-pass, chip spectrum, three volume stages) | Section 4.0 | Owner's live ADB capture and decompiled `com.syu.ms` |
| 2026-12-09 | HighBar is a submodule in `highbar/`, pinned to 13.4.2. The design is not changed: the findings of 13.4.2 are in `highbar.baseline.json`, and the deviations of 2026-12-06 are its deviations | ADOPT §1 | Owner asked to connect the app to HighBar; the findings wait for the owner |
| 2026-12-09 | Revision 10: fixes and records from the HighBar 13.4.2 release audit (packs 1 and 2 in the design and the app; tables and reasons in this file) | Night drive, revision 10 | Owner: "fix all" (`highbar-audits/2026-12-09-release.md`) |
| 2026-12-09 | New token `--edge` (Night .56 .010 265, Day .58 .010 265): 1 px on secondary controls, 2 px on the unchecked radio; selected segment with a `--text-2` border; selected rows and chips with a 4 dp accent bar; focus ring 2 dp at 2 dp offset | COMP-43, A11Y-09, SURF-12, COMP-20, A11Y-03, COMP-40 | Controls had no 3:1 boundary and no focus look |
| 2026-12-09 | `tnum` only on numbers; line heights 1.45 / 1.35 / 1.25 / 1.15; Inter `opsz` 32 for 22 sp and larger; dialog bodies at 18 in `--text-1`. The B612 type table is replaced by the Inter 4.1 table | TYPE-15, TYPE-20, TYPE-24, TYPE-42, TYPE-25 | Tabular hyphens in prose; one line height for all sizes; large text in the text cut |
| 2026-12-09 | Colour: spectrum hue 200 (was 240); Night well L .10; Day s2 L .89; Day scrim .45; Night dialog ring white 12 %; neutral switch on-track (`--text-1`); speaker marks in text colours. The Cockpit colour table is replaced by the Night drive table with ratios | COL-26, SURF-08, SURF-28, SURF-14, COL-21, COL-25, COL-39 | Accent and spectrum too close; levels under 1 JND; accent with too many jobs |
| 2026-12-09 | Driving lock (above 10 km/h, below 5 km/h parked again; On by default; needs location) and the driving panel on Tune; Presets posture is sovereign with the driving rules | PLAT-30, PLAT-29, SPACE-09 | Nothing locked complex work at speed |
| 2026-12-09 | Undo with no timer (until the next edit, a preset load or "Close"; a bank change does not clear it) and "Recently deleted" with "Restore" for the session | A11Y-26, STATE-07 | Undo lived 10 s only |
| 2026-12-09 | Link lost: "Link lost N s ago: reconnecting", chip values held in `--text-3`, chip-writing controls off, Save on | DATA-07, STATE-18 | Values looked current while the link was down |
| 2026-12-09 | Motion setting (System / Reduced); motion tokens recorded | MOT-08, MOT-09, MOT-35, MOT-18 | No reduced path in the app |
| 2026-12-09 | Icons only at 20 and 24 dp, stroke 2 px at 24 dp (replaces 1.75 px); own stroke set, not Material Symbols | ICON-06, ICON-03, ICON-14, TELL-35 | The code used 2 px; the car-audio metaphors are not in Material Symbols |
| 2026-12-09 | Work-area inset 24 dp at the sides and 12 dp above and below; chrome limit 72 dp (Tune, Presets) and 132 dp (screens with a tab row) | LAYOUT-07, SPACE-06, LAYOUT-14 | The frame is 640 dp high |
| 2026-12-09 | Kept: Back goes to Tune first; no visible title; the Night drive look (with domain reasons); one density; one head-unit size; dynamic colour off; Day page L 0.94 (deviation to confirm) | NAV-05, PLAT-21, TELL-65, TELL-87, SPACE-08, LAYOUT-01, PLAT-22, COL-47 | Owner decisions and the reasons in revision 10 |
| 2026-12-09 | Process deviations to confirm: no new twin test, no three directions, plan written after the design, no tree test, no card sort (single-owner app). Measurements not done are marked "Not done" | TELL-62, TELL-63, TELL-74, TELL-90, NAV-52, NAV-53 | One owner; the tests need people and tools outside this repository |
| 2026-12-09 | Pack 4: Calm switch; role space tokens and control heights; Display one 720 dp column; accent fill only on the current rail tile and the primary; hover overlay; primaries last; location request path; Example distances; stale records fixed (10.7, 10.8, 10.11, 10.12) | A11Y-34, SPACE-02, SPACE-07, SPACE-10, SPACE-13, LAYOUT-32, COMP-40, PLAT-26, DATA-41 | Re-check of the audit: entries said to be recorded were missing |
| 2026-12-09 | Round 3: Night well L .20 with a hairline edge and Night grid L .27; band handle actions and keys; Home and End in tab rows; focus ring never clipped; measured distortion per volume-check step; passive-filter speakers from This car; EQ mode kept on Tune (10.20) | SURF-08, SURF-28, A11Y-18, A11Y-21, A11Y-22, A11Y-03, DATA-13, TELL-12, DATA-10, NAV-43, COL-01 | Owner decision to fix SURF-08 and SURF-28; the rest of the HighBar 13.4.2 audit |
| 2026-12-09 | Round 4: buttons to the places a text names; space and height tokens in the app; text weight only from style tokens; Presets pane room kept; This car and plot axes at font scale 2.0 (place above the model, Amplifier as radios, stats grid, wrapping stepper columns, fewer axis labels on a narrow plot); stale records fixed (10.8, 10.9, 10.13, 10.17, 10.18, 10.19) (10.21) | COPY-30, SPACE-02, SPACE-07, SPACE-10, TYPE-40, SPACE-13, A11Y-13, A11Y-14, A11Y-15, COMP-66 | Rows still "Partly" after round 3 |
| 2026-12-12 | Revision 11: colour table regenerated from `style.css` (`design/tokens-to-kotlin.py` writes `TokensGen.kt`); neutral hue 265 for every neutral; Night page C .004; Night text-1 .94; Day page L .95; solid hover and pressed steps | COL-39, COL-07, COL-08, COL-11, COL-47, COL-05 | Table was stale and hand-typed; Day page was 0.01 under the rule (owner: fix with the agent's recommendations) |
| 2026-12-12 | Band hues: band 1 at 350 (35° from danger), band 2 at 100 (20° from caution), band 7 at 315, band 8 at 50; Day bands 4 and 5 chroma at the sRGB edge. Minimum distances recorded; Day band 5 is 20° from the accent and some chroma is under .12 (known) | DATA-28 | Band 1 had the danger hue and band 2 the caution hue (owner: fix with the agent's recommendations) |
| 2026-12-12 | `design/check-colours.py`: contrast, APCA, layer steps, hue distances and the Machado (2009) colour-vision check of 10 colours. Result: COL-28 is not met (6 of 15 covered pairs in Night, 10 of 15 in Day under 10 in one vision); recorded as a known deviation (changed by the owner decision of 2026-12-13); the number is the cue | COL-28, COL-17, COL-18, COL-24 | The check was recorded as "not done" (owner: fix with the agent's recommendations) |
| 2026-12-12 | Day well ΔE 2.48 to the page at L .95 is under 3.0 with no line: a 1 px `--sep` edge on the Day well closes it (the well has the edge in both themes) | SURF-08 | Raising the page to .95 lowered the step (owner: fix with the agent's recommendations) |
| 2026-12-12 | Type roles: `T.label` 18 sp at 1.25; `T.sub` line 1.29; no `T.title` (one display size, 40); a unit keeps the weight and colour of its value; `fontSynthesis` none; sizes in rem; Inter tracking source and per-token values; no monospace face; face comparison "not measured" (only Inter is in the repository) | TYPE-11, TYPE-20, TYPE-33, TYPE-16, TYPE-13, TYPE-10, TYPE-31, TYPE-18, TYPE-35, TYPE-01 | Audit of 2026-12-12 (owner: fix with the agent's recommendations) |
| 2026-12-12 | Space and layout: one window inset `S.window` (24 sides, 16 top and bottom); header to work 16, header inner 8; role tokens only in ui code; content widths 360, 440, 540, 720; rail width from the longest label; pane headings on one baseline; list rows 48 and 64; chrome limits 80 and 144 dp | SPACE-03, SPACE-06, SPACE-10, LAYOUT-05, LAYOUT-07, LAYOUT-17, COMP-19, LAYOUT-14 | Audit of 2026-12-12 (owner: fix with the agent's recommendations) |
| 2026-12-12 | Motion: dialog 200 ms in and 150 ms out; curve tokens `--ease-out` and `--ease-io`; the scrim is an opacity transition; the signature reveal plays in full once per session; Motion setting "System", "Reduced", "Off" | MOT-02, MOT-04, MOT-29, MOT-33, MOT-46, MOT-51, MOT-09 | The dialog was 150 ms and tweens had no curve (owner: fix with the agent's recommendations) |
| 2026-12-12 | Deviation: the spectrum and the level bar redraw only at the data rate (no spring between samples) | MOT-14 | Brief and PLAT-39: 0 frames at rest (owner: fix with the agent's recommendations) |
| 2026-12-12 | Deviations: band chip radius 12 (the radius set has no 8); pill buttons in dialogs are not nested surfaces; header Save at the end of the header; dashed target and dotted before with direct labels | COMP-32, SURF-21, LAYOUT-24, DATA-29 | Each has a domain reason in 10.4 and 10.22 (owner: fix with the agent's recommendations) |
| 2026-12-12 | Phone call: a call stops the Microphone and Media spectrum and a running volume or acoustic check (the volume and the tune are put back); a check does not start in a call; the Microphone with only silence says "No sound from the microphone"; the Chip spectrum is not paused | Section 0 of the fix specification, PLAT-30, STATE-12 | The owner's question: the volume check could step the volume during a call (owner: fix with the agent's recommendations) |
| 2026-12-12 | Honest values: "Example" per place until changed; the auto-tune result has its measurement time; the Amplifier is preselected only from the system check; "Held at 21:40:07"; a 1.5 s highlight on a live value that the head unit changes; percent without a space; signed differences; one Hz and one dB formatter; a spectrum column keeps the highest bin and the chart says "Smoothed 1/24 octave" (the wrong "no octave smoothing" is corrected) | TELL-12, DATA-10, TELL-28, COMP-30, DATA-54, DATA-55, DATA-01, DATA-49, DATA-03, DATA-04, DATA-05, DATA-14, DATA-25, DATA-17 | Audit of 2026-12-12 (owner: fix with the agent's recommendations) |
| 2026-12-12 | Words: glossary; one instruction per sentence; errors with a next step; dialog primaries of at most 3 words; "Play", "Hold", "Resume" in the action-label list; rail names "Loudness" and "Car setup"; "Cabin light" with "Follow music" and "Still"; consequence first in the bass warning; one "Used with" line per group | COPY-01, COPY-02, COPY-44, COPY-07, COPY-04, COPY-46, COPY-36, NAV-08, NAV-13, COPY-30, COPY-60, TELL-48 | Audit of 2026-12-12 (owner: fix with the agent's recommendations) |
| 2026-12-12 | Controls: first focus on the safe button or the field; focus ring on chips, rows and handles; handles with keys; field checks on leaving the field and one tolerant number parser; underlined quiet button; disabled controls say why; "Delete band" and "Add band" with words; a session undo stack of 20 steps or more; one theme control (rail tile opens Car setup > Display); A/B/Bypass stays in place while driving | COMP-09, STATE-46, A11Y-03, A11Y-18, COMP-25, COMP-26, COMP-43, COMP-02, COMP-06, COMP-60, STATE-07, NAV-07, NAV-43 | Audit of 2026-12-12 (owner: fix with the agent's recommendations) |
| 2026-12-12 | Settings: Contrast "Standard" and "More" (follows Android contrast on API 34 and later); Text spacing "Standard" and "Wider" (Compose has no word spacing: recorded) | COL-19, A11Y-35 | No high-contrast support and no own spacing setting (owner: fix with the agent's recommendations) |
| 2026-12-12 | Warning counts per ID (shown, accepted, overridden), local only, in Car setup > System check; the volume and acoustic checks show "Step n of 8", a bar and minutes left | STATE-50, STATE-05 | The counts were "not logged" (owner: fix with the agent's recommendations) |
| 2026-12-12 | Auto-tune: step 1 asks the microphone only; target and calibration move to Review; the step and the positions are stored and resumed; OK results are plain text; the level bar is in `--text-2` | A11Y-32, A11Y-36, CALM-31, COL-01, COL-25 | Audit of 2026-12-12 (owner: fix with the agent's recommendations) |
| 2026-12-12 | Records added: dialog field table, reason per tab row, system component list, browser floor of the prototype, the one-action check of every screen (read from the code, not rendered), type roles and tracking source | COMP-48, COMP-68, PLAT-33, PLAT-12, TELL-83, TYPE-18 | Records that the audit asked for (owner: fix with the agent's recommendations) |
| 2026-12-12 | Creative budget: "Messages in a header slot" is not a structure departure and is removed; 3 departures remain | TELL-92 | A message place is a toast rule, not a structure change (owner: fix with the agent's recommendations) |
| 2026-12-12 | Process: no twin test, no new three directions, no tree test, no card sort and no task-time test with users; accepted by the owner (the owner chose Night drive on 2026-12-06; no such test is possible in this project) | TELL-58, TELL-62, TELL-63, NAV-52, NAV-53, PROC-57 | One owner; the tests need people and tools outside this repository (owner: fix with the agent's recommendations) |
| 2026-12-12 | Independent review of the screens (TELL-59) and the meaning test (TELL-91) recorded in 10.23: the 10 main problems and the further ones fixed except the open items; the speaker mark and ring size are named in the key ("Mark size: level", "Ring size: HK volume"); the second meaning test is not done | TELL-59, TELL-91 | A reviewer who did not build the app read 33 screenshots (owner: fix with the agent's recommendations) |
| 2026-12-12 | Final fixes of the 17.2.0 audit: Day primary text C .004 (COL-07); Day hover and pressed of a selected control step away from the page (.995, 1.0) (COMP-40); caution Night .80 .12 80, Day .58 .12 80: Day triangle 3.1:1 on the control fill, Night chroma not above Day, the CVD pair count unchanged (A11Y-09, COL-44, COL-15, COL-28); segment track radius 28 around 24 segments, dialog field radius 4 (SURF-21); button side padding 24 = 0.5 × 48 (COMP-38); neutral tokens quantised to 8 bits with chroma not above the token's (COL-08) | COL-07, COMP-40, A11Y-09, COL-44, COL-15, COL-28, SURF-21, COMP-38, COL-08 | The tests that had @Ignore or a theme exemption now run in full (owner: fix with the agent's recommendations) |
| 2026-12-12 | Car setup > Display in two labelled groups, "Look" and "Car and notification" | LAYOUT-31 | A group of 2 rows is under the 3-row minimum, so "Motion and light" alone is not a group |
| 2026-12-12 | Band row: "Add band" is the last band chip (dashed edge, off when full); "Undo" is a caption link in the count line with a 44 dp target; the filter type in the caption size; "Delete band" a button with its icon; graph handles have the button role; stable keys in the band grid | A11Y-02, COMP-60, STATE-07, A11Y-04, PLAT-16, DATA-44 | The 16-band review (owner: fix with the agent's recommendations) |
| 2026-12-12 | A second start of the volume check while it runs is refused quietly; "Busy" shows only for another measurement | STATE-23 | Double start could restart a running check |
| 2026-12-12 | Review fixes in layout: Tune's source, key, cautions, Live and Hold move to a line above the graph well; nothing is drawn over the curve or a handle; above font scale 1.5 Tune scrolls and the graph is 300 dp; the plot is inset by the selected handle's radius when needed | SURF-24, A11Y-13 | Independent review problems 2 and 3 (10.23) |
| 2026-12-12 | New gallery component "More below": a hairline, a chevron and a link that scrolls, under every region that scrolls (Car setup, Loudness, Speakers settings, Auto-tune steps 1, 2 and Review) | LAYOUT-07, TELL-82 | Independent review problem 5; the gallery first |
| 2026-12-12 | Speakers: at font scale above 1.5 the settings pane gives up width first and the drawing column scrolls; the sound image sits at the power share of fade and balance (1.5 dB a step) between the door speaker lines; the key says "Mark size: level" and "Ring size: HK volume"; one "Used with" line | TELL-91, A11Y-13 | Independent review problems 1, 6, 10 and the meaning test (10.23) |
| 2026-12-12 | Start views show at once (no 500 ms delay); the other-chip view has "Try again" and "Close the app"; the danger mark is an octagon with straight sides; "Equalizer" replaces "EQ" on the start view | STATE-03, STATE-15, COL-24 | Independent review (10.23) |
| 2026-12-12 | Auto-tune: "N of 5 measured" while waiting, "Measuring position N of 5" only while measuring, ticks on measured positions, the primary row under the scrolling region, review key with dotted and dashed strokes, "2.1 dB less error", level marks with a unit | COPY-04, TELL-83, LAYOUT-24, DATA-29 | Independent review (10.23) |
| 2026-12-12 | An off button has the `--sep` edge and a muted label, with the reason next to it; no Load button for the preset in use; head-unit values at the medium label size in text 1; driving panel holds the caution and a large A/B only | COMP-02, COMP-06, TYPE-33 | Independent review (10.23) |
| 2026-12-12 | COL-18 recorded as a deviation: text 2 (Night, 18 px) is under Lc 75 and text 3 (15 px, both themes) under Lc 90; floors Lc 60 and 45 are tested; owner decided 2026-12-13: change the colours (lighter Night text 2 and text 3) | COL-18 | Secondary and caption text are not running text (agent recommendation, 10.23) |
| 2026-12-12 | HighBar 17 page check "empty-area": settings panes (66 to 81 % empty) and the start view (84 to 92 %) are a known finding; owner decided 2026-12-13: keep (10.23) | empty-area, STATE-15 | A settings list has few rows; the start view is not a working screen |
| 2026-12-12 | Open items of the independent review listed in 10.23; a second meaning test after the key change is not done | TELL-59, TELL-91 | Layout or information-architecture changes the owner did not ask for |
| 2026-12-12 | Basic and Full views (Basic first); Basic hides 10 controls in 4 task groups, says the count in the header with "Show all controls", lists them in Display > View; Full keeps every control in its place (10.24) | NAV-11, NAV-62, NAV-43 | Owner: "design the corrected version" of the intuitiveness changes |
| 2026-12-12 | Toggletip component (info button and "Details" link); "Width (Q)"; chip limit as one plain caution with closed details; microphone step shows the level-check result and needs a USB microphone (head-unit microphone silent, test 2026-12-12) (10.24) | COMP-35, COPY-02, CALM-12, TELL-67 | Owner: "design the corrected version"; head-unit data of 2026-12-12 |
| 2026-12-13 | Header: fixed-width chooser and Save, "Revert" while changed, revert from the preset menu; review fixes of 10.25 | NAV-43, COMP-41, STATE-07 | Owner: layout moves and many Undo presses to reset a preset |
| 2026-12-13 | "Save preset" / "Preset saved"; "Centre" on the HK amp rows; band selection per bank; unseen twins keep Basic and Full in place; the reserved slot line on Tune with Linked/Front/Rear; the capture consent in one line (10.26) | COPY-04, STATE-07, NAV-43 | Owner: "fix the not-done items too" |
| 2026-12-13 | Owner decisions: TELL-87 keep (the car screen sits next to CarPlay; rail and capsule buttons follow the car convention); COMP-66 keep the segmented control for 3 options; SPACE-13 and STATE-15 keep the short settings lists (10.22, 10.23) | TELL-87, COMP-66, SPACE-13, STATE-15 | Owner: "keep"; one tap, 48 dp targets, the same control as A/B/Bypass; extra content would have no use |
| 2026-12-13 | Owner decision: change the colours. Night text 2 and text 3 lighter (APCA Lc 75 and Lc 60 on the page, or as near as the tokens allow); bands 5 and 6 at least 40° from the accent hue 252; bands 2 and 3 apart in lightness (ΔE_OK 10 or more under deutan and protan where possible); caution away from band 2; band order and family look stay. Done on 2026-12-13: the new values are in 10.2 | COL-18, COL-26, COL-28 | Owner: "change the colours" (10.2, 10.23) |
| 2026-12-13 | Records: space-scale era, identity carriers and logo-off test (not done), heading weight 700 reason, current platform (Android 16, Material 3 Expressive) with a year check as a model pre-check, headings "Colour table", "Layer plan", "Radii", "Voice chart", "Tree test", "Lostness"; Neutral lean line; comparison with pure grey; Day well edge made consistent (closed); reserved message line adds 56 dp; time in the device format; menu and toggletip motion 150 ms | TELL-61, TELL-79, TELL-81, TELL-95, COL-39, COL-40, SURF-34, LAYOUT-14, COPY-27, MOT-05 | Fix specification of 2026-12-13 (records only) |
| 2026-12-13 | Header messages wrap and use the short form when they need more than 2 lines; Close is an icon button; the spoken text is always the full text | LAYOUT-06, STATE-28 | The fix specification said "takes all free room"; with Revert shown the room is about 50 to 60 px, so the short forms show (10.27) |
| 2026-12-13 | "N bands not confirmed" goes to the header's reserved message line from font scale 1.2, not above the graph | LAYOUT-14, NAV-43 | A reserved line above the graph pushed the graph under its minimum at font scale 1.25 (10.27) |
| 2026-12-13 | The caution triangle sits at the bottom-right corner of the band chip, outside the text line | DATA-45 | There is no room after the value at font scale 1.25 without cutting digits (10.27) |
| 2026-12-13 | Bands area 157 dp (was 133); graph well minimum 88 dp × font scale (was 120); segments as wide as the widest label; chooser 300 dp × font scale (was 340) | COMP-15, LAYOUT-14, LAYOUT-06 | The count line has 2 lines and wider segments need room; the graph is 24 dp smaller (10.27) |
| 2026-12-13 | Day band 2 and caution keep ΔE_OK 8.6 (target 10) | COL-28 | The caution mark must keep 3:1 on s2, which limits its lightness |
| 2026-12-13 | Text spacing Widest has line height 1.5 for labels and 1.8 for copy, not 2.0 | A11Y-35 | Fixed 48 dp rows and the 157 dp bands area would cut two-line labels |
| 2026-12-13 | Not seen rendered, only checked in code: the preset search "no match" state, the repeat count on a second failed start retry | PROC-04 | The probe could not type into the field; the design flow never fails twice |
| 2026-12-13 | App only, no design part: FileProvider share, intent filter, audio-device callback, adaptive launcher icon, stored software version, 10 s connect timer, probe retries | PLAT-53, NAV-26 | The prototype cannot show them |
| 2026-12-13 | Header class `.head.big` renamed `.head.hbig`; the value style no longer leaks into the header at font scale 1.2 or more | TYPE-04 | The hidden count was squeezed; the app team checks that no header style inherits a value style |
| 2026-12-13 | Tokens and labels of the fix pass: Night text 2 and text 3; band and caution colours; Night scrim .50; Day `--dlg-ring`; new `--sel-fill`, `--float`, `--diag-part`, `--qr-light`, `--qr-dark`; tracking, note style, motion, space and fallback face tokens; tab "Display and driving" with new group headings; new action labels (10.2, 10.5, 10.7, 10.8, 10.12) | COL-18, COL-26, COL-28, SURF-14, SURF-28, COL-01, TYPE-18, TYPE-28, SPACE-10, MOT-05, MOT-23, DATA-40, COPY-46 | Audits of 2026-12-13 |
| 2026-12-13 | Open, not fixed: the line "Stop the car to change settings." on screens except Tune moves the screen down 47 dp while driving | LAYOUT-08, NAV-43 | An old line, not part of the fix pass (10.27) |
| 2026-12-13 | Owner decision 2026-12-13: no driving lock. Deviation from PLAT-30 (and PLAT-29 for the driving panel), with the owner's agreement. Removed: the setting "Lock editing while driving", the Tune driving panel, the caution lines (W12), the closing of dialogs, the 64 dp driving rows, the token `--h-drive`, the design-review fault "Driving". Location stays for road noise only. This closes the open item of the 47 dp shift | PLAT-30, PLAT-29 | Owner: "Do not restrict changing settings if the car is not stopped" (10.9) |
| 2026-12-13 | No reserved message line: the message takes the header slot where the header has room, else its place in the screen (Tune: the key line, with "Total" moved into it; Speakers: the key under the drawing; Auto-tune: the step reasons row; Loudness, Car setup: the end of the tab row; Presets: the end of the list heading). "N bands not confirmed" is a message at every font scale. The graph gets the freed height | LAYOUT-14, NAV-43, STATE-26 | Owner: "Fix the empty message line" (10.8) |
| 2026-12-13 | The chooser is never narrower than its longest word; Linked/Front/Rear goes under the spectrum controls from font scale 1.2; the header has 2 rows from font scale 1.5 | LAYOUT-06, A11Y-13 | Owner: the chooser name broke inside a word at font scale 1.25 (10.8) |
| 2026-12-14 | A caution with an action (capture consent, exact filters, Low cut under the high-pass) wraps as one block: the text takes the column width, the button and "Details" follow on the same line or the next. The gain axis shows +12, 0 and −12 only when 6 dB is less than one label high | LAYOUT-06, DATA-39 | Owner, head unit photo: on first use (no capture consent, Basic, font scale 1.25) the caution was one word per line and the axis labels covered each other. App only: the design already gave the caution the column width |
| 2026-12-14 | The prototype shows the head unit: the 1333 × 800 dp panel with a plain status bar (67 dp) and dock (93 dp) around the 1333 × 640 dp app area; it starts as the device on first use (font size 1.25, no capture consent, Basic); Design review sets the font size 1.0, 1.25 or 2.0. New review-only frame tokens `--hu-*` on `.hu` (not app tokens) and the line height `--lh-cap` (20 sp × font size, the app's caption line) | PLAT-33, PROC-04 | Owner: "Make sure to accurately depict the head unit on the artifact for testing purposes" (10.28) |
| 2026-12-14 | Tune up to font size 1.3 does not scroll; the spectrum key, cautions and controls are one fixed-height row at the top of the graph well, above the plot; the frequency labels are inside the well; the bands area has 2 rows (chips in one row that scrolls sideways, whole chips only; compact 56 dp value tiles); the plot is at least 300 dp at font size 1.25. Caution "Media capture not allowed."; no spectrum key without the consent. Hold is a toggle segment; Basic's Off/Media in its own track | STATE-30, LAYOUT-24, LAYOUT-14, A11Y-13, TYPE-36, COMP-15 | Owner: "Make the EQ graph take up more space so I can tune with my fingers precisely" (10.28) |
| 2026-12-14 | A touch on the graph well that no control takes is the graph's: a handle drag follows the finger 1:1 and no drag on the graph scrolls the screen at any font size; the chip row moves to the dragged band only after the drag; handles have a 48 dp target | MOT-27, DATA-55, A11Y-02 | Owner: "Make sure the screen does not scroll while I'm moving the bands around and tuning the EQ" (10.28) |
| 2026-12-15 | After ACC on, the tune comes back with the app closed: the preset in use and the preset on B are kept over a restart (written at once); a start that fails while the head-unit service is in its setup tries again by itself (every 10 s, at most 6 times, and again 3 s after ACC on); after the service setup at a wake the whole tune is sent again; the app also starts after a quick boot and an app update. "Try again" stays | STATE-24, STATE-51 | Owner: "Everything resets every time I start the car" |
| 2026-12-16 | Car setup, Head unit: first row "Start after ACC on" from Android's own record of the app's last end: "Starts by itself", or how it ended (force stop, kill, low memory, error) with the time and the system's note, with a caution mark. A value longer than 40 characters goes under its label | STATE-28, TELL-67, LAYOUT-06 | Owner: the head unit stops the app at ACC off; no computer for ADB |
| 2026-12-16 | HK amp fade: + moves the sound to the front, − to the rear (was the amp's own count: + to the rear). Balance stays: + to the right | COMP-60 | Owner: "In fade, plus should be going to front, minus goes to rear" |
| 2026-12-16 | Revision 12 "Glass": the iPadOS 26 look; 5 sections EQ, Presets, Sound, Speakers, Settings (each control in one place); Basic/Full removed, less-used controls under "Advanced"; Auto-tune, System check and Volume check in sheets; spring motion; help lines that repeat the screen removed; the car drawing with the front at the top (10.29) | TELL-87, NAV-43, MOT-03, PLAT-31 (deviations, 10.29.8) | Owner: "The screens are getting too crowded … The app is hard to navigate … Make the UI and UX look and feel more like apple's current OS, including animations"; answers: order EQ, Presets, Sound, Speakers, Settings; Advanced; iPadOS 26 |
| 2026-12-16 | Sidebar icons only (72 dp) with no app name; "Live" removed from the graph; a sheet opens with no scroll jump; the version in Settings, About (10.29.10) | ICON-27 (deviation) | Owner: "Make the left panel only show icons for more screen space for the main screen" |
| 2026-12-16 | Sidebar tiles 64 dp with 28 dp icons, 12 dp apart, in an 80 dp column (10.29.11) | A11Y-02 | Owner: "make the sidebar icons slightly bigger and more separated for easier touch targets" |
| 2026-12-16 | Auto-tune, Microphone step: "Check microphone" (device facts, input path, noise floor, clipping, repeatability, calibration; one verdict) and "Make calibration file" from a calibrated reference microphone (measured one after the other at the same place; the difference saved as a "Hz dB" file); results of an uncalibrated microphone are marked "Not calibrated" where they are used (10.30) | DATA-41, PSY-56, STATE-15 | Owner: "Is there a way to find out the capabilities of the mic first or 'tune' it" … "Add both features" |
| 2026-12-17 | Chip register reader in Settings, Head unit, Advanced: reads 0x0000–0x0BFF twice, shows the changes since the read before, shares all reads as a text file; reads only (10.31). App 0.3.1 | TELL-67, DATA-44, COMP-41 | Owner: "I want real surround using all channels" … "Add the reader and build apk" |
| 2026-12-17 | Auto-tune measures the car flat: the preset (both banks), the app loudness and road-noise bands, the chip loudness and the HK amp tone are off or centred while it measures, and are put back after (also after Stop or leaving the app). Before, the result was measured through the current preset and then replaced it, so that preset was corrected twice | STATE-51, TELL-67 | Owner: "Fix the fault" |
| 2026-12-17 | Time alignment with no stock app: the seat choice turns the chip surround stage on or off; the switch is removed; the app turns the stage on again when the head unit turns it off; delays are one a side (10.32). App 0.3.2 | STATE-51, TELL-67, COPY-61 | Owner: "I dont want to open the stock eq app anymore. Put whatever it need to function on soundstage app" |
| 2026-12-17 | Road noise with the app closed: the service holds the location type; "Allow all the time" from the Road noise caution; the spectrum Hold is removed from the EQ graph (10.33). App 0.3.3 | NAV-26, PLAT-26, TELL-67 | Owner: "fix the background GPS and remove the hold button" |
| 2026-12-17 | A more accurate volume check: 2 tones (63 Hz and the largest EQ boost) at −1 dBFS, 8 volumes, 3 recordings averaged, the background noise taken off, the microphone overload and a slow rise said as such (10.34). App 0.3.4 | TELL-67, DATA-13, PSY-56 | Owner: "yes, make it more accurate, design first. fyi, i will be using the mic i got" |
| 2026-12-17 | Road-noise measurement sheet (5 speeds, fit of the boost amount, Undo); the road-noise shelf as a fine dashed line on the EQ graph; Mute button fade and pause with Fade time 0–1 s; sidebar icons 32 dp, 24 dp apart (ICON-06 deviation); page check of Presets, Sound, Speakers, Settings with 16 changes (10.35). App 0.3.5 | ICON-06, NAV-58, LAYOUT-05, MOT-17, TELL-48, TELL-84, STATE-07, CALM-01, COPY-30, DATA-08, DATA-10, TYPE-11, PLAT-33 | Owner: "Build it there. When road noise is active, I want to see its live eq curve change on the eq page [...] implement the mute fade with adjustable fade time (0s-1s). Check all pages except EQ page [...] Make the sidebar icons slightly bigger and more spaced apart" |
| 2026-12-18 | The version at the foot of the sidebar, caption size in text 3, on every section (10.36). App 0.3.6 | DATA-59, LAYOUT-11 | Owner: "show on the app the version number. Subtle" |
| 2026-12-18 | Faster response: a section change is instant (no 200 ms crossfade, as the iPadOS sidebar); the spectrum starts and stops off the main thread; the APK is a release build (R8, not debuggable) signed with the same key, so it installs over 0.3.6 with the settings kept (10.29.6). App 0.3.7 | MOT-03, MOT-25, PLAT-51, STATE-02 | Owner: "theres about a second delay from tapping an icon to the app changing to that page. Tapping on other ui buttons, switches, dropdowns are faster but can be better" |
| 2026-12-18 | Volume check: with the HK amp, after a clip, the amp volume 6 steps lower tells the stage that clips; an amp volume that plays volume 36 clean is measured and applied with Restore. Road-noise measurement at any speed: 5 speed ranges filled by steady seconds in any order (10.37). App 0.3.8 | TELL-67, DATA-13, PSY-56, STATE-51, STATE-39 | Owner: "Yes add that" and "Its going to be hard hitting and maintaining those speeds when measuring road noise" |
| 2026-12-18 | The Mute button fade is removed: the head unit's Custom key flashes the screen over CarPlay and switches apps when Soundstage is on top; the app cannot change either (10.38). App 0.3.9 | ETHIC-01, CALM-15, STATE-51 | Owner: "If mute fade cannot be implemented as stock without any issues then we remove the feature" |
| 2026-12-21 | The read-only preset is "Stock equalizer, 5 Dec", the stock equalizer app's curve, stored once and never replaced by a later read (10.39). App 0.3.10 | DATA-18, STATE-07, TELL-67 | Owner: "the read only tune should be the one from the last one from the stock eq app i told you to save before as a backup" |
| 2026-12-21 | The read-only preset is "Custom 1" (5 Dec); "17 Dec" is a new preset and the start preset once; a start loads the last preset in use; A and B never hold the same preset; Flat stays after the read (10.40). App 0.3.11 | STATE-24 | Owner: "blue dec 5 as the read only and rename is custom 1 … A and B should not contain the same tune" |
| 2026-12-21 | B keeps its preset: the preset on B cannot be loaded to A, a load never empties B, and the start preset goes to A (10.40). App 0.3.12 | STATE-24 | Owner: "the default should be loaded to A. Anything loaded to B should stay in B so i don't have to keep loading presets to B all the time" |
| 2026-12-21 | "17 Dec" is replaced by the owner's own "Auto-tune 17 Dec" (same id as on the head unit, so it is kept, not copied); the one-time start switch never risks unsaved changes or the preset on B; an update keeps all presets and settings, with a test (10.40). App 0.3.13 | STATE-24, STATE-07 | Owner: "Rename 17 dec as Auto-tune 17 dec. Attached is the actual eq curve. Make sure doing any updates preserves all settings and presets" |
| 2026-12-22 | Room effect in Sound, Media effects: Off, Studio, Home theatre, Club, Concert hall, Stadium, with Amount and Size under Advanced; the Android insert reverb on the output mix, the music lowered so the echo does not clip; Android apps and CarPlay only (10.41). App 0.3.14 | COMP-66, COMP-67, STATE-28, TELL-67 | Owner: "i want the music to sound like it's from a live big, open stadium or a quiet studio or a home theatre" … "implement them" |
| 2026-12-22 | The microphone check keeps one result for each microphone; Auto-tune checks a new microphone by itself at position 1; positions of two microphones are not mixed (10.42). App 0.4.1 | TELL-67, STATE-05, PLAT-57 | Owner: "Add those and do the corrections" |
| 2026-12-22 | Auto-tune measures with sweeps, left and right apart, with the app's own effects off; the microphone check gets level steps, frequency limits and distortion, and its verdict is the trusted range; only that range is corrected; the result is measured with the EQ on; a phone recording can be the reference; the measured delay can be set (10.42). App 0.4.0 | DATA-41, PSY-44, PSY-56, TELL-67, STATE-07, STATE-39 | Owner: "do room fix. do all stages" … "to have alot better result in auto tuning" |
| 2026-12-22 | Every control of a section in one view with no "Advanced" row; messages of EQ in the graph's top row; the filter type with the band's values; volume offset as a stepper; results before measured rows in the sheets; repeated words removed; Night `--s1` L 0.225 (10.43). App 0.4.2 | 10.29.2, 10.29.5, 10.35, NAV-09, NAV-13, TELL-48, TELL-55, LAYOUT-15, SURF-08 | Owner: "I don't want to be clicking or scrolling too much to find something" and "Do not add irrelevant, obvious, redundant, unnecessary info/text" |
| 2026-12-22 | The HK amp volume is set to 50 one time; later changes stay (10.44). App 0.4.3 | STATE-51 | Owner: "Set default hk amp volume to 50" |
| 2026-12-22 | Rattle check in Speakers: 2 bass sweeps list the frequencies that shake the trim; a held tone finds the panel by hand (10.45). App 0.4.4 | PROC-32, STATE-43, STATE-07 | Owner: "Go" |
| 2026-12-22 | The volume check and the rattle check tell a rattle from clipping by the sound between the multiples of a steady tone (10.46). App 0.4.6 | TELL-67, DATA-41, COPY-53 | Owner: "Go" |
| 2026-12-22 | Each room has a tone as well as an echo, and the echo level follows the real formula of the reverb; the amp volume (50, or the owner's last value) is held at each start (10.47). App 0.4.7 | TELL-67, STATE-51 | Owner: "the room presets barely sound different?", "I already told you to default the hk amp volume to 50" |
| 2026-12-22 | A room no longer works the limiter: the music goes down by the whole boost, and the Limiter switch decides alone (10.48). App 0.4.8 | TELL-67 | Owner: "Some frequencies volume is constantly adjusting" |
| 2026-12-24 | The amp volume is 50 at each start, always; no other value is stored, and a value that the app did not set goes back (10.49). App 0.4.9 | STATE-51, DATA-41 | Owner: "HOW MANY […] TIMES DO I HAVE TO TELL YOU TO DEFAULT THE […] AMP VOLUME TO 50" |
