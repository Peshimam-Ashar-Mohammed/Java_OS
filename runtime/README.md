# Java Runtime (`runtime/`)

**Status:** `Planned`

This directory will contain **JVM-X**, the Java execution environment designed to run on top of the J-Core kernel.

## Purpose

JVM-X is distinct from J-AOT:

- **J-AOT** runs on the development host and compiles a freestanding Java subset ahead of time into x86_64 machine code for the kernel.
- **JVM-X** runs inside JavaOS (on top of J-Core and memory management) to provide managed Java execution for OS services, user programs, and desktop components.

The kernel does **not** require JVM-X to boot.

## Planned Responsibilities (Phase 7)

- Object representation and allocation model.
- Minimal core class library subset tailored for JavaOS.
- Execution model (bytecode interpreter and/or integration with ahead-of-time compiled modules).
- Garbage collection design appropriate for bare-metal constraints.
- Exception dispatch and runtime safety checks.

## Dependencies

- `kernel/` (CPU traps, kernel services)
- `memory/` (physical frame allocator, virtual memory, kernel heap)

## Note

This directory is currently documentation-only and is not yet registered as a Maven module. No runtime source code exists yet.

## Related Documentation

- [Java Runtime Strategy](../docs/JAVA_RUNTIME.md)
- [Architecture](../docs/ARCHITECTURE.md)
- [Memory Management](../docs/MEMORY_MANAGEMENT.md)
- [Roadmap](../docs/ROADMAP.md)
