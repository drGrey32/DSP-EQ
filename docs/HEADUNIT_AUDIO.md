# Head unit audio: what the device actually does

Verified on the owner's head unit on 2026-12-05: live ADB capture (logcat, `dumpsys audio`,
settings and property snapshots) plus decompiled `com.syu.ms`, `com.syu.canbus`, `com.syu.eq`,
FYT `Settings`, FYT `SystemUI` and `com.syu.steer`.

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
| 69 / 70 / 71 | delay mixer / listening position / position preset |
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

## 8. Open items

1. Read sound update `1` from the app to confirm module id `6` at runtime.
2. Map each sound cmd (1, 2, 3, 15, 16, 23, 25, 32, 36, 69–71, 83, 84) to what `C32107` does with it
   (band count, Q, crossover support) — the AK7738 tables in `PROTOCOL.md` may not apply.
3. Confirm from a real installed app that binding and `/dev/i2c-4` work (test APK).
4. Learn the C32107 volume table (`mainVolTob`) and register value → dB mapping.
