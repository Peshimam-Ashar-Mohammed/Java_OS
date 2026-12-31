# ZenJavaOS repository audit

Audit date: 2026-12-31. This records the current Windows workspace and the v0.2 graphical-terminal milestone.

## Repository and build

- The repository has six active Maven modules: J-ELF, JVM-X, J-AOT, J-Memory, J-Core, and the ESP image builder.
- `drivers/`, `filesystem/`, and `networking/` remain planned areas without implementation modules. There is no persistent storage or application loader.
- J-AOT compiles a constrained Java bytecode subset to x86-64. It is not a general Java compiler; unsupported instructions remain hard errors.
- `mvn test` passed across the seven-project reactor (including the parent project). The new AOT string-length/character-access and bitmap-font tests passed.
- `scripts/build-kernel.ps1 -SkipMaven` generated `build/kernel.elf` and staged the Limine ESP at `build/esp`.

## Implemented source areas

- J-ELF: ELF64 models, writer, validator, and image builder.
- J-AOT: class parser and native code emission for the supported Java subset, including bounded NUL-terminated string `length()` and ASCII `charAt()` access needed by the bitmap font.
- J-Core: Limine entry, CPU descriptor/interrupt paths, serial, ACPI/IOAPIC/APIC timer, PS/2 keyboard and COM1 receive paths, scheduler, IPC primitives, heap foundations, serial shell, framebuffer drawing primitives, bitmap font, and a graphical terminal.
- J-Memory and JVM-X: allocator/paging models and runtime metadata foundations. These do not establish full hardware isolation, garbage collection, or a complete Java runtime.
- J-Shell commands include help, clear, info, tasks, ps, mem, heap, uptime, echo, ipc, version, reboot, and shutdown.

## Boot and interaction evidence

- `scripts/boot-smoke-test.ps1 -SkipBuild` passed in native QEMU after a fresh UEFI/Limine boot. All 22 expected shell/serial markers passed, including commands injected through the real PS/2 IRQ1 path.
- The boot emitted `[GFX] desktop rendered 1280x800 RGB32 terminal=ready` and reached the prompt without a trap.
- The screenshot [zenjavaos-desktop-v02.png](images/zenjavaos-desktop-v02.png) was captured from a live QEMU display. It shows the purple desktop and graphical J-Shell terminal.
- `Console` preserves COM1 output and mirrors shell-context output to the graphical terminal. The PS/2 and serial paths feed the existing shared shell input stream.

## Product gaps and shortest sound path

The graphical terminal is useful for basic shell interaction, but JavaOS is not yet an everyday desktop OS. Mouse input and IRQ12 routing, pointer/focus/window actions, persistent storage, filesystem operations, process isolation, application lifecycle, networking, Wi-Fi, browser support, and install/update/remove flows are not implemented.

The shortest technically sound route toward everyday use is:

1. Finish a bounded input/UI foundation with verified PS/2 auxiliary mouse events and actual pointer actions.
2. Add QEMU VirtIO block I/O, then a small persistent filesystem with shell-backed file operations.
3. Establish the user/kernel boundary and application loading/lifecycle before adding installable applications.
4. Add a tested virtual network path and configuration surfaces; treat Wi-Fi as its own hardware/firmware effort.
5. Build a minimal desktop shell around working terminal, file, settings, and app operations.
6. Evaluate browser feasibility only after graphics, networking, TLS, storage, and application/runtime requirements are measurable.

Keep the Java-first independent-kernel architecture. Do not expose decorative controls as functioning UI or claim support without a runtime acceptance test.
