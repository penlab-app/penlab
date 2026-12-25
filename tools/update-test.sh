#!/usr/bin/env bash
# Checks that notes survive an update: makes a library with an old version, installs the new one over it, kills the new one again and
# again while it saves, and checks that everything is there. Uses only the side-by-side copy dev.penlab.app.qa, like tools/qa.sh.
#
#   tools/update-test.sh --serial <serial> --old <old .qa app.apk> [--out <dir>]
#
# Build first: -Ppenlab.idSuffix=.qa :app:assembleDebug (the old version too, in its own checkout) and :app:assembleDebugAndroidTest.
# Takes about three minutes; the tablet must be awake and unlocked, with nobody using it.
set -euo pipefail
repo=$(cd "$(dirname "$0")/.." && pwd)
QA=dev.penlab.app.qa; TEST=dev.penlab.app.qa.test
out=$repo/build/update-test; serial=; old=
while [ $# -gt 0 ]; do
  case $1 in --serial) serial=$2; shift ;; --old) old=$2; shift ;; --out) out=$2; shift ;; *) echo "Unknown option $1" >&2; exit 2 ;; esac; shift
done
[ -n "$serial" ] && [ -f "$old" ] || { sed -n 2,9p "$0"; exit 2; }
new=$(ls "$repo"/app/build/outputs/apk/debug/*.apk | head -1)
tests=$(ls "$repo"/app/build/outputs/apk/androidTest/debug/*.apk | head -1)
bt=$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/* | sort -V | tail -1)
for apk in "$old" "$new"; do
  [ "$("$bt/aapt2" dump badging "$apk" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")" = "$QA" ] || { echo "$apk is not $QA: refusing" >&2; exit 1; }
done
A() { adb -s "$serial" "$@" </dev/null; }
mkdir -p "$out"
stay=$(A shell settings get global stay_on_while_plugged_in | tr -d '\r')
cleanup() {
  A shell settings put global stay_on_while_plugged_in "$stay"
  A uninstall "$TEST" >/dev/null 2>&1 || true
  A uninstall "$QA" >/dev/null 2>&1 || true
}
trap cleanup EXIT
A shell settings put global stay_on_while_plugged_in 7
A uninstall "$QA" >/dev/null 2>&1 || true
version() { A shell dumpsys package "$QA" | sed -n 's/.*versionName=//p' | head -1 | tr -d '\r'; }
# run <name> <test> <phase> [more instrument arguments]
run() {
  local name=$1 test=$2 phase=$3; shift 3
  A shell am instrument -w -r -e class "dev.penlab.app.qa.UpdateTest#$test" -e qaPhase "$phase" "$@" "$TEST/dev.penlab.app.qa.QaRunner" > "$out/$name.txt" 2>&1 || true
}
passed() { grep -q '^OK (1 test)' "$out/$1.txt" && ! grep -q 'STATUS_CODE: -[1234]' "$out/$1.txt"; }

A install -r -t "$old" >/dev/null; A install -r -t "$tests" >/dev/null
echo "library made with $(version)"
run make makeLibrary update-make
passed make || { echo "FAIL: the library could not be made, see $out/make.txt"; exit 1; }
A install -r -t "$new" >/dev/null
echo "updated to $(version)"
run check-1 everythingIsThere update-check -e qaWipe 0
passed check-1 || { echo "FAIL after the update, see $out/check-1.txt"; exit 1; }
for delay in 0 5 10 20 40 60 90 130 180 250; do
  run "kill-$delay" killWhileSaving update-kill -e qaWipe 0 -e qaDelay "$delay"
  # A kill ends the run without a result; a result means that a check before it failed.
  if grep -q 'STATUS_CODE: -[1234]' "$out/kill-$delay.txt"; then echo "FAIL before the kill at $delay ms, see $out/kill-$delay.txt"; exit 1; fi
done
run check-2 everythingIsThere update-check -e qaWipe 0
A pull "/sdcard/Android/data/$QA/files/qa/update-rounds.txt" "$out/" >/dev/null
cat "$out/update-rounds.txt"
# Lines 1 and 2 were written before the first kill. The kills only count if some came before the file was written and some after it.
rounds=$(awk 'NR > 2 { split($1, b, "="); split($2, n, "="); if (n[2] > b[2]) kept++; else lost++ } END { print kept + 0, lost + 0 }' "$out/update-rounds.txt")
echo "last line kept / lost: $rounds"
case " $rounds" in *" 0"*) echo "FAIL: the kills did not land on both sides of a save, so they prove nothing"; exit 1 ;; esac
passed check-2 && echo "PASS" || { echo "FAIL after the kills, see $out/check-2.txt"; exit 1; }
