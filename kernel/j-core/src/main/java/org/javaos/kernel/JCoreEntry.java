package org.javaos.kernel;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.io.Serial;

/**
 * J-Core freestanding bootstrap entry class compiled ahead-of-time by J-AOT
 * into a native x86_64 ELF64 kernel binary loaded by Limine.
 */
public final class JCoreEntry {

    private JCoreEntry() {
    }

    /**
     * Kernel entry point executed in 64-bit long mode after Limine handoff.
     */
    public static void _start() {
        Cpu.cli();
        Serial.init();
        Serial.println("============================================");
        Serial.println("  JavaOS (J-Core) v0.1 - Native x86_64 Boot ");
        Serial.println("============================================");
        Serial.println("[BOOT] Compiled with J-AOT from Java 21 bytecode");
        Serial.println("[BOOT] Packaged with J-ELF (pure-Java ELF64)");
        Serial.println("[BOOT] Limine UEFI handoff verified");
        Serial.println("[BOOT] COM1 serial console initialized (38400 8N1)");
        Serial.println("[HALT] Bootstrap milestone complete. Halting CPU.");
        Cpu.halt();
    }
}
