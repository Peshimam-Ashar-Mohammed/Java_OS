package org.javaos.kernel.cpu;

/**
 * Encodes an 8-byte x86_64 Global Descriptor Table (GDT) segment descriptor
 * per Intel SDM Vol. 3A, Section 3.4.5.
 */
public record GdtDescriptor(long encoded) {

    public static final int KERNEL_CODE_SELECTOR = 0x08;
    public static final int KERNEL_DATA_SELECTOR = 0x10;
    public static final int USER_CODE_SELECTOR = 0x18;
    public static final int USER_DATA_SELECTOR = 0x20;

    /** Mandatory null descriptor (index 0). */
    public static GdtDescriptor nullDescriptor() {
        return new GdtDescriptor(0L);
    }

    /** 64-bit long-mode kernel code segment (DPL=0, Present, Code, Readable, L=1). */
    public static GdtDescriptor kernelCode64() {
        return new GdtDescriptor(0x00AF_9A00_0000_FFFFL);
    }

    /** Kernel data segment (DPL=0, Present, Data, Writable). */
    public static GdtDescriptor kernelData64() {
        return new GdtDescriptor(0x00CF_9200_0000_FFFFL);
    }

    /** 64-bit long-mode user code segment (DPL=3, Present, Code, Readable, L=1). */
    public static GdtDescriptor userCode64() {
        return new GdtDescriptor(0x00AF_FA00_0000_FFFFL);
    }

    /** User data segment (DPL=3, Present, Data, Writable). */
    public static GdtDescriptor userData64() {
        return new GdtDescriptor(0x00CF_F200_0000_FFFFL);
    }

    public int accessByte() {
        return (int) ((encoded >>> 40) & 0xFF);
    }

    public int flagsNibble() {
        return (int) ((encoded >>> 52) & 0x0F);
    }

    public boolean isPresent() {
        return (accessByte() & 0x80) != 0;
    }

    public int privilegeLevel() {
        return (accessByte() >>> 5) & 0x03;
    }

    public boolean isLongModeCode() {
        return (flagsNibble() & 0x02) != 0;
    }
}
