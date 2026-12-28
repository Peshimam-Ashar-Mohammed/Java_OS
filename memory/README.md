# Memory Management (`memory/`)

**Status:** `Planned`

This directory will contain the physical, virtual, and heap memory management subsystems for J-Core.

## Purpose

Provide safe, deterministic, and isolated memory management on x86_64 hardware without relying on an external C runtime or standard `malloc`.

## Planned Responsibilities (Phase 6)

- Parse and track the physical memory map supplied by the Limine bootloader.
- Physical frame allocator (page-granularity bitmap or buddy/freelist design).
- x86_64 4-level paging (`PML4` → `PDPT` → `PD` → `PT`) management and address-space isolation.
- Higher-half kernel mapping and guard pages.
- Kernel heap allocator supporting early freestanding allocations and eventual JVM-X heap backing.
- Explicit bounds and safety contracts around raw address manipulation.

## Dependencies

- `kernel/` (interrupts, page fault handling, panic reporting)
- `boot/` (Limine memory map request)

## Note

This directory is currently documentation-only and is not yet registered as a Maven module. No memory management code exists yet.

## Related Documentation

- [Memory Management Design](../docs/MEMORY_MANAGEMENT.md)
- [Architecture](../docs/ARCHITECTURE.md)
- [Roadmap](../docs/ROADMAP.md)
