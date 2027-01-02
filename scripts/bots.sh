#!/usr/bin/env bash
# Twelve "bots": each taps, swipes and presses back at random through the release build with its own seed.
# Any crash or freeze fails the run and prints the seed, so it can be replayed.
set -euo pipefail
pkg=app.snapmind
adb shell pm grant $pkg android.permission.READ_MEDIA_IMAGES || true
for i in 1 2 3 4 5; do
  adb shell screencap -p /sdcard/Pictures/Screenshot_bot_$i.png
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/Screenshot_bot_$i.png >/dev/null
done
for seed in 11 23 37 41 53 67 71 83 97 101 113 127; do
  adb logcat -c
  adb shell am force-stop $pkg
  adb shell am start -W -n $pkg/.ui.MainActivity >/dev/null
  if ! adb shell monkey -p $pkg -s $seed --pct-syskeys 0 --pct-appswitch 5 --throttle 60 -v 700 > monkey.txt 2>&1 ||
     adb logcat -d | grep -E -A3 "FATAL EXCEPTION|ANR in" | grep -q $pkg; then
    echo "Bot with seed $seed found a crash or freeze"
    grep -E "CRASH|ANR|Exception" monkey.txt | head -20
    adb logcat -d | grep -E -A40 "FATAL EXCEPTION|ANR in" | head -80
    exit 1
  fi
  echo "Bot $seed: no crash"
done
