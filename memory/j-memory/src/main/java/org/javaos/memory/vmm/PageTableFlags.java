package org.javaos.memory.vmm;

/**
 * x86_64 4-level page-table entry flag bits (Intel SDM Vol. 3A, Table 4-19).
 */
public final class PageTableFlags {

    public static final long PRESENT = 1L << 0;
    public static final long WRITABLE = 1L << 1;
    public static final long USER = 1L << 2;
    public static final long WRITE_THROUGH = 1L << 3;
    public static final long CACHE_DISABLE = 1L << 4;
    public static final long ACCESSED = 1L << 5;
    public static final long DIRTY = 1L << 6;
    public static final long HUGE_PAGE = 1L << 7;
    public static final long GLOBAL = 1L << 8;
    public static final long NO_EXECUTE = 1L << 63;

    /** Mask covering physical frame address bits {@code 12..51}. */
    public static final long ADDRESS_MASK = 0x000F_FFFF_FFFF_F000L;

    private PageTableFlags() {
    }

    public static long combine(long... flags) {
        long result = 0L;
        for (long flag : flags) {
            result |= flag;
        }
        return result;
    }
}
