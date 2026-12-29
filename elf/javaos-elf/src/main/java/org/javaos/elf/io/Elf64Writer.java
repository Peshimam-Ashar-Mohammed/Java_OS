package org.javaos.elf.io;

import java.nio.ByteBuffer;
import java.util.Objects;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.model.Elf64Header;
import org.javaos.elf.model.Elf64ProgramHeader;
import org.javaos.elf.model.Elf64SectionHeader;

/**
 * Serializes ELF64 structures according to the System V AMD64 ABI / ELF64 binary layout.
 */
public final class Elf64Writer {

    private Elf64Writer() {
    }

    /**
     * Writes an {@code Elf64_Ehdr} (exactly 64 bytes) into the given buffer using the header's byte order.
     */
    public static void writeHeader(ByteBuffer buffer, Elf64Header header) {
        Objects.requireNonNull(buffer, "buffer must not be null");
        Objects.requireNonNull(header, "header must not be null");
        if (buffer.remaining() < ElfConstants.ELF64_HEADER_SIZE) {
            throw new IllegalArgumentException(
                    "Buffer has insufficient space for Elf64_Ehdr: need "
                            + ElfConstants.ELF64_HEADER_SIZE + ", remaining " + buffer.remaining());
        }

        buffer.order(header.dataEncoding().byteOrder());

        // e_ident (16 bytes, offsets 0x00..0x0F)
        buffer.put(ElfConstants.ELF_MAGIC);                 // 0x00..0x03
        buffer.put(header.elfClass().value());              // 0x04 EI_CLASS
        buffer.put(header.dataEncoding().value());          // 0x05 EI_DATA
        buffer.put(header.identVersion());                  // 0x06 EI_VERSION
        buffer.put(header.osAbi().value());                 // 0x07 EI_OSABI
        buffer.put(header.abiVersion());                    // 0x08 EI_ABIVERSION
        for (int i = 9; i < ElfConstants.EI_NIDENT; i++) {  // 0x09..0x0F EI_PAD
            buffer.put((byte) 0);
        }

        // Remaining Elf64_Ehdr fields (offsets 0x10..0x3F)
        buffer.putShort((short) header.type().value());                   // 0x10 e_type
        buffer.putShort((short) header.machine().value());                // 0x12 e_machine
        buffer.putInt(header.version());                                  // 0x14 e_version
        buffer.putLong(header.entryPoint());                              // 0x18 e_entry
        buffer.putLong(header.programHeaderOffset());                     // 0x20 e_phoff
        buffer.putLong(header.sectionHeaderOffset());                     // 0x28 e_shoff
        buffer.putInt(header.flags());                                    // 0x30 e_flags
        buffer.putShort((short) header.headerSize());                     // 0x34 e_ehsize
        buffer.putShort((short) header.programHeaderEntrySize());         // 0x36 e_phentsize
        buffer.putShort((short) header.programHeaderCount());             // 0x38 e_phnum
        buffer.putShort((short) header.sectionHeaderEntrySize());         // 0x3A e_shentsize
        buffer.putShort((short) header.sectionHeaderCount());             // 0x3C e_shnum
        buffer.putShort((short) header.sectionHeaderStringTableIndex());  // 0x3E e_shstrndx
    }

    /**
     * Serializes an {@code Elf64_Ehdr} to a new 64-byte array.
     */
    public static byte[] toBytes(Elf64Header header) {
        byte[] bytes = new byte[ElfConstants.ELF64_HEADER_SIZE];
        writeHeader(ByteBuffer.wrap(bytes), header);
        return bytes;
    }

    /**
     * Writes an {@code Elf64_Phdr} (exactly 56 bytes) into the given buffer using the buffer's byte order.
     */
    public static void writeProgramHeader(ByteBuffer buffer, Elf64ProgramHeader programHeader) {
        Objects.requireNonNull(buffer, "buffer must not be null");
        Objects.requireNonNull(programHeader, "programHeader must not be null");
        if (buffer.remaining() < ElfConstants.ELF64_PROGRAM_HEADER_SIZE) {
            throw new IllegalArgumentException(
                    "Buffer has insufficient space for Elf64_Phdr: need "
                            + ElfConstants.ELF64_PROGRAM_HEADER_SIZE + ", remaining " + buffer.remaining());
        }

        buffer.putInt(programHeader.type().value());    // 0x00 p_type
        buffer.putInt(programHeader.flags());           // 0x04 p_flags
        buffer.putLong(programHeader.offset());         // 0x08 p_offset
        buffer.putLong(programHeader.virtualAddress()); // 0x10 p_vaddr
        buffer.putLong(programHeader.physicalAddress());// 0x18 p_paddr
        buffer.putLong(programHeader.fileSize());       // 0x20 p_filesz
        buffer.putLong(programHeader.memorySize());     // 0x28 p_memsz
        buffer.putLong(programHeader.alignment());      // 0x30 p_align
    }

    /**
     * Writes an {@code Elf64_Shdr} (exactly 64 bytes) into the given buffer using the buffer's byte order.
     */
    public static void writeSectionHeader(ByteBuffer buffer, Elf64SectionHeader sectionHeader) {
        Objects.requireNonNull(buffer, "buffer must not be null");
        Objects.requireNonNull(sectionHeader, "sectionHeader must not be null");
        if (buffer.remaining() < ElfConstants.ELF64_SECTION_HEADER_SIZE) {
            throw new IllegalArgumentException(
                    "Buffer has insufficient space for Elf64_Shdr: need "
                            + ElfConstants.ELF64_SECTION_HEADER_SIZE + ", remaining " + buffer.remaining());
        }

        buffer.putInt(sectionHeader.nameOffset());      // 0x00 sh_name
        buffer.putInt(sectionHeader.type().value());    // 0x04 sh_type
        buffer.putLong(sectionHeader.flags());          // 0x08 sh_flags
        buffer.putLong(sectionHeader.address());        // 0x10 sh_addr
        buffer.putLong(sectionHeader.offset());         // 0x18 sh_offset
        buffer.putLong(sectionHeader.size());           // 0x20 sh_size
        buffer.putInt(sectionHeader.link());            // 0x28 sh_link
        buffer.putInt(sectionHeader.info());            // 0x2C sh_info
        buffer.putLong(sectionHeader.addressAlign());   // 0x30 sh_addralign
        buffer.putLong(sectionHeader.entrySize());      // 0x38 sh_entsize
    }
}
