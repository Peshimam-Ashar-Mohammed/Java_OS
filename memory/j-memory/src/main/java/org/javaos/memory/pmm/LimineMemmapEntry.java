package org.javaos.memory.pmm;

import java.util.Objects;

/**
 * Represents a single {@code limine_memmap_entry} ({@code base}, {@code length}, {@code type}).
 */
public record LimineMemmapEntry(long base, long length, LimineMemmapType type) {

    public LimineMemmapEntry {
        Objects.requireNonNull(type, "type must not be null");
        if (Long.compareUnsigned(length, 0L) < 0) {
            throw new IllegalArgumentException("length must be non-negative");
        }
    }

    public boolean isUsable() {
        return type == LimineMemmapType.USABLE;
    }

    public long endExclusive() {
        return base + length;
    }
}
