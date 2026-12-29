package org.javaos.elf.builder;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.SectionType;
import org.javaos.elf.io.Elf64Validator;
import org.javaos.elf.io.Elf64Writer;
import org.javaos.elf.model.Elf64Header;
import org.javaos.elf.model.Elf64ProgramHeader;
import org.javaos.elf.model.Elf64SectionHeader;
import org.javaos.elf.model.Elf64StringTable;

/**
 * Builds a validated, little-endian x86_64 {@code ET_EXEC} ELF64 executable image
 * from named loadable segments/sections.
 *
 * <p>Each added segment receives its own page-aligned {@code PT_LOAD} program header and
 * matching section header (plus mandatory {@code SHT_NULL} and {@code .shstrtab} sections),
 * ensuring strict congruence {@code (p_offset % p_align) == (p_vaddr % p_align)} required
 * by Limine and other System V AMD64 ELF loaders.</p>
 */
public final class Elf64ImageBuilder {

    private long entryPoint;
    private final List<SegmentSpec> segments = new ArrayList<>();

    public Elf64ImageBuilder entryPoint(long virtualAddress) {
        this.entryPoint = virtualAddress;
        return this;
    }

    public Elf64ImageBuilder addSegment(
            String sectionName,
            long virtualAddress,
            byte[] data,
            long memorySize,
            int programFlags,
            long sectionFlags,
            SectionType sectionType,
            long alignment) {
        Objects.requireNonNull(sectionName, "sectionName must not be null");
        Objects.requireNonNull(data, "data must not be null");
        Objects.requireNonNull(sectionType, "sectionType must not be null");
        if (sectionName.isEmpty()) {
            throw new IllegalArgumentException("sectionName must not be empty");
        }
        if (alignment == 0L || (alignment & (alignment - 1L)) != 0L) {
            throw new IllegalArgumentException("alignment must be a non-zero power of two: 0x" + Long.toHexString(alignment));
        }
        if (Long.compareUnsigned(data.length, memorySize) > 0) {
            throw new IllegalArgumentException("data length exceeds memorySize for section " + sectionName);
        }
        segments.add(new SegmentSpec(
                sectionName,
                virtualAddress,
                data.clone(),
                memorySize,
                programFlags,
                sectionFlags,
                sectionType,
                alignment));
        return this;
    }

    /**
     * Assembles, serializes, validates, and returns the complete ELF64 executable image.
     */
    public byte[] build() {
        if (segments.isEmpty()) {
            throw new IllegalStateException("Cannot build an ELF64 executable with no segments");
        }

        Elf64StringTable shstrtab = new Elf64StringTable();
        List<Integer> sectionNameOffsets = new ArrayList<>(segments.size());
        for (SegmentSpec seg : segments) {
            sectionNameOffsets.add(shstrtab.add(seg.name()));
        }
        int shstrtabNameOffset = shstrtab.add(".shstrtab");
        byte[] shstrtabBytes = shstrtab.toByteArray();

        int phCount = segments.size();
        int shCount = 1 + segments.size() + 1; // SHT_NULL + segments + .shstrtab
        int shstrtabIndex = shCount - 1;

        long cursor = ElfConstants.ELF64_HEADER_SIZE + (long) phCount * ElfConstants.ELF64_PROGRAM_HEADER_SIZE;

        List<PlacedSegment> placed = new ArrayList<>(segments.size());
        for (SegmentSpec seg : segments) {
            long alignedOffset = alignCongruent(cursor, seg.virtualAddress(), seg.alignment());
            placed.add(new PlacedSegment(seg, alignedOffset));
            cursor = alignedOffset + seg.data().length;
        }

        long shstrtabOffset = cursor;
        cursor += shstrtabBytes.length;

        long sectionHeaderOffset = alignUp(cursor, 8L);
        long totalSize = sectionHeaderOffset + (long) shCount * ElfConstants.ELF64_SECTION_HEADER_SIZE;
        if (totalSize > Integer.MAX_VALUE) {
            throw new IllegalStateException("ELF64 image exceeds supported byte[] size: " + totalSize);
        }

        byte[] image = new byte[(int) totalSize];
        ByteBuffer buf = ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN);

        Elf64Header header = Elf64Header.x86_64Executable(
                entryPoint,
                ElfConstants.ELF64_HEADER_SIZE,
                phCount,
                sectionHeaderOffset,
                shCount,
                shstrtabIndex);
        Elf64Writer.writeHeader(buf, header);

        // Write program headers
        for (PlacedSegment p : placed) {
            SegmentSpec s = p.spec();
            Elf64ProgramHeader phdr = Elf64ProgramHeader.loadSegment(
                    s.programFlags(),
                    p.fileOffset(),
                    s.virtualAddress(),
                    s.virtualAddress(),
                    s.data().length,
                    s.memorySize(),
                    s.alignment());
            Elf64Writer.writeProgramHeader(buf, phdr);
        }

        // Write segment payloads
        for (PlacedSegment p : placed) {
            buf.position((int) p.fileOffset());
            buf.put(p.spec().data());
        }

        // Write .shstrtab
        buf.position((int) shstrtabOffset);
        buf.put(shstrtabBytes);

        // Write section headers
        buf.position((int) sectionHeaderOffset);
        Elf64Writer.writeSectionHeader(buf, Elf64SectionHeader.nullSection());
        for (int i = 0; i < placed.size(); i++) {
            PlacedSegment p = placed.get(i);
            SegmentSpec s = p.spec();
            Elf64SectionHeader shdr = new Elf64SectionHeader(
                    sectionNameOffsets.get(i),
                    s.sectionType(),
                    s.sectionFlags(),
                    s.virtualAddress(),
                    p.fileOffset(),
                    s.memorySize(),
                    0,
                    0,
                    s.alignment(),
                    0L);
            Elf64Writer.writeSectionHeader(buf, shdr);
        }
        Elf64SectionHeader shstrtabHeader = new Elf64SectionHeader(
                shstrtabNameOffset,
                SectionType.STRTAB,
                0L,
                0L,
                shstrtabOffset,
                shstrtabBytes.length,
                0,
                0,
                1L,
                0L);
        Elf64Writer.writeSectionHeader(buf, shstrtabHeader);

        Elf64Validator.validate(image);
        return image;
    }

    private static long alignUp(long value, long alignment) {
        long mask = alignment - 1L;
        return (value + mask) & ~mask;
    }

    /**
     * Advances {@code minOffset} to the smallest value {@code >= minOffset} such that
     * {@code (result % alignment) == (virtualAddress % alignment)}.
     */
    private static long alignCongruent(long minOffset, long virtualAddress, long alignment) {
        if (alignment <= 1L) {
            return minOffset;
        }
        long targetRem = Long.remainderUnsigned(virtualAddress, alignment);
        long currentRem = Long.remainderUnsigned(minOffset, alignment);
        long delta = targetRem >= currentRem ? (targetRem - currentRem) : (alignment - (currentRem - targetRem));
        return minOffset + delta;
    }

    private record SegmentSpec(
            String name,
            long virtualAddress,
            byte[] data,
            long memorySize,
            int programFlags,
            long sectionFlags,
            SectionType sectionType,
            long alignment) {
    }

    private record PlacedSegment(SegmentSpec spec, long fileOffset) {
    }
}
