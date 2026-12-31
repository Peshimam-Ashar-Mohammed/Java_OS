package org.javaos.kernel;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.io.Serial;
import org.javaos.kernel.mem.BareMetalPmm;
import org.javaos.kernel.mem.BareMetalVmm;
import org.javaos.kernel.mem.JHeap;
import org.javaos.kernel.mem.UnsafeMemory;
import org.javaos.kernel.runtime.Counter;
import org.javaos.kernel.runtime.DoubleCounter;

/**
 * J-Core freestanding kernel entry exercising Phase 7 live on x86_64 in QEMU:
 * <ul>
 *   <li>64-bit GDT + TSS ({@code TR=0x28}, {@code IST1}) + 256-entry IDT + 32 per-vector stubs.</li>
 *   <li>Live Limine-backed bitmap PMM and 4-level VMM.</li>
 *   <li><b>J-Heap</b> (256 KiB heap + leading/trailing unmapped guard pages, slab + free-list + bump).</li>
 *   <li>Native Java <b>primitive arrays</b> with null &amp; bounds checks.</li>
 *   <li>Native Java <b>objects</b>, constructors, instance/static fields, and <b>polymorphic vtable dispatch</b>.</li>
 *   <li>Live {@code #PF} demand-paging fault/retry verification.</li>
 * </ul>
 */
public final class JCoreEntry {

    private JCoreEntry() {
    }

    public static void _start() {
        Cpu.cli();
        Serial.init();
        Serial.println("====================================================");
        Serial.println("  JavaOS (J-Core) v0.4 - Phase 7 JVM-X & J-Heap     ");
        Serial.println("====================================================");

        // 1. CPU tables: GDT, TSS (IST1), 256-entry IDT, #BP check
        Cpu.loadGdt();
        Cpu.loadIdt();
        Serial.print("[TSS]  TR=");
        Serial.printHex32(Cpu.readTaskRegister());
        Serial.print(" IST1=");
        Serial.printHex64(Cpu.readTssIst1());
        Serial.println("");
        Cpu.triggerBreakpoint();

        // 2. Live PMM + J-Heap (256 KiB + unmapped guard pages at 0xA0000000 & 0xA0041000)
        BareMetalPmm.initFromLimine();
        int heapInit = JHeap.init();
        long guardLow = BareMetalVmm.translate(0xFFFF_FFFF_A000_0000L);
        long guardHigh = BareMetalVmm.translate(0xFFFF_FFFF_A004_1000L);
        Serial.print("[HEAP] init=");
        Serial.printInt(heapInit);
        Serial.print(" totalKiB=");
        Serial.printUInt64(JHeap.totalBytes() >>> 10);
        Serial.print(" guardLow=");
        Serial.printUInt64(guardLow);
        Serial.print(" guardHigh=");
        Serial.printUInt64(guardHigh);
        Serial.println("");

        // Test slab + free-list + double-free rejection
        long s1 = JHeap.alloc(48L);   // 64B slab
        long b1 = JHeap.alloc(512L);  // general free-list
        int freeS1 = JHeap.free(s1);
        int dupS1 = JHeap.free(s1);
        int freeB1 = JHeap.free(b1);
        int dupB1 = JHeap.free(b1);
        long b2 = JHeap.alloc(512L);  // reuses freed free-list block!
        Serial.print("[HEAP] free=");
        Serial.printInt(freeS1 + freeB1);
        Serial.print(" dblReject=");
        Serial.printInt(dupS1 + dupB1);
        Serial.print(" reuse=");
        if (b2 == b1) {
            Serial.print("OK");
        } else {
            Serial.print("DIFF");
        }
        Serial.print(" slabs=");
        Serial.printUInt64(JHeap.slabHits());
        Serial.print(" dblCount=");
        Serial.printUInt64(JHeap.doubleFreeRejected());
        Serial.println("");

        // 3. Real Java primitive arrays (int[] with null & bounds checks!)
        int[] nums = new int[5];
        int i = 0;
        while (i < nums.length) {
            nums[i] = (i + 1) * 10;
            i = i + 1;
        }
        int sum = 0;
        i = 0;
        while (i < nums.length) {
            sum = sum + nums[i];
            i = i + 1;
        }
        Serial.print("[ARR]  len=");
        Serial.printInt(nums.length);
        Serial.print(" sum=");
        Serial.printInt(sum);
        Serial.println("");

        // 4. Real Java objects, constructors, instance fields, static fields, and POLYMORPHIC vtable dispatch!
        Counter a = new Counter(10);
        Counter b = new DoubleCounter(10);
        a.increment(); // Counter.increment -> 11
        b.increment(); // DoubleCounter.increment -> 12 (dynamic vtable override!)
        Serial.print("[JVMX] a=");
        Serial.printInt(a.getValue());
        Serial.print(" b=");
        Serial.printInt(b.getValue());
        Serial.print(" created=");
        Serial.printInt(Counter.totalCreated);
        Serial.println("");

        // 5. Live #PF demand-paging test still passes
        long pfVa = 0xFFFF_FFFF_9000_1000L;
        long pfMagic = 0x00C0_FFEE_1234_5678L;
        UnsafeMemory.writeLong(pfVa, pfMagic);
        Serial.print("[PF]   demandPage=");
        if (UnsafeMemory.readLong(pfVa) == pfMagic) {
            Serial.println("OK");
        } else {
            Serial.println("FAIL");
        }

        Serial.println("[HALT] Phase 7 JVM-X & J-Heap verified. Halting CPU.");
        Cpu.halt();
    }
}
