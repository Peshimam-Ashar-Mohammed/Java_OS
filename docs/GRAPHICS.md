# First framebuffer graphics milestone

This is a kernel-rendered static scene, not an interactive desktop. J-Core keeps the existing serial/PS/2 shell and, during boot, additionally paints the Limine-provided framebuffer when it is 32-bit RGB with 8-bit red, green, and blue channels.

![QEMU framebuffer capture of the ZenJavaOS purple scene](images/zenjavaos-first-framebuffer.png)

## Architecture

- `LimineProtocol` emits the official Limine framebuffer request in `.limine_requests`; `LimineBoot.getFramebufferResponse()` is a J-AOT intrinsic that loads its response pointer.
- `DesktopGraphics` reads the response, framebuffer pointer, dimensions, pitch, bpp, RGB model, and channel shifts directly through the existing `UnsafeMemory` primitives. It rejects absent or unsupported modes before writing pixels.
- The renderer uses pitch-aware 32-bit stores and bounded solid fills. It has no drawing-loop allocations, double buffer, or damage tracking. The current first frame has a dark purple canvas, top strip, brand lettering, central panel, and decorative dock marks.
- `ZenTheme` is the single source for the initial palette. `DesktopGraphics` is included explicitly in the J-AOT kernel class list.
- This uses the Java 21 → J-AOT → x86-64 kernel path. It does not depend on Swing, JavaFX, or a host GUI toolkit.

## Verification

- `mvn clean test`: 51 tests passed, including the palette test and framebuffer request-layout assertion.
- `scripts/build-kernel.ps1 -SkipMaven`: J-AOT generated and validated the kernel ELF and staged the Limine ESP.
- `scripts/boot-smoke-test.ps1 -SkipBuild`: QEMU reported `[GFX] desktop rendered 1280x800 RGB32`; the smoke test passed all 22 expected markers, including real PS/2 keyboard IRQ input.
- QEMU monitor `screendump` captured the image shown above. This verifies a rendered framebuffer scene, not user interaction.

## Not implemented

There is no graphical text terminal or shell integration, event routing from keyboard to UI, mouse/USB input, pointer, focus, launcher actions, settings, window creation/movement/closing/resizing, notifications, or application runtime. The dock marks are decorative. Only the tested QEMU RGB32 mode is supported; other pixel formats fall back to the existing text shell without framebuffer drawing. There is no double buffering, clipping framework, font subsystem, or redraw/damage tracking yet.

## Next milestone

Add a small framebuffer-independent drawing API and proper bitmap font, then route existing keyboard events into one real graphical terminal surface while keeping serial shell input intact. Mouse discovery and event infrastructure should follow from actual QEMU device behavior before adding window interactions.
