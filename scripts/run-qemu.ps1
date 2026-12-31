<#
.SYNOPSIS
    Launches JavaOS (J-Core) inside QEMU x86_64 with OVMF UEFI firmware and Limine.

.DESCRIPTION
    Automatically uses native Windows QEMU if installed, or falls back to QEMU + EDK2 OVMF
    installed in WSL (Ubuntu-D). Uses a temporary copy of build\esp for VVFAT so the
    repository directory is never modified by QEMU.

.PARAMETER DebugGdb
    Starts QEMU paused (-S) with a GDB stub on tcp::1234 (-s).

.PARAMETER Headless
    Runs without a graphical window and writes COM1 serial output to build\serial.log.

.PARAMETER TimeoutSeconds
    Auto-stop timeout in seconds (useful for automated boot smoke tests).
#>

[CmdletBinding()]
param(
    [switch]$DebugGdb,
    [switch]$Headless,
    [switch]$InteractiveSerial,
    [int]$MonitorPort = 0,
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

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $logFile) | Out-Null
if (Test-Path -LiteralPath $logFile) {
    Remove-Item -Force -LiteralPath $logFile
}

# Prefer native Windows QEMU when available
$qemuCmd = Get-Command "qemu-system-x86_64" -ErrorAction SilentlyContinue
$nativeQemu = if ($qemuCmd) {
    $qemuCmd.Source
} elseif (Test-Path "C:\Program Files\qemu\qemu-system-x86_64.exe") {
    "C:\Program Files\qemu\qemu-system-x86_64.exe"
} elseif (Test-Path "$env:LOCALAPPDATA\Programs\qemu\qemu-system-x86_64.exe") {
    "$env:LOCALAPPDATA\Programs\qemu\qemu-system-x86_64.exe"
} else {
    $null
}

if ($nativeQemu) {
    $qemuDir = Split-Path -Parent $nativeQemu
    $ovmfCandidates = @(
        (Join-Path $qemuDir "share\edk2-x86_64-code.fd"),
        (Join-Path $qemuDir "share\OVMF_CODE.fd"),
        (Join-Path $repoRoot "boot\ovmf\edk2-x86_64-code.fd"),
        (Join-Path $repoRoot "boot\ovmf\OVMF_CODE.fd")
    )
    $ovmfCode = $ovmfCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
    if (-not $ovmfCode) {
        Write-Host "ERROR: Native QEMU found, but OVMF firmware was not located." -ForegroundColor Red
        exit 1
    }

    $tmpEsp = Join-Path $env:TEMP ("zenjavaos_esp_" + [guid]::NewGuid().ToString("N"))
    Copy-Item -Recurse -LiteralPath $espDir -Destination $tmpEsp

    $ovmfDrive = $ovmfCode -replace '\\', '/'
    $espDrive  = $tmpEsp -replace '\\', '/'
    $logDrive  = $logFile -replace '\\', '/'

    $serialArg = if ($InteractiveSerial) { "stdio" } else { "file:$logDrive" }
    $qemuArgs = @(
        "-machine", "q35",
        "-cpu", "qemu64",
        "-m", "256M",
        "-drive", "if=pflash,format=raw,readonly=on,file=$ovmfDrive",
        "-drive", "format=raw,file=fat:rw:$espDrive",
        "-serial", $serialArg,
        "-no-reboot",
        "-no-shutdown"
    )
    if ($Headless) { $qemuArgs += @("-display", "none") }
    if ($DebugGdb) { $qemuArgs += @("-s", "-S") }
    if ($MonitorPort -gt 0) { $qemuArgs += @("-monitor", "tcp:127.0.0.1:$MonitorPort,server,nowait") }

    Write-Host ""
    Write-Host "=== Launching JavaOS in Native Windows QEMU ===" -ForegroundColor Magenta
    Write-Host "QEMU:      $nativeQemu" -ForegroundColor DarkGray
    Write-Host "OVMF:      $ovmfCode" -ForegroundColor DarkGray
    Write-Host "SerialLog: $logFile" -ForegroundColor DarkGray
    if ($DebugGdb) { Write-Host "GDB stub:  localhost:1234 (paused at reset)" -ForegroundColor Yellow }
    Write-Host ""

    if ($TimeoutSeconds -gt 0) {
        $quotedArgs = $qemuArgs | ForEach-Object {
            if ($_ -match '\s' -and $_ -notmatch '^"') { "`"$_`"" } else { $_ }
        }
        $proc = Start-Process -FilePath $nativeQemu -ArgumentList ($quotedArgs -join ' ') -PassThru -NoNewWindow
        if (-not $proc.WaitForExit($TimeoutSeconds * 1000)) {
            Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
        }
        if (Test-Path -LiteralPath $logFile) {
            Write-Host "--- COM1 SERIAL OUTPUT ---" -ForegroundColor Cyan
            Get-Content -LiteralPath $logFile
            Write-Host "--- END SERIAL OUTPUT ---" -ForegroundColor Cyan
        }
        exit 0
    }
    & $nativeQemu @qemuArgs
    exit $LASTEXITCODE
}

# Fallback: use a configured WSL distribution when native QEMU is unavailable.
$wslCmd = Get-Command "wsl" -ErrorAction SilentlyContinue
if (-not $wslCmd) {
    Write-Host "ERROR: Neither native Windows QEMU nor WSL was found." -ForegroundColor Red
    exit 1
}
$wslDistros = @(& wsl --list --quiet 2>$null | ForEach-Object { ($_ -replace "`0", "").Trim() } | Where-Object { $_ })
if ($wslDistros.Count -eq 0) {
    Write-Host "ERROR: Native Windows QEMU is not installed and WSL has no installed Linux distribution." -ForegroundColor Red
    Write-Host "Install native QEMU with OVMF, or install a WSL distribution with QEMU and OVMF." -ForegroundColor Yellow
    exit 1
}
$wslDistro = $wslDistros[0]

function Convert-ToWslPath([string]$winPath) {
    $drive = $winPath.Substring(0, 1).ToLower()
    $rest  = $winPath.Substring(2) -replace '\\', '/'
    return "/mnt/$drive$rest"
}

$wslEsp = Convert-ToWslPath $espDir
$wslLog = Convert-ToWslPath $logFile

$displayArg = if ($Headless) { "-display none" } else { "" }
$debugArg   = if ($DebugGdb) { "-s -S" } else { "" }
$timeoutPrefix = if ($TimeoutSeconds -gt 0) { "timeout $TimeoutSeconds " } else { "" }

Write-Host ""
Write-Host "=== Launching JavaOS in QEMU via WSL ($wslDistro) ===" -ForegroundColor Magenta
Write-Host "ESP:       $espDir" -ForegroundColor DarkGray
Write-Host "OVMF:      /usr/share/OVMF/OVMF_CODE_4M.fd" -ForegroundColor DarkGray
Write-Host "SerialLog: $logFile" -ForegroundColor DarkGray
if ($DebugGdb) { Write-Host "GDB stub:  localhost:1234 (paused at reset)" -ForegroundColor Yellow }
Write-Host ""

$bashCmd = @'
set -e
command -v qemu-system-x86_64 >/dev/null || { echo 'ERROR: qemu-system-x86_64 is not installed in the selected WSL distribution'; exit 1; }
test -f /usr/share/OVMF/OVMF_CODE_4M.fd || { echo 'ERROR: OVMF_CODE_4M.fd not found in the selected WSL distribution'; exit 1; }
rm -rf /tmp/javaos_esp
cp -r "__ESP__" /tmp/javaos_esp
cp /usr/share/OVMF/OVMF_VARS_4M.fd /tmp/javaos_ovmf_vars.fd
rm -f "__LOG__"
rc=0
__TIMEOUT__qemu-system-x86_64 -machine q35 -cpu qemu64 -m 256M __DISPLAY__ __DEBUG__ -drive if=pflash,format=raw,readonly=on,file=/usr/share/OVMF/OVMF_CODE_4M.fd -drive if=pflash,format=raw,file=/tmp/javaos_ovmf_vars.fd -drive format=raw,file=fat:rw:/tmp/javaos_esp -serial file:"__LOG__" -no-reboot -no-shutdown || rc=$?
if [ "$rc" -ne 0 ] && [ "$rc" -ne 124 ]; then
    exit "$rc"
fi
'@
$bashCmd = $bashCmd.Replace("__ESP__", $wslEsp).Replace("__LOG__", $wslLog).Replace("__TIMEOUT__", $timeoutPrefix).Replace("__DISPLAY__", $displayArg).Replace("__DEBUG__", $debugArg).Replace("`r`n", "`n")

$previousPref = $ErrorActionPreference
try {
    $ErrorActionPreference = "Continue"
    & wsl -d $wslDistro -- bash -c $bashCmd
    $wslExit = $LASTEXITCODE
}
finally {
    $ErrorActionPreference = $previousPref
}

if (Test-Path -LiteralPath $logFile) {
    Write-Host "--- COM1 SERIAL OUTPUT ---" -ForegroundColor Cyan
    Get-Content -LiteralPath $logFile
    Write-Host "--- END SERIAL OUTPUT ---" -ForegroundColor Cyan
}

# timeout returns 124 when stopping a halted kernel after TimeoutSeconds
if ($TimeoutSeconds -gt 0 -and ($wslExit -eq 0 -or $wslExit -eq 124 -or (Test-Path -LiteralPath $logFile))) {
    exit 0
}
exit $wslExit
