# Changelog

All notable changes to JavaOS (**J-Core**) are documented in this file.

## [Unreleased]

### Added — Phase 9: Interactive JavaOS (v0.6)
- **ACPI & I/O APIC (`kernel/j-core/interrupt/`):**
  - Added Limine RSDP request (`LimineProtocol.SECTION_SIZE = 0xD8`, `LimineBoot.getRsdpResponse()`).
  - `AcpiMadt`: discovers RSDP v1/v2 → XSDT/RSDT → MADT (`"APIC"`) via a dedicated read-only+NX ACPI mapping window (`0xFFFF_FFFF_B010_0000`), extracting IOAPIC phys/ID/GSI base and MADT ISOs.
  - `IoApic`: maps IOAPIC uncacheable (`0xFFFF_FFFF_B000_1000`), masks all pins, routes IRQ1 → vector `33` and IRQ4 → vector `36`.
- **Drivers (`kernel/j-core/driver/`):**
  - `Keyboard`: i8042 init, PS/2 Set 1 decoder (Shift, Ctrl, CapsLock, release bit, `0xE0` arrows), 256-byte ring buffer, and race-free blocking wakeup.
  - `SerialRx`: interrupt-driven COM1 RX IRQ4 feeding the same console input ring buffer.
- **IPC & Synchronization (`kernel/j-core/ipc/`):**
  - Implemented `WaitQueue`, `KernelMutex`, `KernelSemaphore`, `MessageChannel`, `IpcHub`, and background `ProducerTask` / `ConsumerTask`.
- **Interactive Console & Shell (`kernel/j-core/console/`):**
  - `Console`: line editing (Backspace, Left/Right, Ctrl+L), ANSI escape decoding, and 4-entry `.bss` history buffer (Up/Down).
  - `Shell` & `ShellTask`: live `help`, `clear`, `info`, `tasks`, `ps`, `mem`, `uptime`, `echo`, `ipc`, `reboot`, and `shutdown` commands.
- **Verification:** `scripts/boot-smoke-test.ps1` boots in native Windows QEMU 11.2.0 and injects real PS/2 `sendkey` hardware scancodes through IOAPIC IRQ1, passing all **20/20** markers (`kbdIrq=92`, `sent=152 recv=152 sum=11628`, `unexp=0 spur=0`, backspace editing, and clean `shutdown`).

### Added — Phase 8: Hardware Interrupts & Preemptive Multitasking (v0.5)
- **J-Interrupts & J-Timer (`kernel/j-core/interrupt/`):**
  - `Interrupts`: legacy dual 8259A PIC remap/mask (`0x20`/`0x28`, mask `0xFF`), atomic `enterCritical`/`exitCritical`, safe `onUnexpectedIrq` (vectors `33..254`, sends EOI) and `onSpuriousIrq` (vector `255`, no EOI).
  - `LocalApic`: `CPUID.01H:EDX[9]` check, `IA32_APIC_BASE` MSR (`0x1B`) enable, dedicated uncacheable 4 KiB MMIO mapping at `0xFFFF_FFFF_B000_0000`, 32-bit aligned `readReg`/`writeReg`, `TPR=0`, `SVR=0x1FF`, and `sendEoi()`.
  - `ApicTimer`: periodic Local APIC timer on vector `32` (divide-by-16) with live tick counter.
- **J-Task & J-Scheduler (`kernel/j-core/task/`):**
  - `TaskLayout`, `TaskState`, `TaskManager`: 128-byte `.bss` TCB table (`MAX_TASKS=8`), lifecycle states (`FREE`, `READY`, `RUNNING`, `BLOCKED`, `TERMINATED`), per-task 16 KiB `RW+NX` VMM-mapped kernel stacks with unmapped 4 KiB guard pages, synthetic 160-byte `iretq` frames (`RFLAGS=0x202`, System V `RSP % 16 == 8`), and generic `taskBootstrap(KernelTaskBody)` entry via JVM-X vtable dispatch.
  - `Scheduler`: round-robin preemptive scheduler driven directly from vector `32` IRQ stub, with `inScheduler` re-entrancy guard and `lockPreemption`/`unlockPreemption` critical-section deferral.
  - 3 independent preemptive tasks (`AlphaTask`, `BetaTask`, `GammaTask`) executing distinct compute workloads with `IF=1` and zero voluntary yields.
- **J-AOT & KernelRuntimeEmitter:**
  - Added `emitTimerIrqStub` (15-GPR save, 16B alignment, `mov rsp, rax` context switch, `iretq`) and `emitSafeIrqStub` (`r12`-preserved alignment for unexpected/spurious IRQs).
  - Added `NamedAddrFixup`, `Cpu` intrinsics (`cpuidEdx`, `readMsr`, `writeMsr`, `haltOnce`, `pause`, `readRflags`, `saveInterruptsAndDisable`, `restoreInterrupts`), `UnsafeMemory.readInt`/`writeInt`, `PortIo.inByte`, and `TaskManager` bootstrap/ref intrinsics.
- **Verification:** `scripts/boot-smoke-test.ps1` passes all **18** COM1 markers on native Windows QEMU 11.2.0 (`kernel.elf` = `53,752` bytes; `ticks=14 switches=14 preempts=11 unexp=0 spur=0`, all 3 tasks terminate with `state=4`).

### Added — Phase 7: JVM-X Foundations & Kernel Heap (v0.4)
- **JVM-X Module (`runtime/jvm-x`):** Independent Maven module (no `javaos-aot` dependency) defining canonical 16-byte `ObjectHeader`, `ArrayType`, `ClassMetadata` (inherited field offsets + vtable override slot preservation), and `RuntimeErrorCode` (2 JUnit 5 tests).
- **J-Heap (`kernel/j-core/mem/JHeap.java`):** Bare-metal 256 KiB kernel heap backed by live `BareMetalPmm` + `BareMetalVmm`, bounded by unmapped leading (`0xA0000000`) and trailing (`0xA0041000`) 4 KiB guard pages, with 32/64/128/256B slab allocator, first-fit splitting free-list allocator, bump backing region, and double-free rejection.
- **J-AOT Objects, Arrays, Fields & Polymorphism (`compiler/javaos-aot`):**
  - Parsed class `fields` table (`ClassFile.FieldInfo`) and `FieldRef` resolution.
  - Added `aconst_null`, `aload*`, `astore*`, `areturn`, `ifnull`, `ifnonnull`, `if_acmpeq`, `if_acmpne`, `new`, `invokespecial`, `invokevirtual` (dynamic `.data` vtable dispatch), `getfield`, `putfield`, `getstatic`, `putstatic`, `newarray`, `arraylength`, `iaload/iastore`, `laload/lastore`, `baload/bastore`.
  - Emitted automatic runtime traps (`NullPointerException`, `ArrayIndexOutOfBoundsException`, `NegativeArraySizeException`, `OutOfMemoryError`).
  - Fixed reference parameter slot width (`ParamSpec(is64Bit, slotWidth)` — `1` JVM local slot for object/array refs, `2` for `long`).
- **Live QEMU Verification (`Counter`, `DoubleCounter`, `int[]`, `JHeap`):**
  - `mvn --batch-mode clean test` passes **42/42** JUnit 5 tests across 6 modules.
  - `scripts/boot-smoke-test.ps1` passes all **11** COM1 markers on native Windows QEMU 11.2.0 (`[HEAP] init=0 totalKiB=256 guardLow=0 guardHigh=0`, `[HEAP] free=0 dblReject=-2 reuse=OK slabs=1 dblCount=2`, `[ARR] len=5 sum=150`, `[JVMX] a=11 b=12 created=2`, `[PF] demandPage=OK`).

### Added — Phase 6: CPU Exception Architecture & Bare-Metal Memory Management (v0.3)
- **CPU Exceptions & 64-bit TSS (`compiler/javaos-aot`, `kernel/j-core`):**
  - Added 16-byte 64-bit TSS descriptor in GDT (`0x28`/`0x30`), `ltr 0x28`, and 104-byte TSS with `IST1` pointing to a dedicated 16 KiB `#DF` stack in `.bss`.
  - Replaced single exception stub with 32 normalized per-vector stubs (synthesizing error code `0` for non-error-code vectors, preserving real CPU error code for `8,10,11,12,13,14,17,21,29,30`), saving all 15 GPRs in `isr_common`, and wiring `#DF` (vector 8) to `IST=1`.
  - Verified live `#BP` (vector 3, `err=0x0`) and live `#PF` (vector 14, `err=0x2`, `CR2=0xFFFFFFFF90001000`) demand-paging fault/retry via `iretq`.
- **J-AOT 64-bit `long`, Memory Intrinsics & Multi-Class Compilation:**
  - Added `lconst_0/1`, `ldc2_w`, `lload*`, `lstore*`, `ladd/lsub/lmul/ldiv/lrem/lneg/land/lor/lxor/lshl/lshr/lushr`, `lcmp`, `i2l`, `l2i`, `lreturn`, `pop2`, `dup2`.
  - Added multi-class `compileKernel(List<ClassFile>, entryClass, entryMethod)` and zero-file-size 64 KiB `.bss` (`NOBITS`) segment.
  - Added `UnsafeMemory` intrinsics (`readByte`, `writeByte`, `readLong`, `writeLong`, `bssBase`), `Cpu.readTaskRegister`, `Cpu.readCr2`, `Cpu.readCr3`, `Cpu.invlpg`, `Cpu.readTssIst1`.
  - Added `PT_LOAD` virtual-address overlap validation inside `Elf64Validator` after moving segments to non-overlapping 1 MiB higher-half windows (`0x80000000`–`0x80400000`).
- **Live Bare-Metal PMM & 4-Level VMM (`kernel/j-core`):**
  - Implemented `BareMetalPmm` (16 KiB bitmap covering 512 MiB, frame `0` protected, strict `USABLE`-only unlocking, double-free & zero-free rejection).
  - Implemented `BareMetalVmm` (live `CR3` 4-level walk via HHDM, intermediate table allocation from PMM, safe refusal to overwrite existing present mappings, `invlpg`, `translate`, `unmapPage`, and `#PF` demand-page handler).
- **Verification:** `mvn --batch-mode test` passes **40/40** JUnit 5 tests across 5 modules; `scripts/boot-smoke-test.ps1` passes all **14** COM1 markers on native Windows QEMU 11.2.0 + EDK2 OVMF + Limine `v12.12.0`.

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
