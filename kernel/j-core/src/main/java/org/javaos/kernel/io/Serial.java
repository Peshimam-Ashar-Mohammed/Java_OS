package org.javaos.kernel.io;

/**
 * Early COM1 (0x3F8) UART 16550 serial console intrinsics recognized by J-AOT.
 */
public final class Serial {

    private Serial() {
    }

    public static void init() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    public static void print(String message) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    public static void println(String message) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    public static void printInt(int value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    public static void printUInt64(long value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    public static void printHex32(int value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    public static void printHex64(long value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes a single ASCII byte (low 8 bits) directly to COM1 (0x3F8). */
    public static void putChar(int ch) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
