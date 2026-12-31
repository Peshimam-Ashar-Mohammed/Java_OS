# ZenJavaOS product roadmap

ZenJavaOS aims to be a fast, calm, lightweight, ad-free, privacy-respecting desktop operating system. Kernel features are valuable when they unlock reliable everyday use. Keep implementation Java-first and preserve the independent UEFI/Limine/J-Core architecture.

Statuses below distinguish implemented code from runtime verification. The current source and build evidence is summarized in [TECHNICAL_AUDIT.md](TECHNICAL_AUDIT.md).

## Current foundation

| Area | State | Evidence and limits |
| --- | --- | --- |
| J-ELF and J-AOT | Implemented; host tested | Constrained class-file/bytecode and ELF pipeline. Not a general Java compiler. |
| UEFI/Limine and J-Core | Implemented; image build verified | Kernel ELF and ESP staging succeed. Fresh QEMU boot was unavailable in the audited host. |
| Memory and JVM-X | Foundations implemented; partly host tested | Allocator/paging models and metadata; no complete JVM, GC, or process isolation. |
| Interrupts, tasks, IPC, serial shell | Implemented in kernel source; runtime unverified in this audit | Existing tests cover models/parsers. Need fresh QEMU hardware-path regression. |
| Storage, filesystem, user apps, network, GUI | Not implemented | Documentation-only directories are not working subsystems. |

## Milestones

### 1. Reproducible developer and boot loop — in progress

- Keep one-click Windows build, graphical run, interactive serial run, tests, debug, clean, and release staging in VS Code.
- Validate the task flow on a host with native Windows QEMU and OVMF. Confirm serial input remains attached and a user can run shell commands.
- Make headless smoke tests exercise actual prompt, input, scheduler, and shutdown paths. Keep their evidence separate from host tests.
- Acceptance: clean package, generated ELF/ESP validation, fresh UEFI QEMU boot, interactive shell session, and passing repeatable smoke test.

### 2. Persistent storage and files — next practical system milestone

- Define a small block-device API and PCI discovery needed for QEMU VirtIO block.
- Implement bounded, error-reporting sector reads/writes and test the VirtIO queue in QEMU.
- Add a simple on-disk filesystem with directories, files, metadata, and safe path parsing.
- Add shell commands for listing, reading, creating, writing, and deleting files.
- Acceptance: create and read a file, restart the emulator without replacing its data disk, and verify the contents persist.

### 3. Application boundary

- Define a documented syscall ABI and user/kernel transition before labeling kernel tasks as processes.
- Design application metadata and J-AOT-compatible ELF64 loading. Start with separate address spaces and explicit permissions, then add lifecycle and failure handling.
- Acceptance: run and terminate a minimal user application without kernel memory access; verify isolation with negative tests.

### 4. Useful devices and networking

- Establish driver interfaces around tested devices rather than building a broad unused framework.
- Add a QEMU-supported virtual network device and a small, testable network foundation after the process and memory boundaries exist.
- Treat Wi-Fi as a separate hardware/firmware compatibility effort; do not imply support from generic networking code.
- Acceptance: verified network configuration and data transfer in QEMU, with clear connection state and errors.

### 5. Minimal graphical desktop

- Add framebuffer output and graphical input paths with bounded memory use.
- Build a minimal launcher, window/display management, settings, and file access around the application/runtime interfaces.
- Keep defaults quiet: no advertising, forced AI, telemetry, recommendations, or unnecessary resident services.
- Acceptance: keyboard-driven desktop launch, application lifecycle, file management, clear settings, and responsive interaction under measured QEMU conditions.

### 6. Application distribution and browser path

- Define a signed or integrity-checked package format, user-controlled install/update/remove, and a small curated base set.
- Evaluate browser feasibility against the Java runtime, graphics, networking, TLS, and web-platform requirements. Do not claim browser support until real sites work.
- Acceptance: install, run, update, and remove an application; establish a separately scoped browser compatibility target.

## Cross-cutting requirements

- Regression tests at unit, binary, integration, and QEMU levels appropriate to each feature.
- Security review for parsing, disk metadata, user/kernel boundaries, package integrity, and network input.
- Measure boot time, idle memory/CPU, context switches, storage, and rendering before making performance claims.
- Keep release artifacts reproducible and document exact unverified hardware/tool dependencies.
