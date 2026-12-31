# Kernel (`kernel/`)

**Status:** `Tested` (Phase 5 foundations verified in native Windows QEMU 11.2.0: GDT, 256-entry IDT, live `#BP` exception catch/resume, compiled loops/arithmetic/calls, CR3, Limine HHDM & memmap)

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
