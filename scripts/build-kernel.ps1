<#
.SYNOPSIS
    Compiles the J-Core Java kernel via J-AOT and J-ELF and stages a UEFI/Limine ESP directory.

.DESCRIPTION
    Pure Java 21 pipeline (no C, C++, or Python):
      1. Builds Maven modules (javac --release 21) if needed.
      2. Runs J-AOT (org.javaos.aot.JAotMain) on JCoreEntry.class -> build\kernel.elf.
      3. Runs J-Tools (org.javaos.tools.image.ImageBuilderMain) -> build\esp\.
#>

[CmdletBinding()]
param(
    [switch]$SkipMaven
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot
try {
    Write-Host ""
    Write-Host "=== JavaOS Kernel Image Build ===" -ForegroundColor Magenta

    if (-not $SkipMaven) {
        Write-Host "[1/3] Compiling JavaOS Maven modules..." -ForegroundColor Cyan
        & mvn --batch-mode test-compile
        if ($LASTEXITCODE -ne 0) {
            throw "Maven compile failed (exit code $LASTEXITCODE)"
        }
    }

    $elfClasses  = Join-Path $repoRoot "elf\javaos-elf\target\classes"
    $jvmxClasses = Join-Path $repoRoot "runtime\jvm-x\target\classes"
    $aotClasses  = Join-Path $repoRoot "compiler\javaos-aot\target\classes"
    $imgClasses  = Join-Path $repoRoot "tools\image-builder\target\classes"
    $entryClass  = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\JCoreEntry.class"
    $pmmClass    = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\mem\BareMetalPmm.class"
    $vmmClass    = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\mem\BareMetalVmm.class"
    $heapClass   = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\mem\JHeap.class"
    $ctrClass    = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\runtime\Counter.class"
    $dctrClass   = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\runtime\DoubleCounter.class"
    $irqClass    = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\interrupt\Interrupts.class"
    $apicClass   = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\interrupt\LocalApic.class"
    $timerClass  = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\interrupt\ApicTimer.class"
    $bodyClass   = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\task\KernelTaskBody.class"
    $taskMgrCls  = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\task\TaskManager.class"
    $schedClass  = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\task\Scheduler.class"
    $alphaClass  = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\task\AlphaTask.class"
    $betaClass   = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\task\BetaTask.class"
    $gammaClass  = Join-Path $repoRoot "kernel\j-core\target\classes\org\javaos\kernel\task\GammaTask.class"
    $limineEfi   = Join-Path $repoRoot "boot\limine\v12.12.0\limine-binary\BOOTX64.EFI"
    $buildDir    = Join-Path $repoRoot "build"
    $kernelElf   = Join-Path $buildDir "kernel.elf"
    $espDir      = Join-Path $buildDir "esp"

    $kernelClasses = @(
        $entryClass, $pmmClass, $vmmClass, $heapClass, $ctrClass, $dctrClass,
        $irqClass, $apicClass, $timerClass, $bodyClass, $taskMgrCls, $schedClass,
        $alphaClass, $betaClass, $gammaClass
    )
    foreach ($required in @($elfClasses, $jvmxClasses, $aotClasses, $imgClasses) + $kernelClasses) {
        if (-not (Test-Path -LiteralPath $required)) {
            throw "Required build output not found: $required. Run without -SkipMaven."
        }
    }
    if (-not (Test-Path -LiteralPath $limineEfi)) {
        throw "Limine BOOTX64.EFI not found at: $limineEfi"
    }

    New-Item -ItemType Directory -Force -Path $buildDir | Out-Null

    Write-Host "[2/3] Running J-AOT compiler (Java bytecode -> x86_64 ELF64)..." -ForegroundColor Cyan
    & java -cp "$elfClasses;$jvmxClasses;$aotClasses" org.javaos.aot.JAotMain "org/javaos/kernel/JCoreEntry" "_start" $kernelElf @kernelClasses
    if ($LASTEXITCODE -ne 0) {
        throw "J-AOT compilation failed (exit code $LASTEXITCODE)"
    }

    Write-Host "[3/3] Staging UEFI/Limine ESP directory via J-Tools..." -ForegroundColor Cyan
    if (Test-Path -LiteralPath $espDir) {
        Remove-Item -Recurse -Force -LiteralPath $espDir
    }
    & java -cp "$elfClasses;$imgClasses" org.javaos.tools.image.ImageBuilderMain $kernelElf $limineEfi $espDir
    if ($LASTEXITCODE -ne 0) {
        throw "ESP staging failed (exit code $LASTEXITCODE)"
    }

    Write-Host ""
    Write-Host "KERNEL IMAGE READY: $espDir" -ForegroundColor Green
    Write-Host ""
}
finally {
    Pop-Location
}
