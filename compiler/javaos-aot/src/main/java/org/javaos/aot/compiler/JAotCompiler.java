package org.javaos.aot.compiler;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.javaos.aot.bytecode.ClassFile;
import org.javaos.aot.bytecode.ClassFile.FieldInfo;
import org.javaos.aot.bytecode.ClassFile.MemberRef;
import org.javaos.aot.bytecode.ClassFile.MethodInfo;
import org.javaos.aot.bytecode.Opcodes;
import org.javaos.aot.compiler.KernelRuntimeEmitter.NamedAddrFixup;
import org.javaos.aot.compiler.KernelRuntimeEmitter.NamedCallTarget;
import org.javaos.aot.compiler.KernelRuntimeEmitter.Rel32Patch;
import org.javaos.elf.builder.Elf64ImageBuilder;
import org.javaos.elf.format.ElfConstants;
import org.javaos.elf.format.ProgramHeaderFlags;
import org.javaos.elf.format.SectionFlags;
import org.javaos.elf.format.SectionType;
import org.javaos.jvmx.meta.ClassMetadata;
import org.javaos.jvmx.meta.ClassMetadata.FieldMetadata;
import org.javaos.jvmx.meta.ClassMetadata.MethodMetadata;
import org.javaos.jvmx.object.ArrayType;
import org.javaos.jvmx.object.ObjectHeader;

/**
 * Ahead-of-time compiler translating a freestanding Java 21 bytecode subset (32-bit {@code int},
 * 64-bit {@code long}, control flow, loops, objects, primitive arrays, static/instance fields,
 * null/bounds checks, dynamic vtable dispatch, and bare-metal intrinsics) into a Limine-compatible
 * higher-half x86_64 ELF64 kernel binary.
 */
public final class JAotCompiler {

    public static final long KERNEL_TEXT_VADDR = 0xFFFF_FFFF_8000_0000L;
    public static final long KERNEL_RODATA_VADDR = 0xFFFF_FFFF_8010_0000L;
    public static final long KERNEL_LIMINE_VADDR = 0xFFFF_FFFF_8020_0000L;
    public static final long KERNEL_DATA_VADDR = 0xFFFF_FFFF_8030_0000L;
    public static final long KERNEL_BSS_VADDR = 0xFFFF_FFFF_8040_0000L;

    public static final int DF_IST1_STACK_SIZE = 0x4000;
    public static final long DF_IST1_STACK_TOP = KERNEL_BSS_VADDR + DF_IST1_STACK_SIZE;

    /** Total zero-initialized .bss size (64 KiB: IST1 stack, PMM bitmap, JHeap state, static fields). */
    public static final int KERNEL_BSS_SIZE = 0x1_0000;

    public static final long PMM_BITMAP_VADDR = KERNEL_BSS_VADDR + DF_IST1_STACK_SIZE;
    public static final long STATIC_FIELDS_VADDR = KERNEL_BSS_VADDR + 0x9000L;

    public static final long LIMINE_BASE_REVISION = 3L;

    private static final String PF_CALLBACK_KEY =
            "org/javaos/kernel/mem/BareMetalVmm.handleTestPageFault(J)V";
    private static final String TIMER_CALLBACK_KEY =
            "org/javaos/kernel/task/Scheduler.onTimerTick(J)J";
    private static final String KEYBOARD_IRQ_CALLBACK_KEY =
            "org/javaos/kernel/driver/Keyboard.onIrq()V";
    private static final String SERIAL_IRQ_CALLBACK_KEY =
            "org/javaos/kernel/driver/SerialRx.onRxIrq()V";
    private static final String MOUSE_IRQ_CALLBACK_KEY =
            "org/javaos/kernel/driver/Mouse.onIrq()V";
    private static final String UNEXPECTED_IRQ_CALLBACK_KEY =
            "org/javaos/kernel/interrupt/Interrupts.onUnexpectedIrq()V";
    private static final String SPURIOUS_IRQ_CALLBACK_KEY =
            "org/javaos/kernel/interrupt/Interrupts.onSpuriousIrq()V";
    private static final String TASK_BOOTSTRAP_KEY =
            "org/javaos/kernel/task/TaskManager.taskBootstrap(Lorg/javaos/kernel/task/KernelTaskBody;)V";
    private static final String HEAP_ALLOC_KEY =
            "org/javaos/kernel/mem/JHeap.alloc(J)J";

    public byte[] compileKernel(ClassFile classFile, String entryMethodName) {
        Objects.requireNonNull(classFile, "classFile must not be null");
        return compileKernel(List.of(classFile), classFile.thisClassName(), entryMethodName);
    }

    public byte[] compileKernel(List<ClassFile> classFiles, String entryClassName, String entryMethodName) {
        Objects.requireNonNull(classFiles, "classFiles must not be null");
        Objects.requireNonNull(entryClassName, "entryClassName must not be null");
        Objects.requireNonNull(entryMethodName, "entryMethodName must not be null");

        Map<String, ClassFile> classMap = new LinkedHashMap<>();
        for (ClassFile cf : classFiles) {
            classMap.put(cf.thisClassName(), cf);
        }

        ClassFile entryClass = classMap.get(entryClassName);
        if (entryClass == null) {
            throw new AotCompilationException("Entry class not found: " + entryClassName);
        }
        MethodInfo entry = entryClass.findMethod(entryMethodName, "()V")
                .orElseThrow(() -> new AotCompilationException(
                        "Entry method " + entryClassName + "." + entryMethodName + "()V not found"));
        if (!entry.isStatic()) {
            throw new AotCompilationException(
                    "Entry method " + entryClassName + "." + entryMethodName + " must be static");
        }

        // Build JVM-X ClassMetadata (with inherited fields and vtable slot assignments)
        Map<String, ClassMetadata> metadataMap = new LinkedHashMap<>();
        for (ClassFile cf : classFiles) {
            buildMetadata(cf, classMap, metadataMap);
        }

        // Assign deterministic .data vtable addresses (right after IDT)
        Map<String, Long> vtableAddrs = new LinkedHashMap<>();
        int vtableCursor = KernelRuntimeEmitter.DATA_SECTION_SIZE;
        for (ClassMetadata meta : metadataMap.values()) {
            vtableAddrs.put(meta.internalName(), KERNEL_DATA_VADDR + vtableCursor);
            vtableCursor += Math.max(1, meta.vtable().size()) * 8;
        }
        int totalDataSize = vtableCursor;

        // Assign deterministic .bss static field addresses
        Map<String, Long> staticFieldAddrs = new LinkedHashMap<>();
        long staticCursor = STATIC_FIELDS_VADDR;
        for (ClassFile cf : classFiles) {
            for (FieldInfo f : cf.fields()) {
                if (f.isStatic()) {
                    staticFieldAddrs.put(cf.thisClassName() + "." + f.name() + ":" + f.descriptor(), staticCursor);
                    staticCursor += 8L;
                }
            }
        }

        boolean hasPfCallback = classFiles.stream().anyMatch(cf ->
                cf.thisClassName().equals("org/javaos/kernel/mem/BareMetalVmm")
                        && cf.findMethod("handleTestPageFault", "(J)V").isPresent());
        boolean hasTimerCallback = classFiles.stream().anyMatch(cf ->
                cf.thisClassName().equals("org/javaos/kernel/task/Scheduler")
                        && cf.findMethod("onTimerTick", "(J)J").isPresent());
        boolean hasKeyboardCallback = classFiles.stream().anyMatch(cf ->
                cf.thisClassName().equals("org/javaos/kernel/driver/Keyboard")
                        && cf.findMethod("onIrq", "()V").isPresent());
        boolean hasSerialRxCallback = classFiles.stream().anyMatch(cf ->
                cf.thisClassName().equals("org/javaos/kernel/driver/SerialRx")
                        && cf.findMethod("onRxIrq", "()V").isPresent());
        boolean hasMouseCallback = classFiles.stream().anyMatch(cf ->
                cf.thisClassName().equals("org/javaos/kernel/driver/Mouse")
                        && cf.findMethod("onIrq", "()V").isPresent());
        boolean hasUnexpectedIrqCallback = classFiles.stream().anyMatch(cf ->
                cf.thisClassName().equals("org/javaos/kernel/interrupt/Interrupts")
                        && cf.findMethod("onUnexpectedIrq", "()V").isPresent());
        boolean hasSpuriousIrqCallback = classFiles.stream().anyMatch(cf ->
                cf.thisClassName().equals("org/javaos/kernel/interrupt/Interrupts")
                        && cf.findMethod("onSpuriousIrq", "()V").isPresent());

        X86Emitter emitter = new X86Emitter();
        ByteArrayOutputStream rodata = new ByteArrayOutputStream();
        Map<String, Long> stringPool = new LinkedHashMap<>();
        List<Rel32Patch> patches = new ArrayList<>();
        List<NamedCallTarget> namedCallFixups = new ArrayList<>();
        List<NamedAddrFixup> namedAddrFixups = new ArrayList<>();
        Map<String, Integer> routineOffsets = new HashMap<>();

        int entryJumpPatch = emitter.jmpRel32(0);

        // COM1 formatting helpers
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

        // Runtime strings & safety traps
        long crlfAddr = internString(rodata, stringPool, "\r\n");
        long excVecAddr = internString(rodata, stringPool, "[EXC]  vec=");
        long errAddr = internString(rodata, stringPool, " err=");
        long ripAddr = internString(rodata, stringPool, " RIP=");
        long cr2Addr = internString(rodata, stringPool, " CR2=");
        long panicPrefixAddr = internString(rodata, stringPool, "[PANIC] vec=");
        long npeAddr = internString(rodata, stringPool, "[TRAP] NullPointerException\r\n");
        long oobAddr = internString(rodata, stringPool, "[TRAP] ArrayIndexOutOfBoundsException\r\n");
        long negArrAddr = internString(rodata, stringPool, "[TRAP] NegativeArraySizeException\r\n");
        long oomAddr = internString(rodata, stringPool, "[TRAP] OutOfMemoryError\r\n");

        routineOffsets.put("trapNpe", emitTrap(emitter, npeAddr, writeStringOff));
        routineOffsets.put("trapOob", emitTrap(emitter, oobAddr, writeStringOff));
        routineOffsets.put("trapNegArr", emitTrap(emitter, negArrAddr, writeStringOff));
        routineOffsets.put("trapOom", emitTrap(emitter, oomAddr, writeStringOff));

        int isrCommonOff = emitter.position();
        KernelRuntimeEmitter.emitIsrCommon(
                emitter,
                excVecAddr, errAddr, ripAddr, cr2Addr, panicPrefixAddr, crlfAddr,
                writeStringOff, writeHex64Off, writeUInt64DecOff,
                patches, namedCallFixups,
                hasPfCallback ? PF_CALLBACK_KEY : null);

        int[] stubOffsets = KernelRuntimeEmitter.emitExceptionStubs(emitter, isrCommonOff, patches);

        int timerStubOff = KernelRuntimeEmitter.emitTimerIrqStub(
                emitter, namedCallFixups, hasTimerCallback ? TIMER_CALLBACK_KEY : null);
        int keyboardStubOff = KernelRuntimeEmitter.emitSafeIrqStub(
                emitter, namedCallFixups, hasKeyboardCallback ? KEYBOARD_IRQ_CALLBACK_KEY : null);
        int serialStubOff = KernelRuntimeEmitter.emitSafeIrqStub(
                emitter, namedCallFixups, hasSerialRxCallback ? SERIAL_IRQ_CALLBACK_KEY : null);
        int mouseStubOff = KernelRuntimeEmitter.emitSafeIrqStub(
                emitter, namedCallFixups, hasMouseCallback ? MOUSE_IRQ_CALLBACK_KEY : null);
        int unexpectedStubOff = KernelRuntimeEmitter.emitSafeIrqStub(
                emitter, namedCallFixups, hasUnexpectedIrqCallback ? UNEXPECTED_IRQ_CALLBACK_KEY : null);
        int spuriousStubOff = KernelRuntimeEmitter.emitSafeIrqStub(
                emitter, namedCallFixups, hasSpuriousIrqCallback ? SPURIOUS_IRQ_CALLBACK_KEY : null);

        int loadGdtOff = emitter.position();
        KernelRuntimeEmitter.emitLoadGdtAndTssRoutine(emitter, KERNEL_DATA_VADDR + KernelRuntimeEmitter.GDTR_OFFSET);
        routineOffsets.put("loadGdt", loadGdtOff);

        int loadIdtOff = emitter.position();
        KernelRuntimeEmitter.emitLoadIdtRoutine(
                emitter,
                KERNEL_DATA_VADDR,
                KERNEL_TEXT_VADDR,
                stubOffsets,
                KERNEL_TEXT_VADDR + timerStubOff,
                KERNEL_TEXT_VADDR + keyboardStubOff,
                KERNEL_TEXT_VADDR + serialStubOff,
                hasMouseCallback ? KERNEL_TEXT_VADDR + mouseStubOff : 0L,
                KERNEL_TEXT_VADDR + unexpectedStubOff,
                KERNEL_TEXT_VADDR + spuriousStubOff,
                writeGateOff);
        routineOffsets.put("loadIdt", loadIdtOff);

        // Compile entry method + all static & instance methods/constructors
        Map<String, Integer> methodOffsets = new HashMap<>();
        int entryOffset = emitter.position();
        patches.add(new Rel32Patch(entryJumpPatch, entryOffset));

        CompilationContext ctx = new CompilationContext(
                metadataMap, vtableAddrs, staticFieldAddrs, routineOffsets,
                crlfAddr, emitter, rodata, stringPool, patches, namedCallFixups, namedAddrFixups);

        compileMethod(entryClass, entry, true, ctx, methodOffsets);

        for (ClassFile cf : classFiles) {
            if (isIntrinsicOwner(cf.thisClassName())) {
                continue;
            }
            for (MethodInfo method : cf.methods()) {
                if (method.name().equals("<clinit>")) {
                    continue;
                }
                if (isIntrinsicMethod(cf.thisClassName(), method.name(), method.descriptor())) {
                    continue;
                }
                if (cf.thisClassName().equals(entryClassName)
                        && method.name().equals(entry.name())
                        && method.descriptor().equals(entry.descriptor())) {
                    continue;
                }
                compileMethod(cf, method, false, ctx, methodOffsets);
            }
        }

        byte[] textBytes = emitter.toByteArray();

        for (Rel32Patch patch : patches) {
            X86Emitter.patchInt32LE(textBytes, patch.dispOffset(), patch.targetOffset() - (patch.dispOffset() + 4));
        }

        for (NamedCallTarget fixup : namedCallFixups) {
            Integer target = methodOffsets.get(fixup.key());
            if (target == null) {
                throw new AotCompilationException("Unresolved method call: " + fixup.key());
            }
            X86Emitter.patchInt32LE(textBytes, fixup.dispOffset(), target - (fixup.dispOffset() + 4));
        }

        for (NamedAddrFixup fixup : namedAddrFixups) {
            Integer target = methodOffsets.get(fixup.key());
            if (target == null) {
                throw new AotCompilationException("Unresolved method address reference: " + fixup.key());
            }
            long addr = KERNEL_TEXT_VADDR + target;
            X86Emitter.patchInt32LE(textBytes, fixup.imm64Offset(), (int) addr);
            X86Emitter.patchInt32LE(textBytes, fixup.imm64Offset() + 4, (int) (addr >>> 32));
        }

        // Build .data including GDT, TSS, IDT, and real populated per-class vtables
        byte[] baseData = KernelRuntimeEmitter.buildInitialDataSection(KERNEL_DATA_VADDR, DF_IST1_STACK_TOP);
        byte[] dataBytes = new byte[totalDataSize];
        System.arraycopy(baseData, 0, dataBytes, 0, baseData.length);
        ByteBuffer dataBuf = ByteBuffer.wrap(dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        for (ClassMetadata meta : metadataMap.values()) {
            long vtAddr = vtableAddrs.get(meta.internalName());
            int vtOff = (int) (vtAddr - KERNEL_DATA_VADDR);
            for (int slot = 0; slot < meta.vtable().size(); slot++) {
                MethodMetadata mm = meta.vtable().get(slot);
                String key = mm.ownerInternalName() + "." + mm.name() + mm.descriptor();
                Integer nativeOff = methodOffsets.get(key);
                if (nativeOff == null) {
                    throw new AotCompilationException("Missing compiled target for vtable slot: " + key);
                }
                dataBuf.putLong(vtOff + slot * 8, KERNEL_TEXT_VADDR + nativeOff);
            }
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

    private static ClassMetadata buildMetadata(
            ClassFile cf,
            Map<String, ClassFile> classMap,
            Map<String, ClassMetadata> metadataMap) {
        ClassMetadata cached = metadataMap.get(cf.thisClassName());
        if (cached != null) {
            return cached;
        }
        ClassMetadata superMeta = null;
        if (cf.superClassName() != null && !"java/lang/Object".equals(cf.superClassName())) {
            ClassFile superCf = classMap.get(cf.superClassName());
            if (superCf != null) {
                superMeta = buildMetadata(superCf, classMap, metadataMap);
            }
        }
        List<FieldMetadata> instFields = new ArrayList<>();
        for (FieldInfo f : cf.fields()) {
            if (!f.isStatic()) {
                instFields.add(new FieldMetadata(f.name(), f.descriptor(), 0, 0));
            }
        }
        List<MethodMetadata> virtMethods = new ArrayList<>();
        for (MethodInfo m : cf.methods()) {
            if (!m.isStatic() && !m.name().equals("<init>") && !m.name().equals("<clinit>")) {
                virtMethods.add(new MethodMetadata(cf.thisClassName(), m.name(), m.descriptor(), 0));
            }
        }
        ClassMetadata meta = new ClassMetadata(cf.thisClassName(), superMeta, instFields, virtMethods);
        metadataMap.put(cf.thisClassName(), meta);
        return meta;
    }

    private static int emitTrap(X86Emitter emitter, long msgAddr, int writeStringOff) {
        int off = emitter.position();
        emitter.cli();
        emitter.movRsiImm64(msgAddr);
        emitter.callRel32(writeStringOff - (emitter.position() + 5));
        emitter.emitInfiniteHalt();
        return off;
    }

    private void compileMethod(
            ClassFile classFile,
            MethodInfo method,
            boolean isEntry,
            CompilationContext ctx,
            Map<String, Integer> methodOffsets) {

        X86Emitter emitter = ctx.emitter();
        String methodKey = classFile.thisClassName() + "." + method.name() + method.descriptor();
        methodOffsets.put(methodKey, emitter.position());

        List<ParamSpec> params = new ArrayList<>();
        if (!method.isStatic()) {
            params.add(new ParamSpec(true, 1)); // `this` is 64-bit pointer in 1 JVM local slot
        }
        params.addAll(parseParams(method.descriptor()));
        if (params.size() > 6) {
            throw new AotCompilationException("Method exceeds max 6 params (incl. this): " + methodKey);
        }

        int localsBytes = Math.max(0, method.maxLocals()) * 8;
        int frameSize = (localsBytes + 15) & ~15;
        emitter.pushRbp();
        emitter.movRbpRsp();
        if (frameSize > 0) {
            emitter.subRspImm32(frameSize);
        }

        int localSlot = 0;
        for (int i = 0; i < params.size(); i++) {
            ParamSpec p = params.get(i);
            if (p.is64Bit()) {
                emitter.storeArg64ToLocal(i, localOffset(localSlot));
            } else {
                emitter.storeArgToLocal(i, localOffset(localSlot));
            }
            localSlot += p.slotWidth();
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
                case Opcodes.NOP -> { }
                case Opcodes.ACONST_NULL -> pushLong(emitter, 0L);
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
                    pushInt(emitter, (short) readU16(code, pc));
                    pc += 2;
                }
                case Opcodes.LDC -> {
                    requireBytes(code, pc, 1, opcode);
                    emitLdc(classFile, Byte.toUnsignedInt(code[pc++]), ctx);
                }
                case Opcodes.LDC_W -> {
                    requireBytes(code, pc, 2, opcode);
                    emitLdc(classFile, readU16(code, pc), ctx);
                    pc += 2;
                }
                case Opcodes.LDC2_W -> {
                    requireBytes(code, pc, 2, opcode);
                    pushLong(emitter, classFile.constantPool().getLong(readU16(code, pc)));
                    pc += 2;
                }
                // Loads
                case Opcodes.ILOAD_0 -> emitILoad(emitter, 0);
                case Opcodes.ILOAD_1 -> emitILoad(emitter, 1);
                case Opcodes.ILOAD_2 -> emitILoad(emitter, 2);
                case Opcodes.ILOAD_3 -> emitILoad(emitter, 3);
                case Opcodes.ILOAD -> {
                    requireBytes(code, pc, 1, opcode);
                    emitILoad(emitter, Byte.toUnsignedInt(code[pc++]));
                }
                case Opcodes.LLOAD_0, Opcodes.ALOAD_0 -> emitLLoad(emitter, 0);
                case Opcodes.LLOAD_1, Opcodes.ALOAD_1 -> emitLLoad(emitter, 1);
                case Opcodes.LLOAD_2, Opcodes.ALOAD_2 -> emitLLoad(emitter, 2);
                case Opcodes.LLOAD_3, Opcodes.ALOAD_3 -> emitLLoad(emitter, 3);
                case Opcodes.LLOAD, Opcodes.ALOAD -> {
                    requireBytes(code, pc, 1, opcode);
                    emitLLoad(emitter, Byte.toUnsignedInt(code[pc++]));
                }
                // Stores
                case Opcodes.ISTORE_0 -> emitIStore(emitter, 0);
                case Opcodes.ISTORE_1 -> emitIStore(emitter, 1);
                case Opcodes.ISTORE_2 -> emitIStore(emitter, 2);
                case Opcodes.ISTORE_3 -> emitIStore(emitter, 3);
                case Opcodes.ISTORE -> {
                    requireBytes(code, pc, 1, opcode);
                    emitIStore(emitter, Byte.toUnsignedInt(code[pc++]));
                }
                case Opcodes.LSTORE_0, Opcodes.ASTORE_0 -> emitLStore(emitter, 0);
                case Opcodes.LSTORE_1, Opcodes.ASTORE_1 -> emitLStore(emitter, 1);
                case Opcodes.LSTORE_2, Opcodes.ASTORE_2 -> emitLStore(emitter, 2);
                case Opcodes.LSTORE_3, Opcodes.ASTORE_3 -> emitLStore(emitter, 3);
                case Opcodes.LSTORE, Opcodes.ASTORE -> {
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
                    emitter.emitBytes(0x48, 0x8B, 0x04, 0x24);
                    emitter.pushRax();
                }
                case Opcodes.SWAP -> {
                    emitter.popRax();
                    emitter.popRcx();
                    emitter.pushRax();
                    emitter.pushRcx();
                }
                // ALU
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
                    emitter.emitBytes(0x89, 0xC0);
                    emitter.pushRax();
                }
                case Opcodes.I2B -> {
                    emitter.popRax();
                    emitter.emitBytes(0x0F, 0xBE, 0xC0); // movsx eax, al
                    emitter.pushRax();
                }
                case Opcodes.I2C -> {
                    emitter.popRax();
                    emitter.emitBytes(0x0F, 0xB7, 0xC0); // movzx eax, ax
                    emitter.pushRax();
                }
                case Opcodes.I2S -> {
                    emitter.popRax();
                    emitter.emitBytes(0x0F, 0xBF, 0xC0); // movsx eax, ax
                    emitter.pushRax();
                }
                // Primitive arrays (with mandatory null & bounds checks!)
                case Opcodes.NEWARRAY -> {
                    requireBytes(code, pc, 1, opcode);
                    int atype = Byte.toUnsignedInt(code[pc++]);
                    emitNewArray(atype, ctx);
                }
                case Opcodes.ARRAYLENGTH -> {
                    emitter.popRax();
                    emitNullCheck(emitter, ctx.routineOffsets().get("trapNpe"));
                    emitter.emitBytes(0x48, 0x8B, 0x40, ObjectHeader.MARK_WORD_OFFSET);
                    emitter.emitBytes(0x48, 0xC1, 0xE8, 32); // length = markWord >>> 32
                    emitter.pushRax();
                }
                case Opcodes.IALOAD -> emitArrayLoad(emitter, ctx, 4);
                case Opcodes.IASTORE -> emitArrayStore(emitter, ctx, 4);
                case Opcodes.LALOAD -> emitArrayLoad(emitter, ctx, 8);
                case Opcodes.LASTORE -> emitArrayStore(emitter, ctx, 8);
                case Opcodes.BALOAD -> emitArrayLoad(emitter, ctx, 1);
                case Opcodes.BASTORE -> emitArrayStore(emitter, ctx, 1);
                // Object allocation & fields
                case Opcodes.NEW -> {
                    requireBytes(code, pc, 2, opcode);
                    String targetClass = classFile.constantPool().getClassName(readU16(code, pc));
                    pc += 2;
                    emitNewObject(targetClass, ctx);
                }
                case Opcodes.GETSTATIC -> {
                    requireBytes(code, pc, 2, opcode);
                    MemberRef fref = classFile.constantPool().resolveFieldRef(readU16(code, pc));
                    pc += 2;
                    long addr = requireStaticFieldAddr(fref, ctx.staticFieldAddrs());
                    emitter.movRaxImm64(addr);
                    emitter.emitBytes(0x48, 0x8B, 0x00); // mov rax, [rax]
                    emitter.pushRax();
                }
                case Opcodes.PUTSTATIC -> {
                    requireBytes(code, pc, 2, opcode);
                    MemberRef fref = classFile.constantPool().resolveFieldRef(readU16(code, pc));
                    pc += 2;
                    long addr = requireStaticFieldAddr(fref, ctx.staticFieldAddrs());
                    emitter.popRcx();
                    emitter.movRaxImm64(addr);
                    emitter.emitBytes(0x48, 0x89, 0x08); // mov [rax], rcx
                }
                case Opcodes.GETFIELD -> {
                    requireBytes(code, pc, 2, opcode);
                    MemberRef fref = classFile.constantPool().resolveFieldRef(readU16(code, pc));
                    pc += 2;
                    int offset = resolveFieldOffset(fref, ctx.metadataMap());
                    emitter.popRax();
                    emitNullCheck(emitter, ctx.routineOffsets().get("trapNpe"));
                    emitter.emitBytes(0x48, 0x8B, 0x80);
                    emitter.emitInt32LE(offset); // mov rax, [rax + disp32]
                    emitter.pushRax();
                }
                case Opcodes.PUTFIELD -> {
                    requireBytes(code, pc, 2, opcode);
                    MemberRef fref = classFile.constantPool().resolveFieldRef(readU16(code, pc));
                    pc += 2;
                    int offset = resolveFieldOffset(fref, ctx.metadataMap());
                    emitter.popRcx(); // value
                    emitter.popRax(); // obj ref
                    emitNullCheck(emitter, ctx.routineOffsets().get("trapNpe"));
                    emitter.emitBytes(0x48, 0x89, 0x88);
                    emitter.emitInt32LE(offset); // mov [rax + disp32], rcx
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
                case Opcodes.IFNULL -> pc = emitIfNull(code, pc, instrPc, 0x84, emitter, branchFixups);
                case Opcodes.IFNONNULL -> pc = emitIfNull(code, pc, instrPc, 0x85, emitter, branchFixups);
                case Opcodes.IF_ICMPEQ -> pc = emitIfCmp(code, pc, instrPc, 0x84, emitter, branchFixups);
                case Opcodes.IF_ICMPNE -> pc = emitIfCmp(code, pc, instrPc, 0x85, emitter, branchFixups);
                case Opcodes.IF_ICMPLT -> pc = emitIfCmp(code, pc, instrPc, 0x8C, emitter, branchFixups);
                case Opcodes.IF_ICMPGE -> pc = emitIfCmp(code, pc, instrPc, 0x8D, emitter, branchFixups);
                case Opcodes.IF_ICMPGT -> pc = emitIfCmp(code, pc, instrPc, 0x8F, emitter, branchFixups);
                case Opcodes.IF_ICMPLE -> pc = emitIfCmp(code, pc, instrPc, 0x8E, emitter, branchFixups);
                case Opcodes.IF_ACMPEQ -> pc = emitIfCmp64(code, pc, instrPc, 0x84, emitter, branchFixups);
                case Opcodes.IF_ACMPNE -> pc = emitIfCmp64(code, pc, instrPc, 0x85, emitter, branchFixups);
                // Invocations
                case Opcodes.INVOKESTATIC -> {
                    requireBytes(code, pc, 2, opcode);
                    MemberRef ref = classFile.constantPool().resolveMethodRef(readU16(code, pc));
                    pc += 2;
                    emitInvokeStatic(ref, ctx);
                }
                case Opcodes.INVOKESPECIAL -> {
                    requireBytes(code, pc, 2, opcode);
                    MemberRef ref = classFile.constantPool().resolveMethodRef(readU16(code, pc));
                    pc += 2;
                    emitInvokeSpecial(ref, ctx);
                }
                case Opcodes.INVOKEVIRTUAL -> {
                    requireBytes(code, pc, 2, opcode);
                    MemberRef ref = classFile.constantPool().resolveMethodRef(readU16(code, pc));
                    pc += 2;
                    emitInvokeVirtual(ref, ctx);
                }
                case Opcodes.IRETURN, Opcodes.LRETURN, Opcodes.ARETURN -> {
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
            ctx.patches().add(new Rel32Patch(fixup.dispOffset(), targetNative));
        }
    }

    private void emitNewObject(String className, CompilationContext ctx) {
        ClassMetadata meta = ctx.metadataMap().get(className);
        Long vtableAddr = ctx.vtableAddrs().get(className);
        if (meta == null || vtableAddr == null) {
            throw new AotCompilationException("Unknown class in NEW: " + className);
        }
        X86Emitter emitter = ctx.emitter();
        emitter.movRdiImm64(meta.instanceSizeBytes());
        int callDisp = emitter.callRel32(0);
        ctx.namedCallFixups().add(new NamedCallTarget(callDisp, HEAP_ALLOC_KEY));
        emitOomCheck(emitter, ctx.routineOffsets().get("trapOom"));

        // Write 16-byte JVM-X object header: +0x00 = vtablePtr, +0x08 = markWord (0)
        emitter.movRcxImm64(vtableAddr);
        emitter.emitBytes(0x48, 0x89, 0x08); // mov [rax], rcx
        emitter.emitBytes(0x48, 0xC7, 0x40, ObjectHeader.MARK_WORD_OFFSET, 0, 0, 0, 0);
        emitter.pushRax();
    }

    private void emitNewArray(int atype, CompilationContext ctx) {
        ArrayType arrType = ArrayType.fromAtype(atype);
        X86Emitter emitter = ctx.emitter();
        // Stack: [length]
        emitter.popRbx();                                     // rbx = length (signed int in ebx)
        emitter.emitBytes(0x85, 0xDB);                        // test ebx, ebx
        int jnsOk = emitter.jccRel32(0x89, 0);                // jns ok
        emitter.callRel32(ctx.routineOffsets().get("trapNegArr") - (emitter.position() + 5));
        ctx.patches().add(new Rel32Patch(jnsOk, emitter.position()));

        // totalSize = 16 + ((length * elemBytes + 7) & ~7)
        emitter.emitBytes(0x48, 0x63, 0xFB);                  // movsxd rdi, ebx
        switch (arrType.elementBytes()) {
            case 1 -> { /* already * 1 */ }
            case 2 -> emitter.emitBytes(0x48, 0xC1, 0xE7, 1); // shl rdi, 1
            case 4 -> emitter.emitBytes(0x48, 0xC1, 0xE7, 2); // shl rdi, 2
            case 8 -> emitter.emitBytes(0x48, 0xC1, 0xE7, 3); // shl rdi, 3
            default -> throw new AotCompilationException("Unsupported element size: " + arrType.elementBytes());
        }
        emitter.emitBytes(0x48, 0x83, 0xC7, 7);               // add rdi, 7
        emitter.emitBytes(0x48, 0x83, 0xE7, 0xF8);            // and rdi, -8
        emitter.emitBytes(0x48, 0x83, 0xC7, ObjectHeader.HEADER_SIZE_BYTES);

        emitter.pushRbx();                                    // save length across call
        int callDisp = emitter.callRel32(0);
        ctx.namedCallFixups().add(new NamedCallTarget(callDisp, HEAP_ALLOC_KEY));
        emitter.popRbx();                                     // restore length
        emitOomCheck(emitter, ctx.routineOffsets().get("trapOom"));

        // Header: +0x00 = array type tag, +0x08 = (length << 32) | ARRAY_FLAG
        emitter.movRcxImm64(arrType.typeTag());
        emitter.emitBytes(0x48, 0x89, 0x08);                  // mov [rax], rcx
        emitter.emitBytes(0x89, 0xD9);                        // mov ecx, ebx (zero-extended length)
        emitter.emitBytes(0x48, 0xC1, 0xE1, 32);              // shl rcx, 32
        emitter.emitBytes(0x48, 0x83, 0xC9, (int) ObjectHeader.ARRAY_FLAG); // or rcx, 4
        emitter.emitBytes(0x48, 0x89, 0x48, ObjectHeader.MARK_WORD_OFFSET); // mov [rax+8], rcx
        emitter.pushRax();
    }

    private void emitArrayLoad(X86Emitter emitter, CompilationContext ctx, int elemBytes) {
        emitter.popRcx(); // index
        emitter.popRax(); // arrayRef
        emitNullCheck(emitter, ctx.routineOffsets().get("trapNpe"));
        emitBoundsCheck(emitter, ctx.routineOffsets().get("trapOob")); // preserves rax, rcx
        emitter.emitBytes(0x48, 0x63, 0xC9); // movsxd rcx, ecx
        switch (elemBytes) {
            case 1 -> emitter.emitBytes(0x0F, 0xBE, 0x44, 0x08, ObjectHeader.HEADER_SIZE_BYTES); // movsx eax, byte [rax+rcx+16]
            case 4 -> emitter.emitBytes(0x8B, 0x44, 0x88, ObjectHeader.HEADER_SIZE_BYTES);       // mov eax, [rax+rcx*4+16]
            case 8 -> emitter.emitBytes(0x48, 0x8B, 0x44, 0xC8, ObjectHeader.HEADER_SIZE_BYTES); // mov rax, [rax+rcx*8+16]
            default -> throw new AotCompilationException("Unsupported array elemBytes: " + elemBytes);
        }
        emitter.pushRax();
    }

    private void emitArrayStore(X86Emitter emitter, CompilationContext ctx, int elemBytes) {
        emitter.popRdx(); // value
        emitter.popRcx(); // index
        emitter.popRax(); // arrayRef
        emitNullCheck(emitter, ctx.routineOffsets().get("trapNpe"));
        emitBoundsCheck(emitter, ctx.routineOffsets().get("trapOob")); // preserves rax, rcx, rdx
        emitter.emitBytes(0x48, 0x63, 0xC9); // movsxd rcx, ecx
        switch (elemBytes) {
            case 1 -> emitter.emitBytes(0x88, 0x54, 0x08, ObjectHeader.HEADER_SIZE_BYTES);       // mov [rax+rcx+16], dl
            case 4 -> emitter.emitBytes(0x89, 0x54, 0x88, ObjectHeader.HEADER_SIZE_BYTES);       // mov [rax+rcx*4+16], edx
            case 8 -> emitter.emitBytes(0x48, 0x89, 0x54, 0xC8, ObjectHeader.HEADER_SIZE_BYTES); // mov [rax+rcx*8+16], rdx
            default -> throw new AotCompilationException("Unsupported array elemBytes: " + elemBytes);
        }
    }

    private static void emitNullCheck(X86Emitter emitter, int trapNpeOff) {
        emitter.emitBytes(0x48, 0x85, 0xC0); // test rax, rax
        emitter.emitBytes(0x75, 0x05);       // jnz +5 (skip 5-byte call trap)
        emitter.callRel32(trapNpeOff - (emitter.position() + 5));
    }

    private static void emitOomCheck(X86Emitter emitter, int trapOomOff) {
        emitter.emitBytes(0x48, 0x85, 0xC0); // test rax, rax
        emitter.emitBytes(0x75, 0x05);       // jnz +5
        emitter.callRel32(trapOomOff - (emitter.position() + 5));
    }

    /** Checks {@code 0 <= ecx < (array[+8] >>> 32)} preserving {@code rax, rcx, rdx}. */
    private static void emitBoundsCheck(X86Emitter emitter, int trapOobOff) {
        emitter.pushRdx();
        emitter.emitBytes(0x48, 0x8B, 0x50, ObjectHeader.MARK_WORD_OFFSET); // mov rdx, [rax+8]
        emitter.emitBytes(0x48, 0xC1, 0xEA, 32);                            // shr rdx, 32 (length in edx)
        emitter.emitBytes(0x39, 0xD1);                                      // cmp ecx, edx (unsigned >= catches negative too!)
        emitter.emitBytes(0x72, 0x05);                                      // jb ok (+5)
        emitter.callRel32(trapOobOff - (emitter.position() + 5));
        emitter.popRdx();
    }

    private void emitInvokeSpecial(MemberRef ref, CompilationContext ctx) {
        X86Emitter emitter = ctx.emitter();
        if (ref.owner().equals("java/lang/Object") && ref.name().equals("<init>") && ref.descriptor().equals("()V")) {
            emitter.popRax(); // drop `this`
            return;
        }
        List<ParamSpec> params = parseParams(ref.descriptor());
        int totalArgs = params.size() + 1; // + `this`
        if (totalArgs > 6) {
            throw new AotCompilationException("Constructor/special call exceeds max 6 args: " + ref);
        }
        for (int i = params.size() - 1; i >= 0; i--) {
            emitter.popRax();
            if (params.get(i).is64Bit()) {
                emitter.movArg64FromRax(i + 1);
            } else {
                emitter.movArgFromEax(i + 1);
            }
        }
        emitter.popRax(); // `this`
        emitNullCheck(emitter, ctx.routineOffsets().get("trapNpe"));
        emitter.movArg64FromRax(0);

        String key = ref.owner() + "." + ref.name() + ref.descriptor();
        int dispPos = emitter.callRel32(0);
        ctx.namedCallFixups().add(new NamedCallTarget(dispPos, key));
        pushReturnIfNeeded(emitter, ref.descriptor());
    }

    private void emitInvokeVirtual(MemberRef ref, CompilationContext ctx) {
        if (ref.owner().equals("java/lang/String")
                && ref.name().equals("length") && ref.descriptor().equals("()I")) {
            emitStringLength(ctx);
            return;
        }
        if (ref.owner().equals("java/lang/String")
                && ref.name().equals("charAt") && ref.descriptor().equals("(I)C")) {
            X86Emitter emitter = ctx.emitter();
            emitter.popRcx(); // index
            emitter.popRdi(); // AOT String references point to NUL-terminated ASCII rodata.
            emitter.emitBytes(0x48, 0x89, 0xF8); // mov rax, rdi for the shared null-check helper
            emitNullCheck(emitter, ctx.routineOffsets().get("trapNpe"));
            emitter.emitBytes(0x85, 0xC9); // test ecx, ecx
            emitter.emitBytes(0x0F, 0x88); // js trapNpe
            emitter.emitInt32LE(ctx.routineOffsets().get("trapNpe") - (emitter.position() + 4));
            emitter.emitBytes(0x0F, 0xB6, 0x04, 0x0F); // movzx eax, byte ptr [rdi + rcx]
            emitter.emitBytes(0x85, 0xC0); // test eax, eax; zero terminator means out of bounds
            emitter.emitBytes(0x0F, 0x84); // jz trapNpe
            emitter.emitInt32LE(ctx.routineOffsets().get("trapNpe") - (emitter.position() + 4));
            emitter.pushRax();
            return;
        }
        ClassMetadata meta = ctx.metadataMap().get(ref.owner());
        if (meta == null) {
            throw new AotCompilationException("Unknown receiver class in INVOKEVIRTUAL: " + ref.owner());
        }
        MethodMetadata method = meta.resolveVirtualMethod(ref.name(), ref.descriptor());
        int vtableSlot = method.vtableSlot();

        X86Emitter emitter = ctx.emitter();
        List<ParamSpec> params = parseParams(ref.descriptor());
        if (params.size() + 1 > 6) {
            throw new AotCompilationException("Virtual call exceeds max 6 args: " + ref);
        }
        for (int i = params.size() - 1; i >= 0; i--) {
            emitter.popRax();
            if (params.get(i).is64Bit()) {
                emitter.movArg64FromRax(i + 1);
            } else {
                emitter.movArgFromEax(i + 1);
            }
        }
        emitter.popRax(); // `this`
        emitNullCheck(emitter, ctx.routineOffsets().get("trapNpe"));
        emitter.movArg64FromRax(0); // rdi = this

        // Load vtablePtr = [rdi + 0], methodAddr = [vtablePtr + slot * 8], call r11
        emitter.emitBytes(0x4C, 0x8B, 0x1F); // mov r11, [rdi] (vtablePtr)
        emitter.emitBytes(0x4D, 0x8B, 0x9B); // mov r11, [r11 + disp32]
        emitter.emitInt32LE(vtableSlot * 8);
        emitter.emitBytes(0x41, 0xFF, 0xD3); // call r11
        pushReturnIfNeeded(emitter, ref.descriptor());
    }

    /** Bounded length scan for the kernel's NUL-terminated ASCII string constants. */
    private static void emitStringLength(CompilationContext ctx) {
        X86Emitter emitter = ctx.emitter();
        emitter.popRdi();
        emitter.emitBytes(0x48, 0x89, 0xF8); // mov rax, rdi for the shared null-check helper
        emitNullCheck(emitter, ctx.routineOffsets().get("trapNpe"));
        emitter.emitBytes(0x31, 0xC9); // xor ecx, ecx
        int loop = emitter.position();
        emitter.emitBytes(0x0F, 0xB6, 0x04, 0x0F); // movzx eax, byte ptr [rdi + rcx]
        emitter.emitBytes(0x85, 0xC0);             // test eax, eax
        emitter.emitBytes(0x74, 14);               // jz done (skip inc/cmp/jb)
        emitter.emitBytes(0xFF, 0xC1);             // inc ecx
        emitter.emitBytes(0x81, 0xF9);             // cmp ecx, 4096
        emitter.emitInt32LE(4096);
        emitter.emitBytes(0x0F, 0x82);             // jb loop
        int loopPatch = emitter.position();
        emitter.emitInt32LE(loop - (loopPatch + 4));
        emitter.pushRcx();
    }

    private void emitInvokeStatic(MemberRef ref, CompilationContext ctx) {
        X86Emitter emitter = ctx.emitter();
        Map<String, Integer> routineOffsets = ctx.routineOffsets();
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
                emitter.movRsiImm64(ctx.crlfAddr());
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
            case "org/javaos/kernel/io/Serial.putChar(I)V" -> {
                emitter.popRax();
                emitter.callRel32(routineOffsets.get("writeByte") - (emitter.position() + 5));
            }
            case "org/javaos/kernel/io/PortIo.outByte(II)V" -> {
                emitter.popRcx();
                emitter.popRdx();
                emitter.emitBytes(0x88, 0xC8);
                emitter.outDxAl();
            }
            case "org/javaos/kernel/io/PortIo.outWord(II)V" -> {
                emitter.popRax();       // value (low 16 bits in ax)
                emitter.popRdx();       // port in dx
                emitter.emitBytes(0x66, 0xEF); // out dx, ax
            }
            case "org/javaos/kernel/io/PortIo.inByte(I)I" -> {
                emitter.popRdx();
                emitter.emitBytes(0x31, 0xC0); // xor eax, eax
                emitter.inAlDx();
                emitter.pushRax();
            }
            case "org/javaos/kernel/cpu/Cpu.cli()V" -> emitter.cli();
            case "org/javaos/kernel/cpu/Cpu.sti()V" -> emitter.sti();
            case "org/javaos/kernel/cpu/Cpu.halt()V" -> emitter.emitInfiniteHalt();
            case "org/javaos/kernel/cpu/Cpu.haltOnce()V" -> emitter.hlt();
            case "org/javaos/kernel/cpu/Cpu.pause()V" -> emitter.emitBytes(0xF3, 0x90);
            case "org/javaos/kernel/cpu/Cpu.readRflags()J" -> emitter.emitBytes(0x9C); // pushfq
            case "org/javaos/kernel/cpu/Cpu.saveInterruptsAndDisable()J" -> {
                emitter.emitBytes(0x9C); // pushfq
                emitter.cli();
            }
            case "org/javaos/kernel/cpu/Cpu.restoreInterrupts(J)V" -> emitter.emitBytes(0x9D); // popfq
            case "org/javaos/kernel/cpu/Cpu.cpuidEdx(I)I" -> {
                emitter.popRax();                    // eax = leaf
                emitter.pushRbx();                   // save rbx
                emitter.emitBytes(0x31, 0xC9);       // xor ecx, ecx
                emitter.emitBytes(0x0F, 0xA2);       // cpuid
                emitter.emitBytes(0x89, 0xD0);       // mov eax, edx (zero-extended)
                emitter.popRbx();
                emitter.pushRax();
            }
            case "org/javaos/kernel/cpu/Cpu.readMsr(I)J" -> {
                emitter.popRcx();                    // ecx = msr
                emitter.emitBytes(0x0F, 0x32);       // rdmsr -> edx:eax
                emitter.emitBytes(0x48, 0xC1, 0xE2, 32); // shl rdx, 32
                emitter.emitBytes(0x48, 0x09, 0xD0); // or rax, rdx
                emitter.pushRax();
            }
            case "org/javaos/kernel/cpu/Cpu.writeMsr(IJ)V" -> {
                emitter.popRax();                    // rax = value
                emitter.popRcx();                    // ecx = msr
                emitter.emitBytes(0x48, 0x89, 0xC2); // mov rdx, rax
                emitter.emitBytes(0x48, 0xC1, 0xEA, 32); // shr rdx, 32
                emitter.emitBytes(0x0F, 0x30);       // wrmsr
            }
            case "org/javaos/kernel/cpu/Cpu.loadGdt()V" ->
                    emitter.callRel32(routineOffsets.get("loadGdt") - (emitter.position() + 5));
            case "org/javaos/kernel/cpu/Cpu.loadIdt()V" ->
                    emitter.callRel32(routineOffsets.get("loadIdt") - (emitter.position() + 5));
            case "org/javaos/kernel/cpu/Cpu.triggerBreakpoint()V" -> emitter.int3();
            case "org/javaos/kernel/cpu/Cpu.readTaskRegister()I" -> {
                emitter.emitBytes(0x0F, 0x00, 0xC8);
                emitter.emitBytes(0x0F, 0xB7, 0xC0);
                emitter.pushRax();
            }
            case "org/javaos/kernel/cpu/Cpu.readCr3()J" -> {
                emitter.emitBytes(0x0F, 0x20, 0xD8);
                emitter.pushRax();
            }
            case "org/javaos/kernel/cpu/Cpu.readCr2()J" -> {
                emitter.emitBytes(0x0F, 0x20, 0xD0);
                emitter.pushRax();
            }
            case "org/javaos/kernel/cpu/Cpu.invlpg(J)V" -> {
                emitter.popRdi();
                emitter.emitBytes(0x0F, 0x01, 0x3F);
            }
            case "org/javaos/kernel/cpu/Cpu.readTssIst1()J" -> {
                emitter.movRaxImm64(KERNEL_DATA_VADDR + KernelRuntimeEmitter.TSS_OFFSET + KernelRuntimeEmitter.TSS_IST1_OFFSET);
                emitter.emitBytes(0x48, 0x8B, 0x00);
                emitter.pushRax();
            }
            case "org/javaos/kernel/mem/UnsafeMemory.readByte(J)I" -> {
                emitter.popRdi();
                emitter.emitBytes(0x0F, 0xB6, 0x07);
                emitter.pushRax();
            }
            case "org/javaos/kernel/mem/UnsafeMemory.writeByte(JI)V" -> {
                emitter.popRsi();
                emitter.popRdi();
                emitter.emitBytes(0x40, 0x88, 0x37);
            }
            case "org/javaos/kernel/mem/UnsafeMemory.readInt(J)I" -> {
                emitter.popRdi();
                emitter.emitBytes(0x8B, 0x07);       // mov eax, [rdi] (zero-extended into rax)
                emitter.pushRax();
            }
            case "org/javaos/kernel/mem/UnsafeMemory.writeInt(JI)V" -> {
                emitter.popRsi();
                emitter.popRdi();
                emitter.emitBytes(0x89, 0x37);       // mov [rdi], esi
            }
            case "org/javaos/kernel/mem/UnsafeMemory.readLong(J)J" -> {
                emitter.popRdi();
                emitter.emitBytes(0x48, 0x8B, 0x07);
                emitter.pushRax();
            }
            case "org/javaos/kernel/mem/UnsafeMemory.writeLong(JJ)V" -> {
                emitter.popRsi();
                emitter.popRdi();
                emitter.emitBytes(0x48, 0x89, 0x37);
            }
            case "org/javaos/kernel/mem/UnsafeMemory.bssBase()J" -> pushLong(emitter, PMM_BITMAP_VADDR);
            case "org/javaos/kernel/task/TaskManager.bootstrapAddress()J" -> {
                emitter.emitBytes(0x48, 0xB8);       // mov rax, imm64
                int immOff = emitter.position();
                emitter.emitInt64LE(0L);
                ctx.namedAddrFixups().add(new NamedAddrFixup(immOff, TASK_BOOTSTRAP_KEY));
                emitter.pushRax();
            }
            case "org/javaos/kernel/task/TaskManager.unsafeRefToLong(Lorg/javaos/kernel/task/KernelTaskBody;)J" -> {
                // Reference is already a 64-bit pointer on top of the operand stack.
            }
            case "org/javaos/kernel/boot/LimineBoot.getHhdmOffset()J" -> {
                emitter.movRaxImm64(KERNEL_LIMINE_VADDR + LimineProtocol.HHDM_RESPONSE_PTR_OFFSET);
                emitter.emitBytes(0x48, 0x8B, 0x00);
                emitter.emitBytes(0x48, 0x85, 0xC0);
                emitter.emitBytes(0x74, 0x04);
                emitter.emitBytes(0x48, 0x8B, 0x40, 0x08);
                emitter.pushRax();
            }
            case "org/javaos/kernel/boot/LimineBoot.getMemmapResponse()J" -> {
                emitter.movRaxImm64(KERNEL_LIMINE_VADDR + LimineProtocol.MEMMAP_RESPONSE_PTR_OFFSET);
                emitter.emitBytes(0x48, 0x8B, 0x00);
                emitter.pushRax();
            }
            case "org/javaos/kernel/boot/LimineBoot.getRsdpResponse()J" -> {
                emitter.movRaxImm64(KERNEL_LIMINE_VADDR + LimineProtocol.RSDP_RESPONSE_PTR_OFFSET);
                emitter.emitBytes(0x48, 0x8B, 0x00);
                emitter.pushRax();
            }
            case "org/javaos/kernel/boot/LimineBoot.getFramebufferResponse()J" -> {
                emitter.movRaxImm64(KERNEL_LIMINE_VADDR + LimineProtocol.FRAMEBUFFER_RESPONSE_PTR_OFFSET);
                emitter.emitBytes(0x48, 0x8B, 0x00);
                emitter.pushRax();
            }
            default -> {
                List<ParamSpec> params = parseParams(ref.descriptor());
                if (params.size() > 6) {
                    throw new AotCompilationException("Call exceeds max 6 params: " + key);
                }
                for (int i = params.size() - 1; i >= 0; i--) {
                    emitter.popRax();
                    if (params.get(i).is64Bit()) {
                        emitter.movArg64FromRax(i);
                    } else {
                        emitter.movArgFromEax(i);
                    }
                }
                int dispPos = emitter.callRel32(0);
                ctx.namedCallFixups().add(new NamedCallTarget(dispPos, key));
                pushReturnIfNeeded(emitter, ref.descriptor());
            }
        }
    }

    private static void pushReturnIfNeeded(X86Emitter emitter, String descriptor) {
        if (descriptor.endsWith(")V")) {
            return;
        }
        int close = descriptor.indexOf(')');
        String ret = descriptor.substring(close + 1);
        if (ret.equals("I") || ret.equals("J") || ret.equals("Z") || ret.equals("B")
                || ret.equals("S") || ret.equals("C") || ret.startsWith("L") || ret.startsWith("[")) {
            emitter.pushRax();
        } else {
            throw new AotCompilationException("Unsupported return type in call descriptor: " + descriptor);
        }
    }

    private static long requireStaticFieldAddr(MemberRef fref, Map<String, Long> staticFields) {
        String key = fref.owner() + "." + fref.name() + ":" + fref.descriptor();
        Long addr = staticFields.get(key);
        if (addr == null) {
            throw new AotCompilationException("Unknown static field: " + key);
        }
        return addr;
    }

    private static int resolveFieldOffset(MemberRef fref, Map<String, ClassMetadata> metadataMap) {
        ClassMetadata meta = metadataMap.get(fref.owner());
        if (meta == null) {
            throw new AotCompilationException("Unknown class for field access: " + fref.owner());
        }
        return meta.resolveField(fref.name(), fref.descriptor()).byteOffset();
    }

    private static boolean isIntrinsicOwner(String owner) {
        return owner.equals("org/javaos/kernel/io/Serial")
                || owner.equals("org/javaos/kernel/io/PortIo")
                || owner.equals("org/javaos/kernel/cpu/Cpu")
                || owner.equals("org/javaos/kernel/mem/UnsafeMemory")
                || owner.equals("org/javaos/kernel/boot/LimineBoot");
    }

    private static boolean isIntrinsicMethod(String owner, String name, String descriptor) {
        return owner.equals("org/javaos/kernel/task/TaskManager")
                && ((name.equals("bootstrapAddress") && descriptor.equals("()J"))
                || (name.equals("unsafeRefToLong")
                && descriptor.equals("(Lorg/javaos/kernel/task/KernelTaskBody;)J")));
    }

    private static void emitLdc(ClassFile cf, int index, CompilationContext ctx) {
        ClassFile.Entry entry = cf.constantPool().getEntry(index);
        if (entry instanceof ClassFile.StringRef) {
            pushLong(ctx.emitter(), internString(ctx.rodata(), ctx.stringPool(), cf.constantPool().getString(index)));
        } else if (entry instanceof ClassFile.IntegerEntry) {
            pushInt(ctx.emitter(), cf.constantPool().getInteger(index));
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
        emitter.popRcx();
        emitter.popRax();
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

    private static int emitIfNull(
            byte[] code, int pc, int instrPc, int condOp2, X86Emitter emitter, List<BranchFixup> fixups) {
        requireBytes(code, pc, 2, condOp2);
        int targetBc = instrPc + readS16(code, pc);
        emitter.popRax();
        emitter.emitBytes(0x48, 0x85, 0xC0);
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

    private static int emitIfCmp64(
            byte[] code, int pc, int instrPc, int condOp2, X86Emitter emitter, List<BranchFixup> fixups) {
        requireBytes(code, pc, 2, condOp2);
        int targetBc = instrPc + readS16(code, pc);
        emitter.popRcx();
        emitter.popRax();
        emitter.emitBytes(0x48, 0x39, 0xC8);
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
                case 'I', 'Z', 'B', 'S', 'C' -> params.add(new ParamSpec(false, 1));
                case 'J' -> params.add(new ParamSpec(true, 2));
                case 'L' -> {
                    int semi = raw.indexOf(';', i);
                    if (semi < 0) {
                        throw new AotCompilationException("Unterminated object descriptor: " + descriptor);
                    }
                    params.add(new ParamSpec(true, 1));
                    i = semi;
                }
                case '[' -> {
                    while (i < raw.length() && raw.charAt(i) == '[') {
                        i++;
                    }
                    if (i < raw.length() && raw.charAt(i) == 'L') {
                        int semi = raw.indexOf(';', i);
                        if (semi < 0) {
                            throw new AotCompilationException("Unterminated array descriptor: " + descriptor);
                        }
                        i = semi;
                    }
                    params.add(new ParamSpec(true, 1));
                }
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

    private record ParamSpec(boolean is64Bit, int slotWidth) {
    }

    private record BranchFixup(int dispOffset, int targetBc) {
    }

    private record CompilationContext(
            Map<String, ClassMetadata> metadataMap,
            Map<String, Long> vtableAddrs,
            Map<String, Long> staticFieldAddrs,
            Map<String, Integer> routineOffsets,
            long crlfAddr,
            X86Emitter emitter,
            ByteArrayOutputStream rodata,
            Map<String, Long> stringPool,
            List<Rel32Patch> patches,
            List<NamedCallTarget> namedCallFixups,
            List<NamedAddrFixup> namedAddrFixups) {
    }
}
