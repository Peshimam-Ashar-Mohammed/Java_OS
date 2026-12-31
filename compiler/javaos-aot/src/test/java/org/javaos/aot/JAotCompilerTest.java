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
import java.util.ArrayList;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.javaos.aot.bytecode.ClassFile;
import org.javaos.aot.bytecode.ClassFileParser;
import org.javaos.aot.compiler.AotCompilationException;
import org.javaos.aot.compiler.JAotCompiler;
import org.javaos.aot.compiler.KernelRuntimeEmitter;
import org.javaos.aot.compiler.LimineProtocol;
import org.javaos.aot.compiler.X86Emitter;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.io.Elf64Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JAotCompilerTest {

    @TempDir
    Path tempDir;

    @Test
    void compilesRealJavacKernelWithLongOpsMemoryAndBssToValidatedElf64() throws IOException {
        writeSource("org/javaos/kernel/cpu/Cpu.java", """
                package org.javaos.kernel.cpu;
                public final class Cpu {
                    public static void cli() {}
                    public static void loadGdt() {}
                    public static void loadIdt() {}
                    public static void triggerBreakpoint() {}
                    public static int readTaskRegister() { return 0; }
                    public static long readCr3() { return 0; }
                    public static void invlpg(long a) {}
                    public static long readTssIst1() { return 0; }
                    public static void halt() {}
                }
                """);
        writeSource("org/javaos/kernel/io/Serial.java", """
                package org.javaos.kernel.io;
                public final class Serial {
                    public static void init() {}
                    public static void println(String s) {}
                    public static void printHex64(long v) {}
                }
                """);
        writeSource("org/javaos/kernel/mem/UnsafeMemory.java", """
                package org.javaos.kernel.mem;
                public final class UnsafeMemory {
                    public static long readLong(long addr) { return 0; }
                    public static void writeLong(long addr, long val) {}
                    public static long bssBase() { return 0; }
                }
                """);
        writeSource("org/javaos/kernel/SampleKernel.java", """
                package org.javaos.kernel;
                import org.javaos.kernel.cpu.Cpu;
                import org.javaos.kernel.io.Serial;
                import org.javaos.kernel.mem.UnsafeMemory;
                public final class SampleKernel {
                    public static void _start() {
                        Cpu.cli();
                        Serial.init();
                        Cpu.loadGdt();
                        Cpu.loadIdt();
                        long r = calc(0x1000_0000L, 0x20L);
                        UnsafeMemory.writeLong(UnsafeMemory.bssBase(), r);
                        if (UnsafeMemory.readLong(UnsafeMemory.bssBase()) == r) {
                            Serial.printHex64(r);
                        }
                        Serial.println("Hello Phase 6!");
                        Cpu.halt();
                    }

                    public static long calc(long a, long b) {
                        return ((a << 4) | b) - 0x10L;
                    }
                }
                """);

        Path outDir = compileWithJavac(List.of(
                tempDir.resolve("org/javaos/kernel/cpu/Cpu.java"),
                tempDir.resolve("org/javaos/kernel/io/Serial.java"),
                tempDir.resolve("org/javaos/kernel/mem/UnsafeMemory.java"),
                tempDir.resolve("org/javaos/kernel/SampleKernel.java")));

        byte[] classBytes = Files.readAllBytes(outDir.resolve("org/javaos/kernel/SampleKernel.class"));
        ClassFile cf = ClassFileParser.parse(classBytes);
        assertEquals(65, cf.majorVersion());

        byte[] elf = new JAotCompiler().compileKernel(cf, "_start");
        assertDoesNotThrow(() -> Elf64Validator.validate(elf));

        ByteBuffer buf = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(JAotCompiler.KERNEL_TEXT_VADDR, buf.getLong(0x18));
        assertEquals(5, Short.toUnsignedInt(buf.getShort(0x38))); // .text, .rodata, .limine_requests, .data, .bss

        // Verify .rodata contains emitted string
        long rodataFileOff = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x08);
        long rodataSize = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x20);
        String rodataText = new String(elf, (int) rodataFileOff, (int) rodataSize, StandardCharsets.UTF_8);
        assertTrue(rodataText.contains("Hello Phase 6!\0"));

        // Verify .limine_requests markers & base revision
        long limineOff = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + 2 * ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x08);
        assertEquals(JAotCompiler.LIMINE_BASE_REVISION,
                buf.getLong((int) limineOff + LimineProtocol.BASE_REVISION_VALUE_OFFSET));
        assertEquals(LimineProtocol.SECTION_SIZE, LimineProtocol.buildMinimalRequestsSection(
                JAotCompiler.LIMINE_BASE_REVISION).length);
        ByteBuffer requests = ByteBuffer.wrap(
                LimineProtocol.buildMinimalRequestsSection(JAotCompiler.LIMINE_BASE_REVISION))
                .order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x9d5827dcd881dd75L, requests.getLong(0xD8));
        assertEquals(0xa3148604f6fab11bL, requests.getLong(0xE0));
        assertEquals(0L, requests.getLong(LimineProtocol.FRAMEBUFFER_RESPONSE_PTR_OFFSET));

        // Verify .data contains TSS descriptor (type 0x89) and IST1 = DF_IST1_STACK_TOP
        long dataOff = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + 3 * ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x08);
        long tssLow = buf.getLong((int) dataOff + 0x28);
        assertEquals(0x89L, (tssLow >>> 40) & 0xFFL);
        assertEquals(JAotCompiler.DF_IST1_STACK_TOP,
                buf.getLong((int) dataOff + KernelRuntimeEmitter.TSS_OFFSET + KernelRuntimeEmitter.TSS_IST1_OFFSET));

        // Verify .bss NOBITS size (64 KiB, 0 file bytes)
        long bssFileSz = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + 4 * ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x20);
        long bssMemSz = buf.getLong(ElfConstants.ELF64_HEADER_SIZE + 4 * ElfConstants.ELF64_PROGRAM_HEADER_SIZE + 0x28);
        assertEquals(0L, bssFileSz);
        assertEquals(JAotCompiler.KERNEL_BSS_SIZE, bssMemSz);
    }

    @Test
    void exceptionStubsNormalizeErrorCodeAndNonErrorCodeVectors() {
        X86Emitter emitter = new X86Emitter();
        List<KernelRuntimeEmitter.Rel32Patch> patches = new ArrayList<>();
        int[] offsets = KernelRuntimeEmitter.emitExceptionStubs(emitter, 500, patches);
        byte[] bytes = emitter.toByteArray();

        assertEquals(32, offsets.length);
        // Vector 3 (#BP) pushes synthetic 0 (6A 00), vector 3 (6A 03), jmp rel32 (E9 ..)
        assertEquals(0x6A, Byte.toUnsignedInt(bytes[offsets[3]]));
        assertEquals(0x00, Byte.toUnsignedInt(bytes[offsets[3] + 1]));
        assertEquals(0x6A, Byte.toUnsignedInt(bytes[offsets[3] + 2]));
        assertEquals(0x03, Byte.toUnsignedInt(bytes[offsets[3] + 3]));
        assertEquals(0xE9, Byte.toUnsignedInt(bytes[offsets[3] + 4]));

        // Vector 14 (#PF) pushes ONLY vector 14 (6A 0E), jmp rel32 (CPU pushed error code)
        assertEquals(0x6A, Byte.toUnsignedInt(bytes[offsets[14]]));
        assertEquals(14, Byte.toUnsignedInt(bytes[offsets[14] + 1]));
        assertEquals(0xE9, Byte.toUnsignedInt(bytes[offsets[14] + 2]));

        // Vector 8 (#DF) also pushes real error code
        assertEquals(0x6A, Byte.toUnsignedInt(bytes[offsets[8]]));
        assertEquals(8, Byte.toUnsignedInt(bytes[offsets[8] + 1]));
        assertEquals(0xE9, Byte.toUnsignedInt(bytes[offsets[8] + 2]));
    }

    @Test
    void compilesBoundedAotStringLengthAndAsciiCharacterAccess() throws IOException {
        writeSource("org/javaos/kernel/io/Serial.java", """
                package org.javaos.kernel.io;
                public final class Serial {
                    public static void println(String s) {}
                }
                """);
        writeSource("org/javaos/kernel/StringKernel.java", """
                package org.javaos.kernel;
                import org.javaos.kernel.io.Serial;
                public final class StringKernel {
                    public static void _start() {
                        Serial.println("ASCII");
                        int n = measure("AaZ09!");
                        if (n == 6) Serial.println("PASS");
                    }
                    public static int measure(String value) {
                        return value.length() + value.charAt(1);
                    }
                }
                """);

        Path outDir = compileWithJavac(List.of(
                tempDir.resolve("org/javaos/kernel/io/Serial.java"),
                tempDir.resolve("org/javaos/kernel/StringKernel.java")));
        ClassFile entry = ClassFileParser.parse(Files.readAllBytes(
                outDir.resolve("org/javaos/kernel/StringKernel.class")));
        byte[] elf = new JAotCompiler().compileKernel(entry, "_start");
        assertDoesNotThrow(() -> Elf64Validator.validate(elf));
    }

    @Test
    void timerAndSafeIrqStubsEmitGprSaveSwitchAndIretq() {
        X86Emitter emitter = new X86Emitter();
        List<KernelRuntimeEmitter.NamedCallTarget> fixups = new ArrayList<>();
        int timerOff = KernelRuntimeEmitter.emitTimerIrqStub(emitter, fixups, "org/javaos/kernel/task/Scheduler.onTimerTick(J)J");
        int spuriousOff = KernelRuntimeEmitter.emitSafeIrqStub(emitter, fixups, "org/javaos/kernel/interrupt/Interrupts.onSpuriousIrq()V");
        byte[] bytes = emitter.toByteArray();

        assertEquals(0, timerOff);
        assertEquals(2, fixups.size());
        // Starts with push rax (0x50) and ends with iretq (0x48, 0xCF) right before spuriousOff
        assertEquals(0x50, Byte.toUnsignedInt(bytes[timerOff]));
        assertEquals(0x48, Byte.toUnsignedInt(bytes[spuriousOff - 2]));
        assertEquals(0xCF, Byte.toUnsignedInt(bytes[spuriousOff - 1]));
        // Spurious stub also ends with iretq
        assertEquals(0x48, Byte.toUnsignedInt(bytes[bytes.length - 2]));
        assertEquals(0xCF, Byte.toUnsignedInt(bytes[bytes.length - 1]));
    }

    @Test
    void rejectsUnsupportedFloatBytecodeLoudly() throws IOException {
        writeSource("org/javaos/kernel/UnsupportedKernel.java", """
                package org.javaos.kernel;
                public final class UnsupportedKernel {
                    public static void _start() {
                        float a = 1.5f;
                        float b = a + 2.5f;
                        if (b > 0.0f) {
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
        List<String> args = new ArrayList<>();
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
