# Development Guide

This guide covers setting up a Windows 11 development environment, building and testing JavaOS with Maven, and running repository helper scripts.

> **Current state:** All 4 active Maven modules (`elf/javaos-elf`, `compiler/javaos-aot`, `kernel/j-core`, `tools/image-builder`) build cleanly with **29 passing JUnit 5 tests**. `scripts/build-kernel.ps1` compiles `JCoreEntry._start()` into a validated 12,728-byte x86_64 ELF64 binary (`build/kernel.elf`) and stages a Limine v12.12.0 UEFI ESP directory (`build/esp/`). QEMU live boot verification is pending QEMU installation on the host.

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
# Clean build and run all tests (stops immediately on failure)
.\scripts\build.ps1

# Compile only (skip test execution)
.\scripts\build.ps1 -CompileOnly

# Build with packaging
.\scripts\build.ps1 -Package

# Run all tests without cleaning
.\scripts\test.ps1

# Run a single test class or method
.\scripts\test.ps1 -Test "Elf64HeaderTest"
.\scripts\test.ps1 -Test "Elf64HeaderTest#x86_64ExecutableSerializesExactFieldOffsets"

# Clean Maven target directories
.\scripts\clean.ps1
```

### Kernel Image & QEMU Boot Scripts

```powershell
# Compile JCoreEntry via J-AOT + J-ELF and stage UEFI/Limine ESP in build\esp\
.\scripts\build-kernel.ps1

# Launch JavaOS inside QEMU + OVMF (logs COM1 serial output to build\serial.log)
.\scripts\run-qemu.ps1

# Launch QEMU paused with GDB stub on localhost:1234
.\scripts\run-qemu.ps1 -DebugGdb

# Headless smoke test with timeout (prints COM1 serial log to terminal)
.\scripts\run-qemu.ps1 -Headless -TimeoutSeconds 10

# Display latest COM1 serial boot log
.\scripts\view-boot-log.ps1
```

### Using VS Code (No Manual Commands Required)

Install the recommended extensions prompted by `.vscode/extensions.json` (Extension Pack for Java, Language Support for Java, Debugger for Java, Test Runner for Java, Maven for Java).

- **Individual test method or class:** Open any `*Test.java` file and click the **Run Test** / **Debug Test** CodeLens button above the class or method, or run it from the **Testing** sidebar panel.
- **Complete Maven test suite:** Run the default test task (**Terminal → Run Test Task...** → `JavaOS: Run All Tests (Maven)`).
- **Single test via task:** **Terminal → Run Task... → `JavaOS: Run Single Test (Class or Method)`**.
- **Clean build & test:** Press **`Ctrl+Shift+B`** (`JavaOS: Clean Build & Test (Maven)`).
- **Build kernel image:** `JavaOS: Build Kernel Image (J-AOT + J-ELF + Limine)`.
- **Launch QEMU:** `JavaOS: Launch QEMU (UEFI + Limine)` or `JavaOS: Launch QEMU with Debugging (GDB :1234)`.
- **View boot logs:** `JavaOS: View Boot Logs (COM1 Serial)`.
- **Other configured tasks:** `Compile All Modules`, `Package Modules`, `Clean Generated Artifacts`, and `Check Environment`.

> **IDE limitation:** The editor's top-right **Run** button only runs a `main` method on the active file; it cannot execute the full Maven multi-module test suite directly. Use **Terminal → Run Test Task...** (one-click default test task) or the **Testing** sidebar panel's **Run All Tests** button instead.

The root `pom.xml` configures `maven-enforcer-plugin` to require **Java 21+** and **Maven 3.9.0+**. Builds fail loudly if older versions are used.

---

## 4. Installing Optional Future Dependencies (Windows 11)

These are **not** required for Phase 1–3 compiler and ELF64 development, but will be needed for Phase 4 boot testing:

- **QEMU for Windows:** Install from the official QEMU Windows builds (or via `winget install SoftwareFreedomConservancy.QEMU`), then ensure the QEMU install directory containing `qemu-system-x86_64.exe` is on your `PATH`.
- **OVMF Firmware:** Bundled with modern QEMU distributions under `share\edk2-x86_64-code.fd` (or downloadable from EDK2/TianoCore releases).
- **Limine:** Official `v12.12.0` binary release is staged locally under `boot\limine\v12.12.0\limine-binary\` (SHA-256: `94A02D9F4E35708FB3320B3CF371C7D2B8DD7500E4D71B67642BAF8DD626E64B`). Binaries remain excluded from Git via `.gitignore`.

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
