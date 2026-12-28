# Hardware Drivers (`drivers/`)

**Status:** `Planned`

This directory will contain hardware abstraction interfaces and device drivers for JavaOS, written in Java.

## Purpose

Isolate direct hardware access (I/O ports, MMIO, interrupts, DMA) behind explicit, auditable Java driver abstractions so higher-level kernel and service modules never touch raw device registers directly.

## Planned Initial Drivers (Phase 9)

- **Serial (UART 16550 / COM1):** Early kernel console and QEMU debug logging.
- **Interrupt Controllers:** Legacy PIC/PIT disablement and APIC / IOAPIC basics.
- **Input:** PS/2 keyboard and mouse (and later USB HID).
- **Timers:** PIT / HPET / APIC timer calibration.
- **Display:** Linear framebuffer (GOP / Limine framebuffer) abstraction.
- **Storage:** VirtIO-blk or AHCI/NVMe (scoped for QEMU compatibility first).
- **PCI/PCIe Enumeration:** Device discovery and BAR mapping.

## Dependencies

- `kernel/` (interrupt dispatch, hardware access primitives)
- `memory/` (MMIO mapping and DMA-safe buffers)
- `scheduler/` (blocking I/O waits)

## Note

This directory is currently documentation-only and is not yet registered as a Maven module. No drivers exist yet.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Coding Standards](../docs/CODING_STANDARDS.md)
- [Roadmap](../docs/ROADMAP.md)
