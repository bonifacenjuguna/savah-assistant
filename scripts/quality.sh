#!/usr/bin/env bash
# Savah quality gate (roadmap Step 0.2). One command, one pass/fail table.
#   ./scripts/quality.sh              unit tests, Android Lint, reference checks, script syntax
#   ./scripts/quality.sh --self-test  prove the gate works: adds a broken Kotlin file, expects FAIL, removes it
#   ./scripts/quality.sh --fast       skip Android Lint
# detekt and ktlint are not part of this gate yet: see ROADMAP.md, Step 0.2.
cd "$(dirname "$0")/.." || exit 2
GRADLE=./gradlew
ROWS=(); BAD=0

gate() {
  local name="$1"; shift
  echo; echo "=== $name ==="
  local start=$SECONDS
  if "$@"; then ROWS+=("PASS  ${name}  ($((SECONDS-start))s)"); else ROWS+=("FAIL  ${name}  ($((SECONDS-start))s)"); BAD=$((BAD+1)); fi
}

if [ "$1" = "--self-test" ]; then
  PROBE=app/src/main/java/savah/assistant/core/ZzGateProbe.kt
  printf 'package savah.assistant.core\nval gateProbe: Int = "this is not an int"\n' > "$PROBE"
  $GRADLE -q compileDebugKotlin; CODE=$?
  rm -f "$PROBE"
  echo
  if [ $CODE -ne 0 ]; then echo "SELF-TEST PASSED: the gate failed on a deliberately bad line, as it should. Probe file removed."; exit 0
  else echo "SELF-TEST FAILED: the gate accepted a bad line."; exit 1; fi
fi

gate "Unit tests (JUnit)" $GRADLE -q testDebugUnitTest
[ "$1" = "--fast" ] || gate "Android Lint" $GRADLE -q lintDebug
if command -v python3 >/dev/null; then
  for t in backup-checks schedule-checks notif-checks; do gate "Reference check: $t" python3 "tools/$t/run_checks.py"; done
else echo; echo "python3 not found: reference checks skipped."; fi
gate "Script syntax: setup_adb.sh" bash -n scripts/setup_adb.sh

echo; echo "================ QUALITY REPORT ================"
printf '%s\n' "${ROWS[@]}"
[ $BAD -eq 0 ] && { echo "ALL GATES PASSED"; exit 0; }
echo "$BAD GATE(S) FAILED"; exit 1
