package org.javaos.tools.image;

import java.io.IOException;
import java.nio.file.Path;

/**
 * CLI entry point for staging a UEFI/Limine ESP directory for QEMU.
 *
 * <p>Usage: {@code java -cp ... org.javaos.tools.image.ImageBuilderMain <kernel.elf> <BOOTX64.EFI> <espDir>}</p>
 */
public final class ImageBuilderMain {

    private ImageBuilderMain() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("Usage: ImageBuilderMain <kernel.elf> <BOOTX64.EFI> <espDir>");
            System.exit(2);
        }

        Path kernelElf = Path.of(args[0]);
        Path limineEfi = Path.of(args[1]);
        Path espDir = Path.of(args[2]);

        EspImageBuilder.stageEsp(kernelElf, limineEfi, espDir);
        System.out.println("J-Tools: staged validated UEFI/Limine ESP at " + espDir);
    }
}
