# Developer Tools (`tools/`)

**Status:** `In Progress` (Pure-Java UEFI/Limine ESP image builder implemented & unit-tested)

This directory contains host-side Java tooling used to package and validate JavaOS build outputs without Python scripts or custom C utilities.

## Submodules

| Path | Artifact ID | Status | Description |
| :--- | :--- | :--- | :--- |
| `image-builder/` | `org.javaos:javaos-image-builder` | `Tested` | Validates `kernel.elf` via J-ELF and stages a UEFI/Limine ESP directory (`EFI/BOOT/BOOTX64.EFI`, `EFI/BOOT/limine.conf`, `boot/kernel.elf`) for QEMU booting. |

## Verification

- 2 JUnit 5 tests in `EspImageBuilderTest` verify staging layout, `limine.conf` generation, and rejection of invalid ELF64 inputs.

## Related Documentation

- [Development Guide](../docs/DEVELOPMENT.md)
- [Boot Process](../docs/BOOT_PROCESS.md)
- [Roadmap](../docs/ROADMAP.md)
