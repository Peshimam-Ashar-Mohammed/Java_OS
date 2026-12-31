# Compiler Subsystem (`compiler/`)

**Status:** `In Progress` (Phase 7 J-AOT compiler: `int`+`long`, objects, fields, primitive arrays, null/bounds traps, dynamic vtable dispatch â€” 7 unit tests passing & live QEMU verified)

This directory hosts **J-AOT**, JavaOS's pure-Java ahead-of-time compilation toolchain.

## Submodules

| Path | Artifact ID | Status | Description |
| :--- | :--- | :--- | :--- |
| `javaos-aot/` | `org.javaos:javaos-aot` | `Tested` (Bootstrap subset) | Pure-Java `.class` parser, x86_64 emitter, Limine v12 request builder, freestanding bytecode compiler, and CLI (`JAotMain`). |

## Implemented Bootstrap Subset (v0.1)

- **Classfile parser (`org.javaos.aot.bytecode`):** Parses JVM `.class` files up to major version 65 (Java 21), including constant pool entries and `Code` attributes.
- **x86_64 emitter (`org.javaos.aot.compiler.X86Emitter`):** Emits Intel SDM encodings for `cli`, `sti`, `hlt`, `ret`, `mov dx, imm16`, `mov al, imm8`, `mov rsi, imm64`, `out dx, al`, `in al, dx`, `call rel32`, COM1 UART 16550 init, and NUL-terminated COM1 string output.
- **Limine protocol (`org.javaos.aot.compiler.LimineProtocol`):** Emits official v12 start/end markers and base revision 3 descriptor in a writable `.limine_requests` higher-half segment.
- **Supported bytecodes:** `nop`, `iconst_m1..5`, `bipush`, `sipush`, `ldc`/`ldc_w` (`String`/`Integer`), `return`, and `invokestatic` targeting `Cpu`, `PortIo`, and `Serial` intrinsics.
- **Fail-fast behavior:** Any unsupported opcode or method reference throws `AotCompilationException` with exact opcode and bytecode offset.
- **Tests:** 6 JUnit 5 tests passing (including compiling real `javac --release 21` output into a validated ELF64 binary).

## Planned (Not Yet Implemented)

- Local variables, arithmetic, bitwise ops, loops, conditionals, and general static method calls.
- Register allocator and minimal IR.
- Static fields, structs, arrays, and floating-point handling.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Java Runtime Strategy](../docs/JAVA_RUNTIME.md)
- [Roadmap](../docs/ROADMAP.md)
