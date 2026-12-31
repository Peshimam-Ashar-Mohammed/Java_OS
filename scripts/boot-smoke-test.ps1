<#
.SYNOPSIS
    Automated Phase 9 interactive boot smoke test for JavaOS (J-Core).

.DESCRIPTION
    1. Builds the J-Core kernel ELF64 binary via J-AOT + J-ELF and stages Limine ESP.
    2. Boots JavaOS headlessly in native Windows QEMU + EDK2 OVMF with a TCP monitor socket.
    3. Waits for ACPI/IOAPIC/PS2/IPC/J-Shell startup prompt on COM1.
    4. Injects REAL PS/2 hardware keystrokes via QEMU monitor 'sendkey' (exercising the
       actual i8042 controller -> IOAPIC IRQ1 -> IDT vector 33 -> J-Keyboard -> J-Console -> J-Shell).
    5. Verifies live output for help, info, tasks, ps, mem, uptime, echo, ipc, and shutdown.
#>

[CmdletBinding()]
param(
    [int]$TimeoutSeconds = 25,
    [int]$MonitorPort = 4444,
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$espDir   = Join-Path $repoRoot "build\esp"
$logFile  = Join-Path $repoRoot "build\serial.log"

Write-Host ""
Write-Host "=== JavaOS Phase 9 Interactive Boot Smoke Test ===" -ForegroundColor Magenta

if (-not $SkipBuild) {
    & (Join-Path $PSScriptRoot "build-kernel.ps1")
    if ($LASTEXITCODE -ne 0) {
        Write-Host "SMOKE TEST FAILED: kernel image build failed." -ForegroundColor Red
        exit 1
    }
} elseif (-not (Test-Path -LiteralPath $espDir)) {
    throw "Staged ESP not found at $espDir. Build the kernel before using -SkipBuild."
}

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
if (-not $nativeQemu) { throw "Native Windows QEMU not found. Install QEMU or add qemu-system-x86_64.exe to PATH." }
$qemuDir = Split-Path -Parent $nativeQemu
$ovmfCandidates = @(
    (Join-Path $qemuDir "share\edk2-x86_64-code.fd"),
    (Join-Path $qemuDir "share\OVMF_CODE.fd"),
    (Join-Path $repoRoot "boot\ovmf\edk2-x86_64-code.fd"),
    (Join-Path $repoRoot "boot\ovmf\OVMF_CODE.fd")
)
$ovmfCode = $ovmfCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $ovmfCode) { throw "OVMF UEFI firmware not found beside QEMU or under boot\ovmf\." }

$tmpEsp = Join-Path $env:TEMP ("zenjavaos_smoke_esp_" + [guid]::NewGuid().ToString("N"))
Copy-Item -Recurse -LiteralPath $espDir -Destination $tmpEsp

if (Test-Path -LiteralPath $logFile) { Remove-Item -Force -LiteralPath $logFile }

$ovmfDrive = $ovmfCode -replace '\\', '/'
$espDrive  = $tmpEsp -replace '\\', '/'
$logDrive  = $logFile -replace '\\', '/'

$qemuArgs = @(
    "-machine", "q35",
    "-cpu", "qemu64",
    "-m", "256M",
    "-display", "none",
    "-drive", "if=pflash,format=raw,readonly=on,file=$ovmfDrive",
    "-drive", "format=raw,file=fat:rw:$espDrive",
    "-serial", "file:$logDrive",
    "-monitor", "tcp:127.0.0.1:$MonitorPort,server,nowait",
    "-no-reboot",
    "-no-shutdown"
)
$quotedArgs = $qemuArgs | ForEach-Object {
    if ($_ -match '\s' -and $_ -notmatch '^"') { "`"$_`"" } else { $_ }
}
$proc = Start-Process -FilePath $nativeQemu -ArgumentList ($quotedArgs -join ' ') -PassThru -NoNewWindow

try {
    # Wait for J-Shell prompt to appear on COM1
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    $ready = $false
    while ((Get-Date) -lt $deadline) {
        if (Test-Path -LiteralPath $logFile) {
            $raw = Get-Content -LiteralPath $logFile -Raw -ErrorAction SilentlyContinue
            if ($raw -and $raw.Contains("javaos> ")) {
                $ready = $true
                break
            }
        }
        Start-Sleep -Milliseconds 200
    }
    if (-not $ready) {
        Write-Host "SMOKE TEST FAILED: Timed out waiting for 'javaos> ' prompt." -ForegroundColor Red
        if (Test-Path -LiteralPath $logFile) { Get-Content -LiteralPath $logFile }
        exit 1
    }

    # Connect to QEMU monitor and inject REAL PS/2 hardware scancodes
    $client = New-Object System.Net.Sockets.TcpClient("127.0.0.1", $MonitorPort)
    $stream = $client.GetStream()
    $writer = New-Object System.IO.StreamWriter($stream)
    $writer.AutoFlush = $true

    function Send-QemuText([string]$text) {
        foreach ($ch in $text.ToCharArray()) {
            $key = switch ($ch) {
                ' '  { 'spc' }
                default { "$ch".ToLower() }
            }
            $writer.WriteLine("sendkey $key")
            Start-Sleep -Milliseconds 45
        }
        $writer.WriteLine("sendkey ret")
        Start-Sleep -Milliseconds 220
    }

    Start-Sleep -Milliseconds 250
    Send-QemuText "help"
    Send-QemuText "info"
    Send-QemuText "tasks"
    Send-QemuText "ps"
    Send-QemuText "mem"
    Send-QemuText "heap"
    Send-QemuText "uptime"
    Send-QemuText "version"
    Send-QemuText "echo javaos"
    Send-QemuText "ipc"
    # Test backspace line editing: type "ecxo<bs><bs>ho ok" -> "echo ok"
    $writer.WriteLine("sendkey e"); Start-Sleep -Milliseconds 35
    $writer.WriteLine("sendkey c"); Start-Sleep -Milliseconds 35
    $writer.WriteLine("sendkey x"); Start-Sleep -Milliseconds 35
    $writer.WriteLine("sendkey o"); Start-Sleep -Milliseconds 35
    $writer.WriteLine("sendkey backspace"); Start-Sleep -Milliseconds 35
    $writer.WriteLine("sendkey backspace"); Start-Sleep -Milliseconds 35
    Send-QemuText "ho ok"
    Send-QemuText "shutdown"

    Start-Sleep -Milliseconds 500
    $writer.WriteLine("quit")
    $writer.Dispose()
    $client.Dispose()
    $proc.WaitForExit(3000) | Out-Null
}
finally {
    if ($proc -and -not $proc.HasExited) {
        Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
    }
}

Write-Host "--- COM1 SERIAL OUTPUT ---" -ForegroundColor Cyan
$content = Get-Content -LiteralPath $logFile -Raw
Write-Host $content
Write-Host "--- END SERIAL OUTPUT ---" -ForegroundColor Cyan

$expectedMarkers = @(
    "JavaOS (J-Core) v0.6 - Phase 9 Interactive OS",
    "[ACPI] madt=0",
    "ioapic=0x00000000FEC00000",
    "[IOAPIC] init=0",
    "routeIrq1=0 routeIrq4=0",
    "[KBD]  init=0 vec=33 com1Vec=36",
    "[MOUSE] init=0 vec=44",
    "[GFX] desktop rendered 1280x800 RGB32 terminal=ready",
    "[DESK] task=4 launcher=terminal,settings",
    "[TASK] prod=1 cons=2 shell=3 guard1=0",
    "[TIMR] init=0 vec=32",
    "JavaOS J-Shell ready. Type 'help' for commands.",
    "JavaOS J-Shell Commands:",
    "IOAPIC phys=0x00000000FEC00000",
    "PMM:",
    "HEAP:",
    "JavaOS v0.6 (J-Core, x86_64, Java 21 AOT)",
    "UPTIME: ticks=",
    "javaos",
    "IPC:   sent=",
    "SYNC:  mtxAcq=",
    "kbdIrq=",
    "ok",
    "[SYS] Shutting down JavaOS. Goodbye."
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

Write-Host "INTERACTIVE BOOT SMOKE TEST PASSED: All $($expectedMarkers.Count) expected COM1 + real PS/2 IRQ1 markers verified." -ForegroundColor Green
Write-Host ""
exit 0
