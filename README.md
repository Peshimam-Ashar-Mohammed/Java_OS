<div align="center">

<!-- Minimal dark violet wordmark banner rendered cleanly via inline-safe SVG badges -->

# JavaOS

**Independent Java-First x86_64 Operating System &nbsp;|&nbsp; Codename: J-Core**

*No Linux kernel underneath. No pre-installed JVM required. Built from the ground up in Java 21.*

![Status](https://img.shields.io/badge/Status-Early%20Development-5b21b6?style=for-the-badge)
![Language](https://img.shields.io/badge/Language-Java%2021-4c1d95?style=for-the-badge&logo=openjdk&logoColor=white)
![Target](https://img.shields.io/badge/Arch-x86__64%20%7C%20ELF64-6d28d9?style=for-the-badge)
![Build](https://img.shields.io/badge/Build-Maven%203.9%2B-3b0764?style=for-the-badge&logo=apachemaven&logoColor=white)
![Bootloader](https://img.shields.io/badge/Boot-UEFI%20%2F%20Limine%20(Planned)-2e1065?style=for-the-badge)
![License](https://img.shields.io/badge/License-MIT-7c3aed?style=for-the-badge)

</div>

---

## 1. Overview

**JavaOS** (codename **J-Core**) is a long-term systems-engineering project exploring the design and construction of an independently bootable `x86_64` operating system implemented primarily in **Java 21**.

This repository has completed **Phase 6: CPU Exception Architecture and Bare-Metal Memory Management (`v0.3`)**. The pure-Java pipeline (`javac` → **J-AOT** → **J-ELF** → **J-Core** → **J-Tools Limine ESP**) passes **40/40 JUnit 5 tests** across 5 Maven modules and boots in **native Windows QEMU 11.2.0 + EDK2 OVMF + Limine `v12.12.0`** verifying: 64-bit TSS (`TR=0x28`, `IST1`), 32 normalized per-vector exception stubs, live `#BP` resume, 64-bit `long` execution, **live Limine-backed bitmap PMM**, **live 4-level VMM map/translate/unmap**, and a **live `#PF` demand-paging fault/retry**.

> **Important:** JavaOS is still a growing kernel foundation. It does **not** yet have a kernel heap/allocator for managed objects, **JVM-X**, preemptive scheduler/processes, device drivers beyond COM1 serial, filesystem, or networking. All capabilities below are labeled truthfully.

---

## 2. Quick Start — Commands You Need

All commands below are executed from the repository root (`OPERATING_SYSTEM/` / `Java_OS/`).

### Clone the repository

```powershell
git clone https://github.com/Peshimam-Ashar-Mohammed/Java_OS.git
cd Java_OS
```

### Check your Windows 11 environment

```powershell
.\scripts\check-environment.ps1
```

If PowerShell blocks local scripts in your current shell session:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\check-environment.ps1
```

### Build and run tests

```powershell
# Clean build and run all tests (stops on failure)
.\scripts\build.ps1

# Compile only
.\scripts\build.ps1 -CompileOnly

# Run all tests (or a single test class / method)
.\scripts\test.ps1
.\scripts\test.ps1 -Test "Elf64HeaderTest#x86_64ExecutableSerializesExactFieldOffsets"

# Package JAR artifacts
.\scripts\build.ps1 -Package

# Or invoke Apache Maven directly (cross-platform)
mvn clean test
mvn clean package
```

### VS Code workflow

- **Individual test class / method:** Click the **Run Test** / **Debug Test** CodeLens button inside any `*Test.java` file, or use the **Testing** sidebar panel.
- **Full Maven test suite:** Run **Terminal → Run Test Task...** (`JavaOS: Run All Tests (Maven)` — default test task).
- **Clean build & test:** Press **`Ctrl+Shift+B`** (`JavaOS: Clean Build & Test (Maven)`).
- See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for all configured VS Code tasks and extension recommendations.

### Clean build artifacts

```powershell
.\scripts\clean.ps1

# Or directly with Maven
mvn clean
```

### Inspect Maven project structure & effective POM

```powershell
mvn validate
mvn help:effective-pom
```

### Build kernel image, launch QEMU & run boot smoke test

```powershell
# Compile JCoreEntry via J-AOT + J-ELF and stage Limine v12.12.0 ESP in build\esp\
.\scripts\build-kernel.ps1

# Automated headless UEFI boot smoke test (verifies COM1 banner + halt message)
.\scripts\boot-smoke-test.ps1

# Launch JavaOS in QEMU + OVMF (uses native QEMU if installed, or WSL Ubuntu-D)
.\scripts\run-qemu.ps1

# Launch QEMU paused with GDB stub on localhost:1234
.\scripts\run-qemu.ps1 -DebugGdb

# View latest COM1 serial boot log
.\scripts\view-boot-log.ps1
```

#### Verified COM1 Serial Boot Output (Native Windows QEMU 11.2.0 + EDK2 OVMF + Limine v12.12.0)

```text
BdsDxe: loading Boot0002 "UEFI QEMU HARDDISK QM00001 " from PciRoot(0x0)/Pci(0x1F,0x2)/Sata(0x0,0xFFFF,0x0)
BdsDxe: starting Boot0002 "UEFI QEMU HARDDISK QM00001 " from PciRoot(0x0)/Pci(0x1F,0x2)/Sata(0x0,0xFFFF,0x0)
====================================================
  JavaOS (J-Core) v0.3 - Phase 6 Exceptions & MM    
====================================================
[TSS]  TR=0x00000028 IST1=0xFFFFFFFF80404000
[IDT]  32 per-vector stubs + 256 gates loaded (#DF IST=1)
[EXC]  vec=3 err=0x0000000000000000 RIP=0xFFFFFFFF80000934
[IDT]  Resumed cleanly after #BP
[JAOT] longOps = 0x0000000100000015
[PMM]  entries=36 usableFrames=50302 usableMiB=196
[PMM]  f1=0x0000000000001000 f2=0x0000000000002000 realloc=0x0000000000001000
[PMM]  freeOk=0 doubleFree=-1 zeroFree=-1
[VMM]  CR3=0x000000000D990000 HHDM=0xFFFF800000000000
[VMM]  map=0 match=OK
[EXC]  vec=14 err=0x0000000000000002 RIP=0xFFFFFFFF80000EBB CR2=0xFFFFFFFF90001000
[PF]   demandPage=OK
[HALT] Phase 6 exceptions, PMM & VMM verified. Halting CPU.
```

---

## 3. Vision and Philosophy

JavaOS is built around strict, explicit engineering boundaries:

- **Java-first operating system:** Custom compiler, kernel, runtime, driver, service, and desktop code is written in Java 21.
- **No Linux kernel underneath:** JavaOS targets `x86_64` bare metal directly (initially under QEMU/OVMF).
- **No existing JVM required inside the target OS:** The kernel boots as native `x86_64` machine code compiled ahead of time on the host.
- **No custom C, C++, or Python:** Custom implementation code, host tooling, and build logic avoid C, C++, and Python.
- **Documented external bootstrap boundary:** Pre-existing native boot infrastructure (**UEFI / OVMF** firmware and the **Limine** bootloader) is used to initialize the platform and load the `ELF64` kernel image.

---

## 4. What Makes JavaOS Different

| Concern | Typical Hobby OS | Typical Java-on-OS Approach | JavaOS Approach |
| :--- | :--- | :--- | :--- |
| Kernel language | C / C++ / Rust / Assembly | Linux/Windows kernel underneath | Freestanding Java subset compiled AOT |
| Compilation toolchain | GCC / Clang / LLD | Host `javac` + HotSpot JVM | **J-AOT**: custom Java 21 bytecode → `x86_64` `ELF64` compiler |
| Runtime dependency | `libc` or freestanding C | Full host JVM + OS | None for kernel boot; **JVM-X** planned on top of J-Core |
| Build & tooling | Make / CMake / Python | Gradle / Maven | Maven 3.9+ + pure-Java tools + thin PowerShell wrappers |

---

## 5. Technical Architecture

JavaOS resolves the bare-metal bootstrap problem by separating three distinct components:

- **J-AOT (`compiler/javaos-aot`):** A host-side ahead-of-time compiler written in Java 21 that will translate a supported freestanding subset of Java bytecode into native `x86_64` machine code packaged as `ELF64`.
- **J-Core (`kernel/`):** The native `x86_64` operating system kernel compiled by J-AOT. It owns CPU tables, interrupts, memory management, scheduling, and raw hardware access.
- **JVM-X (`runtime/`):** A future Java execution environment running *on top of* J-Core for managed OS services, user programs, and the desktop environment. JVM-X is **not** required for J-Core to boot.

### Layered Architecture Diagram (`Planned`)

```mermaid
flowchart TB
    FW["UEFI Firmware (OVMF / Hardware UEFI)"]
    BL["Limine Bootloader (External Boot Infrastructure)"]
    KC["J-Core Native Kernel (Freestanding Java via J-AOT)"]
    RT["JVM-X Runtime (Managed Execution Environment)"]
    SV["JavaOS Services (VFS, Networking, IPC)"]
    DE["JavaOS Desktop (Compositor, Window Manager, UI)"]

    FW --> BL
    BL --> KC
    KC --> RT
    RT --> SV
    SV --> DE

    style FW fill:#1e1b4b,stroke:#7c3aed,color:#f5f3ff
    style BL fill:#2e1065,stroke:#8b5cf6,color:#f5f3ff
    style KC fill:#3b0764,stroke:#a78bfa,color:#f5f3ff
    style RT fill:#4c1d95,stroke:#a78bfa,color:#f5f3ff
    style SV fill:#5b21b6,stroke:#c4b5fd,color:#f5f3ff
    style DE fill:#6d28d9,stroke:#ddd6fe,color:#f5f3ff
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/BOOT_PROCESS.md](docs/BOOT_PROCESS.md), and [docs/JAVA_RUNTIME.md](docs/JAVA_RUNTIME.md) for full specifications.

---

## 6. Technology Stack

| Layer | Technology | Status |
| :--- | :--- | :--- |
| Primary Language | Java 21 LTS (`--release 21`) | `Implemented` (build config) |
| Build System | Apache Maven 3.9+ | `Implemented` |
| Unit Testing | JUnit Jupiter 5.11.4 + Maven Surefire 3.5.2 | `Implemented` (configured) |
| CI Pipeline | GitHub Actions (`ubuntu-latest`, Temurin JDK 21) | `Implemented` |
| Developer Scripts | Windows PowerShell (`check-environment.ps1`, `build.ps1`, `clean.ps1`) | `Implemented` |
| Target Architecture | `x86_64` (AMD64) | `Planned` |
| Executable Format | Little-Endian `ELF64` (`elf/javaos-elf`) | `In Progress` (Core tested) |
| Bootloader | Limine (`v12.12.0`, external infrastructure) | `Tested` |
| Firmware | UEFI / EDK2 OVMF (external infrastructure) | `Tested` |
| Virtualization | QEMU (`qemu-system-x86_64`) | `Tested` (QEMU 10.2.1 via WSL `Ubuntu-D`, native fallback supported) |

Full details: [docs/TECHNOLOGY_STACK.md](docs/TECHNOLOGY_STACK.md).

---

## 7. Repository Structure

```text
Java_OS/
├── .github/
│   ├── ISSUE_TEMPLATE/
│   │   ├── bug_report.md
│   │   └── feature_request.md
│   ├── workflows/
│   │   └── java-ci.yml
│   └── CONTRIBUTING.md
├── .vscode/
│   ├── extensions.json        # Recommended Java & Maven extensions
│   ├── launch.json            # Valid empty debug config (JUnit uses Test Runner)
│   ├── settings.json          # UTF-8, LF/CRLF, Maven & Java Test Runner config
│   └── tasks.json             # One-click build, test, package, clean tasks
├── boot/
│   ├── limine/                # Staging for pinned Limine bootloader assets (Planned)
│   └── README.md
├── elf/
│   ├── javaos-elf/            # Active Maven module: J-ELF (ELF64 model, writer, validator, image builder)
│   └── README.md
├── compiler/
│   ├── javaos-aot/            # Active Maven module: J-AOT (.class parser, x86_64 emitter, Limine, CLI)
│   └── README.md
├── kernel/
│   ├── j-core/                # Active Maven module: J-Core bootstrap entry & intrinsics
│   └── README.md
├── runtime/                   # JVM-X managed runtime (Planned — docs only)
├── memory/                    # Physical, virtual, and heap memory (Planned — docs only)
├── scheduler/                 # Tasks, context switching, processes (Planned — docs only)
├── drivers/                   # Hardware abstractions & device drivers (Planned — docs only)
├── filesystem/                # VFS and disk filesystems (Planned — docs only)
├── networking/                # NIC drivers and TCP/IP stack (Planned — docs only)
├── gui/                       # Framebuffer renderer & desktop (Planned — docs only)
├── tools/
│   ├── image-builder/         # Pure-Java UEFI/Limine image builder (Planned)
│   └── README.md
├── docs/
│   ├── ARCHITECTURE.md
│   ├── BOOT_PROCESS.md
│   ├── CODING_STANDARDS.md
│   ├── DECISIONS.md
│   ├── DEVELOPMENT.md
│   ├── JAVA_RUNTIME.md
│   ├── MEMORY_MANAGEMENT.md
│   ├── ROADMAP.md
│   └── TECHNOLOGY_STACK.md
├── scripts/
│   ├── build.ps1
│   ├── check-environment.ps1
│   └── clean.ps1
├── .gitattributes
├── .gitignore
├── LICENSE
├── pom.xml
└── README.md
```

Only `elf/javaos-elf`, `compiler/javaos-aot`, `memory/j-memory`, `kernel/j-core`, and `tools/image-builder` are currently registered as Maven modules in `pom.xml`. Documentation-only directories are intentionally excluded from `pom.xml` until implementation begins.

---

## 8. Current Implementation Status

| Component | Status | Notes |
| :--- | :--- | :--- |
| Repository structure & module docs | `Implemented` | All subsystem directories documented |
| Maven 3.9+ / Java 21 parent & `javaos-aot` scaffold | `Tested` | `pom.xml` verified with `mvn clean test` & `mvn package` (JPMS deferred) |
| VS Code workspace config & PowerShell scripts | `Implemented` | Extensions, settings, tasks, `check-environment.ps1`, `build.ps1`, `test.ps1`, `clean.ps1` |
| GitHub Actions CI (`java-ci.yml`) | `Implemented` | Builds and tests on `ubuntu-latest` with JDK 21 |
| ELF64 model, writer, validator & image builder (`elf/javaos-elf`) | `Tested` | 21 JUnit 5 tests passing; symbols & relocations planned |
| J-AOT compiler (`compiler/javaos-aot`) | `Tested` | 7 JUnit 5 tests passing; `int`+`long`, memory intrinsics, multi-class calls, TSS/IST, 32 stubs, `.bss` |
| J-Core (`kernel/j-core`) | `Tested` | 4 unit tests passing; live TSS/IST1, `#BP`, `#PF` demand paging, bare-metal PMM & VMM verified in QEMU |
| J-Memory (`memory/j-memory`) | `Tested` | 6 JUnit 5 tests passing; host-tested PMM & 4-level paging models |
| J-Tools ESP image builder (`tools/image-builder`) | `Tested` | 2 JUnit 5 tests passing; stages Limine v12.12.0 + `kernel.elf` |
| Live QEMU + OVMF boot verification | `Tested` | All 14 COM1 markers verified on native Windows QEMU 11.2.0 via `scripts/boot-smoke-test.ps1` |
| J-Core GDT/TSS/IDT & diagnostics | `Planned` | Phase 5 |
| Physical / virtual / heap memory | `Planned` | Phase 6 |
| JVM-X runtime & garbage collector | `Planned` | Phase 7 |
| Preemptive scheduler & processes | `Planned` | Phase 8 |
| Hardware drivers | `Planned` | Phase 9 |
| Filesystem (VFS / FAT32) | `Planned` | Phase 10 |
| Networking stack | `Planned` | Phase 11 |
| Graphics & JavaOS Desktop | `Planned` | Phase 12 |

---

## 9. Development Roadmap

Full objectives, tasks, dependencies, and acceptance criteria are tracked in [docs/ROADMAP.md](docs/ROADMAP.md). No speculative dates are assigned.

1. **Phase 1:** Repository and environment setup — `Tested`
2. **Phase 2:** ELF64 generation — `In Progress` (`elf/javaos-elf` core tested)
3. **Phase 3:** J-AOT compiler prototype — `Planned`
4. **Phase 4:** First native kernel boot — `Tested`
5. **Phase 5:** Kernel foundations — `Planned`
6. **Phase 6:** Memory management — `Planned`
7. **Phase 7:** JVM-X runtime — `Planned`
8. **Phase 8:** Scheduling and processes — `Planned`
9. **Phase 9:** Hardware drivers — `Planned`
10. **Phase 10:** Filesystem — `Planned`
11. **Phase 11:** Networking — `Planned`
12. **Phase 12:** Graphics and desktop — `Planned`
13. **Phase 13:** JavaOS v1.0 — `Planned`

---

## 10. Development Environment Requirements

### Required Now (Phases 1–3)

- **Windows 11** (primary documented workflow; Maven builds also work on Linux/macOS)
- **JDK 21 LTS** or newer (`java` and `javac` on `PATH`)
- **Apache Maven 3.9.0+** (`mvn` on `PATH`)
- **Git 2.x**

### Required Starting Phase 4

- **QEMU** (`qemu-system-x86_64` on `PATH`)
- **OVMF** UEFI firmware (`edk2-x86_64-code.fd` / `OVMF_CODE.fd`)
- **Limine** bootloader release (to be pinned under `boot/limine/`)

### Windows 11 Setup

1. Install JDK 21 and set `JAVA_HOME` (with `%JAVA_HOME%\bin` on `PATH`).
2. Install Apache Maven 3.9+ and add its `bin\` directory to `PATH`.
3. Install Git for Windows.
4. *(Optional until Phase 4)* Install QEMU for Windows and add it to `PATH`.
5. Run `.\scripts\check-environment.ps1` to verify every tool.

---

## 11. Build & Testing Details

- **Root build config:** `pom.xml` (`org.javaos:javaos-parent:0.1.0-SNAPSHOT`)
- **Enforced constraints:** `maven-enforcer-plugin` fails builds running on JDK < 21 or Maven < 3.9.0.
- **Compiler settings:** `--release 21`, UTF-8 source/reporting encoding, `-parameters` enabled.
- **Test runner:** `maven-surefire-plugin` with `useModulePath=false` and JUnit Jupiter 5 managed via `junit-bom`.
- **Current test count:** `40` unit tests passing (`21` in `elf/javaos-elf`, `7` in `compiler/javaos-aot`, `6` in `memory/j-memory`, `4` in `kernel/j-core`, `2` in `tools/image-builder`).

---

## 12. Engineering Principles

- **Correctness before breadth:** Every compiler instruction, binary header, and hardware structure must be verified by specification and tests.
- **Fail loudly:** Reject unsupported bytecode opcodes and invalid boot structures with explicit errors—never fail silently.
- **Explicit hardware boundaries:** Isolate port I/O, MMIO, and privileged instructions behind narrow interfaces.
- **No fabricated claims:** Documentation reflects what is actually built and tested in this repository.

Read [docs/CODING_STANDARDS.md](docs/CODING_STANDARDS.md) and [docs/DECISIONS.md](docs/DECISIONS.md).

---

## 13. Contributing

Contributions that respect JavaOS's scope and language policy are welcome. Please review [.github/CONTRIBUTING.md](.github/CONTRIBUTING.md) before opening issues or pull requests.

---

## 14. License

JavaOS is released under the [MIT License](LICENSE).

---

## 15. Future Goals

Beyond the Phase 13 v1.0 milestone, long-term exploration areas include expanded Java bytecode and standard library coverage in JVM-X, SMP (multi-core) scheduling, richer driver support beyond QEMU virtual devices, native JavaOS applications, and stronger process/capability isolation.
