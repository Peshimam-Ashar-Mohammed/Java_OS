package org.javaos.kernel.io;

/**
 * Early COM1 (0x3F8) UART 16550 serial console intrinsics recognized by J-AOT.
 */
public final class Serial {

    private Serial() {
    }

    /** Initializes COM1 at 38400 8N1 with FIFO enabled. */
    public static void init() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes a UTF-8 string directly to COM1 without a trailing newline. */
    public static void print(String message) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes a UTF-8 string followed by CRLF to COM1. */
    public static void println(String message) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes a signed 32-bit decimal integer to COM1 (zero heap allocations). */
    public static void printInt(int value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes a 32-bit value formatted as {@code 0xXXXXXXXX} to COM1. */
    public static void printHex32(int value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
