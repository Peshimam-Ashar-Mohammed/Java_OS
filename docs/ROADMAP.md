# ZenJavaOS product roadmap

ZenJavaOS aims to be a fast, calm, lightweight everyday desktop operating system: ad-free, user-controlled, and free of forced AI features and unnecessary background services. The Java-first independent-kernel architecture stays central, while practical user value sets the order of work. Current implementation and evidence are in [TECHNICAL_AUDIT.md](TECHNICAL_AUDIT.md).

## Current foundation

| Area | State | Evidence and limits |
| --- | --- | --- |
| J-ELF and J-AOT | Implemented; host tested | Constrained class-file/bytecode and ELF pipeline, not a general Java compiler. |
| UEFI/Limine and J-Core | Implemented; QEMU verified | Fresh UEFI boot and validated kernel/ESP staging. |
| Memory, JVM-X, tasks, IPC | Foundations implemented; partly host tested | No complete JVM, process isolation, or full memory protection. |
| Serial J-Shell | Implemented; QEMU smoke tested | Existing commands and shared PS/2/COM1 shell input path work. |
| Graphical terminal | v0.2 implemented; QEMU verified | Purple RGB32 frame, bitmap font, mirrored J-Shell output, shared keyboard input. No mouse or window actions. |
| Storage, filesystem, applications, networking | Not implemented | No persistent user data, app loader, network stack, or browser. |

## Milestones

### 1. Persistent storage and files — next practical system milestone

- Define a small block-device API and PCI discovery for QEMU VirtIO block.
- Implement bounded sector reads/writes with useful errors, then verify the queue in QEMU.
- Add a small persistent filesystem with directories, files, metadata, and safe path handling.
- Add shell commands to list, read, create, write, and delete files.
- Acceptance: create and read a file, reboot without replacing the data disk, and verify persistence.

### 2. Mouse input and useful graphical actions

- Add PS/2 auxiliary-device initialization and IRQ12 routing only after the device path is validated in QEMU.
- Route actual pointer/button events through a bounded UI event path.
- Use pointer actions for real terminal or desktop operations; do not add decorative click targets.
- Acceptance: QEMU reports device initialization and a testable pointer action reaches the intended UI surface without breaking PS/2 keyboard or serial shell input.

### 3. Application boundary

- Document a syscall ABI and user/kernel transition before calling kernel tasks processes.
- Define application metadata and J-AOT-compatible loading with separate address spaces and explicit permissions.
- Add lifecycle and failure handling.
- Acceptance: run and terminate a minimal user application without kernel memory access, and verify isolation with negative tests.

### 4. Useful devices and networking

- Add only device interfaces needed by tested drivers.
- Start with a QEMU virtual network device after process and memory boundaries are in place.
- Treat Wi-Fi as a separate hardware and firmware compatibility effort.
- Acceptance: verified network configuration and data transfer in QEMU, with clear connection state and errors.

### 5. Minimal everyday desktop

- Build the desktop shell around working terminal, file management, settings, and application lifecycle.
- Provide user-controlled install, update, and remove through a small package format with integrity checks.
- Keep defaults quiet: no advertising, forced AI, telemetry, intrusive recommendations, or unnecessary resident services.
- Acceptance: boot to a usable desktop, manage files, configure the system, and install/run/remove a real application.

### 6. Browser path

- Evaluate browser compatibility against the Java runtime, graphics, networking, TLS, and web-platform requirements.
- Do not claim browser support until real sites work and the resource cost is measured.

## Cross-cutting requirements

- Keep tests appropriate to unit, binary, integration, and QEMU behavior.
- Review parsing, disk metadata, user/kernel boundaries, package integrity, and network input.
- Measure boot time, idle memory/CPU, context switches, storage, and rendering before making performance claims.
- Keep artifacts reproducible and document unverified hardware and tool dependencies.
