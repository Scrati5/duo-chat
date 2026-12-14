#!/bin/bash
# Runs inside the emulator job. Logs PPTEST / PPOVERLAY lines and prints screenshots as base64.
set -x
APK=$1
adb install -r "$APK"
adb logcat -c
adb shell am start -W -n com.ascendin.pricepeek/.MainActivity --ez selftest true
for i in $(seq 1 30); do adb logcat -d | grep -q "PPTEST.*DONE" && break; sleep 3; done
adb logcat -d | grep -E "PPTEST|PPSEARCH" | cut -c1-400
adb pull /sdcard/Android/data/com.ascendin.pricepeek/files/keepa.png shot-0-keepa.png || true
ASIN=$(adb logcat -d | grep -o "pageurl=https://www.amazon.ca/dp/[A-Z0-9]*" | head -1 | grep -o "[A-Z0-9]*$")
echo "test page ASIN: ${ASIN:-B09B93ZDG4}"
[ -n "$ASIN" ] && sed -i "s/B09B93ZDG4/$ASIN/" "$(dirname "$0")/www/amazon.ca/dp/pptest.html"
adb logcat -c

# Bubble on an Amazon-like page in Chrome, served from this runner (10.0.2.2 from the emulator)
(cd "$(dirname "$0")/www" && nohup python3 -m http.server 8000 >/dev/null 2>&1 &)
sleep 1
adb shell settings put secure enabled_accessibility_services com.ascendin.pricepeek/com.ascendin.pricepeek.PeekService
adb shell settings put secure accessibility_enabled 1
adb shell 'echo "chrome --disable-fre --no-default-browser-check --no-first-run" > /data/local/tmp/chrome-command-line'
adb shell am set-debug-app --persistent com.android.chrome || true
adb shell pm grant com.android.chrome android.permission.POST_NOTIFICATIONS || true
adb shell am start -W -n com.ascendin.pricepeek/.MainActivity --ez overlay_autotest true
sleep 3
adb exec-out screencap -p > shot-1-main.png
adb logcat -c
adb shell am start -a android.intent.action.VIEW -d "http://10.0.2.2:8000/amazon.ca/dp/pptest.html" com.android.chrome
for i in $(seq 1 30); do adb logcat -d | grep -q "PPOVERLAY: result" && break; sleep 3; done
sleep 2
adb exec-out screencap -p > shot-2-panel.png
for i in $(seq 1 15); do adb logcat -d | grep -q "PPHISTORY" && break; sleep 2; done
sleep 2
adb exec-out screencap -p > shot-2b-history.png
adb shell input keyevent KEYCODE_BACK
sleep 1

# Tap the bubble with the title on screen, close, scroll the title away, tap again:
# both taps must read the title, never the "600+ bought" badge.
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | cut -dx -f1)
H=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | cut -dx -f2)
DEN=$(adb shell wm density | grep -o '[0-9]*' | tail -1)
X=$(( W - (35 * DEN / 160) )); Y=$(( H * 22 / 100 + (29 * DEN / 160) ))
echo "bubble at $X,$Y on ${W}x${H} @${DEN}"
adb logcat -d | grep -q "PPOVERLAY: result" && adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell input tap $X $Y
sleep 8
for i in $(seq 1 12); do adb logcat -d | grep -q "PPHISTORY: asin=B" && break; sleep 2; done
sleep 3
adb exec-out screencap -p > shot-3-tap-top.png
adb shell input keyevent KEYCODE_BACK
sleep 1
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell input swipe $((W/3)) $((H*3/4)) $((W/3)) $((H/5)) 400
sleep 3
adb exec-out screencap -p > shot-4-scrolled.png
adb shell input tap $X $Y
sleep 8
adb exec-out screencap -p > shot-5-tap-scrolled.png
adb logcat -d | grep -E "PPOVERLAY: (tap|result)|PPSEARCH|PPHISTORY" | cut -c1-500
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -40 > fatal.txt
cat fatal.txt
set +x
for f in shot-*.png; do echo "SHOT-BEGIN $f"; base64 -w 0 "$f"; echo; echo "SHOT-END $f"; done
set -x
adb shell pidof com.ascendin.pricepeek || { echo "::error::app died"; exit 1; }
pkill -f "http.server 8000" || true
! grep -q "FATAL EXCEPTION" fatal.txt
