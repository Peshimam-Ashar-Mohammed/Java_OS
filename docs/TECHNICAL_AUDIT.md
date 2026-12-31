# ZenJavaOS repository audit

Audit date: 2026-12-31. This records the current Windows workspace and the first desktop integration pass after commit `70db190`.

## Build and architecture

- Six active Maven modules: J-ELF, JVM-X, J-AOT, J-Memory, J-Core, and the ESP image builder.
- Java 21 J-AOT emits the constrained native x86-64 kernel; J-ELF validates/stages the ELF64 image. No Linux guest or embedded JVM is involved.
- J-AOT has dedicated callbacks for timer, keyboard, serial RX, and now PS/2 mouse IRQ12 (IDT vector 44).
- `mvn test` passed across the seven-project reactor. `scripts/build-kernel.ps1 -SkipMaven` generated the kernel ELF and staged the UEFI/Limine ESP.

## Desktop integration

- Limine RGB32 framebuffer and reusable drawing primitives remain the display base.
- `DesktopGraphics` starts a branded purple desktop with uptime status, Apps launcher, and the existing graphical J-Shell terminal.
- `WindowManager` connects terminal and read-only Settings panels to mouse events. The terminal remains the real J-Shell, mirrored to COM1.
- `Mouse` initializes the QEMU i8042 PS/2 auxiliary device, receives three-byte packets on IRQ12, and queues pointer deltas/buttons. `DesktopTask` blocks while idle and routes queued events to the UI task context.
- Settings reads framebuffer mode, keyboard path, PMM frame count, J-Heap size, uptime, and decoded mouse event count.
- No persistent storage/filesystem, Files app, network, user processes, package manager, or browser exists. The launcher therefore only includes Terminal and Settings.

## Verification evidence

- `scripts/boot-smoke-test.ps1 -SkipBuild` passed 24 expected serial markers after fresh QEMU UEFI/Limine boot. Output includes `[MOUSE] init=0 vec=44`, IRQ12 routing success, `[GFX] desktop rendered 1280x800 RGB32 terminal=ready`, and `[DESK] task=4 launcher=terminal,settings`.
- The existing PS/2 keyboard and serial shell path passed all command and editing checks.
- The monitor reports a QEMU PS/2 mouse device. Pointer movement/clicks and window operations still need a successful end-to-end QEMU UI test; initialization and handler wiring alone do not establish them.
- The screenshot [zenjavaos-desktop-v02.png](images/zenjavaos-desktop-v02.png) is from the live QEMU monitor `screendump` path.

## Next work

First close the end-to-end mouse input gap and add event/UI tests for pointer bounds, hit-testing, focus, drag, resize, and close/restore. Then implement persistent block I/O and filesystem operations before a Files application. The current settings panel is read-only, and the desktop has no user application lifecycle or networking.
