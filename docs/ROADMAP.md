# ZenJavaOS product roadmap

ZenJavaOS aims to be a fast, calm, lightweight, ad-free, privacy-respecting desktop operating system. Kernel features are valuable when they unlock reliable everyday use. Keep implementation Java-first and preserve the independent UEFI/Limine/J-Core architecture.

Statuses below distinguish implemented code from runtime verification. The current source and build evidence is summarized in [TECHNICAL_AUDIT.md](TECHNICAL_AUDIT.md).

## Current foundation

| Area | State | Evidence and limits |
| --- | --- | --- |
| J-ELF and J-AOT | Implemented; host tested | Constrained class-file/bytecode and ELF pipeline. Not a general Java compiler. |
| UEFI/Limine and J-Core | Implemented; fresh QEMU verified | Kernel ELF/ESP staging and UEFI boot succeed. |
| Memory and JVM-X | Foundations implemented; partly host tested | Allocator/paging models and metadata; no complete JVM, GC, or process isolation. |
| Interrupts, tasks, IPC, serial shell | Implemented; QEMU smoke tested | Serial/PS2 shell, scheduler, and IPC startup checks pass. |
| Framebuffer | Static RGB32 scene implemented; QEMU verified | Limine mode discovery, pitch-aware pixel stores, palette, and captured scene. No interactive UI. |
| Storage, filesystem, user apps, networking, graphical input | Not implemented | No persistent user data, app loader, network stack, or mouse/UI input. |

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

### 5. Interactive graphical desktop (foundation started)

- Keep the verified framebuffer scene and add a bitmap font plus reusable clipped drawing operations.
- Route keyboard events to a real graphical terminal that executes the existing shell commands. Preserve serial shell access.
- Add actual mouse discovery and event input before exposing a pointer or clickable launcher. Then add focus, window movement/close, and real terminal/settings actions.
- Keep app launching and file management behind storage and application-lifecycle foundations; do not show fake actions.
- Keep defaults quiet: no advertising, forced AI, telemetry, recommendations, or unnecessary resident services.
- Acceptance: QEMU boots to the scene, keyboard operates the graphical terminal and existing commands, mouse/window interactions work where exposed, and serial shell regression stays green.

### 6. Application distribution and browser path

- Define a signed or integrity-checked package format, user-controlled install/update/remove, and a small curated base set.
- Evaluate browser feasibility against the Java runtime, graphics, networking, TLS, and web-platform requirements. Do not claim browser support until real sites work.
- Acceptance: install, run, update, and remove an application; establish a separately scoped browser compatibility target.

## Cross-cutting requirements

- Regression tests at unit, binary, integration, and QEMU levels appropriate to each feature.
- Security review for parsing, disk metadata, user/kernel boundaries, package integrity, and network input.
- Measure boot time, idle memory/CPU, context switches, storage, and rendering before making performance claims.
- Keep release artifacts reproducible and document exact unverified hardware/tool dependencies.
