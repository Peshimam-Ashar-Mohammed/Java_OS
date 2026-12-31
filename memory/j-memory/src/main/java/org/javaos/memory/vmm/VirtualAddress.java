package org.javaos.memory.vmm;

/**
 * Canonical 48-bit x86_64 virtual address with 4-level paging index extraction.
 */
public record VirtualAddress(long value) {

    public VirtualAddress {
        if (!isCanonical(value)) {
            throw new IllegalArgumentException(
                    "Non-canonical x86_64 virtual address: 0x" + Long.toHexString(value));
        }
    }

    public static boolean isCanonical(long address) {
        long signExtended = (address << 16) >> 16;
        return signExtended == address;
    }

    public int pml4Index() {
        return (int) ((value >>> 39) & 0x1FFL);
    }

    public int pdptIndex() {
        return (int) ((value >>> 30) & 0x1FFL);
    }

    public int pdIndex() {
        return (int) ((value >>> 21) & 0x1FFL);
    }

    public int ptIndex() {
        return (int) ((value >>> 12) & 0x1FFL);
    }

    public int pageOffset() {
        return (int) (value & 0xFFFL);
    }
}
