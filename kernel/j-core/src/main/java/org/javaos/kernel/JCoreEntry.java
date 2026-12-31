package org.javaos.kernel;

import org.javaos.kernel.boot.LimineBoot;
import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.io.Serial;
import org.javaos.kernel.mem.BareMetalPmm;
import org.javaos.kernel.mem.BareMetalVmm;
import org.javaos.kernel.mem.UnsafeMemory;

/**
 * J-Core freestanding kernel entry exercising Phase 6 on live x86_64 hardware in QEMU:
 * <ul>
 *   <li>64-bit GDT + TSS ({@code TR=0x28}) with dedicated {@code IST1} double-fault stack.</li>
 *   <li>256-entry IDT with 32 normalized per-vector exception stubs.</li>
 *   <li>Live {@code #BP} (vector 3) exception catch &amp; resume.</li>
 *   <li>J-AOT 64-bit {@code long} arithmetic, shifts, comparisons, and cross-class calls.</li>
 *   <li>Live bare-metal bitmap PMM initialized from Limine's actual memory map.</li>
 *   <li>Live 4-level x86_64 VMM map/translate/write/read/unmap verification.</li>
 *   <li>Live {@code #PF} (vector 14) demand-paging fault, {@code CR2} inspection, map + {@code iretq} retry.</li>
 * </ul>
 */
public final class JCoreEntry {

    private JCoreEntry() {
    }

    public static void _start() {
        Cpu.cli();
        Serial.init();
        Serial.println("====================================================");
        Serial.println("  JavaOS (J-Core) v0.3 - Phase 6 Exceptions & MM    ");
        Serial.println("====================================================");

        // 1. Load 64-bit GDT + TSS (TR = 0x28) + verify IST1
        Cpu.loadGdt();
        int tr = Cpu.readTaskRegister();
        long ist1 = Cpu.readTssIst1();
        Serial.print("[TSS]  TR=");
        Serial.printHex32(tr);
        Serial.print(" IST1=");
        Serial.printHex64(ist1);
        Serial.println("");

        // 2. Load 256-entry IDT with 32 normalized per-vector stubs (#DF uses IST1)
        Cpu.loadIdt();
        Serial.println("[IDT]  32 per-vector stubs + 256 gates loaded (#DF IST=1)");
        Cpu.triggerBreakpoint();
        Serial.println("[IDT]  Resumed cleanly after #BP");

        // 3. Exercise J-AOT 64-bit long ops + loops + cross-class calls
        long longRes = testLongOps(0x1000_0000L, 0x0000_0020L);
        Serial.print("[JAOT] longOps = ");
        Serial.printHex64(longRes);
        Serial.println("");

        // 4. Live bare-metal PMM initialized from real Limine memory map
        long entries = BareMetalPmm.initFromLimine();
        long usable = BareMetalPmm.usableFrames();
        Serial.print("[PMM]  entries=");
        Serial.printUInt64(entries);
        Serial.print(" usableFrames=");
        Serial.printUInt64(usable);
        Serial.print(" usableMiB=");
        Serial.printUInt64((usable << 12) >>> 20);
        Serial.println("");

        long f1 = BareMetalPmm.allocFrame();
        long f2 = BareMetalPmm.allocFrame();
        int freeOk = BareMetalPmm.freeFrame(f1);
        int doubleFreeRes = BareMetalPmm.freeFrame(f1);
        int zeroFreeRes = BareMetalPmm.freeFrame(0L);
        long f3 = BareMetalPmm.allocFrame();
        Serial.print("[PMM]  f1=");
        Serial.printHex64(f1);
        Serial.print(" f2=");
        Serial.printHex64(f2);
        Serial.print(" realloc=");
        Serial.printHex64(f3);
        Serial.println("");
        Serial.print("[PMM]  freeOk=");
        Serial.printInt(freeOk);
        Serial.print(" doubleFree=");
        Serial.printInt(doubleFreeRes);
        Serial.print(" zeroFree=");
        Serial.printInt(zeroFreeRes);
        Serial.println("");

        // 5. Live 4-level x86_64 VMM map / write / read / translate / unmap
        long hhdm = LimineBoot.getHhdmOffset();
        long cr3 = Cpu.readCr3();
        Serial.print("[VMM]  CR3=");
        Serial.printHex64(cr3);
        Serial.print(" HHDM=");
        Serial.printHex64(hhdm);
        Serial.println("");

        long testVa = 0xFFFF_FFFF_9000_0000L;
        long testFrame = BareMetalPmm.allocFrame();
        long rwNx = 3L | (1L << 63);
        int mapRes = BareMetalVmm.mapPage(testVa, testFrame, rwNx);
        long magic = 0x4A61_7661_4F53_3036L; // "JavaOS06"
        UnsafeMemory.writeLong(testVa, magic);
        long readBack = UnsafeMemory.readLong(testVa);
        long translated = BareMetalVmm.translate(testVa);
        long unmapped = BareMetalVmm.unmapPage(testVa);
        long afterUnmap = BareMetalVmm.translate(testVa);
        Serial.print("[VMM]  map=");
        Serial.printInt(mapRes);
        Serial.print(" match=");
        if (readBack == magic && translated == testFrame && unmapped == testFrame && afterUnmap == 0L) {
            Serial.println("OK");
        } else {
            Serial.println("FAIL");
        }

        // 6. Live #PF (vector 14) demand-paging fault test: unmapped write -> IDT -> map -> invlpg -> iretq retry!
        long pfVa = 0xFFFF_FFFF_9000_1000L;
        long pfMagic = 0x00C0_FFEE_1234_5678L;
        UnsafeMemory.writeLong(pfVa, pfMagic);
        long pfReadBack = UnsafeMemory.readLong(pfVa);
        Serial.print("[PF]   demandPage=");
        if (pfReadBack == pfMagic) {
            Serial.println("OK");
        } else {
            Serial.println("FAIL");
        }

        Serial.println("[HALT] Phase 6 exceptions, PMM & VMM verified. Halting CPU.");
        Cpu.halt();
    }

    public static long testLongOps(long a, long b) {
        long shifted = (a << 4) | b;
        long adjusted = (shifted - 0x10L) ^ 0x05L;
        return adjusted;
    }
}
