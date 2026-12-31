# Java Runtime (`runtime/`)

**Status:** `In Progress` (`jvm-x` metadata/object model implemented & tested; live objects, arrays & vtable dispatch verified in QEMU)

This directory contains **JVM-X**, the independent Java runtime specification and metadata layer for JavaOS.

## Submodules

| Path | Artifact ID | Status | Description |
| :--- | :--- | :--- | :--- |
| `jvm-x/` | `org.javaos:javaos-jvmx` | `Tested` | Canonical 16-byte `ObjectHeader`, `ArrayType`, `ClassMetadata` (inherited fields & vtable slots), and `RuntimeErrorCode`. |

## Object Header Layout (16 bytes)

```text
+0x00 (8B): vtableOrClassPtr  (per-class vtable address for instances; 0xFFFF0000|atype tag for arrays)
+0x08 (8B): markWord          (bits 0..1 GC state, bit 2 array flag, bits 32..63 array length)
```

## Independence

`javaos-jvmx` has **zero** dependency on `javaos-aot`. J-AOT consumes `javaos-jvmx` to stay strictly aligned with the runtime's object layout, array sizing, and vtable slot rules.

## Planned Next

- Tracing garbage collector (mark-and-sweep) backed by `J-Heap`.
- `java.lang.String` and minimal core class library subset.
- Runtime bytecode interpreter for dynamically loaded classes.

## Related Documentation

- [Java Runtime Strategy](../docs/JAVA_RUNTIME.md)
- [Architecture](../docs/ARCHITECTURE.md)
- [Roadmap](../docs/ROADMAP.md)
