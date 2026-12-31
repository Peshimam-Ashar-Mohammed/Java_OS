package org.javaos.kernel.gui;

import org.javaos.kernel.boot.LimineBoot;
import org.javaos.kernel.mem.UnsafeMemory;

/** Validated, pitch-aware access to the Limine-provided 32-bit RGB framebuffer. */
public final class Framebuffer {
    private static final int RGB_MODEL = 1;
    private static long address;
    private static long pitch;
    private static int screenWidth;
    private static int screenHeight;
    private static int redShift;
    private static int greenShift;
    private static int blueShift;
    private static int initialized;

    private Framebuffer() { }

    /** Initializes only a bounded 32-bit RGB framebuffer with non-overlapping 8-bit channels. */
    public static int init() {
        long response = LimineBoot.getFramebufferResponse();
        if (response == 0L || UnsafeMemory.readLong(response + 8L) == 0L) return 0;
        long entries = UnsafeMemory.readLong(response + 16L);
        if (entries == 0L) return 0;
        long fb = UnsafeMemory.readLong(entries);
        if (fb == 0L) return 0;

        long candidateAddress = UnsafeMemory.readLong(fb);
        long width = UnsafeMemory.readLong(fb + 8L);
        long height = UnsafeMemory.readLong(fb + 16L);
        long candidatePitch = UnsafeMemory.readLong(fb + 24L);
        int bpp = UnsafeMemory.readByte(fb + 32L) | (UnsafeMemory.readByte(fb + 33L) << 8);
        int model = UnsafeMemory.readByte(fb + 34L);
        int rSize = UnsafeMemory.readByte(fb + 35L);
        int rShift = UnsafeMemory.readByte(fb + 36L);
        int gSize = UnsafeMemory.readByte(fb + 37L);
        int gShift = UnsafeMemory.readByte(fb + 38L);
        int bSize = UnsafeMemory.readByte(fb + 39L);
        int bShift = UnsafeMemory.readByte(fb + 40L);
        if (candidateAddress == 0L || width < 320L || width > 4096L
                || height < 200L || height > 2160L || candidatePitch < width * 4L
                || candidatePitch > 20000L || bpp != 32 || model != RGB_MODEL
                || rSize != 8 || gSize != 8 || bSize != 8
                || rShift > 24 || gShift > 24 || bShift > 24
                || rShift == gShift || rShift == bShift || gShift == bShift) return 0;

        address = candidateAddress;
        pitch = candidatePitch;
        screenWidth = (int) width;
        screenHeight = (int) height;
        redShift = rShift;
        greenShift = gShift;
        blueShift = bShift;
        initialized = 1;
        return 1;
    }

    public static int isInitialized() { return initialized; }
    public static int width() { return screenWidth; }
    public static int height() { return screenHeight; }

    /** Fills a clipped rectangle; negative or empty rectangles are ignored. */
    public static void fillRect(int x, int y, int width, int height, int rgb) {
        if (initialized == 0 || width <= 0 || height <= 0) return;
        long right = (long) x + width;
        long bottom = (long) y + height;
        int left = x < 0 ? 0 : x;
        int top = y < 0 ? 0 : y;
        int clippedRight = right > screenWidth ? screenWidth : (int) right;
        int clippedBottom = bottom > screenHeight ? screenHeight : (int) bottom;
        if (left >= clippedRight || top >= clippedBottom) return;
        int pixel = (((rgb >>> 16) & 255) << redShift)
                | (((rgb >>> 8) & 255) << greenShift)
                | ((rgb & 255) << blueShift);
        int row = top;
        while (row < clippedBottom) {
            long pixelAddress = address + (long) row * pitch + (long) left * 4L;
            int col = left;
            while (col < clippedRight) {
                UnsafeMemory.writeInt(pixelAddress, pixel);
                pixelAddress = pixelAddress + 4L;
                col = col + 1;
            }
            row = row + 1;
        }
    }

    public static void clear(int rgb) { fillRect(0, 0, screenWidth, screenHeight, rgb); }

    public static void drawBorder(int x, int y, int width, int height, int rgb) {
        if (width <= 0 || height <= 0) return;
        fillRect(x, y, width, 1, rgb);
        fillRect(x, y + height - 1, width, 1, rgb);
        fillRect(x, y, 1, height, rgb);
        fillRect(x + width - 1, y, 1, height, rgb);
    }

    /** Bresenham line drawing clipped by the bounded single-pixel primitive. */
    public static void drawLine(int x0, int y0, int x1, int y1, int rgb) {
        int dx = x1 >= x0 ? x1 - x0 : x0 - x1;
        int sx = x0 < x1 ? 1 : -1;
        int dy = y1 >= y0 ? y0 - y1 : y1 - y0;
        int sy = y0 < y1 ? 1 : -1;
        int error = dx + dy;
        while (true) {
            fillRect(x0, y0, 1, 1, rgb);
            if (x0 == x1 && y0 == y1) return;
            int twice = error * 2;
            if (twice >= dy) { error = error + dy; x0 = x0 + sx; }
            if (twice <= dx) { error = error + dx; y0 = y0 + sy; }
        }
    }
}
