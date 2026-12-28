# Technology Stack

This document lists the technologies, tools, and standards selected for JavaOS, distinguishing between **active development tooling** and **planned target infrastructure**.

---

## Active Host Stack (Used Today)

| Layer | Technology | Version / Spec | Rationale |
| :--- | :--- | :--- | :--- |
| Primary Language | Java | 21 LTS (`--release 21`) | Strong static typing, modern language features, JPMS module system, mature bytecode specification. |
| Host Build Tool | Apache Maven | 3.9+ | Reproducible multi-module builds, strict dependency management, standard CI support. |
| Test Framework | JUnit Jupiter | 5.11.4 (via `junit-bom`) | Modern, expressive unit testing for compiler, ELF64, and subsystem logic. |
| Test Runner | Maven Surefire | 3.5.2 | Module-path-aware JUnit 5 test execution. |
| Environment Guard | Maven Enforcer | 3.5.0 | Fails fast if JDK < 21 or Maven < 3.9. |
| Source Encoding | UTF-8 | Standardized | Consistent compilation across Windows and Linux CI runners. |
| Developer Scripts | Windows PowerShell | 5.1+ / 7+ | Native Windows 11 workflow wrappers without introducing Python. |
| Version Control | Git | 2.x (`main` branch) | Industry-standard source control. |
| CI Automation | GitHub Actions | `ubuntu-latest` | Automated build and unit test verification on push and pull request. |

---

## Planned Target & Boot Stack (`Planned`)

| Layer | Technology | Role | Policy / Boundary |
| :--- | :--- | :--- | :--- |
| Target Architecture | x86_64 (AMD64) | 64-bit long-mode execution target | Well-documented ISA, strong emulator/debugger support. |
| Firmware | UEFI / OVMF | Platform initialization and bootloader launch | Pre-existing external firmware. |
| Bootloader | Limine | Long-mode transition, memory map, ELF64 loading | Pre-existing external boot infrastructure; pinned version TBD in Phase 4. |
| Executable Format | ELF64 (Little-Endian) | Kernel and native binary container format | Generated directly in Java by J-AOT (Phase 2). |
| Virtualization | QEMU (`qemu-system-x86_64`) | Local test harness and serial debugging | Host virtualization tool only. |
| Kernel | J-Core | Native x86_64 OS kernel | Written in a freestanding subset of Java, compiled by J-AOT. |
| Compiler | J-AOT | Bytecode-to-x86_64 ahead-of-time compiler | Written in Java 21 (`compiler/javaos-aot`). |
| Managed Runtime | JVM-X | In-OS Java execution environment | Written in Java; runs on top of J-Core (Phase 7). |

---

## Explicitly Excluded Technologies

To preserve JavaOS's engineering goals and scope:

- **No Linux kernel** or POSIX compatibility substrate underneath JavaOS.
- **No pre-existing JVM** embedded inside or required by the target OS.
- **No C or C++** in custom JavaOS implementation code.
- **No Python** in custom implementation, tooling, or build scripts.

External pre-existing boot infrastructure (UEFI/OVMF, Limine) is the sole documented exception for initial bootstrapping.
