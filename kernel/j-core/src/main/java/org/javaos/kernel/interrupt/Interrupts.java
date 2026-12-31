package org.javaos.kernel.interrupt;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.io.PortIo;
import org.javaos.kernel.io.Serial;
import org.javaos.kernel.mem.UnsafeMemory;

/**
 * Pure-Java bare-metal hardware interrupt controller (<b>J-Interrupts</b>) compiled by J-AOT.
 *
 * <p>Remaps and completely masks the legacy dual 8259A PIC so legacy IRQs cannot collide
 * with CPU exceptions {@code 0..31} or Local APIC vectors, provides atomic interrupt-safe
 * critical sections, and handles unexpected and spurious hardware interrupts safely.</p>
 */
public final class Interrupts {

    /** Interrupts/APIC/Timer state block in {@code .bss}. */
    public static final long STATE_OFFSET = 0x4200L;

    public static final long UNEXPECTED_IRQ_OFFSET = STATE_OFFSET + 0x38L;
    public static final long SPURIOUS_IRQ_OFFSET = STATE_OFFSET + 0x40L;

    /** Legacy 8259A PIC I/O ports. */
    public static final int PIC1_CMD = 0x20;
    public static final int PIC1_DATA = 0x21;
    public static final int PIC2_CMD = 0xA0;
    public static final int PIC2_DATA = 0xA1;

    private Interrupts() {
    }

    /** Initializes interrupt counters and remaps/masks both legacy 8259A PICs. */
    public static void init() {
        long base = UnsafeMemory.bssBase();
        UnsafeMemory.writeLong(base + UNEXPECTED_IRQ_OFFSET, 0L);
        UnsafeMemory.writeLong(base + SPURIOUS_IRQ_OFFSET, 0L);
        remapAndMaskLegacyPic();
    }

    /**
     * Remaps master PIC to vectors {@code 0x20..0x27} and slave PIC to {@code 0x28..0x2F},
     * then masks all 16 legacy IRQ lines so interrupts arrive exclusively from the Local APIC.
     */
    public static void remapAndMaskLegacyPic() {
        // ICW1: start initialization sequence in cascade mode
        PortIo.outByte(PIC1_CMD, 0x11);
        ioWait();
        PortIo.outByte(PIC2_CMD, 0x11);
        ioWait();

        // ICW2: vector offsets (0x20, 0x28)
        PortIo.outByte(PIC1_DATA, 0x20);
        ioWait();
        PortIo.outByte(PIC2_DATA, 0x28);
        ioWait();

        // ICW3: cascade wiring (slave on IRQ2)
        PortIo.outByte(PIC1_DATA, 0x04);
        ioWait();
        PortIo.outByte(PIC2_DATA, 0x02);
        ioWait();

        // ICW4: 8086/88 mode
        PortIo.outByte(PIC1_DATA, 0x01);
        ioWait();
        PortIo.outByte(PIC2_DATA, 0x01);
        ioWait();

        // Mask all legacy IRQ lines on both PICs
        PortIo.outByte(PIC1_DATA, 0xFF);
        PortIo.outByte(PIC2_DATA, 0xFF);
    }

    /** Atomically saves {@code RFLAGS} and clears {@code IF}. */
    public static long enterCritical() {
        return Cpu.saveInterruptsAndDisable();
    }

    /** Restores {@code RFLAGS} previously returned by {@link #enterCritical()}. */
    public static void exitCritical(long savedFlags) {
        Cpu.restoreInterrupts(savedFlags);
    }

    /** Safe handler invoked by the IDT stub for unexpected vectors {@code 33..254}. */
    public static void onUnexpectedIrq() {
        long addr = UnsafeMemory.bssBase() + UNEXPECTED_IRQ_OFFSET;
        long count = UnsafeMemory.readLong(addr) + 1L;
        UnsafeMemory.writeLong(addr, count);
        if (count <= 4L) {
            Serial.print("[IRQ]  unexpected count=");
            Serial.printUInt64(count);
            Serial.println("");
        }
        LocalApic.sendEoi();
    }

    /**
     * Safe handler invoked by the IDT stub for APIC spurious vector {@code 0xFF}.
     * Per Intel SDM Vol. 3A 10.9, spurious interrupts must NOT send an EOI.
     */
    public static void onSpuriousIrq() {
        long addr = UnsafeMemory.bssBase() + SPURIOUS_IRQ_OFFSET;
        long count = UnsafeMemory.readLong(addr) + 1L;
        UnsafeMemory.writeLong(addr, count);
    }

    public static long unexpectedCount() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + UNEXPECTED_IRQ_OFFSET);
    }

    public static long spuriousCount() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + SPURIOUS_IRQ_OFFSET);
    }

    private static void ioWait() {
        PortIo.outByte(0x80, 0);
    }
}
