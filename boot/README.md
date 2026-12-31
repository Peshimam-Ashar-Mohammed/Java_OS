# Boot infrastructure

ZenJavaOS uses UEFI/OVMF and Limine to load its native x86_64 ELF64 J-Core kernel. Limine is external boot infrastructure; custom kernel functionality remains Java-first.

The J-Tools image builder stages the boot tree under `build\esp`. `scripts/run-qemu.ps1` exposes this directory to QEMU's FAT directory drive. This is a development boot path, not a standalone raw disk image or ISO.

Pinned Limine v12.12.0 boot files may be present locally under `boot/limine/`; third-party binaries are excluded from Git. See [the boot process](../docs/BOOT_PROCESS.md), [development guide](../docs/DEVELOPMENT.md), and [technical audit](../docs/TECHNICAL_AUDIT.md).
