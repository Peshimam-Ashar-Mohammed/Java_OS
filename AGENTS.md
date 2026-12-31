# ZenJavaOS repository guidance

## Product direction

ZenJavaOS is an independent, Java-first x86_64 operating system. The product goal is a fast, calm, lightweight desktop with user control, no ads, no forced AI, and few background services. Prefer practical milestones that unlock boot reliability, persistent files, applications, networking, and a usable desktop. Do not claim a capability until implementation and suitable runtime evidence exist.

## Architecture constraints

- Preserve the current UEFI → Limine → J-Core ELF64 architecture and Java 21 host/kernel pipeline (J-AOT, J-ELF, JVM-X, J-Memory).
- Do not introduce Linux as the guest kernel or embed an existing JVM.
- Write custom OS functionality in Java. Low-level assembly is acceptable only where CPU entry, interrupt handling, or privilege transitions require it; document the boundary.
- Reject unsupported compiler bytecodes explicitly. Keep hardware-facing code small and test both models and QEMU behavior where available.
- Do not remove working functionality to make a feature easier.

## Workflow

- Read relevant modules and tests before editing. Check `git status` first and preserve user changes.
- Windows is the primary host. Use JDK 21+, Maven 3.9+, and PowerShell scripts under `scripts/`.
- `mvn clean test` runs host tests; `scripts/build-kernel.ps1` builds the J-AOT ELF and Limine ESP. QEMU boot and device behavior need separate runtime verification.
- Use `.vscode/tasks.json` for the supported build, run, test, debug, clean, and release entry points. Keep interactive serial input attached to a terminal.
- Keep generated output under ignored `build/` or module `target/` directories.
- Update docs when implementation status or workflow changes. Do not commit or push unless explicitly requested.

## Current limits

The current kernel has no persistent block storage/filesystem, isolated user processes, network stack/Wi-Fi, or graphical desktop. Host tests passing do not establish these features or prove a QEMU boot. Record missing tools and unverified behavior clearly.
