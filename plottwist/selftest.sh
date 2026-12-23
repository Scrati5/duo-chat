#!/bin/bash
# Emulator self-test: a real first launch, then an episode played end to end, a typed line, and every main screen.
P=com.scrat.plottwist
adb install -r test.apk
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
# The originals, starting with The Memory Broker: a filmed episode, then a question that is answered live with the on-device voice, mouth and a small stand-in model.
has() { adb logcat -d | grep -q "$1"; }
O=3; go cinema --ei show $O --ez kit true; for t in 1 2 3 4 5 6; do sleep 5; snap 4$t-film; done
for i in $(seq 1 60); do has "kit MOUTH ready" && break; sleep 5; done
curl -sL -o mind.litertlm "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"; ls -la mind.litertlm
adb root; sleep 4; adb push mind.litertlm /data/local/tmp/ >/dev/null; U=$(adb shell stat -c %u /data/data/$P/files); adb shell "mv /data/local/tmp/mind.litertlm /data/data/$P/files/kit/ && chown $U:$U /data/data/$P/files/kit/mind.litertlm && restorecon /data/data/$P/files/kit/mind.litertlm"
go cinema --ei show $O --ez ask true --es say "Are\ you\ afraid\ of\ him?\ /no_think"; for i in $(seq 1 90); do has "live line ready" && break; has "live failed" && break; has "answered .Are you" && break; sleep 2; [ $i = 6 ] && snap 47-asking; done; has "live line ready" || echo "::warning::the stand-in model was too slow for this emulator"
# The voice and the mouth must work whatever the model does, so here the words are given.
has "live line ready" || { go cinema --ei show $O --ez ask true --es say "Are\ you\ afraid\ of\ him?" --es reply "WARM:\ Of\ him?\ No.\ I\ am\ afraid\ of\ what\ you\ will\ do\ when\ you\ remember."; for i in $(seq 1 60); do has "live line ready" && break; has "live failed" && break; sleep 2; done; }
for t in 1 2 3 4 5; do snap 5$t-live; done; for i in $(seq 1 30); do has "live line played" && break; sleep 2; done
# A deed that no one wrote: it is filmed, the story follows it, and new ideas come up. The words are given here too.
go cinema --ei show $O --es decide "I\ throw\ my\ coffee\ in\ her\ face" --es reply "SEE:\ You\ throw\ the\ coffee,\ and\ the\ whole\ shop\ goes\ silent.\ SAY:\ I\ deserved\ that.\ ONE:\ Help\ her\ clean\ up\ TWO:\ Walk\ out\ into\ the\ rain"
for i in $(seq 1 60); do has "deed 'I throw" && break; sleep 2; [ $i = 8 ] && snap 60-filming; done; for t in 1 2 3 4 5; do snap 6$t-deed; done; for i in $(seq 1 90); do has "own way 1" && break; sleep 2; done; sleep 2; snap 66-ideas
go original --ei show $O; sleep 5; snap 56-original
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
grep -q "original 03 episode 1 mind" selftest.txt || { echo "::error::the original did not open"; exit 1; }
grep -q "live line played" selftest.txt || { echo "::error::no live answer was filmed"; exit 1; }
! grep -q "FATAL EXCEPTION" fatal.txt
grep -q "own way 1 in 03, ideas .Help her clean up" selftest.txt || { echo "::error::a deed did not steer the story"; exit 1; }
