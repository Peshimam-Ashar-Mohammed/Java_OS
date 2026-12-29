package org.javaos.elf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.javaos.elf.builder.Elf64ImageBuilder;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.SectionFlags;
import org.javaos.elf.format.SectionType;
import org.javaos.elf.io.Elf64Validator;
import org.junit.jupiter.api.Test;

class Elf64ImageBuilderTest {

    @Test
    void buildsValidatedMultiSegmentHigherHalfExecutable() {
        byte[] text = {(byte) 0xFA, (byte) 0xF4, (byte) 0xEB, (byte) 0xFD};
        byte[] rodata = "JavaOS".getBytes(StandardCharsets.UTF_8);

        long textAddr = 0xFFFF_FFFF_8000_0000L;
        long rodataAddr = 0xFFFF_FFFF_8000_1000L;

        byte[] elf = new Elf64ImageBuilder()
                .entryPoint(textAddr)
                .addSegment(
                        ".text",
                        textAddr,
                        text,
                        text.length,
                        ProgramHeaderFlags.combine(ProgramHeaderFlags.READ, ProgramHeaderFlags.EXECUTE),
                        SectionFlags.combine(SectionFlags.ALLOC, SectionFlags.EXEC_INSTR),
                        SectionType.PROGBITS,
                        ElfConstants.PAGE_SIZE)
                .addSegment(
                        ".rodata",
                        rodataAddr,
                        rodata,
                        rodata.length,
                        ProgramHeaderFlags.READ,
                        SectionFlags.ALLOC,
                        SectionType.PROGBITS,
                        ElfConstants.PAGE_SIZE)
                .build();

        assertDoesNotThrow(() -> Elf64Validator.validate(elf));

        ByteBuffer buf = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(textAddr, buf.getLong(0x18)); // e_entry
        assertEquals(2, Short.toUnsignedInt(buf.getShort(0x38))); // e_phnum
        assertEquals(4, Short.toUnsignedInt(buf.getShort(0x3C))); // SHT_NULL + .text + .rodata + .shstrtab
        assertEquals(3, Short.toUnsignedInt(buf.getShort(0x3E))); // e_shstrndx

        long textOffset = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + 0x08);
        byte[] actualText = new byte[text.length];
        System.arraycopy(elf, (int) textOffset, actualText, 0, text.length);
        assertArrayEquals(text, actualText);

        long rodataOffset = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x08);
        byte[] actualRodata = new byte[rodata.length];
        System.arraycopy(elf, (int) rodataOffset, actualRodata, 0, rodata.length);
        assertArrayEquals(rodata, actualRodata);
    }
}
