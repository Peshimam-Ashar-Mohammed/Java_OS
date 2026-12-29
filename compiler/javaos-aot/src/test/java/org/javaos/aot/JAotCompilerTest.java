package org.javaos.aot;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.javaos.aot.bytecode.ClassFile;
import org.javaos.aot.bytecode.ClassFileParser;
import org.javaos.aot.compiler.AotCompilationException;
import org.javaos.aot.compiler.JAotCompiler;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.io.Elf64Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JAotCompilerTest {

    @TempDir
    Path tempDir;

    @Test
    void compilesRealJavacKernelClassToValidatedElf64WithLimineMarkers() throws IOException {
        writeSource("org/javaos/kernel/cpu/Cpu.java", """
                package org.javaos.kernel.cpu;
                public final class Cpu {
                    public static void cli() {}
                    public static void halt() {}
                }
                """);
        writeSource("org/javaos/kernel/io/Serial.java", """
                package org.javaos.kernel.io;
                public final class Serial {
                    public static void init() {}
                    public static void println(String s) {}
                }
                """);
        writeSource("org/javaos/kernel/SampleKernel.java", """
                package org.javaos.kernel;
                import org.javaos.kernel.cpu.Cpu;
                import org.javaos.kernel.io.Serial;
                public final class SampleKernel {
                    public static void _start() {
                        Cpu.cli();
                        Serial.init();
                        Serial.println("Hello from JavaOS!");
                        Cpu.halt();
                    }
                }
                """);

        Path outDir = compileWithJavac(List.of(
                tempDir.resolve("org/javaos/kernel/cpu/Cpu.java"),
                tempDir.resolve("org/javaos/kernel/io/Serial.java"),
                tempDir.resolve("org/javaos/kernel/SampleKernel.java")));

        byte[] classBytes = Files.readAllBytes(outDir.resolve("org/javaos/kernel/SampleKernel.class"));
        ClassFile cf = ClassFileParser.parse(classBytes);
        assertEquals(65, cf.majorVersion()); // Java 21

        byte[] elf = new JAotCompiler().compileKernel(cf, "_start");
        assertDoesNotThrow(() -> Elf64Validator.validate(elf));

        ByteBuffer buf = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(JAotCompiler.KERNEL_TEXT_VADDR, buf.getLong(0x18)); // e_entry
        assertEquals(3, Short.toUnsignedInt(buf.getShort(0x38))); // .text, .rodata, .limine_requests

        // Verify .rodata contains the emitted string with CRLF + NUL
        long rodataFileOff = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x08);
        long rodataSize = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x20);
        String rodataText = new String(elf, (int) rodataFileOff, (int) rodataSize, StandardCharsets.UTF_8);
        assertTrue(rodataText.startsWith("Hello from JavaOS!\r\n\0"));

        // Verify .limine_requests contains Limine start marker and base revision 3
        long limineOff = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + 2 * ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x08);
        assertEquals(0xf6b8f4b39de7d1aeL, buf.getLong((int) limineOff));
        assertEquals(JAotCompiler.LIMINE_BASE_REVISION, buf.getLong((int) limineOff + 6 * Long.BYTES));
    }

    @Test
    void rejectsUnsupportedBytecodeLoudly() throws IOException {
        writeSource("org/javaos/kernel/UnsupportedKernel.java", """
                package org.javaos.kernel;
                public final class UnsupportedKernel {
                    public static void _start() {
                        int x = 1;
                        int y = x + 2;
                        if (y > 0) {
                            return;
                        }
                    }
                }
                """);

        Path outDir = compileWithJavac(List.of(tempDir.resolve("org/javaos/kernel/UnsupportedKernel.java")));
        byte[] classBytes = Files.readAllBytes(outDir.resolve("org/javaos/kernel/UnsupportedKernel.class"));
        ClassFile cf = ClassFileParser.parse(classBytes);

        assertThrows(AotCompilationException.class, () -> new JAotCompiler().compileKernel(cf, "_start"));
    }

    private void writeSource(String relPath, String content) throws IOException {
        Path file = tempDir.resolve(relPath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private Path compileWithJavac(List<Path> sources) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Path outDir = tempDir.resolve("classes");
        Files.createDirectories(outDir);
        List<String> args = new java.util.ArrayList<>();
        args.add("--release");
        args.add("21");
        args.add("-d");
        args.add(outDir.toString());
        for (Path s : sources) {
            args.add(s.toString());
        }
        int exit = compiler.run(null, null, null, args.toArray(String[]::new));
        assertEquals(0, exit, "javac failed on test fixture");
        return outDir;
    }
}
