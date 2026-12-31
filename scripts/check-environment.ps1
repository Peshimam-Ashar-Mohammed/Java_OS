<#
.SYNOPSIS
    Checks the local Windows 11 development environment for JavaOS.

.DESCRIPTION
    Verifies Java, javac, Apache Maven, Git, QEMU x86_64, OVMF UEFI firmware,
    and Limine bootloader availability. Does not install software automatically.
#>

[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot

function Get-ToolVersionLine {
    param(
        [Parameter(Mandatory = $true)][string]$CommandName,
        [Parameter(Mandatory = $true)][string[]]$Arguments
    )

    $previousPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = "Continue"
        $output = & $CommandName @Arguments 2>&1
        return ($output | ForEach-Object { $_.ToString().Trim() } | Where-Object { $_ -ne "" } | Select-Object -First 1)
    }
    catch {
        return $null
    }
    finally {
        $ErrorActionPreference = $previousPreference
    }
}

Write-Host ""
Write-Host "=== JavaOS Environment Check ===" -ForegroundColor Magenta
Write-Host ""

$checks = @(
    @{ Name = "Java (java)";            Cmd = "java";  Args = @("-version");  RequiredNow = $true;  Note = "Required: JDK 21+";           Match = 'version "(\d+)'; MinMajor = 21 },
    @{ Name = "Java Compiler (javac)";  Cmd = "javac"; Args = @("-version");  RequiredNow = $true;  Note = "Required: JDK 21+";           Match = 'javac\s+(\d+)'; MinMajor = 21 },
    @{ Name = "Apache Maven (mvn)";     Cmd = "mvn";   Args = @("-version");  RequiredNow = $true;  Note = "Required: Maven 3.9+";        Match = 'Apache Maven\s+(\d+)\.(\d+)'; MinMajor = 3; MinMinor = 9 },
    @{ Name = "Git (git)";              Cmd = "git";   Args = @("--version"); RequiredNow = $true;  Note = "Required for version control";Match = $null; MinMajor = 0 }
)

$missingRequired = New-Object System.Collections.Generic.List[string]
$missingBoot     = New-Object System.Collections.Generic.List[string]
$versionWarnings = New-Object System.Collections.Generic.List[string]

foreach ($check in $checks) {
    $cmdInfo = Get-Command $check.Cmd -ErrorAction SilentlyContinue
    if ($null -eq $cmdInfo) {
        Write-Host ("{0,-24} [MISSING - REQUIRED] ({1})" -f $check.Name, $check.Note) -ForegroundColor Red
        $missingRequired.Add("$($check.Name) - $($check.Note)")
        continue
    }

    $versionLine = Get-ToolVersionLine -CommandName $check.Cmd -Arguments $check.Args
    $meetsVersion = $true

    if ($check.Match -and $versionLine -and ($versionLine -match $check.Match)) {
        $major = [int]$Matches[1]
        if ($major -lt $check.MinMajor) {
            $meetsVersion = $false
        } elseif ($check.ContainsKey("MinMinor") -and $major -eq $check.MinMajor -and ([int]$Matches[2] -lt $check.MinMinor)) {
            $meetsVersion = $false
        }
    }

    if ($meetsVersion) {
        Write-Host ("{0,-24} [OK] {1}" -f $check.Name, $versionLine) -ForegroundColor Green
    } else {
        Write-Host ("{0,-24} [OUTDATED] {1} ({2})" -f $check.Name, $versionLine, $check.Note) -ForegroundColor Red
        $versionWarnings.Add("$($check.Name) - detected '$versionLine' ($($check.Note))")
    }
    Write-Host ("{0,-24} Path: {1}" -f "", $cmdInfo.Source) -ForegroundColor DarkGray
}

# QEMU x86_64 check (native Windows first, then the first installed WSL distribution)
$qemuCmd = Get-Command "qemu-system-x86_64" -ErrorAction SilentlyContinue
$qemuExe = if ($qemuCmd) {
    $qemuCmd.Source
} elseif (Test-Path "C:\Program Files\qemu\qemu-system-x86_64.exe") {
    "C:\Program Files\qemu\qemu-system-x86_64.exe"
} elseif (Test-Path "$env:LOCALAPPDATA\Programs\qemu\qemu-system-x86_64.exe") {
    "$env:LOCALAPPDATA\Programs\qemu\qemu-system-x86_64.exe"
} else {
    $null
}
$wslDistros = @()
if (Get-Command "wsl" -ErrorAction SilentlyContinue) {
    $wslDistros = @(& wsl --list --quiet 2>$null | ForEach-Object { ($_ -replace "`0", "").Trim() } | Where-Object { $_ })
}
$wslDistro = if ($wslDistros.Count -gt 0) { $wslDistros[0] } else { $null }

$usingWslQemu = $false
if ($qemuExe) {
    $qemuVer = Get-ToolVersionLine -CommandName $qemuExe -Arguments @("--version")
    Write-Host ("{0,-24} [OK] {1}" -f "QEMU (x86_64)", $qemuVer) -ForegroundColor Green
    Write-Host ("{0,-24} Path: {1}" -f "", $qemuExe) -ForegroundColor DarkGray
} elseif ($wslDistro) {
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $wslQemuVer = (& wsl -d $wslDistro -- bash -c "qemu-system-x86_64 --version 2>/dev/null | head -n 1" 2>$null | Select-Object -First 1)
    $ErrorActionPreference = $prevPref
    if ($wslQemuVer -match "QEMU") {
        $usingWslQemu = $true
        Write-Host ("{0,-24} [OK] {1} (via WSL $wslDistro)" -f "QEMU (x86_64)", $wslQemuVer.Trim()) -ForegroundColor Green
        Write-Host ("{0,-24} Path: wsl -d $wslDistro -- qemu-system-x86_64" -f "") -ForegroundColor DarkGray
    } else {
        Write-Host ("{0,-24} [MISSING - BOOT] (Required for QEMU launch)" -f "QEMU (x86_64)") -ForegroundColor Yellow
        $missingBoot.Add("QEMU (x86_64) - winget install --id SoftwareFreedomConservancy.QEMU --exact")
    }
} else {
    Write-Host ("{0,-24} [MISSING - BOOT] (Required for QEMU launch)" -f "QEMU (x86_64)") -ForegroundColor Yellow
    $missingBoot.Add("QEMU (x86_64) - winget install --id SoftwareFreedomConservancy.QEMU --exact")
}

# OVMF UEFI firmware check
$ovmfCandidates = @()
if ($qemuExe) {
    $qemuDir = Split-Path -Parent $qemuExe
    $ovmfCandidates += (Join-Path $qemuDir "share\edk2-x86_64-code.fd")
    $ovmfCandidates += (Join-Path $qemuDir "share\OVMF_CODE.fd")
}
$ovmfCandidates += (Join-Path $repoRoot "boot\ovmf\edk2-x86_64-code.fd")
$ovmfCandidates += (Join-Path $repoRoot "boot\ovmf\OVMF_CODE.fd")
$ovmfFound = $ovmfCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1

if ($ovmfFound) {
    Write-Host ("{0,-24} [OK] Found UEFI firmware" -f "OVMF (UEFI)") -ForegroundColor Green
    Write-Host ("{0,-24} Path: {1}" -f "", $ovmfFound) -ForegroundColor DarkGray
} elseif ($usingWslQemu) {
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $wslOvmf = (& wsl -d $wslDistro -- bash -c "test -f /usr/share/OVMF/OVMF_CODE_4M.fd && echo /usr/share/OVMF/OVMF_CODE_4M.fd" 2>$null | Select-Object -First 1)
    $ErrorActionPreference = $prevPref
    if ($wslOvmf -match "OVMF_CODE") {
        Write-Host ("{0,-24} [OK] Found EDK2 UEFI firmware (via WSL $wslDistro)" -f "OVMF (UEFI)") -ForegroundColor Green
        Write-Host ("{0,-24} Path: $($wslOvmf.Trim())" -f "") -ForegroundColor DarkGray
    } else {
        Write-Host ("{0,-24} [MISSING - BOOT] (Install ovmf in WSL Ubuntu-D)" -f "OVMF (UEFI)") -ForegroundColor Yellow
        $missingBoot.Add("OVMF (UEFI) - install ovmf in WSL distribution '$wslDistro'")
    }
} else {
    Write-Host ("{0,-24} [MISSING - BOOT] (Bundled with QEMU or place in boot\ovmf\)" -f "OVMF (UEFI)") -ForegroundColor Yellow
    $missingBoot.Add("OVMF (UEFI) - edk2-x86_64-code.fd")
}

# Limine BOOTX64.EFI check
$limineEfi = Join-Path $repoRoot "boot\limine\v12.12.0\limine-binary\BOOTX64.EFI"
if (Test-Path -LiteralPath $limineEfi) {
    Write-Host ("{0,-24} [OK] Limine v12.12.0 staged" -f "Limine Bootloader") -ForegroundColor Green
    Write-Host ("{0,-24} Path: {1}" -f "", $limineEfi) -ForegroundColor DarkGray
} else {
    Write-Host ("{0,-24} [MISSING - BOOT] (Expected Limine v12.12.0 BOOTX64.EFI)" -f "Limine Bootloader") -ForegroundColor Yellow
    $missingBoot.Add("Limine v12.12.0 BOOTX64.EFI")
}

Write-Host ""
if ($missingRequired.Count -eq 0 -and $versionWarnings.Count -eq 0) {
    Write-Host "Required host toolchain status: READY" -ForegroundColor Green
} else {
    Write-Host "Required host toolchain status: INCOMPLETE" -ForegroundColor Red
    foreach ($item in $missingRequired) { Write-Host "  - Missing: $item" -ForegroundColor Red }
    foreach ($item in $versionWarnings) { Write-Host "  - Version issue: $item" -ForegroundColor Red }
}

if ($missingBoot.Count -gt 0) {
    Write-Host ""
    Write-Host "Boot / virtualization dependencies missing:" -ForegroundColor Yellow
    foreach ($item in $missingBoot) { Write-Host "  - $item" -ForegroundColor Yellow }
}

Write-Host ""
if ($missingRequired.Count -gt 0 -or $versionWarnings.Count -gt 0) {
    exit 1
}
exit 0
