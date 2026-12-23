#!/bin/bash
# Emulator self-test: a real first launch, then an episode played end to end, a typed line, and every main screen.
P=com.scrat.plottwist
adb install -r PlotTwist.apk
adb shell settings put system screen_off_timeout 1800000
adb logcat -c
snap() { adb exec-out screencap -p > s.png; python3 -c "from PIL import Image; Image.open('s.png').convert('RGB').save('shot-$1.jpg',quality=85)" || cp s.png shot-$1.jpg; }
adb shell am start -W -n $P/.MainActivity; sleep 9; snap 00-home
go() { adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity --es screen "$@" >/dev/null; }
go player --ei show 2; for t in 1 2 3 4 5 6 7 8; do sleep 6; snap 1$t-play; done
for i in $(seq 1 20); do adb logcat -d | grep -q "finished -> CHOICE" && break; sleep 5; done; sleep 2; snap 20-choice
go player --ei show 41 --es typed "slap\ him\ and\ grab\ the\ letter"; sleep 7; snap 21-filming
for i in $(seq 1 60); do adb logcat -d | grep -qE "playing the filmed scene|film (limit reached|failed) on https://lightricks" && break; sleep 2; done; for t in 2 3 4 5; do snap 2$t-typed; sleep 1; done
adb logcat -d | grep -q "playing the filmed scene" || echo "::warning::the typed scene was not filmed in this run"
go choice --ei show 7; sleep 8; snap 30-choice
W=$(adb shell wm size | grep -o "[0-9]*x[0-9]*" | tail -1); X=${W%x*}; Y=${W#*x}
go detail --ei show 81; sleep 6; snap 31-detail
go create; sleep 5; snap 32-create
go editor --ei show 11; sleep 6; snap 33-editor; adb shell input swipe $((X/2)) $((Y*7/10)) $((X/2)) $((Y*1/10)) 300; sleep 2; snap 34-editor2; adb shell input swipe $((X/2)) $((Y*7/10)) $((X/2)) $((Y*1/10)) 200; sleep 2; snap 35-editor3
go library; sleep 5; snap 36-library
go settings; sleep 5; snap 37-settings
go home; sleep 6; adb shell input swipe $((X/2)) $((Y*7/10)) $((X/2)) $((Y*1/10)) 300; sleep 4; snap 38-home2
adb logcat -d | grep PTTEST | tee selftest.txt
adb logcat -d | grep -E "FATAL|AndroidRuntime|ANR in $P" | tail -40 | tee fatal.txt
adb shell pidof $P || { echo "::error::app died"; exit 1; }
grep -q "finished -> CHOICE" selftest.txt || { echo "::error::an episode never played to its decision"; exit 1; }
grep -q "typed 'slap him and grab the letter' -> episode 2" selftest.txt || { echo "::error::typed line did not move the story"; exit 1; }
! grep -q "FATAL EXCEPTION" fatal.txt
