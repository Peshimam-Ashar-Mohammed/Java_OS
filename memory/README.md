# Memory Management (`memory/`)

**Status:** `In Progress.** J-Memory host models and J-Core allocator/paging foundations are present. Fresh QEMU verification was unavailable in this workspace.

This directory contains **J-Memory**, the physical and virtual memory management subsystem for JavaOS.

## Submodules

| Path | Artifact ID | Status | Description |
| :--- | :--- | :--- | :--- |
| `j-memory/` | `org.javaos:javaos-memory` | `Tested` (Host-verified) | Limine memory map models, bitmap 4 KiB `PhysicalFrameAllocator`, and x86_64 4-level paging models (`VirtualAddress`, `PageTableFlags`, `PageTableEntry`, `PageTable`). |

## Implemented & Tested (6 JUnit 5 tests)

- **Physical Memory Manager (`org.javaos.memory.pmm`):**
  - `LimineMemmapType` & `LimineMemmapEntry` matching official `limine.h`.
  - `PhysicalFrameAllocator`: bitmap allocator reserving frame `0` permanently, aligning `USABLE` regions inward to 4 KiB boundaries, and rejecting misaligned, out-of-range, and double-free operations.
- **Virtual Memory Foundations (`org.javaos.memory.vmm`):**
  - `VirtualAddress`: canonical 48-bit validation + `PML4/PDPT/PD/PT` index and offset extraction.
  - `PageTableFlags`, `PageTableEntry`, and 512-entry `PageTable`.

## Live QEMU Verification

During Phase 5 boot, `JCoreEntry` queries Limine's real `limine_memmap_request` and `limine_hhdm_request` responses plus active `CR3`:
- `CR3 (PML4 phys) = 0x000000000D990000`
- `Limine HHDM offset = 0xFFFF800000000000`
- `Limine memmap entries = 36`
- `Total usable memory = 200 MiB` (256 MiB VM)

## Planned Next

- Compile PMM and page-table mapper into bare-metal J-Core code once J-AOT adds arrays and 64-bit `long` arithmetic.
- Kernel heap allocator and guard pages.

## Related Documentation

- [Memory Management Design](../docs/MEMORY_MANAGEMENT.md)
- [Architecture](../docs/ARCHITECTURE.md)
- [Roadmap](../docs/ROADMAP.md)
