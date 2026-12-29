package org.javaos.tools.image;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.javaos.elf.builder.Elf64ImageBuilder;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.SectionFlags;
import org.javaos.elf.format.SectionType;
import org.javaos.elf.io.ElfValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EspImageBuilderTest {

    @TempDir
    Path tempDir;

    @Test
    void stagesValidElfKernelAndLimineConfig() throws IOException {
        byte[] elf = new Elf64ImageBuilder()
                .entryPoint(0xFFFF_FFFF_8000_0000L)
                .addSegment(
                        ".text",
                        0xFFFF_FFFF_8000_0000L,
                        new byte[]{(byte) 0xFA, (byte) 0xF4, (byte) 0xEB, (byte) 0xFD},
                        4L,
                        ProgramHeaderFlags.combine(ProgramHeaderFlags.READ, ProgramHeaderFlags.EXECUTE),
                        SectionFlags.combine(SectionFlags.ALLOC, SectionFlags.EXEC_INSTR),
                        SectionType.PROGBITS,
                        ElfConstants.PAGE_SIZE)
                .build();

        Path kernelElf = tempDir.resolve("kernel.elf");
        Path fakeEfi = tempDir.resolve("BOOTX64.EFI");
        Path espDir = tempDir.resolve("esp");

        Files.write(kernelElf, elf);
        Files.write(fakeEfi, new byte[]{'M', 'Z'});

        EspImageBuilder.stageEsp(kernelElf, fakeEfi, espDir);

        assertTrue(Files.isRegularFile(espDir.resolve("EFI/BOOT/BOOTX64.EFI")));
        assertTrue(Files.isRegularFile(espDir.resolve("boot/kernel.elf")));
        String config = Files.readString(espDir.resolve("EFI/BOOT/limine.conf"));
        assertTrue(config.contains("protocol: limine"));
        assertTrue(config.contains("path: boot():/boot/kernel.elf"));
        assertEquals(elf.length, Files.size(espDir.resolve("boot/kernel.elf")));
    }

    @Test
    void rejectsInvalidKernelElf() throws IOException {
        Path badKernel = tempDir.resolve("bad.elf");
        Path fakeEfi = tempDir.resolve("BOOTX64.EFI");
        Files.write(badKernel, new byte[]{0, 1, 2, 3});
        Files.write(fakeEfi, new byte[]{'M', 'Z'});

        assertThrows(ElfValidationException.class,
                () -> EspImageBuilder.stageEsp(badKernel, fakeEfi, tempDir.resolve("esp")));
    }
}
