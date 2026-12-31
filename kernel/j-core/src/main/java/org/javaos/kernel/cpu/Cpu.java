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

    /** Loads the kernel's 64-bit GDT ({@code lgdt}) and reloads segment registers ({@code CS=0x08, DS/SS=0x10}). */
    public static void loadGdt() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Populates all 256 64-bit IDT gates with exception handlers and executes {@code lidt}. */
    public static void loadIdt() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Triggers software breakpoint exception {@code #BP} (vector 3, {@code int3}). */
    public static void triggerBreakpoint() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
