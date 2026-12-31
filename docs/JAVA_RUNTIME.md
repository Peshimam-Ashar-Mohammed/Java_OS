# Java Runtime Strategy

**Status:** `Planned` (Design Specification â€” neither J-AOT nor JVM-X is implemented yet)

JavaOS separates **ahead-of-time kernel compilation** from **in-OS managed execution**. This avoids circular bootstrap dependencies and keeps early kernel code minimal and predictable.

---

## 1. Two-Stage Execution Model

### Stage A: J-AOT (Host-Side Ahead-of-Time Compiler)
- **Location:** `compiler/javaos-aot/`
- **Execution environment:** Developer host machine on JDK 21 (Maven build).
- **Input:** `.class` files compiled by `javac --release 21` using a strictly defined **freestanding Java subset**.
- **Output:** Native x86_64 machine code emitted as a freestanding **ELF64** binary.
- **Purpose:** Compile **J-Core** and low-level kernel/driver primitives that must execute directly on hardware with no JVM present.

### Stage B: JVM-X (In-OS Java Execution Environment)
- **Location:** `runtime/`
- **Execution environment:** Target x86_64 hardware running on top of **J-Core**.
- **Input:** Standard bytecode classes/modules targeting the JavaOS runtime profile.
- **Output:** Managed execution for OS services, user programs, and desktop components.
- **Purpose:** Provide garbage collection, object model enforcement, safe memory isolation, and dynamic execution inside JavaOS.

---

## 2. Planned Freestanding Subset for J-AOT (Phase 3)

J-AOT will grow incrementally. It will **not** claim support for full Java 21 bytecode until explicitly implemented and tested.

Initial target capabilities (planned):

- Primitive types: `int`, `long`, `byte`, `short`, `char`, `boolean` (floating-point deferred until SSE/x87 state handling is ready).
- Static methods and static fields (predictable memory layout, zero virtual dispatch overhead).
- Local variables, arithmetic, bitwise shifts/masks, comparisons, and structured branches/loops.
- Compile-time intrinsics for hardware operations (`inb`/`outb`, raw address load/store, `cli`, `sti`, `hlt`).
- Explicit compiler rejection (hard error) for any unsupported opcode, exception table, invokedynamic, or class-library reference.

Planned later additions (post-Phase 4):

- Flat structs / value-like static records for CPU descriptors (GDT, IDT, page table entries).
- Fixed-size typed arrays and bounds-checked memory views.
- Selected non-allocating object patterns once kernel heap initialization exists.

---

## 3. JVM-X Design Goals (Phase 7)

When J-Core and memory management are stable, JVM-X is planned to include:

- **Explicit Object Model:** Documented object header (class pointer, GC mark word, hash/lock bits) and array length layout.
- **Execution Engine:** Start with a clean, verifiable bytecode interpreter to reduce early complexity; evaluate ahead-of-time module caching or JIT compilation only after correctness is established.
- **Garbage Collection:** Begin with a simple, deterministic stop-the-world tracing collector (e.g., mark-and-sweep) backed by J-Core's kernel heap. Defer concurrent/generational collectors until workload data justifies them.
- **Minimal Core Library:** Implement only the subset needed by JavaOS services (`Object`, `String`, basic collections, error/exception types, I/O interfaces) rather than attempting immediate full OpenJDK `java.base` compatibility.

---

## 4. Non-Claims

- JavaOS does **not** currently parse `.class` files.
- JavaOS does **not** currently emit x86_64 instructions or ELF64 binaries.
- JavaOS does **not** currently support Java 21 bytecode features such as `invokedynamic`, lambdas, records, virtual threads, reflection, or garbage collection on target hardware.

---

## 5. Related Documents

- [Architecture](ARCHITECTURE.md)
- [Memory Management](MEMORY_MANAGEMENT.md)
- [Roadmap](ROADMAP.md)
- [Architectural Decisions](DECISIONS.md)
