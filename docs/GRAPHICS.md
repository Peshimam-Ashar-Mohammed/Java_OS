# ZenJavaOS graphical terminal v0.2

J-Core now renders the ZenJavaOS purple desktop and a graphical terminal in the Limine-provided framebuffer. The terminal mirrors the existing J-Shell output and accepts the same keyboard stream used by the serial console. It is a first interactive surface, not yet a general desktop environment.

![ZenJavaOS graphical terminal running in QEMU](images/zenjavaos-desktop-v02.png)

## Architecture

- `LimineProtocol` requests the framebuffer; `LimineBoot.getFramebufferResponse()` is a J-AOT intrinsic. `Framebuffer` validates supported RGB32 modes and provides pitch-aware, clipped pixel fills, borders, and lines.
- `DesktopGraphics` paints the purple background and top bar, then initializes `GraphicalTerminal`.
- `BitmapFont` draws an 8x8 ASCII font using a public-domain basic Latin bitmap table. Text drawing handles printable ASCII and newlines. The source bitmap is [font8x8_basic.h](https://github.com/dhepper/font8x8/blob/master/font8x8_basic.h).
- `GraphicalTerminal` provides the terminal surface, text placement, cursor, line editing display, and a 64-line text ring. `Console` keeps sending output to COM1 and mirrors shell-context output to the graphical terminal.
- PS/2 IRQ1 and COM1 input already feed the shared shell input ring. The graphical view reflects that same J-Shell session; the QEMU check typed shell commands through PS/2 IRQ1. Rendering happens from the shell task, not in the keyboard interrupt handler.
- Java 21 source is compiled by J-AOT into the independent x86-64 J-Core kernel. No host GUI toolkit or embedded guest kernel is involved.

## Verification

- `mvn test`: passed across all seven Maven reactor projects, including AOT string access and bitmap-font tests.
- `scripts/build-kernel.ps1 -SkipMaven`: generated the kernel ELF and staged the UEFI/Limine ESP.
- `scripts/boot-smoke-test.ps1 -SkipBuild`: fresh QEMU boot passed all 22 expected serial and shell markers. It exercised help, info, task, memory, uptime, IPC, echo, editing, and shutdown paths with QEMU-injected PS/2 input.
- The screenshot above was captured from the live QEMU display with the QEMU monitor `screendump` command.

## Current limits

- Mouse/IRQ12 input is not implemented. There is no pointer, focus model, window manager, launcher, settings UI, application runtime, file manager, or app installation flow.
- The 64-line terminal ring does not yet have a graphical scrollback navigation control. The screen is a single terminal surface.
- The current keyboard stream is shared with serial input, so both input paths operate on the same shell line/session.
- Only validated 32-bit RGB framebuffer modes are drawn. Other formats retain the serial shell without graphical rendering.
- This milestone does not add double buffering, a general widget toolkit, networking, persistent storage, or a browser.

## Next practical steps

Add IRQ12 only with a tested PS/2 auxiliary-device path, then expose pointer events when the UI has actual actions to perform. In parallel, prioritize persistent block storage and a small filesystem: those are prerequisites for useful file management and application install/remove. Keep each visible control connected to a real, tested operation.
