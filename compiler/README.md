# Compiler Subsystem (`compiler/`)

**Status:** `In Progress` (Maven scaffold only — no compiler logic implemented)

This directory hosts JavaOS's ahead-of-time compilation toolchain, written in Java 21.

## Submodules

| Path | Artifact ID | Status | Description |
| :--- | :--- | :--- | :--- |
| `javaos-aot/` | `org.javaos:javaos-aot` | `In Progress` (Scaffold) | J-AOT compiler module. Currently contains only `pom.xml` and `module-info.java`. |

## Role in JavaOS

**J-AOT** is the ahead-of-time compiler that will translate a strictly defined, freestanding subset of Java bytecode into x86_64 native machine code packaged as ELF64 binaries.

J-AOT is **not** a full JVM and does **not** initially support the full Java 21 bytecode specification. It exists specifically to compile the J-Core native kernel and early low-level runtime components before JVM-X exists.

## Planned Responsibilities

- **Phase 2:** ELF64 binary emitter (headers, program headers, sections, relocations, symbol tables).
- **Phase 3:** Java `.class` file parser, subset bytecode verifier, minimal intermediate representation (IR), and x86_64 machine code emitter.
- Emit freestanding ELF64 binaries compatible with the Limine boot protocol.

## Non-Goals (Initial Phases)

- Full Java 21 language/bytecode coverage.
- Dynamic class loading, reflection, or runtime JIT compilation.
- Full standard library (`java.base`) compilation.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Java Runtime Strategy](../docs/JAVA_RUNTIME.md)
- [Roadmap](../docs/ROADMAP.md)
- [Coding Standards](../docs/CODING_STANDARDS.md)
