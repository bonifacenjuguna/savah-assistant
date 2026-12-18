#!/usr/bin/env bash
# Savah quality gate. The one command that runs every check and prints one pass/fail table.
#   ./scripts/quality.sh               full gate: unit tests, Android Lint, every Python check, script syntax
#   ./scripts/quality.sh --fast        same without Android Lint
#   ./scripts/quality.sh --device      full gate, then build, install on the phone, verify privileges, print the smoke test
#   ./scripts/quality.sh --list        show what would run, run nothing
#   ./scripts/quality.sh --self-test   prove the gate works: adds a broken Kotlin file, expects FAIL, removes it
#   ./scripts/quality.sh --no-gradle   only the Python and script checks (for a machine without the Android SDK)
# New Python checks are picked up by themselves: any folder tools/<name>-checks/ that contains run_checks.py.
cd "$(dirname "$0")/.." || exit 2
GRADLE=./gradlew
FAST=0; DEVICE=0; LIST=0; SELF=0; NOGRADLE=0
for a in "$@"; do
  case "$a" in
    --fast) FAST=1 ;; --device) DEVICE=1 ;; --list) LIST=1 ;; --self-test) SELF=1 ;; --no-gradle) NOGRADLE=1 ;;
    -h|--help) sed -n '2,9p' "$0"; exit 0 ;;
    *) echo "Unknown option: $a"; exit 2 ;;
  esac
done

PY=$(command -v python3 || command -v python)
CHECKS=()
for d in tools/*-checks; do [ -f "$d/run_checks.py" ] && CHECKS+=("$d"); done

if [ $LIST -eq 1 ]; then
  echo "Gates that would run:"
  if [ $NOGRADLE -eq 0 ]; then echo "  Unit tests (JUnit)"; [ $FAST -eq 0 ] && echo "  Android Lint"; fi
  for d in "${CHECKS[@]}"; do echo "  Check: $(basename "$d")$([ -z "$PY" ] && echo '   (skipped: Python not found)')"; done
  echo "  Script syntax: every scripts/*.sh"
  [ $DEVICE -eq 1 ] && printf '  Device: build debug APK\n  Device: install on the phone\n  Device: privilege verify (setup_adb --verify-only)\n  Then: the smoke test list (docs/SMOKE_TEST.md)\n'
  exit 0
fi

if [ $SELF -eq 1 ]; then
  PROBE=app/src/main/java/savah/assistant/core/ZzGateProbe.kt
  printf 'package savah.assistant.core\nval gateProbe: Int = "this is not an int"\n' > "$PROBE"
  $GRADLE -q compileDebugKotlin; CODE=$?
  rm -f "$PROBE"; echo
  if [ $CODE -ne 0 ]; then echo "SELF-TEST PASSED: the gate failed on a deliberately bad line, as it should. Probe file removed."; exit 0
  else echo "SELF-TEST FAILED: the gate accepted a bad line."; exit 1; fi
fi

ROWS=(); BAD=0
gate() {
  local name="$1"; shift
  echo; echo "=== $name ==="
  local start=$SECONDS
  if "$@"; then ROWS+=("PASS  ${name}  ($((SECONDS-start))s)"); else ROWS+=("FAIL  ${name}  ($((SECONDS-start))s)"); BAD=$((BAD+1)); fi
}
syntax_sh() { local bad=0; for f in scripts/*.sh; do if bash -n "$f"; then echo "ok  $(basename "$f")"; else bad=1; fi; done; return $bad; }

if [ $NOGRADLE -eq 0 ]; then
  gate "Unit tests (JUnit)" $GRADLE -q testDebugUnitTest
  [ $FAST -eq 0 ] && gate "Android Lint" $GRADLE -q lintDebug
fi
if [ -n "$PY" ]; then
  for d in "${CHECKS[@]}"; do gate "Check: $(basename "$d")" "$PY" "$d/run_checks.py"; done
else echo; echo "python3 not found: the Python checks are skipped. Run ./scripts/setup_python_checks.sh"; fi
gate "Script syntax: every scripts/*.sh" syntax_sh

if [ $DEVICE -eq 1 ]; then
  gate "Device: build debug APK" $GRADLE -q assembleDebug
  gate "Device: install on the phone" adb install -r app/build/outputs/apk/debug/app-debug.apk
  gate "Device: privilege verify (setup_adb --verify-only)" bash scripts/setup_adb.sh --verify-only
fi

echo; echo "================ QUALITY REPORT ================"
printf '%s\n' "${ROWS[@]}"
[ $BAD -eq 0 ] && echo "ALL GATES PASSED" || echo "$BAD GATE(S) FAILED"
if [ $DEVICE -eq 1 ]; then echo; echo "NOW DO THE SMOKE TEST ON THE PHONE (3 minutes):"; cat docs/SMOKE_TEST.md; fi
[ $BAD -eq 0 ] && exit 0 || exit 1
