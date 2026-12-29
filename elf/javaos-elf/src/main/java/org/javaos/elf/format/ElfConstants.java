package org.javaos.elf.format;

/**
 * Canonical constants from the System V AMD64 ABI / ELF64 specification.
 */
public final class ElfConstants {

    /** ELF identification magic bytes ({@code 0x7F, 'E', 'L', 'F'}). */
    public static final byte[] ELF_MAGIC = {0x7F, 'E', 'L', 'F'};

    /** Length in bytes of {@code e_ident}. */
    public static final int EI_NIDENT = 16;

    /** Byte indices inside {@code e_ident}. */
    public static final int EI_CLASS = 4;
    public static final int EI_DATA = 5;
    public static final int EI_VERSION = 6;
    public static final int EI_OSABI = 7;
    public static final int EI_ABIVERSION = 8;

    /** Current ELF format version ({@code EV_CURRENT}). */
    public static final int EV_CURRENT = 1;

    /** Exact size in bytes of {@code Elf64_Ehdr}. */
    public static final int ELF64_HEADER_SIZE = 64;

    /** Exact size in bytes of {@code Elf64_Phdr}. */
    public static final int ELF64_PROGRAM_HEADER_SIZE = 56;

    /** Exact size in bytes of {@code Elf64_Shdr}. */
    public static final int ELF64_SECTION_HEADER_SIZE = 64;

    /** Undefined section header index ({@code SHN_UNDEF}). */
    public static final int SHN_UNDEF = 0;

    /** Standard x86_64 page alignment in bytes (4 KiB). */
    public static final long PAGE_SIZE = 0x1000L;

    /** Maximum unsigned 16-bit integer value. */
    public static final int UINT16_MAX = 0xFFFF;

    /** Maximum unsigned 32-bit integer value. */
    public static final long UINT32_MAX = 0xFFFF_FFFFL;

    private ElfConstants() {
    }
}
