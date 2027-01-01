#!/usr/bin/env bash
# The Gradle test task removes the app afterwards, taking the screen pictures with it, so run the screen tests again by hand.
set -euo pipefail
adb install -r -t app/build/outputs/apk/debug/app-x86_64-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class app.snapmind.ScreensTest app.snapmind.test/androidx.test.runner.AndroidJUnitRunner
rm -rf ui-shots
adb pull /sdcard/Android/data/app.snapmind/files/ui-shots ui-shots
ls -l ui-shots
