# Kernel (`kernel/`)

**Status:** `Planned`

This directory will contain **J-Core**, the independent x86_64 native operating system kernel for JavaOS.

## Purpose

J-Core is the foundational execution layer loaded directly by the Limine bootloader after UEFI firmware handoff. It is written in a freestanding subset of Java and compiled ahead of time to native x86_64 machine code by J-AOT.

There is no Linux kernel or external hypervisor kernel underneath J-Core.

## Planned Responsibilities

- **Phase 4:** Minimal Limine-compatible ELF64 entry point and initial boot verification (e.g., serial output).
- **Phase 5:** CPU initialization and kernel foundations:
  - Global Descriptor Table (GDT) and Task State Segment (TSS)
  - Interrupt Descriptor Table (IDT) and exception/fault handlers
  - Early diagnostic logging (COM1 serial port)
  - Basic panic and halt path
  - Hardware timer initialization
- Define low-level hardware abstraction interfaces consumed by memory, scheduler, driver, and runtime subsystems.

## Dependencies

- `compiler/javaos-aot` (ELF64 generation and x86_64 code emission)
- `boot/` (Limine boot protocol handoff)
- `tools/image-builder` (bootable UEFI image assembly)

## Note

This directory is currently documentation-only and is not yet registered as a Maven module. No kernel source code has been written.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Boot Process](../docs/BOOT_PROCESS.md)
- [Roadmap](../docs/ROADMAP.md)
