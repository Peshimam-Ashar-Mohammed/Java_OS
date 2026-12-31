package org.javaos.memory.vmm;

import java.util.Arrays;

/**
 * Represents a single 4 KiB aligned x86_64 page table containing 512 8-byte entries.
 */
public final class PageTable {

    public static final int ENTRY_COUNT = 512;

    private final long[] entries = new long[ENTRY_COUNT];

    public PageTableEntry get(int index) {
        checkIndex(index);
        return new PageTableEntry(entries[index]);
    }

    public void set(int index, PageTableEntry entry) {
        checkIndex(index);
        entries[index] = entry.raw();
    }

    public void clear() {
        Arrays.fill(entries, 0L);
    }

    public long[] rawEntries() {
        return entries.clone();
    }

    private static void checkIndex(int index) {
        if (index < 0 || index >= ENTRY_COUNT) {
            throw new IndexOutOfBoundsException("Page table index must be in [0, 511], got " + index);
        }
    }
}
