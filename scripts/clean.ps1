<#
.SYNOPSIS
    Cleans Maven build outputs for JavaOS.

.DESCRIPTION
    Runs 'mvn clean' from the repository root and reports the result.
#>

[CmdletBinding()]
param()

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

Write-Host ""
Write-Host "=== JavaOS Clean ===" -ForegroundColor Magenta
Write-Host "Repository: $repoRoot" -ForegroundColor DarkGray
Write-Host "Command:    mvn clean" -ForegroundColor DarkGray
Write-Host ""

Push-Location $repoRoot
try {
    & mvn clean
    $exitCode = $LASTEXITCODE
}
finally {
    Pop-Location
}

Write-Host ""
if ($exitCode -ne 0) {
    Write-Host "CLEAN FAILED (exit code: $exitCode)" -ForegroundColor Red
    exit $exitCode
}

Write-Host "CLEAN SUCCEEDED" -ForegroundColor Green
Write-Host ""
exit 0
