#!/usr/bin/env bash
# Installs the app on the running emulator, searches and plays without a login, opens the sign-in page, and fails on a crash.
set -u
adb root; adb wait-for-device
adb install -r app-debug.apk || exit 1
adb shell pm grant com.glass.ytmtest android.permission.POST_NOTIFICATIONS
adb logcat -c
adb shell "am start -n com.glass.ytmtest/.MainActivity --es search 'Siti Nurhaliza'"
sleep 45
adb shell input keyevent KEYCODE_MEDIA_NEXT
sleep 12
adb shell "am start -n com.glass.ytmtest/.LoginActivity"
sleep 15
adb shell uiautomator dump /sdcard/ui.xml >/dev/null && adb shell cat /sdcard/ui.xml | grep -oE 'text="[^"]+"' | head -20
echo "=== report"; adb logcat -d -s YTMTest:I
echo "=== crashes"; adb logcat -d -b crash | tee crash.txt
! grep -q 'com.glass.ytmtest' crash.txt
