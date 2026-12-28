# Development Guide

This guide covers setting up a Windows 11 development environment, building and testing JavaOS with Maven, and running repository helper scripts.

> **Current state:** Only the Maven repository scaffold and `compiler/javaos-aot` module declaration exist today. QEMU/OVMF boot execution is planned for Phase 4.

---

## 1. Prerequisites

| Tool | Required Version | Purpose | Status |
| :--- | :--- | :--- | :--- |
| **JDK (Java + `javac`)** | 21 LTS or newer | Compile JavaOS host tools and compiler | Required now |
| **Apache Maven** | 3.9.0 or newer | Build and test multi-module project | Required now |
| **Git** | 2.40+ recommended | Version control | Required now |
| **QEMU (`qemu-system-x86_64`)** | 8.x+ recommended | Target x86_64 virtualization | Required starting Phase 4 |
| **OVMF (UEFI firmware)** | Recent EDK2 release | UEFI firmware for QEMU | Required starting Phase 4 |
| **Limine** | Pinned release (TBD) | UEFI bootloader | Required starting Phase 4 |

---

## 2. Checking Your Environment (Windows 11)

Run the environment checker from the repository root in PowerShell:

```powershell
.\scripts\check-environment.ps1
```

The script checks `java`, `javac`, `mvn`, `git`, and `qemu-system-x86_64`, prints detected versions/paths, and lists any missing dependencies. It does **not** install software automatically.

If PowerShell blocks local script execution in your session, run:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\check-environment.ps1
```

---

## 3. Building and Testing

### Using Maven directly

```powershell
# Validate POM, compile, and run unit tests
mvn clean test

# Full package build (compile, test, package JARs)
mvn clean package

# Compile only (skip test execution)
mvn test-compile

# Clean all target/ build outputs
mvn clean
```

### Using PowerShell wrapper scripts

```powershell
# Build and test (stops immediately on failure)
.\scripts\build.ps1

# Build with packaging
.\scripts\build.ps1 -Package

# Clean Maven target directories
.\scripts\clean.ps1
```

The root `pom.xml` configures `maven-enforcer-plugin` to require **Java 21+** and **Maven 3.9.0+**. Builds fail loudly if older versions are used.

---

## 4. Installing Optional Future Dependencies (Windows 11)

These are **not** required for Phase 1–3 compiler and ELF64 development, but will be needed for Phase 4 boot testing:

- **QEMU for Windows:** Install from the official QEMU Windows builds (or via `winget install SoftwareFreedomConservancy.QEMU`), then ensure the QEMU install directory containing `qemu-system-x86_64.exe` is on your `PATH`.
- **OVMF Firmware:** Bundled with modern QEMU distributions under `share\edk2-x86_64-code.fd` (or downloadable from EDK2/TianoCore releases).
- **Limine:** Will be pinned to a verified release tag in Phase 4 under `boot/limine/`. Binaries are ignored by Git.

---

## 5. QEMU & UEFI Workflow (`Planned` — Phase 4)

Once Phase 2 (`ELF64` emitter), Phase 3 (`J-AOT` prototype), and Phase 4 (`tools/image-builder` + Limine config) are implemented, the planned boot loop will be:

1. Compile J-Core freestanding Java classes with `javac --release 21`.
2. Run J-AOT to emit the J-Core ELF64 kernel binary.
3. Run `tools/image-builder` to stage Limine, `limine.conf`, and the kernel into a UEFI boot image.
4. Launch QEMU with OVMF firmware and serial output routed to the terminal (exact command flags will be finalized in Phase 4):

```powershell
# Planned example (NOT runnable until Phase 4 is implemented)
# qemu-system-x86_64 `
#   -machine q35 `
#   -cpu qemu64 `
#   -m 256M `
#   -drive if=pflash,format=raw,readonly=on,file=<path-to-OVMF_CODE.fd> `
#   -cdrom build/javaos.iso `
#   -serial stdio
```

---

## 6. Repository Conventions

- Keep line endings normalized via `.gitattributes` (LF for source/docs/YAML, CRLF for `.ps1`/`.cmd`/`.bat`).
- Never commit compiled binaries, JARs, ISOs, disk images, OVMF variables, or IDE metadata.
- Read [Coding Standards](CODING_STANDARDS.md) before opening pull requests.
