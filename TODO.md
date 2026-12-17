# To do

Open work for Soundstage DSP, newest first. Each item says what, why, and what is already known.

## Mute button: fade out and pause, press again to resume with fade in

**Asked by the owner, 2026-12-17. Not started.** Needs the owner's OK before an APK is built (CLAUDE.md).

**Wanted:** the steering-wheel Mute button pauses audio from any source with a quick fade out; pressing it again
resumes with a quick fade in.

**Plan (option B, recommended):**
1. Soundstage gets an invisible handler (trampoline activity or exported receiver) that toggles:
   - first press: fade the head-unit volume to 0 over 300–500 ms, then send media **pause**
     (`AudioManager.dispatchMediaKeyEvent`); sources that cannot pause (radio, AUX) stay at volume 0;
   - second press: send media **play**, then fade the volume back to the stored level.
2. Fade path: step the `com.syu.ms` master volume (sound module 4, cmd 0, 0..36) or the app mute (cmd 92); check
   which gives a smooth ramp without the volume overlay. Direct chip writes to 0x0900–0x0904 are smoother but
   `com.syu.ms` rewrites them (`docs/C32107_DSP.md` §4).
3. Setting in Soundstage: "Mute button: fade and pause" (design first, HighBar process).
4. Head unit: Settings → "Control custom application" = Soundstage (`com.syu.ms` module 0, cmd 185); in the stock
   mapper (`com.syu.steer`) re-learn the Mute button as **Custom** (keycode 633). Do this only after the build works.

**Known facts:**
- The wheel buttons are resistive, not CAN. Mute is line A, ADC 59 / 164 / 223, now learned as Mute (value 11).
  Full map and learning method: `~/Desktop/headunit_steering_wheel/README.md` on the owner's Mac.
- `com.syu.ms` drops presses within 500 ms of the previous one, so the toggle must accept that.
- Media keys reach stock radio/BT/music directly; other apps only as the active media session. CarPlay/Android Auto
  get media keys only while `sys.carlink.type` > 0 and they are the active source.

**Fallback (option A, no code):** re-learn Mute as Play/Pause (keycode 85) in the stock mapper. No fade, nothing on
radio, and Mute is lost.

**Open questions:** ramp smoothness and overlay of cmd 0 steps; whether "Custom" launches the app fast enough
(target < 150 ms to the start of the fade); behaviour during a phone call (do nothing).
