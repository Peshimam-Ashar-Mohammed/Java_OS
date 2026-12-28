<#
.SYNOPSIS
    Checks the local Windows 11 development environment for JavaOS.

.DESCRIPTION
    Verifies availability and versions of Java, javac, Apache Maven, Git, and QEMU.
    Reports missing dependencies without installing any software automatically.
#>

[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"

function Get-ToolVersionLine {
    param(
        [Parameter(Mandatory = $true)][string]$CommandName,
        [Parameter(Mandatory = $true)][string[]]$Arguments
    )

    $previousPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = "Continue"
        $output = & $CommandName @Arguments 2>&1
        $firstLine = ($output | ForEach-Object { $_.ToString().Trim() } | Where-Object { $_ -ne "" } | Select-Object -First 1)
        return $firstLine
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
    @{ Name = "Java (java)";            Cmd = "java";               Args = @("-version"); RequiredNow = $true;  Note = "Required: JDK 21+";           Match = 'version "(\d+)' ; MinMajor = 21 },
    @{ Name = "Java Compiler (javac)";  Cmd = "javac";              Args = @("-version"); RequiredNow = $true;  Note = "Required: JDK 21+";           Match = 'javac\s+(\d+)' ; MinMajor = 21 },
    @{ Name = "Apache Maven (mvn)";     Cmd = "mvn";                Args = @("-version"); RequiredNow = $true;  Note = "Required: Maven 3.9+";        Match = 'Apache Maven\s+(\d+)\.(\d+)'; MinMajor = 3; MinMinor = 9 },
    @{ Name = "Git (git)";              Cmd = "git";                Args = @("--version");RequiredNow = $true;  Note = "Required for version control";Match = $null; MinMajor = 0 },
    @{ Name = "QEMU (x86_64)";          Cmd = "qemu-system-x86_64"; Args = @("--version");RequiredNow = $false; Note = "Required starting Phase 4";   Match = $null; MinMajor = 0 }
)

$missingRequired = New-Object System.Collections.Generic.List[string]
$missingOptional = New-Object System.Collections.Generic.List[string]
$versionWarnings = New-Object System.Collections.Generic.List[string]

foreach ($check in $checks) {
    $cmdInfo = Get-Command $check.Cmd -ErrorAction SilentlyContinue
    if ($null -eq $cmdInfo) {
        $tag = if ($check.RequiredNow) { "[MISSING - REQUIRED]" } else { "[MISSING - OPTIONAL]" }
        $color = if ($check.RequiredNow) { "Red" } else { "Yellow" }
        Write-Host ("{0,-22} {1} ({2})" -f $check.Name, $tag, $check.Note) -ForegroundColor $color

        if ($check.RequiredNow) {
            $missingRequired.Add("$($check.Name) - $($check.Note)")
        } else {
            $missingOptional.Add("$($check.Name) - $($check.Note)")
        }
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
        Write-Host ("{0,-22} [OK] {1}" -f $check.Name, $versionLine) -ForegroundColor Green
    } else {
        Write-Host ("{0,-22} [OUTDATED] {1} ({2})" -f $check.Name, $versionLine, $check.Note) -ForegroundColor Red
        $versionWarnings.Add("$($check.Name) - detected '$versionLine' ($($check.Note))")
    }

    Write-Host ("{0,-22} Path: {1}" -f "", $cmdInfo.Source) -ForegroundColor DarkGray
}

Write-Host ""
if ($missingRequired.Count -eq 0 -and $versionWarnings.Count -eq 0) {
    Write-Host "Required host toolchain status: READY" -ForegroundColor Green
} else {
    Write-Host "Required host toolchain status: INCOMPLETE" -ForegroundColor Red
    foreach ($item in $missingRequired) {
        Write-Host "  - Missing: $item" -ForegroundColor Red
    }
    foreach ($item in $versionWarnings) {
        Write-Host "  - Version issue: $item" -ForegroundColor Red
    }
}

if ($missingOptional.Count -gt 0) {
    Write-Host ""
    Write-Host "Optional / future phase dependencies not found:" -ForegroundColor Yellow
    foreach ($item in $missingOptional) {
        Write-Host "  - $item" -ForegroundColor Yellow
    }
}

Write-Host ""
Write-Host "Note: This script does not install software automatically." -ForegroundColor DarkGray
Write-Host ""

if ($missingRequired.Count -gt 0 -or $versionWarnings.Count -gt 0) {
    exit 1
}

exit 0
