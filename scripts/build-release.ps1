<#
.SYNOPSIS
    Builds JavaOS and stages a checksummed UEFI release candidate.

.DESCRIPTION
    Produces the kernel ELF and Limine EFI System Partition directory under
    build\release\ZenJavaOS-v0.6. The ESP directory can be launched with the
    QEMU FAT directory drive used by scripts\run-qemu.ps1.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot
$releaseDir = Join-Path $repoRoot "build\release\ZenJavaOS-v0.6"

& (Join-Path $PSScriptRoot "build-kernel.ps1")
if ($LASTEXITCODE -ne 0) { throw "Kernel image build failed (exit code $LASTEXITCODE)" }

if (Test-Path -LiteralPath $releaseDir) {
    Remove-Item -Recurse -Force -LiteralPath $releaseDir
}
New-Item -ItemType Directory -Force -Path $releaseDir | Out-Null
Copy-Item -LiteralPath (Join-Path $repoRoot "build\kernel.elf") -Destination $releaseDir
Copy-Item -Recurse -LiteralPath (Join-Path $repoRoot "build\esp") -Destination (Join-Path $releaseDir "esp")

@"
JavaOS v0.6 release candidate
Architecture: x86_64
Boot: UEFI with Limine
Kernel: kernel.elf (J-AOT generated ELF64)
Boot files: esp\EFI\BOOT\BOOTX64.EFI, esp\boot\kernel.elf, esp\EFI\BOOT\limine.conf

Run with native QEMU and OVMF from the repository using:
  powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run-qemu.ps1

This candidate contains the staged EFI System Partition directory used by the
QEMU FAT directory drive. A standalone raw disk image and ISO are not produced.
"@ | Set-Content -LiteralPath (Join-Path $releaseDir "README.txt") -Encoding UTF8

$checksums = Get-ChildItem -LiteralPath $releaseDir -Recurse -File |
    Where-Object { $_.Name -ne "SHA256SUMS.txt" } |
    Sort-Object { $_.FullName.Substring($releaseDir.Length + 1) } |
    ForEach-Object {
        $relative = $_.FullName.Substring($releaseDir.Length + 1).Replace('\', '/')
        "$(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256 | Select-Object -ExpandProperty Hash)  $relative"
    }
$checksums | Set-Content -LiteralPath (Join-Path $releaseDir "SHA256SUMS.txt") -Encoding ASCII
Write-Host "ZenJavaOS release candidate staged at $releaseDir" -ForegroundColor Green
