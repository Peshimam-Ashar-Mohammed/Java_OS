<#
.SYNOPSIS
    Displays the latest JavaOS COM1 serial boot log.
#>

[CmdletBinding()]
param()

$repoRoot = Split-Path -Parent $PSScriptRoot
$logFile  = Join-Path $repoRoot "build\serial.log"

if (-not (Test-Path -LiteralPath $logFile)) {
    Write-Host "No boot log found at $logFile." -ForegroundColor Yellow
    Write-Host "Build and launch JavaOS first using:" -ForegroundColor Yellow
    Write-Host "  .\scripts\build-kernel.ps1" -ForegroundColor Gray
    Write-Host "  .\scripts\run-qemu.ps1" -ForegroundColor Gray
    exit 1
}

Write-Host ""
Write-Host "=== JavaOS Boot Log ($logFile) ===" -ForegroundColor Magenta
Get-Content -LiteralPath $logFile
Write-Host ""
