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
