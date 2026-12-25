#!/usr/bin/env bash
# PenLab release QA, automated: builds the side-by-side copy (dev.penlab.app.qa) and its instrumented test suite,
# runs every area on a tablet or emulator in one go, pulls the evidence, writes qa-report.md, puts back any setting it
# changed and uninstalls ONLY the .qa copy. See docs/develop/qa.md.
#
#   tools/qa.sh --serial emulator-5554               build, run everything on that emulator, report
#   tools/qa.sh --serial <serial> --real-device      the same on a real tablet (the flag says you mean it)
#                                    serial also from PENLAB_ADB_SERIAL; emulator-* uses the emulator's adb server
#                                    (port 5038, or QA_ADB / ANDROID_ADB_SERVER_PORT) and its lock (QA_EMULATOR_LOCK)
#   tools/qa.sh --list               the areas and tests (no device, no build)
#   tools/qa.sh --dry-run            what would happen, step by step (no device changes, no build)
#   tools/qa.sh --self-test          checks the report parser on canned output (no device)
#   other: --no-build  --build mac|laptop  --class <Test>[,<Test>...]  --handwriting  --keep  --force  --out <dir>
#          --tool-demos-ab   after the suite, the performance test twice more, Tool demos on hover ON then OFF,
#                            events through the activity; the report compares them and says which default to ship
# A run never picks a device by itself: a real tablet is someone's daily tablet.
#
# Safety, by construction: the only packages this script installs, starts, stops or removes are the two literals
# below. It never installs over, uninstalls, clears or force-stops dev.penlab.app (the owner's real app and notebooks).
set -euo pipefail
{
QA_PKG="dev.penlab.app.qa"
QA_TEST_PKG="dev.penlab.app.qa.test"
RUNNER="$QA_TEST_PKG/dev.penlab.app.qa.QaRunner"
REAL_PKG="dev.penlab.app" # read-only: only ever looked at (is it in front?)

repo="$(cd "$(dirname "$0")/.." && pwd)"
APP_APK="$repo/app/build/outputs/apk/debug/app-debug.apk"
TEST_APK="$repo/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
DEVICE_OUT="/sdcard/Android/data/$QA_PKG/files/qa"

# The areas of the manual release QA this suite covers, in report order (keep in step with @Area in app/src/androidTest).
AREAS=("Isolation" "Plugins" "Ink" "Shapes" "Lasso" "Ghost page" "Save and reopen" "Force-stop" "Paper styles" "Notebook turn"
  "Present" "Laser" "Projector" "Copy across notebooks" "PDF import" "PDF export" "Search" "Library" "Move to folder" "Performance")

serial="${PENLAB_ADB_SERIAL:-}"; mode=run; build=auto; only_class=""; handwriting=0; keep=0; force=0; out=""; real_device=0; tool_demos_ab=0
while [ $# -gt 0 ]; do
  case "$1" in
    --serial) serial="$2"; shift ;;
    --list) mode=list ;;
    --dry-run) mode=dry ;;
    --self-test) mode=selftest ;;
    --no-build) build=none ;;
    --build) build="$2"; shift ;;
    --class) only_class="$2"; shift ;;
    --handwriting) handwriting=1 ;;
    --keep) keep=1 ;;
    --force) force=1 ;;
    --real-device) real_device=1 ;;
    --tool-demos-ab) tool_demos_ab=1 ;;
    --out) out="$2"; shift ;;
    -h|--help) sed -n '2,17p' "$0"; exit 0 ;;
    *) echo "Unknown option $1 (see --help)" >&2; exit 2 ;;
  esac
  shift
done
out="${out:-$repo/build/qa/$(date +%Y%m%d-%H%M%S)}"
# Shared locks (Gradle on this machine, the emulator): PENLAB_LOCK_DIR, else the temporary folder.
lock_dir="${PENLAB_LOCK_DIR:-${TMPDIR:-/tmp}}"

say() { printf '\033[1m==> %s\033[0m\n' "$*"; }
die() { printf 'qa.sh: %s\n' "$*" >&2; exit 1; }

# ---- The report parser (python, standard library): results.tsv + raw `am instrument -r` output -> qa-report.md ----
write_report() { # <evidence dir> <report.md> <raw outputs...>
  python3 - "$@" <<'PY'
import sys, os, re, json, collections
ev, report, raws = sys.argv[1], sys.argv[2], sys.argv[3:]
AREAS = os.environ["QA_AREAS"].split("|")
CLASS_AREA = dict(kv.split("=", 1) for kv in os.environ.get("QA_CLASS_AREAS", "").split("|") if "=" in kv)
def area_of(name, fallback="?"):
    return CLASS_AREA.get(name.split(".")[0], fallback)
rows = collections.OrderedDict()  # test -> [area, status, ms, message]
tsv = os.path.join(ev, "results.tsv")
if os.path.exists(tsv):
    for line in open(tsv, encoding="utf-8", errors="replace"):
        parts = line.rstrip("\n").split("\t")
        if len(parts) >= 4:
            rows[parts[1]] = [parts[0], parts[2], int(parts[3] or 0), parts[4] if len(parts) > 4 else ""]
# The instrument output is the second witness: a test that started and never finished crashed the process.
crashes = []
for raw in raws:
    if not os.path.exists(raw): continue
    text = open(raw, encoding="utf-8", errors="replace").read()
    started = {}
    # Walk the status records in order: code 1 = started, 0 = passed, -2/-1 = failed, -3/-4 = skipped.
    cur = {}
    for line in text.splitlines():
        m = re.match(r"INSTRUMENTATION_STATUS: (class|test|stack)=(.*)", line)
        if m: cur[m.group(1)] = m.group(2); continue
        m = re.match(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)
        if m and "class" in cur and "test" in cur:
            name = cur["class"].split(".")[-1] + "." + cur["test"]
            code = int(m.group(1))
            if code == 1: started[name] = True
            else:
                started.pop(name, None)
                if name not in rows:
                    rows[name] = [area_of(name), {0: "PASS", -2: "FAIL", -1: "FAIL", -3: "SKIP", -4: "SKIP"}.get(code, "FAIL"), 0, cur.get("stack", "").split("\n")[0]]
            cur = {}
    expected_kill = "forcestop-write" in os.path.basename(raw)
    for name in started:
        if expected_kill and name.endswith("writeThenForceStop"): continue
        if name not in rows or rows[name][1] == "PASS":
            area = rows.get(name, [area_of(name)])[0]
            rows[name] = [area, "CRASH", 0, "the process died during this test (" + os.path.basename(raw) + ")"]
            crashes.append(name)
    if "INSTRUMENTATION_FAILED" in text or ("Process crashed" in text and not expected_kill):
        crashes.append(os.path.basename(raw) + ": " + (re.findall(r"INSTRUMENTATION_RESULT: shortMsg=(.*)", text) or ["instrumentation failed"])[0])
by_area = collections.OrderedDict((a, []) for a in AREAS)
for name, (area, status, ms, msg) in rows.items():
    by_area.setdefault(area, []).append((name, status, ms, msg))
def verdict(tests):
    st = [t[1] for t in tests]
    if not st: return "NOT RUN"
    if any(s in ("FAIL", "CRASH") for s in st): return "FAIL"
    if all(s == "SKIP" for s in st): return "SKIP"
    return "PASS"
meta = {}
mf = os.path.join(ev, "..", "meta.txt")
if os.path.exists(mf):
    for line in open(mf):
        if "=" in line: k, v = line.rstrip("\n").split("=", 1); meta[k] = v
lines = ["# PenLab release QA report", ""]
for k in ("date", "device", "android", "build", "serial", "total"):
    if k in meta: lines.append(f"- **{k}**: {meta[k]}")
verdicts = [verdict(t) for a, t in by_area.items() if t or a in AREAS]
overall = "PASS" if "FAIL" not in verdicts and "PASS" in verdicts and not crashes else "FAIL"
counts = collections.Counter(verdict(t) for a, t in by_area.items() if a in AREAS)
lines += [f"- **result**: {overall} ({', '.join(f'{v} {k}' for k, v in counts.items())})", "", "| Area | Result | Tests | Time |", "|---|---|---|---|"]
for area, tests in by_area.items():
    if area not in AREAS and not tests: continue
    secs = sum(t[2] for t in tests) / 1000
    lines.append(f"| {area} | **{verdict(tests)}** | {sum(t[1]=='PASS' for t in tests)}/{len(tests)} | {secs:.1f} s |")
bad = [(a, t) for a, ts in by_area.items() for t in ts if t[1] in ("FAIL", "CRASH")]
if bad:
    lines += ["", "## Failures", ""]
    for a, (name, status, ms, msg) in bad:
        lines.append(f"- **{a}** `{name}` {status}: {msg}")
skips = [(a, t) for a, ts in by_area.items() for t in ts if t[1] == "SKIP"]
if skips:
    lines += ["", "## Skipped", ""] + [f"- {a} `{t[0]}`: {t[3]}" for a, t in skips]
if crashes:
    lines += ["", "## Process problems", ""] + [f"- {c}" for c in crashes]
notes = os.path.join(ev, "notes.txt")
if os.path.exists(notes):
    lines += ["", "## Observations (not failures)", ""] + ["- " + l.rstrip() for l in open(notes, encoding="utf-8") if l.strip()]
perf = os.path.join(ev, "perf.json")
if os.path.exists(perf):
    p = json.load(open(perf))
    lines += ["", "## Performance", "", f"{p.get('frames')} frames at {p.get('refreshHz'):.0f} Hz: p50 {p.get('p50ms'):.1f} ms, p90 {p.get('p90ms'):.1f} ms, p99 {p.get('p99ms'):.1f} ms, slow {100*p.get('slowShare',0):.1f}% ({p.get('slowMeans')}). {p.get('build')}."]
iso = os.path.join(ev, "isolation.txt")
if os.path.exists(iso):
    lines += ["", "## Isolation proof", "", "```"] + [l.rstrip() for l in open(iso)] + ["```"]
shots = os.path.join(ev, "shots")
if os.path.isdir(shots):
    names = sorted(os.listdir(shots))
    lines += ["", f"## Screenshots ({len(names)})", "", "In `device/shots/`: " + ", ".join(names)]
lines += ["", "## Still needs a person", "",
  "- Real projector hardware (cable/wireless), the feel of latency and pressure, palm resting with a real hand.",
  "- Real plugin installs and the updater's install flow (Settings › Updates), the system pickers (Import, Export save, photo insert, Share).",
  "- Light-paper look and anything a screenshot can show but no assertion checks: glance at the screenshots."]
open(report, "w", encoding="utf-8").write("\n".join(lines) + "\n")
print(f"{overall}: " + ", ".join(f"{v} {k}" for k, v in counts.items()))
sys.exit(0 if overall == "PASS" else 3)
PY
}
# The tool demos A/B (--tool-demos-ab): both runs' frame times side by side and the default the numbers support.
# Rule: ship ON only if the ON run passes the FrameMetrics thresholds and is within noise of OFF (p90 at most
# max(1 ms, 10%) above, slow-frame share at most 2 points above); otherwise ship OFF.
compare_tool_demos() { # <evidence dir>
  python3 - "$1" <<'PY'
import sys, os, json
out = sys.argv[1]
def run(m):
    d = os.path.join(out, "tool-demos-" + m)
    perf, status = None, "NOT RUN"
    if os.path.exists(os.path.join(d, "perf.json")): perf = json.load(open(os.path.join(d, "perf.json")))
    tsv = os.path.join(d, "results.tsv")
    if os.path.exists(tsv):
        for line in open(tsv, encoding="utf-8", errors="replace"):
            p = line.rstrip("\n").split("\t")
            if len(p) >= 3 and p[1].startswith("PerfTest."): status = p[2] + (" (" + p[4] + ")" if len(p) > 4 and p[4] and p[2] != "PASS" else "")
    return perf, status
on, on_st = run("on"); off, off_st = run("off")
lines = ["", "## Tool demos on hover: ON vs OFF", "", "| Run | Result | Frames | p50 | p90 | p99 | Slow |", "|---|---|---|---|---|---|---|"]
for name, p, st in (("ON", on, on_st), ("OFF", off, off_st)):
    if p: lines.append(f"| {name} | {st} | {p['frames']} at {p['refreshHz']:.0f} Hz | {p['p50ms']:.1f} ms | {p['p90ms']:.1f} ms | {p['p99ms']:.1f} ms | {100*p['slowShare']:.1f}% |")
    else: lines.append(f"| {name} | {st} | | | | | |")
if not on or not off:
    verdict = "No verdict: a run left no frame times. Ship OFF until it is measured."
elif on_st.startswith("SKIP") or off_st.startswith("SKIP"):
    verdict = "No verdict: frame times were recorded only (emulator). Measure on the tablet."
else:
    dp90 = on["p90ms"] - off["p90ms"]; dslow = on["slowShare"] - off["slowShare"]
    within = dp90 <= max(1.0, 0.10 * off["p90ms"]) and dslow <= 0.02
    if on_st == "PASS" and within:
        verdict = f"Ship default ON: ON passes the thresholds and is within noise of OFF (p90 {dp90:+.1f} ms, slow {100*dslow:+.1f} points)."
    elif on_st != "PASS":
        verdict = f"Ship default OFF: the ON run fails the thresholds ({on_st})."
    else:
        verdict = f"Ship default OFF: ON is clearly worse than OFF (p90 {dp90:+.1f} ms, slow {100*dslow:+.1f} points)."
lines += ["", "**" + verdict + "**", ""]
print("\n".join(lines))
PY
}
export QA_AREAS="$(IFS='|'; echo "${AREAS[*]}")"
# Class -> area, from the @Area annotations: a class that crashed before writing results.tsv still lands in its area.
QA_CLASS_AREAS="$(cat "$repo"/app/src/androidTest/kotlin/dev/penlab/app/qa/*.kt | awk '
  /^@Area\("/ { a = $0; sub(/^@Area\("/, "", a); sub(/"\).*/, "", a) }
  /^class [A-Za-z]+Test/ { printf "%s=%s|", $2, a }')"
export QA_CLASS_AREAS

# ---- --list / --self-test ---------------------------------------------------------------------------------------
if [ "$mode" = list ]; then
  echo "Areas (report order):"; printf '  %s\n' "${AREAS[@]}"
  echo; echo "Tests (app/src/androidTest):"
  cat "$repo"/app/src/androidTest/kotlin/dev/penlab/app/qa/*.kt | awk '
    /^@Area\("/ { a = $0; sub(/^@Area\("/, "", a); sub(/"\).*/, "", a) }
    /^class [A-Za-z]+Test/ { print "  [" a "] " $2 }
    /@Test/ { t = 1; next }
    t && /fun / { n = $0; sub(/.*fun /, "", n); sub(/\(.*/, "", n); print "      " n; t = 0 }'
  exit 0
fi
if [ "$mode" = selftest ]; then
  t=$(mktemp -d); mkdir -p "$t/device"
  printf 'Ink\tInkTest.a\tPASS\t1200\t\nInk\tInkTest.b\tFAIL\t900\tAssertionError: x\nLasso\tLassoTest.c\tPASS\t500\t\n' > "$t/device/results.tsv"
  cat > "$t/run.txt" <<'EOF'
INSTRUMENTATION_STATUS: class=dev.penlab.app.qa.InkTest
INSTRUMENTATION_STATUS: test=a
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=dev.penlab.app.qa.InkTest
INSTRUMENTATION_STATUS: test=a
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_STATUS: class=dev.penlab.app.qa.PdfExportTest
INSTRUMENTATION_STATUS: test=exportPdf
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_RESULT: shortMsg=Process crashed.
INSTRUMENTATION_CODE: 0
EOF
  set +e; write_report "$t/device" "$t/r.md" "$t/run.txt" >/dev/null; code=$?; set -e
  grep -q '| Ink | \*\*FAIL\*\*' "$t/r.md" && grep -q '| Lasso | \*\*PASS\*\*' "$t/r.md" && grep -q 'PdfExportTest.exportPdf. CRASH' "$t/r.md" &&
    grep -q '| Projector | \*\*NOT RUN\*\*' "$t/r.md" && grep -q 'Process crashed' "$t/r.md" && [ $code = 3 ] ||
    { cat "$t/r.md"; die "self-test FAILED"; }
  echo "self-test OK (fail, pass, mid-run crash, not-run and exit code all reported)"; rm -rf "$t"; exit 0
fi

# ---- Device --------------------------------------------------------------------------------------------------------
# Which adb: QA_ADB if set. The laptop's emulator runs on its own Linux adb server (port 5038, docs/develop/emulator.md),
# apart from the adb that sees the real tablet, so emulator-* serials use that one unless told otherwise.
ADB="${QA_ADB:-adb}"
use_emulator_adb() {
  if [ -z "${QA_ADB:-}" ] && [[ "$serial" == emulator-* ]]; then
    ADB="$HOME/Android/Sdk/platform-tools/adb"
    export ANDROID_ADB_SERVER_PORT="${ANDROID_ADB_SERVER_PORT:-5038}"
  fi
}
pick_serial() {
  [ -n "$serial" ] || die "name the device with --serial (adb devices); the script never picks one by itself."
  if [[ "$serial" == emulator-* ]]; then use_emulator_adb
  elif [ $real_device = 0 ]; then die "$serial is a real device: add --real-device to run on it (check with its owner first)."; fi
}
# Output without carriage returns (Windows adb.exe ends lines with \r\n); pipefail keeps adb's exit status.
A() { "$ADB" -s "$serial" "$@" </dev/null | tr -d '\r'; }
# On WSL the adb that sees a real tablet is often Windows' adb.exe, which cannot read Linux paths: hand it Windows ones.
adb_is_windows() { [[ "$(readlink -f "$(command -v "$ADB")" 2>/dev/null)" == *.exe ]]; }
host_path() { if adb_is_windows; then wslpath -w "$1"; else printf '%s' "$1"; fi; }
# The test classes, from the sources (ForceStopTest runs apart: it kills its own process on purpose).
test_classes() { grep -ho '^class [A-Za-z]*Test\b' "$repo"/app/src/androidTest/kotlin/dev/penlab/app/qa/*.kt | awk '{print $2}' | grep -vx 'ForceStopTest\|QaTest\|UpdateTest' | sort; }

plan() {
  cat <<EOF
Plan (serial: ${serial:-<--serial required>}, evidence: $out)
 1. build    -Ppenlab.idSuffix=.qa :app:assembleDebug :app:assembleDebugAndroidTest  ($( [ "$build" = none ] && echo skipped || echo "Mac via mac-build.sh, laptop fallback under flock $lock_dir/penlab-gradle.lock"))
 2. check    both APKs: packages $QA_PKG / $QA_TEST_PKG, same signer
 3. device   awake, unlocked, $REAL_PKG not resumed in any window (--force skips), emulator lock for emulator-*
 4. setting  stay_on_while_plugged_in -> 7 (restored at the end, also on Ctrl-C)
 5. install  uninstall old $QA_PKG / $QA_TEST_PKG if present, install both (adb install -r -t)
 6. run      one am instrument per test class (a crash costs one class, not the rest): ${only_class:-$(test_classes | tr '\n' ' ')}$( [ $handwriting = 1 ] && echo " +qaHandwriting")$( [[ "${serial:-}" == emulator-* ]] && echo " +qaSlow 4 +qaPerfRecordOnly")
 7. run 2+3  ForceStopTest: write + am force-stop $QA_PKG, then verify (qaWipe 0)$( [ -n "$only_class" ] && echo "  [skipped with --class]")
 8. pull     $DEVICE_OUT -> $out/device, crash buffer lines of $QA_PKG
 9. report   $out/qa-report.md$( [ $tool_demos_ab = 1 ] && printf '\n 9b. A/B     PerfTest twice more, qaToolDemos on then off (events through the activity) -> %s/tool-demos-{on,off}, compared in the report' "$out")
10. cleanup  restore the setting; uninstall $QA_TEST_PKG and $QA_PKG$( [ $keep = 1 ] && echo "  [--keep: left installed]")
EOF
}
if [ "$mode" = dry ]; then plan; exit 0; fi

pick_serial
lock_fd=""
# Emulators are shared between agents: take their lock (QA_EMULATOR_LOCK; set it empty when the emulator was handed to you).
emu_lock="${QA_EMULATOR_LOCK-$lock_dir/penlab-emulator.lock}"
if [[ "$serial" == emulator-* ]] && [ -n "$emu_lock" ]; then
  exec {lock_fd}>"$emu_lock"
  echo "Waiting for the emulator lock ($emu_lock)..."
  flock -w "${QA_LOCK_WAIT:-1800}" "$lock_fd" || die "another agent kept the emulator busy for 30 minutes."
fi
mkdir -p "$out"
plan | tee "$out/plan.txt"
t_start=$(date +%s)

# ---- 1. Build --------------------------------------------------------------------------------------------------------
tasks=(-Ppenlab.idSuffix=.qa :app:assembleDebug :app:assembleDebugAndroidTest)
# One ABI (the device's) keeps the debug APK small: ~100 MB universal, a third of that for one ABI.
abi=$("$ADB" -s "$serial" shell getprop ro.product.cpu.abi </dev/null 2>/dev/null | tr -d '\r' || true)
[ -n "$abi" ] && tasks+=("-Ppenlab.abi=$abi")
if [ "$build" != none ]; then
  say "Building the .qa copy and the test APK"
  built=0
  if [ "$build" = auto ] || [ "$build" = mac ]; then
    PENLAB_MAC_SIGN=0 "$repo/../mac-build.sh" "$repo" "${tasks[@]}" && built=1 || { [ "$build" = mac ] && die "Mac build failed"; echo "Mac build unavailable: building on the laptop"; }
  fi
  if [ $built = 0 ]; then
    mkdir -p "$lock_dir"
    (cd "$repo" && flock "$lock_dir/penlab-gradle.lock" ./gradlew --console=plain "${tasks[@]}")
  fi
fi
t_built=$(date +%s)

# ---- 2. Check the APKs ------------------------------------------------------------------------------------------------
bt=$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/* | sort -V | tail -1)
[ -f "$APP_APK" ] && [ -f "$TEST_APK" ] || die "APKs missing (build first): $APP_APK, $TEST_APK"
pkg_of() { "$bt/aapt2" dump badging "$1" | sed -n "s/^package: name='\([^']*\)'.*/\1/p"; }
[ "$(pkg_of "$APP_APK")" = "$QA_PKG" ] || die "app APK is $(pkg_of "$APP_APK"), not $QA_PKG: refusing (it could install over the real app)."
[ "$(pkg_of "$TEST_APK")" = "$QA_TEST_PKG" ] || die "test APK is $(pkg_of "$TEST_APK"), not $QA_TEST_PKG."
cert() { "$bt/apksigner" verify --print-certs "$1" | sed -n 's/.*certificate SHA-256 digest: //p' | head -1; }
[ "$(cert "$APP_APK")" = "$(cert "$TEST_APK")" ] || die "the two APKs are signed with different keys."
# The APK must carry native code for the device (a build for the emulator is x86_64 only).
dev_abi=$(A shell getprop ro.product.cpu.abi | tr -d '\r')
apk_abis=$("$bt/aapt2" dump badging "$APP_APK" | sed -n "s/^native-code: //p")
[ -z "$apk_abis" ] || [[ "$apk_abis" == *"'$dev_abi'"* ]] || die "the APK is built for $apk_abis, the device is $dev_abi: build again without --no-build."

# ---- 3. Device state ----------------------------------------------------------------------------------------------------
say "Checking $serial"
[ "$(A get-state 2>/dev/null)" = device ] || die "$serial is not connected."
A shell input keyevent KEYCODE_WAKEUP || true
if A shell dumpsys window | grep -qE 'mDreamingLockscreen=true|isKeyguardShowing=true|mShowingLockscreen=true'; then die "the screen is locked: unlock it and run again."; fi
# Fail closed: if the real PenLab is resumed in any window (desktop windowing can show several), someone may be writing.
resumed=$(A shell dumpsys activity activities | grep -E 'ResumedActivity|mResumedActivity|ResumedActivities' || true)
if grep -q " $REAL_PKG/" <<<"$resumed" && [ $force = 0 ]; then
  die "PenLab ($REAL_PKG) is open on $serial: someone may be writing. Close it (Home) and run again (or --force)."
fi

# ---- 4. Settings, restored by the trap ----------------------------------------------------------------------------------
stay_before=$(A shell settings get global stay_on_while_plugged_in | tr -d '\r')
cleanup() {
  set +e
  [ -n "${stay_before:-}" ] && A shell settings put global stay_on_while_plugged_in "$stay_before" >/dev/null
  if [ $keep = 0 ]; then
    A shell pm list packages "$QA_TEST_PKG" | grep -qx "package:$QA_TEST_PKG" && A uninstall "$QA_TEST_PKG" >/dev/null
    A shell pm list packages "$QA_PKG" | grep -qx "package:$QA_PKG" && A uninstall "$QA_PKG" >/dev/null
  fi
  echo "Restored stay_on_while_plugged_in=$stay_before$( [ $keep = 0 ] && echo "; uninstalled the .qa copy")."
}
trap cleanup EXIT
A shell settings put global stay_on_while_plugged_in 7

# ---- 5. Install -------------------------------------------------------------------------------------------------------------
say "Installing the .qa copy (never touches $REAL_PKG)"
for p in "$QA_TEST_PKG" "$QA_PKG"; do
  A shell pm list packages "$p" | grep -qx "package:$p" && A uninstall "$p" >/dev/null || true
done
A install -r -t "$(host_path "$APP_APK")" >/dev/null
A install -r -t "$(host_path "$TEST_APK")" >/dev/null
A shell rm -rf "$DEVICE_OUT"
t_installed=$(date +%s)

# ---- 6/7. Run -------------------------------------------------------------------------------------------------------------------
extra=(); [ $handwriting = 1 ] && extra+=(-e qaHandwriting 1)
# An emulator draws in software: waits may take 4x longer, and frame times are recorded but not judged.
[[ "$serial" == emulator-* ]] && extra+=(-e qaSlow 4 -e qaPerfRecordOnly 1)
raws=()
if [ -n "$only_class" ]; then IFS=, read -ra classes <<<"$only_class"; classes=("${classes[@]##*.}"); else mapfile -t classes < <(test_classes); fi
for c in "${classes[@]}"; do
  printf '  %-24s' "$c"
  A shell am instrument -w -r -e class "dev.penlab.app.qa.$c" "${extra[@]}" "$RUNNER" > "$out/run-$c.txt" 2>&1 || true
  raws+=("$out/run-$c.txt")
  echo "$(grep -c 'INSTRUMENTATION_STATUS_CODE: 0' "$out/run-$c.txt") passed, $(grep -cE 'INSTRUMENTATION_STATUS_CODE: -[12]' "$out/run-$c.txt") failed$(grep -q 'Process crashed' "$out/run-$c.txt" && echo ', CRASHED')"
done
if [ -z "$only_class" ]; then
  say "Run 2: write, then force-stop the copy"
  A shell am instrument -w -r -e class dev.penlab.app.qa.ForceStopTest#writeThenForceStop -e qaPhase forcestop-write -e qaWipe 0 "${extra[@]}" "$RUNNER" > "$out/run2-forcestop-write.txt" 2>&1 || true
  sleep 1
  say "Run 3: start again and check the ink"
  A shell am instrument -w -r -e class dev.penlab.app.qa.ForceStopTest#verifyAfterForceStop -e qaPhase forcestop-verify -e qaWipe 0 "${extra[@]}" "$RUNNER" > "$out/run3-forcestop-verify.txt" 2>&1 || true
  raws+=("$out/run2-forcestop-write.txt" "$out/run3-forcestop-verify.txt")
fi
t_ran=$(date +%s)

# ---- 8. Evidence -----------------------------------------------------------------------------------------------------------------
say "Pulling evidence"
mkdir -p "$out/device"
A pull "$DEVICE_OUT/." "$(host_path "$out/device")" >/dev/null || echo "(nothing to pull)"
A logcat -d -b crash 2>/dev/null | grep -F -e "$QA_PKG" -A40 > "$out/crash.txt" || true
{
  echo "date=$(date '+%Y-%m-%d %H:%M')"
  echo "device=$(A shell getprop ro.product.model | tr -d '\r') ($serial)"
  echo "android=$(A shell getprop ro.build.version.release | tr -d '\r')"
  echo "build=$(A shell dumpsys package "$QA_PKG" | sed -n 's/.*versionName=//p' | head -1 | tr -d '\r') (debug, $QA_PKG)"
  echo "serial=$serial"
  echo "total=$(( $(date +%s) - t_start )) s (build $((t_built - t_start)) s, install $((t_installed - t_built)) s, tests $((t_ran - t_installed)) s)"
} > "$out/meta.txt"

# ---- 8b. Tool demos A/B: the performance test with "Tool demos on hover" ON, then OFF ------------------------------------------
if [ $tool_demos_ab = 1 ]; then
  for m in on off; do
    say "Tool demos $m: performance test, events through the activity"
    A shell rm -rf "$DEVICE_OUT"
    A shell am instrument -w -r -e class dev.penlab.app.qa.PerfTest#writeAndPanFrameTimes -e qaToolDemos "$m" "${extra[@]}" "$RUNNER" > "$out/run-tool-demos-$m.txt" 2>&1 || true
    mkdir -p "$out/tool-demos-$m"
    A pull "$DEVICE_OUT/." "$(host_path "$out/tool-demos-$m")" >/dev/null || echo "(nothing to pull for $m)"
  done
fi

# ---- 9. Report ---------------------------------------------------------------------------------------------------------------------
set +e
write_report "$out/device" "$out/qa-report.md" "${raws[@]}"
status=$?
[ $tool_demos_ab = 1 ] && compare_tool_demos "$out" >> "$out/qa-report.md" && tail -n 4 "$out/qa-report.md"
set -e
echo "Report: $out/qa-report.md"
exit $status
}
