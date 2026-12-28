# Contributing to JavaOS

Thank you for contributing to **JavaOS** (codename **J-Core**). JavaOS is an early-stage, long-term operating systems project implemented primarily in Java 21.

---

## Before You Start

1. Read [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md) and [docs/DECISIONS.md](../docs/DECISIONS.md).
2. Follow [docs/CODING_STANDARDS.md](../docs/CODING_STANDARDS.md).
3. Check [docs/ROADMAP.md](../docs/ROADMAP.md) to confirm which phase your change targets.

---

## Core Project Rules

- **No custom C, C++, or Python:** Custom compiler, kernel, runtime, driver, service, and build-tool implementations must be written in Java 21.
- **No fake implementations:** Do not commit empty stub classes, placeholder kernels, or misleading comments claiming unimplemented features work.
- **Honest status labels:** Use `Planned`, `In Progress`, `Implemented`, and `Tested` accurately in all documentation.
- **No committed build artifacts:** Never commit `target/`, JARs, ISOs, disk images, binaries, or IDE settings.

---

## Development Workflow

1. Create a focused branch from `main`.
2. Make minimal, well-scoped changes with Javadoc and unit tests where applicable.
3. Verify your environment and build locally:

```powershell
.\scripts\check-environment.ps1
.\scripts\build.ps1
```

4. Ensure `mvn clean test` passes with zero errors.
5. Open a pull request describing what changed, why it changed, and how it was verified.
