package org.javaos.elf.model;

import java.util.Objects;
import org.javaos.elf.format.ElfClass;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ElfData;
import org.javaos.elf.format.ElfMachine;
import org.javaos.elf.format.ElfOsAbi;
import org.javaos.elf.format.ElfType;

/**
 * Immutable representation of the 64-byte ELF64 file header ({@code Elf64_Ehdr}).
 *
 * <p>Addresses and offsets ({@code entryPoint}, {@code programHeaderOffset},
 * {@code sectionHeaderOffset}) are treated as unsigned 64-bit values.</p>
 */
public record Elf64Header(
        ElfClass elfClass,
        ElfData dataEncoding,
        byte identVersion,
        ElfOsAbi osAbi,
        byte abiVersion,
        ElfType type,
        ElfMachine machine,
        int version,
        long entryPoint,
        long programHeaderOffset,
        long sectionHeaderOffset,
        int flags,
        int headerSize,
        int programHeaderEntrySize,
        int programHeaderCount,
        int sectionHeaderEntrySize,
        int sectionHeaderCount,
        int sectionHeaderStringTableIndex) {

    public Elf64Header {
        Objects.requireNonNull(elfClass, "elfClass must not be null");
        Objects.requireNonNull(dataEncoding, "dataEncoding must not be null");
        Objects.requireNonNull(osAbi, "osAbi must not be null");
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(machine, "machine must not be null");

        if (identVersion != ElfConstants.EV_CURRENT) {
            throw new IllegalArgumentException(
                    "Invalid e_ident[EI_VERSION]: expected " + ElfConstants.EV_CURRENT + ", got " + identVersion);
        }
        if (version != ElfConstants.EV_CURRENT) {
            throw new IllegalArgumentException(
                    "Invalid e_version: expected " + ElfConstants.EV_CURRENT + ", got " + version);
        }
        if (headerSize != ElfConstants.ELF64_HEADER_SIZE) {
            throw new IllegalArgumentException(
                    "Invalid e_ehsize: expected " + ElfConstants.ELF64_HEADER_SIZE + ", got " + headerSize);
        }
        if (programHeaderEntrySize != 0 && programHeaderEntrySize != ElfConstants.ELF64_PROGRAM_HEADER_SIZE) {
            throw new IllegalArgumentException(
                    "Invalid e_phentsize: expected 0 or " + ElfConstants.ELF64_PROGRAM_HEADER_SIZE
                            + ", got " + programHeaderEntrySize);
        }
        if (sectionHeaderEntrySize != 0 && sectionHeaderEntrySize != ElfConstants.ELF64_SECTION_HEADER_SIZE) {
            throw new IllegalArgumentException(
                    "Invalid e_shentsize: expected 0 or " + ElfConstants.ELF64_SECTION_HEADER_SIZE
                            + ", got " + sectionHeaderEntrySize);
        }
        requireUint16(programHeaderCount, "e_phnum");
        requireUint16(sectionHeaderCount, "e_shnum");
        requireUint16(sectionHeaderStringTableIndex, "e_shstrndx");

        if (programHeaderCount > 0 && programHeaderEntrySize != ElfConstants.ELF64_PROGRAM_HEADER_SIZE) {
            throw new IllegalArgumentException(
                    "e_phentsize must be " + ElfConstants.ELF64_PROGRAM_HEADER_SIZE + " when e_phnum > 0");
        }
        if (sectionHeaderCount > 0 && sectionHeaderEntrySize != ElfConstants.ELF64_SECTION_HEADER_SIZE) {
            throw new IllegalArgumentException(
                    "e_shentsize must be " + ElfConstants.ELF64_SECTION_HEADER_SIZE + " when e_shnum > 0");
        }
        if (sectionHeaderCount == 0 && sectionHeaderStringTableIndex != ElfConstants.SHN_UNDEF) {
            throw new IllegalArgumentException("e_shstrndx must be SHN_UNDEF (0) when e_shnum is 0");
        }
        if (sectionHeaderCount > 0 && sectionHeaderStringTableIndex >= sectionHeaderCount) {
            throw new IllegalArgumentException(
                    "e_shstrndx (" + sectionHeaderStringTableIndex + ") must be < e_shnum (" + sectionHeaderCount + ")");
        }
    }

    /**
     * Creates a standard little-endian x86_64 executable ({@code ET_EXEC}) header.
     */
    public static Elf64Header x86_64Executable(
            long entryPoint,
            long programHeaderOffset,
            int programHeaderCount,
            long sectionHeaderOffset,
            int sectionHeaderCount,
            int sectionHeaderStringTableIndex) {
        return new Elf64Header(
                ElfClass.ELF64,
                ElfData.LITTLE_ENDIAN,
                (byte) ElfConstants.EV_CURRENT,
                ElfOsAbi.NONE,
                (byte) 0,
                ElfType.EXECUTABLE,
                ElfMachine.X86_64,
                ElfConstants.EV_CURRENT,
                entryPoint,
                programHeaderOffset,
                sectionHeaderOffset,
                0,
                ElfConstants.ELF64_HEADER_SIZE,
                programHeaderCount > 0 ? ElfConstants.ELF64_PROGRAM_HEADER_SIZE : 0,
                programHeaderCount,
                sectionHeaderCount > 0 ? ElfConstants.ELF64_SECTION_HEADER_SIZE : 0,
                sectionHeaderCount,
                sectionHeaderStringTableIndex);
    }

    private static void requireUint16(int value, String fieldName) {
        if (value < 0 || value > ElfConstants.UINT16_MAX) {
            throw new IllegalArgumentException(
                    fieldName + " out of uint16 range [0, " + ElfConstants.UINT16_MAX + "]: " + value);
        }
    }
}
