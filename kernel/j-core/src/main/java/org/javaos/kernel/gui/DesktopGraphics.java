package org.javaos.kernel.gui;

import org.javaos.kernel.boot.LimineBoot;
import org.javaos.kernel.io.Serial;
import org.javaos.kernel.mem.UnsafeMemory;

/** Minimal Limine RGB framebuffer renderer for the first static ZenJavaOS desktop scene. */
public final class DesktopGraphics {
    private static final int FRAMEBUFFER_RGB = 1;
    private static final int BAR_HEIGHT = 44;
    private static int redShift;
    private static int greenShift;
    private static int blueShift;
    private static int fillRgb;
    private static int textRgb;

    private DesktopGraphics() { }

    /** Finds a supported 32-bit RGB framebuffer, paints the initial desktop, and reports it on COM1. */
    public static int initAndRender() {
        long response = LimineBoot.getFramebufferResponse();
        if (response == 0L || UnsafeMemory.readLong(response + 8L) == 0L) {
            Serial.println("[GFX] framebuffer unavailable");
            return 0;
        }
        long fb = UnsafeMemory.readLong(UnsafeMemory.readLong(response + 16L));
        if (fb == 0L) {
            Serial.println("[GFX] framebuffer entry unavailable");
            return 0;
        }

        long address = UnsafeMemory.readLong(fb);
        long widthLong = UnsafeMemory.readLong(fb + 8L);
        long heightLong = UnsafeMemory.readLong(fb + 16L);
        long pitch = UnsafeMemory.readLong(fb + 24L);
        int bpp = UnsafeMemory.readByte(fb + 32L) | (UnsafeMemory.readByte(fb + 33L) << 8);
        int model = UnsafeMemory.readByte(fb + 34L);
        int redShift = UnsafeMemory.readByte(fb + 36L);
        int greenShift = UnsafeMemory.readByte(fb + 38L);
        int blueShift = UnsafeMemory.readByte(fb + 40L);
        if (address == 0L || widthLong < 320L || widthLong > 4096L
                || heightLong < 200L || heightLong > 2160L || pitch < widthLong * 4L
                || pitch > 20000L || bpp != 32 || model != FRAMEBUFFER_RGB
                || UnsafeMemory.readByte(fb + 35L) != 8
                || UnsafeMemory.readByte(fb + 37L) != 8
                || UnsafeMemory.readByte(fb + 39L) != 8) {
            Serial.println("[GFX] unsupported framebuffer format");
            return 0;
        }

        int width = (int) widthLong;
        int height = (int) heightLong;
        DesktopGraphics.redShift = redShift;
        DesktopGraphics.greenShift = greenShift;
        DesktopGraphics.blueShift = blueShift;
        paint(address, pitch, width, height);
        Serial.print("[GFX] desktop rendered ");
        Serial.printInt(width);
        Serial.print("x");
        Serial.printInt(height);
        Serial.println(" RGB32");
        return 1;
    }

    private static void paint(long address, long pitch, int width, int height) {
        setFillColor(ZenTheme.BACKGROUND); fill(address, pitch, 0, 0, width, height);
        setFillColor(ZenTheme.SURFACE); fill(address, pitch, 0, 0, width, BAR_HEIGHT);
        setFillColor(ZenTheme.DEEP); fill(address, pitch, 0, BAR_HEIGHT - 2, width, 2);

        // A small geometric mark and hand-drawn 3x5 lettering keep the first scene allocation-free.
        setFillColor(ZenTheme.PRIMARY); fill(address, pitch, 16, 13, 18, 18);
        setFillColor(ZenTheme.SURFACE); fill(address, pitch, 20, 17, 10, 10);
        drawBrand(address, pitch, 42, 17, 2, ZenTheme.WHITE);

        int cardWidth = 300;
        int cardHeight = 132;
        int left = (width - cardWidth) / 2;
        int top = (height - cardHeight) / 2;
        setFillColor(ZenTheme.SURFACE); fill(address, pitch, left, top, cardWidth, cardHeight);
        setFillColor(ZenTheme.PRIMARY); fill(address, pitch, left, top, cardWidth, 2);
        setFillColor(ZenTheme.DEEP); fill(address, pitch, left + 24, top + 28, 28, 28);
        setFillColor(ZenTheme.ACCENT); fill(address, pitch, left + 31, top + 35, 14, 14);
        drawBrand(address, pitch, left + 66, top + 36, 3, ZenTheme.WHITE);
        setFillColor(ZenTheme.ELEVATED); fill(address, pitch, left + 24, top + 82, cardWidth - 48, 2);
        setFillColor(ZenTheme.ACCENT); fill(address, pitch, left + 24, top + 99, 62, 3);
        setFillColor(ZenTheme.YELLOW); fill(address, pitch, left + cardWidth - 36, top + 97, 12, 7);

        // Quiet dock-like visual anchor; these are decorative marks, not working launch buttons.
        int dockLeft = (width - 150) / 2;
        int dockTop = height - 48;
        setFillColor(ZenTheme.SURFACE); fill(address, pitch, dockLeft, dockTop, 150, 30);
        setFillColor(ZenTheme.PRIMARY); fill(address, pitch, dockLeft + 14, dockTop + 8, 14, 14);
        setFillColor(ZenTheme.ELEVATED); fill(address, pitch, dockLeft + 68, dockTop + 8, 14, 14);
        fill(address, pitch, dockLeft + 122, dockTop + 8, 14, 14);
    }

    private static void drawBrand(long address, long pitch, int x, int y, int scale, int color) {
        textRgb = color;
        drawGlyph(address, pitch, 'Z', x, y, scale);
        drawGlyph(address, pitch, 'E', x + 4 * scale, y, scale);
        drawGlyph(address, pitch, 'N', x + 8 * scale, y, scale);
        drawGlyph(address, pitch, 'J', x + 12 * scale, y, scale);
        drawGlyph(address, pitch, 'A', x + 16 * scale, y, scale);
        drawGlyph(address, pitch, 'V', x + 20 * scale, y, scale);
        drawGlyph(address, pitch, 'A', x + 24 * scale, y, scale);
        drawGlyph(address, pitch, 'O', x + 28 * scale, y, scale);
        drawGlyph(address, pitch, 'S', x + 32 * scale, y, scale);
    }

    private static void drawGlyph(long address, long pitch, int glyph, int x, int y, int scale) {
        int bits = glyphBits(glyph);
        int row = 0;
        while (row < 5) {
            int col = 0;
            while (col < 3) {
                if (((bits >>> (row * 3 + (2 - col))) & 1) != 0) {
                    setFillColor(textRgb);
                    fill(address, pitch, x + col * scale, y + row * scale, scale, scale);
                }
                col = col + 1;
            }
            row = row + 1;
        }
    }

    private static int glyphBits(int glyph) {
        if (glyph == 'Z') return 0b111_001_010_100_111;
        if (glyph == 'E') return 0b111_100_110_100_111;
        if (glyph == 'N') return 0b101_111_111_111_101;
        if (glyph == 'J') return 0b001_001_001_101_111;
        if (glyph == 'A') return 0b010_101_111_101_101;
        if (glyph == 'V') return 0b101_101_101_101_010;
        if (glyph == 'O') return 0b111_101_101_101_111;
        if (glyph == 'S') return 0b111_100_111_001_111;
        return 0;
    }

    private static void setFillColor(int rgb) {
        fillRgb = rgb;
    }

    private static void fill(long address, long pitch, int x, int y, int width, int height) {
        int red = (fillRgb >>> 16) & 255;
        int green = (fillRgb >>> 8) & 255;
        int blue = fillRgb & 255;
        int pixel = (red << redShift) | (green << greenShift) | (blue << blueShift);
        int row = 0;
        while (row < height) {
            int col = 0;
            long rowAddress = address + (long) (y + row) * pitch + (long) x * 4L;
            while (col < width) {
                UnsafeMemory.writeInt(rowAddress + (long) col * 4L, pixel);
                col = col + 1;
            }
            row = row + 1;
        }
    }
}
