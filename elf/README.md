# ELF64 Subsystem (`elf/`)

**Status:** `In Progress` (Core ELF64 headers, string table, serializer, and validator implemented and unit-tested)

This directory contains **J-ELF**, JavaOS's pure-Java implementation of the System V AMD64 ELF64 binary format.

## Submodules

| Path | Artifact ID | Status | Description |
| :--- | :--- | :--- | :--- |
| `javaos-elf/` | `org.javaos:javaos-elf` | `Tested` (Core + ImageBuilder) | Standards-compliant ELF64 data structures, writer, validator, multi-segment `Elf64ImageBuilder`, and 21 JUnit 5 tests. |

## Package Structure (`org.javaos.elf`)

| Package | Responsibility |
| :--- | :--- |
| `org.javaos.elf.format` | ELF64 constants, class/data/OSABI/type/machine enums, program and section header types and flags. |
| `org.javaos.elf.model` | Immutable, validated ELF64 structures (`Elf64Header`, `Elf64ProgramHeader`, `Elf64SectionHeader`, `Elf64StringTable`). |
| `org.javaos.elf.io` | Binary serialization (`Elf64Writer`), layout/bounds validation (`Elf64Validator`), and `ElfValidationException`. |
| `org.javaos.elf.builder` | High-level `Elf64ImageBuilder` producing page-congruent higher-half `ET_EXEC` ELF64 executables. |

## Current Scope vs. Planned Work

- **Implemented & Tested:**
  - `Elf64_Ehdr` (64 bytes), `Elf64_Phdr` (56 bytes), and `Elf64_Shdr` (64 bytes) models and serialization (little-endian and big-endian).
  - Unsigned 64-bit address handling (including higher-half kernel addresses such as `0xFFFFFFFF80000000`).
  - String table builder (`.shstrtab` / `.strtab`) with NUL-byte prefix and deduplication.
  - Binary layout validator checking magic bytes, sizes, table bounds, `PT_LOAD` congruence, `SHT_NULL`, and `e_shstrndx`.
- **Planned:**
  - Symbol table (`Elf64_Sym`) and relocation (`Elf64_Rela`) entries.
  - Higher-level executable image builder integrating segments, sections, and Limine request sections.
  - Integration with `compiler/javaos-aot` once J-AOT emits x86_64 machine code (Phase 3).

## Design Rules

- Zero external ELF libraries.
- Zero C, C++, or Python dependencies.
- Fail fast with descriptive exceptions on invalid offsets, alignments, flags, or truncated binary layouts.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Roadmap](../docs/ROADMAP.md)
- [Coding Standards](../docs/CODING_STANDARDS.md)
