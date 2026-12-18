# Savah ADB setup: grants the permissions Android does not offer in a dialog, and reports each result.
# Safe to run repeatedly. Usage:
#   .\scripts\setup_adb.ps1
#   .\scripts\setup_adb.ps1 -EnableAccessibility
#   .\scripts\setup_adb.ps1 -Serial <serial>

param(
    [switch]$EnableAccessibility,
    [string]$Serial
)

$Pkg      = "savah.assistant"
$Listener = "$Pkg/savah.assistant.notifrules.SavahNotificationListener"
$A11y     = "$Pkg/savah.assistant.accessibility.SavahAccessibilityService"

if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    Write-Host "adb not found in PATH"
    exit 2
}

$AdbArgs = @()
if ($Serial) {
    $AdbArgs = @("-s", $Serial)
}

function Invoke-Adb([string[]]$CmdArgs) {
    $out = & adb @AdbArgs @CmdArgs 2>&1 | Out-String
    return @{ Out = $out.Trim(); Code = $LASTEXITCODE }
}

$script:Ok = 0
$script:Fail = 0

function Run-Step([string]$Desc, [string[]]$ShellArgs) {
    $r = Invoke-Adb (@("shell") + $ShellArgs)

    if ($r.Code -eq 0 -and $r.Out -notmatch "(?i)exception|error|unknown|not found|denied|failed|not allowed|has not requested") {
        Write-Host "[ OK ] $Desc"
        $script:Ok++
    }
    else {
        $msg = if ($r.Out) { $r.Out } else { "exit code $($r.Code)" }
        Write-Host "[FAIL] $Desc"
        Write-Host "       -> $msg"
        $script:Fail++
    }
}

$devices = @(
    (& adb devices) |
    Select-Object -Skip 1 |
    Where-Object { $_ -match "\sdevice$" } |
    ForEach-Object { ($_ -split "\s+")[0] }
)

if ($devices.Count -eq 0) {
    Write-Host "No authorized device found. Check USB or wireless debugging."
    exit 2
}

if ($devices.Count -gt 1 -and -not $Serial) {
    Write-Host "Several devices found. Re-run with -Serial <one of>:"
    $devices | ForEach-Object { Write-Host "  $_" }
    exit 2
}

if ($Serial -and $devices -notcontains $Serial) {
    Write-Host "Specified device not found or not authorized: $Serial"
    exit 2
}

$pk = (Invoke-Adb @("shell", "pm", "list", "packages", $Pkg)).Out -split "\s+"

if ($pk -notcontains "package:$Pkg") {
    Write-Host "$Pkg is not installed. Install the app first, then run this script."
    exit 2
}

Write-Host "Android version: $((Invoke-Adb @('shell','getprop','ro.build.version.release')).Out)"
Write-Host "Granting permissions for $Pkg ..."

Run-Step "WRITE_SECURE_SETTINGS" @("pm", "grant", $Pkg, "android.permission.WRITE_SECURE_SETTINGS")
Run-Step "READ_LOGS" @("pm", "grant", $Pkg, "android.permission.READ_LOGS")
Run-Step "DUMP" @("pm", "grant", $Pkg, "android.permission.DUMP")
Run-Step "POST_NOTIFICATIONS" @("pm", "grant", $Pkg, "android.permission.POST_NOTIFICATIONS")
Run-Step "Usage stats access" @("appops", "set", $Pkg, "GET_USAGE_STATS", "allow")
Run-Step "Draw over other apps" @("appops", "set", $Pkg, "SYSTEM_ALERT_WINDOW", "allow")
Run-Step "Exact alarms" @("appops", "set", $Pkg, "SCHEDULE_EXACT_ALARM", "allow")
Run-Step "Restricted settings" @("appops", "set", $Pkg, "ACCESS_RESTRICTED_SETTINGS", "allow")
Run-Step "Notification listener" @("cmd", "notification", "allow_listener", $Listener)
Run-Step "Battery optimisation whitelist" @("dumpsys", "deviceidle", "whitelist", "+$Pkg")

if ($EnableAccessibility) {
    $cur = (Invoke-Adb @("shell", "settings", "get", "secure", "enabled_accessibility_services")).Out

    if ([string]::IsNullOrWhiteSpace($cur) -or $cur -eq "null") {
        $new = $A11y
    }
    elseif ((":${cur}:") -like "*:$($A11y):*") {
        $new = $cur
    }
    else {
        $new = "$($cur):$($A11y)"
    }

    Run-Step "Enable Accessibility Service" @("settings", "put", "secure", "enabled_accessibility_services", $new)
    Run-Step "Accessibility master switch" @("settings", "put", "secure", "accessibility_enabled", "1")
}

Write-Host ""
Write-Host "Done: $($script:Ok) ok, $($script:Fail) failed."
Write-Host "Some failures are normal on older Android versions (POST_NOTIFICATIONS and ACCESS_RESTRICTED_SETTINGS need Android 13+)."

if ($script:Fail -gt 0) {
    exit 1
}