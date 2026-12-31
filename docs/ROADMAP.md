# JavaOS Development Roadmap

**Status:** `In Progress` (Phase 5 — Kernel Foundations next)

This roadmap defines the milestone sequence for JavaOS. Phases are ordered by strict technical dependency. No speculative completion dates are assigned.

Status values used across this document:

- `Planned` — Not started.
- `In Progress` — Active work underway.
- `Implemented` — Code or deliverable exists.
- `Tested` — Verified by automated tests or reproducible execution.

---

## Overview

| Phase | Name | Status | Primary Modules |
| :--- | :--- | :--- | :--- |
| 1 | Repository and Environment Setup | `Tested` | Root, `docs/`, `scripts/`, `.github/`, `.vscode/`, `compiler/javaos-aot` |
| 2 | ELF64 Generation | `In Progress` | `elf/javaos-elf` (21 tests passing) |
| 3 | J-AOT Compiler Prototype | `In Progress` | `compiler/javaos-aot` (locals, ALU, loops, branches, static calls — 6 tests) |
| 4 | First Native Kernel Boot | `Tested` | `boot/`, `kernel/j-core`, `tools/image-builder`, `scripts/boot-smoke-test.ps1` |
| 5 | Kernel Foundations | `Tested` | `kernel/j-core` (GDT, TSS/IST1, 32 per-vector stubs, 256-gate IDT, `#BP` & `#PF` verified in QEMU) |
| 6 | Memory Management | `Tested` | `memory/j-memory` + live `BareMetalPmm`, `BareMetalVmm`, and `JHeap` (guard pages + slab + free-list) verified in QEMU |
| 7 | JVM-X Runtime | `In Progress` | `runtime/jvm-x` + live objects, arrays, fields & vtable dispatch verified in QEMU (GC & core libs next) |
| 8 | Scheduling and Processes | `Planned` | `scheduler/`, `kernel/`, `memory/` |
| 9 | Hardware Drivers | `Planned` | `drivers/` |
| 10 | Filesystem | `Planned` | `filesystem/`, `drivers/` |
| 11 | Networking | `Planned` | `networking/`, `drivers/` |
| 12 | Graphics and Desktop | `Planned` | `gui/`, `drivers/`, `runtime/` |
| 13 | JavaOS v1.0 | `Planned` | All subsystems |

---

## Phase 1: Repository and Environment Setup

**Status:** `Tested`

- **Objectives:** Establish a clean, maintainable Maven multi-module repository, architectural documentation, CI pipeline, and Windows development scripts without premature implementation code.
- **Tasks:**
  - Create directory structure for all planned subsystems with descriptive READMEs.
  - Configure root `pom.xml` (Java 21, JUnit 5, Maven Surefire, Enforcer, UTF-8) and initial `compiler/javaos-aot` scaffold.
  - Author architecture, boot, runtime, memory, standards, ADR, and roadmap documentation.
  - Create PowerShell scripts (`check-environment.ps1`, `build.ps1`, `clean.ps1`).
  - Configure GitHub Actions CI for Java 21 + Maven build/test.
  - Initialize Git on branch `main` with appropriate `.gitignore` and `.gitattributes`.
- **Dependencies:** None.
- **Acceptance Criteria:**
  - `mvn clean test` exits with code 0.
  - `scripts/check-environment.ps1` accurately reports installed and missing host tools.
  - All documentation links resolve cleanly.
  - Repository contains no generated build artifacts or fake placeholder implementations.

---

## Phase 2: ELF64 Generation

**Status:** `In Progress`

- **Objectives:** Build a tested, pure-Java ELF64 binary writer inside `elf/javaos-elf`.
- **Tasks:**
  - Model ELF64 file header, program headers (`PT_LOAD`), section headers, and string tables (`Implemented` & `Tested`).
  - Serialize little-endian binary structures strictly matching the System V AMD64 ELF64 specification (`Implemented` & `Tested`).
  - Validate ELF64 header, bounds, alignment congruence, and `SHT_NULL` invariants (`Implemented` & `Tested`).
  - Add `Elf64ImageBuilder` for multi-segment higher-half `ET_EXEC` images (`Implemented` & `Tested`).
  - Add symbol table (`Elf64_Sym`) and relocation (`Elf64_Rela`) entries (`Planned`).
- **Dependencies:** Phase 1.
- **Acceptance Criteria:**
  - Generates valid little-endian ELF64 executables verified byte-for-byte by unit tests and standard inspection tools (`objdump`/`readelf` where available).
  - Zero external C/Python tooling required to emit binaries.

---

## Phase 3: J-AOT Compiler Prototype

**Status:** `In Progress`

- **Objectives:** Compile a strictly defined freestanding subset of Java bytecode into x86_64 native machine code packaged as ELF64.
- **Tasks:**
  - Implement a Java `.class` file parser for the supported subset (magic, version, constant pool, fields, methods, bytecode attributes).
  - Define and document the initial freestanding bytecode subset (integer/long arithmetic, local variables, control flow, static methods, static fields).
  - Design a minimal intermediate representation (IR) and register allocation strategy for x86_64.
  - Emit x86_64 machine code for the supported instruction subset and link into ELF64 via Phase 2.
  - Implement deterministic intrinsics for bare-metal operations (e.g., port I/O `inb`/`outb`, memory read/write, CPU `hlt`/`cli`).
  - Write comprehensive unit tests covering parsing, verification, rejection of unsupported bytecodes, and emitted instruction encodings.
- **Dependencies:** Phase 2.
- **Acceptance Criteria:**
  - Given a freestanding Java class compiled with `javac --release 21`, J-AOT produces a valid ELF64 binary without crashing or silently miscompiling unsupported instructions.
  - Unsupported opcodes fail loudly with descriptive compiler errors.
  - All compiler unit tests pass in CI.

---

## Phase 4: First Native Kernel Boot

**Status:** `Tested`

- **Objectives:** Boot a minimal J-Core ELF64 binary compiled by J-AOT under QEMU with OVMF (UEFI) and Limine.
- **Tasks:**
  - Pin and document a specific Limine release in `boot/limine/`.
  - Create `limine.conf` pointing to the J-Core ELF64 kernel.
  - Implement the Java-based `tools/image-builder` module to construct a bootable UEFI/Limine image.
  - Emit the minimal Limine base revision and required protocol request structures in the J-Core kernel binary.
  - Output a deterministic boot confirmation string over COM1 serial port.
  - Document exact QEMU + OVMF launch commands in `docs/DEVELOPMENT.md` and `README.md`.
- **Dependencies:** Phase 3, QEMU and OVMF installed locally.
- **Acceptance Criteria:**
  - QEMU/OVMF launches Limine, loads J-Core, transfers control to the J-AOT-compiled entry point, and prints a verified message on serial output before halting cleanly.

---

## Phase 5: Kernel Foundations

**Status:** `Tested`

- **Objectives:** Establish core x86_64 CPU control structures and diagnostic infrastructure inside J-Core.
- **Tasks:**
  - Set up GDT and TSS in 64-bit long mode.
  - Set up IDT with handlers for CPU exceptions (divide-by-zero, GPF, page fault, double fault, invalid opcode).
  - Implement structured early serial logging (`kernel` diagnostic writer).
  - Implement deterministic kernel panic handler with register dump and halt.
  - Initialize basic timer source for heartbeat verification.
- **Dependencies:** Phase 4.
- **Acceptance Criteria:**
  - Deliberately triggered CPU exceptions are caught cleanly by J-Core handlers and reported with useful diagnostic output instead of triple-faulting.

---

## Phase 6: Memory Management

**Status:** `Tested`

- **Objectives:** Build safe physical, virtual, and heap memory management without external C libraries.
- **Tasks:**
  - Parse Limine memory map entries and categorize usable vs. reserved physical regions.
  - Implement physical page frame allocator (4 KiB frames).
  - Implement x86_64 4-level paging (`PML4` → `PDPT` → `PD` → `PT`) with explicit permission flags (`NX`, `RW`, `U/S`).
  - Map kernel higher-half regions with guard pages around stacks.
  - Implement an early kernel heap allocator with alignment and leak/corruption checks.
- **Dependencies:** Phase 5.
- **Acceptance Criteria:**
  - Unit tests (host-side logic) and QEMU boot tests confirm allocation, deallocation, double-free detection, page mapping, and page-fault trapping on unmapped access.

---

## Phase 7: JVM-X Runtime

**Status:** `In Progress`

- **Objectives:** Design and implement the first operational version of **JVM-X** on top of J-Core.
- **Tasks:**
  - Define object header layout, array layout, and type metadata format.
  - Implement minimal bytecode execution engine (interpreter first, optional AOT integration later).
  - Implement heap allocation and initial tracing garbage collector (e.g., mark-and-sweep).
  - Implement minimal JavaOS core library subset (`Object`, `String`, basic collections, I/O stubs).
  - Integrate runtime exception throwing and bounds checking.
- **Dependencies:** Phase 6.
- **Acceptance Criteria:**
  - JVM-X executes non-trivial Java test programs (allocation, recursion, polymorphism, exceptions, GC cycles) inside QEMU on top of J-Core with no host JVM involved.

---

## Phase 8: Scheduling and Processes

**Status:** `Planned`

- **Objectives:** Introduce multitasking, synchronization, and process isolation.
- **Tasks:**
  - Implement task control blocks and per-task kernel stacks.
  - Implement x86_64 context switching via J-AOT primitives.
  - Implement preemptive round-robin scheduling driven by hardware timer interrupts.
  - Implement spinlocks, wait queues, and mutexes.
  - Add isolated address spaces for separate processes/services.
- **Dependencies:** Phase 5, Phase 6, Phase 7 (for managed thread integration).
- **Acceptance Criteria:**
  - Multiple concurrent tasks run preemptively in QEMU without corrupting shared state or losing registers across context switches.

---

## Phase 9: Hardware Drivers

**Status:** `Planned`

- **Objectives:** Build clean Java hardware abstractions and core device drivers.
- **Tasks:**
  - Formalize driver registration and interrupt dispatch interfaces.
  - Implement PCI/PCIe bus enumeration.
  - Implement APIC / IOAPIC interrupt routing and calibrated timer driver.
  - Implement PS/2 keyboard and mouse drivers.
  - Implement linear framebuffer display abstraction (using Limine GOP framebuffer).
  - Implement initial block storage driver (VirtIO-blk targeted first for QEMU).
- **Dependencies:** Phase 6, Phase 8.
- **Acceptance Criteria:**
  - Interactive keyboard input is received via interrupts, pixels render reliably to the framebuffer, and raw sectors can be read from a QEMU virtual disk.

---

## Phase 10: Filesystem

**Status:** `Planned`

- **Objectives:** Provide persistent storage access through a Virtual Filesystem (VFS) layer.
- **Tasks:**
  - Design VFS interfaces (paths, directories, file handles, mount points).
  - Implement an in-memory temporary filesystem (tmpfs/initramfs).
  - Implement initial FAT32 read support (aligned with UEFI ESP), followed by write support or a native JavaOS filesystem.
  - Integrate basic buffer caching and error propagation.
- **Dependencies:** Phase 9 (block device driver).
- **Acceptance Criteria:**
  - JavaOS reads files and lists directories from a QEMU disk image and persists test writes across reboots (once write support is implemented).

---

## Phase 11: Networking

**Status:** `Planned`

- **Objectives:** Implement a minimal, pure-Java networking stack over a QEMU-compatible virtual NIC.
- **Tasks:**
  - Implement NIC driver (VirtIO-net or e1000).
  - Implement Ethernet framing, ARP, IPv4, ICMP echo (ping), and UDP.
  - Implement minimal TCP connection state machine.
  - Expose clean socket-style Java APIs for services.
- **Dependencies:** Phase 8, Phase 9.
- **Acceptance Criteria:**
  - Under QEMU user-mode networking, JavaOS responds to ARP/ICMP and exchanges UDP/TCP payloads reliably.

---

## Phase 12: Graphics and Desktop

**Status:** `Planned`

- **Objectives:** Build a functional graphical environment (**JavaOS Desktop**) running on top of JVM-X and JavaOS services.
- **Tasks:**
  - Implement software 2D rasterizer with clipping and dirty-region updates.
  - Implement bitmap font rendering and graphical terminal emulator.
  - Implement window compositor and input event routing.
  - Build minimal desktop shell and core utility applications (e.g., terminal, file browser).
- **Dependencies:** Phase 7, Phase 8, Phase 9, Phase 10.
- **Acceptance Criteria:**
  - JavaOS boots to a usable graphical desktop in QEMU with responsive windows, keyboard input, and pointer control.

---

## Phase 13: JavaOS v1.0

**Status:** `Planned`

- **Objectives:** Stabilize, harden, and document a reproducible, bootable JavaOS v1.0 release.
- **Tasks:**
  - End-to-end automated QEMU boot and regression test suite.
  - Audit kernel memory safety, error handling, and hardware abstraction boundaries.
  - Finalize user/developer documentation and reproducible release image generation.
  - Tag v1.0 release milestone after verification against QEMU and selected bare-metal targets.
- **Dependencies:** Phases 1–12.
- **Acceptance Criteria:**
  - Clean reproducible build, passing unit and boot smoke tests, documented hardware compatibility, and no known critical stability issues in core subsystems.
