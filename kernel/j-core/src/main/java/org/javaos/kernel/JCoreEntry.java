package org.javaos.kernel;

import org.javaos.kernel.boot.LimineBoot;
import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.io.Serial;

/**
 * J-Core freestanding kernel entry compiled ahead-of-time by J-AOT into a native
 * higher-half x86_64 ELF64 binary loaded by Limine.
 *
 * <p>Exercises Phase 5 foundations live inside QEMU + UEFI:</p>
 * <ul>
 *   <li>COM1 serial console with formatted decimal &amp; hexadecimal diagnostics.</li>
 *   <li>64-bit GDT load &amp; segment register reload.</li>
 *   <li>256-entry IDT installation + live {@code #BP} ({@code int3}) exception catch and resume.</li>
 *   <li>J-AOT compiled local variables, arithmetic, conditionals, loops, and static method calls.</li>
 *   <li>Limine v12 HHDM offset, CR3 page-table root, and physical memory map inspection.</li>
 * </ul>
 */
public final class JCoreEntry {

    private JCoreEntry() {
    }

    public static void _start() {
        Cpu.cli();
        Serial.init();
        Serial.println("================================================");
        Serial.println("  JavaOS (J-Core) v0.2 - Phase 5 Foundations    ");
        Serial.println("================================================");
        Serial.println("[BOOT] Compiled with J-AOT from Java 21 bytecode");
        Serial.println("[BOOT] Packaged with J-ELF (pure-Java ELF64)");

        // 1. Install 64-bit GDT
        Cpu.loadGdt();
        Serial.println("[GDT]  64-bit GDT loaded (CS=0x08, DS/SS=0x10)");

        // 2. Install 256-entry IDT & verify resumable #BP handler
        Cpu.loadIdt();
        Serial.println("[IDT]  256-entry IDT loaded with exception handlers");
        Cpu.triggerBreakpoint();
        Serial.println("[IDT]  Resumed cleanly after #BP exception");

        // 3. Exercise J-AOT locals, loops, conditionals, arithmetic, and static calls
        int sum = sumRange(1, 10);
        int fact = factorial(5);
        int bits = bitwiseCheck(0x0F, 0x33);
        Serial.print("[JAOT] sumRange(1,10) = ");
        Serial.printInt(sum);
        Serial.print(", factorial(5) = ");
        Serial.printInt(fact);
        Serial.print(", bitwise = ");
        Serial.printHex32(bits);
        Serial.println("");

        // 4. Inspect active CR3 (PML4), Limine HHDM, and physical memory map
        LimineBoot.printInfo();

        Serial.println("[HALT] Phase 5 kernel foundations verified. Halting CPU.");
        Cpu.halt();
    }

    /** Sums integers in [{@code start}, {@code end}] using a local loop. */
    public static int sumRange(int start, int end) {
        int total = 0;
        int i = start;
        while (i <= end) {
            total = total + i;
            i = i + 1;
        }
        return total;
    }

    /** Computes {@code n!} iteratively using multiplication and conditional exit. */
    public static int factorial(int n) {
        if (n <= 1) {
            return 1;
        }
        int result = 1;
        int i = 2;
        while (i <= n) {
            result = result * i;
            i = i + 1;
        }
        return result;
    }

    /** Combines bitwise AND, OR, XOR, and shifts. */
    public static int bitwiseCheck(int a, int b) {
        int mixed = (a ^ b) | ((a & b) << 4);
        return mixed;
    }
}
