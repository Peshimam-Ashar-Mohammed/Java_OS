package org.javaos.elf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.javaos.elf.format.ElfClass;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ElfData;
import org.javaos.elf.format.ElfMachine;
import org.javaos.elf.format.ElfOsAbi;
import org.javaos.elf.format.ElfType;
import org.javaos.elf.io.Elf64Writer;
import org.javaos.elf.model.Elf64Header;
import org.junit.jupiter.api.Test;

class Elf64HeaderTest {

    @Test
    void x86_64ExecutableSerializesExactFieldOffsets() {
        long higherHalfEntry = 0xFFFF_FFFF_8000_0000L;
        Elf64Header header = Elf64Header.x86_64Executable(
                higherHalfEntry,
                64L,
                1,
                0x2000L,
                3,
                2);

        byte[] bytes = Elf64Writer.toBytes(header);
        assertEquals(64, bytes.length);

        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);

        // e_ident
        assertArrayEquals(new byte[]{0x7F, 'E', 'L', 'F'}, new byte[]{bytes[0], bytes[1], bytes[2], bytes[3]});
        assertEquals(ElfClass.ELF64.value(), bytes[ElfConstants.EI_CLASS]);
        assertEquals(ElfData.LITTLE_ENDIAN.value(), bytes[ElfConstants.EI_DATA]);
        assertEquals(ElfConstants.EV_CURRENT, bytes[ElfConstants.EI_VERSION]);
        assertEquals(ElfOsAbi.NONE.value(), bytes[ElfConstants.EI_OSABI]);
        assertEquals(0, bytes[ElfConstants.EI_ABIVERSION]);
        for (int i = 9; i < 16; i++) {
            assertEquals(0, bytes[i], "EI_PAD byte " + i + " must be zero");
        }

        // Header body offsets (System V AMD64 ABI)
        assertEquals(ElfType.EXECUTABLE.value(), Short.toUnsignedInt(buf.getShort(0x10)));
        assertEquals(ElfMachine.X86_64.value(), Short.toUnsignedInt(buf.getShort(0x12)));
        assertEquals(ElfConstants.EV_CURRENT, buf.getInt(0x14));
        assertEquals(higherHalfEntry, buf.getLong(0x18));
        assertEquals(64L, buf.getLong(0x20));
        assertEquals(0x2000L, buf.getLong(0x28));
        assertEquals(0, buf.getInt(0x30));
        assertEquals(64, Short.toUnsignedInt(buf.getShort(0x34)));
        assertEquals(56, Short.toUnsignedInt(buf.getShort(0x36)));
        assertEquals(1, Short.toUnsignedInt(buf.getShort(0x38)));
        assertEquals(64, Short.toUnsignedInt(buf.getShort(0x3A)));
        assertEquals(3, Short.toUnsignedInt(buf.getShort(0x3C)));
        assertEquals(2, Short.toUnsignedInt(buf.getShort(0x3E)));
    }

    @Test
    void rejectsInvalidHeaderSize() {
        assertThrows(IllegalArgumentException.class, () -> new Elf64Header(
                ElfClass.ELF64,
                ElfData.LITTLE_ENDIAN,
                (byte) 1,
                ElfOsAbi.NONE,
                (byte) 0,
                ElfType.EXECUTABLE,
                ElfMachine.X86_64,
                1,
                0L,
                0L,
                0L,
                0,
                52, // ELF32 header size — invalid for ELF64
                0,
                0,
                0,
                0,
                0));
    }

    @Test
    void rejectsOutOfRangeStringTableIndex() {
        assertThrows(IllegalArgumentException.class, () -> Elf64Header.x86_64Executable(
                0x400000L, 64L, 1, 0x1000L, 2, 2));
    }

    @Test
    void rejectsNonZeroStringTableIndexWhenNoSections() {
        assertThrows(IllegalArgumentException.class, () -> Elf64Header.x86_64Executable(
                0x400000L, 64L, 1, 0L, 0, 1));
    }

    @Test
    void rejectsInvalidEntrySizesWhenTablesPresent() {
        assertThrows(IllegalArgumentException.class, () -> new Elf64Header(
                ElfClass.ELF64,
                ElfData.LITTLE_ENDIAN,
                (byte) 1,
                ElfOsAbi.NONE,
                (byte) 0,
                ElfType.EXECUTABLE,
                ElfMachine.X86_64,
                1,
                0L,
                64L,
                0L,
                0,
                64,
                0, // must be 56 when phnum > 0
                1,
                0,
                0,
                0));
    }
}
