#!/usr/bin/env bash
# Installs the minified release APK on a running emulator and checks that it starts and stays up.
set -euo pipefail
apk=$(ls app/build/outputs/apk/release/app-x86_64-release.apk)
adb uninstall app.snapmind >/dev/null 2>&1 || true
adb install "$apk"
adb shell pm grant app.snapmind android.permission.READ_MEDIA_IMAGES
adb shell pm grant app.snapmind android.permission.POST_NOTIFICATIONS
adb logcat -c
adb shell am start -W -n app.snapmind/.ui.MainActivity
sleep 8
# A screenshot-named file in the Screenshots folder must be found, read and indexed without crashing.
adb shell screencap -p /sdcard/Pictures/Screenshot_smoke.png
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/Screenshot_smoke.png >/dev/null
sleep 20
adb shell pidof app.snapmind
# The new file must be found, indexed and shown on the Gallery start screen. If the words read from it
# mention anime or films it is tucked under the "Watch" chip instead.
adb shell am start -W -n app.snapmind/.ui.MainActivity
sleep 10
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb shell cat /sdcard/ui.xml | grep -q -E "Screenshot_smoke.png|Watch \(1\)" || { echo "Screenshot did not appear in the gallery"; adb shell cat /sdcard/ui.xml; adb logcat -d | grep -i -E "snapmind|mlkit" | tail -60; exit 1; }
adb exec-out screencap -p > smoke.png
# Text reading must actually finish on the minified build, not only queue.
for i in $(seq 1 18); do
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  if ! adb shell cat /sdcard/ui.xml | grep -q -E "Reading [0-9]+ screenshot|could not be read"; then break; fi
  if [ "$i" = 18 ]; then
    echo "Text reading did not finish"; adb shell cat /sdcard/ui.xml; echo
    adb logcat -d | grep -v AccessibilityNodeInfoDumper | grep -E " [EWF] |SnapMind|WM-|[Mm]l[Kk]it" | tail -80; exit 1
  fi
  sleep 5
done
# A background job that throws does not crash the app, so look for it in the log.
if adb logcat -d | grep -E "WM-WorkerWrapper: Work .*app\.snapmind.* failed because"; then
  adb logcat -d | grep -A30 "failed because" | head -60
  exit 1
fi
if adb logcat -d | grep -E "FATAL EXCEPTION" -A 20 | grep -q "app.snapmind"; then
  adb logcat -d | grep -E "FATAL EXCEPTION" -A 40
  exit 1
fi
# INTERNET is requested only for opt-in GitHub update checks; make sure nothing else network-ish crept in.
if adb shell dumpsys package app.snapmind | grep -q -E "ACCESS_FINE_LOCATION|READ_CONTACTS|RECORD_AUDIO|READ_SMS"; then
  echo "Unexpected sensitive permission requested" && exit 1
fi
adb logcat -d | grep -E "SnapMind" | tail -20 || true
echo "Smoke test passed"
