# Changelog

All notable changes to JavaOS (**J-Core**) are documented in this file.

## [Unreleased]

### Added — Phase 5: Kernel Foundations (v0.2)
- **J-AOT Expanded Backend (`compiler/javaos-aot`):**
  - Added stack-frame-based compilation supporting local variables (`iload*`, `istore*`, `iinc`), operand stack ops (`pop`, `dup`, `swap`), integer ALU & bitwise ops (`iadd`, `isub`, `imul`, `idiv`, `irem`, `ineg`, `iand`, `ior`, `ixor`, `ishl`, `ishr`, `iushr`), conditional branches/loops (`goto`, `ifeq..ifle`, `if_icmpeq..if_icmple`), `ireturn`, and multi-method static invocation (up to 6 `int` args).
  - Added `KernelRuntimeEmitter` emitting 64-bit GDT, GDTR, IDTR, 256-entry IDT, resumable `#BP` (vector 3) handler, fatal exception diagnostic handler (`CR2` + top-of-stack), and Limine v12 HHDM + memmap + `CR3` reporter.
  - Added `LimineProtocol` HHDM and Memmap request structs (`0xA8`-byte `.limine_requests`).
  - Added register-preserving COM1 formatting helpers (`printInt`, `printHex32`, `printHex64`, `printUInt64Dec`).
- **J-Core Foundations (`kernel/j-core`):**
  - Added host-tested x86_64 descriptor models (`GdtDescriptor`, `IdtGateDescriptor`, `ExceptionVector`) with 4 JUnit 5 tests.
  - Added `LimineBoot.printInfo()`, `Cpu.loadGdt()`, `Cpu.loadIdt()`, `Cpu.triggerBreakpoint()`, `Serial.printInt()`, `Serial.printHex32()`.
  - Updated `JCoreEntry._start()` to test GDT, IDT, live `#BP` exception catch/resume, `sumRange(1,10)=55`, `factorial(5)=120`, `bitwiseCheck(0x0F,0x33)=0x0000003C`, CR3, Limine HHDM, and Limine memmap in QEMU.
- **J-Memory Module (`memory/j-memory`):**
  - Added new Maven module with Limine memmap types, bitmap 4 KiB `PhysicalFrameAllocator`, and x86_64 4-level paging models (`VirtualAddress`, `PageTableFlags`, `PageTableEntry`, `PageTable`) with 6 JUnit 5 tests.
- **Verification:** `mvn --batch-mode clean test` passes **39/39** JUnit 5 tests across 5 active modules; `scripts/boot-smoke-test.ps1` passes all **11** COM1 markers on native Windows QEMU 11.2.0 + EDK2 OVMF + Limine `v12.12.0`.

### Added
- **First Native Kernel Boot Verified (Phase 4):** Booted `build/esp/` (`JCoreEntry._start()` → **J-AOT** → **J-ELF** → **Limine v12.12.0**) inside **QEMU 10.2.1 + EDK2 OVMF** and captured full COM1 serial banner + halt output (726 bytes).
- **Automated Boot Smoke Test:** Added `scripts/boot-smoke-test.ps1` and VS Code task `JavaOS: Boot Smoke Test (UEFI + COM1)`.
- **Dual QEMU Support:** Updated `scripts/run-qemu.ps1` and `scripts/check-environment.ps1` to prefer native Windows QEMU when installed and automatically fall back to QEMU 10.2.1 + EDK2 `OVMF_CODE_4M.fd` in WSL `Ubuntu-D`.
- **J-ELF (`elf/javaos-elf`):** Added `Elf64ImageBuilder` supporting page-congruent multi-segment higher-half `ET_EXEC` ELF64 generation (21 passing JUnit 5 tests).
- **J-AOT (`compiler/javaos-aot`):** Implemented pure-Java JVM `.class` file parser (`ClassFileParser`), Intel SDM x86_64 machine code emitter (`X86Emitter`), Limine v12 protocol request block generator (`LimineProtocol`), initial freestanding bytecode compiler (`JAotCompiler`), CLI (`JAotMain`), and 6 passing JUnit 5 tests compiling real `javac --release 21` fixtures.
- **J-Core (`kernel/j-core`):** Added freestanding kernel bootstrap entry (`JCoreEntry._start()`) and intrinsic contracts (`Cpu`, `PortIo`, `Serial`).
- **J-Tools (`tools/image-builder`):** Added pure-Java UEFI/Limine ESP staging tool (`EspImageBuilder`, `ImageBuilderMain`) and 2 passing JUnit 5 tests.
- **Boot Infrastructure:** Downloaded official Limine `v12.12.0` binary release locally (excluded from Git via `.gitignore`) with verified SHA-256 (`94A02D9F4E35708FB3320B3CF371C7D2B8DD7500E4D71B67642BAF8DD626E64B`).
- **Scripts & VS Code:** Added `scripts/build-kernel.ps1`, `scripts/run-qemu.ps1`, `scripts/view-boot-log.ps1`, and VS Code tasks for kernel image build, QEMU launch, QEMU GDB debugging, and COM1 boot log viewing. Updated `scripts/check-environment.ps1` to verify QEMU, OVMF, and Limine.

## [0.1.0-alpha] — Initial Foundation

### Added
- Multi-module Maven repository structure on Java 21 with JUnit Jupiter 5, Surefire, and Enforcer.
- **J-ELF (`elf/javaos-elf`):** Core ELF64 headers (`Elf64_Ehdr`, `Elf64_Phdr`, `Elf64_Shdr`), string table, writer, validator, and 20 JUnit 5 tests.
- VS Code Java/Maven workspace configuration (`.vscode/extensions.json`, `settings.json`, `tasks.json`, `launch.json`).
- Architectural documentation, roadmap, coding standards, ADRs, PowerShell scripts, and GitHub Actions CI.
