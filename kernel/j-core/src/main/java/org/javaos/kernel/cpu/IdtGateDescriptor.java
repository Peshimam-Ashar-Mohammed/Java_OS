package org.javaos.kernel.cpu;

/**
 * Encodes a 16-byte x86_64 Interrupt Descriptor Table (IDT) gate descriptor
 * per Intel SDM Vol. 3A, Section 6.14.1.
 */
public record IdtGateDescriptor(long low, long high) {

    /** 64-bit Interrupt Gate type attribute (P=1, DPL=0, type=0xE). */
    public static final int INTERRUPT_GATE_RING0 = 0x8E;

    /** 64-bit Trap Gate type attribute (P=1, DPL=0, type=0xF). */
    public static final int TRAP_GATE_RING0 = 0x8F;

    public static IdtGateDescriptor create(long handlerAddress, int selector, int ist, int typeAttributes) {
        if (ist < 0 || ist > 7) {
            throw new IllegalArgumentException("IST index must be in [0, 7], got " + ist);
        }
        long offsetLow = handlerAddress & 0xFFFFL;
        long offsetMid = (handlerAddress >>> 16) & 0xFFFFL;
        long offsetHigh = (handlerAddress >>> 32) & 0xFFFF_FFFFL;

        long low = offsetLow
                | ((selector & 0xFFFFL) << 16)
                | ((ist & 0x07L) << 32)
                | ((typeAttributes & 0xFFL) << 40)
                | (offsetMid << 48);
        return new IdtGateDescriptor(low, offsetHigh);
    }

    public long handlerAddress() {
        long offsetLow = low & 0xFFFFL;
        long offsetMid = (low >>> 48) & 0xFFFFL;
        long offsetHigh = high & 0xFFFF_FFFFL;
        return offsetLow | (offsetMid << 16) | (offsetHigh << 32);
    }

    public int selector() {
        return (int) ((low >>> 16) & 0xFFFFL);
    }

    public int ist() {
        return (int) ((low >>> 32) & 0x07L);
    }

    public int typeAttributes() {
        return (int) ((low >>> 40) & 0xFFL);
    }
}
