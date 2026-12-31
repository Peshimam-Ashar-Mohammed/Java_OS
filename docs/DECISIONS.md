# Architectural Decision Records (ADR)

This log documents major architectural choices for JavaOS, their context, reasoning, and trade-offs.

---

## ADR-001: Java-First Operating System Without Linux or Embedded Host JVM

- **Status:** Accepted
- **Context:** Building an independent operating system requires selecting a primary language and determining whether to sit on top of an existing kernel/runtime.
- **Decision:** Build JavaOS independently with **no Linux kernel** and **no pre-existing JVM** inside the target operating system. Write all custom compiler, kernel, runtime, driver, service, and GUI code in **Java 21**. Do not write custom C, C++, or Python.
- **Consequences:**
  - *Positive:* Strong type safety, single primary language across the entire stack, clear architectural identity, genuine OS independence.
  - *Trade-off:* Higher initial engineering effort; requires building a custom ahead-of-time compiler (J-AOT) and eventually a custom runtime (JVM-X).

---

## ADR-002: Ahead-of-Time Compiler (J-AOT) Before In-OS Runtime (JVM-X)

- **Status:** Accepted
- **Context:** Bare-metal x86_64 CPUs execute native machine code, not Java bytecode. A full JVM requires memory management, scheduling, and basic OS services that do not exist yet at power-on.
- **Decision:** Separate **J-AOT** (host-side compiler translating a freestanding Java subset into native x86_64 ELF64) from **JVM-X** (future managed runtime executing on top of J-Core).
- **Consequences:**
  - *Positive:* Breaks the chicken-and-egg bootstrap problem cleanly. Early kernel code can boot natively without waiting for a garbage collector or full bytecode interpreter.
  - *Trade-off:* Kernel code must adhere to a restricted freestanding subset of Java until higher-level runtime layers exist.

---

## ADR-003: Target x86_64 Architecture with ELF64 Executables

- **Status:** Accepted
- **Context:** Need a well-supported 64-bit target architecture and standard binary container format.
- **Decision:** Target **x86_64 (AMD64)** using **ELF64 (little-endian)** as the kernel and native executable format.
- **Consequences:**
  - *Positive:* Extensive documentation (Intel/AMD manuals, System V ABI), ubiquitous virtualization via QEMU, strong compatibility with modern bootloaders.
  - *Trade-off:* Must handle x86_64 legacy quirks (GDT, TSS, IDT, APIC, 4-level paging, variable-length instruction encoding).

---

## ADR-004: Pre-Existing UEFI (OVMF) and Limine Boot Infrastructure

- **Status:** Accepted
- **Context:** Writing a UEFI/BIOS bootloader from scratch requires native firmware toolchains and distracts from core JavaOS goals (J-AOT and J-Core).
- **Decision:** Use **UEFI / OVMF** firmware and the **Limine** bootloader as a documented, pre-existing external bootstrap boundary.
- **Consequences:**
  - *Positive:* Clean transition directly to 64-bit long mode, built-in ELF64 loading, memory map, HHDM, and linear framebuffer handoff without custom C/assembly bootloader code.
  - *Trade-off:* Introduces an external binary dependency that must be pinned, verified, and excluded from custom-code purity claims.

---

## ADR-005: Apache Maven 3.9+ Multi-Module Build on Java 21

- **Status:** Accepted
- **Context:** Need a standard, reliable, cross-platform build system that enforces Java 21 compilation, UTF-8 encoding, dependency consistency, and unit testing on Windows 11 and Linux CI.
- **Decision:** Use **Apache Maven 3.9+** with explicit `<modules>`, `dependencyManagement` (JUnit 5 BOM), `maven-compiler-plugin` (`release=21`), `maven-surefire-plugin`, and `maven-enforcer-plugin`. Register only real modules (`elf/javaos-elf` and `compiler/javaos-aot`).
- **Consequences:**
  - *Positive:* Predictable CI builds, zero Python/Make dependencies, honest module graph.
  - *Trade-off:* More verbose XML than Gradle; accepted for stability and minimal hidden magic.

---

## ADR-006: Windows PowerShell Scripts for Thin Local Workflow Wrappers

- **Status:** Accepted
- **Context:** Development takes place primarily on Windows 11, and Python is excluded from build scripts.
- **Decision:** Provide thin PowerShell scripts (`check-environment.ps1`, `build.ps1`, `clean.ps1`) for local developer convenience. Keep substantial build/packaging logic inside Java/Maven tools (`tools/image-builder`).
- **Consequences:**
  - *Positive:* Native Windows 11 execution with zero extra scripting runtimes.
  - *Trade-off:* Scripts are Windows-oriented; CI and cross-platform users invoke standard `mvn` commands directly.

---

## ADR-007: Documentation-Only Module Directories Until Implemented

- **Status:** Accepted
- **Context:** An operating system spans many subsystems (kernel, memory, scheduler, drivers, filesystem, networking, GUI), most of which are not ready to implement during Phase 1.
- **Decision:** Create the planned directory structure with descriptive `README.md` files, but register **only** active Maven modules in the root `pom.xml`. Do not create empty Java classes or fake tests.
- **Consequences:**
  - *Positive:* Accurate, honest repository state and clean builds with zero misleading boilerplate.
  - *Trade-off:* Modules must be formally added to `pom.xml` as each roadmap phase begins.

---

## ADR-008: MIT License

- **Status:** Accepted
- **Context:** An open-source operating system repository requires an explicit license before public collaboration.
- **Decision:** License the repository under the **MIT License** (see [LICENSE](../LICENSE)).
- **Consequences:**
  - *Positive:* Simple, permissive, widely understood by contributors and tooling.
  - *Trade-off:* Minimal copyleft guarantees; acceptable for this project's goals.

---

## ADR-009: Defer JPMS `module-info.java` Descriptors Until APIs Stabilize

- **Status:** Accepted
- **Context:** Early-stage modules (`javaos-elf`, `javaos-aot`) are evolving rapidly and do not yet define stable public export boundaries. An empty `module-info.java` in `javaos-aot` added friction with classpath-based IDE test runners and offered no isolation benefit yet.
- **Decision:** Remove `compiler/javaos-aot/src/main/java/module-info.java` and configure Maven Surefire with `<useModulePath>false</useModulePath>` until module APIs stabilize.
- **Consequences:**
  - *Positive:* Simpler JUnit 5 discovery in Maven and VS Code Test Runner; fewer premature module boundary edits.
  - *Trade-off:* JPMS encapsulation checks are deferred until a later milestone.

---

## ADR-010: Fixed 8-Byte Stack Slots and Register-Preserving Runtime Helpers in J-AOT

- **Status:** Accepted
- **Context:** Phase 5 requires J-AOT to compile Java local variables, loops, conditionals, integer arithmetic, bitwise operations, and multi-method static calls reliably without introducing a complex register allocator prematurely.
- **Decision:** Allocate 8 bytes per JVM local slot inside a 16-byte-aligned System V frame (`push rbp; mov rbp, rsp; sub rsp, frameSize`), evaluate expressions using the hardware stack (`push rax` / `pop rax`), pass up to 6 `int` arguments in `rdi..r9`, and make all COM1/runtime helper routines preserve caller-visible registers.
- **Consequences:**
  - *Positive:* Simple, predictable codegen; verified live inside QEMU with `sumRange(1,10)=55`, `factorial(5)=120`, and `bitwiseCheck(0x0F,0x33)=0x0000003C`.
  - *Trade-off:* Higher instruction count and stack traffic than register-allocated code; acceptable until an optimizing IR is added.

---

## ADR-011: 1 MiB Higher-Half Segment Spacing and Validator Overlap Enforcement

- **Status:** Accepted
- **Context:** During Phase 6 bring-up, `.text` grew to `0x2be3` bytes (~11 KiB), overlapping `.rodata` (`0xFFFFFFFF80001000`) and `.limine_requests` (`0xFFFFFFFF80002000`), which prevented Limine from loading the kernel.
- **Decision:** Space `.text`, `.rodata`, `.limine_requests`, `.data`, and `.bss` into separate 1 MiB virtual windows (`0xFFFFFFFF80000000`–`0xFFFFFFFF80400000`) and enforce a `PT_LOAD` virtual-range overlap check inside `Elf64Validator`.
- **Consequences:**
  - *Positive:* Eliminates silent segment collisions as kernel code grows; fails fast during ELF validation/tests.
  - *Trade-off:* Virtual address space is sparse across 5 MiB; zero physical or file-size overhead.

---

## ADR-012: Independent JVM-X Object Header & Unified 8-Byte Field Slots

- **Status:** Accepted
- **Context:** Phase 7 introduces bare-metal Java objects, primitive arrays, inheritance, and polymorphic virtual dispatch without coupling the runtime specification to the J-AOT compiler.
- **Decision:** Place `ObjectHeader`, `ArrayType`, `ClassMetadata`, and `RuntimeErrorCode` inside an independent `runtime/jvm-x` Maven module consumed by `javaos-aot`. Use a 16-byte header (`+0x00` vtable/type-tag pointer, `+0x08` GC mark word + array flag + 32-bit array length), 8-byte aligned instance field slots, and `.data`-resident per-class vtables where overrides keep identical slot indices.
- **Consequences:**
  - *Positive:* Runtime metadata evolves independently from compiler codegen; `INVOKEVIRTUAL` is a single null check + 2 memory loads + indirect `call`.
  - *Trade-off:* Instance fields use 8 bytes even for `int`/`boolean`, prioritizing simplicity and alignment before compact object layout optimization.
