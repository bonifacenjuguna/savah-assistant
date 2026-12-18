#!/usr/bin/env bash
# Savah ADB setup (macOS, Linux, Git Bash).
# Grants the permissions Android does not offer in a dialog, then READS EACH ONE BACK from the phone and reports
# what is really granted. Safe to run again and again.
#
#   ./scripts/setup_adb.sh                          grant and verify
#   ./scripts/setup_adb.sh --enable-accessibility   also switch the Savah Accessibility Service on
#   ./scripts/setup_adb.sh --verify-only            change nothing, only report (use after revoking one)
#   ./scripts/setup_adb.sh --serial <serial>        when several devices are connected (or: ADB_SERIAL=<serial>)
#
# Exit code: 0 all good, 1 something failed or is not granted, 2 setup problem (no adb, no device, app not installed).

PKG="savah.assistant"
LISTENER="$PKG/savah.assistant.notifrules.SavahNotificationListener"
A11Y="$PKG/savah.assistant.accessibility.SavahAccessibilityService"
LISTENER_RE='savah\.assistant/(savah\.assistant)?\.notifrules\.SavahNotificationListener'
A11Y_RE='savah\.assistant/(savah\.assistant)?\.accessibility\.SavahAccessibilityService'

ENABLE_A11Y=0; VERIFY_ONLY=0; SERIAL="${ADB_SERIAL:-}"
while [ $# -gt 0 ]; do
  case "$1" in
    --enable-accessibility) ENABLE_A11Y=1 ;;
    --verify-only) VERIFY_ONLY=1 ;;
    --serial) shift; SERIAL="$1" ;;
    -h|--help) sed -n '2,12p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1"; exit 2 ;;
  esac
  shift
done

ADB=(adb); [ -n "$SERIAL" ] && ADB=(adb -s "$SERIAL")
OK=0; FAIL=0; SKIP=0; VOK=0; VFAIL=0; VINFO=0

sh_() { "${ADB[@]}" shell "$@" 2>&1 | tr -d '\r'; }

# Older adb versions return exit code 0 even when the command failed, so the text is checked too.
FAIL_RE='has not requested permission|not a changeable permission|operation not allowed|unknown operation|unknown permission|securityexception|^[[:space:]]*exception|^[[:space:]]*error([^a-z]|$)'

run() {
  local desc="$1"; shift
  local out code
  out=$("${ADB[@]}" shell "$@" 2>&1 | tr -d '\r'; exit "${PIPESTATUS[0]}"); code=$?
  if [ $code -eq 0 ] && ! echo "$out" | grep -qiE "$FAIL_RE"; then
    echo "[ OK ] $desc"; OK=$((OK+1))
  else
    echo "[FAIL] $desc"; echo "       -> ${out:-exit code $code}"; FAIL=$((FAIL+1))
  fi
}
check_ok()   { echo "[ OK ] $1"; VOK=$((VOK+1)); }
check_fail() { echo "[FAIL] $1"; [ -n "$2" ] && echo "       -> $2"; VFAIL=$((VFAIL+1)); }
check_info() { echo "[INFO] $1"; VINFO=$((VINFO+1)); }

# ---- 1. adb and device ----
command -v adb >/dev/null || { echo "adb not found in PATH"; exit 2; }
DEVICES=$("${ADB[@]}" devices | tr -d '\r' | awk 'NR>1 && $2=="device"{print $1}')
COUNT=$(printf '%s\n' "$DEVICES" | grep -c .)
[ "$COUNT" -eq 0 ] && { echo "No authorized device found. Check USB or wireless debugging, and accept the prompt on the phone."; exit 2; }
if [ "$COUNT" -gt 1 ] && [ -z "$SERIAL" ]; then echo "Several devices found. Use --serial with one of:"; echo "$DEVICES"; exit 2; fi
if [ -n "$SERIAL" ] && ! printf '%s\n' "$DEVICES" | grep -qx "$SERIAL"; then echo "Device not found or not authorized: $SERIAL"; exit 2; fi

VERSION=$(sh_ getprop ro.build.version.release)
SDK=$(sh_ getprop ro.build.version.sdk); case "$SDK" in ''|*[!0-9]*) SDK=0 ;; esac
echo; echo "SAVAH ANDROID PRIVILEGE SETUP"; echo "Android: $VERSION (API $SDK)"
[ $VERIFY_ONLY -eq 1 ] && echo "Mode:    verify only (nothing is changed)"
echo

# ---- 2. app installed? ----
sh_ pm path "$PKG" | grep -q '^package:' || { echo "$PKG is not installed. Install the app first (Android Studio Run, or adb install), then run this script."; exit 2; }
echo "[ OK ] Savah installed"

DUMP=$(sh_ dumpsys package "$PKG")
REQUESTED=$(printf '%s\n' "$DUMP" | awk '
  /^[[:space:]]*requested permissions:[[:space:]]*$/ {f=1; next}
  f && /^[[:space:]]+[A-Za-z0-9_.]+\.permission\.[A-Z0-9_]+[[:space:]]*$/ {gsub(/[[:space:]]/,""); print; next}
  f {f=0}' | sort -u)
DANGEROUS=$(sh_ pm list permissions -g -d | grep -o 'permission:[A-Za-z0-9_.]*' | sed 's/permission://')
has_line() { printf '%s\n' "$1" | grep -qx "$2"; }

# ---- 3-7. grant ----
if [ $VERIFY_ONLY -eq 0 ]; then
  echo; echo "[3] RUNTIME PERMISSIONS"
  [ -z "$REQUESTED" ] && { echo "[SKIP] Could not read the requested permissions from the phone"; SKIP=$((SKIP+1)); }
  for p in $REQUESTED; do
    has_line "$DANGEROUS" "$p" && run "Grant $p" pm grant "$PKG" "$p"
  done
  for p in android.permission.WRITE_SECURE_SETTINGS android.permission.READ_LOGS android.permission.DUMP; do
    if has_line "$REQUESTED" "$p"; then run "Grant $p" pm grant "$PKG" "$p"
    else echo "[FAIL] Grant $p"; echo "       -> The installed app does not declare it. Rebuild and reinstall the app."; FAIL=$((FAIL+1)); fi
  done

  echo; echo "[4] SPECIAL ACCESS AND APP OPS"
  run "Modify system settings"               appops set "$PKG" WRITE_SETTINGS allow
  run "Display over other apps"              appops set "$PKG" SYSTEM_ALERT_WINDOW allow
  run "Usage statistics"                     appops set "$PKG" GET_USAGE_STATS allow
  run "Schedule exact alarms"                appops set "$PKG" SCHEDULE_EXACT_ALARM allow
  run "Restricted settings (Android 13+)"    appops set "$PKG" ACCESS_RESTRICTED_SETTINGS allow
  run "Manage external storage"              appops set "$PKG" MANAGE_EXTERNAL_STORAGE allow
  run "Background execution"                 appops set "$PKG" RUN_IN_BACKGROUND allow
  run "Unrestricted background execution"    appops set "$PKG" RUN_ANY_IN_BACKGROUND allow

  echo; echo "[5] NOTIFICATION ACCESS"
  run "Notification listener" cmd notification allow_listener "$LISTENER"

  echo; echo "[6] BATTERY AND BACKGROUND"
  run "Battery optimisation whitelist" dumpsys deviceidle whitelist "+$PKG"

  echo; echo "[7] ACCESSIBILITY"
  if [ $ENABLE_A11Y -eq 1 ]; then
    CUR=$(sh_ settings get secure enabled_accessibility_services)
    if [ -z "$CUR" ] || [ "$CUR" = "null" ]; then NEW="$A11Y"
    elif echo "$CUR" | grep -qE "$A11Y_RE"; then NEW="$CUR"
    else NEW="$CUR:$A11Y"; fi
    run "Enable Savah Accessibility Service" settings put secure enabled_accessibility_services "$NEW"
    run "Accessibility master switch"        settings put secure accessibility_enabled 1
  else
    echo "[SKIP] Accessibility not requested (add --enable-accessibility)"; SKIP=$((SKIP+1))
  fi
fi

# ---- 8. device administration (information only) ----
echo; echo "[8] DEVICE ADMINISTRATION"
POLICY=$(sh_ dumpsys device_policy)
if printf '%s\n' "$POLICY" | tr '\n' ' ' | grep -qE "Device Owner:.{0,400}ComponentInfo\{$PKG/"; then check_ok "Savah is the Device Owner"
else check_info "Savah is not Device Owner (optional, roadmap Step 3.4)"; fi

# ---- 9. verify: read every grant back from the phone ----
echo; echo "[9] VERIFY (read back from the phone)"
DUMP=$(sh_ dumpsys package "$PKG")
MUST="android.permission.WRITE_SECURE_SETTINGS android.permission.READ_LOGS android.permission.DUMP"
for p in $REQUESTED; do
  has_line "$DANGEROUS" "$p" && ! echo " $MUST " | grep -q " $p " && MUST="$MUST $p"
done
for p in $MUST; do
  if printf '%s\n' "$DUMP" | grep -q "$p: granted=true"; then check_ok "$p"
  else check_fail "$p" "not granted. Fix: adb shell pm grant $PKG $p"; fi
done

REQ_OPS="GET_USAGE_STATS SYSTEM_ALERT_WINDOW"; [ "$SDK" -ge 31 ] && REQ_OPS="$REQ_OPS SCHEDULE_EXACT_ALARM"
INFO_OPS="WRITE_SETTINGS ACCESS_RESTRICTED_SETTINGS MANAGE_EXTERNAL_STORAGE RUN_IN_BACKGROUND RUN_ANY_IN_BACKGROUND"
for op in $REQ_OPS $INFO_OPS; do
  OUT=$(sh_ appops get "$PKG" "$op")
  if echo "$OUT" | grep -qiE ":[[:space:]]*allow"; then check_ok "appop $op"
  elif echo " $REQ_OPS " | grep -q " $op "; then check_fail "appop $op" "not allowed. Fix: adb shell appops set $PKG $op allow"
  else check_info "appop $op is not 'allow' (not required)"; fi
done

if sh_ settings get secure enabled_notification_listeners | grep -qE "$LISTENER_RE"; then check_ok "Notification listener is enabled"
else check_fail "Notification listener is not enabled" "Fix: adb shell cmd notification allow_listener $LISTENER"; fi

if sh_ dumpsys deviceidle whitelist | grep -q ",$PKG,"; then check_ok "Battery optimisation: Savah is whitelisted"
else check_fail "Battery optimisation: Savah is not whitelisted" "Fix: adb shell dumpsys deviceidle whitelist +$PKG"; fi

SVC=$(sh_ settings get secure enabled_accessibility_services); MASTER=$(sh_ settings get secure accessibility_enabled)
if echo "$SVC" | grep -qE "$A11Y_RE" && [ "$MASTER" = "1" ]; then check_ok "Accessibility Service is enabled"
elif [ $ENABLE_A11Y -eq 1 ]; then check_fail "Accessibility Service is not enabled" "Enabled list: $SVC   master switch: $MASTER"
else check_info "Accessibility Service is not enabled (run with --enable-accessibility)"; fi

echo; echo "Declared by the app ($(printf '%s\n' "$REQUESTED" | grep -c .)):"
for p in $REQUESTED; do
  if printf '%s\n' "$DUMP" | grep -q "$p: granted=true"; then S="granted=true"
  elif printf '%s\n' "$DUMP" | grep -q "$p: granted=false"; then S="granted=false"
  else S="not listed"; fi
  echo "  $p  ($S)"
done

echo; echo "========================================"; echo " SAVAH PRIVILEGE SETUP COMPLETE"; echo "========================================"
echo "Actions:  $OK ok, $FAIL failed, $SKIP skipped"
echo "Verified: $VOK ok, $VFAIL failed, $VINFO info"
echo
echo "Notes:"
echo "- Only permissions the app declares can be granted. Rebuild and reinstall if one is missing."
echo "- Device Owner needs a phone with no accounts (roadmap Step 3.4). It is optional."
echo "- Open Savah > Menu > Privilege Status to see the same result inside the app."
echo "========================================"
[ $FAIL -eq 0 ] && [ $VFAIL -eq 0 ] || exit 1
exit 0
