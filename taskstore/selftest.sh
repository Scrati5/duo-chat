#!/bin/bash
# Emulator self-test: runs the offline demo on each screen and prints screenshots (base64) into the job log.
P=com.scrat.bountyboard
adb install -r BountyBoard.apk
adb shell pm grant $P android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 6; adb exec-out screencap -p > shot-0-start.png
shot() { adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity --ez demo true --es role $2 --es screen $3; sleep $4; adb exec-out screencap -p > shot-$1.png; }
shot 1-earner-tasks earner tasks 8
shot 2-earner-store earner store 8
shot 3-earner-buy earner buy 8
shot 4-earner-wallet earner wallet 8
shot 5-boss-tasks boss tasks 8
shot 6-boss-store boss store 8
shot 7-boss-newtask boss newtask 8
shot 8-boss-newitem boss newitem 8
shot 9-settings boss settings 8
shot 10-earner-gift earner gift 8
shot 11-earner-reveal earner reveal 10
shot 12-earner-gifts earner store 7
adb logcat -d | grep -E "BNTYTEST" | tee selftest.txt
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -40 | tee fatal.txt
for f in shot-*.png; do echo "SHOT-BEGIN $f"; base64 -w 0 $f; echo; echo "SHOT-END $f"; done
adb shell pidof $P || { echo "::error::app died"; exit 1; }
grep -q "screen settings shown" selftest.txt || { echo "::error::settings screen not reached"; exit 1; }
! grep -q "FATAL EXCEPTION" fatal.txt
