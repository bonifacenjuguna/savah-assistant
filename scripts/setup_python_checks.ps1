# ============================================================
# SAVAH - PYTHON SETUP FOR THE REFERENCE CHECKS
#
#   .\scripts\setup_python_checks.ps1               make sure Python and its packages are there, then run the 3 checks
#   .\scripts\setup_python_checks.ps1 -SkipChecks   only install, do not run the checks
#
# Safe to run again and again: whatever is already installed is skipped.
# If Python is missing it is installed with winget (built into Windows 10/11). After that, open a NEW PowerShell window and run this again.
# If PowerShell refuses to run the file:   Set-ExecutionPolicy -Scope Process Bypass
# Keep this file ASCII only (Windows PowerShell 5.1).
# ============================================================
param([switch]$SkipChecks)

$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Get-Python {
    foreach ($name in @("python", "py")) {
        if (Get-Command $name -ErrorAction SilentlyContinue) {
            $v = (& $name --version 2>&1 | Out-String).Trim()
            # The Microsoft Store shortcut prints a hint instead of a version, so require a real "Python 3.x".
            if ($v -match "^Python 3\.(\d+)" -and [int]$Matches[1] -ge 9) { return $name }
        }
    }
    return $null
}

Write-Host ""
Write-Host "SAVAH PYTHON SETUP" -ForegroundColor Cyan

# 1. Python itself
$py = Get-Python
if ($py) {
    Write-Host "[SKIP] Python already installed: $((& $py --version 2>&1 | Out-String).Trim())" -ForegroundColor Yellow
} else {
    Write-Host "[....] Python 3.9 or newer was not found."
    if (Get-Command winget -ErrorAction SilentlyContinue) {
        Write-Host "[....] Installing Python 3.12 with winget (this can take a few minutes)..."
        & winget install -e --id Python.Python.3.12 --accept-package-agreements --accept-source-agreements
        # Pick up the new PATH in this window if possible.
        $env:Path = [Environment]::GetEnvironmentVariable("Path", "Machine") + ";" + [Environment]::GetEnvironmentVariable("Path", "User")
        $py = Get-Python
    } else {
        Write-Host "[FAIL] winget is not available on this PC. Install Python from https://www.python.org/downloads/ and tick 'Add python.exe to PATH', then run this script again." -ForegroundColor Red
        exit 2
    }
    if (-not $py) {
        Write-Host "[ OK ] Python was installed, but this window cannot see it yet." -ForegroundColor Green
        Write-Host "       Close this PowerShell, open a NEW one, and run this script again."
        exit 0
    }
    Write-Host "[ OK ] Python installed: $((& $py --version 2>&1 | Out-String).Trim())" -ForegroundColor Green
}

# 2. Packages (only what is missing)
function Test-Py([string]$Code) {
    & $py -c $Code 2>&1 | Out-Null
    return ($LASTEXITCODE -eq 0)
}

$packages = @(
    @{ Label = "cryptography";         Pip = "cryptography"; Test = "import cryptography" },
    @{ Label = "tzdata (time zones)";  Pip = "tzdata";       Test = "from zoneinfo import ZoneInfo; ZoneInfo('Africa/Nairobi')" }
)

$failed = 0
foreach ($p in $packages) {
    if (Test-Py $p.Test) {
        Write-Host "[SKIP] $($p.Label) already installed" -ForegroundColor Yellow
        continue
    }
    Write-Host "[....] Installing $($p.Label)..."
    & $py -m pip install --disable-pip-version-check $p.Pip
    if (Test-Py $p.Test) { Write-Host "[ OK ] $($p.Label) installed" -ForegroundColor Green }
    else { Write-Host "[FAIL] $($p.Label) could not be installed. Check your internet connection and try again." -ForegroundColor Red; $failed++ }
}

if ($failed -gt 0) { exit 1 }
if ($SkipChecks) { Write-Host "`nSetup done." -ForegroundColor Green; exit 0 }

# 3. Run the three checks
Write-Host ""
Write-Host "RUNNING THE REFERENCE CHECKS" -ForegroundColor Cyan
$bad = 0
foreach ($t in @("backup-checks", "schedule-checks", "notif-checks")) {
    Write-Host "`n=== $t ===" -ForegroundColor Cyan
    & $py "tools\$t\run_checks.py"
    if ($LASTEXITCODE -eq 0) { Write-Host "[ OK ] $t" -ForegroundColor Green }
    else { Write-Host "[FAIL] $t" -ForegroundColor Red; $bad++ }
}
Write-Host ""
if ($bad -eq 0) { Write-Host "ALL REFERENCE CHECKS PASSED" -ForegroundColor Green; exit 0 }
Write-Host "$bad CHECK(S) FAILED. Send me the text printed above." -ForegroundColor Red
exit 1
