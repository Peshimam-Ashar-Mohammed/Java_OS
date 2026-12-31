# Boot Process

**Status:** `Planned` (Design Specification â€” no bootable image or kernel exists yet)

This document describes the planned boot sequence from power-on to J-Core initialization on x86_64 hardware and under QEMU/OVMF.

---

## 1. End-to-End Boot Flow

```mermaid
sequenceDiagram
    participant FW as UEFI Firmware (OVMF)
    participant BL as Limine Bootloader
    participant KC as J-Core Native Kernel (ELF64)
    participant RT as JVM-X Runtime (Future)

    FW->>FW: Power-on, POST, initialize platform
    FW->>BL: Load EFI bootloader from ESP (BOOTX64.EFI)
    BL->>BL: Read limine.conf
    BL->>BL: Locate and validate J-Core ELF64 kernel
    BL->>BL: Query memory map & framebuffer (GOP)
    BL->>BL: ExitBootServices, configure 64-bit long mode & higher-half paging
    BL->>KC: Jump to ELF64 entry point with Limine response pointers
    KC->>KC: Initialize serial debug output (COM1)
    KC->>KC: Configure GDT, TSS, IDT, exception handlers (Phase 5)
    KC->>KC: Initialize physical, virtual, and heap memory (Phase 6)
    KC->>RT: Launch JVM-X runtime environment (Phase 7)
```

---

## 2. Stage-by-Stage Breakdown

### Stage 1: UEFI Firmware / OVMF
- Executes platform initialization.
- Mounts the FAT32 EFI System Partition (ESP) on the boot medium.
- Launches `\EFI\BOOT\BOOTX64.EFI` (Limine).

### Stage 2: Limine Bootloader (External Infrastructure)
- Reads configuration from `limine.conf` (to be stored in `boot/limine/`).
- Loads the J-Core **ELF64** executable produced by J-AOT.
- Inspects embedded Limine protocol request structures (e.g., base revision, memory map, HHDM offset, framebuffer).
- Calls UEFI `ExitBootServices`, sets up 64-bit long mode with initial page tables, and enters the kernel in supervisor mode (ring 0) with interrupts disabled.

### Stage 3: J-Core Early Entry (Phase 4)
- Executes native x86_64 machine code compiled from freestanding Java by J-AOT.
- Verifies Limine base revision and required boot responses.
- Initializes COM1 UART serial logging for deterministic boot diagnostics.
- Confirms successful handoff and enters a controlled halt loop (Phase 4 acceptance milestone).

### Stage 4: J-Core Platform Setup (Phases 5â€“6)
- Replaces temporary bootloader descriptor tables with J-Core's own GDT, TSS, and IDT.
- Installs exception handlers and panic reporting.
- Parses the Limine memory map and initializes J-Core's physical frame allocator, page tables, and kernel heap.

### Stage 5: Runtime Transition (Phase 7+)
- Once J-Core kernel foundations and memory management are operational, JVM-X initializes inside the managed kernel heap.
- Higher-level services, drivers, and eventually the desktop environment run under JVM-X / J-Core coordination.

---

## 3. Why Limine + UEFI?

- Eliminates legacy BIOS 16-bit real-mode and A20-gate boilerplate.
- Avoids writing custom C or assembly bootloader code.
- Provides a well-specified, modern protocol for ELF64 loading, higher-half direct mapping (HHDM), physical memory maps, and GOP framebuffers.
- Directly aligns with QEMU + OVMF for reproducible Windows 11 development testing.

---

## 4. Open Design Decisions (To Be Finalized in Phase 4)

- Exact pinned Limine release version and protocol revision.
- Boot medium format for initial QEMU testing (ISO9660 with El Torito vs. GPT disk image with FAT32 ESP).
- Higher-half kernel virtual base address and stack layout.
- Serial logging baud rate and formatting convention.

---

## 5. Related Documents

- [Architecture](ARCHITECTURE.md)
- [Memory Management](MEMORY_MANAGEMENT.md)
- [Development Guide](DEVELOPMENT.md)
- [Architectural Decisions](DECISIONS.md)
