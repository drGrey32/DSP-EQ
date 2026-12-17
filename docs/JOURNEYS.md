# Journey walk and friction logs (PROC-03, PROC-16)

Walk of the nine essential journeys in `DESIGN.md` §3, on the interactive design `design/Main.dc.html` (Night
drive, revision 5), 1333 × 640, Night and Day. Date: 2026-12-06.

**Limits of this walk.** The builder (the agent that made the screens) walked the journeys, so this is not an
independent review (PROC-10 needs 3 reviewers who did not make the screens). The design has no real chip, microphone
or CAN bus: values are examples. Screenshots are from the browser audit (`scratchpad/hb/run-main3.cjs`); they are not
kept in the repository.

Score (HighBar PROC-03): 1 cannot finish; 2 finishes with a workaround; 3 finishes with friction; 4 smooth, with
small flaws; 5 smooth and finished. Target: 4 or more for each journey.

Severity: S1 blocks the goal; S2 costs the goal or trust; S3 friction; S4 polish.

| ID | Journey | Score | Open S1/S2 |
|---|---|---|---|
| J1 | First open | 4 | 0 |
| J2 | Change one band and hear it | 3 | 1 |
| J3 | Compare A and B | 3 | 1 |
| J4 | Auto-tune with a USB microphone | 3 | 1 |
| J5 | Time-align for the driver seat | 4 | 0 |
| J6 | HK amp fade, balance and tone | 3 | 1 |
| J7 | Find the volume stage that clips | 4 | 0 |
| J8 | Share a preset with another car | 2 | 2 |
| J9 | Restore after a firmware update | 4 | 0 |

Five journeys are below the target of 4. The next design work is the S1 and S2 items below, in this order: J8, J2,
J3, J6, J4.

## J1. First open

Persona: the owner, first start of the app in the parked car. Goal: see what the car does now, as a curve.

| Step | What happens | Friction | Rule | Sev. |
|---|---|---|---|---|
| 1 | Start view "Reading the sound chip": four check rows, 2 seconds | None | STATE-02 | |
| 2 | "The current settings are read", one action "Show the current EQ" | None | COMP-01 | |
| 3 | Tune opens with the read-only preset "Current head-unit EQ", 16 bands | The preset chooser does not say "read from the chip" in Tune; only the Presets screen does | no rule | S4 |
| E1 | Service missing: octagon + "Not found", "Nothing was changed", "Try again" | No second channel (help page or export of the check) | PROC-23 | S3 |
| E2 | Other chip: triangle + "Sound id 3, not 6" | "Try again" cannot help with a different chip; a better action is "Show the head-unit details" | STATE-12 | S3 |
| E3 | No reply in 5 seconds: "Try again in a moment" | None | | |

## J2. Change one EQ band and hear it

Persona: the owner, parked, music playing. Goal: cut a peak and hear the change.

| Step | What happens | Friction | Rule | Sev. |
|---|---|---|---|---|
| 1 | Select a band on the graph or in the list; value tiles show frequency, gain, Q with source tags | None | | |
| 2 | − / + or drag; the curve changes at once (0 ms) | None | MOT-03 | |
| E1 | Debounce drops a value or the echo update does not arrive | **No design.** The tile does not show "Not confirmed by the chip" | STATE-12, DATA | **S2** |

## J3. Compare A and B while listening

Persona: the owner, parked or driving. Goal: hear two tunes and keep the better one.

| Step | What happens | Friction | Rule | Sev. |
|---|---|---|---|---|
| 1 | Presets: "Load to B" changes to "On B" | None | STATE-12 | |
| 2 | Header: A / B / Bypass | The header does not name the preset on B | no rule | S3 |
| E1 | B is empty | **No design.** B can be selected with nothing on it | STATE-04 (empty state) | **S2** |
| E2 | The source changes during the compare | No design | | S3 |

## J4. Auto-tune with a USB microphone

Persona: the owner with a UMIK-1. Goal: a measured preset, saved with a name.

| Step | What happens | Friction | Rule | Sev. |
|---|---|---|---|---|
| 1–4 | Microphone, Level, Measure (5 places), Review, Save | None | | |
| E1 | No microphone connected | **No design.** Step 1 shows "USB measurement microphone" even when none is connected | STATE-04 | **S2** |
| E2 | A call or a navigation prompt during a sweep | Only a note in step 3 ("It stops during calls…"); no paused state | STATE-12 | S3 |
| E3 | Level too low | Caution line under the bar | | |

## J5. Time-align for the driver seat

Persona: the owner with a tape measure. Goal: the centre image in front of the driver.

| Step | What happens | Friction | Rule | Sev. |
|---|---|---|---|---|
| 1 | Speakers, Alignment: distances, Driver seat | None | | |
| E1 | Surround off: delays not applied | Caution line at the delays | STATE-12 | |
| 2 | The switch for surround is in the same view | Small: the caution line does not say where the switch is | no rule | S4 |

## J6. HK amp fade, balance and tone

Persona: the owner. Goal: fade a little to the rear, flat tone.

| Step | What happens | Friction | Rule | Sev. |
|---|---|---|---|---|
| 1 | Speakers, HK amp: six rows with steppers, "Read from the HK amp" | None | | |
| E1 | Amp page absent (update 112 = 0) | **No design.** The rows show values that the app cannot read | DATA, STATE-04 | **S2** |
| E2 | CAN read-back late | No "Waiting for the amp" state | STATE-02 | S3 |

## J7. Find the volume stage that clips

Persona: the owner hears distortion at high volume. Goal: no clipping at volume 36, same loudness.

| Step | What happens | Friction | Rule | Sev. |
|---|---|---|---|---|
| 1 | Processing, Volume chain: four stages with values and sources | None | | |
| 2 | "Run the volume check": 8 volumes measured with 2 tones, volume 34 "Clips at 63 Hz" (triangle), volume 36 "Not played" | None | | |
| 3 | Suggestion 78 % to 70 % and 38 to 42, "Apply these values" | None | | |
| 4 | "Applied", values tagged "Set by the app", "Restore 78 % and 38" | The result after Apply is calculated, not measured again; the text says so | DATA | S4 |
| E1 | No microphone | Not designed in this tab (same gap as J4 E1) | STATE-04 | S3 |

## J8. Share a preset with another car

Persona: another FYT owner. Goal: open the preset in their car.

| Step | What happens | Friction | Rule | Sev. |
|---|---|---|---|---|
| 1 | Presets: Share | **No design** after the system share sheet: no file name, no QR code view | STATE-12 | **S2** |
| 2 | Import file / Scan QR code | **No design** for the result, and none for a preset from a different chip or different speakers | STATE-04, DATA | **S2** |

## J9. Restore after a firmware update

Persona: the owner after a head-unit update. Goal: the tune back, and know what changed.

| Step | What happens | Friction | Rule | Sev. |
|---|---|---|---|---|
| 1 | Start view "The head-unit software changed": five check rows, two named outcomes | None | COMP-12 | |
| 2 | "Apply “Recommended v3, WRX HK”": Tune shows the tune; Exact is off with a caution line at the cause | None | STATE-12 | |
| 3 | System, Head unit: "Not writable since the update" (triangle) | None | | |
| E1 | IPC commands changed (not the same) | Not designed: only the "same commands" case | | S3 |
