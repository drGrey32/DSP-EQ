# Evidence for `HEADUNIT_AUDIO.md`

Raw material behind the findings, captured over ADB on 2026-12-05 from the owner's head unit
(UIS7865, Android 14, C32107 DSP). Filtered to audio only; MAC addresses masked; no location data.

| Path | What it is |
|---|---|
| `analysis_com_syu_ms_audio.md` | Code analysis of `com.syu.ms`: IPC, chip selection, volume path, MCU frames, sound cmd IDs |
| `analysis_volume_controls.md` | Code analysis of the three volume controls (Settings/SystemUI, steering keys, HK amp via canbus) |
| `logs/audio_log_excerpts.txt` | Logcat lines from the volume test (Settings slider, steering ±, vehicle app) and from opening every stock EQ page (`onMessageHandle:<update>[values]`) |
| `state/dumpsys_audio_before.txt`, `_after.txt` | `dumpsys audio` before/after the volume test (Android streams unchanged, music pinned 25/25) |
| `state/getprop_audio.txt` | Audio/FYT/SYU system properties (`persist.sys.syu.audio=32107`, `ro.fyt.defvol_boot=18`, …) |
| `state/settings_system_audio.txt` | Audio keys of `settings list system` |
| `state/service_list_syu.txt` | `syu` service (`com.syu.ipc.IRemoteToolkit`) in ServiceManager |
| `screens/` | Stock EQ pages (Effect presets, EQ All, EQ Front L/R, Field, Surround, Bass Enhance, Bass Filter) and the HK "Car audio state" page, as they stood |

Note: in the stock EQ app, tapping the "Front Left/Front Right" / "All" tab sends `cmd 35` (EQ mode). During
capture it was switched to 1 and back to 0; `screens/eq_front_lr_custom.png` shows mode 1.

Not committed (owner's machine only, `~/Desktop/headunit_pull/`): pulled APKs, full jadx sources, unfiltered logs.
| `c32107_init_data.txt` | C32107 init register table from `com.syu.ms` `res/raw` (written at every setup) |
| `state/audio_effects.xml`, `audio_policy_configuration.xml`, `dumpsys_audio_flinger.txt` | Android effects/policy config and output mixer state |
