package org.javaos.elf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.SectionFlags;
import org.javaos.elf.format.SectionType;
import org.javaos.elf.io.Elf64Writer;
import org.javaos.elf.model.Elf64SectionHeader;
import org.junit.jupiter.api.Test;

class Elf64SectionHeaderTest {

    @Test
    void nullSectionSerializesAllZeros() {
        ByteBuffer buf = ByteBuffer.allocate(ElfConstants.ELF64_SECTION_HEADER_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        Elf64Writer.writeSectionHeader(buf, Elf64SectionHeader.nullSection());
        assertEquals(0, buf.remaining());
        for (byte b : buf.array()) {
            assertEquals(0, b);
        }
    }

    @Test
    void textSectionSerializesExact64ByteLayout() {
        long flags = SectionFlags.combine(SectionFlags.ALLOC, SectionFlags.EXEC_INSTR);
        Elf64SectionHeader text = new Elf64SectionHeader(
                1,
                SectionType.PROGBITS,
                flags,
                0xFFFF_FFFF_8000_0000L,
                0x1000L,
                4L,
                0,
                0,
                16L,
                0L);

        ByteBuffer buf = ByteBuffer.allocate(ElfConstants.ELF64_SECTION_HEADER_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        Elf64Writer.writeSectionHeader(buf, text);
        assertEquals(0, buf.remaining());

        assertEquals(1, buf.getInt(0x00));
        assertEquals(SectionType.PROGBITS.value(), buf.getInt(0x04));
        assertEquals(flags, buf.getLong(0x08));
        assertEquals(0xFFFF_FFFF_8000_0000L, buf.getLong(0x10));
        assertEquals(0x1000L, buf.getLong(0x18));
        assertEquals(4L, buf.getLong(0x20));
        assertEquals(0, buf.getInt(0x28));
        assertEquals(0, buf.getInt(0x2C));
        assertEquals(16L, buf.getLong(0x30));
        assertEquals(0L, buf.getLong(0x38));
    }

    @Test
    void rejectsNonPowerOfTwoAddressAlign() {
        assertThrows(IllegalArgumentException.class, () -> new Elf64SectionHeader(
                1,
                SectionType.PROGBITS,
                SectionFlags.ALLOC,
                0L,
                0x1000L,
                8L,
                0,
                0,
                12L,
                0L));
    }
}
