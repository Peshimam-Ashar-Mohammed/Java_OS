package org.javaos.aot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.javaos.aot.bytecode.ClassFile;
import org.javaos.aot.bytecode.ClassFileParser;
import org.javaos.aot.compiler.JAotCompiler;

/**
 * Command-line entry point for the J-AOT compiler.
 *
 * <p>Usage: {@code java -cp ... org.javaos.aot.JAotMain <input.class> <entryMethodName> <output.elf>}</p>
 */
public final class JAotMain {

    private JAotMain() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("Usage: JAotMain <input.class> <entryMethodName> <output.elf>");
            System.exit(2);
        }

        Path classPath = Path.of(args[0]);
        String entryMethod = args[1];
        Path outputPath = Path.of(args[2]);

        byte[] classBytes = Files.readAllBytes(classPath);
        ClassFile classFile = ClassFileParser.parse(classBytes);
        byte[] elfBytes = new JAotCompiler().compileKernel(classFile, entryMethod);

        Path parent = outputPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(outputPath, elfBytes);
        System.out.println("J-AOT: compiled " + classFile.thisClassName() + "." + entryMethod
                + "() -> " + outputPath + " (" + elfBytes.length + " bytes ELF64)");
    }
}
