#!/usr/bin/env bash
# Emulator self-test for Fit Room: launches each demo screen and screenshots it. Never aborts half way,
# so the logs at the end always show what happened.
APK=${1:-FitRoom.apk}
PKG=com.scrat.fitroom
adb install -r "$APK" || exit 1
adb logcat -c
(adb logcat -v time > logcat.txt 2>&1 &)
shot() {
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
  adb shell screencap -p /sdcard/shot.png && adb pull /sdcard/shot.png "$1" >/dev/null 2>&1 || echo "screenshot $1 failed"
}
run() { # name extras... wait
  local name=$1; local wait=$2; shift 2
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/.MainActivity "$@" | grep -E "Status|TotalTime"
  sleep "$wait"
  shot "shot-$name.png"
}
run 0-start 6
run 1-home 9 --ez demo true --es screen home
run 2-dress-her 9 --ez demo true --es screen dress
run 3-dress-him 9 --ez demo true --es screen dressm
run 4-edit 8 --ez demo true --es screen edit
run 5-hair 8 --ez demo true --es screen hair
run 6-cutout 25 --ez demo true --es screen add
run 7-fit 9 --ez demo true --es screen fit
run 8-addfit 25 --ez demo true --es screen add2
run 9-lineup 9 --ez demo true --es screen lineup
run 10-lineupm 9 --ez demo true --es screen lineupm
run 11-face 8 --ez demo true --es screen face
run 12-facem 8 --ez demo true --es screen facem
grep -E "FITTEST|FITCUT|FITSYNC" logcat.txt | tee selftest.txt
grep -E "FATAL|AndroidRuntime|SIGSEGV|libc" logcat.txt | tail -60 | tee fatal.txt
for f in shot-*.png; do [ -f "$f" ] && { echo "SHOT-BEGIN $f"; base64 -w 4000 "$f"; echo; echo "SHOT-END $f"; }; done
adb shell pidof $PKG || { echo "::error::app died"; tail -80 logcat.txt; exit 1; }
grep -q "screen add PASSED" selftest.txt || { tail -80 logcat.txt; exit 1; }
! grep -q "FATAL EXCEPTION" fatal.txt
