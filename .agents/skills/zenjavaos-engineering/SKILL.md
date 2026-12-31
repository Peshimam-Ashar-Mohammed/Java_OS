---
name: zenjavaos-engineering
description: Develop, audit, or verify this repository's Java-first ZenJavaOS kernel, compiler, boot workflow, or desktop foundations.
---

# ZenJavaOS engineering

Use this skill for implementation or verification work in this repository. Read the root `AGENTS.md` first for architecture constraints and current limits.

## Decisions

- Choose work by user value: boot and input reliability, storage and files, application execution, networking, then graphical interaction. Avoid feature count work that does not move the product toward an everyday desktop.
- Preserve Java 21, J-AOT/J-ELF, J-Core, JVM-X, and J-Memory. No Linux guest or embedded JVM. Keep any necessary assembly at the CPU boundary and explain why it is needed.
- Distinguish host-side model tests from binary validation and QEMU runtime evidence. State which layer was actually verified.
- Prefer a small, integrated increment with tests and user-facing run instructions over scaffolding disconnected modules.
- Keep IRQ callbacks bounded to packet decoding, queueing, acknowledgement, and wakeup. Route desktop events and render in task context; document and verify the actual QEMU input device path.

## Repository workflow

1. Inspect `git status`, recent history, relevant source, and tests before changing code.
2. Run the narrowest relevant test, then the full Maven build when the change affects integration.
3. For kernel-affecting changes, run `scripts/build-kernel.ps1`; run `scripts/boot-smoke-test.ps1` only when native QEMU and OVMF are available.
4. Keep VS Code task labels and scripts aligned. Interactive QEMU must preserve terminal input; automated smoke tests should use a separate headless path.
5. Update the README or focused docs when user-visible commands, setup, or implementation status changes.
6. Report blockers precisely. Do not describe unrun QEMU behavior as verified.
