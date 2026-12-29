package org.javaos.elf.model;

import java.util.Objects;
import org.javaos.elf.format.SectionType;

/**
 * Immutable representation of a 64-byte ELF64 section header ({@code Elf64_Shdr}).
 *
 * <p>Addresses, offsets, sizes, alignment, and entry sizes are stored as unsigned 64-bit values.</p>
 */
public record Elf64SectionHeader(
        int nameOffset,
        SectionType type,
        long flags,
        long address,
        long offset,
        long size,
        int link,
        int info,
        long addressAlign,
        long entrySize) {

    public Elf64SectionHeader {
        Objects.requireNonNull(type, "type must not be null");
        if (addressAlign != 0L && (addressAlign & (addressAlign - 1L)) != 0L) {
            throw new IllegalArgumentException(
                    "sh_addralign must be 0 or a power of two, got: 0x" + Long.toHexString(addressAlign));
        }
    }

    /**
     * Creates the mandatory initial {@code SHT_NULL} section header at index 0.
     */
    public static Elf64SectionHeader nullSection() {
        return new Elf64SectionHeader(0, SectionType.NULL, 0L, 0L, 0L, 0L, 0, 0, 0L, 0L);
    }
}
