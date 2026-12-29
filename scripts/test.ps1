<#
.SYNOPSIS
    Runs JavaOS JUnit 5 tests through Apache Maven.

.DESCRIPTION
    Executes the full multi-module Maven test suite or a single test class/method.
    Stops immediately on failure and prints clear status output.

.PARAMETER Test
    Optional Surefire test selector (e.g. 'Elf64HeaderTest' or 'Elf64HeaderTest#rejectsInvalidHeaderSize').

.PARAMETER Module
    Optional Maven module path (e.g. 'elf/javaos-elf').
#>

[CmdletBinding()]
param(
    [string]$Test,
    [string]$Module
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$pomPath = Join-Path $repoRoot "pom.xml"

if (-not (Test-Path -LiteralPath $pomPath)) {
    Write-Host "ERROR: pom.xml not found at $pomPath" -ForegroundColor Red
    exit 1
}

$mvnCmd = Get-Command "mvn" -ErrorAction SilentlyContinue
if ($null -eq $mvnCmd) {
    Write-Host "ERROR: Apache Maven ('mvn') not found in PATH. Run .\scripts\check-environment.ps1 for details." -ForegroundColor Red
    exit 1
}

$mavenArgs = @("test")
if ($Module) {
    $mavenArgs += @("-pl", $Module)
}
if ($Test) {
    $mavenArgs += @("-Dtest=$Test", "-DfailIfNoTests=false")
}

Write-Host ""
Write-Host "=== JavaOS Test Runner ===" -ForegroundColor Magenta
Write-Host "Repository: $repoRoot" -ForegroundColor DarkGray
Write-Host "Command:    mvn $($mavenArgs -join ' ')" -ForegroundColor DarkGray
Write-Host ""

Push-Location $repoRoot
try {
    & mvn @mavenArgs
    $exitCode = $LASTEXITCODE
}
finally {
    Pop-Location
}

Write-Host ""
if ($exitCode -ne 0) {
    Write-Host "TESTS FAILED (exit code: $exitCode)" -ForegroundColor Red
    exit $exitCode
}

Write-Host "TESTS PASSED" -ForegroundColor Green
Write-Host ""
exit 0
