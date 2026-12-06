# Soundstage DSP: Android app

The app for the owner's FYT head unit (UIS7865, Android 14, C32107 DSP, factory Harman Kardon amp). It follows the
interactive design `design/Main.dc.html` (Night drive) and the device facts in `docs/`.

**No APK is built in this repository until the owner says so.** The code is compile-checked, unit-tested and linted
without building an APK (see "Checks").

## Structure

| Part | Files | What it does |
|---|---|---|
| Head-unit service (layers A, B) | `ipc/SyuClient.kt`, `src/main/aidl/com/syu/ipc/` | Binds `com.syu.ms`, registers every update code with `register(…, 1)` and again after each reconnect, one command thread per module, back-off reconnect, releases the app mute on exit |
| Direct chip access (layer C) | `chip/ChipAccess.kt`, `src/main/cpp/i2c.c` | Probe of `/dev/i2c-4` (0x0001 = 0x1C), exact biquads to the EQ slots (Q5.27), spectrum read at 0xA000; one bus thread |
| DSP maths | `dsp/Eq.kt` | RBJ filters, user bands → chip bells (1 dB steps, shelves as two bells), chip error, Q and gain raw values |
| Audio | `audio/Fft.kt`, `audio/Spectrum.kt`, `audio/Measure.kt` | 16384-point FFT, media capture / visualizer / microphone / chip spectrum, pink noise and sine, RTA, THD, auto-tune solver, calibration files |
| Data | `data/Presets.kt` | Presets in an atomic JSON file, import checks (format, chip, band count), settings |
| Logic | `state/Controller.kt`, `state/Model.kt` | Start states (J1, J9), EQ push with echo confirmation, A/B/Bypass, presets, speakers, HK amp, processing, volume check, auto-tune, system check |
| Service | `service/DspService.kt` | Foreground service: keeps the binding and the chip re-writes alive; owns the media capture; starts after boot |
| Screens | `ui/*.kt`, `MainActivity.kt` | Night drive in Jetpack Compose: rail, header, Tune, Speakers, Auto-tune, Processing, Presets, System, start view, dialogs |

## Checks (no APK)

```bash
./gradlew :app:compileDebugKotlin :app:externalNativeBuildDebug :app:testDebugUnitTest :app:lintDebug
```

State on 2026-12-06: compiles; native helper builds for arm64-v8a and armeabi-v7a; 11 of 11 unit tests pass; lint
0 errors.

## Build and sideload (only when the owner says so)

1. Build: `./gradlew :app:assembleDebug` (needs the Android SDK 34 and NDK 26.3; set `sdk.dir` in `local.properties`).
2. Install over ADB: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
3. First open: allow notifications; the start view reads the chip ("Show the current EQ").
4. On the device, check once (`docs/APP_INTEGRATION.md` §8): the chip id is 6; one EQ edit comes back as its echo;
   System, Head unit shows "Direct chip access: Writable"; the media spectrum asks for the capture consent.

## Differences from the design (to settle with the owner)

| Design | App | Why |
|---|---|---|
| Processing, Road noise (bass rises with speed) | Not in the app; "Stock speed volume" moved to Loudness and bass | No speed signal from the car is known yet (ADB S7/S8) |
| Processing, Media effects: exact gain for media, stock effects | Limiter and night compressor only | The C32107 has no stock surround or DTS (`APP_INTEGRATION` §2 no-ops); exact filters on the chip replace the media residual |
| System, This car: speaker list and passive filter model | Not in the app | A calculator, not a control; can be added later |
| System check: 8 acoustic tests | 8 capability checks the app can run alone (service, chip, chip access, HK amp, protocol, effects, capture, microphone) | The acoustic tests need sweeps and answers by ear that are not designed in detail |
| Presets: Scan QR code | Import file and Share (system share sheet) | No camera library; a QR code holds too few bytes for 16 bands at full precision |

## Still to verify on the head unit

- The delay formula (0.08 ms per step) with the microphone.
- Whether CarPlay and Android Auto allow playback capture (ADB S13), and live levels at 0xA000 (S14).
- Whether night mode follows the dash lights (S9); the Automatic theme uses it.
- dB per HK amp step (the diagram assumes 1.5 dB).
