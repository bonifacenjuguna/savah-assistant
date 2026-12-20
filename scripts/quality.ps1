# ============================================================
# SAVAH - QUALITY GATE. The one command that runs every check and prints one pass/fail table.
#
#   .\scripts\quality.ps1              full gate: unit tests, Android Lint, every Python check, script syntax   (about 6 min)
#   .\scripts\quality.ps1 -Fast        same without Android Lint                                                (about 3 min)
#   .\scripts\quality.ps1 -Device      full gate, then build, install on the phone, verify privileges, print the smoke test (about 12 min)
#   .\scripts\quality.ps1 -List        show what would run, run nothing
#   .\scripts\quality.ps1 -SelfTest    prove the gate works: adds a deliberately broken Kotlin file, expects FAIL, removes it
#   .\scripts\quality.ps1 -NoGradle    only the Python and script checks (for a PC without the Android SDK)
#
# New Python checks are picked up by themselves: any folder tools\<name>-checks\ that contains run_checks.py.
# Needs Android Studio's JDK (JAVA_HOME) and the Android SDK. -Device also needs adb on PATH and a phone connected.
# detekt and ktlint are not part of this gate yet: see docs\ROADMAP.md, Step 0.2.
# Keep this file ASCII only.
# ============================================================
param([switch]$SelfTest, [switch]$Fast, [switch]$Device, [switch]$List, [switch]$NoGradle)

$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$gradle = Join-Path $root "gradlew.bat"
$rows = @()

function Gate($Name, [scriptblock]$Body) {
    Write-Host ""
    Write-Host "=== $Name ===" -ForegroundColor Cyan
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $status = "FAIL"
    try {
        $global:LASTEXITCODE = 0
        & $Body | Out-Host
        if ($LASTEXITCODE -eq 0 -or $null -eq $LASTEXITCODE) { $status = "PASS" }
    } catch { Write-Host $_.Exception.Message -ForegroundColor Red }
    $script:rows += [pscustomobject]@{ Gate = $Name; Result = $status; Seconds = [math]::Round($sw.Elapsed.TotalSeconds, 1) }
    return $status
}

# When the unit tests fail, say WHICH test and why (Gradle's -q output only says "1 failed"). Reads the XML Gradle wrote.
function Show-FailedTests {
    $dir = Join-Path $root "app\build\test-results\testDebugUnitTest"
    if (-not (Test-Path $dir)) { Write-Host "No test results found in $dir" -ForegroundColor Yellow; return }
    Write-Host ""
    Write-Host "=== Failed unit tests ===" -ForegroundColor Red
    foreach ($f in Get-ChildItem $dir -Filter *.xml) {
        $x = [xml](Get-Content $f.FullName -Raw -Encoding UTF8)
        foreach ($tc in @($x.testsuite.testcase)) {
            if ($null -ne $tc -and $null -ne $tc.failure) {
                $msg = [string]$tc.failure.message
                if ($msg.Length -gt 500) { $msg = $msg.Substring(0, 500) }
                Write-Host ("FAILED: " + $tc.classname + " > " + $tc.name) -ForegroundColor Red
                Write-Host ("        " + $msg) -ForegroundColor Red
            }
        }
    }
    Write-Host ""
}

# ---- what exists ----
$checkDirs = @(Get-ChildItem (Join-Path $root "tools") -Directory -Filter "*-checks" -ErrorAction SilentlyContinue |
    Sort-Object Name | Where-Object { Test-Path (Join-Path $_.FullName "run_checks.py") })
$py = $null
foreach ($n in @("python", "py")) {
    if (-not $py -and (Get-Command $n -ErrorAction SilentlyContinue)) {
        $v = (& $n --version 2>&1 | Out-String).Trim()
        if ($v -match "^Python 3") { $py = $n }
    }
}

if ($List) {
    Write-Host "Gates that would run:" -ForegroundColor Cyan
    if (-not $NoGradle) {
        Write-Host "  Unit tests (JUnit)"
        if (-not $Fast) { Write-Host "  Android Lint" }
    }
    foreach ($d in $checkDirs) { Write-Host "  Check: $($d.Name)$(if (-not $py) { '   (skipped: Python not found)' })" }
    Write-Host "  Script syntax: every scripts\*.ps1"
    if ($Device) { Write-Host "  Device: build debug APK"; Write-Host "  Device: install on the phone"; Write-Host "  Device: privilege verify (setup_adb -VerifyOnly)"; Write-Host "  Then: the smoke test list (docs\SMOKE_TEST.md)" }
    exit 0
}

if ($SelfTest) {
    $probe = Join-Path $root "app\src\main\java\savah\assistant\core\ZzGateProbe.kt"
    Set-Content -Path $probe -Encoding ASCII -Value "package savah.assistant.core`nval gateProbe: Int = `"this is not an int`"`n"
    try {
        & $gradle -q compileDebugKotlin
        $failed = ($LASTEXITCODE -ne 0)
    } finally { Remove-Item $probe -Force -ErrorAction SilentlyContinue }
    Write-Host ""
    if ($failed) { Write-Host "SELF-TEST PASSED: the gate failed on a deliberately bad line, as it should. Probe file removed." -ForegroundColor Green; exit 0 }
    else { Write-Host "SELF-TEST FAILED: the gate accepted a bad line." -ForegroundColor Red; exit 1 }
}

# ---- Gradle gates ----
if (-not $NoGradle) {
    $unit = Gate "Unit tests (JUnit)" { & $gradle -q testDebugUnitTest }
    if ("$unit" -match "FAIL") { Show-FailedTests }
    if (-not $Fast) { [void](Gate "Android Lint" { & $gradle -q lintDebug }) }
}

# ---- Python checks (discovered) ----
if ($py) {
    foreach ($d in $checkDirs) {
        $runner = Join-Path $d.FullName "run_checks.py"
        [void](Gate "Check: $($d.Name)" { & $py $runner })
    }
} else {
    Write-Host "`nPython not found: the Python checks are skipped. Run .\scripts\setup_python_checks.ps1 to install it." -ForegroundColor Yellow
}

# ---- Script syntax (all .ps1) ----
[void](Gate "Script syntax: every scripts\*.ps1" {
    $bad = 0
    foreach ($f in Get-ChildItem (Join-Path $root "scripts") -Filter *.ps1) {
        $errs = $null; $tokens = $null
        [void][System.Management.Automation.Language.Parser]::ParseFile($f.FullName, [ref]$tokens, [ref]$errs)
        if ($errs.Count -gt 0) { $bad++; $errs | ForEach-Object { Write-Host "$($f.Name): $($_.Message)" } }
        else { Write-Host "ok  $($f.Name)" }
    }
    $global:LASTEXITCODE = $(if ($bad -gt 0) { 1 } else { 0 })
})

# ---- On the phone ----
if ($Device) {
    [void](Gate "Device: build debug APK" { & $gradle -q assembleDebug })
    [void](Gate "Device: install on the phone" {
        if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { Write-Host "adb not found in PATH"; $global:LASTEXITCODE = 1 }
        else { & adb install -r (Join-Path $root "app\build\outputs\apk\debug\app-debug.apk") }
    })
    [void](Gate "Device: privilege verify (setup_adb -VerifyOnly)" { & (Join-Path $root "scripts\setup_adb.ps1") -VerifyOnly })
}

Write-Host ""
Write-Host "================ QUALITY REPORT ================" -ForegroundColor Cyan
$rows | Format-Table -AutoSize | Out-String | Write-Host
$bad = @($rows | Where-Object { $_.Result -ne "PASS" })
if ($bad.Count -eq 0) { Write-Host "ALL GATES PASSED" -ForegroundColor Green } else { Write-Host "$($bad.Count) GATE(S) FAILED" -ForegroundColor Red }

if ($Device) {
    Write-Host ""
    Write-Host "NOW DO THE SMOKE TEST ON THE PHONE (3 minutes):" -ForegroundColor Cyan
    Get-Content (Join-Path $root "docs\SMOKE_TEST.md") | Write-Host
}
if ($bad.Count -eq 0) { exit 0 } else { exit 1 }
