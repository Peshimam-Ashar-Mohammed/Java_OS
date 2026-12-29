package org.javaos.tools.image;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import org.javaos.elf.io.Elf64Validator;

/**
 * Pure-Java builder that validates the J-Core ELF64 kernel and stages a UEFI-bootable
 * Limine EFI System Partition (ESP) directory layout for QEMU VVFAT booting.
 */
public final class EspImageBuilder {

    private EspImageBuilder() {
    }

    /**
     * Generates a Limine v12 compatible {@code limine.conf} pointing to {@code /boot/kernel.elf}.
     */
    public static String generateLimineConfig(String entryTitle, int timeoutSeconds) {
        Objects.requireNonNull(entryTitle, "entryTitle must not be null");
        if (timeoutSeconds < 0) {
            throw new IllegalArgumentException("timeoutSeconds must be >= 0");
        }
        return """
                timeout: %d
                default_entry: 1

                /%s
                    protocol: limine
                    path: boot():/boot/kernel.elf
                """.formatted(timeoutSeconds, entryTitle);
    }

    /**
     * Stages {@code EFI/BOOT/BOOTX64.EFI}, {@code EFI/BOOT/limine.conf}, and {@code boot/kernel.elf}
     * into {@code espDir}, validating the kernel ELF64 binary first.
     */
    public static void stageEsp(Path kernelElf, Path limineBootX64Efi, Path espDir) throws IOException {
        Objects.requireNonNull(kernelElf, "kernelElf must not be null");
        Objects.requireNonNull(limineBootX64Efi, "limineBootX64Efi must not be null");
        Objects.requireNonNull(espDir, "espDir must not be null");

        if (!Files.isRegularFile(kernelElf)) {
            throw new IllegalArgumentException("Kernel ELF not found: " + kernelElf);
        }
        if (!Files.isRegularFile(limineBootX64Efi)) {
            throw new IllegalArgumentException("Limine BOOTX64.EFI not found: " + limineBootX64Efi);
        }

        byte[] kernelBytes = Files.readAllBytes(kernelElf);
        Elf64Validator.validate(kernelBytes);

        Path efiBootDir = espDir.resolve("EFI").resolve("BOOT");
        Path bootDir = espDir.resolve("boot");
        Files.createDirectories(efiBootDir);
        Files.createDirectories(bootDir);

        Files.copy(limineBootX64Efi, efiBootDir.resolve("BOOTX64.EFI"), StandardCopyOption.REPLACE_EXISTING);
        Files.write(bootDir.resolve("kernel.elf"), kernelBytes);
        String config = generateLimineConfig("JavaOS (J-Core)", 1);
        Files.writeString(efiBootDir.resolve("limine.conf"), config, StandardCharsets.UTF_8);
    }
}
