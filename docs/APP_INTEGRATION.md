# App integration: everything the app needs to run and have full control

Target: owner's FYT/SYU head unit (UIS7865, Android 14, C32107 DSP, sound chip id 6, car protocol 439 with
the factory Harman Kardon amp). Sources: decompiled `com.syu.ms`, `com.syu.eq`, `com.syu.canbus` and live ADB
checks (2026-12-05). **[R]** read in code · **[I]** inferred · **[L]** seen live · **[V]** verify in the app.

Companion docs: `HEADUNIT_AUDIO.md` (what the device does), `C32107_DSP.md` (register-level chip spec),
`PROTOCOL.md` §6 (HK amp), `presets/current_headunit.json` (owner's settings), `reference/aidl/` (interfaces).

---

## 0. Control layers (use in this order)

| Layer | Reaches | Survives reboot | Use for |
|---|---|---|---|
| **A. `com.syu.ms` IPC, module 4 (sound)** | C32107 for every source (CarPlay, radio, BT, USB…) | **Yes** — ms persists and restores | EQ (16/32 bands, any Hz, Q), HPF, bass enhance, delays, sub, bal/fade, loudness, volume, offsets |
| **B. `com.syu.ms` IPC, module 7 (canbus)** | factory HK amp over CAN | In the amp [I] | HK volume, fade, balance, bass, mid, treble |
| **C. Direct I2C `/dev/i2c-4`** | C32107 registers | **No** — ms rewrites on events | per-channel volume/boost, free biquads in IIR slots, separate front/rear banks beyond the UI, spectrum read |
| **D. Android audio effects** | Android playback only (stereo, 48 kHz) | No (app keeps them alive) | exact parametric residual, limiter/compressor (`DynamicsProcessing`) |

Rule: do everything possible through A/B. Use C only for features A cannot express, and re-apply after events (§5).

---

## 1. Binding [R]

- Bind `Intent("com.syu.ms.toolkit").setPackage("com.syu.ms")`, `BIND_AUTO_CREATE`. Server: `app.ToolkitService`.
  Alternative: bind action `com.syu.ms.sound` / `com.syu.ms.canbus` directly (returns that module's binder), or
  `ServiceManager.getService("syu")` (reflection) → `IRemoteToolkit`.
- Manifest: `<queries><package android:name="com.syu.ms"/></queries>` (targetSdk ≥ 30). No permission needed;
  services are exported and there are **no caller checks** [R][L].
- `IRemoteToolkit.getRemoteModule(id)`: 0 main, 2 bt, 4 sound, 7 canbus, 15 FYT add-on amp (not used here).
- Interfaces: see `reference/aidl/` — descriptors must be exactly `com.syu.ipc.IRemoteToolkit`,
  `com.syu.ipc.IRemoteModule`, `com.syu.ipc.IModuleCallback`.

| Interface | Txn | Method | Flags |
|---|---|---|---|
| IRemoteToolkit | 1 | `IRemoteModule getRemoteModule(int)` | sync |
| IRemoteModule | 1 | `cmd(int code, int[] ints, float[] flts, String[] strs)` | oneway |
| IRemoteModule | 2 | `ModuleObject get(int code, int[], float[], String[])` | sync |
| IRemoteModule | 3 | `register(IModuleCallback cb, int updateCode, int update)` | oneway |
| IRemoteModule | 4 | `unregister(IModuleCallback cb, int updateCode)` | oneway |
| IModuleCallback | 1 | `update(int code, int[] ints, float[] flts, String[] strs)` | oneway |

`ModuleObject` on the wire: int present (1/0), intArray, floatArray, stringArray. Null array = length −1.

### Reliability rules
1. **`get()` on module 4 always returns null on C32107.** Read every value with `register(cb, code, 1)` — the
   service pushes the current value immediately, then on every change.
2. **Keep your own list of registered codes and re-register all of them on every (re)connect.** The stock client
   loses them on reconnect (bug).
3. Reconnect on `onServiceDisconnected` and also `linkToDeath` on the toolkit binder; retry bind with backoff.
4. **Send commands from one thread per module** (single-thread executor). The stock app's 2-thread pool can
   reorder oneway calls. The server runs each module's commands in order on its own thread.
5. **Pacing:** per-band EQ commands (1, 15, 16) are debounced 100 ms per band server-side — only the last value per
   band in 100 ms is applied. Wait ≥ 20 ms between different commands when replaying a preset; wait for the echo
   update to confirm.
6. Callbacks arrive on a binder thread; hop to your main/worker thread.
7. **Cmd 16 (Q) must carry 2 ints** `[band, raw]`.

---

## 2. Sound module 4: what works on C32107

Full table with registers: `C32107_DSP.md` §2. Summary of the controls the app should expose:

| Control | cmd → args | Echo update | Range / notes |
|---|---|---|---|
| EQ mode | 35 `[0/1]` | 37 | 0 = 16 bands linked ("All"), 1 = 32 bands (0–15 front, 16–31 rear) |
| EQ band gain | 1 `[band, raw]` | 9 | raw 0..24, **12 = 0 dB**, 1 dB/step |
| EQ band centre | 15 `[band, Hz]` | 18 | **any Hz** (honoured, not clamped) |
| EQ band Q | 16 `[band, raw]` | 20 | Q = (raw+6)/10, raw 1..1000 (0.7 … 100) |
| EQ preset | 2 `[mode]` | 10 | 0 custom, 1 flat, 2–8 presets, 9–14 custom slots |
| Save EQ to slot | 73 `[slot]` | 10 | autosave happens 300 ms after edits anyway |
| High-pass per channel | 29 `[ch, Hz]` | 31 | ch 65552/65568 front A/B, 131088/131104 rear A/B, 65536/131072 pair; Hz ≥ 20; fixed Q 0.5 |
| Bass enhance on / gain / freq | 26 `[0/1]`, 27 `[face, 0..12]`, 28 `[face, 0..7]` | 28 / 29 / 30 | freq index → 0, 54, 68, 86, 108, 134, 172, 214 Hz |
| Delay (time alignment) | 32 `[face, 0..100]` | 34 | **3.84 samples/step = 0.08 ms** (mode 0), max 8 ms; **only applied while surround (cmd 30) is on** |
| Surround on / mode / IIR gain | 30, 31, 33 | 32, 33, 35 | needed on for delays; IIR gain 0..20 = −10..+10 dB |
| Balance / fade | 3 `[bal, fade]` | 8 | 0..16, 8 centre; bal 0 left, fade 0 front |
| Field preset | 4 `[0..3]` | — | driver / front / all / rear |
| Loudness | 5 `[0/1]` | 11 | |
| Sub on / level / LPF / HPF / sync / phase | 36, 23, 25 `[0,c]`, 25 `[256,c]`, 58, 59 | 38, 26, 27, 58, 59 | head-unit sub output (HK harness may ignore it) |
| Master volume | 0 `[v]` | 2 | 0..36, −1/−2 step, −3/−4/−5 mute; ignored in standby |
| Volume offset | 52 `[0..100]` | 52 | the Settings "volume" |
| Per-source trim | 6 `[src, 0..20]` | 12 | |
| Nav mix | 9, 10, 11 | 14–16 | |
| Reset group | 24 `[n]` | many | 0 all, 1 EQ, 3 surround, 4 bass, 5 HPF |
| App mute | 91 / 92 `[on, id]` | 91 / 92 | **memory-only with no timeout: always send `[0, id]` on exit and in error paths** |

**No-ops on C32107** (do not show in the UI): 17, 18 (SRS), 63–66, 68–72, 74–78, 83, 84 (AK7738 crossovers,
listening-position pad, DTS, expand), 89.

Delay note: the stock surround screen shows "1.0 ms / 59 cm" for raw 22, but the chip gets 84 samples = 1.75 ms.
Trust the samples formula; calibrate with the mic [V].

---

## 3. Events the app must handle (main module 0, sound, canbus)

| Module / update | Meaning | App action |
|---|---|---|
| 0 / 0 | current source app id: 1 radio, 2 BT phone (during any call), 3 BT audio, 8 player, **10 third-party (CarPlay/Android apps)** … | per-source profiles; pause measurements during calls |
| 0 / 2 | standby | volume commands are ignored |
| 0 / 12 | reverse gear | ms attenuates; don't fight it |
| 0 / 43 | `[1]` woke, `[0]` sleeping | re-read state; re-apply direct-I2C settings |
| 0 / 50 | ACC on/off | as above; refresh HK amp |
| 0 / 57, 111 | voice assistant / nav voice active | ms ducks; don't measure |
| 0 / 138 | foreground activity `strs=[pkg, class]` | |
| 4 / 1 | sound chip id (expect **6**) | refuse DSP features if not 6 |
| 4 / 2, 3 | volume, mute | UI |
| 7 / 1000 | car id (0xBE01B7 → protocol 439, sub 190) | enable HK amp page only for 439 |
| 7 / 1003 | driver on right | mirror field/delays |
| 7 / 112–118 | HK amp present, volume, fade, balance, bass, mid, treble | UI; −1 = not received yet |

"Settings restored after boot" has no single flag: treat sound update 1 arriving, main 43 = 1 or main 50 = 1 as
the trigger [I].

---

## 4. Factory HK amp (module 7, protocol 439)

| Item (cmd 1 `[item, value]`) | Range | Read-back update |
|---|---|---|
| 2 volume | 0..63 | 113 |
| 3 fade | 1..19, 10 centre; display F(10−v) / R(v−10) | 114 |
| 4 balance | 1..19, 10 centre; L / R | 115 |
| 5 bass | 1..19, 10 centre | 116 |
| 7 mid | 1..19 | 117 |
| 6 treble | 1..19 | 118 |

- Present flag: update 112 = 1. The stock page only sends when present.
- Force a state refresh: module 7 `cmd(2, [49, 0])` (requests canbox frame 0x31). ms also polls after ACC on.
- **Do not send item 1** (ms uses it itself; meaning unknown).
- Owner's fade "R3" = raw **13**.
- Nothing is range-checked by ms — clamp in the app.

---

## 5. Direct I2C (layer C)

Format and registers: `C32107_DSP.md` §1, §5. App rules:
1. Probe at start-up: open `/dev/i2c-4`, set slave 0x40, read 0x0001 (expect 0x1C). If it fails, hide layer C.
   Works today because SELinux is permissive and the node is `crw-rw-rw-` [L]. The stock service itself needs
   permissive mode (it logs `avc: denied ioctl … permissive=1`), so a silent switch to enforcing is unlikely.
2. Need a native helper (NDK, `ioctl(fd, I2C_SLAVE, 0x40)` + `write`/`read`) — Java file I/O cannot set the slave.
3. **Re-apply after** volume changes, source changes, calls, nav/voice mixing, reverse, ACC/wake (main 0/43/50, sound
   2/3, main 0/0 changes) — ms rewrites those registers (`C32107_DSP.md` §4). Keep layer-C writes small and idempotent.
4. No cross-process lock: write in short bursts, never during an ms setup (after ACC on / wake, wait until sound
   update 1 and the volume update have arrived, plus ~1 s).
5. Never write 0xFEFE (reset) or the init table.

---

## 6. Android side (layer D) [L]

| Item | Value |
|---|---|
| Primary output | `AudioOut_D`, 48 kHz, **stereo only**, speaker; per-speaker work must be in the DSP |
| Effects library | AOSP bundle (Equalizer, BassBoost, Virtualizer, Volume), reverb, visualizer, downmix, loudness_enhancer, **dynamics_processing** |
| Default post-processing | **none** (postprocess block commented out); 0 effect chains on the output |
| Global effects | session 0 allowed for system apps; normal apps attach to their own sessions or use `AudioEffect` on the output mix [V] |
| Android stream volume | STREAM_MUSIC pinned 25/25 by ms; do not change it |
| Microphones | Built-In Mic (bottom), Built-In Back Mic, Wired headset mic, **USB Device / USB Headset In** (USB host supported) |
| Playback capture | `AudioPlaybackCapture` needs MediaProjection consent; works only for apps that allow capture [V] |
| Playing test signals | any audible playback makes ms switch source to **10 (third-party)** — the radio/BT source is not restored automatically; tell the user |

---

## 7. App manifest checklist

```xml
<queries><package android:name="com.syu.ms"/></queries>
<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS"/>
<uses-permission android:name="android.permission.RECORD_AUDIO"/>          <!-- mic measurements -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>     <!-- keep IPC + layer C alive -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK"/>
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED"/> <!-- re-apply after boot -->
<uses-feature android:name="android.hardware.usb.host" android:required="false"/>
```
- AIDL files from `reference/aidl/` in package `com.syu.ipc`.
- NDK helper for `/dev/i2c-4` (optional, layer C).
- A foreground service that holds the binding, registers all codes, and re-applies layer C on events.

---

## 8. Verify once on the device (first run of the app)

1. Bind from the installed app (not shell) and receive sound update 1 = 6.
2. One EQ edit round trip (cmd 1 → update 9) and revert.
3. Open `/dev/i2c-4` from the app and read 0x0001.
4. Delay calibration: raw → measured ms with the mic.
5. dB per step of 0x09xx / 0x0Axx registers and HK amp steps (mic).
6. Sub LPF/HPF code → Hz; whether the HK harness uses the head-unit sub output.
