#!/usr/bin/env bash
# Emulator self-test: enable Tapline, type into TestActivity with real taps, check the text.
set -u
APK=${1:-Tapline.apk}
OUT=${2:-out}
mkdir -p "$OUT"
PKG=com.scrat.keyboard
IME=$PKG/.TaplineIME

adb install -r "$APK" || exit 1
# The IME list refreshes a moment after install.
for i in $(seq 1 30); do adb shell ime list -a -s | grep -q "$IME" && break; sleep 1; done
adb shell ime list -a -s
adb shell ime enable $IME
adb shell ime set $IME
adb shell settings get secure default_input_method

shot() { adb exec-out screencap -p > "$OUT/shot-$1.png"; }

# Keys are logged by the IME (TLTEST key <name> <x> <y>) whenever its layout changes.
keys_file="$OUT/keys.txt"
refresh_keys() { adb logcat -d -s TLTEST:I | grep " key " | tail -60 > "$keys_file"; }
tap() {
  local k="$1" xy
  xy=$(grep " key $k " "$keys_file" | tail -1 | awk '{print $(NF-1)" "$NF}')
  if [ -z "$xy" ]; then echo "::error::no key $k"; cat "$keys_file" | tail -5; return 1; fi
  adb shell input tap $xy
  sleep 0.35
}
type_word() { local w="$1" i; for ((i=0; i<${#w}; i++)); do tap "${w:$i:1}"; done; }
longpress() {
  local xy
  xy=$(grep " key $1 " "$keys_file" | tail -1 | awk '{print $(NF-1)" "$NF}')
  adb shell input swipe $xy $xy 900
  sleep 0.5
}
last_text() { adb logcat -d -s TLTEST:I | grep "text=\[" | tail -1 | sed 's/.*text=\[//; s/\]$//'; }

adb logcat -c
adb shell am start -W -n $PKG/.TestActivity
for i in $(seq 1 30); do
  adb logcat -d -s TLTEST:I | grep -q "keys done" && adb logcat -d -s TLTEST:I | grep -q "data ready" && break
  # Tap the text field if the keyboard hasn't come up yet.
  [ $i = 8 ] && adb shell input tap 540 300
  sleep 1
done
sleep 2
refresh_keys
grep -c " key " "$keys_file" || {
  echo "::error::keyboard never logged its keys"
  adb logcat -d -s TLTEST:I
  adb logcat -d | grep -iE "FATAL|AndroidRuntime|Tapline|scrat|InputMethodManagerService" | tail -60
  adb shell dumpsys input_method | grep -iE "mCurMethodId|mInputShown|mShowRequested|mCurClient|mServedView|showSoftInput" | head -20
  shot fail
  echo "SHOT-BEGIN shot-fail.png"; base64 -w 0 "$OUT/shot-fail.png"; echo; echo "SHOT-END"
  exit 1
}
shot 1-keyboard
# The keyboard must sit at the bottom of the screen.
screen_h=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | cut -dx -f2)
q_y=$(grep " key q " "$keys_file" | tail -1 | awk '{print $NF}')
echo "screen height $screen_h, q row at $q_y"
[ "$q_y" -gt $((screen_h / 2)) ] || { echo "::error::keyboard is not at the bottom (q at y=$q_y)"; BAD_POS=1; }

# "tge" + space -> autocorrect + auto-capital -> "The "
type_word tge; sleep 0.5; shot 1b-suggestions; tap SPACE
# "i" + space -> "I "
type_word i; tap SPACE
echo "after the i: [$(last_text)]"
shot 2-typed

# Emoji panel: tap the first smiley, then ABC
tap EMOJI
sleep 2
cell=$(adb logcat -d -s TLTEST:I | grep -o "emojicell [0-9]* [0-9]*" | tail -1 | awk '{print $2" "$3}')
abc=$(adb logcat -d -s TLTEST:I | grep -o "emojiabc [0-9]* [0-9]*" | tail -1 | awk '{print $2" "$3}')
echo "emoji cell: $cell abc: $abc"
shot 3-emoji
[ -n "$cell" ] && adb shell input tap $cell
sleep 0.5
[ -n "$abc" ] && adb shell input tap $abc
sleep 1.5
refresh_keys
tap SPACE
# "dont" + space -> "don't ", then backspace undoes the autocorrect -> "dont"
type_word dont; tap SPACE
echo "after dont: [$(last_text)]"
tap DELETE
# long-press e -> "3", with a screenshot mid-press to check the tap-glow ring
xy=$(grep " key e " "$keys_file" | tail -1 | awk '{print $(NF-1)" "$NF}')
adb shell input swipe $xy $xy 1400 &
sleep 0.9; shot 3b-glow; wait; sleep 0.5
# symbols layer
tap TO_SYMBOLS; sleep 1; refresh_keys; shot 4-symbols
tap TO_ALPHA; sleep 1; refresh_keys

FINAL="$(last_text)"
echo "FINAL TEXT: [$FINAL]"
shot 5-final
adb logcat -d -s TLTEST:I | grep -v " key " > "$OUT/tltest.txt"
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -40 > "$OUT/fatal.txt"
cat "$OUT/tltest.txt" | tail -40
cat "$OUT/fatal.txt"

ok=1
EXPECT="The I 😀 dont3"
[ "$FINAL" = "$EXPECT" ] || { echo "::error::expected [$EXPECT] got [$FINAL]"; ok=0; }
grep -q "FATAL EXCEPTION" "$OUT/fatal.txt" && { echo "::error::crash"; ok=0; }
[ -n "${BAD_POS:-}" ] && ok=0
# Settings screen: scroll down to the tap glow colour wheel
adb shell am start -W -n $PKG/.SetupActivity; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 1
for n in 1 2 3; do adb shell input swipe 540 1900 540 700 400; sleep 1; shot 6-settings-$n; done
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -40 >> "$OUT/fatal.txt"
grep -q "FATAL EXCEPTION" "$OUT/fatal.txt" && { echo "::error::crash in settings"; ok=0; }
for f in "$OUT"/shot-*.png; do echo "SHOT-BEGIN $(basename $f)"; base64 -w 0 "$f"; echo; echo "SHOT-END"; done
[ $ok = 1 ]
