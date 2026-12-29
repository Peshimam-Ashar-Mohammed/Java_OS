package org.javaos.aot.compiler;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.javaos.aot.bytecode.ClassFile;
import org.javaos.aot.bytecode.ClassFile.MemberRef;
import org.javaos.aot.bytecode.ClassFile.MethodInfo;
import org.javaos.aot.bytecode.Opcodes;
import org.javaos.elf.builder.Elf64ImageBuilder;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.SectionFlags;
import org.javaos.elf.format.SectionType;

/**
 * Ahead-of-time compiler translating a strictly defined freestanding Java bytecode subset
 * into a Limine-compatible higher-half x86_64 ELF64 kernel binary.
 *
 * <p>Initial supported subset (Phase 3 bootstrap):</p>
 * <ul>
 *   <li>Static void entry method (no parameters).</li>
 *   <li>{@code nop}, {@code iconst_m1..5}, {@code bipush}, {@code sipush}, {@code ldc} (String/Integer), {@code return}.</li>
 *   <li>{@code invokestatic} targeting JavaOS freestanding intrinsics:
 *     <ul>
 *       <li>{@code org/javaos/kernel/io/Serial.init()V}</li>
 *       <li>{@code org/javaos/kernel/io/Serial.print(Ljava/lang/String;)V}</li>
 *       <li>{@code org/javaos/kernel/io/Serial.println(Ljava/lang/String;)V}</li>
 *       <li>{@code org/javaos/kernel/io/PortIo.outByte(II)V} (constant args)</li>
 *       <li>{@code org/javaos/kernel/cpu/Cpu.cli()V}</li>
 *       <li>{@code org/javaos/kernel/cpu/Cpu.sti()V}</li>
 *       <li>{@code org/javaos/kernel/cpu/Cpu.halt()V}</li>
 *     </ul>
 *   </li>
 * </ul>
 * <p>Any unsupported opcode or method call fails loudly with {@link AotCompilationException}.</p>
 */
public final class JAotCompiler {

    public static final long KERNEL_TEXT_VADDR = 0xFFFF_FFFF_8000_0000L;
    public static final long KERNEL_RODATA_VADDR = 0xFFFF_FFFF_8000_1000L;
    public static final long KERNEL_LIMINE_VADDR = 0xFFFF_FFFF_8000_2000L;

    public static final long LIMINE_BASE_REVISION = 3L;

    /**
     * Compiles the specified {@code static void ()V} entry method from {@code classFile}
     * into a validated higher-half x86_64 ELF64 kernel image.
     */
    public byte[] compileKernel(ClassFile classFile, String entryMethodName) {
        Objects.requireNonNull(classFile, "classFile must not be null");
        Objects.requireNonNull(entryMethodName, "entryMethodName must not be null");

        MethodInfo entry = classFile.findMethod(entryMethodName, "()V")
                .orElseThrow(() -> new AotCompilationException(
                        "Entry method " + classFile.thisClassName() + "." + entryMethodName + "()V not found"));
        if (!entry.isStatic()) {
            throw new AotCompilationException(
                    "Entry method " + classFile.thisClassName() + "." + entryMethodName + " must be static");
        }

        X86Emitter emitter = new X86Emitter();
        ByteArrayOutputStream rodata = new ByteArrayOutputStream();
        List<CallFixup> printCallFixups = new ArrayList<>();
        List<Object> evalStack = new ArrayList<>();

        byte[] code = entry.codeBytes();
        int pc = 0;
        boolean emittedPrintHelperCall = false;

        while (pc < code.length) {
            int opcode = Byte.toUnsignedInt(code[pc++]);
            switch (opcode) {
                case Opcodes.NOP -> { /* nothing */ }
                case Opcodes.ICONST_M1 -> evalStack.add(-1);
                case Opcodes.ICONST_0 -> evalStack.add(0);
                case Opcodes.ICONST_1 -> evalStack.add(1);
                case Opcodes.ICONST_2 -> evalStack.add(2);
                case Opcodes.ICONST_3 -> evalStack.add(3);
                case Opcodes.ICONST_4 -> evalStack.add(4);
                case Opcodes.ICONST_5 -> evalStack.add(5);
                case Opcodes.BIPUSH -> {
                    requireBytes(code, pc, 1, opcode);
                    evalStack.add((int) code[pc++]);
                }
                case Opcodes.SIPUSH -> {
                    requireBytes(code, pc, 2, opcode);
                    int val = (short) ((code[pc] << 8) | (code[pc + 1] & 0xFF));
                    pc += 2;
                    evalStack.add(val);
                }
                case Opcodes.LDC -> {
                    requireBytes(code, pc, 1, opcode);
                    int idx = Byte.toUnsignedInt(code[pc++]);
                    evalStack.add(readLdcConstant(classFile, idx));
                }
                case Opcodes.LDC_W -> {
                    requireBytes(code, pc, 2, opcode);
                    int idx = ((code[pc] & 0xFF) << 8) | (code[pc + 1] & 0xFF);
                    pc += 2;
                    evalStack.add(readLdcConstant(classFile, idx));
                }
                case Opcodes.INVOKESTATIC -> {
                    requireBytes(code, pc, 2, opcode);
                    int refIdx = ((code[pc] & 0xFF) << 8) | (code[pc + 1] & 0xFF);
                    pc += 2;
                    MemberRef ref = classFile.constantPool().resolveMethodRef(refIdx);
                    boolean usedPrint = emitIntrinsic(ref, evalStack, emitter, rodata, printCallFixups);
                    if (usedPrint) {
                        emittedPrintHelperCall = true;
                    }
                }
                case Opcodes.RETURN -> {
                    // Always end entry with safe halt so CPU never runs off the end of .text
                    emitter.emitInfiniteHalt();
                }
                default -> throw new AotCompilationException(
                        String.format("Unsupported JVM opcode 0x%02X at bytecode offset %d in %s.%s",
                                opcode, pc - 1, classFile.thisClassName(), entry.name()));
            }
        }

        if (!evalStack.isEmpty()) {
            throw new AotCompilationException(
                    "Non-empty evaluation stack at end of method " + entry.name() + ": " + evalStack);
        }

        int printRoutineOffset = emitter.position();
        if (emittedPrintHelperCall) {
            emitter.emitCom1WriteStringRoutine();
        }

        byte[] textBytes = emitter.toByteArray();
        for (CallFixup fixup : printCallFixups) {
            int nextRipOffset = fixup.dispOffset() + 4;
            int rel = printRoutineOffset - nextRipOffset;
            X86Emitter.patchInt32LE(textBytes, fixup.dispOffset(), rel);
        }

        byte[] rodataBytes = rodata.size() == 0 ? new byte[]{0} : rodata.toByteArray();
        byte[] limineBytes = LimineProtocol.buildMinimalRequestsSection(LIMINE_BASE_REVISION);

        return new Elf64ImageBuilder()
                .entryPoint(KERNEL_TEXT_VADDR)
                .addSegment(
                        ".text",
                        KERNEL_TEXT_VADDR,
                        textBytes,
                        textBytes.length,
                        ProgramHeaderFlags.combine(ProgramHeaderFlags.READ, ProgramHeaderFlags.EXECUTE),
                        SectionFlags.combine(SectionFlags.ALLOC, SectionFlags.EXEC_INSTR),
                        SectionType.PROGBITS,
                        ElfConstants.PAGE_SIZE)
                .addSegment(
                        ".rodata",
                        KERNEL_RODATA_VADDR,
                        rodataBytes,
                        rodataBytes.length,
                        ProgramHeaderFlags.READ,
                        SectionFlags.ALLOC,
                        SectionType.PROGBITS,
                        ElfConstants.PAGE_SIZE)
                .addSegment(
                        ".limine_requests",
                        KERNEL_LIMINE_VADDR,
                        limineBytes,
                        limineBytes.length,
                        ProgramHeaderFlags.combine(ProgramHeaderFlags.READ, ProgramHeaderFlags.WRITE),
                        SectionFlags.combine(SectionFlags.ALLOC, SectionFlags.WRITE),
                        SectionType.PROGBITS,
                        ElfConstants.PAGE_SIZE)
                .build();
    }

    private boolean emitIntrinsic(
            MemberRef ref,
            List<Object> stack,
            X86Emitter emitter,
            ByteArrayOutputStream rodata,
            List<CallFixup> printCallFixups) {
        String key = ref.owner() + "." + ref.name() + ref.descriptor();
        return switch (key) {
            case "org/javaos/kernel/io/Serial.init()V" -> {
                emitter.emitCom1Init();
                yield false;
            }
            case "org/javaos/kernel/io/Serial.print(Ljava/lang/String;)V" -> {
                String str = popString(stack, key);
                emitSerialStringCall(str, emitter, rodata, printCallFixups);
                yield true;
            }
            case "org/javaos/kernel/io/Serial.println(Ljava/lang/String;)V" -> {
                String str = popString(stack, key);
                emitSerialStringCall(str + "\r\n", emitter, rodata, printCallFixups);
                yield true;
            }
            case "org/javaos/kernel/io/PortIo.outByte(II)V" -> {
                int value = popInt(stack, key);
                int port = popInt(stack, key);
                emitter.emitPortOutByte(port, value);
                yield false;
            }
            case "org/javaos/kernel/cpu/Cpu.cli()V" -> {
                emitter.cli();
                yield false;
            }
            case "org/javaos/kernel/cpu/Cpu.sti()V" -> {
                emitter.sti();
                yield false;
            }
            case "org/javaos/kernel/cpu/Cpu.halt()V" -> {
                emitter.emitInfiniteHalt();
                yield false;
            }
            default -> throw new AotCompilationException("Unsupported invokestatic target: " + key);
        };
    }

    private void emitSerialStringCall(
            String text,
            X86Emitter emitter,
            ByteArrayOutputStream rodata,
            List<CallFixup> printCallFixups) {
        long stringVaddr = KERNEL_RODATA_VADDR + rodata.size();
        byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
        rodata.write(encoded, 0, encoded.length);
        rodata.write(0); // NUL terminator

        emitter.movRsiImm64(stringVaddr);
        int patchPos = emitter.callRel32(0);
        printCallFixups.add(new CallFixup(patchPos));
    }

    private static Object readLdcConstant(ClassFile cf, int index) {
        ClassFile.Entry entry = cf.constantPool().getEntry(index);
        if (entry instanceof ClassFile.StringRef) {
            return cf.constantPool().getString(index);
        }
        if (entry instanceof ClassFile.IntegerEntry) {
            return cf.constantPool().getInteger(index);
        }
        throw new AotCompilationException("Unsupported ldc constant pool entry at #" + index + ": " + entry);
    }

    private static String popString(List<Object> stack, String intrinsic) {
        if (stack.isEmpty() || !(stack.get(stack.size() - 1) instanceof String s)) {
            throw new AotCompilationException("Expected String argument on stack for " + intrinsic);
        }
        stack.remove(stack.size() - 1);
        return s;
    }

    private static int popInt(List<Object> stack, String intrinsic) {
        if (stack.isEmpty() || !(stack.get(stack.size() - 1) instanceof Integer i)) {
            throw new AotCompilationException("Expected int argument on stack for " + intrinsic);
        }
        stack.remove(stack.size() - 1);
        return i;
    }

    private static void requireBytes(byte[] code, int pc, int needed, int opcode) {
        if (pc + needed > code.length) {
            throw new AotCompilationException(
                    String.format("Truncated operands for opcode 0x%02X at offset %d", opcode, pc - 1));
        }
    }

    private record CallFixup(int dispOffset) {
    }
}
