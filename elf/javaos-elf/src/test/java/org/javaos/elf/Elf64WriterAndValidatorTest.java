package org.javaos.elf;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.SectionFlags;
import org.javaos.elf.format.SectionType;
import org.javaos.elf.io.Elf64Validator;
import org.javaos.elf.io.Elf64Writer;
import org.javaos.elf.io.ElfValidationException;
import org.javaos.elf.model.Elf64Header;
import org.javaos.elf.model.Elf64ProgramHeader;
import org.javaos.elf.model.Elf64SectionHeader;
import org.javaos.elf.model.Elf64StringTable;
import org.junit.jupiter.api.Test;

class Elf64WriterAndValidatorTest {

    private byte[] buildMinimalX86_64Executable() {
        // cli; hlt; jmp -2 (4 bytes)
        byte[] code = {(byte) 0xFA, (byte) 0xF4, (byte) 0xEB, (byte) 0xFD};

        Elf64StringTable shstrtab = new Elf64StringTable();
        int textName = shstrtab.add(".text");
        int shstrtabName = shstrtab.add(".shstrtab");
        byte[] shstrtabBytes = shstrtab.toByteArray();

        long vaddr = 0xFFFF_FFFF_8000_0000L;
        long codeOffset = 0x1000L;
        long shstrtabOffset = codeOffset + code.length;
        long sectionHeaderOffset = (shstrtabOffset + shstrtabBytes.length + 7L) & ~7L;
        int totalSize = (int) (sectionHeaderOffset + 3L * ElfConstants.ELF64_SECTION_HEADER_SIZE);

        Elf64Header header = Elf64Header.x86_64Executable(
                vaddr,
                ElfConstants.ELF64_HEADER_SIZE,
                1,
                sectionHeaderOffset,
                3,
                2);

        Elf64ProgramHeader load = Elf64ProgramHeader.loadSegment(
                ProgramHeaderFlags.combine(ProgramHeaderFlags.READ, ProgramHeaderFlags.EXECUTE),
                codeOffset,
                vaddr,
                vaddr,
                code.length,
                code.length,
                ElfConstants.PAGE_SIZE);

        Elf64SectionHeader nullSh = Elf64SectionHeader.nullSection();
        Elf64SectionHeader textSh = new Elf64SectionHeader(
                textName,
                SectionType.PROGBITS,
                SectionFlags.combine(SectionFlags.ALLOC, SectionFlags.EXEC_INSTR),
                vaddr,
                codeOffset,
                code.length,
                0,
                0,
                16L,
                0L);
        Elf64SectionHeader strSh = new Elf64SectionHeader(
                shstrtabName,
                SectionType.STRTAB,
                0L,
                0L,
                shstrtabOffset,
                shstrtabBytes.length,
                0,
                0,
                1L,
                0L);

        byte[] image = new byte[totalSize];
        ByteBuffer buf = ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN);

        Elf64Writer.writeHeader(buf, header);
        Elf64Writer.writeProgramHeader(buf, load);

        buf.position((int) codeOffset);
        buf.put(code);
        buf.position((int) shstrtabOffset);
        buf.put(shstrtabBytes);

        buf.position((int) sectionHeaderOffset);
        Elf64Writer.writeSectionHeader(buf, nullSh);
        Elf64Writer.writeSectionHeader(buf, textSh);
        Elf64Writer.writeSectionHeader(buf, strSh);

        return image;
    }

    @Test
    void minimalHigherHalfExecutablePassesValidation() {
        byte[] image = buildMinimalX86_64Executable();
        assertDoesNotThrow(() -> Elf64Validator.validate(image));
    }

    @Test
    void validatorRejectsCorruptedMagicBytes() {
        byte[] image = buildMinimalX86_64Executable();
        image[0] = 0x00;
        assertThrows(ElfValidationException.class, () -> Elf64Validator.validate(image));
    }

    @Test
    void validatorRejectsTruncatedImage() {
        byte[] truncated = new byte[32];
        assertThrows(ElfValidationException.class, () -> Elf64Validator.validate(truncated));
    }

    @Test
    void validatorRejectsMisalignedLoadSegment() {
        byte[] image = buildMinimalX86_64Executable();
        ByteBuffer buf = ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN);
        // Corrupt p_offset of first program header (at 64 + 0x08) to break page congruence
        buf.putLong(ElfConstants.ELF64_HEADER_SIZE + 0x08, 0x1010L);
        assertThrows(ElfValidationException.class, () -> Elf64Validator.validate(image));
    }

    @Test
    void validatorRejectsNonNullFirstSectionHeader() {
        byte[] image = buildMinimalX86_64Executable();
        ByteBuffer buf = ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN);
        long shOff = buf.getLong(0x28);
        buf.putInt((int) shOff + 0x04, SectionType.PROGBITS.value());
        assertThrows(ElfValidationException.class, () -> Elf64Validator.validate(image));
    }
}
