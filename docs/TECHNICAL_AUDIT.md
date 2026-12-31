# ZenJavaOS repository audit

Audit date: 2026-12-31. This records repository inspection and commands run in the current Windows workspace, including a fresh native QEMU UEFI/Limine smoke test.

## Repository and build

- Branch: `main`; recent commits end with phase 9 (ACPI/IOAPIC, PS/2 keyboard, IPC, J-Console/J-Shell). The working tree was clean at the start of this task.
- Six active Maven modules: `elf/javaos-elf`, `runtime/jvm-x`, `compiler/javaos-aot`, `memory/j-memory`, `kernel/j-core`, and `tools/image-builder`.
- `drivers/`, `filesystem/`, and `networking/` have documentation but no implementation modules. `J-Core` now has a small framebuffer renderer. There is still no persistent storage or application loader.
- `mvn clean test`: passed, 51 tests, zero failures/errors/skips.
- `mvn clean package`: passed after adding the heap/version shell parser cases, 51 tests, six module JARs.
- `scripts/build-kernel.ps1 -SkipMaven`: passed. J-AOT emitted `build/kernel.elf` and J-Tools staged the Limine ESP in `build/esp`.
- The build pipeline invokes ELF validation during ESP staging. The EFI file and kernel are generated artifacts, ignored by Git.

## Implemented source areas

- `J-ELF`: ELF64 headers, program/section models, writer, validator, and image builder, with unit tests.
- `J-AOT`: class parser and x86-64 code emission for a constrained Java bytecode subset. It is not a general Java compiler; unsupported instructions must remain hard errors.
- `J-Core`: Limine entry, GDT/IDT/TSS structures, exception/interrupt paths, serial, ACPI/IOAPIC/APIC timer, PS/2 and COM1 receive paths, task scheduler, IPC primitives, heap foundations, serial shell, and static RGB32 framebuffer scene.
- `J-Memory` and JVM-X currently provide allocator/paging models and runtime metadata foundations. Their tests do not establish full hardware isolation, garbage collection, or a complete Java runtime.
- Shell source supports help, clear, info, tasks, ps, mem, uptime, echo, ipc, reboot, and shutdown. This task added `heap` and `version` commands and parser regression coverage. The console has backspace, cursor movement, ANSI arrow handling, and a four-entry command history implementation.

## Boot and interaction verification status

- The Windows host has Java 21.0.11, Maven 3.9.11, Git, native QEMU 11.2.0 at `C:\Program Files\qemu`, and OVMF. QEMU is not on `PATH`, but the Windows scripts also check its standard install location.
- `wsl --status` reports no installed WSL distributions. The WSL fallback is unavailable, but native QEMU is present.
- `scripts/boot-smoke-test.ps1 -SkipBuild` passed in native QEMU. It verified 22 expected serial/shell markers, including the graphics marker, after UEFI/Limine boot, and injected keyboard commands through the QEMU monitor to exercise the actual PS/2 IRQ path.
- The VS Code `ZenJavaOS: Run Interactive` task is currently running in the shared workspace, showing a live `javaos>` shell. `help` was entered and returned the command list.
- User-visible tasks are provided for build, graphical run, interactive serial run, test, debug, clean, release staging, and a separate headless smoke test. The interactive serial task is running in the current workspace.
- The release task stages an ELF plus an ESP directory and SHA-256 checksums. Checksum verification passed. It does not produce a raw disk image or ISO.

## Important gaps

1. No GDB attach was performed. The smoke test did verify a fresh boot, typed shell commands, APIC timer/scheduler counters, IPC counters, and keyboard IRQ input.
2. Storage, block-device discovery, filesystem operations, persistence across reboots, user mode, address-space isolation, and system calls are not implemented.
3. Networking, Wi-Fi, graphical input, a desktop shell, application packaging, and browser support are not implemented. The first static framebuffer scene is described in [GRAPHICS.md](GRAPHICS.md).
4. The J-AOT supported bytecode set is limited. Expanding it requires explicit compiler tests and generated-binary/runtime checks.
5. No WSL distro is installed, so only the native Windows QEMU path is available on this host.
6. No graphical terminal, UI event routing, pointer, launcher actions, or window manager exists. The dock is decorative.

## First graphical output (2026-12-31)

- `mvn clean test`: passed, 51 tests.
- J-AOT kernel build and Limine ESP staging passed after the framebuffer request and renderer were added.
- `scripts/boot-smoke-test.ps1 -SkipBuild`: passed all 22 expected markers. The boot reports `[GFX] desktop rendered 1280x800 RGB32` before the existing shell starts.
- A QEMU monitor screenshot is saved at [images/zenjavaos-first-framebuffer.png](images/zenjavaos-first-framebuffer.png).
- Evidence establishes framebuffer detection, mode/dimensions, static pixels, and preserved shell/PS/2 command path. It does not establish GUI input or desktop interaction.

## Product path

The shortest sound path to useful desktop computing is: reliable repeatable boot/run workflow â†’ persistent block I/O and filesystem â†’ user/kernel boundary and application lifecycle â†’ a small supported driver set and networking â†’ framebuffer and graphical input â†’ minimal desktop shell and settings â†’ app install/update/remove format â†’ browser-capable application/runtime work. Wi-Fi and mainstream browser compatibility are substantial later milestones, not near-term claims. Each stage must have an observable runtime acceptance test before proceeding.
