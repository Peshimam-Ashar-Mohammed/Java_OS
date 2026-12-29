<#
.SYNOPSIS
    Builds and tests the JavaOS Maven multi-module project.

.DESCRIPTION
    Executes Maven from the repository root, stops immediately on failure,
    and prints clear build status output.

.PARAMETER Package
    Runs 'mvn clean package' instead of 'mvn clean test'.

.PARAMETER CompileOnly
    Runs 'mvn test-compile' without running tests.

.PARAMETER SkipTests
    Adds '-DskipTests' to the Maven invocation.
#>

[CmdletBinding()]
param(
    [switch]$Package,
    [switch]$CompileOnly,
    [switch]$SkipTests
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

$mavenGoals = if ($CompileOnly) {
    @("test-compile")
} elseif ($Package) {
    @("clean", "package")
} else {
    @("clean", "test")
}
if ($SkipTests -and -not $CompileOnly) {
    $mavenGoals += "-DskipTests"
}

Write-Host ""
Write-Host "=== JavaOS Build ===" -ForegroundColor Magenta
Write-Host "Repository: $repoRoot" -ForegroundColor DarkGray
Write-Host "Command:    mvn $($mavenGoals -join ' ')" -ForegroundColor DarkGray
Write-Host ""

Push-Location $repoRoot
try {
    & mvn @mavenGoals
    $exitCode = $LASTEXITCODE
}
finally {
    Pop-Location
}

Write-Host ""
if ($exitCode -ne 0) {
    Write-Host "BUILD FAILED (exit code: $exitCode)" -ForegroundColor Red
    exit $exitCode
}

Write-Host "BUILD SUCCEEDED" -ForegroundColor Green
Write-Host ""
exit 0
