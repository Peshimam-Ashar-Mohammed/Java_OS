# Kernel (`kernel/`)

**Status:** `Implemented; runtime verification is historical and could not be repeated in this workspace.** J-Core source includes CPU setup, memory, interrupts, tasks, IPC, and serial shell.

This directory contains **J-Core**, the independent x86_64 native operating system kernel for JavaOS.

## Submodules

| Path | Artifact ID | Status | Description |
| :--- | :--- | :--- | :--- |
| `j-core/` | `org.javaos:javaos-kernel` | `Implemented` (Bootstrap entry) | Freestanding Java entry (`JCoreEntry._start()`) and intrinsic contracts (`Cpu`, `PortIo`, `Serial`) lowered by J-AOT. |

## Bootstrap Entry

`org.javaos.kernel.JCoreEntry._start()` is compiled by `javac --release 21` into JVM bytecode, translated by **J-AOT** into native x86_64 machine code, packaged by **J-ELF** into a higher-half ELF64 binary (`build/kernel.elf`), and staged with **Limine** (`boot/limine/`) via **J-Tools** (`tools/image-builder`).

## Planned Responsibilities (Phase 5+)

- Global Descriptor Table (GDT) and Task State Segment (TSS).
- Interrupt Descriptor Table (IDT) and CPU exception handlers.
- Structured kernel diagnostic logging and panic handler.
- Timer initialization and hardware abstraction layer.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Boot Process](../docs/BOOT_PROCESS.md)
- [Roadmap](../docs/ROADMAP.md)
