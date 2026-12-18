#!/usr/bin/env bash
# Savah: make sure Python and its packages are there, then run the 3 reference checks.
#   ./scripts/setup_python_checks.sh               install what is missing, then run the checks
#   ./scripts/setup_python_checks.sh --skip-checks only install
# Whatever is already installed is skipped. Python itself must be installed with your package manager
# (macOS: brew install python, Debian/Ubuntu: sudo apt install python3 python3-pip).
cd "$(dirname "$0")/.." || exit 2
PY=$(command -v python3 || command -v python)
if [ -z "$PY" ] || ! "$PY" -c 'import sys; sys.exit(0 if sys.version_info >= (3, 9) else 1)' 2>/dev/null; then
  echo "[FAIL] Python 3.9 or newer was not found. Install it with your package manager, then run this again."; exit 2
fi
echo "[SKIP] Python already installed: $("$PY" --version 2>&1)"

FAILED=0
ensure() {  # label, pip name, test code
  if "$PY" -c "$3" >/dev/null 2>&1; then echo "[SKIP] $1 already installed"; return; fi
  echo "[....] Installing $1..."
  "$PY" -m pip install --disable-pip-version-check "$2" || "$PY" -m pip install --user --disable-pip-version-check "$2"
  if "$PY" -c "$3" >/dev/null 2>&1; then echo "[ OK ] $1 installed"; else echo "[FAIL] $1 could not be installed"; FAILED=$((FAILED+1)); fi
}
ensure "cryptography" cryptography "import cryptography"
ensure "tzdata (time zones)" tzdata "from zoneinfo import ZoneInfo; ZoneInfo('Africa/Nairobi')"
[ $FAILED -gt 0 ] && exit 1
[ "$1" = "--skip-checks" ] && { echo "Setup done."; exit 0; }

echo; echo "RUNNING THE REFERENCE CHECKS"
BAD=0
for t in backup-checks schedule-checks notif-checks; do
  echo; echo "=== $t ==="
  if "$PY" "tools/$t/run_checks.py"; then echo "[ OK ] $t"; else echo "[FAIL] $t"; BAD=$((BAD+1)); fi
done
echo; [ $BAD -eq 0 ] && { echo "ALL REFERENCE CHECKS PASSED"; exit 0; }
echo "$BAD CHECK(S) FAILED."; exit 1
