# JavaOS Architecture

**Status:** `In Progress` (Design Specification — **J-ELF**, bootstrap **J-AOT**, **J-Core** entry, and **J-Tools** ESP image builder implemented and **boot-verified in QEMU 10.2.1 + EDK2 OVMF + Limine v12.12.0**)

This document defines the target layered architecture of **JavaOS** (codename **J-Core**), an independent x86_64 operating system written primarily in Java.

---

## 1. Layered System Architecture

```mermaid
flowchart TB
    FW["UEFI Firmware (OVMF / Hardware UEFI)"]
    BL["Limine Bootloader (External Boot Infrastructure)"]
    KC["J-Core Native Kernel (Freestanding Java via J-AOT)"]
    RT["JVM-X Runtime (Managed Execution Environment)"]
    SV["JavaOS Services (VFS, Networking, IPC, Daemons)"]
    DE["JavaOS Desktop (Compositor, Window Manager, UI)"]

    FW --> BL
    BL --> KC
    KC --> RT
    RT --> SV
    SV --> DE
```

### Layer Responsibilities

| Layer | Status | Description |
| :--- | :--- | :--- |
| **UEFI Firmware** | External (`Planned` integration) | Platform firmware (OVMF in QEMU, hardware UEFI on bare metal) that performs hardware initialization and launches the bootloader EFI binary. |
| **Limine Bootloader** | External (`Planned` integration) | Pre-existing UEFI bootloader that transitions the CPU to 64-bit long mode, gathers memory map and framebuffer information, maps the higher-half kernel, and transfers control to the J-Core ELF64 entry point. |
| **J-Core Native Kernel** | `Planned` | Independent x86_64 kernel written in a freestanding subset of Java and ahead-of-time compiled to native machine code by **J-AOT**. Manages CPU tables (GDT/TSS/IDT), interrupts, physical/virtual memory, low-level scheduling, and hardware abstraction. |
| **JVM-X Runtime** | `Planned` | Managed Java execution environment hosted on top of J-Core. Provides object allocation, garbage collection, core runtime classes, and execution for OS services and applications. |
| **JavaOS Services** | `Planned` | Higher-level operating system subsystems—virtual filesystem, networking stack, device manager, and IPC—implemented in Java. |
| **JavaOS Desktop** | `Planned` | Graphical compositor, windowing primitives, and desktop shell rendered via the framebuffer and input drivers. |

---

## 2. The Bootstrap Problem

Java bytecode cannot execute directly on an x86_64 processor. A CPU requires native x86_64 machine instructions from the very first instruction executed after reset.

Standard Java applications solve this by running inside a host JVM compiled in C/C++ on top of an existing operating system (Windows, Linux, macOS). JavaOS intentionally rejects that dependency: there is no Linux kernel and no pre-installed JVM inside the target OS.

To resolve this chicken-and-egg problem cleanly without writing custom C, C++, or Python:

1. **External Boot Boundary:** Pre-existing UEFI firmware (OVMF) and the **Limine** bootloader handle firmware setup, long-mode transition, and ELF64 loading.
2. **Host-Side Ahead-of-Time Compilation:** **J-AOT**, a compiler written in Java 21 running on the developer's host machine, compiles a restricted, freestanding subset of Java bytecode into native x86_64 machine code emitted directly as an ELF64 executable.
3. **Self-Contained Kernel Boot:** J-Core boots as native x86_64 code with no JVM underneath it. Once J-Core and memory management are stable, **JVM-X** is brought up *on top of* J-Core.

```mermaid
flowchart LR
    subgraph Host["Host Development Machine (Windows 11 / JDK 21)"]
        SRC["Freestanding Java Kernel Source"]
        JC["javac (--release 21)"]
        CLS["Subset .class Bytecode"]
        AOT["J-AOT Compiler (Java 21)"]
        ELF["J-Core ELF64 Binary"]
        IMG["Image Builder (Java 21)"]
        SRC --> JC --> CLS --> AOT --> ELF --> IMG
    end

    subgraph Target["Target x86_64 Machine / QEMU (OVMF)"]
        UEFI["UEFI / OVMF"]
        LIM["Limine Bootloader"]
        CORE["J-Core Native Kernel"]
        JVMX["JVM-X Runtime (Future)"]
        UEFI --> LIM --> CORE --> JVMX
    end

    IMG -->|"Bootable Disk / ISO"| UEFI
```

---

## 3. Component Distinction: J-AOT vs. J-Core vs. JVM-X

These three components have distinct responsibilities and must not be conflated:

| Component | Runs Where | Role | Required for First Boot? |
| :--- | :--- | :--- | :--- |
| **J-ELF** (`elf/javaos-elf`) | Development host (JDK 21) | Pure-Java ELF64 data structures, serializer, and binary layout validator consumed by J-AOT. | Yes (encodes the kernel ELF64 container) |
| **J-AOT** (`compiler/javaos-aot`) | Development host (JDK 21) | Ahead-of-time compiler written in Java that translates a supported subset of Java bytecode into x86_64 native machine code packaged via J-ELF. | Yes (produces the bootable kernel binary) |
| **J-Tools** (`tools/image-builder`) | Development host (JDK 21) | Pure-Java UEFI/Limine ESP staging and validation tool producing `build/esp/` for QEMU. | Yes (stages bootloader + kernel) |
| **J-Core** (`kernel/j-core`) | Target x86_64 bare metal | The operating system kernel compiled by J-AOT. Owns CPU state, interrupts, memory, scheduling, and raw hardware access. | Yes (is the kernel) |
| **JVM-X** (`runtime/`) | Target x86_64 on top of J-Core | Future Java execution environment implemented as part of JavaOS for managed OS services and applications. | No (built after J-Core and memory management) |

---

## 4. Architectural Constraints

- **No Linux kernel:** JavaOS is an independent operating system.
- **No existing JVM in target:** Target boots straight into native J-Core code produced by J-AOT.
- **No custom C, C++, or Python:** All custom compiler, runtime, kernel, driver, service, and tooling code is written in Java.
- **Explicit external boot boundary:** UEFI/OVMF and Limine are third-party infrastructure, documented separately from JavaOS source code.
- **Hardware isolation:** Raw I/O ports, MMIO addresses, and privileged CPU instructions are confined to narrow low-level primitives and `drivers/` abstractions.

---

## 5. Related Documents

- [Boot Process](BOOT_PROCESS.md)
- [Java Runtime Strategy](JAVA_RUNTIME.md)
- [Memory Management](MEMORY_MANAGEMENT.md)
- [Technology Stack](TECHNOLOGY_STACK.md)
- [Roadmap](ROADMAP.md)
- [Architectural Decisions](DECISIONS.md)
