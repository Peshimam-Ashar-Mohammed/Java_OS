# Developer Tools (`tools/`)

**Status:** `Planned`

This directory will contain host-side Java tooling used to inspect, package, and validate JavaOS build outputs without relying on Python scripts or custom C utilities.

## Planned Submodules

| Path | Status | Description |
| :--- | :--- | :--- |
| `image-builder/` | `Planned` | Java-based tool to assemble bootable UEFI/Limine disk or ISO images containing the J-Core ELF64 kernel. |

## Planned Responsibilities

- Assemble EFI System Partition (ESP) directory layouts and bootable images for QEMU/OVMF.
- Validate generated ELF64 headers, segments, and Limine request structures.
- Enforce reproducible artifact layout for local builds and future CI boot smoke tests.

## Language Policy

All custom tools placed under `tools/` must be written in Java 21 and built via Maven. Windows PowerShell scripts under `scripts/` are limited to thin developer workflow wrappers.

## Note

This directory is currently documentation-only and is not yet registered as a Maven module. `image-builder/` is a placeholder directory awaiting Phase 4.

## Related Documentation

- [Development Guide](../docs/DEVELOPMENT.md)
- [Boot Process](../docs/BOOT_PROCESS.md)
- [Roadmap](../docs/ROADMAP.md)
