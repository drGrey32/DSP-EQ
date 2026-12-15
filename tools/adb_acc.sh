#!/usr/bin/env bash
# Why does the head unit stop Soundstage DSP at ACC off, and what does it keep of the tune? (owner, 2026-12-15)
# Read-only: it changes no setting on the head unit. Run it on a computer with ADB connected to the head unit.
# Usage: tools/adb_acc.sh [output-folder]     (default: docs/evidence/acc-<date-time>)
set -u
OUT="${1:-docs/evidence/acc-$(date +%Y%m%d-%H%M%S)}"
PKG=com.soundstage.dsp
mkdir -p "$OUT"
A() { adb shell "$@" 2>&1; }
save() { local f="$1"; shift; echo "  $f"; "$@" > "$OUT/$f" 2>&1; }
wait_user() { echo; read -r -p ">>> $1  Then push Enter. " _; }
need_adb() { until adb get-state >/dev/null 2>&1; do wait_user "No ADB device. Connect ADB to the head unit again (the Wi-Fi port changes after a sleep: 'adb mdns services', then 'adb connect <address>')."; done; }

need_adb
echo "Output: $OUT"

echo "1 Before ACC off"
wait_user "Open Soundstage DSP once, so that its notification shows. Then go back to the home screen."
save 1-running.txt A "pidof $PKG; dumpsys activity services $PKG | head -40"
save 1-package.txt A "dumpsys package $PKG | grep -iE 'stopped|enabled|versionName|firstInstall|lastUpdate'"
save 1-standby.txt A "am get-standby-bucket $PKG; cmd appops get $PKG; dumpsys deviceidle whitelist"
save 1-props.txt A "getprop | grep -iE 'kill|white|skip|keep|alive|protect|acc|sleep|boot|autostart|autorun|launch'"
save 1-config-files.txt A "grep -rilE 'whitelist|white_list|skipkill|skip_kill|keepalive|keep_alive|killapp|kill_app' /oem /odm/etc /odm/app /system/etc /vendor/etc 2>/dev/null | head -60"
for f in $(A "grep -rilE 'whitelist|white_list|skipkill|skip_kill|keepalive|keep_alive|killapp|kill_app' /oem /odm/etc /odm/app /system/etc /vendor/etc 2>/dev/null | head -20" | tr -d '\r'); do
  save "1-file$(echo "$f" | tr '/' '_').txt" A "head -c 20000 '$f'"
done
save 1-customer-config.txt A "cat /odm/app/customer_config.properties 2>/dev/null"
save 1-fyt-packages.txt A "pm list packages | grep -iE 'syu|fyt|lsec|sinosmart|carui|launcher'"

echo "2 ACC off and on"
wait_user "Switch the car off. Wait 2 minutes (longer than a short stop). Start the car again. Do NOT open Soundstage DSP."
need_adb

echo "3 After ACC on (app not opened)"
save 3-running.txt A "pidof $PKG; dumpsys activity services $PKG | head -40"
save 3-package.txt A "dumpsys package $PKG | grep -iE 'stopped|enabled'"
# Android keeps the reason for each end of the app's process (force stop, kill, low memory, crash)
save 3-exit-info.txt A "dumpsys activity exit-info $PKG"
save 3-logcat-app.txt A "logcat -d -b all -v threadtime | grep -iE '$PKG|soundstage|force.?stop|forceStopPackage|killBackground|kill.*pkg|skipkill|whitelist|BOOT_COMPLETED|QUICKBOOT|ACC'"
save 3-logcat-syu.txt A "logcat -d -b all -v threadtime | grep -iE 'com\.syu|lsec|fyt' | tail -3000"
save 3-standby.txt A "am get-standby-bucket $PKG"

echo "4 Head-unit service package (what it stores of the EQ)"
save 4-pm-path.txt A 'pm path com.syu.ms; dumpsys package com.syu.ms | grep -E "versionName|versionCode|lastUpdateTime"'
for apk in $(adb shell pm path com.syu.ms 2>/dev/null | tr -d '\r' | sed 's/^package://'); do
  adb pull "$apk" "$OUT/4-$(basename "$apk")" >/dev/null 2>&1 && echo "  4-$(basename "$apk")"
done

cat > "$OUT/notes.txt" <<'EOF'
Logs can hold personal data (Bluetooth addresses, phone names). Check the files before you commit them.
After ACC on, did the car sound like your tune before you opened the app (yes / no / partly):
How long was the car off:
Other notes:
EOF
echo
echo "Done. Fill in $OUT/notes.txt, then commit the folder or send it in the chat."
