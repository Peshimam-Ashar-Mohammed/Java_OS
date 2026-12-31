package org.javaos.kernel.interrupt;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.mem.BareMetalVmm;
import org.javaos.kernel.mem.UnsafeMemory;

/**
 * Pure-Java x86_64 Local APIC driver compiled by J-AOT.
 *
 * <p>Detects APIC support via {@code CPUID.01H:EDX[9]}, enables {@code IA32_APIC_BASE},
 * maps the 4 KiB MMIO register page as uncacheable ({@code P|RW|PWT|PCD|NX}) at
 * {@link #LAPIC_VIRT_BASE}, configures SVR ({@code 0x1FF}) and TPR ({@code 0}),
 * and provides 32-bit aligned MMIO register access and EOI signaling.</p>
 */
public final class LocalApic {

    public static final int IA32_APIC_BASE_MSR = 0x1B;
    public static final long APIC_BASE_ENABLE_BIT = 1L << 11;
    public static final long APIC_BASE_ADDR_MASK = 0x000F_FFFF_FFFF_F000L;
    public static final int CPUID_EDX_APIC_BIT = 1 << 9;

    /** Dedicated virtual address for Local APIC MMIO registers (4 KiB UC page). */
    public static final long LAPIC_VIRT_BASE = 0xFFFF_FFFF_B000_0000L;

    /** Local APIC register offsets (Intel SDM Vol. 3A, Table 10-1). */
    public static final int REG_ID = 0x020;
    public static final int REG_VERSION = 0x030;
    public static final int REG_TPR = 0x080;
    public static final int REG_EOI = 0x0B0;
    public static final int REG_SVR = 0x0F0;
    public static final int REG_LVT_TIMER = 0x320;
    public static final int REG_TIMER_INIT_COUNT = 0x380;
    public static final int REG_TIMER_CURR_COUNT = 0x390;
    public static final int REG_TIMER_DIVIDE = 0x3E0;

    public static final int SVR_ENABLE = 0x100;
    public static final int SPURIOUS_VECTOR = 0xFF;
    public static final int TIMER_VECTOR = 0x20;
    public static final int TIMER_MODE_PERIODIC = 1 << 17;
    public static final int TIMER_DIV_BY_16 = 0x03;

    private static final long STATE_BASE_OFFSET = Interrupts.STATE_OFFSET;
    private static final long VIRT_OFFSET = STATE_BASE_OFFSET + 0x00L;
    private static final long PHYS_OFFSET = STATE_BASE_OFFSET + 0x08L;
    private static final long ENABLED_OFFSET = STATE_BASE_OFFSET + 0x10L;
    private static final long ID_OFFSET = STATE_BASE_OFFSET + 0x18L;
    private static final long VERSION_OFFSET = STATE_BASE_OFFSET + 0x20L;

    private LocalApic() {
    }

    /**
     * Checks CPUID, enables and maps the Local APIC MMIO page, sets TPR=0 and SVR=0x1FF.
     *
     * @return {@code 0} on success, {@code -1} if APIC is unsupported, {@code -2} if VMM mapping fails.
     */
    public static int init() {
        long base = UnsafeMemory.bssBase();
        UnsafeMemory.writeLong(base + ENABLED_OFFSET, 0L);

        int edx = Cpu.cpuidEdx(1);
        if ((edx & CPUID_EDX_APIC_BIT) == 0) {
            return -1;
        }

        long apicBaseMsr = Cpu.readMsr(IA32_APIC_BASE_MSR);
        if ((apicBaseMsr & APIC_BASE_ENABLE_BIT) == 0L) {
            apicBaseMsr = apicBaseMsr | APIC_BASE_ENABLE_BIT;
            Cpu.writeMsr(IA32_APIC_BASE_MSR, apicBaseMsr);
        }

        long physBase = apicBaseMsr & APIC_BASE_ADDR_MASK;
        // PRESENT (1) | WRITABLE (2) | PWT (8) | PCD (16) | NO_EXECUTE (1<<63)
        long mmioFlags = 0x1BL | (1L << 63);
        int mapped = BareMetalVmm.mapPage(LAPIC_VIRT_BASE, physBase, mmioFlags);
        if (mapped != 0) {
            return -2;
        }

        UnsafeMemory.writeLong(base + VIRT_OFFSET, LAPIC_VIRT_BASE);
        UnsafeMemory.writeLong(base + PHYS_OFFSET, physBase);

        // Accept all priority classes and software-enable APIC with spurious vector 0xFF
        writeReg(REG_TPR, 0);
        writeReg(REG_SVR, SVR_ENABLE | SPURIOUS_VECTOR);

        int id = (readReg(REG_ID) >>> 24) & 0xFF;
        int version = readReg(REG_VERSION) & 0xFF;
        UnsafeMemory.writeLong(base + ID_OFFSET, id);
        UnsafeMemory.writeLong(base + VERSION_OFFSET, version);
        UnsafeMemory.writeLong(base + ENABLED_OFFSET, 1L);
        return 0;
    }

    public static int readReg(int regOffset) {
        return UnsafeMemory.readInt(LAPIC_VIRT_BASE + regOffset);
    }

    public static void writeReg(int regOffset, int value) {
        UnsafeMemory.writeInt(LAPIC_VIRT_BASE + regOffset, value);
    }

    /** Signals End-Of-Interrupt to the Local APIC if enabled. */
    public static void sendEoi() {
        long enabled = UnsafeMemory.readLong(UnsafeMemory.bssBase() + ENABLED_OFFSET);
        if (enabled != 0L) {
            UnsafeMemory.writeInt(LAPIC_VIRT_BASE + REG_EOI, 0);
        }
    }

    public static int isEnabled() {
        if (UnsafeMemory.readLong(UnsafeMemory.bssBase() + ENABLED_OFFSET) != 0L) {
            return 1;
        }
        return 0;
    }

    public static long physBase() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + PHYS_OFFSET);
    }

    public static long apicId() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + ID_OFFSET);
    }

    public static long version() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + VERSION_OFFSET);
    }
}
