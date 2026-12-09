# Soundstage DSP · design specification

Design system: **Night drive** (approved by the owner on 2026-12-06). Colour themes: **Night** (dark, default when
the head-unit lights are on) and **Day** (light). It replaces **Cockpit strip** (direction A, 2026-12-05), which the
owner rejected as "outdated and cheap". Sections 4.1 to 4.6 keep the Cockpit strip record; the binding values are in
the section "Night drive" below. Revision 10 (2026-12-09, HighBar 13.4.2 audit) replaces the Cockpit colour, type,
icon and motion tables of sections 4.2 to 4.6 with Night drive tables, and records the plan, the reasons and the
process deviations that the audit asked for.

This file says what Soundstage DSP looks like and how it behaves. It follows HighBar 13.4.2
(https://github.com/drGrey32/HighBar, a git submodule in `highbar/`; the design was made with HighBar 4.0.1, commit
`64efd86`). The device facts are in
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
(3) parked with a measurement mic, long sessions; (4) a quick change while driving (preset, A/B, volume only);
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
| Presets | Sovereign, with the driving rules of PLAT-30 | Rail, 48 dp controls and 56 dp rows when parked. While driving: rows 64 dp, Load and Load to B only, no text entry, no Rename or Save as dialog, Delete and Import off |
| Tune while driving (the driving panel) | Transient | A / B / Bypass at 64 dp, the preset name, the graph read only; one caution "Stop the car to edit bands" |

The old row "Presets and A/B while driving: Transient" is replaced: Presets keeps the rail and its parked controls,
and the driving lock (revision 10) gives the transient rules.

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
| J1 | First open: connect, read the current settings from the chip, see them as a curve | Owner, wants to see what the car does now | `com.syu.ms` missing; chip id not 6; no update 1 | 4 | 2026-12-06 |
| J2 | Change one EQ band and hear it | Owner, parked, music playing | Debounce drops a value; echo update does not arrive | 3 | 2026-12-06 |
| J3 | Compare A and B while listening | Owner, parked or driving | B empty; source changes during compare | 3 | 2026-12-06 |
| J4 | Auto-tune with a USB mic at 5 positions, save as a named preset | Owner with a UMIK-1 | No mic; call or nav prompt during a sweep; level too low | 3 | 2026-12-06 |
| J5 | Time-align left and right for the driver seat | Owner with a tape measure | Surround off (delays not applied) | 4 | 2026-12-06 |
| J6 | Set the HK amp fade, balance and tone | Owner | Amp page absent (update 112 = 0); CAN read-back late | 3 | 2026-12-06 |
| J7 | Find the volume stage that clips | Owner hears distortion at high volume | Three stages out of step (head unit, offset, HK amp) | 4 | 2026-12-06 |
| J8 | Share a preset with another car, open it there | Another FYT owner | Different chip; different speakers | 2 | 2026-12-06 |
| J9 | Restore after a firmware update | Owner | IPC changes; I2C node not writable | 4 | 2026-12-06 |

Scores: builder walk of the interactive design, 2026-12-06 (not an independent review). Friction logs:
`docs/JOURNEYS.md`. Five journeys are below the target of 4; the next work is J8, J2, J3, J6, J4.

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
| `--text-1`, `-2`, `-3` | Text, the EQ curve; secondary; muted (≥ 4.5:1) | 0.93 / 0.80 / 0.70 | 0.20 / 0.36 / 0.46 |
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
| Open a dialog, a sheet or a menu | 1–9 | touch | 150 ms ease-out, opacity only |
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
| Palette | Page L 0.15 C 0.004 h 265 (Day L 0.94); tonal surfaces L 0.215 / 0.27 / 0.33 (C ≤ 0.010); blue accent L 0.70 C 0.15 h 252 for rings and lines, fill L 0.54 h 256 (white text 4.8:1); text L 0.96 / 0.80 / 0.72 | CarPlay dark: black, tonal cards, one blue |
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
| Spectrum resolution | Chip: all 16 bands the chip reports (the stock app uses 7). Media and Mic: 48 kHz (the chip's rate), 16384-point FFT, 2.9 Hz bins, drawn at one point per pixel column, no octave smoothing | PSY-33 credibility: the resolution is stated next to the spectrum |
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
| Design-review control | System, Display, "Start state" (design review only, not in the app): opens each start view | Prototype only |

Revision 6 (owner, 2026-12-06: "make the EQ bigger and the buttons smaller; remove redundant info; clear labels need
no description; clean up the screens"):

| Change | Value | Rule |
|---|---|---|
| Graph | About 380 dp tall (was about 260): header 48 (was 64), no visible title, bands area 133 (was 212) | owner |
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
- **Design review states** (System, Display): "Media capture" adds "No sound"; "Faults" shows Not confirmed, Save
  fails and Check fails.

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

Blind pick test (TELL-62), 2026-12-06: 5 agent reviewers, each saw the app's Tune screen and twins 1–4 in a random
order (seed `29a3af1e`). 3 of 5 picked the app, 2 picked twin 4. **Invalid**: the reviewers also read `CLAUDE.md`, and
one described the brief in its reason; twins 3 and 4 copy the brief. A valid test needs twins and reviewers outside
this repository: at least 4 twins from 2 makers (for example two other AI tools), made from the one-line brief only,
and 5 reviewers who have not seen the brief. Pass: 4 of 5 pick the app.

### 11.5 Tests with people

None yet. Open: one-second test, five-second test, task test (J2, J4, J7). The scripts and the result table are in
`docs/TESTS_WITH_PEOPLE.md`.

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
