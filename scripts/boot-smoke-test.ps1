<#
.SYNOPSIS
    Automated headless boot smoke test for JavaOS (J-Core).

.DESCRIPTION
    1. Builds the J-Core kernel ELF64 binary via J-AOT + J-ELF and stages Limine ESP.
    2. Boots JavaOS headlessly in QEMU + EDK2 OVMF with a bounded timeout.
    3. Verifies expected COM1 serial banner lines AND halt confirmation.
    4. Fails loudly with non-zero exit code if any expected boot line is missing.
#>

[CmdletBinding()]
param(
    [int]$TimeoutSeconds = 12
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$logFile  = Join-Path $repoRoot "build\serial.log"

Write-Host ""
Write-Host "=== JavaOS Boot Smoke Test ===" -ForegroundColor Magenta

& (Join-Path $PSScriptRoot "build-kernel.ps1")
if ($LASTEXITCODE -ne 0) {
    Write-Host "SMOKE TEST FAILED: kernel image build failed." -ForegroundColor Red
    exit 1
}

& (Join-Path $PSScriptRoot "run-qemu.ps1") -Headless -TimeoutSeconds $TimeoutSeconds
if ($LASTEXITCODE -ne 0) {
    Write-Host "SMOKE TEST FAILED: QEMU launch exited with code $LASTEXITCODE." -ForegroundColor Red
    exit 1
}

if (-not (Test-Path -LiteralPath $logFile)) {
    Write-Host "SMOKE TEST FAILED: COM1 serial log was not created at $logFile." -ForegroundColor Red
    exit 1
}

$content = Get-Content -LiteralPath $logFile -Raw
if ([string]::IsNullOrWhiteSpace($content)) {
    Write-Host "SMOKE TEST FAILED: COM1 serial log is empty." -ForegroundColor Red
    exit 1
}

$expectedMarkers = @(
    "JavaOS (J-Core) v0.5 - Phase 8 Preemptive OS",
    "[TSS]  TR=0x00000028 IST1=0xFFFFFFFF80404000",
    "[EXC]  vec=3 err=0x0000000000000000 RIP=0x",
    "[HEAP] init=0 totalKiB=256 guardLow=0 guardHigh=0",
    "[JVMX] arrSum=150 a=11 b=12 created=2",
    "[PF]   demandPage=OK",
    "[APIC] init=0 phys=0x00000000FEE00000",
    "[TASK] created=1,2,3 guard1=0",
    "[TIMR] init=0 vec=32",
    "[SW]   t=",
    "[T1]   id=1 batch=4",
    "[T2]   id=2 batch=4",
    "[T3]   id=3 batch=4",
    "[SCHED] ticks=",
    "[DONE] id=1 state=4 batches=4",
    "[DONE] id=2 state=4 batches=4",
    "[DONE] id=3 state=4 batches=4",
    "[HALT] Phase 8 interrupts & preemptive multitasking verified. Halting CPU."
)

$missing = @()
foreach ($marker in $expectedMarkers) {
    if (-not $content.Contains($marker)) {
        $missing += $marker
    }
}

Write-Host ""
if ($missing.Count -gt 0) {
    Write-Host "SMOKE TEST FAILED: Missing expected serial output markers:" -ForegroundColor Red
    $missing | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    exit 1
}

Write-Host "BOOT SMOKE TEST PASSED: All $($expectedMarkers.Count) expected COM1 markers verified." -ForegroundColor Green
Write-Host ""
exit 0
