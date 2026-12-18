# ============================================================
# SAVAH - QUALITY GATE (roadmap Step 0.2). One command, one pass/fail table.
#
#   .\scripts\quality.ps1             run unit tests, Android Lint, reference checks and script syntax checks
#   .\scripts\quality.ps1 -SelfTest   prove the gate works: adds a deliberately broken Kotlin file, expects the gate to FAIL, removes it
#   .\scripts\quality.ps1 -Fast       skip Android Lint
#
# Needs Android Studio's JDK (JAVA_HOME) and the Android SDK (local.properties or ANDROID_HOME).
# detekt and ktlint are not part of this gate yet: see ROADMAP.md, Step 0.2.
# Keep this file ASCII only.
# ============================================================
param([switch]$SelfTest, [switch]$Fast)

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

[void](Gate "Unit tests (JUnit)" { & $gradle -q testDebugUnitTest })
if (-not $Fast) { [void](Gate "Android Lint" { & $gradle -q lintDebug }) }

$py = Get-Command python -ErrorAction SilentlyContinue
if ($py) {
    foreach ($t in @("backup-checks", "schedule-checks", "notif-checks")) {
        [void](Gate "Reference check: $t" { & python "tools\$t\run_checks.py" })
    }
} else { Write-Host "`nPython not found: reference checks skipped." -ForegroundColor Yellow }

[void](Gate "Script syntax: setup_adb.ps1" {
    $errs = $null; $tokens = $null
    [void][System.Management.Automation.Language.Parser]::ParseFile((Join-Path $root "scripts\setup_adb.ps1"), [ref]$tokens, [ref]$errs)
    if ($errs.Count -gt 0) { $errs | ForEach-Object { Write-Host $_.Message }; $global:LASTEXITCODE = 1 } else { $global:LASTEXITCODE = 0 }
})

Write-Host ""
Write-Host "================ QUALITY REPORT ================" -ForegroundColor Cyan
$rows | Format-Table -AutoSize | Out-String | Write-Host
$bad = @($rows | Where-Object { $_.Result -ne "PASS" })
if ($bad.Count -eq 0) { Write-Host "ALL GATES PASSED" -ForegroundColor Green; exit 0 }
Write-Host "$($bad.Count) GATE(S) FAILED" -ForegroundColor Red
exit 1
