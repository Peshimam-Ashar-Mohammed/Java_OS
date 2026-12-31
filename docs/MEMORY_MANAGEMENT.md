# Memory Management Design

**Status:** `Planned` (Phase 6 â€” no memory management code exists yet)

This document outlines the planned memory architecture for J-Core on x86_64 hardware.

---

## 1. Design Objectives

- Zero dependency on C `malloc`/`free` or a host operating system allocator.
- Strict separation between safe Java abstractions and raw physical/virtual address manipulation.
- Deterministic initialization using the physical memory map supplied by the Limine bootloader.
- Hardware-enforced memory protection via x86_64 4-level paging.
- Clear backing interface for the future JVM-X managed heap.

---

## 2. Planned Memory Layers

```mermaid
flowchart TB
    JVMX["JVM-X Managed Heap & GC (Phase 7)"]
    HEAP["Kernel Heap Allocator (Phase 6)"]
    VMM["Virtual Memory Manager / 4-Level Paging (Phase 6)"]
    PMM["Physical Frame Allocator â€” 4 KiB Frames (Phase 6)"]
    MAP["Limine Physical Memory Map (Phase 4)"]

    MAP --> PMM
    PMM --> VMM
    VMM --> HEAP
    HEAP --> JVMX
```

### Physical Memory Map (Limine Handoff)
- Limine provides a list of typed physical memory ranges (`USABLE`, `RESERVED`, `ACPI_RECLAIMABLE`, `BOOTLOADER_RECLAIMABLE`, `KERNEL_AND_MODULES`, `FRAMEBUFFER`, etc.).
- Only `USABLE` ranges are handed to the physical frame allocator. Firmware, ACPI, framebuffer, and kernel regions remain protected from allocation.

### Physical Frame Allocator (PMM)
- Manages 4 KiB physical frames.
- Initial design candidate: bitmap allocator for simplicity, low metadata overhead, and straightforward auditability.
- Must detect and fail on double-free or out-of-range frame releases.

### Virtual Memory Manager (VMM)
- Targets x86_64 4-level paging (`PML4` â†’ `PDPT` â†’ `PD` â†’ `PT`).
- Leverages Limine's Higher-Half Direct Map (HHDM) for safe kernel access to page-table frames and physical structures.
- Enforces page permissions (`R/W`, `NX` no-execute where supported, `U/S` user/supervisor).
- Places unmapped **guard pages** around kernel and task stacks to catch overflows via page faults instead of silent corruption.

### Kernel Heap Allocator
- Provides variable-sized aligned allocations for kernel data structures before and alongside JVM-X.
- Must track allocation boundaries explicitly and expose diagnostic statistics (used bytes, free bytes, fragmentation).

### JVM-X Heap (Phase 7)
- Requests contiguous virtual regions from J-Core's VMM/heap subsystem.
- Manages Java object lifetimes internally via tracing garbage collection rather than per-object kernel frees.

---

## 3. Safety Rules

- Raw addresses must be wrapped or clearly named (e.g., `PhysicalAddress` vs. `VirtualAddress` conventions) once low-level types are introduced.
- Every MMIO region must be mapped uncacheable/write-through as required by hardware specifications, never mixed with normal heap memory.
- Allocator invariants must be covered by host-side JUnit 5 unit tests using simulated memory arrays before running on bare metal.

---

## 4. Related Documents

- [Architecture](ARCHITECTURE.md)
- [Boot Process](BOOT_PROCESS.md)
- [Java Runtime Strategy](JAVA_RUNTIME.md)
- [Coding Standards](CODING_STANDARDS.md)
