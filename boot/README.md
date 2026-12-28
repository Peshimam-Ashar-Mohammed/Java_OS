# Boot Infrastructure (`boot/`)

**Status:** `Planned`

This directory contains boot configuration and staging space for external, pre-existing UEFI boot infrastructure used to load the J-Core kernel onto x86_64 hardware.

## Purpose

JavaOS cannot rely on an existing operating system kernel or JVM at power-on. To resolve the initial bootstrap problem without writing custom C/assembly firmware code, JavaOS uses the **Limine** bootloader invoked by **UEFI / OVMF** firmware to switch the processor into 64-bit long mode, initialize basic platform state, and load an ELF64 kernel image.

## Contents

| Path | Status | Description |
| :--- | :--- | :--- |
| `limine/` | `Planned` | Staging directory for Limine bootloader configuration and third-party boot binaries (binaries are excluded from Git by `.gitignore`). |

## Policy on Third-Party Boot Infrastructure

Pre-existing native boot infrastructure (UEFI firmware, OVMF, Limine) is permitted solely as an external bootstrap boundary. It is not part of JavaOS's custom implementation. All custom kernel, runtime, driver, and service code will be written in Java.

## Planned Responsibilities

- Store `limine.conf` boot configuration once kernel loading is implemented (Phase 4).
- Document exact pinned Limine release versions and verification checksums.
- Define the Limine protocol request contract expected by the J-Core ELF64 kernel.

## Related Documentation

- [Boot Process](../docs/BOOT_PROCESS.md)
- [Architecture](../docs/ARCHITECTURE.md)
- [Architectural Decisions](../docs/DECISIONS.md)
