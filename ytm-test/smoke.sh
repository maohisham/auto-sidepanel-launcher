#!/usr/bin/env bash
# Installs the app on the running emulator, plays a search result for a while, and fails on a crash.
set -u
adb install -r app-debug.apk || exit 1
adb shell pm grant com.glass.ytmtest android.permission.POST_NOTIFICATIONS
adb logcat -c
adb shell "am start -n com.glass.ytmtest/.MainActivity --es search 'Siti Nurhaliza'"
sleep 40
adb shell input keyevent KEYCODE_MEDIA_NEXT
sleep 15
adb shell input keyevent KEYCODE_HOME
sleep 60
adb shell input keyevent KEYCODE_MEDIA_PAUSE
sleep 3
echo "=== report"; adb logcat -d -s YTMTest:I YTMLib:D
echo "=== session"; adb shell dumpsys media_session | grep -A12 'com.glass.ytmtest' | head -30
adb shell "am start -n com.glass.ytmtest/.LoginActivity" 2>&1 | head -2
sleep 12; adb logcat -d -s YTMTest:I | tail -3
echo "=== crashes"; adb logcat -d -b crash | tee crash.txt
! grep -q 'com.glass.ytmtest' crash.txt
