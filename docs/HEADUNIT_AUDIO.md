# Head unit audio: what the device actually does

Verified on the owner's head unit on 2026-12-05: live ADB capture (logcat, `dumpsys audio`,
settings and property snapshots) plus decompiled `com.syu.ms`, `com.syu.canbus`, `com.syu.eq`,
FYT `Settings`, FYT `SystemUI` and `com.syu.steer`.

Raw captures, screenshots and the code-analysis reports are in `docs/evidence/`.

Status legend: **[L]** seen live on the device. **[C]** read in decompiled code. **[V]** still to verify.

---

## 1. The DSP chip is C32107, not AK7738

| Item | Value |
|---|---|
| Chip selection | `/odm/app/customer_config.properties`: `audio_module = AUTO` → `ro.sys.audio_ic` (empty) → **`persist.sys.syu.audio = 32107`** **[L]** |
| Active driver class | `com.syu.ms` `module/sound/C32107.java` (sound module id **6**) **[L][C]** (logcat: `C32107 writeVolume`) |
| Selection code | `m0/c4.java:1627-1690` **[C]** |
| AK7738 code | `C7738*` classes exist but **never run on this unit**. They would only load if the config file said `7738` **[C]** |
| Transport to the chip | **Android I2C**, `/dev/i2c-4`, slave **0x40**, write = `[regHi, regLo, data…]` **[C]**. The MCU does **not** program the DSP. |
| Stock EQ app | `com.syu.eq` has a separate UI branch for `SOUND_MODE_ID == 6` (`MainActivity.java:156,308`, `MyActivity.java:123-128`) **[C]** |

**Full register-level spec: `C32107_DSP.md`. App guide: `APP_INTEGRATION.md`.** Correction: balance/fade and
sub level use 0x0A00–0x0A04; 0x0900–0x0904 are the master volume.

**Consequence:** `PROTOCOL.md` §3 (module 15, 36 bands, Q raw 1–74, crossovers cmd 84) describes the AK7738
UI. The sound-module command numbers are shared, but band count, ranges and which commands do anything
must be re-checked against `C32107`. See §6 for what the C32107 driver does.

## 2. Signal path and the three volume stages

```
Android apps ──► Android mixer (STREAM_MUSIC pinned 25/25) ──┐
Radio / BT / aux ────────────────────────────────────────────┤
                                                             ▼
                         C32107 DSP (I2C, written by com.syu.ms)
                         master volume × volume offset × per-source trim
                                                             ▼
                         factory Harman Kardon amp (its own volume 0–63 over CAN)
                                                             ▼
                                                          speakers
```

Total level = **Android stream (fixed at max) × head-unit master (+ offset, + source trim) × HK amp volume.**
Nothing keeps the head-unit volume and the HK amp volume in sync.

## 3. The owner's three volume controls

| Control | What it changes | Path | Range |
|---|---|---|---|
| **Steering wheel ±** | Head-unit **master volume** | MCU key frame (`01 00 21 07/08/09` = VOL+/VOL−/MUTE, `z/i.java:2399`; key-function frame `0xC4`, `z/i.java:981`) → `t0.d.O1/M1/N1` → `x0.h.x0(-1/-2/-5)` → C32107 | 0–36, ±1 per press, repeats every 500 ms while held **[L][C]** |
| **Settings → Sound volume** (FYT page, `com.android.settings.volume.SoundDashboardFragment`) | **Main volume offset** (`sys.lsec.volume_offset`, UI value `sys.lsec.vol_ui_offset`) | sound module 4 **cmd 52** → C32107 volume table offset | live: offset 46→48 of `total 60`, UI 78→81 **[L]** |
| **Vehicle app** (`com.syu.canbus` → `carinfo.xp.suburu.SuburuCarSet` → `SuburuCarEQInfo`, "The car volume") | **Factory HK amplifier** volume | canbus module 7 **cmd 1 `{2, v}`** → `j0/bj.java:487` → MCU passthrough `0xE3` → canbox command **`0x84 {item, value}`** → CAN | 0–63 **[L][C]** |

Also on the same controls:
- The FYT **quick-settings pull-down slider** (SystemUI `com.syu.view.CustomQuickStatusBarLayout`, max 36) sends
  sound **cmd 0** = the same master volume as the steering wheel **[C]**.
- The stock Android volume dialog / stock Sound sliders only change Android stream volume, which `com.syu.ms`
  pins at max at boot (`app/App.java:288`); they have no real effect **[L][C]**.
- `com.syu.steer` is only the key-learning app (module 10, cmd 10/11 `{key, func}`, vol+ = 7, vol− = 8) **[C]**.
- `persist.fyt.canbus_key_volume = 1` on this unit (swaps the up/down mapping on the canbox key path) **[L]**.
- Car protocol: **439 (XinPu / XP Subaru)** → handler `j0.bj` (`j0/mt.java:2924`, sub-ids 185–192) **[C]**.

### Live values at test time **[L]**
`vol = 0..3` (test), `volBt = 7`, `volPlayer = 25`, `volNavi = 7`, `volVa = 7`, `volFm = 0`, `volNotify = 7`.
`ro.fyt.defvol_boot = 18`, `sys.lsec.volume_duck = 0`.

## 4. Master volume internals (`com.syu.ms`) **[C]**

- Value: `x0.f.f18325c`, range 0..`f18337g` = **36** (vendor configs may set 31 or 40), step 1 (`x0/f.java:166-169`).
- Setter `x0.h.x0(v)` (`x0/h.java:1502`): `-1` up, `-2` down, `-3` mute, `-4` unmute, `-5` toggle mute,
  `-6` show OSD, `-7` hide OSD, `v ≥ 0` absolute (then reports to MCU and unmutes).
- `y0()` clamps, stores, broadcasts **update 2**, then `AudioDevice.S()` mixer (reverse attenuation,
  nav/voice mixing, mute bits) → `C32107.B1` → I2C.
- C32107 volume: index → table `mainVolTob[]` + offset → register value, ramped by `volumeAnimatorExec`
  (live: index 1 → `0xB4` → `0xC2`; index 2 → `0xA8` → `0xB6`) **[L]**.
- MCU is only informed: frame `88 55 00 03 E7 vol 00 XOR` on `/dev/ttyS2` (XOR of the two length bytes and
  payload, `z/k.java:103`). MCU volume reports `01 00 01 vv` are ignored (ARM-local mode, `x0.f.Z0 = 1`).
- Mute: MCU frames `01 00 A1` / `A0` plus `ToolsJni.cmd_6_mute_amp`.
- Boot volume: `ro.fyt.defvol_boot` plus saved store keys 380/381/388 (`l1/c.java:215`).
- Nav ducking: `AudioSystem.setParameters("lsecVol=N")`, property `sys.lsec.volume_duck`.
- Per-mode stores (cmd 67): normal, BT phone (app id 2), app id 15; each 0..36.
- The service draws its own volume OSD (`m0/y2.java:453`).

## 5. Sound module (4) command and update IDs (`x0/j.java:124`) **[C]**

| cmd | Meaning |
|---|---|
| 0 | master volume (codes in §4) |
| 29 | high-pass per channel (`[ch, Hz]`) |
| 30 / 32 | surround on / delays (delays only apply while surround is on) |
| 91 / 92 | app amp-mute / DSP-mute request `[on, id]` (no timeout — always release) |
| 1 / 2 | EQ band gain / EQ preset |
| 3 | balance/fade, 0..16 |
| 5 | loudness |
| 6 | per-source trim `{source, 0..20}` — 0 radio, 2 BT phone, 3 BT music, 5 aux, 6 music, 7 nav, 8 TV |
| 9 / 10 | nav mix on / nav mix level |
| 12 / 14 | boot volume enable / value |
| 20 | reverse (backing-up) volume reduction |
| 23 / 25 / 36 | subwoofer gain / filter freq / on |
| 52 | main volume offset (the Settings "volume") |
| 57 | speed-dependent volume |
| 67 | per-app saved volume |
| 69 / 70 / 71 | AK7738 only — **no-ops on C32107** |
| 86 | Android stream level |

Updates: **2** volume, **3** mute, **8** balance/fade, **11** loudness, **14/15** nav mix, **67** per-app volume,
**1** sound module id (expect `6` on this unit **[V]**).

## 6. C32107 driver: what the chip can do **[C]**

Register map (16-bit addresses, `C32107.java` enum `REG`):

| Block | Registers |
|---|---|
| Time alignment | FL 0x0400, FR 0x0402, RL 0x0404, RR 0x0406, S 0x0408, RL2 0x040A, RR2 0x040C |
| EQ gain bases | front 0x0610, rear 0x0620 |
| Filters | HPF front 0x0703, HPF rear 0x0704, P2B front 0x0705, P2B rear 0x0706, sub LPF 0x0707, sub HPF 0x0708, IIR direct-coef set 0x0709 |
| Beep | level 0x0800, type 0x0801, setup 0x0803 |
| **Per-channel volume** | FL 0x0900, FR 0x0901, RL 0x0902, RR 0x0903, SL 0x0904, SR 0x0905 |
| Per-channel boost | FL…SR 0x0906–0x090B |
| Channel select | FL 0x0A00, FR 0x0A01, RL 0x0A02, RR 0x0A03, SWL 0x0A04, SWR 0x0A05 |
| **EQ biquad coefficients** | EQCOEFSELECTOR 0x1000, EQCOEF 0x1001 |
| IIR coefficients | IIRCOEFSELECTOR 0x1100, IIRCOEF 0x1101 |
| Mixer / routing | MIXON 0x0109, IISINPOUT 0x0202, DSP1/3/4/5 0x0203/0x0205–0x0207 |
| Readback | READBACKH 0x00D0, READBACKL 0x0000 |

**Parametric EQ is computed on the ARM side** (`C32107.J1(band, freqHz, Q, gainDb)`, line 827):
- RBJ peaking biquad at **fs = 48 kHz**, A = 10^(gain/40), α = sin(ω)/(2Q/A).
- Coefficients b0, b1, b2, a1, a2 (a1/a2 sign-flipped) in **Q5.27 fixed point** (× 2^27), each written as 4 bytes
  big-endian: `EQCOEFSELECTOR ← slot`, then `EQCOEF ← 20 bytes`.
- Up to 33 bands (0..32), mapped to coefficient slots by `N0[]`; two banks of 16 slots, selected by EQ type
  (`BIT_32` vs 16-band mode).

This means the chip supports **true parametric EQ (any frequency, any Q), separate front/rear EQ banks,
per-channel volume and per-channel time alignment** at the register level, even where the IPC commands
expose less. Writing those registers directly is possible (see §7) but `com.syu.ms` rewrites them on
volume, source and boot events.

## 7. Can a normal (side-loaded) app reach the controls?

Tested as the ADB `shell` user on 2026-12-05; not yet from an installed app **[V]**.

| Path | Result |
|---|---|
| SELinux | **`Permissive` device-wide** **[L]** (denials are logged with `permissive=1`, nothing is blocked) |
| `com.syu.ms` binding | `ModuleService` and `ToolkitService` have intent filters, no `android:permission`, `targetSdk 24` → implicitly exported **[C]**. No calling-UID checks in `com.syu.ms` code **[C]**. |
| `syu` system service | Registered in ServiceManager as `com.syu.ipc.IRemoteToolkit`; `service call syu 1 i32 4` returns the sound-module binder **[L]** |
| `/dev/i2c-4` | `crw-rw-rw- system system`, SELinux label `lsi2c_device`; opened and read (`i2cget -f -y 4 0x40 …`) **[L]** |
| `/dev/ttyS2` (MCU UART) | label `console_device` |

Design rules that follow:
1. **Primary path: `com.syu.ms` IPC** (module 4 sound, module 7 canbus). Survives firmware updates best.
   Add `<queries><package android:name="com.syu.ms"/></queries>` for targetSdk ≥ 30.
2. **Optional advanced path: direct I2C** for what the IPC does not expose (exact biquads, per-channel
   trim/delay). Probe at start-up; disable if `/dev/i2c-4` cannot be opened (a firmware update could make
   SELinux enforcing). Re-apply after every `com.syu.ms` update (volume, source, wake), and avoid writing
   while the service is writing (no bus locking between processes).
3. **HK amp** (volume, fade, balance, bass, mid, treble) via canbus module 7 cmd 1 — see `PROTOCOL.md` §6.

## 8. Current settings on the owner's unit (snapshot 2026-12-05)

How captured: the stock EQ app (`com.syu.eq`) was opened over ADB; on connect it registers with
`com.syu.ms` and logs every value pushed to it (`D/cmd onMessageHandle:<update>[values]`). Android state
from `dumpsys audio`, `getprop` and the `com.syu.ms.provider` content provider. **[L]** unless noted.

### 8.1 Head unit identity
| Item | Value |
|---|---|
| Sound module id (update 1, provider row 3) | **6** (C32107) |
| Car id (update 1000) | 12452279 = 0xBE01B7 → protocol `0x01B7` = **439** (XP Subaru) |
| `persist.sys.syu.audio` | 32107 |
| `customer_config audio_module` | AUTO |

### 8.2 Stock EQ (C32107 path: 16 bands, not 36)
| Item | Update | Value |
|---|---|---|
| EQ preset | 10 | 0 = **Custom** |
| Loudness | 11 | **1 (on)** |
| EQ type | 37 | 0 |
| Custom slots | 72 / 74 | 0 / 1 |
| Update 3 (mute) | 3 | 0 (not muted) |

Bands (update 18 = centre Hz, update 9 = gain, update 20 = Q raw). Confirmed against the stock EQ screen:
**gain raw 12 = 0 dB, 1 dB per step** (not 10 as in the AK7738 notes), **Q = (raw + 6) / 10** (screen shows 2.0 / 4.0 / 1.5).

| Band | Centre (Hz) | Gain raw | Gain (dB) | Q raw | Q |
|---|---|---|---|---|---|
| 0 | 30 | 8 | −4 | 14 | 2.0 |
| 1 | 50 | 9 | −3 | 14 | 2.0 |
| 2 | 80 | 10 | −2 | 14 | 2.0 |
| 3 | 125 | 11 | −1 | 14 | 2.0 |
| 4 | 200 | 10 | −2 | 14 | 2.0 |
| 5 | 320 | 10 | −2 | 14 | 2.0 |
| 6 | 500 | 11 | −1 | 34 | 4.0 |
| 7 | 800 | 10 | −2 | 14 | 2.0 |
| 8 | 1000 | 9 | −3 | 14 | 2.0 |
| 9 | 1250 | 9 | −3 | 14 | 2.0 |
| 10 | 2000 | 10 | −2 | 14 | 2.0 |
| 11 | 3000 | 10 | −2 | 14 | 2.0 |
| 12 | 5000 | 9 | −3 | 9 | 1.5 |
| 13 | 8000 | 10 | −2 | 14 | 2.0 |
| 14 | 12000 | 8 | −4 | 14 | 2.0 |
| 15 | 16000 | 9 | −3 | 14 | 2.0 |

Notes:
- **On C32107 the EQ has 16 bands** with the centres above, not the 36 AK7738 bands in `PROTOCOL.md` §3.2.
- **EQ mode (cmd 35 / update 37): 0 = "All"** (one curve, bands 0–15, the table above); **1 = "Front Left/Front
  Right"** (per-channel: bands 0–15 and 16–31 are two separate banks, both flat 0 dB / Q 2.0 on this unit).
  The stock app sends cmd 35 whenever its All / Front-L/R tab is tapped, and the driver reloads (`SETUP START`).
  So the chip supports **separate EQ per channel pair**; the owner uses "All".
- Each band is pushed twice on connect: first defaults (gain 12, Q 14), then the stored values.

### 8.2b Other stock DSP pages (stock EQ app, Field / Surround / Bass pages)

| Page | Update | Raw value | Screen shows |
|---|---|---|---|
| Amp switch | 13 | 1 | Amp **on** |
| Balance / fade | 8 | [8, 9] (8 = centre) | Field: Driver/Co-Pilot/Rear/All, no preset highlighted |
| Surround | 32 | 0 | "The surround sound has been closed" (**off**) |
| Delay FL / FR / RL / RR | 34 | 69632→0, 73728→0, 135168→22, 139264→22 | Surround page (greyed): FL/FR 0.0 ms 0 cm, RL/RR 1.0 ms 59 cm |
| Rear surround strength | — | — | −10 (minimum) |
| Bass enhance gain front / rear | 29 | 65536→0, 131072→0 | both 0 (of 0–12) |
| Bass enhance freq front / rear | 30 | 65536→4, 131072→5 | **108 Hz** front, **134 Hz** rear |
| Bass filter (Bass Range) | 31 | 65552→25, 65568→25, 131088→250, 131104→250 | lower slider **25 Hz**, upper slider **250 Hz** |
| Sub woofer button | 26 / 28 | 0 / 1 | "Sub Woof" (meaning of 26/28 **[V]**) |
| Other | 27, 33, 35, 1003 | [0,0]/[256,0], 0, [16,0]/[32,0], 0 | unknown **[V]** |

The delay raw → ms mapping on C32107 does not match the AK7738 0.08 ms/step (22 → 1.0 ms / 59 cm on screen) **[V]**.

### 8.2c Factory Harman Kardon amp (com.syu.canbus → Car audio state)

| Item | Value |
|---|---|
| The car volume | **38** (0–63) |
| Fade | **R3** (3 steps to the rear) |
| Balance | 0 (centre) |
| Bass | 0 |
| Middle | 0 |
| Treble | 0 |

### 8.3 Volumes
| Item | Value |
|---|---|
| Master volume (steering wheel) | 0 at end of the test (range 0–36) |
| Main volume offset (Settings) | 46 of 60 (UI 78) |
| Per-source levels (`com.syu.ms` log) | BT 7, player 25, nav 7, voice assistant 7, FM 0, notify 7 |
| Boot volume `ro.fyt.defvol_boot` | 18 |
| Nav duck `sys.lsec.volume_duck` | 0 |
| HK amp | volume 38 (app default since 0.4.3: 50, held at each start since 0.4.7), fade R3, balance/bass/mid/treble 0 (§8.2c) |

### 8.4 Android audio
| Stream | Volume / max |
|---|---|
| MUSIC | 25 / 25 (pinned by `com.syu.ms`) |
| VOICE_CALL | 7 / 7 |
| RING, NOTIFICATION, SYSTEM, ALARM | 7 / 7 |
| SYSTEM_ENFORCED | 2 / 7 |
| BLUETOOTH_SCO, TTS, ASSISTANT | 5 / 15 |
| ACCESSIBILITY, DTMF | 15 / 15 |

Other: zen mode off, `mUseFixedVolume=false`, primary HAL `ums9230` (whale HAL), `persist.vendor.audio.hifi_enabled=false`,
`persist.audio.bigvolume.enabled=false`, `persist.sys.audio.source=true`, `persist.fyt.canbus_key_volume=1`.

### 8.5 SELinux note seen while capturing
`com.syu.ms` itself (`system_app`) triggers `avc: denied { ioctl } path="/dev/i2c-4" ioctlcmd=0x706 (I2C_SLAVE)
… permissive=1`. So even the stock service depends on SELinux being permissive to drive the DSP: a firmware
that turned enforcing on would break the stock audio too. That makes a silent switch to enforcing unlikely.

## 8.6 Display (from the screenshots, 2026-12-06)

| Item | Value | How found |
|---|---|---|
| Panel | **2000 × 1200 px**, 5:3, 9" diagonal, 259 ppi, 0.098 mm per pixel | The 8 files in `evidence/screens/` are 1000 × 600; their `gAMA`/`cHRM`/`eXIf` chunks show a macOS re-save, so they are half-size copies. The 5:3 ratio rules out 1280 × 720 |
| FYT status bar | 100 px (top) | 50 px in the half-size screenshots |
| FYT dock | 140 px (bottom) | 70 px in the half-size screenshots |
| App area | 2000 × 960 px | |
| Density | **240 [V]** (1333 × 640 dp app area) | Not in the captures. 240 is the FYT default for this panel class (XDA, FYT 7870 `ro.sf.lcd_density`). Confirm: `adb shell wm size` and `adb shell wm density` |

## 8.7 Android audio layer (from the owner's first reference file, 2026-12-03)

The owner's first reference file (`headunit_dsp_info.txt`, removed on 2026-12-06) assumed an AK7738 DSP; that part
is replaced by §1. The facts below about the Android side are still valid.

| Item | Value |
|---|---|
| Codec / PMIC | UNISOC SC2730; one ALSA card `0 [sprdphonesc2730]` |
| PCM front-ends | 00-00 FE_ST_NORMAL_AP01, 00-01 FE_ST_NORMAL_AP23 (playback + capture); 00-02 FE_ST_CAPTURE_DSP; 00-03 FE_ST_FAST (playback); 00-05 FE_ST_VOICE; 00-06 FE_ST_VOIP; 00-07 FE_ST_FM; 00-08 FE_ST_FM_C; 00-12 FE_ST_A2DP_PCM; 00-15 FE_ST_FM_DSP; 00-16 FE_ST_DUMP; 00-25 FE_ST_MM_P; others: VOICE_C, LOOP, HFP, TEST_CODEC, VAD_CAPTURE_DSP, BTCAP_AP |
| `tinymix` | Present in `/system/bin`, but the mixer is root-only for the shell user. It reaches only the SC2730, not the DSP chip |
| Audio HAL libraries (`/vendor/lib[64]/hw/`) | `audio.primary.ums9230.so`, `audio.bluetooth.ums9230.so`, `audio.r_submix.default.so`, `audio.usb.default.so`, `android.hardware.audio@7.1-impl.so`, `android.hardware.audio.effect@7.0-impl.so` |
| Config files | `/vendor/etc/audio_effects.xml`, `audio_effects.conf`, `audio_policy_configuration.xml` (+ engine and volume files), `primary_audio_policy_configuration.xml`; `/system/etc/audio_route.xml`, `audio_route_s.xml`, `audio_pcm.xml`, `audio_config.xml`, `/system/etc/audio_params/`, `/system/etc/audio/`. `FD_tunning_param.xml` and `raw_orb_turning_param.txt` are camera files, not audio |
| Stock EQ app on the unit | `/odm/app/190000000_7865_com.syu.eq/` |
| Other SYU packages | `com.syu.us` (update), `ss`, `cs`, `sha`, `carui`, `carlink` (phone link: CarPlay / Android Auto), `carmark`, `media`, `av`, `video`, `frontvideo`, `bt`, `steer`, `fytgesture`, `launcher`, `launcher_v2`, `calibration`, `touchscreentest`, `screensaver`, `filemanager`, `gallery`, `market`, `vehiclehistory`, `protocolupdate`, `systemupdate`, `fourcamera2`, `rightcamera` |

ADB over Wi-Fi: the unit advertises `_adb-tls-connect._tcp` as `Android.local`. The port changes after each sleep
or reconnect, and the connection goes offline when the screen sleeps. Reconnect with `adb mdns services`, then
`adb connect Android.local:PORT`.

## 8.8 Microphones (ADB test, 2026-12-12) **[V]**

Source: an ADB run on the owner's unit with OboeTester 2.8.19 (raw files are kept outside this repository).

| Item | Value |
|---|---|
| Inputs that Android lists | Built-In Mic (bottom), Built-In Back Mic, Wired headset mic, USB Device / USB Headset In |
| Owner's microphone | Only the kit microphone that came with the head unit, on the rear AUX/MIC harness, on the steering column. No USB microphone |
| Can an app record the kit microphone | **No.** Silence (rms 0) with every source (default, unprocessed, voice recognition, game, voice communication), with the head-unit mic switch in both positions (internal and external) |
| Where the kit microphone goes | Probably only to the Bluetooth hands-free module (`blink` AT commands in the log). Not proved |
| Mic settings | Factory setting `extra_mic` (`sys.syu.extra_mic`, `com.syu.ms` command 172, GPIO 15 selects the internal or external mic); `persist.syu.showmicswitch=true`; `persist.lsec.cp.micLR=2` |
| USB audio | The USB audio module is in the audio policy (`usb_audio_policy_configuration.xml`), so a class-compliant USB microphone is the path for Auto-tune and the system check |
| Low latency | An app got no MMAP and no fast path (`perf=no`, bursts of 20–40 ms). Auto-tune plays pink noise and averages the power spectrum, so it does not depend on the delay |

Effect on the app: Auto-tune, the microphone spectrum and the microphone steps of the system check need a USB
microphone on this unit. The design shows the result of the level check under each microphone (DESIGN.md 10.24).

## 9. Open items

1. ~~Confirm module id `6`~~ **Done** (§8.1).
2. Map each sound cmd (1, 2, 3, 15, 16, 23, 25, 32, 36, 69–71, 83, 84) to what `C32107` does with it
   (band count, Q, crossover support) — the AK7738 tables in `PROTOCOL.md` may not apply.
3. Confirm from a real installed app that binding and `/dev/i2c-4` work (test APK).
4. Learn the C32107 volume table (`mainVolTob`) and register value → dB mapping.
5. Confirm the display density (`adb shell wm density`, expect 240) and that a side-loaded app can write an EQ slot with a shelf biquad over `/dev/i2c-4`.
