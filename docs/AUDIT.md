# Audit, 2026-12-06

Scope: the interactive design (`design/Main.dc.html` and its sources), its logic (`design/nightdrive/_script.part`),
all screens and start states, against HighBar 4.0.1 and `DESIGN.md`. Night and Day, 1333 × 640.

Method: HighBar static check (`highbar-check.mjs`), browser audit (`highbar-page` audit) on 40 views per theme,
screenshots and grayscale looked at, a script that lists logic values that no screen uses, a walk of each control.

Limit: the repository had no Android app and no backend before this audit. "Backend" here means the design's logic,
which is also the specification for the app.

## Findings register

| ID | Sev. | Screen | Finding | Rule | Fix | State |
|---|---|---|---|---|---|---|
| A1 | S2 | Tune | B and Bypass changed only the label; the graph did not change. B could be chosen with nothing on it | STATE-04, STATE-12 | B shows the preset on B; B is disabled until a preset is loaded to B; Bypass shows the flat response and the media spectrum without EQ; "Back to A" | Fixed |
| A2 | S3 | Tune | Fine steps had logic but no control after revision 6 | Feature parity | "Fine" switch in the band row | Fixed |
| A3 | S3 | Tune | Solo, "Reset all bands" and the chip-result switch had logic but no control | Dead code | Removed. "Flat" preset replaces reset; the chip result line shows by itself when it differs (Exact off) | Fixed |
| A4 | S3 | System, This car | "Change" buttons on the speakers did nothing | STATE-12 | Removed; the speakers are fixed for this car | Fixed |
| A5 | S3 | Several | Switches named only "On" or "Off" for screen readers | A11Y-05 | Each switch has a name (Surround stage, Fine steps, Band on, …) | Fixed |
| A6 | S4 | Logic | About 25 values computed but not shown (legend, readout, notes, source tags, a second EQ-mode list, speaker details) | Dead code | Removed (about 3 kB) | Fixed |
| A7 | S4 | Logic | Loudness and road-noise curves were computed only for removed text | Efficiency | Removed | Fixed |
| A8 | S2 | Tune | No state when the chip does not confirm a write (J2) | STATE-12 | The app shows "Not confirmed by the chip" at the value tile (app spec, `app/README.md`) | Done in the app |
| A9 | S2 | Presets | Import, QR code, Share and Load calibration open system screens; the result (wrong chip, wrong file) is not designed (J8) | STATE-04 | The app validates the file and shows the reason inline (app spec) | Done in the app |
| A10 | S3 | Auto-tune | No state for "no microphone connected" (J4) | STATE-04 | The app disables the USB choice with "Not connected" (app spec) | Done in the app |
| A11 | S3 | Speakers | No state for "HK amp page absent" (update 112 = 0) (J6) | STATE-04 | The app hides the HK amp tab and says why (app spec) | Done in the app |

## Checked and correct

- Static check: 0 errors, 0 warnings. Browser audit: only the cabin ambient light (approved deviation).
- One primary button per view and per dialog; targets 48 dp; contrast; no text overflow; no console errors.
- Navigation: the rail reaches the six screens from every screen; tabs inside Speakers, Processing and System; the
  start view has no rail and one action; dialogs close with Cancel; Undo restores a deleted band or preset.
- Every value on screen has a control or a source; every caution has a triangle and a word.

## Seen and kept

- The ambient light and the spectrum fill (TELL-01/26) and hidden scroll bars (PLAT-08): owner decisions.
- Example values (system check, volume check, auto-tune result) stay marked as examples in the design.

## App audit (2026-12-06)

The app (`app/`, Kotlin and Compose) was written from the design and the docs, then checked without an APK:
compile, native build (arm64-v8a, armeabi-v7a), 11 unit tests, Android Lint (0 errors).

| ID | Sev. | Finding in the app code | Fix | State |
|---|---|---|---|---|
| B1 | S2 | Every EQ edit sent the EQ-mode command; the service then rewrites all 16 bands | Send the mode only when it differs from the service's value | Fixed |
| B2 | S1 | The volume check could leave the volume at 36 when the starting volume was not known | Refuse to start until the volume is known; always restore it | Fixed |
| B3 | S1 | An HK amp stepper pressed before the amp reported its values sent volume 0 | No HK command from an unknown value | Fixed |
| B4 | S3 | The microphone spectrum started without the microphone permission | Ask first | Fixed |
| B5 | S3 | Test signals change the head-unit source without a word | The volume-check dialog and the level step say so | Fixed |
| B6 | S2 | The PCM spectrum moved 16384 values for each sample | Circular buffer | Fixed |
| B7 | S3 | "Not confirmed by the chip" used the chip band number; with shelves (two chip bands) it could mark the next band | Each chip band keeps the number of its user band | Fixed |

Not checked: the Compose screens were not rendered (no device or emulator here). The design screenshots are the
reference; check the app screens on the head unit at the first install. Differences from the design are listed in
`app/README.md`.

### Second pass: missing features (2026-12-06)

Added road-noise compensation (GPS speed), exact gain for media (24-band pre-EQ of the residual), the 8 acoustic
system checks, This car (speakers, amplifier, passive filter calculator), QR codes for presets. Screen tests
(Robolectric, 12 screens at 1333 × 640 dp) render without errors; the band list was widened after the first
screenshots cut the gain value. First debug APK built for the owner.

## Third pass: every control and the logic (2026-12-06)

Method: (1) `ControlsTest` pushes every button, segment, switch, stepper and text field on every screen through the
real controller: all about 70 checks pass. (2) Screen tests render each screen; three width faults confirmed by
screenshot. (3) Two independent code reviews (screens; logic against the protocol docs). Duplicates merged. Open = not
fixed yet. Severity: S1 safety, sound left wrong, or crash; S2 wrong behaviour; S3 friction or robustness; S4 polish.

**Status, version 0.1.2:** C1–C70 are fixed, with two exceptions:

- C37 (service filter formula): the app now models the service bells with α = sin ω / (2Q/A) and sends Q·A, so the
  chip makes the bell that the app draws (`Eq.SERVICE_ALPHA_SCALED`). This comes from the two notes of the decompile
  session (C32107_DSP §2.2, HEADUNIT_AUDIO §6). The decompiled code itself is not in this repository, so it was not
  read again. Confirm it with ADB step S15 (pull `com.syu.ms`) and with the "EQ model check" of the system check in
  the car. If the code shows the standard form, set the flag to false.
- C49 (sub filter codes in Hz): won't fix now. The code-to-Hz table is not known; the Sub output tab shows the code
  and says so. S5 (stock EQ log) can give the table.

New tests: RTA flat for pink noise (summed columns), left-right click offset, refusal of non-finite imported values,
service Q round trip. `ControlsTest` and 29 screen tests pass; lint 0 errors.

### S1: safety, sound left wrong, crash

| ID | Where | Finding |
|---|---|---|
| C1 | Auto-tune Level | Pink noise keeps playing after a screen change or leaving the app; nothing stops it but its own button |
| C2 | Volume check | Plays a 63 Hz tone up to volume 36; runs during calls; cannot be stopped; restores the volume only if the link is up |
| C3 | System check | An error leaves fade, sub, HK balance, surround, delays, EQ band 8 and Bypass changed; cannot be stopped |
| C4 | All long runs | Auto-tune, volume check and system check have no Stop button; they keep running on another screen |
| C5 | HK amp | Only the volume is checked for "not read": a step from an unread fade, balance or tone (−1) sends full front, full left or −9 |
| C6 | Logic | No crash handler: an audio or microphone error in a job crashes the app (and can leave B or Bypass on the chip) |
| C7 | Test signal | One shared signal player without a lock: two jobs can start two players, and one cannot be stopped |
| C8 | Presets import | NaN values pass the checks; loading such a preset crashes, and saving fails for the rest of the session |
| C9 | Unsaved dialog | The three buttons do not fit: the main one ("Save, then load") is a blue dot (screenshot) |
| C10 | Tune graph | A drag first moves the previously selected band to the finger, not the touched one |
| C11 | Dynamic EQ | Road and loudness shelves are saved in the head unit: if the app stops at speed, up to +6 dB of bass stays for all sources |

### S2: wrong behaviour

| ID | Where | Finding |
|---|---|---|
| C12 | Tune graph | A touch on a band dot only selects it; drag works only beside the dot |
| C13 | Tune graph | Notch and low cut: grabbed at the wrong height, and a drag writes a hidden gain |
| C14 | Tune | Every spectrum frame redraws the whole screen and recalculates all curves on the UI thread |
| C15 | Tune | With 16 bands the Add band button is squeezed (screenshot) |
| C16 | Tune | Undo of a deleted band restores into the bank or preset that is open at Undo time |
| C17 | B and Bypass | Load to B while B is on does not send B; deleting the preset on B leaves "on B"; B and Bypass change the chip to linked mode and the front/rear split is lost |
| C18 | Presets | "Revert to saved" discards edits with no Undo; "Save, then load" on a read-only preset loses the edits |
| C19 | Dialogs | Name field cannot be edited (not even Backspace) when the name is longer than 40 |
| C20 | Speakers | High-pass, sub and surround show made-up defaults until the chip reports; a step starts from them |
| C21 | Speakers / Tune | A low cut band and the Speakers high-pass drive the same command; each EQ push overwrites the other; the low cut never goes to the rear and is never removed |
| C22 | Speakers | Delays: rear delays are overwritten; delay update 34 is not read; delays sent while surround is off do nothing |
| C23 | First run | In front/rear mode the app reads only the front bank and overwrites the rear bank |
| C24 | Auto-tune | The RTA reads pink noise as −3 dB per octave, so the solver cuts bass and boosts treble wrongly |
| C25 | Auto-tune | The USB microphone choice is not used (the default input records); a call during a position keeps a partial result |
| C26 | Auto-tune | The step tabs skip the microphone permission |
| C27 | Volume check | Suggested values mix units (volume steps against %); first-step clipping gives nonsense |
| C28 | System check | The delay calibration compares two separate recordings, so its result is random |
| C29 | Loudness (app) | Does not follow volume changes |
| C30 | Chip bands | Loudness and road bands are not counted against 16; overflow is dropped silently; shelves become single bells in exact mode |
| C31 | Exact filters | One failed write turns exact off for the session without resending the service bands |
| C32 | Chip bus | Slot writes are two transactions (the service can change the selector between them); spectrum reads and the boot probe ignore the setup wait |
| C33 | Presets file | One bad entry replaces all presets with the defaults, and the next save overwrites the file |
| C34 | Spectrum | Media spectrum needs the microphone permission but does not ask; the spectrum does not restart after the app returns; the capture prompt opens over the start view |
| C35 | Road noise | Denied location still turns it on and saves it |
| C36 | Amplifier choice | Has no effect anywhere |
| C37 | Model check | The service may use α = sin ω / (2Q/A) (C32107_DSP §2.2); the app uses the standard form. Verify against the decompiled J1 |

### S3: friction and robustness

| ID | Finding |
|---|---|
| C38 | No Back button handling: Back closes the app with a dialog open; the dialog comes back next time |
| C39 | Empty name: Rename and Save stay active and do nothing |
| C40 | Theme tile on the rail ends Automatic with one tap and never shows "Auto" |
| C41 | Band list: 4 of 16 visible; the selected band is not scrolled into view |
| C42 | "Not confirmed by the chip" is cut (screenshot); the mark can stick to the wrong band |
| C43 | Header slot: the reconnect caution is long and hides a pending Undo |
| C44 | Passive filter: two rows hidden in a small scroll; values lost on restart |
| C45 | Radio rows: only the text responds, not the circle |
| C46 | QR code is re-made on every state change |
| C47 | "Restore … and -1" when a value was not read |
| C48 | Tabs return to the first tab after a screen change |
| C49 | Sub filter codes shown as "Code 11" without Hz |
| C50 | Service client maps used from four threads; retries stack; commands while the link is down are lost |
| C51 | Same-band frequency, Q and gain sent 20 ms apart, inside the service's 100 ms debounce |
| C52 | Pushes from the system check and the editor can interleave |
| C53 | Wake: fixed 4 s wait instead of waiting for the setup echoes |
| C54 | Try again does not ask the service for its values again |
| C55 | Microphone foreground-service type never used; measurements after leaving the app record silence |
| C56 | Media capture stays on after the spectrum is off; an old capture's stop can drop the new one |
| C57 | Leaving for the file picker or the capture prompt also resets A/B |
| C58 | Effects instance leaked on error; no control-status listener |
| C59 | Two saves can overlap |

### S4: polish

C60 disabled round buttons look enabled; C61 passive steps drift (truncation); C62 Undo 44 dp and not underlined;
C63 measure positions placed for a fixed box; C64 missing semantics (step tabs, chooser name, scrim, name field);
C65 help lines left ("Rings: …", "Type a new name."), rings drawn with no HK amp; C66 chip curve line and the 400 ms
auto-tune moment from the design are missing; C67 Save highlight differs from the design; C68 dead code
(`stop()`, `disconnect()`, `refresh()`, unused `flat`, unbounded shelf cache); C69 voice/nav updates 57/111 not
registered; C70 `MEDIA_COARSE` mapped wrong.

## Head-unit test of 0.1.2 (2026-12-06)

Source: the owner's run on the car (`docs/evidence/2026-12-06/`, the screenshots, the photos, the logcat of two system
checks). No crash and no ANR from the app in the logs.

| ID | Sev. | Screen | Finding | Cause | Fix | State |
|---|---|---|---|---|---|---|
| D1 | S2 | All | Text cut off: rail "Auto-t…", "Proces…"; tab "Sub outp…"; band chips "140 …"; "Capacito r"; "External a…"; the Frequency, Gain and Q values cut at the bottom | The head unit uses Android font size 1.25 (`font_scale=1.25`); the app was made and tested at 1.0 | The rail, band chips, value tiles, bands area and preset chooser grow with the font size (`fsk()`; design `--fsk`); band chips show "140", "3.5k" (the unit is on the axis and in the Frequency tile); passive-filter values at heading size; amp choice "Other". The screen tests and the design audit now also run at 1.25 | Fixed |
| D2 | S2 | Tune, Speakers | With the HK amp, the head-unit rear outputs do not reach the rear speakers (owner listening test); rear EQ, rear high-pass and rear delays have no effect | The HK amp takes only the front pair and makes every speaker and the sub from it | HK amp: the EQ is always linked (no Linked/Front/Rear); High-pass has one row, "Head-unit output", with a caution above 30 Hz ("Also removes the bass below N Hz from the sub") | Fixed |
| D3 | S3 | Speakers | The Sub output tab with the HK amp: the head-unit sub output has no effect (system check 3) | | No Sub tab with the HK amp; the tab is "Sub" for the other amps | Fixed |
| D4 | S2 | System check | 1 "Left and right routing" said "Only the right side plays" twice; both sides play | The left side was measured first, while the head unit still un-mutes the app (~0.9 s after the sound starts, logcat `soundMute`); the test needed only 10 dB over the quiet level | 1.2 s wait in each level measurement, a warm-up, then left, right, left; a side is silent only when near the quiet level and 15 dB below the other side | Fixed |
| D5 | S2 | System check | 2 "Head-unit fader" (4.1 and 10.8 dB) tested a control that only turns the fronts down | Front/rear is the HK amp's job | With the HK amp, check 2 is "HK amp fade": fade 1, then 19, then back | Fixed |
| D6 | S2 | System check | 7 "Delay calibration" gave 1.136 and 0.648 ms per step | The code assumed the recording starts with a left click; it starts at a random point, so left and right were mixed up | Right clicks a third of a period after the left clicks; the two click phases are found in the folded recording and the short gap tells which is left; median of 3 recordings per setting. Test with 4 start points | Fixed |
| D7 | S2 | System check | 4 "HK amp step size" (0.1, 0.3 dB) and 8 "EQ model check" (±4.8, ±3.0 dB) are not repeatable | The head-unit microphone runs through the head unit's noise reduction (logcat `AudioRecordNr_Init`, `AudioRecordCvs_Proc`; `UNPROCESSED` is not supported) | With the head-unit microphone, 4 and 8 say "Needs the USB microphone" | Fixed |
| D8 | S3 | System check | "Measured with the microphone at the driver's head" under results from the head-unit microphone | Fixed text | The note names the microphone; the start dialog says which microphone and that 4 and 8 need the USB one | Fixed |
| D9 | S4 | Speakers | Sub filter codes read as 0 and 0 (the tests assumed 11 and 2) | The service reports 0 with this car | No change: shown as read. The tab is hidden with the HK amp (D3) | Kept |
| D10 | S3 | Tune | "Capture not allowed: coarse analyser" with CarPlay | `com.syu.carlink` (targetSdk 23) does not allow playback capture (S13) | No change: the caution is correct. Use Chip or Mic for CarPlay | Kept |

Not confirmed yet: the service filter model (C37). The upload had no S15 files (`pm path com.syu.ms` and the APK), so
the decompiled code is still not available.

### Spectrum (owner photos, 2026-12-06)

| ID | Sev. | Finding | Cause | Fix | State |
|---|---|---|---|---|---|
| D11 | S2 | Media spectrum starts at about 47 Hz, does not follow the music, and looks glitchy | Without the capture consent the app fell back to Android's Visualizer: 1024 points (47 Hz steps), 8-bit, scaled to full height each frame, before the chip. The consent was never given on the head unit | Visualizer fallback removed. Without the consent, Tune says "Media spectrum needs the capture consent" with "Allow capture" | Fixed |
| D12 | S2 | Capture spectra jump 10–20 dB per column and frame | One value per pixel column without smoothing | 1/24-octave power average and a time average (fast rise, slower fall) for Media and Mic | Fixed |
| D13 | S2 | CarPlay blocks capture (`com.syu.carlink`, targetSdk 23): the capture gives silence | Android rule for apps that target API < 29 | While the capture is silent and the chip hears music, Media shows the chip spectrum and says "This app blocks capture: chip spectrum shown"; it goes back to the capture when captured sound returns | Fixed |

The Media spectrum is the capture before the chip plus the EQ curve, so an EQ change shows at once at its frequency
and by its gain, 20 Hz–20 kHz at 2.9 Hz resolution. The chip spectrum (after the DSP, all sources) has 16 bands: that is
the chip's limit. With CarPlay, a high-resolution spectrum after the EQ needs the microphone (Mic; best with the USB
microphone).

## HighBar audit of the app, 2026-12-07

### Scope and method

- Build: `main` at 0b0eda8 (app source after the 0.1.2 fixes, not yet on the head unit). Screens: all 6 rail screens,
  all tabs, start states, dialogs, QR, 16 bands. 62 Robolectric renders of the real Compose code, font scale 1.0 and
  1.25 (the owner's setting), Night and Day.
- Automatic (measured): `highbar-check` on `design/` (7 files) and `app/src/main` (22 files): 0 errors, 0 warnings.
  Browser audit of the design, 43 views each in Night, Day and font size 1.25: 0 page errors, 0 findings (the known
  `div.amb` gradient line and script click failures excepted).
- Scored review (process/review.md step 6): 3 reviewers that did not build the app and had no build context, one per
  area (Tune and header; Speakers, Processing, Auto-tune; Presets, System, navigation, all strings, journeys). Evidence:
  renders, source, design sources, DESIGN.md, the HighBar rubric and checklists. Reports kept in the session only.
- Lead: looked at the key renders; confirmed every S1 finding and N1, N2, P1, P2, T7, T8 in the code (marked "L").
  Other findings are "Looked" by one reviewer with file:line evidence; the lead did not repeat them.

### Gates

| Gate | Result | Findings |
|---|---|---|
| G1 Data safety | Fail | T2 |
| G2 Honest values | Fail | T1, P1, P2, P5, N2 |
| G3 No silent failure | Fail | N1, T3, P3 |
| G4 Text intact | Fail | T7 |
| G15 Not generic | Fail | T8 |
| G5–G14 | Pass (on the renders) | — |

### Findings register

Deadline: S1 and S2 48 h after the owner's go; S3 and S4 7 days (PROC-02). Check: the test that must cover the fix.

| ID | Sev | Screen, state | What is wrong | Evidence | Rule | Fix | Check | State |
|---|---|---|---|---|---|---|---|---|
| T1 | S1 | Tune, Media/Mic spectrum | After about 1 s of silence no frames arrive and the last frame stays, so it looks live. A blocked capture with a not-writable chip freezes with no note. L | audio/Spectrum.kt:91, :141-144 | G2, DATA-08 | Show "No sound" and fade the trace when no frame arrives for 1 s; note when the fallback cannot run. | LogicTest spectrumStale | fixed |
| T2 | S1 | Tune, unsaved edits | A process restart loads the saved preset and sends it to the chip: the edits and the car's sound change without notice. L | state/Controller.kt:237-241 | G1, STATE-21 | Keep a draft of the unsaved bands; on start restore it and keep "Unsaved". | ControlsTest draftSurvivesRestart | fixed |
| N1 | S1 | Presets, Import file | A file that cannot be read or is 1 MB or more does nothing: no message. L | MainActivity.kt:32, :111 | G3, STATE-01 | Show "Not imported: the file cannot be read" inline, as for QR. | ControlsTest importUnreadable | fixed |
| P1 | S1 | Processing, Loudness | Off/Chip/App shows the app's saved value; the chip's reported loudness is never shown and the saved value is not sent at start. L | Controller.kt:275, AutoFxScreens.kt:174 | G2, DATA-09 | Show the chip value; mark a difference; send the setting at start. | ControlsTest loudnessFromChip | fixed |
| T3 | S2 | Header, Save | "Saved" shows when the file write fails; the error is only logged. L | Controller.kt:582-587 | G3 | On failure keep "Unsaved" and show "Not saved: storage error" in the header slot. | LogicTest saveFailure | fixed |
| P2 | S2 | Speakers, Alignment | Front delays are calculated from the distances, not read back; "0.00 ms" shows in the not-read state. (Reviewer: S1; lead: S2, the app is the writer.) L | Model.kt:39-45, SpeakersScreen.kt:163-167 | G2 | Show "Not read" until read; mark a difference from the chip readback. | ScreensTest speakers-notread | fixed |
| P3 | S2 | Auto-tune | A saved calibration file is applied after a restart with no name shown, cannot be removed, and is also applied to the built-in mic. | Controller.kt:120, :892, :918 | G3 | Show the file name with Remove; apply it only to the USB mic. | ControlsTest calibration | fixed |
| P4 | S2 | Auto-tune | The built-in mic can be chosen with no caution (AUDIT D7); the result shows error figures as valid. | AutoFxScreens.kt | G2 | Caution at the choice and on the result. | ScreensTest auto-builtin | fixed |
| P5 | S2 | Processing | Bass enhance and Stock speed volume show defaults (Off, +0 dB, 108 Hz) before the chip answers; one tap can send a value stepped from the default. | Controller.kt setters | G2 | "Not read" and the "never step from not read" guard. | ControlsTest notReadGuard | fixed |
| N2 | S2 | Start, Updated | "Changed: X to Y" shows " ms 1.2 to  ms 1.3", not dates; when only the firmware changes both sides are equal. L | Controller.kt:224, :230 | G2 | Store and show the two build dates (or the full strings when no date). | LogicTest firmwareLabel | fixed |
| T4 | S2 | Tune, band gain | "Not confirmed" shows only in the selected band's Gain tile, replaces the label, has no next step and mixes front/rear numbers. | TuneScreen.kt | G2 | Mark every unconfirmed band chip; keep the label; add "Send again". | ScreensTest tune-unconfirmed | fixed |
| T5 | S2 | Tune, frequency | Above 1 kHz the value shows 0.1k steps (1059 and 1122 Hz both "1.1k"); a press changes the sound but not the number. | TuneScreen.kt:70 | DATA-12 | Show 3 significant figures (1.06k, 1.12k). | LogicTest fmtF | fixed |
| T6 | S2 | Tune, Notch/Low cut | The ignored gain shows at full contrast; "24 dB/oct" is inferred but shown as fact; a Low cut that the high-pass overrides is drawn at its own frequency. | TuneScreen.kt | G2 | Disable Gain; mark the slope "assumed"; draw the overridden cut. | ScreensTest tune-lowcut | fixed |
| T7 | S2 | Tune, axis | "20k" is cut at font scale 1.25 (labels use a fixed offset). L | tune-night-fs125.png | G4 | Centre the labels; right-align the last. | ScreensLargeTextTest | fixed |
| T8 | S2 | All, cabin light | The ambient light is static, but the brief and DESIGN.md allow the gradient only because it follows the music loudness. L | ui/App.kt:69-71 | G15, TELL-01 | Drive it from the output level (attack 0.08, release 0.02). | owner decision 3 | fixed |
| T9 | S3 | Tune | The switches read "Fine On"; the band switch shows its state, not a name. | tune-night.png | COMP-31 | Label "Band on". | ScreensTest | fixed |
| T10 | S3 | Tune | Band chip and handle are linked by colour only; colours repeat after band 8; colour and number change mid-drag. | band16.png | COL-24 | Number on each chip; keep identity during a drag. | ControlsTest | fixed |
| T11 | S3 | Tune | Add band is disabled at 16 with no reason. | band16.png | COMP-06 | "16 bands is the chip's limit" at the button. | ScreensTest band16 | partly fixed, rest kept (see Seen and kept) |
| T12 | S3 | Tune | Graph cautions use internal terms ("Chip error", "direct chip access") with no next step; Chip option offered when it cannot work. | TuneScreen.kt | COPY-07 | Plain words and an action; disable Chip with reason. | string review | fixed |
| T13 | S3 | Tune | Media "after EQ" adds the intended curve, not what the chip runs; the dashed chip curve has no label. | Spectrum.kt, TuneScreen.kt | DATA-18 | Add the chip curve; label the dashed line. | LogicTest | partly fixed, rest kept (see Seen and kept) |
| T14 | S3 | Tune | Undo after band delete lasts 6 s (rule 10 s) and goes when the rail is tapped; delete and add are side by side. | Controller.kt | STATE-12 | 10 s, keep across screens; space the two buttons. | ControlsTest | fixed |
| T15 | S3 | All | No pressed state; steppers stay enabled at their limits. | Components.kt | polish | Pressed fill; disable at limit. | ControlsTest | fixed |
| T16 | S3 | Dialogs | TalkBack reaches controls behind a dialog; focus does not move into it. | Components.kt | A11Y-29 | Modal semantics; move focus. | ControlsTest | fixed |
| T17 | S3 | QR | "Scan this code on the other head unit": head units have no camera; the last line is the one word "file.". | qr.png | COPY-04 | "Save a photo of this code and import it on the other unit." | string review | fixed |
| T18 | S3 | Tune, parity | App states missing from the design; design handle rings, band outlines and right-aligned y labels missing from the app (handles 8–10 overlap). | band16.png | process/prototype-parity | Update the design, then the app. | parity list | fixed |
| P6 | S3 | Processing, HK amp | The bass-enhance step also overwrites the hidden rear frequency; "Gain, rear" does nothing with the HK amp. | Controller.kt | DATA-12 | Write front only; hide rear with HK. | ControlsTest | fixed |
| P7 | S3 | Speakers | Distance steppers stay active with "Both seats" but change nothing. | SpeakersScreen.kt | COMP-06 | Disable with reason. | ControlsTest | fixed |
| P8 | S3 | Speakers, key | Right is a square, so Right and Sub look the same in grayscale; "Sound image" and "Delay" have no mark. | speakers.png | G5, COL-24 | Diamond for Right; marks for the others (as the design). | ScreensTest | fixed |
| P9 | S3 | Speakers | "Not read" drawn as a bold 28 sp value. | speakers-notread-0.png | DATA-08 | Caption style, as elsewhere. | ScreensTest | fixed |
| P10 | S3 | Speakers | "Delay, left front" should be "left side" (the design); with the HK amp the delay moves the whole side. | SpeakersScreen.kt:164 | COPY-12 | Rename. | string review | fixed |
| P11 | S3 | Auto-tune result | No axes or grid; "After correction" is a prediction but reads as measured; "Measured" uses a band colour. | auto.png | DATA-18 | Axes; "Predicted"; neutral colour. | ScreensTest | fixed |
| P12 | S3 | Volume check | "The head unit clips…": an acoustic test cannot tell which stage clips. | AutoFxScreens.kt | DATA-18 | "Distortion rises above volume N." | string review | fixed |
| P13 | S3 | Volume check | "Applied" shows before the head unit confirms. | AutoFxScreens.kt | G2 | "Sending" until the readback. | ControlsTest | fixed |
| P14 | S3 | Processing | The Stock speed volume caution stays on Road noise after the control moved to Loudness. | fx-1.png | parity | Move it. | ScreensTest | fixed |
| N3 | S3 | Presets | The panel names the selected preset, but Save and "Save as new" act on the preset in use. | presets.png | NAV-07 | Name the preset in use in the buttons, or act on the selected one. | ControlsTest | fixed |
| N4 | S3 | Presets | Two Save controls (header and panel); "Saved" twice. | presets.png | NAV-07 | Keep the header Save only. | ScreensTest | fixed |
| N5 | S3 | All | Back outside a dialog leaves the app from any screen. | MainActivity.kt | PLAT-19 | Back goes to Tune, then leaves. | owner decision 2 | fixed |
| N6 | S3 | System, This car | The amplifier choice has no label; "Head unit" clashes with the tab of that name. | system.png | NAV-13 | Label "Amplifier"; option "None (head unit)". | ScreensTest | fixed |
| N7 | S3 | System, This car | Passive-filter graph has no axes or line labels (the design has both). | system.png | parity | Add them. | ScreensTest | fixed |
| N8 | S3 | System, Head unit | No loading or empty state: the list half is blank when no rows exist; the right panel is a fixed 420 dp at font 1.25. L | system-1-fs125.png | STATE-03 | "Reading…" and empty text; width × fsk. | ScreensTest | partly fixed, rest kept (see Seen and kept) |
| N9 | S3 | System check | Errors show as grey notes with no caution mark or next step. | Controller.kt | STATE-01 | Caution mark and action. | ScreensTest | fixed |
| N10 | S3 | Import | Refusals say what happened but not what to do; case after the colon varies. | Controller.kt | COPY-07 | Add the action; one case. | string review | fixed |
| N11 | S3 | Import | Success gives no feedback; new preset not selected and can be off-screen; duplicates allowed. | Controller.kt | STATE-13 | Select and scroll to it; mark a duplicate. | ControlsTest | fixed |
| N12 | S3 | All strings | Several words for one thing: "DSP chip"/"sound chip", "preset"/"tune", five names for the current chip settings, "Auto"/"Automatic", "Check again" for two checks. | ui/*.kt | COPY-12 | One term each (glossary in DESIGN.md). | string review | fixed |
| N13 | S3 | Start, other chip | Shows a code first; the only action, "Try again", cannot help. | start-*.png | COPY-02 | Words first; action "Continue without the chip". | ScreensTest | fixed |
| T19–T23 | S4 | Tune | Cut third band row as scroll hint; screen-reader names ("Less Frequency"); Q hides its second decimal; two renders do not prove their state; "B" with nothing loaded switches screens. | r1 | polish | — | — | fixed |
| P15–P23 | S4 | Settings | Disabled stepper values at full brightness; units as large as values; minus buttons not aligned (HK tab); "Stock effects" row missing; a caution with no triangle; unclear words ("Through", "Reference volume 30"); disabled USB-mic radio shown chosen; very long rows; "25 of 25" fixed. | r2 | polish | — | — | fixed |
| N14–N24 | S4 | Nav, strings | Theme tile looks like a destination; chooser chevron opens a screen; filter values not aligned; Le/Re/Fs/Qts not spelled out; straight quotes in `Deleted "…"`; state after a comma; OK mark on "software changed"; disabled "Reading" button; "push" for "tap"; tabs have no tab role; first-check note missing. | r3 | polish | — | — | fixed |

### Journeys (reviewer 3, 1–5)

J1 first open 4; first-time owner wants a good sound 3; J3 compare A and B 4; J8 share and import 3; J9 restore
after an update 3; expert switches preset fast 4; theme and driver side 4.

### Scores (0–10, median of 3 reviewers)

C1 4, C2 6, C3 8, C4 6, C5 8, C6 6, C7 6, C8 6. Weighted 6.1, provisional: the gates G1–G4 and G15 fail, so the
score does not count until the S1 and S2 findings are fixed (rubric §4).

### Checked and correct

Rail labels and the selected tile; one focal point (the curve) and a calm normal state; one primary button per view;
honest Bypass; Undo only in the header slot; outcome-named buttons in the Unsaved dialog; shape plus word on every
status; 48 dp targets; no cut text at font scale 1.25 except T7; the capture caution with its button; the fallback when
exact chip writes fail.

### Not checked

No real head unit (all findings are from renders and code); no TalkBack run; no font scale 2.0; no motion
recordings at 0.25×; no week of use; Day only on the Tune render; renders missing for the Sub tab, Auto-tune steps
2–4 and the running volume check (judged from code).

### Owner decisions

1. Fix order: S1 and S2 now (one package, design first), S3 next, S4 in the polish session. Recommended.
2. Back (N5): go to Tune first, then leave the app. Recommended.
3. Cabin light (T8): drive it from the music level as the brief says (recommended), or make it static and record
   the gradient as decoration in DESIGN.md.
4. Unsaved edits (T2): keep them over a restart and restore them as "Unsaved" (recommended), or ask on start.

### Result (2026-12-07, after the fixes)

The owner chose "fix all, with the recommendations": Back goes to Tune first; the cabin light follows the music level;
unsaved edits come back after a restart as "changed". Design first (`DESIGN.md` revision 9), then the app.

**Second review** (step 8): 3 new reviewers, who did not build the app and did not see the first reviewers' opinions,
checked every finding against the code and the renders.

| Area | Fixed | Partly fixed | Not fixed | New findings |
|---|---|---|---|---|
| Tune, header, rail, dialogs (T1–T23, N25) | 15 | 9 | 0 | 11 (1 S2, 3 S3, 7 S4) |
| Speakers, Processing, Auto-tune (P1–P23) | 19 | 4 | 0 | 10 (4 S3, 6 S4) |
| Presets, System, start, strings (N1–N24) | 17 | 5 | 0 | 12 (2 S2, 4 S3, 6 S4) |

The 3 new S2 findings were regressions of the fixes, all G4 (text cut at font size 1.25): the band chip cut "1.06k"
(T2-1), the update view broke the label "Head-unit software" (N2-1), and the preset list cut the name (N2-2). All
three are fixed. The other second-review findings were fixed too, except the ones under "Seen and kept" below:

- Tune: the chip shows the number and the triangle (T2-3); the handle of an unconfirmed band has a caution ring and
  says "not confirmed" to TalkBack; the header slot uses short texts ("Not saved", and Save is on again to retry; "B is empty: see
  Presets"; the chooser is narrower when Linked/Front/Rear is shown) and keeps a caution next to an Undo (T2-2, T2-4, T14); the dashed curve only on A with an error (T2-7);
  the Rear Low cut is compared with the rear high-pass (T2-8); A/B clears the unconfirmed marks (T2-9); the chip
  list moves only when the selected chip is out of view (T2-10); at most two cautions in the well, then "and N more"
  (T2-11); handles grow with the font size (T2-5); focus moves into a dialog (T16); the spectrum failure texts say
  what to do (T12).
- Settings: the diagram's delay rings use the chip's values (P2-2); "ms" smaller than the delay value (P16); the
  media-stream row reads its value when Processing opens and says when it is below the maximum (P2-1, P2-7, P23);
  "Restore offset" waits for the head unit's echo (P2-6); Measured is the faint line and the key is above the plot
  (P2-3, P2-4); the calibration has no OK mark when it is not used (P2-8); the distance labels fit (P2-5).
- Presets and System: duplicate import note outside the name (N2-3); the import selection keys on the import only
  (N2-7); the reading count says "of 32" in front/rear mode (N2-5); terms (N2-6: "Head-unit microphone only",
  "Media effects", "test sound", "head-unit EQ"); the chooser's spoken name has "on B" and "bypassed" (N2-8); the
  system check names and the "run the check" wording (N2-9); only the selected preset row has a fill (N2-10); the
  stock preset is "Head-unit EQ" everywhere (N2-11); on Presets the chooser has no arrow and no tap (N15); the update
  view shows build dates when both are known (N2).
- Tests added for each truth fix: spectrumStale, sendAgain, draftSurvivesRestart, saveFailureKeepsSave,
  importFeedback, notReadGuard, backGoesToTune, loudnessFromChip, calibration, delayTarget, applyWaitsForEcho,
  frequencyLabels, firmwareLabel, ambientFollowsLevel; renders for the new states (idle, unconfirmed, Low cut, notch
  in kHz, header with Linked/Front/Rear and "Not saved", B hint, Processing not read, Auto-tune head-unit microphone
  and result, System check failure, Head unit reading, import, start reading and other chip).

**Scores after the fixes** (0–10, median of the second reviewers, before their own S2 regressions were fixed):
C1 7, C2 7, C3 8, C4 6, C5 8, C6 7, C7 6, C8 7. Weighted 7.0 (first round 6.1). Gates G1, G2, G3, G15 pass; G4 failed
only on the three regressions above, now fixed (to be confirmed by the next review).

### Seen and kept

- T13: "after EQ" on the Media spectrum adds the chip's curve but not the loudness and road-noise bands. They change
  with volume and speed; adding them would make the shown curve move while the owner edits. Recorded, not changed.
- T11: the reason why Add is off is in the count line under the band chips, not next to the + button: the bands row
  has no room for it at font size 1.25.
- N8: the Head unit tab follows the design's layout (found items left, control paths right); the rows are the app's
  own checks, without the design's source codes (they are for a developer, not the owner).
- The cabin light moves only while a spectrum source runs (Media, Mic or Chip); with the Mic source it follows the
  cabin sound. With the spectrum Off it holds still.

### Not checked

No head unit (all from code and Robolectric renders), no TalkBack run, no font size 2.0, no motion recordings, no
week of use. The design review states for the faults are in System, Display ("Faults", "Media capture").
