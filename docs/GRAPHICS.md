# ZenJavaOS desktop foundation

J-Core boots directly into a purple framebuffer desktop with the existing J-Shell in a terminal window. The top bar includes an Apps menu, uptime status, and branding. The terminal and the initial Settings panel are real kernel-rendered surfaces backed by the live shell, framebuffer mode, keyboard, memory, and timer state.

![ZenJavaOS desktop running in QEMU](images/zenjavaos-desktop-v02.png)

## Components

- `Framebuffer` validates Limine RGB32 modes and provides pitch-aware clipped fills, borders, and lines.
- `BitmapFont` renders ASCII using a public-domain 8x8 basic Latin bitmap table ([source](https://github.com/dhepper/font8x8/blob/master/font8x8_basic.h)).
- `GraphicalTerminal` mirrors the real J-Shell, retains a 64-line text ring, wraps output, and supports the shell's existing editing/history path. COM1 output remains enabled.
- `Mouse` configures the i8042 auxiliary PS/2 port, routes IRQ12 through the I/O APIC to IDT vector 44, assembles three-byte packets, and queues relative movement and buttons. The IRQ handler does not render.
- `DesktopTask` sleeps until mouse events arrive. `WindowManager` owns the launcher, pointer bounds, terminal/settings visibility, focus, titlebar drag, resize, maximize/restore, and close/minimize controls. PS/2 keyboard delivery is paused while Settings has focus; COM1 remains independent.
- Settings currently reports framebuffer dimensions/format, keyboard path, usable PMM frames, J-Heap size, uptime, and decoded mouse packet count. There is no Files entry because persistent storage and a filesystem are not implemented.

## Run and verify

In VS Code, use **Terminal → Run Task…** and choose **ZenJavaOS: Run Desktop**. It builds the Limine ESP and opens a native QEMU window; the window remains interactive. **Run Interactive Serial** keeps COM1 attached to the terminal. **Smoke Test** uses the separate headless QEMU path.

Verified in this workspace:

- `mvn test` passed across the Maven reactor.
- `scripts/build-kernel.ps1 -SkipMaven` compiled the Java kernel to ELF64 and staged the UEFI/Limine ESP.
- `scripts/boot-smoke-test.ps1 -SkipBuild` passed 24 expected serial markers. QEMU reported IRQ12 route success, PS/2 mouse initialization success, graphical desktop startup, and the GUI task. The existing shell command path remained operational.
- A live QEMU monitor reports a QEMU PS/2 mouse device.

## Limits

The monitor-driven mouse movement/click path has not yet been demonstrated end-to-end in the rendered UI. Treat pointer movement, launcher activation, and window controls as implemented but not runtime-verified in this milestone. The software currently uses left-button actions; right/middle buttons are decoded but have no assigned UI actions. Terminal selection and graphical scrollback navigation are not implemented.

Settings is read-only. There is no persistent filesystem, Files application, app installer, browser, network configuration, or user process/application runtime. Only the supported RGB32 framebuffer format is drawn; serial shell remains the fallback if framebuffer setup fails.
