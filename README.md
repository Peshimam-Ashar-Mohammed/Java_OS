# ZenJavaOS

ZenJavaOS is an independent, Java-first x86_64 operating system. Its goal is a calm, fast, lightweight everyday desktop with user control, no advertising, no forced AI, and no unnecessary background services.

The current repository boots to a purple framebuffer desktop with a live J-Shell terminal, Apps launcher, and read-only system Settings panel. JavaOS is still an early desktop foundation: storage, files, networking, and app installation are not implemented. Mouse hardware initialization and IRQ12 routing work in QEMU; complete pointer and window interaction still needs end-to-end verification. See [docs/GRAPHICS.md](docs/GRAPHICS.md), [docs/TECHNICAL_AUDIT.md](docs/TECHNICAL_AUDIT.md), and [docs/ROADMAP.md](docs/ROADMAP.md).

## Architecture

UEFI and Limine load the native ELF64 J-Core kernel. Custom implementation is Java 21, compiled by J-AOT and packaged/validated with J-ELF. JVM-X is an independent runtime foundation; J-Memory contains memory-management foundations. No Linux guest kernel or embedded JVM is used.

Six Maven modules are active: J-ELF, JVM-X, J-AOT, J-Memory, J-Core, and the ESP image builder. J-Core requests a Limine RGB framebuffer and renders a purple desktop with the graphical J-Shell terminal, Apps launcher, and live read-only system information. PS/2 mouse initialization and IRQ12 routing are integrated; see the verification limits in [docs/GRAPHICS.md](docs/GRAPHICS.md). Storage/filesystem, networking, Wi-Fi, user applications, and a full application desktop are not implemented.

## Build and test

Requirements: Windows 11, JDK 21+, Maven 3.9+, and Git. Run from the repository root:

```powershell
mvn clean test
mvn clean package
.\scripts\build-kernel.ps1
.\scripts\boot-smoke-test.ps1
```

The first two commands run host tests and package Maven modules. Kernel image building creates `build\kernel.elf` and `build\esp`. The smoke test needs native Windows QEMU and OVMF. Host tests do not replace QEMU runtime verification.

## VS Code

Open **Terminal → Run Task...** and select:

- **ZenJavaOS: Run Desktop** — build, then boot the graphical desktop in an interactive QEMU window; COM1 output is logged under `build\serial.log`.
- **ZenJavaOS: Run Interactive Serial** — build, then attach serial input/output to the terminal.
- **ZenJavaOS: Build**, **ZenJavaOS: Test**, **ZenJavaOS: Debug**, **ZenJavaOS: Clean**, or **ZenJavaOS: Build Release Image**.
- **ZenJavaOS: Smoke Test** runs a separate headless input/boot check.

The interactive task needs native QEMU and OVMF. QEMU 11.2.0 and OVMF are installed under `C:\Program Files\qemu` (QEMU is not on PATH); the scripts detect this location. No WSL distribution is installed.

The release task stages `kernel.elf`, the Limine ESP directory, and SHA-256 checksums under ignored `build\release\ZenJavaOS-v0.6`. It does not produce a raw disk image or ISO.

For a fast rebuild when Maven outputs already exist, `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/build-kernel.ps1 -SkipMaven` skips the Maven phase. The smoke script also accepts `-SkipBuild` to test an already staged ESP.

## Current shell

The kernel shell has `help`, `clear`, `info`, `tasks`, `ps`, `mem`, `heap`, `uptime`, `echo`, `ipc`, `version`, `reboot`, and `shutdown`. The console source includes backspace, cursor editing, and a four-entry history. A fresh UEFI/Limine QEMU smoke test exercised the shell and PS/2 input. The ANSI-capable prompt uses the primary purple token and unknown-command errors use the red token.

The QEMU capture is [docs/images/zenjavaos-desktop-v02.png](docs/images/zenjavaos-desktop-v02.png). The VS Code task **ZenJavaOS: Run Desktop** launches native graphical QEMU with OVMF and the staged Limine ESP.

## Project guidance

Read [AGENTS.md](AGENTS.md) before repository work. The reusable repository skill is in `.agents/skills/zenjavaos-engineering/SKILL.md`.
