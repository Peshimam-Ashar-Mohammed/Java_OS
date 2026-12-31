package org.javaos.kernel.mem;

/**
 * Constrained low-level bare-metal memory access intrinsics lowered directly to x86_64
 * instructions by J-AOT. Only low-level kernel memory subsystems ({@code BareMetalPmm},
 * {@code BareMetalVmm}) should call these primitives directly.
 */
public final class UnsafeMemory {

    private UnsafeMemory() {
    }

    /** Reads an unsigned byte from the given virtual address ({@code movzx eax, byte ptr [rdi]}). */
    public static int readByte(long virtualAddress) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes the low 8 bits of {@code value} to the given virtual address. */
    public static void writeByte(long virtualAddress, int value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Reads a 32-bit little-endian value from the given virtual address ({@code mov eax, [rdi]}). */
    public static int readInt(long virtualAddress) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes a 32-bit little-endian value to the given virtual address ({@code mov [rdi], esi}). */
    public static void writeInt(long virtualAddress, int value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Reads an 8-byte little-endian value from the given virtual address. */
    public static long readLong(long virtualAddress) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes an 8-byte little-endian value to the given virtual address. */
    public static void writeLong(long virtualAddress, long value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Returns base virtual address of the kernel's zero-initialized {@code .bss} PMM bitmap &amp; state region. */
    public static long bssBase() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
