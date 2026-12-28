# Filesystem (`filesystem/`)

**Status:** `Planned`

This directory will contain the Virtual Filesystem (VFS) layer and concrete filesystem implementations for JavaOS.

## Purpose

Provide structured, persistent file and directory storage for system configuration, kernel modules, JVM-X class/application packages, and user data.

## Planned Responsibilities (Phase 10)

- Minimal Virtual Filesystem (VFS) abstraction (inodes/nodes, streams, paths, mount table).
- In-memory temporary filesystem (initramfs / tmpfs) for early boot testing.
- Initial read-only disk filesystem support (e.g., FAT32 to align with UEFI EFI System Partitions, or a simple custom JavaOS FS).
- Incremental read/write persistence support on top of storage drivers.

## Dependencies

- `drivers/` (block device drivers)
- `memory/` (buffer cache and allocation)
- `runtime/` (Java I/O surface integration)

## Note

This directory is currently documentation-only and is not yet registered as a Maven module. No filesystem code exists yet.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Roadmap](../docs/ROADMAP.md)
