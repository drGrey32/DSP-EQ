# Compatibility: any Android head unit, any car

The app must work in cars other than the owner's. It does this by **detecting**
what it can, **measuring** what it cannot detect, and **asking** only for the rest.
No feature may assume the owner's car.

## 1. Layers and how each is found

| Layer | How the app learns it | Fallback |
|---|---|---|
| Head-unit platform | Installed packages + system properties (`getprop`): `com.syu.ms` → FYT/SYU; `ro.build.fytmanufacturer`, `ro.fyt.uiid`, `ro.product.model`, `ro.board.platform` | Generic Android |
| DSP chip / variant | FYT: sound-module ID (module 4, update `1`) | — |
| DSP capabilities | Read, not assumed: band count and centres (update `18`), gain range, Q support (update `20` present), crossover groups (update `84`), delay faces (update `34`) | Hide what is not reported |
| Car / CAN decoder | FYT: module 7, update `1000` → car ID → protocol (`carId & 0xFFFF`) | No factory-amp controls |
| Factory amplifier | CAN protocol (amp page present: XP DATA 112, RZC 107, WC2 98–105) **+ system check** (below) | User selects |
| Signal routing (which outputs really play) | **System check with the mic** | User answers 4 yes/no questions by ear |
| Speakers | Speaker profile (database or user entry) **+ near-field measurement** | Generic profile by size |
| Passive parts | User entry in the passive filter model; checked by the near-field measurement | None |
| Cabin acoustics | **Auto-tune measurement** | Car class + dimensions → modelled modes and cabin gain |
| Media path (CarPlay, Android Auto, apps) | Test whether a global Android effect reaches the projection app's audio (CarPlay and Android Auto are tested separately: the head unit may use different apps for them) | Hardware DSP only |

## 2. Head-unit platforms

| Platform | Detection | DSP control | Status |
|---|---|---|---|
| FYT/SYU, AK7738 (module 15, 20) | `com.syu.ms`, module 4, ID 15/16/20 | 36 bands, Q 0.7–8, ±10 dB; 4 crossover groups; per-speaker delay | **Done** (`PROTOCOL.md`) |
| FYT/SYU, AKM7604 (module 11) | ID 11 | 36 bands (AKM layout), same command set | Same adapter; verify ranges on a device |
| FYT/SYU, customer 86 (module 6) | ID 6 | 16 bands (30 Hz–16 kHz), gain 0–24, Q 1–74 | Same adapter |
| FYT/SYU, BD3702 / SPHE8288 / SPHE8700 / SYS (1–5) | ID 1–5 | 13-band (`Fc_Value_H`) or basic tone controls | Same adapter, reduced feature set |
| Other platforms (MTCD/MTCE, TopWay/TS, Allwinner, Rockchip OEM, …) | Package / property signatures | Unknown until their EQ app is decompiled | **Generic mode** until an adapter is written |
| Any other Android head unit | — | None | **Generic mode** |

**Generic mode** still gives: parametric EQ (true, unlimited bands), limiter,
loudness and noise compensation through Android `DynamicsProcessing` on the
media output, plus measurement and presets. It cannot reach radio or the
hardware DSP's delays.

Code structure: one `DspAdapter` interface (capabilities + read/write),
one implementation per platform. The UI is built from the capabilities
(e.g. a 16-band FYT unit gets a 16-band solver, not 36).

## 3. System check (automatic, with the mic, ~1 minute)

Runs once per car, before auto-tune. Each step plays a short noise burst and
looks at the mic level:

1. Left only / right only (stereo file) → L/R routing works; arrival times.
2. Head-unit fader front, then rear → do both outputs reach speakers, or does
   one mute everything (owner's case: stereo feed to a factory amp)?
3. Head-unit sub level up/down → does the head unit control the sub?
4. Factory amp fade/balance one step (if a CAN amp page exists) → size of one
   step in dB.
5. Global Android effect on/off while the app plays through the same path as
   CarPlay → does post-processing reach CarPlay?

The result is the **topology** (e.g. "stereo feed → factory amp; head-unit
crossovers bypassed"). The app locks controls that do nothing and explains why.
Without a mic, the same 4 questions are asked by ear.

## 4. Speakers

- A small built-in database of common car speakers (size, sensitivity,
  impedance, range, Fs/Qts when published) and a **custom entry** for anything else.
- Unknown speakers: a generic profile by size (6.5", 5.25", 4", 3.5", 2.75",
  tweeter, sub).
- The near-field measurement replaces the profile with the real response.
- Mixed brands on one channel (like the owner's car): the passive filter model
  plus near-field steps show where each speaker plays.

## 5. Amplifiers

Head-unit amp, factory amp (with or without CAN control), or external amp.
Found by the system check, not by guessing. Factory amps are treated as an
unknown fixed filter: auto-tune measures the whole chain.

## 6. Interior acoustics

Every car is different, so the tune comes from **measurement**. Without a mic:
the user picks a car class (compact sedan, hatchback, SUV, pickup, van) or
enters cabin length/width/height; the app models the first cabin modes
(f = c/2L) and cabin gain and starts from the matching research-based tune.

## 7. Spotify on CarPlay (owner's main source)

- Path: iPhone Spotify → CarPlay (AAC) → head-unit CarPlay app → Android mixer
  → hardware DSP → amp. The hardware DSP always applies.
- Spotify settings: **Equalizer Off**; **Audio quality Very high** (Lossless
  gains little, because CarPlay re-encodes to AAC); **Normalize volume On,
  level Normal** (not Loud, which adds compression).
- iPhone: Settings → Music → EQ Off, Sound Check Off; no volume limit.
- Live spectrum: Android's Visualizer may not see the CarPlay app's audio on
  every firmware; the app then uses the mic as the spectrum source.

## 8. Android Auto (other users)

- Path: phone app → Android Auto (wired or wireless) → head-unit projection
  app (on FYT: the built-in phone-link app or a third-party one such as
  ZLink) → Android mixer → hardware DSP → amp. The hardware DSP always applies,
  exactly as for CarPlay.
- Android Auto sends separate streams: media, navigation guidance and
  voice/system. The head unit mixes and ducks them. The global EQ also applies
  to guidance and calls; the app's loudness and noise compensation must
  ignore short guidance prompts (detect the ducking and hold the gain), so
  that the bass does not "pump" when a prompt plays.
- The system check runs its effect test for the Android Auto app too.
- Phone settings: switch off phone-side sound effects (e.g. Samsung
  "Sound quality and effects" / Dolby Atmos, other brands' equivalents),
  set media volume to maximum, Spotify **Equalizer Off** (on Android it opens
  the phone's system EQ), **Audio quality Very high**, **Normalize volume On,
  Normal**.
- Same for other phone apps (YouTube Music, Apple Music, Tidal): app EQ off.
