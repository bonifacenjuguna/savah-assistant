#!/usr/bin/env bash
# Savah ADB setup: grants the permissions Android does not offer in a dialog, and reports each result.
# Safe to run repeatedly. Usage:
#   ./setup_adb.sh                       # grants
#   ./setup_adb.sh --enable-accessibility  # also switch the Savah Accessibility Service on
# With several devices connected:  ADB_SERIAL=<serial> ./setup_adb.sh

PKG="savah.assistant"
LISTENER="$PKG/savah.assistant.notifrules.SavahNotificationListener"
A11Y="$PKG/savah.assistant.accessibility.SavahAccessibilityService"

ADB=(adb)
[ -n "$ADB_SERIAL" ] && ADB=(adb -s "$ADB_SERIAL")
OK=0; FAIL=0

run() {
  local desc="$1"; shift
  local out code
  out=$("${ADB[@]}" shell "$@" 2>&1); code=$?
  if [ $code -eq 0 ] && ! echo "$out" | grep -qiE "exception|error|unknown|not found|denied|failed|not allowed|has not requested"; then
    echo "[ OK ] $desc"; OK=$((OK+1))
  else
    echo "[FAIL] $desc"; echo "       -> ${out:-exit code $code}"; FAIL=$((FAIL+1))
  fi
}

command -v adb >/dev/null || { echo "adb not found in PATH"; exit 2; }
DEVICES=$("${ADB[@]}" devices | awk 'NR>1 && $2=="device"{print $1}')
COUNT=$(echo "$DEVICES" | grep -c .)
[ "$COUNT" -eq 0 ] && { echo "No authorized device found. Check USB or wireless debugging."; exit 2; }
if [ "$COUNT" -gt 1 ] && [ -z "$ADB_SERIAL" ]; then echo "Several devices found. Set ADB_SERIAL to one of:"; echo "$DEVICES"; exit 2; fi
"${ADB[@]}" shell pm list packages "$PKG" | tr -d '\r' | grep -qx "package:$PKG" || { echo "$PKG is not installed. Install the app first, then run this script."; exit 2; }

echo "Android version: $("${ADB[@]}" shell getprop ro.build.version.release | tr -d '\r')"
echo "Granting permissions for $PKG ..."
run "WRITE_SECURE_SETTINGS"           pm grant $PKG android.permission.WRITE_SECURE_SETTINGS
run "READ_LOGS"                       pm grant $PKG android.permission.READ_LOGS
run "DUMP"                            pm grant $PKG android.permission.DUMP
run "POST_NOTIFICATIONS"              pm grant $PKG android.permission.POST_NOTIFICATIONS
run "Usage stats access"              appops set $PKG GET_USAGE_STATS allow
run "Draw over other apps"            appops set $PKG SYSTEM_ALERT_WINDOW allow
run "Exact alarms"                    appops set $PKG SCHEDULE_EXACT_ALARM allow
run "Restricted settings"             appops set $PKG ACCESS_RESTRICTED_SETTINGS allow
run "Notification listener"           cmd notification allow_listener "$LISTENER"
run "Battery optimisation whitelist"  dumpsys deviceidle whitelist +$PKG

if [ "$1" = "--enable-accessibility" ]; then
  CUR=$("${ADB[@]}" shell settings get secure enabled_accessibility_services | tr -d '\r')
  if [ -z "$CUR" ] || [ "$CUR" = "null" ]; then NEW="$A11Y"
  elif echo ":$CUR:" | grep -q ":$A11Y:"; then NEW="$CUR"
  else NEW="$CUR:$A11Y"; fi
  run "Enable Accessibility Service"  settings put secure enabled_accessibility_services "$NEW"
  run "Accessibility master switch"   settings put secure accessibility_enabled 1
fi

echo; echo "Done: $OK ok, $FAIL failed."
echo "Some failures are normal on older Android versions (POST_NOTIFICATIONS and ACCESS_RESTRICTED_SETTINGS need Android 13+)."
[ $FAIL -eq 0 ] || exit 1
