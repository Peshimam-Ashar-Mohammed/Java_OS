# Coding Standards

These standards apply to all Java source code, tests, scripts, and documentation added to JavaOS.

---

## 1. Java Naming Conventions

- **Packages:** All lowercase, reverse-domain prefix `org.javaos.<subsystem>` (e.g., `org.javaos.elf.model`, `org.javaos.elf.io`, `org.javaos.aot.bytecode`, `org.javaos.kernel.cpu`).
- **JPMS Modules:** Deferred until module APIs stabilize (see [ADR-009](DECISIONS.md)). When introduced, module names will match the primary package root.
- **Classes, Interfaces, Records, Enums:** `UpperCamelCase`.
- **Methods and Fields:** `lowerCamelCase`.
- **Constants (`static final` immutable values):** `UPPER_SNAKE_CASE`.
- **Type Parameters:** Single uppercase letter (`T`, `K`, `V`, `E`) or descriptive `UpperCamelCase` ending in `T` when needed.
- **Clarity over brevity:** Prefer descriptive names (`programHeaderOffset`) over cryptic abbreviations (`phoff`) except when directly mirroring canonical hardware/specification field names with Javadoc explaining the spec name.

---

## 2. Package Organization

- Organize packages by cohesive technical responsibility, not by arbitrary file count.
- Keep host-only toolchain code (`compiler/`, `tools/`) strictly separated from freestanding target code (`kernel/`, `memory/`, `scheduler/`, `drivers/`).
- Avoid circular dependencies between packages and Maven modules.
- Do **not** add empty placeholder classes, stub interfaces, or fake implementations to make modules look populated.

---

## 3. Documentation Requirements

- Every public module, class, record, interface, and non-trivial public method must include concise Javadoc explaining purpose, invariants, preconditions, and failure modes.
- Document hardware bitfields, register offsets, ELF64 offsets, and bytecode assumptions with references to the governing specification (e.g., Intel SDM, System V AMD64 ABI, JVM Specification, Limine Protocol).
- Keep module `README.md` files updated whenever a module transitions status (`Planned` → `In Progress` → `Implemented` → `Tested`).

---

## 4. Unit Testing

- Framework: **JUnit Jupiter 5** executed by **Maven Surefire**.
- Mirror main package paths under `src/test/java/`.
- Test behavior, boundary conditions, invalid inputs, alignment math, and byte-level encoding—not just happy paths.
- Keep host-side unit tests fast, deterministic, and independent of QEMU, network access, or host OS quirks.
- Any bug fix must include a regression test where practical.

---

## 5. Error Handling

- **Host tooling & compiler (`compiler/`, `tools/`):** Fail fast with clear, actionable exceptions containing context (class name, method name, bytecode offset, invalid byte/value). Never silently ignore unsupported bytecode opcodes or emit partial corrupt binaries.
- **Kernel & low-level code (`kernel/`, `memory/`, `drivers/`):** Avoid allocations on fault/panic paths. Validate external inputs (boot structures, hardware responses, disk headers, network packets) before trusting offsets or lengths. Surface unrecoverable failures through a deterministic panic path with diagnostic context.

---

## 6. Memory Safety Considerations

- Keep raw pointer/address operations isolated in small, auditable primitives.
- Never conflate physical addresses and virtual addresses—enforce distinction via types or strict naming conventions.
- Check integer overflow, underflow, sign-extension, and alignment requirements on all offset and size calculations.
- Prefer immutable records and bounded views in host-side tools and compiler IR.

---

## 7. Hardware Access Abstraction

- Direct port I/O (`in`/`out`), MSR access, privileged instructions (`cli`, `sti`, `hlt`, `invlpg`), and MMIO accesses must live behind explicit low-level interfaces.
- Higher-level subsystems (`filesystem/`, `networking/`, `gui/`, `runtime/`) must interact with hardware exclusively through driver and kernel abstractions—never through raw addresses or port numbers.

---

## 8. Compiler Testing

When implementing **J-AOT** (`compiler/javaos-aot`):

- Validate `.class` parsing against real `javac --release 21` output fixtures.
- Test rejection of every unsupported bytecode category explicitly.
- Verify emitted little-endian byte sequences against documented x86_64 instruction encodings and ELF64 header layouts.
- Maintain golden/round-trip tests for core IR lowering and encoding paths.

---

## 9. Truthful Feature Claims

- Never claim support for a Java bytecode feature, JVM capability, hardware driver, filesystem, or network protocol unless it is implemented and verified.
- Label incomplete or planned capabilities explicitly as `Planned` or `In Progress`.
- Do not fabricate screenshots, benchmark numbers, test results, or completion dates.
