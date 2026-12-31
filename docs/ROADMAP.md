# ZenJavaOS product roadmap

ZenJavaOS is a Java-first independent x86-64 OS aimed at a calm, fast, lightweight everyday desktop. Prioritize capabilities that make real user workflows possible; avoid advertising, forced AI, telemetry, intrusive recommendations, and unnecessary resident services.

## Current state

| Area | Status | Evidence and limits |
| --- | --- | --- |
| Boot and J-Core | QEMU verified | UEFI/Limine ELF64 boot and serial diagnostics. |
| J-AOT/J-ELF | Host tested | Constrained Java bytecode and ELF pipeline. |
| Serial J-Shell | QEMU verified | Existing commands, PS/2 keyboard, COM1 input/output. |
| Graphical desktop | Integrated; partial QEMU verified | Framebuffer, terminal, Apps menu, Settings, mouse IRQ12 init, GUI task. Mouse-driven UI behavior remains unverified end-to-end. |
| Files, applications, network | Not implemented | No persistent filesystem, user app lifecycle, networking, or browser. |

## Next milestones

### 1. Verify and finish graphical interaction

- Confirm QEMU mouse packets reach the UI task and visibly move the pointer.
- Test launcher clicks, Settings open/close, focus handoff, terminal restore, drag, resize, maximize/restore, and bounds.
- Add host tests for packet decoding, pointer clamping, and hit-testing; add QEMU assertions where monitor injection is reliable.
- Add terminal scroll navigation and selection only after input focus is reliable.

### 2. Persistent files

- Add a bounded VirtIO block interface and QEMU sector read/write verification.
- Add a small filesystem with safe path parsing and real create/list/read/write/delete operations.
- Then add a Files application backed by those operations; do not show placeholder files.

### 3. User applications

- Define a syscall ABI, isolation boundary, application metadata, and J-AOT-compatible loader.
- Add lifecycle, error handling, and integrity-checked user-controlled install/update/remove.
- Only list applications with real launch/close behavior.

### 4. Networking and browser feasibility

- Add a QEMU virtual NIC, then a small verified network configuration and transfer path.
- Treat Wi-Fi as a separate hardware/firmware project.
- Evaluate browser support only after graphics, TLS, storage, networking, and app runtime are measurable.

## Cross-cutting

- Keep hardware IRQ handlers bounded: decode/enqueue/wake only; render and route UI actions in task context.
- Test each feature at host, binary, and QEMU levels appropriate to its behavior.
- Keep the serial shell and fallback available when framebuffer or input initialization fails.
- Measure idle resource use, rendering cost, boot time, and storage behavior before performance claims.
