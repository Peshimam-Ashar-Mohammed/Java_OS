package org.javaos.kernel.cpu;

/**
 * Low-level x86_64 CPU control intrinsics lowered directly to machine instructions by J-AOT.
 */
public final class Cpu {

    private Cpu() {
    }

    /** Disables maskable hardware interrupts ({@code cli}). */
    public static void cli() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Enables maskable hardware interrupts ({@code sti}). */
    public static void sti() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Disables interrupts and halts the processor indefinitely ({@code cli; hlt; jmp}). */
    public static void halt() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
