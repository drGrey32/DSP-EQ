# Soundstage DSP: Android app

The app for the owner's FYT head unit (UIS7865, Android 14, C32107 DSP, factory Harman Kardon amp). It follows the
interactive design `design/Main.dc.html` (Night drive) and the device facts in `docs/`.

The owner asked for the first debug APK on 2026-12-06. APKs are not committed (`.gitignore`).

## Structure

| Part | Files | What it does |
|---|---|---|
| Head-unit service (layers A, B) | `ipc/SyuClient.kt`, `src/main/aidl/com/syu/ipc/` | Binds `com.syu.ms`, registers every update code with `register(…, 1)` and again after each reconnect, one command thread per module, back-off reconnect, releases the app mute on exit |
| Direct chip access (layer C) | `chip/ChipAccess.kt`, `src/main/cpp/i2c.c` | Probe of `/dev/i2c-4` (0x0001 = 0x1C), exact biquads to the EQ slots (Q5.27), spectrum read at 0xA000; one bus thread |
| DSP maths | `dsp/Eq.kt` | RBJ filters, user bands → chip bells (1 dB steps, shelves as two bells), chip error, Q and gain raw values |
| Audio | `audio/Fft.kt`, `audio/Spectrum.kt`, `audio/Measure.kt`, `audio/Sweep.kt`, `audio/Recording.kt` | 16384-point FFT, media capture / visualizer / microphone / chip spectrum, pink noise and sine, RTA, THD, auto-tune solver, calibration files |
| Data | `data/Presets.kt` | Presets in an atomic JSON file, import checks (format, chip, band count), settings |
| Logic | `state/Controller.kt`, `state/Model.kt` | Start states (J1, J9), EQ push with echo confirmation, A/B/Bypass, presets, speakers, HK amp, processing, volume check, auto-tune, system check |
| Service | `service/DspService.kt` | Foreground service: keeps the binding and the chip re-writes alive; owns the media capture; starts after boot |
| Screens | `ui/*.kt`, `MainActivity.kt` | Glass (DESIGN.md 10.29) in Jetpack Compose: sidebar, toolbar, EQ, Presets, Sound, Speakers, Settings; the Auto-tune, System check and Volume check sheets; start view, dialogs |

## Checks (no APK)

```bash
./gradlew :app:compileDebugKotlin :app:externalNativeBuildDebug :app:testDebugUnitTest :app:lintDebug
```

State on 2026-12-06: compiles; native helper for arm64-v8a and armeabi-v7a; 14 logic tests and 12 screen tests pass
(the screen tests draw each screen at 1333 × 640 dp to `app/build/screens/` with Robolectric; set `ROBOLECTRIC_DEPS`
to a folder with the Android 14 runtime jar); lint 0 errors.

## Build and sideload

1. Build: `./gradlew :app:assembleDebug` (needs the Android SDK 34 and NDK 26.3; set `sdk.dir` in `local.properties`).
2. Install over ADB: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
3. First open: allow notifications; the start view reads the chip ("Show the current EQ").
4. On the device, check once (`docs/APP_INTEGRATION.md` §8): the chip id is 6; one EQ edit comes back as its echo;
   System, Head unit shows "Direct chip access: Writable"; the media spectrum asks for the capture consent.

## Features that differ from the design in detail

| Design | App | Why |
|---|---|---|
| Road noise follows the car speed | Follows the head unit's GPS speed (location permission) | No speed signal from the car is known yet (ADB S7/S8) |
| Media effects: stock effects (surround, DTS) | Not shown | Those commands do nothing on the C32107 (`APP_INTEGRATION` §2) |
| Presets: Scan QR code | "Import QR image" (a photo or screenshot of the code) and a QR code in Share | The head unit has no front camera |
| System check: example results | Real measurements; each test sets the changed setting back. Checks 4 and 8 need the USB microphone | The head-unit microphone runs through noise reduction (audit D7) |

## Still to verify on the head unit

- The delay formula (0.08 ms per step): the system check 7 again, with the fixed click timing (audit D6).
- Media spectrum: "Allow capture" opens the Android consent; with Spotify or Android Auto the spectrum starts at 20 Hz
  and an EQ change shows at its frequency; with CarPlay the chip spectrum is shown with its caution (audit D11–D13).
- System check 1 and 2 again (audit D4, D5): both sides play; the HK amp fade changes the level.
- Whether the USB microphone avoids the head unit's noise reduction: no `AudioRecordNr_Init` in the logcat while the
  system check runs with the USB microphone (audit D7).
- Live levels at 0xA000 (S14). Playback capture (S13): Android Auto allows it, CarPlay does not (2026-12-06).
- Whether night mode follows the dash lights (S9); the Automatic theme uses it.
- dB per HK amp step (the diagram assumes 1.5 dB).
- The service filter formula: the app assumes α = sin ω / (2Q/A) and sends Q·A (`Eq.SERVICE_ALPHA_SCALED`, audit
  C37). Confirm with ADB S15 and the system check "EQ model check".
- The sub filter codes in Hz (audit C49): the Sub output tab shows the code only.
