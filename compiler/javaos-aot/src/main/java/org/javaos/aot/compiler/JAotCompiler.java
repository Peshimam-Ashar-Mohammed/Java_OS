package org.javaos.aot.compiler;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.javaos.aot.bytecode.ClassFile;
import org.javaos.aot.bytecode.ClassFile.MemberRef;
import org.javaos.aot.bytecode.ClassFile.MethodInfo;
import org.javaos.aot.bytecode.Opcodes;
import org.javaos.aot.compiler.KernelRuntimeEmitter.Rel32Patch;
import org.javaos.elf.builder.Elf64ImageBuilder;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.SectionFlags;
import org.javaos.elf.format.SectionType;

/**
 * Ahead-of-time compiler translating a freestanding Java 21 bytecode subset into
 * a Limine-compatible higher-half x86_64 ELF64 kernel binary.
 *
 * <p>Supported bytecode subset (Phase 5):</p>
 * <ul>
 *   <li>Local variables &amp; stack: {@code iload*}, {@code istore*}, {@code iinc}, {@code pop}, {@code dup}, {@code swap}.</li>
 *   <li>Constants: {@code iconst_m1..5}, {@code bipush}, {@code sipush}, {@code ldc}/{@code ldc_w} ({@code int}/{@code String}).</li>
 *   <li>Integer ALU &amp; bitwise: {@code iadd}, {@code isub}, {@code imul}, {@code idiv}, {@code irem}, {@code ineg},
 *       {@code iand}, {@code ior}, {@code ixor}, {@code ishl}, {@code ishr}, {@code iushr}.</li>
 *   <li>Control flow &amp; loops: {@code goto}, {@code ifeq..ifle}, {@code if_icmpeq..if_icmple}.</li>
 *   <li>Methods: static calls to sibling methods inside the compiled class (up to 6 {@code int} parameters,
 *       returning {@code void} or {@code int}) plus JavaOS kernel intrinsics ({@code Cpu}, {@code PortIo},
 *       {@code Serial}, {@code LimineBoot}).</li>
 * </ul>
 * <p>Any unsupported opcode or call fails loudly with {@link AotCompilationException}.</p>
 */
public final class JAotCompiler {

    public static final long KERNEL_TEXT_VADDR = 0xFFFF_FFFF_8000_0000L;
    public static final long KERNEL_RODATA_VADDR = 0xFFFF_FFFF_8000_1000L;
    public static final long KERNEL_LIMINE_VADDR = 0xFFFF_FFFF_8000_2000L;
    public static final long KERNEL_DATA_VADDR = 0xFFFF_FFFF_8000_3000L;

    public static final long LIMINE_BASE_REVISION = 3L;

    /**
     * Compiles {@code entryMethodName()V} and all other static methods in {@code classFile}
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
        Map<String, Long> stringPool = new LinkedHashMap<>();
        List<Rel32Patch> patches = new ArrayList<>();
        List<NamedCallFixup> namedCallFixups = new ArrayList<>();
        Map<String, Integer> routineOffsets = new HashMap<>();

        // Always start .text with jump to entry method so helper layout stays flexible
        int entryJumpPatch = emitter.jmpRel32(0);

        // Emit runtime support routines right after the entry jump
        int writeByteOff = emitter.position();
        emitter.emitCom1WriteByteRoutine();
        routineOffsets.put("writeByte", writeByteOff);

        int writeStringOff = emitter.position();
        emitter.emitCom1WriteStringRoutine();
        routineOffsets.put("writeString", writeStringOff);

        int writeHex64Off = emitter.position();
        emitter.emitCom1WriteHex64(writeByteOff);
        routineOffsets.put("writeHex64", writeHex64Off);

        int writeHex32Off = emitter.position();
        emitter.emitCom1WriteHex32(writeByteOff);
        routineOffsets.put("writeHex32", writeHex32Off);

        int writeUInt64DecOff = emitter.position();
        emitter.emitCom1WriteUInt64Dec(writeByteOff);
        routineOffsets.put("writeUInt64Dec", writeUInt64DecOff);

        int writeInt32DecOff = emitter.position();
        emitter.emitCom1WriteInt32DecExact(writeByteOff, writeUInt64DecOff);
        routineOffsets.put("writeInt32Dec", writeInt32DecOff);

        int writeGateOff = emitter.position();
        KernelRuntimeEmitter.emitWriteIdtGateHelper(emitter);

        long crlfAddr = internString(rodata, stringPool, "\r\n");
        long bpMsgAddr = internString(rodata, stringPool, "[IDT] Caught #BP (vector 3) at RIP=");
        long fatalMsgAddr = internString(rodata, stringPool, "[PANIC] Fatal CPU exception! top=");
        long cr2MsgAddr = internString(rodata, stringPool, " CR2=");
        long cr3LabelAddr = internString(rodata, stringPool, "[VMM] Active CR3 (PML4 phys) = ");
        long hhdmLabelAddr = internString(rodata, stringPool, "[BOOT] Limine HHDM offset    = ");
        long memEntriesLabelAddr = internString(rodata, stringPool, "[PMM] Limine memmap entries  = ");
        long memUsableLabelAddr = internString(rodata, stringPool, "[PMM] Total usable memory    = ");
        long mibSuffixAddr = internString(rodata, stringPool, " MiB\r\n");

        int bpHandlerOff = emitter.position();
        KernelRuntimeEmitter.emitBreakpointHandler(emitter, bpMsgAddr, crlfAddr, writeStringOff, writeHex64Off);

        int fatalHandlerOff = emitter.position();
        KernelRuntimeEmitter.emitFatalExceptionHandler(
                emitter, fatalMsgAddr, cr2MsgAddr, crlfAddr, writeStringOff, writeHex64Off);

        int defaultHandlerOff = emitter.position();
        emitter.iretq();

        int loadGdtOff = emitter.position();
        emitter.emitLoadGdtRoutineExact(KERNEL_DATA_VADDR + KernelRuntimeEmitter.GDTR_OFFSET);
        routineOffsets.put("loadGdt", loadGdtOff);

        int loadIdtOff = emitter.position();
        KernelRuntimeEmitter.emitLoadIdtRoutine(
                emitter,
                KERNEL_DATA_VADDR,
                KERNEL_TEXT_VADDR + bpHandlerOff,
                KERNEL_TEXT_VADDR + fatalHandlerOff,
                KERNEL_TEXT_VADDR + defaultHandlerOff,
                writeGateOff);
        routineOffsets.put("loadIdt", loadIdtOff);

        int printLimineOff = emitter.position();
        KernelRuntimeEmitter.emitPrintLimineInfoRoutine(
                emitter,
                KERNEL_LIMINE_VADDR,
                hhdmLabelAddr,
                cr3LabelAddr,
                memEntriesLabelAddr,
                memUsableLabelAddr,
                mibSuffixAddr,
                crlfAddr,
                writeStringOff,
                writeHex64Off,
                writeUInt64DecOff,
                patches);
        routineOffsets.put("printLimineInfo", printLimineOff);

        // Compile entry method and all static helper methods in the classfile (skip <clinit>/<init>)
        Map<String, Integer> methodOffsets = new HashMap<>();
        int entryOffset = emitter.position();
        patches.add(new Rel32Patch(entryJumpPatch, entryOffset));

        compileMethod(classFile, entry, true, emitter, rodata, stringPool, routineOffsets,
                crlfAddr, patches, namedCallFixups, methodOffsets);

        for (MethodInfo method : classFile.methods()) {
            if (!method.isStatic() || method.name().equals("<clinit>")) {
                continue;
            }
            if (method.name().equals(entry.name()) && method.descriptor().equals(entry.descriptor())) {
                continue;
            }
            compileMethod(classFile, method, false, emitter, rodata, stringPool, routineOffsets,
                    crlfAddr, patches, namedCallFixups, methodOffsets);
        }

        byte[] textBytes = emitter.toByteArray();

        // Patch internal relative jumps
        for (Rel32Patch patch : patches) {
            int nextRip = patch.dispOffset() + 4;
            X86Emitter.patchInt32LE(textBytes, patch.dispOffset(), patch.targetOffset() - nextRip);
        }

        // Patch static Java method calls
        for (NamedCallFixup fixup : namedCallFixups) {
            Integer target = methodOffsets.get(fixup.key());
            if (target == null) {
                throw new AotCompilationException("Unresolved static method call: " + fixup.key());
            }
            int nextRip = fixup.dispOffset() + 4;
            X86Emitter.patchInt32LE(textBytes, fixup.dispOffset(), target - nextRip);
        }

        byte[] rodataBytes = rodata.size() == 0 ? new byte[]{0} : rodata.toByteArray();
        byte[] limineBytes = LimineProtocol.buildMinimalRequestsSection(LIMINE_BASE_REVISION);
        byte[] dataBytes = KernelRuntimeEmitter.buildInitialDataSection(KERNEL_DATA_VADDR);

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
                .addSegment(
                        ".data",
                        KERNEL_DATA_VADDR,
                        dataBytes,
                        dataBytes.length,
                        ProgramHeaderFlags.combine(ProgramHeaderFlags.READ, ProgramHeaderFlags.WRITE),
                        SectionFlags.combine(SectionFlags.ALLOC, SectionFlags.WRITE),
                        SectionType.PROGBITS,
                        ElfConstants.PAGE_SIZE)
                .build();
    }

    private void compileMethod(
            ClassFile classFile,
            MethodInfo method,
            boolean isEntry,
            X86Emitter emitter,
            ByteArrayOutputStream rodata,
            Map<String, Long> stringPool,
            Map<String, Integer> routineOffsets,
            long crlfAddr,
            List<Rel32Patch> patches,
            List<NamedCallFixup> namedCallFixups,
            Map<String, Integer> methodOffsets) {

        String methodKey = classFile.thisClassName() + "." + method.name() + method.descriptor();
        int methodStart = emitter.position();
        methodOffsets.put(methodKey, methodStart);

        int paramCount = countIntParams(method.descriptor());
        if (paramCount > 6) {
            throw new AotCompilationException("Method exceeds max 6 int parameters: " + methodKey);
        }

        // Prologue: 16-byte aligned local frame (8 bytes per local slot)
        int localsBytes = Math.max(0, method.maxLocals()) * 8;
        int frameSize = (localsBytes + 15) & ~15;
        emitter.pushRbp();
        emitter.movRbpRsp();
        if (frameSize > 0) {
            emitter.subRspImm32(frameSize);
        }

        // Move incoming register args into local slots 0..paramCount-1
        for (int i = 0; i < paramCount; i++) {
            emitter.storeArgToLocal(i, localOffset(i));
        }

        byte[] code = method.codeBytes();
        Map<Integer, Integer> bcToNative = new HashMap<>();
        List<BranchFixup> branchFixups = new ArrayList<>();

        int pc = 0;
        while (pc < code.length) {
            int instrPc = pc;
            bcToNative.put(instrPc, emitter.position());
            int opcode = Byte.toUnsignedInt(code[pc++]);

            switch (opcode) {
                case Opcodes.NOP -> { /* no-op */ }
                case Opcodes.ICONST_M1 -> pushInt(emitter, -1);
                case Opcodes.ICONST_0 -> pushInt(emitter, 0);
                case Opcodes.ICONST_1 -> pushInt(emitter, 1);
                case Opcodes.ICONST_2 -> pushInt(emitter, 2);
                case Opcodes.ICONST_3 -> pushInt(emitter, 3);
                case Opcodes.ICONST_4 -> pushInt(emitter, 4);
                case Opcodes.ICONST_5 -> pushInt(emitter, 5);
                case Opcodes.BIPUSH -> {
                    requireBytes(code, pc, 1, opcode);
                    pushInt(emitter, code[pc++]);
                }
                case Opcodes.SIPUSH -> {
                    requireBytes(code, pc, 2, opcode);
                    int val = (short) ((code[pc] << 8) | (code[pc + 1] & 0xFF));
                    pc += 2;
                    pushInt(emitter, val);
                }
                case Opcodes.LDC -> {
                    requireBytes(code, pc, 1, opcode);
                    emitLdc(classFile, Byte.toUnsignedInt(code[pc++]), emitter, rodata, stringPool);
                }
                case Opcodes.LDC_W -> {
                    requireBytes(code, pc, 2, opcode);
                    int idx = readU16(code, pc);
                    pc += 2;
                    emitLdc(classFile, idx, emitter, rodata, stringPool);
                }
                case Opcodes.ILOAD_0 -> emitILoad(emitter, 0);
                case Opcodes.ILOAD_1 -> emitILoad(emitter, 1);
                case Opcodes.ILOAD_2 -> emitILoad(emitter, 2);
                case Opcodes.ILOAD_3 -> emitILoad(emitter, 3);
                case Opcodes.ILOAD -> {
                    requireBytes(code, pc, 1, opcode);
                    emitILoad(emitter, Byte.toUnsignedInt(code[pc++]));
                }
                case Opcodes.ISTORE_0 -> emitIStore(emitter, 0);
                case Opcodes.ISTORE_1 -> emitIStore(emitter, 1);
                case Opcodes.ISTORE_2 -> emitIStore(emitter, 2);
                case Opcodes.ISTORE_3 -> emitIStore(emitter, 3);
                case Opcodes.ISTORE -> {
                    requireBytes(code, pc, 1, opcode);
                    emitIStore(emitter, Byte.toUnsignedInt(code[pc++]));
                }
                case Opcodes.IINC -> {
                    requireBytes(code, pc, 2, opcode);
                    int slot = Byte.toUnsignedInt(code[pc++]);
                    int delta = code[pc++];
                    emitter.addLocalImm32(localOffset(slot), delta);
                }
                case Opcodes.POP -> emitter.popRax();
                case Opcodes.DUP -> {
                    emitter.emitBytes(0x48, 0x8B, 0x04, 0x24); // mov rax, [rsp]
                    emitter.pushRax();
                }
                case Opcodes.SWAP -> {
                    emitter.popRax();
                    emitter.popRcx();
                    emitter.pushRax();
                    emitter.pushRcx();
                }
                case Opcodes.IADD -> emitBinaryOp(emitter, X86Emitter::addEaxEcx);
                case Opcodes.ISUB -> emitBinaryOp(emitter, X86Emitter::subEaxEcx);
                case Opcodes.IMUL -> emitBinaryOp(emitter, X86Emitter::imulEaxEcx);
                case Opcodes.IDIV -> emitBinaryOp(emitter, X86Emitter::idivEaxEcx);
                case Opcodes.IREM -> emitBinaryOp(emitter, X86Emitter::iremEaxEcx);
                case Opcodes.IAND -> emitBinaryOp(emitter, X86Emitter::andEaxEcx);
                case Opcodes.IOR -> emitBinaryOp(emitter, X86Emitter::orEaxEcx);
                case Opcodes.IXOR -> emitBinaryOp(emitter, X86Emitter::xorEaxEcx);
                case Opcodes.ISHL -> emitBinaryOp(emitter, X86Emitter::shlEaxCl);
                case Opcodes.ISHR -> emitBinaryOp(emitter, X86Emitter::sarEaxCl);
                case Opcodes.IUSHR -> emitBinaryOp(emitter, X86Emitter::shrEaxCl);
                case Opcodes.INEG -> {
                    emitter.popRax();
                    emitter.negEax();
                    emitter.pushRax();
                }
                case Opcodes.GOTO -> {
                    requireBytes(code, pc, 2, opcode);
                    int targetBc = instrPc + readS16(code, pc);
                    pc += 2;
                    branchFixups.add(new BranchFixup(emitter.jmpRel32(0), targetBc));
                }
                case Opcodes.IFEQ -> pc = emitIfZero(code, pc, instrPc, 0x84, emitter, branchFixups);
                case Opcodes.IFNE -> pc = emitIfZero(code, pc, instrPc, 0x85, emitter, branchFixups);
                case Opcodes.IFLT -> pc = emitIfZero(code, pc, instrPc, 0x8C, emitter, branchFixups);
                case Opcodes.IFGE -> pc = emitIfZero(code, pc, instrPc, 0x8D, emitter, branchFixups);
                case Opcodes.IFGT -> pc = emitIfZero(code, pc, instrPc, 0x8F, emitter, branchFixups);
                case Opcodes.IFLE -> pc = emitIfZero(code, pc, instrPc, 0x8E, emitter, branchFixups);
                case Opcodes.IF_ICMPEQ -> pc = emitIfCmp(code, pc, instrPc, 0x84, emitter, branchFixups);
                case Opcodes.IF_ICMPNE -> pc = emitIfCmp(code, pc, instrPc, 0x85, emitter, branchFixups);
                case Opcodes.IF_ICMPLT -> pc = emitIfCmp(code, pc, instrPc, 0x8C, emitter, branchFixups);
                case Opcodes.IF_ICMPGE -> pc = emitIfCmp(code, pc, instrPc, 0x8D, emitter, branchFixups);
                case Opcodes.IF_ICMPGT -> pc = emitIfCmp(code, pc, instrPc, 0x8F, emitter, branchFixups);
                case Opcodes.IF_ICMPLE -> pc = emitIfCmp(code, pc, instrPc, 0x8E, emitter, branchFixups);
                case Opcodes.INVOKESTATIC -> {
                    requireBytes(code, pc, 2, opcode);
                    int refIdx = readU16(code, pc);
                    pc += 2;
                    MemberRef ref = classFile.constantPool().resolveMethodRef(refIdx);
                    emitInvokeStatic(classFile, ref, emitter, routineOffsets, crlfAddr, namedCallFixups);
                }
                case Opcodes.IRETURN -> {
                    emitter.popRax();
                    emitter.movRspRbp();
                    emitter.popRbp();
                    emitter.ret();
                }
                case Opcodes.RETURN -> {
                    if (isEntry) {
                        emitter.emitInfiniteHalt();
                    } else {
                        emitter.movRspRbp();
                        emitter.popRbp();
                        emitter.ret();
                    }
                }
                default -> throw new AotCompilationException(
                        String.format("Unsupported JVM opcode 0x%02X at bytecode offset %d in %s.%s",
                                opcode, instrPc, classFile.thisClassName(), method.name()));
            }
        }

        // Resolve intra-method branch fixups
        for (BranchFixup fixup : branchFixups) {
            Integer targetNative = bcToNative.get(fixup.targetBc());
            if (targetNative == null) {
                throw new AotCompilationException(
                        "Invalid branch target bytecode offset " + fixup.targetBc() + " in " + methodKey);
            }
            patches.add(new Rel32Patch(fixup.dispOffset(), targetNative));
        }
    }

    private void emitInvokeStatic(
            ClassFile classFile,
            MemberRef ref,
            X86Emitter emitter,
            Map<String, Integer> routineOffsets,
            long crlfAddr,
            List<NamedCallFixup> namedCallFixups) {

        String key = ref.owner() + "." + ref.name() + ref.descriptor();
        switch (key) {
            case "org/javaos/kernel/io/Serial.init()V" -> emitter.emitCom1Init();
            case "org/javaos/kernel/io/Serial.print(Ljava/lang/String;)V" -> {
                emitter.popRsi();
                emitter.callRel32(routineOffsets.get("writeString") - (emitter.position() + 5));
            }
            case "org/javaos/kernel/io/Serial.println(Ljava/lang/String;)V" -> {
                emitter.popRsi();
                emitter.callRel32(routineOffsets.get("writeString") - (emitter.position() + 5));
                emitter.movRsiImm64(crlfAddr);
                emitter.callRel32(routineOffsets.get("writeString") - (emitter.position() + 5));
            }
            case "org/javaos/kernel/io/Serial.printInt(I)V" -> {
                emitter.popRax();
                emitter.callRel32(routineOffsets.get("writeInt32Dec") - (emitter.position() + 5));
            }
            case "org/javaos/kernel/io/Serial.printHex32(I)V" -> {
                emitter.popRax();
                emitter.callRel32(routineOffsets.get("writeHex32") - (emitter.position() + 5));
            }
            case "org/javaos/kernel/io/PortIo.outByte(II)V" -> {
                emitter.popRcx(); // value
                emitter.popRdx(); // port
                emitter.emitBytes(0x88, 0xC8); // mov al, cl
                emitter.outDxAl();
            }
            case "org/javaos/kernel/cpu/Cpu.cli()V" -> emitter.cli();
            case "org/javaos/kernel/cpu/Cpu.sti()V" -> emitter.sti();
            case "org/javaos/kernel/cpu/Cpu.halt()V" -> emitter.emitInfiniteHalt();
            case "org/javaos/kernel/cpu/Cpu.loadGdt()V" ->
                    emitter.callRel32(routineOffsets.get("loadGdt") - (emitter.position() + 5));
            case "org/javaos/kernel/cpu/Cpu.loadIdt()V" ->
                    emitter.callRel32(routineOffsets.get("loadIdt") - (emitter.position() + 5));
            case "org/javaos/kernel/cpu/Cpu.triggerBreakpoint()V" -> emitter.int3();
            case "org/javaos/kernel/boot/LimineBoot.printInfo()V" ->
                    emitter.callRel32(routineOffsets.get("printLimineInfo") - (emitter.position() + 5));
            default -> {
                // Real static Java method call inside the same classfile (int args, void or int return)
                if (!ref.owner().equals(classFile.thisClassName())) {
                    throw new AotCompilationException("Unsupported invokestatic target: " + key);
                }
                int argCount = countIntParams(ref.descriptor());
                if (argCount > 6) {
                    throw new AotCompilationException("Call exceeds max 6 int args: " + key);
                }
                for (int i = argCount - 1; i >= 0; i--) {
                    emitter.popRax();
                    emitter.movArgFromEax(i);
                }
                int dispPos = emitter.callRel32(0);
                namedCallFixups.add(new NamedCallFixup(dispPos, key));
                if (ref.descriptor().endsWith(")I")) {
                    emitter.pushRax();
                } else if (!ref.descriptor().endsWith(")V")) {
                    throw new AotCompilationException("Unsupported return type in call: " + key);
                }
            }
        }
    }

    private static void emitLdc(
            ClassFile cf,
            int index,
            X86Emitter emitter,
            ByteArrayOutputStream rodata,
            Map<String, Long> stringPool) {
        ClassFile.Entry entry = cf.constantPool().getEntry(index);
        if (entry instanceof ClassFile.StringRef) {
            long addr = internString(rodata, stringPool, cf.constantPool().getString(index));
            emitter.movRaxImm64(addr);
            emitter.pushRax();
        } else if (entry instanceof ClassFile.IntegerEntry) {
            pushInt(emitter, cf.constantPool().getInteger(index));
        } else {
            throw new AotCompilationException("Unsupported ldc constant pool entry at #" + index + ": " + entry);
        }
    }

    private static void pushInt(X86Emitter emitter, int value) {
        emitter.movEaxImm32(value);
        emitter.pushRax();
    }

    private static void emitILoad(X86Emitter emitter, int slot) {
        emitter.loadLocalEax(localOffset(slot));
        emitter.pushRax();
    }

    private static void emitIStore(X86Emitter emitter, int slot) {
        emitter.popRax();
        emitter.storeLocalEax(localOffset(slot));
    }

    private static void emitBinaryOp(X86Emitter emitter, java.util.function.Consumer<X86Emitter> op) {
        emitter.popRcx(); // right operand
        emitter.popRax(); // left operand
        op.accept(emitter);
        emitter.pushRax();
    }

    private static int emitIfZero(
            byte[] code, int pc, int instrPc, int condOp2, X86Emitter emitter, List<BranchFixup> fixups) {
        requireBytes(code, pc, 2, condOp2);
        int targetBc = instrPc + readS16(code, pc);
        emitter.popRax();
        emitter.testEaxEax();
        fixups.add(new BranchFixup(emitter.jccRel32(condOp2, 0), targetBc));
        return pc + 2;
    }

    private static int emitIfCmp(
            byte[] code, int pc, int instrPc, int condOp2, X86Emitter emitter, List<BranchFixup> fixups) {
        requireBytes(code, pc, 2, condOp2);
        int targetBc = instrPc + readS16(code, pc);
        emitter.popRcx(); // right
        emitter.popRax(); // left
        emitter.cmpEaxEcx();
        fixups.add(new BranchFixup(emitter.jccRel32(condOp2, 0), targetBc));
        return pc + 2;
    }

    private static int localOffset(int slot) {
        return -(slot + 1) * 8;
    }

    private static int countIntParams(String descriptor) {
        int end = descriptor.indexOf(')');
        if (!descriptor.startsWith("(") || end < 0) {
            throw new AotCompilationException("Invalid method descriptor: " + descriptor);
        }
        String params = descriptor.substring(1, end);
        for (int i = 0; i < params.length(); i++) {
            char c = params.charAt(i);
            if (c != 'I' && c != 'Z' && c != 'B' && c != 'S' && c != 'C') {
                throw new AotCompilationException(
                        "Unsupported parameter type '" + c + "' in descriptor " + descriptor);
            }
        }
        return params.length();
    }

    private static long internString(ByteArrayOutputStream rodata, Map<String, Long> pool, String text) {
        Long existing = pool.get(text);
        if (existing != null) {
            return existing;
        }
        long addr = KernelRuntimeEmitter.addString(rodata, KERNEL_RODATA_VADDR, text);
        pool.put(text, addr);
        return addr;
    }

    private static int readU16(byte[] code, int offset) {
        return ((code[offset] & 0xFF) << 8) | (code[offset + 1] & 0xFF);
    }

    private static int readS16(byte[] code, int offset) {
        return (short) readU16(code, offset);
    }

    private static void requireBytes(byte[] code, int pc, int needed, int opcode) {
        if (pc + needed > code.length) {
            throw new AotCompilationException(
                    String.format("Truncated operands for opcode 0x%02X at offset %d", opcode, pc - 1));
        }
    }

    private record BranchFixup(int dispOffset, int targetBc) {
    }

    private record NamedCallFixup(int dispOffset, String key) {
    }
}
