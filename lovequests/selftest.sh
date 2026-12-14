#!/bin/bash
# Emulator self-test: real first launch, then the offline demo on each screen; screenshots go into the job log (base64).
P=com.scrat.lovequests
adb install -r LoveQuests.apk
adb shell pm grant $P android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 6; adb exec-out screencap -p > shot-0-firstlaunch.png
# real link over the internet: app links with a random code, a pretend partner publishes a card + a note
adb shell am force-stop $P
adb shell am start -W -n $P/.MainActivity --es linktest "ci$RANDOM$RANDOM"; sleep 25; adb exec-out screencap -p > shot-9-linked-partner.png
shot() { adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity --ez demo true --es screen $2 --es health $3; sleep $4; adb exec-out screencap -p > shot-$1.png; }
shot 1-today-bloom today high 7
shot 2-today-wilt today low 7
shot 3-today-mid today mid 7
shot 4-cycle cycle high 7
read W H < <(adb shell wm size | grep -o "[0-9]*x[0-9]*" | tail -1 | tr x " "); adb shell input swipe $((W/2)) $((H*85/100)) $((W/2)) $((H*20/100)) 500; sleep 2; adb exec-out screencap -p > shot-5-cycle-guide.png
shot 6-library library high 7
shot 7-her her high 7
shot 8-settings settings high 7
shot 10-partner partner high 7
shot 11-viewer viewer high 7
adb logcat -d | grep -E "LQTEST" | tee selftest.txt
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -40 | tee fatal.txt
for f in shot-*.png; do echo "SHOT-BEGIN $f"; base64 -w 0 $f; echo; echo "SHOT-END $f"; done
adb shell pidof $P || { echo "::error::app died"; exit 1; }
grep -q "screen settings shown" selftest.txt || { echo "::error::settings screen not reached"; exit 1; }
grep -q "screen cycle shown" selftest.txt || { echo "::error::cycle screen not reached"; exit 1; }
grep -q "partner card from Tester" selftest.txt || { echo "::error::linked partner card never arrived"; exit 1; }
grep -q "notes merged coffee=Synced latte" selftest.txt || { echo "::error::linked note never merged"; exit 1; }
! grep -q "FATAL EXCEPTION" fatal.txt
