package org.javaos.elf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.ProgramHeaderType;
import org.javaos.elf.io.Elf64Writer;
import org.javaos.elf.model.Elf64ProgramHeader;
import org.junit.jupiter.api.Test;

class Elf64ProgramHeaderTest {

    @Test
    void serializesExact56ByteElf64Layout() {
        int flags = ProgramHeaderFlags.combine(ProgramHeaderFlags.READ, ProgramHeaderFlags.EXECUTE);
        long vaddr = 0xFFFF_FFFF_8000_0000L;
        Elf64ProgramHeader phdr = Elf64ProgramHeader.loadSegment(
                flags,
                0x1000L,
                vaddr,
                0x0020_0000L,
                0x0004L,
                0x0010L,
                ElfConstants.PAGE_SIZE);

        ByteBuffer buf = ByteBuffer.allocate(ElfConstants.ELF64_PROGRAM_HEADER_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        Elf64Writer.writeProgramHeader(buf, phdr);
        assertEquals(0, buf.remaining());

        assertEquals(ProgramHeaderType.LOAD.value(), buf.getInt(0x00));
        assertEquals(flags, buf.getInt(0x04));
        assertEquals(0x1000L, buf.getLong(0x08));
        assertEquals(vaddr, buf.getLong(0x10));
        assertEquals(0x0020_0000L, buf.getLong(0x18));
        assertEquals(0x0004L, buf.getLong(0x20));
        assertEquals(0x0010L, buf.getLong(0x28));
        assertEquals(0x1000L, buf.getLong(0x30));
        assertTrue(phdr.isAlignmentCongruent());
    }

    @Test
    void detectsAlignmentIncongruenceWithHigherHalfAddress() {
        Elf64ProgramHeader incongruent = Elf64ProgramHeader.loadSegment(
                ProgramHeaderFlags.READ,
                0x1080L,
                0xFFFF_FFFF_8000_0000L,
                0xFFFF_FFFF_8000_0000L,
                0x10L,
                0x10L,
                ElfConstants.PAGE_SIZE);
        assertFalse(incongruent.isAlignmentCongruent());
    }

    @Test
    void rejectsFileSizeGreaterThanMemorySizeForLoadSegment() {
        assertThrows(IllegalArgumentException.class, () -> Elf64ProgramHeader.loadSegment(
                ProgramHeaderFlags.READ,
                0x1000L,
                0x1000L,
                0x1000L,
                0x200L,
                0x100L,
                ElfConstants.PAGE_SIZE));
    }

    @Test
    void rejectsNonPowerOfTwoAlignment() {
        assertThrows(IllegalArgumentException.class, () -> Elf64ProgramHeader.loadSegment(
                ProgramHeaderFlags.READ,
                0x1000L,
                0x1000L,
                0x1000L,
                0x10L,
                0x10L,
                3000L));
    }

    @Test
    void rejectsUnknownFlags() {
        assertThrows(IllegalArgumentException.class, () -> Elf64ProgramHeader.loadSegment(
                0x80,
                0x1000L,
                0x1000L,
                0x1000L,
                0x10L,
                0x10L,
                ElfConstants.PAGE_SIZE));
    }
}
