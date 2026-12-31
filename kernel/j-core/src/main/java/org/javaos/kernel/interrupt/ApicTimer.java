package org.javaos.kernel.interrupt;

import org.javaos.kernel.mem.UnsafeMemory;

/**
 * Pure-Java Local APIC periodic hardware timer (<b>J-Timer</b>) compiled by J-AOT.
 */
public final class ApicTimer {

    private static final long TICKS_OFFSET = Interrupts.STATE_OFFSET + 0x28L;
    private static final long INIT_COUNT_OFFSET = Interrupts.STATE_OFFSET + 0x30L;

    private ApicTimer() {
    }

    /**
     * Configures the Local APIC timer in periodic mode on vector {@code 32} ({@code 0x20})
     * with divide-by-16 and the specified initial count.
     */
    public static int startPeriodic(int initialCount) {
        if (LocalApic.isEnabled() == 0 || initialCount <= 0) {
            return -1;
        }
        long base = UnsafeMemory.bssBase();
        UnsafeMemory.writeLong(base + TICKS_OFFSET, 0L);
        UnsafeMemory.writeLong(base + INIT_COUNT_OFFSET, initialCount);

        LocalApic.writeReg(LocalApic.REG_TIMER_DIVIDE, LocalApic.TIMER_DIV_BY_16);
        LocalApic.writeReg(LocalApic.REG_LVT_TIMER, LocalApic.TIMER_MODE_PERIODIC | LocalApic.TIMER_VECTOR);
        LocalApic.writeReg(LocalApic.REG_TIMER_INIT_COUNT, initialCount);
        return 0;
    }

    /** Masks the Local APIC timer and clears its initial count. */
    public static void stop() {
        if (LocalApic.isEnabled() != 0) {
            LocalApic.writeReg(LocalApic.REG_TIMER_INIT_COUNT, 0);
            LocalApic.writeReg(LocalApic.REG_LVT_TIMER, (1 << 16) | LocalApic.TIMER_VECTOR);
        }
    }

    /** Increments and returns the global tick counter (called from vector 32 timer handler). */
    public static long incrementTicks() {
        long addr = UnsafeMemory.bssBase() + TICKS_OFFSET;
        long next = UnsafeMemory.readLong(addr) + 1L;
        UnsafeMemory.writeLong(addr, next);
        return next;
    }

    public static long ticks() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + TICKS_OFFSET);
    }

    public static long initialCount() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + INIT_COUNT_OFFSET);
    }
}
