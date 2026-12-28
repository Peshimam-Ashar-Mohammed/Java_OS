# Graphics & Desktop (`gui/`)

**Status:** `Planned`

This directory will contain the graphics compositor, windowing primitives, and **JavaOS Desktop** environment.

## Purpose

Provide a clean graphical user interface running on top of JavaOS services and JVM-X, rendering into the linear framebuffer provided by UEFI/Limine or future GPU drivers.

## Planned Responsibilities (Phase 12)

- Software framebuffer renderer (pixels, rectangles, clipping, alpha blending).
- Bitmap font rendering and text console surface.
- Basic window manager and event dispatch (keyboard/pointer input).
- Core graphical toolkit primitives (surfaces, layout, controls).
- Minimal shell/desktop environment.

## Dependencies

- `drivers/` (framebuffer, keyboard, mouse)
- `runtime/` (JVM-X)
- `scheduler/` (UI event loop and concurrent services)
- `filesystem/` (fonts, icons, configuration assets)

## Note

This directory is currently documentation-only and is not yet registered as a Maven module. No GUI code exists yet.

## Related Documentation

- [Architecture](../docs/ARCHITECTURE.md)
- [Roadmap](../docs/ROADMAP.md)
