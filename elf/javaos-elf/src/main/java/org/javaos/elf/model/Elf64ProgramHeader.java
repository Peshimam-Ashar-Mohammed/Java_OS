package org.javaos.elf.model;

import java.util.Objects;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.ProgramHeaderType;

/**
 * Immutable representation of a 56-byte ELF64 program header ({@code Elf64_Phdr}).
 *
 * <p>Offsets, virtual/physical addresses, sizes, and alignment are stored as unsigned 64-bit values.</p>
 */
public record Elf64ProgramHeader(
        ProgramHeaderType type,
        int flags,
        long offset,
        long virtualAddress,
        long physicalAddress,
        long fileSize,
        long memorySize,
        long alignment) {

    public Elf64ProgramHeader {
        Objects.requireNonNull(type, "type must not be null");
        if (!ProgramHeaderFlags.isValid(flags)) {
            throw new IllegalArgumentException("Invalid p_flags bitmask: 0x" + Integer.toHexString(flags));
        }
        if (alignment != 0L && (alignment & (alignment - 1L)) != 0L) {
            throw new IllegalArgumentException(
                    "p_align must be 0 or a power of two, got: 0x" + Long.toHexString(alignment));
        }
        if (type == ProgramHeaderType.LOAD && Long.compareUnsigned(fileSize, memorySize) > 0) {
            throw new IllegalArgumentException(
                    "PT_LOAD p_filesz (0x" + Long.toHexString(fileSize)
                            + ") must be <= p_memsz (0x" + Long.toHexString(memorySize) + ")");
        }
    }

    /**
     * Convenience factory for a loadable ({@code PT_LOAD}) segment.
     */
    public static Elf64ProgramHeader loadSegment(
            int flags,
            long offset,
            long virtualAddress,
            long physicalAddress,
            long fileSize,
            long memorySize,
            long alignment) {
        return new Elf64ProgramHeader(
                ProgramHeaderType.LOAD,
                flags,
                offset,
                virtualAddress,
                physicalAddress,
                fileSize,
                memorySize,
                alignment);
    }

    /**
     * Checks the ELF64 load-segment congruence rule:
     * {@code (p_offset % p_align) == (p_vaddr % p_align)} when {@code p_align > 1}.
     */
    public boolean isAlignmentCongruent() {
        if (Long.compareUnsigned(alignment, 1L) <= 0) {
            return true;
        }
        return Long.remainderUnsigned(offset, alignment) == Long.remainderUnsigned(virtualAddress, alignment);
    }
}
