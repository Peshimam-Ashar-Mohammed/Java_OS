package org.javaos.kernel.io;

/**
 * Low-level x86_64 port I/O intrinsics lowered directly to {@code out}/{@code in} instructions by J-AOT.
 */
public final class PortIo {

    private PortIo() {
    }

    /** Writes a single byte to the specified I/O port ({@code out dx, al}). */
    public static void outByte(int port, int value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Reads an unsigned byte from the specified I/O port ({@code in al, dx}). */
    public static int inByte(int port) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes a 16-bit word to the specified I/O port ({@code out dx, ax}). */
    public static void outWord(int port, int value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
