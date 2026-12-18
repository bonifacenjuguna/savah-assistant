# ============================================================
# SAVAH - ANDROID PRIVILEGE SETUP (Windows PowerShell 5.1 or 7)
# Package: savah.assistant
#
# Grants the permissions Android does not offer in a dialog, then READS EACH ONE BACK from the phone
# and reports what is really granted. Safe to run again and again.
#
#   .\scripts\setup_adb.ps1                          grant and verify
#   .\scripts\setup_adb.ps1 -EnableAccessibility     also switch the Savah Accessibility Service on
#   .\scripts\setup_adb.ps1 -VerifyOnly              change nothing, only report (use after revoking one)
#   .\scripts\setup_adb.ps1 -Serial <serial>         when several devices are connected
#
# If PowerShell refuses to run the file:   Set-ExecutionPolicy -Scope Process Bypass
# Exit code: 0 all good, 1 something failed or is not granted, 2 setup problem (no adb, no device, app not installed).
# Keep this file ASCII only: Windows PowerShell 5.1 reads files without a BOM as ANSI.
# ============================================================

param(
    [switch]$EnableAccessibility,
    [switch]$VerifyOnly,
    [string]$Serial
)

$ErrorActionPreference = "Continue"

$Pkg      = "savah.assistant"
$Listener = "$Pkg/savah.assistant.notifrules.SavahNotificationListener"
$A11y     = "$Pkg/savah.assistant.accessibility.SavahAccessibilityService"

# Android may store a component in its short form (savah.assistant/.notifrules.X), so match both.
$ListenerPattern = 'savah\.assistant/(savah\.assistant)?\.notifrules\.SavahNotificationListener'
$A11yPattern     = 'savah\.assistant/(savah\.assistant)?\.accessibility\.SavahAccessibilityService'

$script:Ok = 0; $script:Fail = 0; $script:Skipped = 0     # actions
$script:VOk = 0; $script:VFail = 0; $script:VInfo = 0     # read-back checks

function Result($Status, $Description, $Details = "") {
    switch ($Status) {
        "OK"   { Write-Host "[ OK ] $Description" -ForegroundColor Green;  $script:Ok++ }
        "FAIL" { Write-Host "[FAIL] $Description" -ForegroundColor Red;    if ($Details) { Write-Host "       -> $Details" }; $script:Fail++ }
        "SKIP" { Write-Host "[SKIP] $Description" -ForegroundColor Yellow; $script:Skipped++ }
    }
}

function Check($Status, $Description, $Details = "") {
    switch ($Status) {
        "OK"   { Write-Host "[ OK ] $Description" -ForegroundColor Green;  $script:VOk++ }
        "FAIL" { Write-Host "[FAIL] $Description" -ForegroundColor Red;    if ($Details) { Write-Host "       -> $Details" }; $script:VFail++ }
        "INFO" { Write-Host "[INFO] $Description" -ForegroundColor Yellow; $script:VInfo++ }
    }
}

function Invoke-Adb([string[]]$Arguments) {
    $output = & adb @AdbArgs @Arguments 2>&1
    $code = $LASTEXITCODE
    return @{ Out = (($output | Out-String).Trim()); Code = $code }
}

# Older adb versions return exit code 0 even when the command failed, so the text is checked too.
$FailText = '(?im)(has not requested permission|not a changeable permission|operation not allowed|unknown operation|unknown permission|securityexception|^\s*exception|^\s*error\b)'

function Run-Shell([string]$Description, [string[]]$Arguments) {
    $r = Invoke-Adb (@("shell") + $Arguments)
    if ($r.Code -eq 0 -and $r.Out -notmatch $FailText) { Result "OK" $Description }
    else { Result "FAIL" $Description $(if ($r.Out) { $r.Out } else { "exit code $($r.Code)" }) }
}

# ------------------------------------------------------------
# 1. ADB AND DEVICE
# ------------------------------------------------------------
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    Write-Host "adb not found in PATH. Open PowerShell in your platform-tools folder or add it to PATH." -ForegroundColor Red
    exit 2
}

$AdbArgs = @()
if ($Serial) { $AdbArgs = @("-s", $Serial) }

$devices = @(
    (& adb devices) | Select-Object -Skip 1 |
    Where-Object { $_ -match "\sdevice$" } |
    ForEach-Object { ($_ -split "\s+")[0] }
)
if ($devices.Count -eq 0) { Write-Host "No authorized device found. Check USB or wireless debugging, and accept the prompt on the phone." -ForegroundColor Red; exit 2 }
if ($devices.Count -gt 1 -and -not $Serial) {
    Write-Host "Several devices found. Re-run with -Serial <one of>:"
    $devices | ForEach-Object { Write-Host "  $_" }
    exit 2
}
if ($Serial -and ($devices -notcontains $Serial)) { Write-Host "Device not found or not authorized: $Serial" -ForegroundColor Red; exit 2 }

$version = (Invoke-Adb @("shell", "getprop", "ro.build.version.release")).Out
$sdkText = (Invoke-Adb @("shell", "getprop", "ro.build.version.sdk")).Out
$sdk = 0; [void][int]::TryParse($sdkText, [ref]$sdk)

Write-Host ""
Write-Host "SAVAH ANDROID PRIVILEGE SETUP" -ForegroundColor Cyan
Write-Host "Android: $version (API $sdk)"
Write-Host "Device:  $($devices -join ', ')"
if ($VerifyOnly) { Write-Host "Mode:    verify only (nothing is changed)" -ForegroundColor Yellow }
Write-Host ""

# ------------------------------------------------------------
# 2. APP INSTALLED?
# ------------------------------------------------------------
$pm = Invoke-Adb @("shell", "pm", "path", $Pkg)
if ($pm.Code -ne 0 -or -not $pm.Out) {
    Write-Host "$Pkg is not installed. Install the app first (Android Studio Run, or adb install), then run this script." -ForegroundColor Red
    exit 2
}
Result "OK" "Savah installed"

# What the app really declares (merged manifest). Only these can be granted.
$dump = (Invoke-Adb @("shell", "dumpsys", "package", $Pkg)).Out
$requested = @()
$section = $dump -split "(?m)^\s*requested permissions:\s*$" | Select-Object -Skip 1 -First 1
if ($section) {
    $requested = @(
        [regex]::Matches($section, '(?m)^\s+([A-Za-z0-9_.]+\.permission\.[A-Z0-9_]+)\s*$') |
        ForEach-Object { $_.Groups[1].Value }
    ) | Select-Object -Unique
}
$dangerousOut = (Invoke-Adb @("shell", "pm", "list", "permissions", "-g", "-d")).Out
$dangerous = @([regex]::Matches($dangerousOut, 'permission:([A-Za-z0-9_.]+)') | ForEach-Object { $_.Groups[1].Value })

# ------------------------------------------------------------
# 3-7. GRANT
# ------------------------------------------------------------
if (-not $VerifyOnly) {
    Write-Host "`n[3] RUNTIME PERMISSIONS" -ForegroundColor Cyan
    if (-not $requested) { Result "SKIP" "Could not read the requested permissions from the phone" }
    foreach ($p in $requested) {
        if ($dangerous -contains $p) { Run-Shell "Grant $p" @("pm", "grant", $Pkg, $p) }
    }
    foreach ($p in @("android.permission.WRITE_SECURE_SETTINGS", "android.permission.READ_LOGS", "android.permission.DUMP")) {
        if ($requested -contains $p) { Run-Shell "Grant $p" @("pm", "grant", $Pkg, $p) }
        else { Result "FAIL" "Grant $p" "The installed app does not declare it. Rebuild and reinstall the app." }
    }

    Write-Host "`n[4] SPECIAL ACCESS AND APP OPS" -ForegroundColor Cyan
    $appOps = @(
        @("WRITE_SETTINGS", "Modify system settings"),
        @("SYSTEM_ALERT_WINDOW", "Display over other apps"),
        @("GET_USAGE_STATS", "Usage statistics"),
        @("SCHEDULE_EXACT_ALARM", "Schedule exact alarms"),
        @("ACCESS_RESTRICTED_SETTINGS", "Restricted settings (Android 13+)"),
        @("MANAGE_EXTERNAL_STORAGE", "Manage external storage"),
        @("RUN_IN_BACKGROUND", "Background execution"),
        @("RUN_ANY_IN_BACKGROUND", "Unrestricted background execution")
    )
    foreach ($op in $appOps) { Run-Shell $op[1] @("appops", "set", $Pkg, $op[0], "allow") }

    Write-Host "`n[5] NOTIFICATION ACCESS" -ForegroundColor Cyan
    Run-Shell "Notification listener" @("cmd", "notification", "allow_listener", $Listener)

    Write-Host "`n[6] BATTERY AND BACKGROUND" -ForegroundColor Cyan
    Run-Shell "Battery optimisation whitelist" @("dumpsys", "deviceidle", "whitelist", "+$Pkg")

    Write-Host "`n[7] ACCESSIBILITY" -ForegroundColor Cyan
    if ($EnableAccessibility) {
        $cur = (Invoke-Adb @("shell", "settings", "get", "secure", "enabled_accessibility_services")).Out
        if ([string]::IsNullOrWhiteSpace($cur) -or $cur -eq "null") { $new = $A11y }
        elseif ($cur -match $A11yPattern) { $new = $cur }
        else { $new = "${cur}:$A11y" }
        Run-Shell "Enable Savah Accessibility Service" @("settings", "put", "secure", "enabled_accessibility_services", $new)
        Run-Shell "Accessibility master switch" @("settings", "put", "secure", "accessibility_enabled", "1")
    } else {
        Result "SKIP" "Accessibility not requested (add -EnableAccessibility)"
    }
}

# ------------------------------------------------------------
# 8. DEVICE ADMINISTRATION AUDIT (information only)
# ------------------------------------------------------------
Write-Host "`n[8] DEVICE ADMINISTRATION" -ForegroundColor Cyan
$policy = (Invoke-Adb @("shell", "dumpsys", "device_policy")).Out
if ($policy -match "Device Owner:[\s\S]{0,400}?ComponentInfo\{$([regex]::Escape($Pkg))/") { Check "OK" "Savah is the Device Owner" }
else { Check "INFO" "Savah is not Device Owner (optional, roadmap Step 3.4)" }
if ($policy -match "Profile Owner" -and $policy -match "ComponentInfo\{$([regex]::Escape($Pkg))/") { Check "INFO" "Savah appears as a Profile Owner or active admin" }

# ------------------------------------------------------------
# 9. VERIFY: read every grant back from the phone
# ------------------------------------------------------------
Write-Host "`n[9] VERIFY (read back from the phone)" -ForegroundColor Cyan

$dump = (Invoke-Adb @("shell", "dumpsys", "package", $Pkg)).Out
$granted = @{}
foreach ($m in [regex]::Matches($dump, '([A-Za-z0-9_.]+\.permission\.[A-Z0-9_]+): granted=(true|false)')) {
    $granted[$m.Groups[1].Value] = ($m.Groups[2].Value -eq "true")
}

$mustHave = @("android.permission.WRITE_SECURE_SETTINGS", "android.permission.READ_LOGS", "android.permission.DUMP")
foreach ($p in $requested) { if ($dangerous -contains $p -and $mustHave -notcontains $p) { $mustHave += $p } }

foreach ($p in $mustHave) {
    if ($granted.ContainsKey($p) -and $granted[$p]) { Check "OK" $p }
    else { Check "FAIL" $p "not granted. Fix: adb shell pm grant $Pkg $p" }
}

# App ops: these three are required, the rest are reported for information.
$requiredOps = @("GET_USAGE_STATS", "SYSTEM_ALERT_WINDOW")
if ($sdk -ge 31) { $requiredOps += "SCHEDULE_EXACT_ALARM" }
$infoOps = @("WRITE_SETTINGS", "ACCESS_RESTRICTED_SETTINGS", "MANAGE_EXTERNAL_STORAGE", "RUN_IN_BACKGROUND", "RUN_ANY_IN_BACKGROUND")
foreach ($op in ($requiredOps + $infoOps)) {
    $r = Invoke-Adb @("shell", "appops", "get", $Pkg, $op)
    $isAllowed = ($r.Out -match "(?im):\s*allow")
    if ($requiredOps -contains $op) {
        if ($isAllowed) { Check "OK" "appop $op" } else { Check "FAIL" "appop $op" "not allowed. Fix: adb shell appops set $Pkg $op allow" }
    } else {
        if ($isAllowed) { Check "OK" "appop $op" } else { Check "INFO" "appop $op is not 'allow' (not required)" }
    }
}

$listeners = (Invoke-Adb @("shell", "settings", "get", "secure", "enabled_notification_listeners")).Out
if ($listeners -match $ListenerPattern) { Check "OK" "Notification listener is enabled" }
else { Check "FAIL" "Notification listener is not enabled" "Fix: adb shell cmd notification allow_listener $Listener" }

$idle = (Invoke-Adb @("shell", "dumpsys", "deviceidle", "whitelist")).Out
if ($idle -match ",$([regex]::Escape($Pkg)),") { Check "OK" "Battery optimisation: Savah is whitelisted" }
else { Check "FAIL" "Battery optimisation: Savah is not whitelisted" "Fix: adb shell dumpsys deviceidle whitelist +$Pkg" }

$svc = (Invoke-Adb @("shell", "settings", "get", "secure", "enabled_accessibility_services")).Out
$master = (Invoke-Adb @("shell", "settings", "get", "secure", "accessibility_enabled")).Out
if ($svc -match $A11yPattern -and $master -eq "1") { Check "OK" "Accessibility Service is enabled" }
elseif ($EnableAccessibility) { Check "FAIL" "Accessibility Service is not enabled" "Enabled list: $svc   master switch: $master" }
else { Check "INFO" "Accessibility Service is not enabled (run with -EnableAccessibility)" }

Write-Host ""
Write-Host "Declared by the app ($($requested.Count)):"
foreach ($p in $requested) {
    $state = if ($granted.ContainsKey($p)) { "granted=$($granted[$p])" } else { "not listed" }
    Write-Host "  $p  ($state)"
}

# ------------------------------------------------------------
# SUMMARY
# ------------------------------------------------------------
Write-Host ""
Write-Host "========================================" -ForegroundColor Cyan
Write-Host " SAVAH PRIVILEGE SETUP COMPLETE"
Write-Host "========================================" -ForegroundColor Cyan
Write-Host "Actions:  $($script:Ok) ok, $($script:Fail) failed, $($script:Skipped) skipped"
Write-Host "Verified: $($script:VOk) ok, $($script:VFail) failed, $($script:VInfo) info"
Write-Host ""
Write-Host "Notes:"
Write-Host "- Only permissions the app declares can be granted. Rebuild and reinstall if one is missing."
Write-Host "- Device Owner needs a phone with no accounts (roadmap Step 3.4). It is optional."
Write-Host "- Open Savah > Menu > Privilege Status to see the same result inside the app."
Write-Host "========================================"

if ($script:Fail -gt 0 -or $script:VFail -gt 0) { exit 1 }
exit 0
