package org.javaos.aot.compiler;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.javaos.aot.bytecode.ClassFile;
import org.javaos.aot.bytecode.ClassFile.MemberRef;
import org.javaos.aot.bytecode.ClassFile.MethodInfo;
import org.javaos.aot.bytecode.Opcodes;
import org.javaos.aot.compiler.KernelRuntimeEmitter.NamedCallTarget;
import org.javaos.aot.compiler.KernelRuntimeEmitter.Rel32Patch;
import org.javaos.elf.builder.Elf64ImageBuilder;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.SectionFlags;
import org.javaos.elf.format.SectionType;

/**
 * Ahead-of-time compiler translating a freestanding Java 21 bytecode subset (32-bit {@code int},
 * 64-bit {@code long}, control flow, loops, static cross-class calls, and constrained bare-metal
 * intrinsics) into a Limine-compatible higher-half x86_64 ELF64 kernel binary.
 */
public final class JAotCompiler {

    public static final long KERNEL_TEXT_VADDR = 0xFFFF_FFFF_8000_0000L;
    public static final long KERNEL_RODATA_VADDR = 0xFFFF_FFFF_8010_0000L;
    public static final long KERNEL_LIMINE_VADDR = 0xFFFF_FFFF_8020_0000L;
    public static final long KERNEL_DATA_VADDR = 0xFFFF_FFFF_8030_0000L;
    public static final long KERNEL_BSS_VADDR = 0xFFFF_FFFF_8040_0000L;

    /** Dedicated 16 KiB #DF IST1 stack at start of .bss (top is 16-byte aligned). */
    public static final int DF_IST1_STACK_SIZE = 0x4000;
    public static final long DF_IST1_STACK_TOP = KERNEL_BSS_VADDR + DF_IST1_STACK_SIZE;

    /** Total zero-initialized .bss size (64 KiB: 16K IST1 stack + 16K PMM bitmap + 32K kernel scratch). */
    public static final int KERNEL_BSS_SIZE = 0x1_0000;

    /** Base address of bare-metal scratch/PMM-bitmap region right above IST1 stack. */
    public static final long PMM_BITMAP_VADDR = KERNEL_BSS_VADDR + DF_IST1_STACK_SIZE;

    public static final long LIMINE_BASE_REVISION = 3L;

    private static final String PF_CALLBACK_KEY =
            "org/javaos/kernel/mem/BareMetalVmm.handleTestPageFault(J)V";

    /**
     * Backwards-compatible single-class compilation overload.
     */
    public byte[] compileKernel(ClassFile classFile, String entryMethodName) {
        Objects.requireNonNull(classFile, "classFile must not be null");
        return compileKernel(List.of(classFile), classFile.thisClassName(), entryMethodName);
    }

    /**
     * Compiles {@code entryClassName.entryMethodName()V} and all static methods across
     * {@code classFiles} into a validated higher-half x86_64 ELF64 kernel binary.
     */
    public byte[] compileKernel(List<ClassFile> classFiles, String entryClassName, String entryMethodName) {
        Objects.requireNonNull(classFiles, "classFiles must not be null");
        Objects.requireNonNull(entryClassName, "entryClassName must not be null");
        Objects.requireNonNull(entryMethodName, "entryMethodName must not be null");

        ClassFile entryClass = classFiles.stream()
                .filter(c -> c.thisClassName().equals(entryClassName))
                .findFirst()
                .orElseThrow(() -> new AotCompilationException("Entry class not found: " + entryClassName));

        MethodInfo entry = entryClass.findMethod(entryMethodName, "()V")
                .orElseThrow(() -> new AotCompilationException(
                        "Entry method " + entryClassName + "." + entryMethodName + "()V not found"));
        if (!entry.isStatic()) {
            throw new AotCompilationException(
                    "Entry method " + entryClassName + "." + entryMethodName + " must be static");
        }

        boolean hasPfCallback = classFiles.stream().anyMatch(cf ->
                cf.thisClassName().equals("org/javaos/kernel/mem/BareMetalVmm")
                        && cf.findMethod("handleTestPageFault", "(J)V").isPresent());

        X86Emitter emitter = new X86Emitter();
        ByteArrayOutputStream rodata = new ByteArrayOutputStream();
        Map<String, Long> stringPool = new LinkedHashMap<>();
        List<Rel32Patch> patches = new ArrayList<>();
        List<NamedCallTarget> namedCallFixups = new ArrayList<>();
        Map<String, Integer> routineOffsets = new HashMap<>();

        // Always start .text with jump to entry method
        int entryJumpPatch = emitter.jmpRel32(0);

        // Emit COM1 formatting helpers (all register-preserving)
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

        // Runtime strings
        long crlfAddr = internString(rodata, stringPool, "\r\n");
        long excVecAddr = internString(rodata, stringPool, "[EXC]  vec=");
        long errAddr = internString(rodata, stringPool, " err=");
        long ripAddr = internString(rodata, stringPool, " RIP=");
        long cr2Addr = internString(rodata, stringPool, " CR2=");
        long panicPrefixAddr = internString(rodata, stringPool, "[PANIC] vec=");

        int isrCommonOff = emitter.position();
        KernelRuntimeEmitter.emitIsrCommon(
                emitter,
                excVecAddr, errAddr, ripAddr, cr2Addr, panicPrefixAddr, crlfAddr,
                writeStringOff, writeHex64Off, writeUInt64DecOff,
                patches, namedCallFixups,
                hasPfCallback ? PF_CALLBACK_KEY : null);

        int[] stubOffsets = KernelRuntimeEmitter.emitExceptionStubs(emitter, isrCommonOff, patches);

        int defaultHandlerOff = emitter.position();
        emitter.iretq();

        int loadGdtOff = emitter.position();
        KernelRuntimeEmitter.emitLoadGdtAndTssRoutine(emitter, KERNEL_DATA_VADDR + KernelRuntimeEmitter.GDTR_OFFSET);
        routineOffsets.put("loadGdt", loadGdtOff);

        int loadIdtOff = emitter.position();
        KernelRuntimeEmitter.emitLoadIdtRoutine(
                emitter,
                KERNEL_DATA_VADDR,
                KERNEL_TEXT_VADDR,
                stubOffsets,
                KERNEL_TEXT_VADDR + defaultHandlerOff,
                writeGateOff);
        routineOffsets.put("loadIdt", loadIdtOff);

        // Compile entry method first, then all other static methods across all classfiles
        Map<String, Integer> methodOffsets = new HashMap<>();
        int entryOffset = emitter.position();
        patches.add(new Rel32Patch(entryJumpPatch, entryOffset));

        compileMethod(entryClass, entry, true, emitter, rodata, stringPool, routineOffsets,
                crlfAddr, patches, namedCallFixups, methodOffsets);

        for (ClassFile cf : classFiles) {
            for (MethodInfo method : cf.methods()) {
                if (!method.isStatic() || method.name().equals("<clinit>")) {
                    continue;
                }
                if (cf.thisClassName().equals(entryClassName)
                        && method.name().equals(entry.name())
                        && method.descriptor().equals(entry.descriptor())) {
                    continue;
                }
                if (isIntrinsicMethod(cf.thisClassName(), method.name(), method.descriptor())) {
                    continue;
                }
                compileMethod(cf, method, false, emitter, rodata, stringPool, routineOffsets,
                        crlfAddr, patches, namedCallFixups, methodOffsets);
            }
        }

        byte[] textBytes = emitter.toByteArray();

        // Patch relative jumps
        for (Rel32Patch patch : patches) {
            X86Emitter.patchInt32LE(textBytes, patch.dispOffset(), patch.targetOffset() - (patch.dispOffset() + 4));
        }

        // Patch named static calls
        for (NamedCallTarget fixup : namedCallFixups) {
            Integer target = methodOffsets.get(fixup.key());
            if (target == null) {
                throw new AotCompilationException("Unresolved static method call: " + fixup.key());
            }
            X86Emitter.patchInt32LE(textBytes, fixup.dispOffset(), target - (fixup.dispOffset() + 4));
        }

        byte[] rodataBytes = rodata.size() == 0 ? new byte[]{0} : rodata.toByteArray();
        byte[] limineBytes = LimineProtocol.buildMinimalRequestsSection(LIMINE_BASE_REVISION);
        byte[] dataBytes = KernelRuntimeEmitter.buildInitialDataSection(KERNEL_DATA_VADDR, DF_IST1_STACK_TOP);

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
                .addSegment(
                        ".bss",
                        KERNEL_BSS_VADDR,
                        new byte[0],
                        KERNEL_BSS_SIZE,
                        ProgramHeaderFlags.combine(ProgramHeaderFlags.READ, ProgramHeaderFlags.WRITE),
                        SectionFlags.combine(SectionFlags.ALLOC, SectionFlags.WRITE),
                        SectionType.NOBITS,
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
            List<NamedCallTarget> namedCallFixups,
            Map<String, Integer> methodOffsets) {

        String methodKey = classFile.thisClassName() + "." + method.name() + method.descriptor();
        methodOffsets.put(methodKey, emitter.position());

        List<ParamSpec> params = parseParams(method.descriptor());
        if (params.size() > 6) {
            throw new AotCompilationException("Method exceeds max 6 params: " + methodKey);
        }

        // Frame: 8 bytes per JVM local slot (64-bit aligned)
        int localsBytes = Math.max(0, method.maxLocals()) * 8;
        int frameSize = (localsBytes + 15) & ~15;
        emitter.pushRbp();
        emitter.movRbpRsp();
        if (frameSize > 0) {
            emitter.subRspImm32(frameSize);
        }

        // Store incoming register args into exact JVM local slots (long consumes 2 slots)
        int localSlot = 0;
        for (int i = 0; i < params.size(); i++) {
            ParamSpec p = params.get(i);
            if (p.isWide()) {
                emitter.storeArg64ToLocal(i, localOffset(localSlot));
                localSlot += 2;
            } else {
                emitter.storeArgToLocal(i, localOffset(localSlot));
                localSlot += 1;
            }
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
                case Opcodes.LCONST_0 -> pushLong(emitter, 0L);
                case Opcodes.LCONST_1 -> pushLong(emitter, 1L);
                case Opcodes.BIPUSH -> {
                    requireBytes(code, pc, 1, opcode);
                    pushInt(emitter, code[pc++]);
                }
                case Opcodes.SIPUSH -> {
                    requireBytes(code, pc, 2, opcode);
                    int val = (short) readU16(code, pc);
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
                case Opcodes.LDC2_W -> {
                    requireBytes(code, pc, 2, opcode);
                    int idx = readU16(code, pc);
                    pc += 2;
                    pushLong(emitter, classFile.constantPool().getLong(idx));
                }
                // int loads/stores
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
                // long loads/stores (every slot on HW stack is 64-bit!)
                case Opcodes.LLOAD_0 -> emitLLoad(emitter, 0);
                case Opcodes.LLOAD_1 -> emitLLoad(emitter, 1);
                case Opcodes.LLOAD_2 -> emitLLoad(emitter, 2);
                case Opcodes.LLOAD_3 -> emitLLoad(emitter, 3);
                case Opcodes.LLOAD -> {
                    requireBytes(code, pc, 1, opcode);
                    emitLLoad(emitter, Byte.toUnsignedInt(code[pc++]));
                }
                case Opcodes.LSTORE_0 -> emitLStore(emitter, 0);
                case Opcodes.LSTORE_1 -> emitLStore(emitter, 1);
                case Opcodes.LSTORE_2 -> emitLStore(emitter, 2);
                case Opcodes.LSTORE_3 -> emitLStore(emitter, 3);
                case Opcodes.LSTORE -> {
                    requireBytes(code, pc, 1, opcode);
                    emitLStore(emitter, Byte.toUnsignedInt(code[pc++]));
                }
                case Opcodes.IINC -> {
                    requireBytes(code, pc, 2, opcode);
                    int slot = Byte.toUnsignedInt(code[pc++]);
                    int delta = code[pc++];
                    emitter.addLocalImm32(localOffset(slot), delta);
                }
                case Opcodes.POP, Opcodes.POP2 -> emitter.popRax();
                case Opcodes.DUP, Opcodes.DUP2 -> {
                    emitter.emitBytes(0x48, 0x8B, 0x04, 0x24); // mov rax, [rsp]
                    emitter.pushRax();
                }
                case Opcodes.SWAP -> {
                    emitter.popRax();
                    emitter.popRcx();
                    emitter.pushRax();
                    emitter.pushRcx();
                }
                // 32-bit int ALU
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
                // 64-bit long ALU
                case Opcodes.LADD -> emitBinaryOp(emitter, X86Emitter::addRaxRcx);
                case Opcodes.LSUB -> emitBinaryOp(emitter, X86Emitter::subRaxRcx);
                case Opcodes.LMUL -> emitBinaryOp(emitter, X86Emitter::imulRaxRcx);
                case Opcodes.LDIV -> emitBinaryOp(emitter, X86Emitter::idivRaxRcx);
                case Opcodes.LREM -> emitBinaryOp(emitter, X86Emitter::iremRaxRcx);
                case Opcodes.LAND -> emitBinaryOp(emitter, X86Emitter::andRaxRcx);
                case Opcodes.LOR -> emitBinaryOp(emitter, X86Emitter::orRaxRcx);
                case Opcodes.LXOR -> emitBinaryOp(emitter, X86Emitter::xorRaxRcx);
                case Opcodes.LSHL -> emitBinaryOp(emitter, X86Emitter::shlRaxCl);
                case Opcodes.LSHR -> emitBinaryOp(emitter, X86Emitter::sarRaxCl);
                case Opcodes.LUSHR -> emitBinaryOp(emitter, X86Emitter::shrRaxCl);
                case Opcodes.LNEG -> {
                    emitter.popRax();
                    emitter.negRax();
                    emitter.pushRax();
                }
                case Opcodes.LCMP -> emitBinaryOp(emitter, X86Emitter::emitLcmpRaxRcx);
                case Opcodes.I2L -> {
                    emitter.popRax();
                    emitter.cdqe();
                    emitter.pushRax();
                }
                case Opcodes.L2I -> {
                    emitter.popRax();
                    emitter.emitBytes(0x89, 0xC0); // mov eax, eax (zero upper 32 bits)
                    emitter.pushRax();
                }
                // Branches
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
                    emitInvokeStatic(ref, emitter, routineOffsets, crlfAddr, namedCallFixups);
                }
                case Opcodes.IRETURN, Opcodes.LRETURN -> {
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
            MemberRef ref,
            X86Emitter emitter,
            Map<String, Integer> routineOffsets,
            long crlfAddr,
            List<NamedCallTarget> namedCallFixups) {

        String key = ref.owner() + "." + ref.name() + ref.descriptor();
        switch (key) {
            // Serial console intrinsics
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
            case "org/javaos/kernel/io/Serial.printUInt64(J)V" -> {
                emitter.popRax();
                emitter.callRel32(routineOffsets.get("writeUInt64Dec") - (emitter.position() + 5));
            }
            case "org/javaos/kernel/io/Serial.printHex32(I)V" -> {
                emitter.popRax();
                emitter.callRel32(routineOffsets.get("writeHex32") - (emitter.position() + 5));
            }
            case "org/javaos/kernel/io/Serial.printHex64(J)V" -> {
                emitter.popRax();
                emitter.callRel32(routineOffsets.get("writeHex64") - (emitter.position() + 5));
            }
            // Port I/O & CPU control intrinsics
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
            case "org/javaos/kernel/cpu/Cpu.readTaskRegister()I" -> {
                emitter.emitBytes(0x0F, 0x00, 0xC8);       // str ax
                emitter.emitBytes(0x0F, 0xB7, 0xC0);       // movzx eax, ax
                emitter.pushRax();
            }
            case "org/javaos/kernel/cpu/Cpu.readCr3()J" -> {
                emitter.emitBytes(0x0F, 0x20, 0xD8);       // mov rax, cr3
                emitter.pushRax();
            }
            case "org/javaos/kernel/cpu/Cpu.readCr2()J" -> {
                emitter.emitBytes(0x0F, 0x20, 0xD0);       // mov rax, cr2
                emitter.pushRax();
            }
            case "org/javaos/kernel/cpu/Cpu.invlpg(J)V" -> {
                emitter.popRdi();
                emitter.emitBytes(0x0F, 0x01, 0x3F);       // invlpg [rdi]
            }
            case "org/javaos/kernel/cpu/Cpu.readTssIst1()J" -> {
                emitter.movRaxImm64(KERNEL_DATA_VADDR + KernelRuntimeEmitter.TSS_OFFSET + KernelRuntimeEmitter.TSS_IST1_OFFSET);
                emitter.emitBytes(0x48, 0x8B, 0x00);       // mov rax, [rax]
                emitter.pushRax();
            }
            // Constrained native memory & Limine boot metadata intrinsics
            case "org/javaos/kernel/mem/UnsafeMemory.readByte(J)I" -> {
                emitter.popRdi();
                emitter.emitBytes(0x0F, 0xB6, 0x07);       // movzx eax, byte ptr [rdi]
                emitter.pushRax();
            }
            case "org/javaos/kernel/mem/UnsafeMemory.writeByte(JI)V" -> {
                emitter.popRsi();                          // value
                emitter.popRdi();                          // addr
                emitter.emitBytes(0x40, 0x88, 0x37);       // mov byte ptr [rdi], sil
            }
            case "org/javaos/kernel/mem/UnsafeMemory.readLong(J)J" -> {
                emitter.popRdi();
                emitter.emitBytes(0x48, 0x8B, 0x07);       // mov rax, [rdi]
                emitter.pushRax();
            }
            case "org/javaos/kernel/mem/UnsafeMemory.writeLong(JJ)V" -> {
                emitter.popRsi();                          // value
                emitter.popRdi();                          // addr
                emitter.emitBytes(0x48, 0x89, 0x37);       // mov [rdi], rsi
            }
            case "org/javaos/kernel/mem/UnsafeMemory.bssBase()J" -> pushLong(emitter, PMM_BITMAP_VADDR);
            case "org/javaos/kernel/boot/LimineBoot.getHhdmOffset()J" -> {
                emitter.movRaxImm64(KERNEL_LIMINE_VADDR + LimineProtocol.HHDM_RESPONSE_PTR_OFFSET);
                emitter.emitBytes(0x48, 0x8B, 0x00);       // response ptr
                emitter.emitBytes(0x48, 0x85, 0xC0);       // test rax, rax
                emitter.emitBytes(0x74, 0x04);             // jz zero (+4)
                emitter.emitBytes(0x48, 0x8B, 0x40, 0x08); // mov rax, [rax + 8] (offset)
                emitter.pushRax();
            }
            case "org/javaos/kernel/boot/LimineBoot.getMemmapResponse()J" -> {
                emitter.movRaxImm64(KERNEL_LIMINE_VADDR + LimineProtocol.MEMMAP_RESPONSE_PTR_OFFSET);
                emitter.emitBytes(0x48, 0x8B, 0x00);       // response ptr
                emitter.pushRax();
            }
            default -> {
                // Real static Java method call across compiled classes
                List<ParamSpec> params = parseParams(ref.descriptor());
                if (params.size() > 6) {
                    throw new AotCompilationException("Call exceeds max 6 params: " + key);
                }
                for (int i = params.size() - 1; i >= 0; i--) {
                    emitter.popRax();
                    if (params.get(i).isWide()) {
                        emitter.movArg64FromRax(i);
                    } else {
                        emitter.movArgFromEax(i);
                    }
                }
                int dispPos = emitter.callRel32(0);
                namedCallFixups.add(new NamedCallTarget(dispPos, key));
                if (ref.descriptor().endsWith(")I") || ref.descriptor().endsWith(")J")
                        || ref.descriptor().endsWith(")Z")) {
                    emitter.pushRax();
                } else if (!ref.descriptor().endsWith(")V")) {
                    throw new AotCompilationException("Unsupported return type in call: " + key);
                }
            }
        }
    }

    private static boolean isIntrinsicMethod(String owner, String name, String desc) {
        return owner.equals("org/javaos/kernel/io/Serial")
                || owner.equals("org/javaos/kernel/io/PortIo")
                || owner.equals("org/javaos/kernel/cpu/Cpu")
                || owner.equals("org/javaos/kernel/mem/UnsafeMemory")
                || owner.equals("org/javaos/kernel/boot/LimineBoot");
    }

    private static void emitLdc(
            ClassFile cf,
            int index,
            X86Emitter emitter,
            ByteArrayOutputStream rodata,
            Map<String, Long> stringPool) {
        ClassFile.Entry entry = cf.constantPool().getEntry(index);
        if (entry instanceof ClassFile.StringRef) {
            pushLong(emitter, internString(rodata, stringPool, cf.constantPool().getString(index)));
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

    private static void pushLong(X86Emitter emitter, long value) {
        emitter.movRaxImm64(value);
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

    private static void emitLLoad(X86Emitter emitter, int slot) {
        emitter.loadLocalRax(localOffset(slot));
        emitter.pushRax();
    }

    private static void emitLStore(X86Emitter emitter, int slot) {
        emitter.popRax();
        emitter.storeLocalRax(localOffset(slot));
    }

    private static void emitBinaryOp(X86Emitter emitter, Consumer<X86Emitter> op) {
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
        emitter.popRcx();
        emitter.popRax();
        emitter.cmpEaxEcx();
        fixups.add(new BranchFixup(emitter.jccRel32(condOp2, 0), targetBc));
        return pc + 2;
    }

    private static int localOffset(int slot) {
        return -(slot + 1) * 8;
    }

    private static List<ParamSpec> parseParams(String descriptor) {
        int end = descriptor.indexOf(')');
        if (!descriptor.startsWith("(") || end < 0) {
            throw new AotCompilationException("Invalid method descriptor: " + descriptor);
        }
        String raw = descriptor.substring(1, end);
        List<ParamSpec> params = new ArrayList<>();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case 'I', 'Z', 'B', 'S', 'C' -> params.add(new ParamSpec(false));
                case 'J' -> params.add(new ParamSpec(true));
                default -> throw new AotCompilationException(
                        "Unsupported parameter type '" + c + "' in descriptor " + descriptor);
            }
        }
        return params;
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

    private record ParamSpec(boolean isWide) {
    }

    private record BranchFixup(int dispOffset, int targetBc) {
    }
}
