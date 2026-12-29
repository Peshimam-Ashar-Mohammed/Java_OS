<#
.SYNOPSIS
    Launches JavaOS (J-Core) inside QEMU x86_64 with OVMF UEFI firmware and Limine.

.PARAMETER DebugGdb
    Starts QEMU paused (-S) with a GDB stub on tcp::1234 (-s).

.PARAMETER Headless
    Runs without a graphical window and logs COM1 serial output to build\serial.log.

.PARAMETER TimeoutSeconds
    Optional auto-stop timeout (useful for automated boot smoke tests).
#>

[CmdletBinding()]
param(
    [switch]$DebugGdb,
    [switch]$Headless,
    [int]$TimeoutSeconds = 0
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$espDir   = Join-Path $repoRoot "build\esp"
$logFile  = Join-Path $repoRoot "build\serial.log"

if (-not (Test-Path -LiteralPath $espDir)) {
    Write-Host "ERROR: Staged ESP directory not found at $espDir." -ForegroundColor Red
    Write-Host "Run .\scripts\build-kernel.ps1 first." -ForegroundColor Yellow
    exit 1
}

# Locate qemu-system-x86_64
$qemuCmd = Get-Command "qemu-system-x86_64" -ErrorAction SilentlyContinue
$qemuExe = if ($qemuCmd) {
    $qemuCmd.Source
} elseif (Test-Path "C:\Program Files\qemu\qemu-system-x86_64.exe") {
    "C:\Program Files\qemu\qemu-system-x86_64.exe"
} elseif (Test-Path "$env:LOCALAPPDATA\Programs\qemu\qemu-system-x86_64.exe") {
    "$env:LOCALAPPDATA\Programs\qemu\qemu-system-x86_64.exe"
} else {
    Write-Host "ERROR: qemu-system-x86_64 not found in PATH or standard install locations." -ForegroundColor Red
    Write-Host "Install QEMU via: winget install --id SoftwareFreedomConservancy.QEMU --exact" -ForegroundColor Yellow
    exit 1
}

# Locate OVMF firmware code image
$qemuDir = Split-Path -Parent $qemuExe
$ovmfCandidates = @(
    (Join-Path $qemuDir "share\edk2-x86_64-code.fd"),
    (Join-Path $qemuDir "share\OVMF_CODE.fd"),
    (Join-Path $repoRoot "boot\ovmf\edk2-x86_64-code.fd"),
    (Join-Path $repoRoot "boot\ovmf\OVMF_CODE.fd")
)
$ovmfCode = $ovmfCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $ovmfCode) {
    Write-Host "ERROR: OVMF UEFI firmware (edk2-x86_64-code.fd / OVMF_CODE.fd) not found." -ForegroundColor Red
    Write-Host "Searched:" -ForegroundColor Yellow
    $ovmfCandidates | ForEach-Object { Write-Host "  - $_" -ForegroundColor Yellow }
    exit 1
}

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $logFile) | Out-Null
if (Test-Path -LiteralPath $logFile) {
    Remove-Item -Force -LiteralPath $logFile
}

# Use forward slashes in QEMU drive options to avoid backslash escaping quirks
$ovmfDrive = $ovmfCode -replace '\\', '/'
$espDrive  = $espDir -replace '\\', '/'
$logDrive  = $logFile -replace '\\', '/'

$qemuArgs = @(
    "-machine", "q35",
    "-cpu", "qemu64",
    "-m", "256M",
    "-drive", "if=pflash,format=raw,readonly=on,file=$ovmfDrive",
    "-drive", "format=raw,file=fat:rw:$espDrive",
    "-no-reboot",
    "-no-shutdown"
)

if ($Headless) {
    $qemuArgs += @("-display", "none", "-serial", "file:$logDrive")
} else {
    $qemuArgs += @("-serial", "file:$logDrive")
}

if ($DebugGdb) {
    $qemuArgs += @("-s", "-S")
    Write-Host "GDB stub enabled on localhost:1234 (CPU paused at reset)." -ForegroundColor Yellow
}

Write-Host ""
Write-Host "=== Launching JavaOS in QEMU ===" -ForegroundColor Magenta
Write-Host "QEMU:      $qemuExe" -ForegroundColor DarkGray
Write-Host "OVMF:      $ovmfCode" -ForegroundColor DarkGray
Write-Host "ESP:       $espDir" -ForegroundColor DarkGray
Write-Host "SerialLog: $logFile" -ForegroundColor DarkGray
Write-Host ""

if ($TimeoutSeconds -gt 0) {
    $proc = Start-Process -FilePath $qemuExe -ArgumentList $qemuArgs -PassThru -NoNewWindow
    $exited = $proc.WaitForExit($TimeoutSeconds * 1000)
    if (-not $exited) {
        Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
    }
    if (Test-Path -LiteralPath $logFile) {
        Write-Host "--- COM1 SERIAL OUTPUT ---" -ForegroundColor Cyan
        Get-Content -LiteralPath $logFile
        Write-Host "--- END SERIAL OUTPUT ---" -ForegroundColor Cyan
    } else {
        Write-Host "WARNING: No serial log produced." -ForegroundColor Yellow
    }
    exit 0
}

& $qemuExe @qemuArgs
exit $LASTEXITCODE
