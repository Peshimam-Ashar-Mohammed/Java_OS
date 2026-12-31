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
    "JavaOS (J-Core) v0.2 - Phase 5 Foundations",
    "[GDT]  64-bit GDT loaded (CS=0x08, DS/SS=0x10)",
    "[IDT]  256-entry IDT loaded with exception handlers",
    "[IDT] Caught #BP (vector 3) at RIP=",
    "[IDT]  Resumed cleanly after #BP exception",
    "[JAOT] sumRange(1,10) = 55, factorial(5) = 120, bitwise = 0x0000003C",
    "[VMM] Active CR3 (PML4 phys) = 0x",
    "[BOOT] Limine HHDM offset    = 0x",
    "[PMM] Limine memmap entries  =",
    "[PMM] Total usable memory    =",
    "[HALT] Phase 5 kernel foundations verified. Halting CPU."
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
