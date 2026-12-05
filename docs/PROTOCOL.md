# FYT / SYU DSP protocol (AK7738, module "7738a13")

Reverse-engineered from the stock `com.syu.eq` APK (build 2026-05-09,
sha256 `84438c36…6fac7`). Target head unit: UIS7865, Android 14, FYT/SYU firmware.

Status legend: **[C]** confirmed in stock code. **[V]** must be verified on the device.

> **Module numbering:** "15" below is the sound **chip id** (sound update 1), not an IPC module. IPC module 15 is
> `com.syu.ms.amp` (FYT add-on amp box). All commands here go to IPC module **4**. On C32107 (chip id 6) the AK7738-only
> commands 17, 18, 63–66, 68–72, 74–78, 83, 84 are no-ops; use `C32107_DSP.md` / `APP_INTEGRATION.md`.
>
> **Device check (2026-12-05): the owner's unit does NOT run the AK7738 driver.** `persist.sys.syu.audio = 32107`,
> so `com.syu.ms` uses `C32107` (sound module id 6), written over I2C `/dev/i2c-4`. §1 (transport) and §6
> (HK amp over CAN) are confirmed on the device. §3 describes the stock app's AK7738 (module 15) screens; the
> command numbers are shared, but ranges and support must be re-checked for C32107. See `HEADUNIT_AUDIO.md`.

---

## 1. Transport

| Item | Value |
|---|---|
| Service package | `com.syu.ms` **[C]** |
| Bind intent action | `com.syu.ms.toolkit` (stock: `setPackage("com.syu.ms")`; FYTCanbusMonitor: explicit component `com.syu.ms/app.ToolkitService`) **[C]** |
| Root interface | `com.syu.ipc.IRemoteToolkit` → `getRemoteModule(int moduleCode)` (txn 1) **[C]** |
| Module interface | `com.syu.ipc.IRemoteModule` **[C]** |
| Callback interface | `com.syu.ipc.IModuleCallback` → `update(int code, int[] ints, float[] flts, String[] strs)` (txn 1, oneway) **[C]** |
| Sound module code | `4` (`MODULE_CODE_SOUND`) **[C]** |
| Canbus module code | `7` (car ID arrives on update `1000`) **[C]** |
| Stock app UID | `android.uid.system` (sharedUserId) **[C]** |
| Can a normal app bind? | **Yes [C], and checked on the device**: services are exported with no permission, SELinux is permissive, `service call syu 1 i32 4` returns the sound module (see `HEADUNIT_AUDIO.md` §7). The open-source FYTCanbusMonitor library (github.com/AxesOfEvil/FYTCanbusMonitor) and the FET app use it from normal, side-loaded apps: no sharedUserId, no permissions. Its example app registers on module 4 (sound). Add `<queries><package android:name="com.syu.ms"/></queries>` for targetSdk ≥ 30. |

### IRemoteModule transactions **[C]**

| Txn | Method | Parcel (after interface token) | Flags |
|---|---|---|---|
| 1 | `cmd(code, int[], float[], String[])` | int, intArray, floatArray, stringArray | oneway |
| 2 | `get(code, int[], float[], String[]) → ModuleObject` | same; reply: int present, intArray, floatArray, stringArray | sync |
| 3 | `register(IModuleCallback cb, int updateCode, int update)` | strongBinder, int, int | oneway |
| 4 | `unregister(IModuleCallback cb, int updateCode)` | strongBinder, int | oneway |

Descriptors: `com.syu.ipc.IRemoteToolkit`, `com.syu.ipc.IRemoteModule`,
`com.syu.ipc.IModuleCallback`. Our app must declare AIDL files with exactly
these package and interface names.

After `register(cb, code, 1)` the service pushes the current value of `code`
at once, and again on every change. The stock app reads state this way, not with `get`.

---

## 2. Channel addressing ("Face" bit masks) **[C]**

| Name | Value | Hex |
|---|---|---|
| FRONT | 65536 | 0x10000 |
| REAR | 131072 | 0x20000 |
| LEFT | 4096 | 0x01000 |
| RIGHT | 8192 | 0x02000 |
| ALL | 1073741824 | 0x40000000 |
| Front-Left | 69632 | FRONT\|LEFT |
| Front-Right | 73728 | FRONT\|RIGHT |
| Rear-Left | 135168 | REAR\|LEFT |
| Rear-Right | 139264 | REAR\|RIGHT |

---

## 3. Commands for module 15 (AK7738 "7738a13")

Command = `cmd(code, ints)` on module 4. Update = callback code for the same value.

### 3.1 Module identity
| Function | Update | Payload |
|---|---|---|
| Sound module ID | `1` | `[id]`. **Owner's unit: `6` = C32107 (persist.sys.syu.audio=32107).** `15` = AK7738 a13 (16 is mapped to 15). Also 11 = AKM7604, 20 = AK7738 Qualcomm, 6 = customer 86. **[C]** |

### 3.2 Graphic/parametric EQ (global: one EQ for all channels) **[C]**
| Function | Cmd | Args | Update | Range |
|---|---|---|---|---|
| Band gain | `1` | `[band, gain]` | `9` `[band, gain]` | band 0–35. gain 0–20, 10 = 0 dB, **1 dB per step [C]** (stock EQ background `eq_bg.webp` prints a −10…+10 dB scale over the 0–20 range) |
| Band Q | `16` | `[band, raw]` | `20` `[band, raw]` | raw 1–74. **Q = (raw + 6) / 10** → 0.7 … 8.0 in 0.1 steps |
| Band centre freq | `15` (`C_EQ_CF`) | `[band, hz]`? | `18` `[band, hz]` | Stock UI never sends it. The server pushes the real centres on update 18, and the stock UI shows those, so **our app reads the centres from update 18** and never depends on the table. Whether cmd 15 writes them is server-side; the app checks it once on first connect and reverts. |
| Save custom EQ | `73` | `[0]` | — | Stock sends after each gain change |
| Preset | `2` | `[index]` | `10` `[index]` | 0 custom, 1 standard, 2 rock, 3 soft, 4 classic, 5 pop, 6 hall, 7 jazz, 8 cinema |
| EQ type | `35` | `[0/1]` | `37` | |
| Loudness | `5` | `[0/1]` | `11` | |
| Custom multi slots | — | — | `72`, `74` | |

Fixed band centres (Hz), from `Fc_Akm_Value`:
```
 0:20    1:24    2:29    3:36    4:45    5:53    6:65    7:80    8:100
 9:120  10:140  11:170  12:210  13:260  14:320  15:390  16:470  17:570
18:700  19:850  20:1000 21:1300 22:1600 23:1900 24:2300 25:2800 26:3400
27:4100 28:5000 29:6100 30:7500 31:9000 32:11000 33:14000 34:17000 35:20000
```
About 3.6 bands per octave. With per-band Q this is enough to fit almost any
parametric curve by least squares.

### 3.3 Crossover / output filters **[C]**
| Function | Cmd | Args | Update |
|---|---|---|---|
| Select group shown in UI | `83` | `[group]` | `83` |
| Filter value | `84` | `[group*4 + k, value]` | `84` `[idx, value]` |

Group: `0` centre, `1` front L/R (linked), `2` rear L/R (linked), `3` subwoofer.
k: `0` HPF freq, `1` HPF slope, `2` LPF freq, `3` LPF slope.

Slope index: `0` off (pass-through), `1` 6, `2` 12, `3` 24, `4` 36, `5` 48 dB/oct.
Filter type: **not selectable on module 15 [C].** `FILTER_METHOD` (cmd/update 56: Butterworth, Chebyshev, Bezier, Ningke) is observed only by the old `HighPassFragment` for other DSP modules; the AK7738 screen never uses it. The exact type is fixed in the MCU firmware; auto-tune measures the real acoustic slope with the mic, so the app does not need to know it.

| Group | HPF freq | LPF freq |
|---|---|---|
| Centre | 20–500 Hz | value×100 Hz, 3–20 kHz |
| Front, Rear | 20–250 Hz | value 30–200 → 3–20 kHz |
| Sub | 20–200 Hz (subsonic) | 20–250 Hz |

Reset all crossovers: cmd `24` `[11]`.

### 3.4 Time alignment (per speaker) **[C]**
| Function | Cmd | Args | Update |
|---|---|---|---|
| Delay | `32` | `[face, value]` | `34` `[face, value]` |

face: FL 69632, FR 73728, RL 135168, RR 139264 (also FRONT 65536 / REAR 131072 for pairs).
value 0–100 → **0.08 ms per step, 0–8.0 ms** (2.72 cm per step, 0–272 cm).
Subwoofer delay: **does not exist [C].** No face value other than the six above appears anywhere in the app, and update 34 handles only those. Not needed: the sub is the farthest driver, so the sub is aligned by adding one common delay to all four main speakers (0–8 ms is enough for a rear-shelf sub).

| Function | Cmd | Args | Update |
|---|---|---|---|
| Listening position pad | `70` | `[y, x]` 0–100 | `70` |
| Position preset | `71` | `[0 driver, 1 front, 2 all, 3 rear]` | `71` |
| Surround on/off | `30` | `[0/1]` | `32`? |

### 3.5 Levels
| Function | Cmd | Args | Update | Range |
|---|---|---|---|---|
| Balance / fade | `3` | `[x, y]` | `8` `[x, y]` | 0–16 each, 8 = centre |
| Field preset | `4` | `[0 driver,1 front,2 all,3 rear]` | — | |
| Subwoofer level | `23` | `[level]` | `26`? | 0–10 |
| Subwoofer on | `36` | `[0/1]` | `38` | |
| Amp / sub amp | `7` | `[0/1]` | `13` | |

No per-channel trim is exposed **[C]** (no other level command in the client). Front/rear and left/right level come only from balance/fade, in 1/8-range steps.

Related flags seen but unused on this module: `U_USE_CAR_EQ` (17), `U_USE_AMP_EQ` (19). FYTCanbusMonitor also lists `MODULE_CODE_AMP = 15` (factory-amp control over CAN). Relevant if the stock Harman Kardon amp is still in the signal path.

### 3.6 Bass enhancement
| Function | Cmd | Args | Range |
|---|---|---|---|
| Bass boost gain | `27` | `[FRONT or REAR, g]` | 0–12 |
| Bass boost freq | `28` | `[FRONT or REAR, idx]` | 0–10 |

### 3.7 Effects (not used for a clean tune; keep OFF)
- DTS: cmd `68` `[sub, value]` (power = sub 14, mode = sub 15, phantom = sub 17).
- Expand / reverb: cmd `69` `[sub, value]`. DSP type cmd `31`.
- Stereo enhancer: cmd `63` `[0..4, 0..20]` (TG, LG, MG, HG, FC).

### 3.8 Reset (cmd `24`, `C_SETUP`)
`[1]` EQ, `[2]` field, `[3]` surround/delay, `[4]` bass, `[5]` high-pass,
`[6]` stereo, `[8]` DTS, `[9]` expand, `[11]` output filters.

### 3.9 Pacing
The stock app waits 20 ms between commands when it restores a preset
(`CarManager.doWorking`). We must do the same.

---

## 4. Signal path implications

```
Android audio ──► [optional Android DynamicsProcessing, stereo, pre-DSP]
Radio/BT/aux ──┐
               ▼
        AK7738:  global 36-band EQ ──► per-group crossover ──► per-speaker delay ──► level ──► amp
                                         front L/R, rear L/R, sub
```

- The EQ is **global**. All speakers get the same EQ curve.
- Per-channel tools: crossover (per group, L/R linked), delay (per speaker),
  level (balance/fade, sub level).
- Front door + dash speaker share one output. No DSP setting can separate them.

---

## 5. Open items

Answered from code: binding (yes), gain step (1 dB), sub delay (none; use common main delay),
filter type (fixed, not selectable), per-channel EQ (none: every EQ command is `[band, value]`
and the model holds one 36-band array).

Still open:
1. Does cmd `15` move a band centre? The app probes this itself at first connect.
2. `com.syu.ms` is now decompiled: the unit runs C32107, so §3 must be re-checked against `C32107.java`
   (`HEADUNIT_AUDIO.md` §6, §8).

---

## 6. Factory amp over CAN (module 7, canbus) — from decompiled `com.syu.canbus`

Source: github.com/vasyl91/FYT-Launcher-Mod, `decompiled_com.syu.canbus` [S].
Car ID arrives on module 7 update `1000`; protocol = `carId & 0xFFFF`.

| Decoder | Protocol ids | Command | Sub-codes (value) | Read-back (module 7 update) |
|---|---|---|---|---|
| Hiworld / XP (**owner's car: 439, confirmed on device**, handler `j0.bj`, canbox cmd `0x84`, read-back frame `0x31`) | 439, 455 | `cmd(1, [sub, v])` | 2 volume 0–63 · 3 fade · 4 balance · 5 bass · 7 mid · 6 treble (1–19, 10 = centre) | 112 present, 113 vol, 114 fade, 115 bal, 116 bass, 117 mid, 118 treble |
| Raise / RZC | 452, 454, 455 | `cmd(2, [sub, v])` | same as XP, plus sub 1 = toggle (speed volume or surround, unconfirmed) | 107 present, 108 toggle, 109–114 |
| WC2 | 443, 444 | `cmd(1, [sub, 1 or 255])` (step up/down) | 1 vol, 2 bal, 3 fade, 4 bass, 5 mid, 6 treble?, 7 speed-vol, 8 surround | 98 vol … 103 treble, 104 speed-vol, 105 surround (signed: 256−n) |

The dB size of one fade/balance/tone step in the HK amp is not published.
The app measures it (auto-tune plays noise at two settings).
