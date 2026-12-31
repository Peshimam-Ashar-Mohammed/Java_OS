package org.javaos.elf.io;

import java.nio.ByteBuffer;
import java.util.Objects;
import org.javaos.elf.format.ElfClass;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ElfData;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.ProgramHeaderType;
import org.javaos.elf.format.SectionType;

/**
 * Validates raw ELF64 binary layouts against core System V AMD64 ABI structural rules.
 */
public final class Elf64Validator {

    private Elf64Validator() {
    }

    /**
     * Validates an entire ELF64 byte array and throws {@link ElfValidationException} on any violation.
     */
    public static void validate(byte[] image) {
        Objects.requireNonNull(image, "ELF image must not be null");
        long fileLength = image.length;

        if (fileLength < ElfConstants.ELF64_HEADER_SIZE) {
            throw new ElfValidationException(
                    "File too short for Elf64_Ehdr: " + fileLength + " bytes (minimum 64)");
        }

        // Magic bytes
        for (int i = 0; i < ElfConstants.ELF_MAGIC.length; i++) {
            if (image[i] != ElfConstants.ELF_MAGIC[i]) {
                throw new ElfValidationException(
                        "Invalid ELF magic at byte " + i + ": expected 0x"
                                + Integer.toHexString(ElfConstants.ELF_MAGIC[i] & 0xFF)
                                + ", got 0x" + Integer.toHexString(image[i] & 0xFF));
            }
        }

        // Class and data encoding
        try {
            ElfClass.fromValue(image[ElfConstants.EI_CLASS]);
        } catch (IllegalArgumentException ex) {
            throw new ElfValidationException("Unsupported or invalid EI_CLASS", ex);
        }

        ElfData data;
        try {
            data = ElfData.fromValue(image[ElfConstants.EI_DATA]);
        } catch (IllegalArgumentException ex) {
            throw new ElfValidationException("Unsupported or invalid EI_DATA", ex);
        }

        if (image[ElfConstants.EI_VERSION] != ElfConstants.EV_CURRENT) {
            throw new ElfValidationException(
                    "Invalid EI_VERSION: expected " + ElfConstants.EV_CURRENT
                            + ", got " + (image[ElfConstants.EI_VERSION] & 0xFF));
        }

        ByteBuffer buf = ByteBuffer.wrap(image).order(data.byteOrder());

        int eVersion = buf.getInt(0x14);
        long phOff = buf.getLong(0x20);
        long shOff = buf.getLong(0x28);
        int ehSize = Short.toUnsignedInt(buf.getShort(0x34));
        int phEntSize = Short.toUnsignedInt(buf.getShort(0x36));
        int phNum = Short.toUnsignedInt(buf.getShort(0x38));
        int shEntSize = Short.toUnsignedInt(buf.getShort(0x3A));
        int shNum = Short.toUnsignedInt(buf.getShort(0x3C));
        int shStrNdx = Short.toUnsignedInt(buf.getShort(0x3E));

        if (eVersion != ElfConstants.EV_CURRENT) {
            throw new ElfValidationException("Invalid e_version: " + eVersion);
        }
        if (ehSize != ElfConstants.ELF64_HEADER_SIZE) {
            throw new ElfValidationException(
                    "Invalid e_ehsize: expected " + ElfConstants.ELF64_HEADER_SIZE + ", got " + ehSize);
        }

        validateProgramHeaders(buf, fileLength, phOff, phEntSize, phNum);
        validateSectionHeaders(buf, fileLength, shOff, shEntSize, shNum, shStrNdx);
    }

    private static void validateProgramHeaders(
            ByteBuffer buf, long fileLength, long phOff, int phEntSize, int phNum) {
        if (phNum == 0) {
            return;
        }
        if (phEntSize != ElfConstants.ELF64_PROGRAM_HEADER_SIZE) {
            throw new ElfValidationException(
                    "Invalid e_phentsize: expected " + ElfConstants.ELF64_PROGRAM_HEADER_SIZE + ", got " + phEntSize);
        }
        long tableSize = (long) phEntSize * phNum;
        requireRangeWithinFile(phOff, tableSize, fileLength, "Program header table");

        long[] loadStarts = new long[phNum];
        long[] loadEnds = new long[phNum];
        int loadCount = 0;

        for (int i = 0; i < phNum; i++) {
            int base = (int) (phOff + (long) i * phEntSize);
            int pType = buf.getInt(base);
            int pFlags = buf.getInt(base + 0x04);
            long pOffset = buf.getLong(base + 0x08);
            long pVaddr = buf.getLong(base + 0x10);
            long pFileSz = buf.getLong(base + 0x20);
            long pMemSz = buf.getLong(base + 0x28);
            long pAlign = buf.getLong(base + 0x30);

            if (!ProgramHeaderFlags.isValid(pFlags)) {
                throw new ElfValidationException(
                        "Program header " + i + " has invalid p_flags: 0x" + Integer.toHexString(pFlags));
            }
            if (pAlign != 0L && (pAlign & (pAlign - 1L)) != 0L) {
                throw new ElfValidationException(
                        "Program header " + i + " has non-power-of-two p_align: 0x" + Long.toHexString(pAlign));
            }
            if (pType == ProgramHeaderType.LOAD.value()) {
                if (Long.compareUnsigned(pFileSz, pMemSz) > 0) {
                    throw new ElfValidationException(
                            "PT_LOAD header " + i + " has p_filesz > p_memsz");
                }
                if (Long.compareUnsigned(pAlign, 1L) > 0
                        && Long.remainderUnsigned(pOffset, pAlign) != Long.remainderUnsigned(pVaddr, pAlign)) {
                    throw new ElfValidationException(
                            "PT_LOAD header " + i + " violates alignment congruence: p_offset=0x"
                                    + Long.toHexString(pOffset) + ", p_vaddr=0x" + Long.toHexString(pVaddr)
                                    + ", p_align=0x" + Long.toHexString(pAlign));
                }
                requireRangeWithinFile(pOffset, pFileSz, fileLength, "PT_LOAD segment " + i);

                if (pMemSz != 0L) {
                    long start = pVaddr;
                    long end = pVaddr + pMemSz;
                    for (int j = 0; j < loadCount; j++) {
                        if (Long.compareUnsigned(start, loadEnds[j]) < 0
                                && Long.compareUnsigned(loadStarts[j], end) < 0) {
                            throw new ElfValidationException(
                                    "Overlapping PT_LOAD segments detected: segment " + i
                                            + " [0x" + Long.toHexString(start) + ", 0x" + Long.toHexString(end)
                                            + ") overlaps [0x" + Long.toHexString(loadStarts[j])
                                            + ", 0x" + Long.toHexString(loadEnds[j]) + ")");
                        }
                    }
                    loadStarts[loadCount] = start;
                    loadEnds[loadCount] = end;
                    loadCount++;
                }
            }
        }
    }

    private static void validateSectionHeaders(
            ByteBuffer buf, long fileLength, long shOff, int shEntSize, int shNum, int shStrNdx) {
        if (shNum == 0) {
            if (shStrNdx != ElfConstants.SHN_UNDEF) {
                throw new ElfValidationException("e_shstrndx must be 0 when e_shnum is 0");
            }
            return;
        }
        if (shEntSize != ElfConstants.ELF64_SECTION_HEADER_SIZE) {
            throw new ElfValidationException(
                    "Invalid e_shentsize: expected " + ElfConstants.ELF64_SECTION_HEADER_SIZE + ", got " + shEntSize);
        }
        if (shStrNdx >= shNum) {
            throw new ElfValidationException(
                    "e_shstrndx (" + shStrNdx + ") out of bounds for e_shnum (" + shNum + ")");
        }

        long tableSize = (long) shEntSize * shNum;
        requireRangeWithinFile(shOff, tableSize, fileLength, "Section header table");

        // Index 0 must be SHT_NULL
        int firstType = buf.getInt((int) shOff + 0x04);
        if (firstType != SectionType.NULL.value()) {
            throw new ElfValidationException(
                    "Section header 0 must be SHT_NULL (0), got type " + firstType);
        }

        for (int i = 1; i < shNum; i++) {
            int base = (int) (shOff + (long) i * shEntSize);
            int shType = buf.getInt(base + 0x04);
            long shOffset = buf.getLong(base + 0x18);
            long shSize = buf.getLong(base + 0x20);
            long shAddrAlign = buf.getLong(base + 0x30);

            if (shAddrAlign != 0L && (shAddrAlign & (shAddrAlign - 1L)) != 0L) {
                throw new ElfValidationException(
                        "Section header " + i + " has non-power-of-two sh_addralign: 0x"
                                + Long.toHexString(shAddrAlign));
            }
            if (shType != SectionType.NOBITS.value() && shSize != 0L) {
                requireRangeWithinFile(shOffset, shSize, fileLength, "Section " + i);
            }
        }
    }

    private static void requireRangeWithinFile(long offset, long size, long fileLength, String label) {
        if (Long.compareUnsigned(offset, fileLength) > 0) {
            throw new ElfValidationException(
                    label + " offset (0x" + Long.toHexString(offset) + ") exceeds file length (" + fileLength + ")");
        }
        long remaining = fileLength - offset;
        if (Long.compareUnsigned(size, remaining) > 0) {
            throw new ElfValidationException(
                    label + " range [0x" + Long.toHexString(offset) + ", +" + Long.toUnsignedString(size)
                            + ") exceeds file length (" + fileLength + ")");
        }
    }
}
