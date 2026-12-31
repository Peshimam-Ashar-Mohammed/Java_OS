package org.javaos.aot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.javaos.aot.bytecode.ClassFile;
import org.javaos.aot.bytecode.ClassFileParser;
import org.javaos.aot.compiler.JAotCompiler;

/**
 * Command-line entry point for the J-AOT compiler.
 *
 * <p>Usage:
 * {@code java -cp ... org.javaos.aot.JAotMain <entryClassInternalName> <entryMethodName> <output.elf> <class1> [class2 ...]}
 * or legacy 3-arg form:
 * {@code java -cp ... org.javaos.aot.JAotMain <input.class> <entryMethodName> <output.elf>}</p>
 */
public final class JAotMain {

    private JAotMain() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 3) {
            byte[] classBytes = Files.readAllBytes(Path.of(args[0]));
            ClassFile cf = ClassFileParser.parse(classBytes);
            byte[] elfBytes = new JAotCompiler().compileKernel(cf, args[1]);
            writeElf(Path.of(args[2]), elfBytes, cf.thisClassName(), args[1]);
            return;
        }
        if (args.length < 4) {
            System.err.println("Usage: JAotMain <entryClass> <entryMethod> <output.elf> <class1.class> [class2.class ...]");
            System.exit(2);
        }

        String entryClass = args[0].replace('.', '/');
        String entryMethod = args[1];
        Path outputPath = Path.of(args[2]);

        List<ClassFile> classFiles = new ArrayList<>();
        for (int i = 3; i < args.length; i++) {
            classFiles.add(ClassFileParser.parse(Files.readAllBytes(Path.of(args[i]))));
        }

        byte[] elfBytes = new JAotCompiler().compileKernel(classFiles, entryClass, entryMethod);
        writeElf(outputPath, elfBytes, entryClass, entryMethod);
    }

    private static void writeElf(Path outputPath, byte[] elfBytes, String entryClass, String entryMethod)
            throws IOException {
        Path parent = outputPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(outputPath, elfBytes);
        System.out.println("J-AOT: compiled " + entryClass + "." + entryMethod
                + "() -> " + outputPath + " (" + elfBytes.length + " bytes ELF64)");
    }
}
