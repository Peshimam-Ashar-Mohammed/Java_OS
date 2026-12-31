package org.javaos.memory.vmm;

/**
 * Encodes a single 64-bit x86_64 page-table entry (PML4E / PDPTE / PDE / PTE).
 */
public record PageTableEntry(long raw) {

    public static PageTableEntry empty() {
        return new PageTableEntry(0L);
    }

    public static PageTableEntry of(long physicalAddress, long flags) {
        if ((physicalAddress & 0xFFFL) != 0L) {
            throw new IllegalArgumentException(
                    "Mapped physical address must be 4 KiB aligned: 0x" + Long.toHexString(physicalAddress));
        }
        return new PageTableEntry((physicalAddress & PageTableFlags.ADDRESS_MASK) | flags);
    }

    public boolean isPresent() {
        return (raw & PageTableFlags.PRESENT) != 0L;
    }

    public boolean isWritable() {
        return (raw & PageTableFlags.WRITABLE) != 0L;
    }

    public boolean isUserAccessible() {
        return (raw & PageTableFlags.USER) != 0L;
    }

    public boolean isNoExecute() {
        return (raw & PageTableFlags.NO_EXECUTE) != 0L;
    }

    public long physicalAddress() {
        return raw & PageTableFlags.ADDRESS_MASK;
    }
}
