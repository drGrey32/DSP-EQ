#!/usr/bin/env bash
# Collect the open Soundstage DSP specs (docs/ADB_NEXT.md, items S1-S15).
# Read-only: it changes no setting on the head unit. Run it on a computer with ADB connected to the head unit.
# Usage: tools/adb_next.sh [output-folder]     (default: docs/evidence/<date-time>)
set -u
OUT="${1:-docs/evidence/$(date +%Y%m%d-%H%M%S)}"
mkdir -p "$OUT"
A() { adb shell "$@" 2>&1; }
save() { local f="$1"; shift; echo "  $f"; "$@" > "$OUT/$f" 2>&1; }
wait_user() { echo; read -r -p ">>> $1  Then push Enter. " _; }
logstart() { adb logcat -b all -v threadtime -T 1 > "$OUT/$1" 2>&1 & LOGPID=$!; }
logstop() { sleep 2; kill "$LOGPID" 2>/dev/null; wait "$LOGPID" 2>/dev/null; echo "  $1"; }
step() { # step <file> <instruction>: log while the user does one action
  logstart "$1"; wait_user "$2"; logstop "$1"; }

adb get-state >/dev/null 2>&1 || { echo "No ADB device. Connect the head unit first."; exit 1; }
echo "Output: $OUT"

echo "S1 Screen"
save S1-wm.txt A 'wm size; wm density'
save S1-dumpsys-display.txt A dumpsys display
save S1-dumpsys-window.txt A dumpsys window
adb exec-out screencap -p > "$OUT/S1-screen.png" 2>/dev/null && echo "  S1-screen.png"

echo "S2 Properties and settings"
save S2-getprop.txt A getprop
save S2-settings-system.txt A settings list system
save S2-settings-secure.txt A settings list secure
save S2-settings-global.txt A settings list global

echo "S3 App versions"
for p in com.syu.ms com.syu.canbus com.syu.eq com.syu.steer; do
  save "S3-$p.txt" A "dumpsys package $p | grep -E 'versionName|versionCode|lastUpdateTime|codePath'"
done
save S3-launcher.txt A 'cmd package resolve-activity -c android.intent.category.HOME -a android.intent.action.MAIN'

echo "S10 I2C device"
save S10-i2c.txt A 'getenforce; id; ls -lZ /dev/i2c-* ; ls /sys/bus/i2c/devices; cat /sys/class/i2c-dev/i2c-4/name'

echo "S11 Audio policy files"
save S11-etc-list.txt A 'ls -la /vendor/etc /vendor/etc/audio /odm/etc 2>/dev/null'
for f in $(A 'ls /vendor/etc/*.xml /vendor/etc/audio/*.xml /odm/etc/*.xml 2>/dev/null' | tr -d '\r' | grep -iE 'audio|usb|r_submix|bluetooth|volume'); do
  save "S11-$(echo "$f" | tr '/' '_').txt" A cat "$f"
done

echo "S12 Audio server while music plays"
wait_user "S12: Start music from CarPlay and keep it playing."
save S12-audio_flinger.txt A dumpsys media.audio_flinger
save S12-audio_policy.txt A dumpsys media.audio_policy
save S12-dumpsys-audio.txt A dumpsys audio

echo "S13 Playback capture (CarPlay, Android Auto)"
save S13-packages.txt A "pm list packages | grep -iE 'carplay|zlink|autokit|carbit|easyconn|gearhead|android.projection|tlink'"
for p in $(A "pm list packages" | tr -d '\r' | sed 's/^package://' | grep -iE 'carplay|zlink|autokit|carbit|easyconn|gearhead|android.projection|tlink'); do
  save "S13-$p.txt" A "dumpsys package $p | grep -E 'versionName|targetSdk|privateFlags|flags='"
done
wait_user "S13: Play music from CarPlay."
save S13-audio-carplay.txt A dumpsys audio
wait_user "S13: Play music from Android Auto (push Enter to skip if you have no Android phone)."
save S13-audio-androidauto.txt A dumpsys audio

echo "S14 Chip spectrum"
save S14-i2c-tools.txt A 'which i2cget i2cset i2ctransfer i2cdump 2>&1; ls /system/bin /vendor/bin | grep -i i2c'
step S14-logcat-spectrum.txt "S14: Play music. Open the stock EQ page that shows the spectrum bars. Keep it open 10 seconds."

echo "S4 Volume table"
step S4a-logcat-master.txt "S4a: PAUSE ALL MUSIC first (no sound plays). Set the steering volume to 0. Then press + one time each second up to 36. Then set it back to a safe level."
step S4b-logcat-offset.txt "S4b: Keep the music paused. Settings > Sound volume: move it from 0 to 100 in steps of 10, one step each 2 seconds. Then set it back (78 now)."

echo "S5 Stock sound commands"
step S5-logcat-eq.txt "S5: Open the stock EQ app. Change every control on every page one time (EQ, field, surround, bass, filters, sub, loudness). Then set each back."

echo "S6 Delays"
step S6-logcat-delay.txt "S6: Stock EQ > field: move each delay from 0 to the maximum, then back to 0."

echo "S7 HK amp"
step S7-logcat-hk.txt "S7: Open the vehicle app audio page. Change each item one step and back (volume, fade, balance, bass, mid, treble)."

echo "S8 Events that rewrite the chip"
step S8a-logcat-reverse.txt "S8a: Put the car in reverse for 5 seconds, then back to park (foot on the brake)."
step S8b-logcat-nav.txt "S8b: Make a navigation app speak one prompt while music plays."
step S8c-logcat-source.txt "S8c: Change the source: radio, then head-unit Bluetooth, then CarPlay."
step S8d-logcat-call.txt "S8d (optional, push Enter to skip): make a short phone call."

echo "S9 Headlights"
save S9-settings-before.txt A 'settings list system; settings list secure; settings list global'
step S9-logcat-lights.txt "S9: Switch the headlights on, wait 5 seconds, switch them off."
save S9-settings-after.txt A 'settings list system; settings list secure; settings list global'

echo "S15 Head-unit service package (to confirm the EQ filter formula)"
save S15-pm-path.txt A 'pm path com.syu.ms; dumpsys package com.syu.ms | grep -E "versionName|versionCode|lastUpdateTime"'
for apk in $(adb shell pm path com.syu.ms 2>/dev/null | tr -d '\r' | sed 's/^package://'); do
  adb pull "$apk" "$OUT/S15-$(basename "$apk")" >/dev/null 2>&1 && echo "  S15-$(basename "$apk")"
done

cat > "$OUT/notes.txt" <<'EOF'
S4: steering volume you set back to:
S8d: did you make the call (yes/no):
S8e: ACC off/on was not logged by this script. To log it: connect ADB over USB, run
     "adb logcat -b all -v threadtime > S8e-logcat-acc.txt", switch ACC off and on, stop with Ctrl+C.
Other notes:
EOF
echo
echo "Done. Fill in $OUT/notes.txt, then commit the folder."
