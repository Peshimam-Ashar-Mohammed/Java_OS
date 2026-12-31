# ZenJavaOS

ZenJavaOS is an independent, Java-first x86_64 operating system. Its goal is a calm, fast, lightweight everyday desktop with user control, no advertising, no forced AI, and no unnecessary background services.

The current repository is at a kernel and serial-shell milestone. It is not yet a desktop operating system. The latest source audit is [docs/TECHNICAL_AUDIT.md](docs/TECHNICAL_AUDIT.md); the product path is [docs/ROADMAP.md](docs/ROADMAP.md).

## Architecture

UEFI and Limine load the native ELF64 J-Core kernel. Custom implementation is Java 21, compiled by J-AOT and packaged/validated with J-ELF. JVM-X is an independent runtime foundation; J-Memory contains memory-management foundations. No Linux guest kernel or embedded JVM is used.

Six Maven modules are active: J-ELF, JVM-X, J-AOT, J-Memory, J-Core, and the ESP image builder. Storage/filesystem, networking, user applications, Wi-Fi, and graphical desktop are not implemented.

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

- **ZenJavaOS: Run Interactive** — build, then attach serial input/output to the terminal.
- **ZenJavaOS: Run** — build, then open the QEMU graphical window; COM1 output is logged under `build\serial.log`.
- **ZenJavaOS: Build**, **ZenJavaOS: Test**, **ZenJavaOS: Debug**, **ZenJavaOS: Clean**, or **ZenJavaOS: Build Release Image**.
- **ZenJavaOS: Boot Smoke Test** runs a separate headless input/boot check.

The interactive task needs native QEMU and OVMF. QEMU 11.2.0 and OVMF are installed under `C:\Program Files\qemu` (QEMU is not on PATH); the scripts detect this location. No WSL distribution is installed.

The release task stages `kernel.elf`, the Limine ESP directory, and SHA-256 checksums under ignored `build\release\ZenJavaOS-v0.6`. It does not produce a raw disk image or ISO.

## Current shell

The kernel shell has `help`, `clear`, `info`, `tasks`, `ps`, `mem`, `heap`, `uptime`, `echo`, `ipc`, `version`, `reboot`, and `shutdown`. The console source includes backspace, cursor editing, and a four-entry history. A fresh UEFI/Limine QEMU smoke test exercised the shell and PS/2 input; the interactive task is currently left running at the prompt.

## Project guidance

Read [AGENTS.md](AGENTS.md) before repository work. The reusable repository skill is in `.agents/skills/zenjavaos-engineering/SKILL.md`.
