package org.javaos.kernel.cpu;

/**
 * Low-level x86_64 CPU control intrinsics lowered directly to machine instructions by J-AOT.
 */
public final class Cpu {

    private Cpu() {
    }

    public static void cli() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    public static void sti() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    public static void halt() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Loads 64-bit GDT (with TSS descriptor), reloads CS/DS/SS, and loads Task Register (TR=0x28). */
    public static void loadGdt() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Populates 256-entry IDT (32 per-vector stubs; #DF uses IST=1) and executes {@code lidt}. */
    public static void loadIdt() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Triggers software breakpoint exception {@code #BP} (vector 3, {@code int3}). */
    public static void triggerBreakpoint() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Reads Task Register selector ({@code str ax}). */
    public static int readTaskRegister() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Reads active 4-level paging PML4 root physical address ({@code CR3}). */
    public static long readCr3() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Reads linear faulting address ({@code CR2}). */
    public static long readCr2() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Invalidates TLB entry for the given virtual address ({@code invlpg [addr]}). */
    public static void invlpg(long virtualAddress) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Reads {@code TSS.IST1} pointer (dedicated {@code #DF} stack top). */
    public static long readTssIst1() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Executes {@code cpuid} with {@code eax = leaf} and returns {@code edx}. */
    public static int cpuidEdx(int leaf) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Reads a 64-bit Model-Specific Register ({@code rdmsr}). */
    public static long readMsr(int msr) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Writes a 64-bit Model-Specific Register ({@code wrmsr}). */
    public static void writeMsr(int msr, long value) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Executes a single {@code hlt} instruction, resuming when an interrupt arrives. */
    public static void haltOnce() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Executes {@code pause} spin-loop hint. */
    public static void pause() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Reads the current 64-bit {@code RFLAGS} register. */
    public static long readRflags() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Atomically saves {@code RFLAGS} and disables maskable interrupts ({@code pushfq; pop rax; cli}). */
    public static long saveInterruptsAndDisable() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Restores {@code RFLAGS} saved by {@link #saveInterruptsAndDisable()} ({@code push rdi; popfq}). */
    public static void restoreInterrupts(long savedFlags) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
