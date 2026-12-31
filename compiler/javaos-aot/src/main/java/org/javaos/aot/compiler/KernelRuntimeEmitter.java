package org.javaos.aot.compiler;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/**
 * Emits low-level x86_64 kernel runtime tables (64-bit GDT + TSS descriptor, 64-bit TSS with IST1,
 * 256-entry IDT), per-vector CPU exception stubs (0..31) with normalized stack frames,
 * and Limine boot diagnostic routines.
 *
 * <p>Layout of {@code .data} segment at {@code dataVaddr}:</p>
 * <pre>
 *   0x000 (56B):   GDT (0x00 null, 0x08 kcode, 0x10 kdata, 0x18 ucode, 0x20 udata, 0x28+0x30 TSS64)
 *   0x038 (10B):   GDTR (limit=55, base=dataVaddr)
 *   0x048 (10B):   IDTR (limit=4095, base=dataVaddr + 0x0D0)
 *   0x060 (104B):  64-bit TSS (IST1 at +0x24 = top of dedicated 16 KiB #DF stack)
 *   0x0D0 (4096B): IDT (256 x 16-byte 64-bit interrupt gates; vector 8 #DF uses IST=1)
 * </pre>
 */
public final class KernelRuntimeEmitter {

    public static final int GDT_OFFSET = 0x000;
    public static final int GDT_SIZE = 56; // 5 standard + 1 16-byte TSS descriptor
    public static final int GDTR_OFFSET = 0x038;
    public static final int IDTR_OFFSET = 0x048;
    public static final int TSS_OFFSET = 0x060;
    public static final int TSS_SIZE = 104;
    public static final int TSS_IST1_OFFSET = 0x24;
    public static final int IDT_OFFSET = 0x0D0;
    public static final int IDT_SIZE = 256 * 16;
    public static final int DATA_SECTION_SIZE = IDT_OFFSET + IDT_SIZE;

    public static final int KERNEL_CODE_SELECTOR = 0x08;
    public static final int KERNEL_DATA_SELECTOR = 0x10;
    public static final int TSS_SELECTOR = 0x28;

    public static final int TIMER_IRQ_VECTOR = 32;
    public static final int KEYBOARD_IRQ_VECTOR = 33;
    public static final int SERIAL_COM1_IRQ_VECTOR = 36;
    public static final int PS2_MOUSE_IRQ_VECTOR = 44;
    public static final int SPURIOUS_IRQ_VECTOR = 255;

    /** Virtual address of the dedicated demand-paging {@code #PF} self-test page. */
    public static final long TEST_DEMAND_FAULT_VADDR = 0xFFFF_FFFF_9000_1000L;

    /** Intel SDM Vol. 3A, Table 6-1 vectors that push a hardware error code. */
    public static final Set<Integer> ERROR_CODE_VECTORS = Set.of(8, 10, 11, 12, 13, 14, 17, 21, 29, 30);

    private KernelRuntimeEmitter() {
    }

    /**
     * Builds the initial {@code .data} section containing GDT (with 64-bit TSS descriptor),
     * GDTR, IDTR, TSS (with IST1 pointing to {@code ist1StackTop}), and zeroed 256-entry IDT.
     */
    public static byte[] buildInitialDataSection(long dataVaddr, long ist1StackTop) {
        ByteBuffer buf = ByteBuffer.allocate(DATA_SECTION_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        // GDT entries (Intel SDM Vol. 3A 3.4.5 & 7.2.3)
        buf.putLong(0x0000_0000_0000_0000L); // 0x00: null
        buf.putLong(0x00AF_9A00_0000_FFFFL); // 0x08: kernel code (64-bit L=1, DPL=0, RX)
        buf.putLong(0x00CF_9200_0000_FFFFL); // 0x10: kernel data (DPL=0, RW)
        buf.putLong(0x00AF_FA00_0000_FFFFL); // 0x18: user code   (64-bit L=1, DPL=3, RX)
        buf.putLong(0x00CF_F200_0000_FFFFL); // 0x20: user data   (DPL=3, RW)

        // 0x28 + 0x30: 16-byte 64-bit Available TSS descriptor (type=0x89)
        long tssBase = dataVaddr + TSS_OFFSET;
        long tssLimit = TSS_SIZE - 1;
        long tssLow = (tssLimit & 0xFFFFL)
                | ((tssBase & 0x00FF_FFFFL) << 16)
                | (0x89L << 40)
                | (((tssLimit >>> 16) & 0x0FL) << 48)
                | (((tssBase >>> 24) & 0xFFL) << 56);
        long tssHigh = (tssBase >>> 32) & 0xFFFF_FFFFL;
        buf.putLong(tssLow);
        buf.putLong(tssHigh);

        // GDTR at 0x038
        buf.position(GDTR_OFFSET);
        buf.putShort((short) (GDT_SIZE - 1));
        buf.putLong(dataVaddr + GDT_OFFSET);

        // IDTR at 0x048
        buf.position(IDTR_OFFSET);
        buf.putShort((short) (IDT_SIZE - 1));
        buf.putLong(dataVaddr + IDT_OFFSET);

        // 64-bit TSS at 0x060: populate IST1 (offset +0x24, unaligned 8-byte field per SDM)
        buf.position(TSS_OFFSET + TSS_IST1_OFFSET);
        buf.putLong(ist1StackTop);

        return buf.array();
    }

    /**
     * Emits {@code load_gdt}: loads GDTR, far-returns into {@code CS=0x08}, reloads
     * data segments to {@code 0x10}, and loads the Task Register ({@code ltr 0x28}).
     */
    public static void emitLoadGdtAndTssRoutine(X86Emitter emitter, long gdtrVaddr) {
        emitter.pushRax();
        emitter.movRaxImm64(gdtrVaddr);
        emitter.emitBytes(0x0F, 0x01, 0x10);                 // lgdt [rax]

        // Far reload of CS = 0x08
        emitter.emitBytes(0x6A, KERNEL_CODE_SELECTOR);       // push 0x08
        emitter.emitBytes(0x48, 0x8D, 0x05, 0x03, 0x00, 0x00, 0x00); // lea rax, [rip + 3]
        emitter.emitBytes(0x50);                             // push rax (1B)
        emitter.retfq();                                     // retfq (2B)

        // Reload data segments = 0x10
        emitter.emitBytes(0x66, 0xB8, KERNEL_DATA_SELECTOR, 0x00); // mov ax, 0x10
        emitter.emitBytes(0x8E, 0xD8);                       // mov ds, ax
        emitter.emitBytes(0x8E, 0xC0);                       // mov es, ax
        emitter.emitBytes(0x8E, 0xE0);                       // mov fs, ax
        emitter.emitBytes(0x8E, 0xE8);                       // mov gs, ax
        emitter.emitBytes(0x8E, 0xD0);                       // mov ss, ax

        // Load 64-bit Task State Segment selector = 0x28
        emitter.emitBytes(0x66, 0xB8, TSS_SELECTOR, 0x00);   // mov ax, 0x28
        emitter.emitBytes(0x0F, 0x00, 0xD8);                 // ltr ax

        emitter.popRax();
        emitter.ret();
    }

    /**
     * Emits {@code write_idt_gate(rdi = gatePtr, rax = handlerAddr, dl = istIndex)}.
     */
    public static void emitWriteIdtGateHelper(X86Emitter emitter) {
        emitter.pushRax();
        emitter.pushRbx();
        emitter.emitBytes(0x48, 0x89, 0xC3);             // mov rbx, rax
        emitter.emitBytes(0x66, 0x89, 0x1F);             // offset low
        emitter.emitBytes(0x66, 0xC7, 0x47, 0x02, KERNEL_CODE_SELECTOR, 0x00); // selector = 0x08
        emitter.emitBytes(0x88, 0x57, 0x04);             // mov [rdi + 4], dl (IST index 0..7)
        emitter.emitBytes(0xC6, 0x47, 0x05, 0x8E);       // type_attr = P=1, DPL=0, Interrupt Gate
        emitter.emitBytes(0x48, 0xC1, 0xEB, 16);         // shr rbx, 16
        emitter.emitBytes(0x66, 0x89, 0x5F, 0x06);       // offset mid
        emitter.emitBytes(0x48, 0xC1, 0xEB, 16);         // shr rbx, 16
        emitter.emitBytes(0x89, 0x5F, 0x08);             // offset high
        emitter.emitBytes(0xC7, 0x47, 0x0C, 0x00, 0x00, 0x00, 0x00); // reserved = 0
        emitter.popRbx();
        emitter.popRax();
        emitter.ret();
    }

    /**
     * Emits 32 distinct per-vector ISR stubs normalizing the stack to:
     * {@code [rsp+0] = vector, [rsp+8] = errorCode, [rsp+16] = RIP, [rsp+24] = CS, [rsp+32] = RFLAGS}.
     */
    public static int[] emitExceptionStubs(
            X86Emitter emitter,
            int isrCommonOffset,
            List<Rel32Patch> patches) {
        int[] stubOffsets = new int[32];
        for (int vec = 0; vec < 32; vec++) {
            stubOffsets[vec] = emitter.position();
            if (!ERROR_CODE_VECTORS.contains(vec)) {
                emitter.emitBytes(0x6A, 0x00);           // push 0 (synthetic error code)
            }
            emitter.emitBytes(0x6A, vec & 0xFF);         // push vector
            int jmpDisp = emitter.jmpRel32(0);
            patches.add(new Rel32Patch(jmpDisp, isrCommonOffset));
        }
        return stubOffsets;
    }

    /**
     * Emits {@code isr_common} saving all 15 GPRs, inspecting normalized vector/errorCode/RIP/CR2,
     * resuming {@code #BP} (vec 3) and optional test {@code #PF} (vec 14 at {@link #TEST_DEMAND_FAULT_VADDR}),
     * and halting cleanly with full diagnostics for any fatal fault.
     */
    public static void emitIsrCommon(
            X86Emitter emitter,
            long excVecMsgVaddr,
            long errMsgVaddr,
            long ripMsgVaddr,
            long cr2MsgVaddr,
            long panicPrefixVaddr,
            long crlfVaddr,
            int writeStringOffset,
            int writeHex64Offset,
            int writeUInt64DecOffset,
            List<Rel32Patch> patches,
            List<NamedCallTarget> pfCallbackFixups,
            String pfCallbackKey) {

        // Save all 15 GPRs (15 * 8 = 120 bytes)
        emitter.pushRax();
        emitter.pushRbx();
        emitter.pushRcx();
        emitter.pushRdx();
        emitter.pushRsi();
        emitter.pushRdi();
        emitter.pushRbp();
        emitter.pushR8();
        emitter.pushR9();
        emitter.pushR10();
        emitter.pushR11();
        emitter.emitBytes(0x41, 0x54); // push r12
        emitter.emitBytes(0x41, 0x55); // push r13
        emitter.emitBytes(0x41, 0x56); // push r14
        emitter.emitBytes(0x41, 0x57); // push r15

        // Offsets from RSP: vector=+120, errorCode=+128, RIP=+136
        // Check if vector == 3 (#BP)
        emitter.emitBytes(0x48, 0x8B, 0x44, 0x24, 120);  // mov rax, [rsp + 120] (vector)
        emitter.emitBytes(0x48, 0x83, 0xF8, 3);          // cmp rax, 3
        int jneNotBp = emitter.jccRel32(0x85, 0);

        // Print [EXC] vec=3 err=0x... RIP=0x...
        emitExcBanner(emitter, excVecMsgVaddr, errMsgVaddr, ripMsgVaddr, crlfVaddr,
                writeStringOffset, writeHex64Offset, writeUInt64DecOffset, false, cr2MsgVaddr);
        int jmpRestoreBp = emitter.jmpRel32(0);

        // Check if vector == 14 (#PF)
        int notBpPos = emitter.position();
        patches.add(new Rel32Patch(jneNotBp, notBpPos));
        emitter.emitBytes(0x48, 0x8B, 0x44, 0x24, 120);  // mov rax, [rsp + 120] (vector)
        emitter.emitBytes(0x48, 0x83, 0xF8, 14);         // cmp rax, 14
        int jneFatal = emitter.jccRel32(0x85, 0);

        // Print [EXC] vec=14 err=0x... RIP=0x... CR2=0x...
        emitExcBanner(emitter, excVecMsgVaddr, errMsgVaddr, ripMsgVaddr, crlfVaddr,
                writeStringOffset, writeHex64Offset, writeUInt64DecOffset, true, cr2MsgVaddr);

        // If CR2 == TEST_DEMAND_FAULT_VADDR, invoke BareMetalVmm.handleTestPageFault(cr2) and resume!
        emitter.emitBytes(0x0F, 0x20, 0xD7);             // mov rdi, cr2
        emitter.movRaxImm64(TEST_DEMAND_FAULT_VADDR);
        emitter.emitBytes(0x48, 0x39, 0xC7);             // cmp rdi, rax
        int jneFatalPf = emitter.jccRel32(0x85, 0);

        if (pfCallbackKey != null) {
            int pfDisp = emitter.callRel32(0);
            pfCallbackFixups.add(new NamedCallTarget(pfDisp, pfCallbackKey));
            int jmpRestorePf = emitter.jmpRel32(0);
            patches.add(new Rel32Patch(jmpRestorePf, -1)); // replaced right below
            int idx = patches.size() - 1;

            int fatalPos = emitter.position();
            patches.add(new Rel32Patch(jneFatal, fatalPos));
            patches.add(new Rel32Patch(jneFatalPf, fatalPos));
            emitFatalPrintAndHalt(emitter, panicPrefixVaddr, errMsgVaddr, ripMsgVaddr, cr2MsgVaddr, crlfVaddr,
                    writeStringOffset, writeHex64Offset, writeUInt64DecOffset);

            int restorePos = emitter.position();
            patches.set(idx, new Rel32Patch(jmpRestorePf, restorePos));
            patches.add(new Rel32Patch(jmpRestoreBp, restorePos));
        } else {
            int fatalPos = emitter.position();
            patches.add(new Rel32Patch(jneFatal, fatalPos));
            patches.add(new Rel32Patch(jneFatalPf, fatalPos));
            emitFatalPrintAndHalt(emitter, panicPrefixVaddr, errMsgVaddr, ripMsgVaddr, cr2MsgVaddr, crlfVaddr,
                    writeStringOffset, writeHex64Offset, writeUInt64DecOffset);

            int restorePos = emitter.position();
            patches.add(new Rel32Patch(jmpRestoreBp, restorePos));
        }

        // Restore all 15 GPRs, drop synthetic/CPU vector+errorCode (16B), iretq
        emitter.emitBytes(0x41, 0x5F); // pop r15
        emitter.emitBytes(0x41, 0x5E); // pop r14
        emitter.emitBytes(0x41, 0x5D); // pop r13
        emitter.emitBytes(0x41, 0x5C); // pop r12
        emitter.popR11();
        emitter.popR10();
        emitter.popR9();
        emitter.popR8();
        emitter.popRbp();
        emitter.popRdi();
        emitter.popRsi();
        emitter.popRdx();
        emitter.popRcx();
        emitter.popRbx();
        emitter.popRax();
        emitter.emitBytes(0x48, 0x83, 0xC4, 16);         // add rsp, 16 (vector + errorCode)
        emitter.iretq();
    }

    private static void emitExcBanner(
            X86Emitter emitter,
            long excVecMsgVaddr,
            long errMsgVaddr,
            long ripMsgVaddr,
            long crlfVaddr,
            int writeStringOffset,
            int writeHex64Offset,
            int writeUInt64DecOffset,
            boolean includeCr2,
            long cr2MsgVaddr) {

        emitter.movRsiImm64(excVecMsgVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
        emitter.emitBytes(0x48, 0x8B, 0x44, 0x24, 120);  // vector
        emitter.callRel32(writeUInt64DecOffset - (emitter.position() + 5));

        emitter.movRsiImm64(errMsgVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
        emitter.emitBytes(0x48, 0x8B, 0x84, 0x24, 128, 0, 0, 0); // errorCode ([rsp+128])
        emitter.callRel32(writeHex64Offset - (emitter.position() + 5));

        emitter.movRsiImm64(ripMsgVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
        emitter.emitBytes(0x48, 0x8B, 0x84, 0x24, 136, 0, 0, 0); // RIP ([rsp+136])
        emitter.callRel32(writeHex64Offset - (emitter.position() + 5));

        if (includeCr2) {
            emitter.movRsiImm64(cr2MsgVaddr);
            emitter.callRel32(writeStringOffset - (emitter.position() + 5));
            emitter.emitBytes(0x0F, 0x20, 0xD0);         // mov rax, cr2
            emitter.callRel32(writeHex64Offset - (emitter.position() + 5));
        }

        emitter.movRsiImm64(crlfVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
    }

    private static void emitFatalPrintAndHalt(
            X86Emitter emitter,
            long panicPrefixVaddr,
            long errMsgVaddr,
            long ripMsgVaddr,
            long cr2MsgVaddr,
            long crlfVaddr,
            int writeStringOffset,
            int writeHex64Offset,
            int writeUInt64DecOffset) {

        emitter.cli();
        emitExcBanner(emitter, panicPrefixVaddr, errMsgVaddr, ripMsgVaddr, crlfVaddr,
                writeStringOffset, writeHex64Offset, writeUInt64DecOffset, true, cr2MsgVaddr);
        emitter.emitInfiniteHalt();
    }

    /**
     * Emits {@code load_idt}: installs all 32 per-vector exception stubs (vector 8 {@code #DF}
     * uses {@code IST=1}), wires vectors 32..255 to {@code defaultHandlerVaddr}, and executes {@code lidt}.
     */
    public static void emitLoadIdtRoutine(
            X86Emitter emitter,
            long dataVaddr,
            long textVaddr,
            int[] stubOffsets,
            long defaultHandlerVaddr,
            int writeGateHelperOffset) {
        emitLoadIdtRoutine(
                emitter,
                dataVaddr,
                textVaddr,
                stubOffsets,
                defaultHandlerVaddr,
                defaultHandlerVaddr,
                defaultHandlerVaddr,
                writeGateHelperOffset);
    }

    /**
     * Emits {@code load_idt}: installs 32 exception stubs (vector 8 {@code #DF} uses {@code IST=1}),
     * vector 32 ({@link #TIMER_IRQ_VECTOR}) to {@code timerStubVaddr}, vectors 33..254 to
     * {@code unexpectedStubVaddr}, vector 255 ({@link #SPURIOUS_IRQ_VECTOR}) to
     * {@code spuriousStubVaddr}, and executes {@code lidt}.
     */
    public static void emitLoadIdtRoutine(
            X86Emitter emitter,
            long dataVaddr,
            long textVaddr,
            int[] stubOffsets,
            long timerStubVaddr,
            long unexpectedStubVaddr,
            long spuriousStubVaddr,
            int writeGateHelperOffset) {

        emitLoadIdtRoutine(emitter, dataVaddr, textVaddr, stubOffsets, timerStubVaddr,
                unexpectedStubVaddr, unexpectedStubVaddr, 0L, unexpectedStubVaddr,
                spuriousStubVaddr, writeGateHelperOffset);
    }

    /** Emits a dedicated IRQ12 vector when a PS/2 mouse callback is present. */
    public static void emitLoadIdtRoutine(
            X86Emitter emitter,
            long dataVaddr,
            long textVaddr,
            int[] stubOffsets,
            long timerStubVaddr,
            long keyboardStubVaddr,
            long serialStubVaddr,
            long unexpectedStubVaddr,
            long spuriousStubVaddr,
            int writeGateHelperOffset) {
        emitLoadIdtRoutine(emitter, dataVaddr, textVaddr, stubOffsets, timerStubVaddr,
                keyboardStubVaddr, serialStubVaddr, 0L, unexpectedStubVaddr,
                spuriousStubVaddr, writeGateHelperOffset);
    }

    /**
     * Emits {@code load_idt} with dedicated IDT interrupt gates for Local APIC timer (32),
     * PS/2 keyboard IRQ1 (33), COM1 serial RX IRQ4 (36), safe unexpected stub (34, 35, 37..254),
     * and APIC spurious vector (255).
     */
    public static void emitLoadIdtRoutine(
            X86Emitter emitter,
            long dataVaddr,
            long textVaddr,
            int[] stubOffsets,
            long timerStubVaddr,
            long keyboardStubVaddr,
            long serialStubVaddr,
            long mouseStubVaddr,
            long unexpectedStubVaddr,
            long spuriousStubVaddr,
            int writeGateHelperOffset) {

        emitter.pushRax();
        emitter.pushRcx();
        emitter.pushRdx();
        emitter.pushRdi();

        long idtVaddr = dataVaddr + IDT_OFFSET;

        for (int vec = 0; vec < 32; vec++) {
            emitter.movRdiImm64(idtVaddr + (long) vec * 16L);
            emitter.movRaxImm64(textVaddr + stubOffsets[vec]);
            int ist = (vec == 8) ? 1 : 0; // Dedicated IST1 stack for #DF Double Fault!
            emitter.emitBytes(0xB2, ist);                // mov dl, ist
            emitter.callRel32(writeGateHelperOffset - (emitter.position() + 5));
        }

        // Fill vectors 32..254 initially with unexpected IRQ safe stub (223 entries)
        emitter.movRdiImm64(idtVaddr + 32L * 16L);
        emitter.movRaxImm64(unexpectedStubVaddr);
        emitter.emitBytes(0xB2, 0x00);                   // mov dl, 0
        emitter.emitBytes(0xB9, 223, 0, 0, 0);           // mov ecx, 223
        int loopIrq = emitter.position();
        emitter.callRel32(writeGateHelperOffset - (emitter.position() + 5));

        emitter.emitBytes(0x48, 0x83, 0xC7, 16);         // add rdi, 16
        emitter.emitBytes(0xFF, 0xC9);                   // dec ecx
        int relIrq = loopIrq - (emitter.position() + 2);
        emitter.emitBytes(0x75, relIrq & 0xFF);          // jnz loopIrq

        // Vector 32 (0x20): Local APIC Timer IRQ
        emitter.movRdiImm64(idtVaddr + (long) TIMER_IRQ_VECTOR * 16L);
        emitter.movRaxImm64(timerStubVaddr);
        emitter.emitBytes(0xB2, 0x00);
        emitter.callRel32(writeGateHelperOffset - (emitter.position() + 5));

        if (mouseStubVaddr != 0L) {
            emitter.movRdiImm64(idtVaddr + (long) PS2_MOUSE_IRQ_VECTOR * 16L);
            emitter.movRaxImm64(mouseStubVaddr);
            emitter.emitBytes(0xB2, 0x00);
            emitter.callRel32(writeGateHelperOffset - (emitter.position() + 5));
        }

        // Vector 33 (0x21): PS/2 Keyboard IRQ1 via IOAPIC
        emitter.movRdiImm64(idtVaddr + (long) KEYBOARD_IRQ_VECTOR * 16L);
        emitter.movRaxImm64(keyboardStubVaddr);
        emitter.emitBytes(0xB2, 0x00);
        emitter.callRel32(writeGateHelperOffset - (emitter.position() + 5));

        // Vector 36 (0x24): COM1 Serial RX IRQ4 via IOAPIC
        emitter.movRdiImm64(idtVaddr + (long) SERIAL_COM1_IRQ_VECTOR * 16L);
        emitter.movRaxImm64(serialStubVaddr);
        emitter.emitBytes(0xB2, 0x00);
        emitter.callRel32(writeGateHelperOffset - (emitter.position() + 5));

        // Vector 255 (0xFF): Local APIC Spurious Interrupt Vector (NO EOI per Intel SDM)
        emitter.movRdiImm64(idtVaddr + (long) SPURIOUS_IRQ_VECTOR * 16L);
        emitter.movRaxImm64(spuriousStubVaddr);
        emitter.emitBytes(0xB2, 0x00);
        emitter.callRel32(writeGateHelperOffset - (emitter.position() + 5));

        // lidt [idtrVaddr]
        emitter.movRaxImm64(dataVaddr + IDTR_OFFSET);
        emitter.emitBytes(0x0F, 0x01, 0x18);             // lidt [rax]

        emitter.popRdi();
        emitter.popRdx();
        emitter.popRcx();
        emitter.popRax();
        emitter.ret();
    }

    /**
     * Emits the preemptive Local APIC timer IRQ stub (vector 32).
     *
     * <p>Saves all 15 GPRs onto the interrupted task's kernel stack (160-byte context frame
     * including hardware-pushed {@code RIP/CS/RFLAGS/RSP/SS}), guarantees 16-byte stack alignment
     * for the System V call into {@code Scheduler.onTimerTick(long currentRsp)}, switches
     * {@code RSP} to the returned task context pointer in {@code RAX}, restores all 15 GPRs,
     * and resumes execution via {@code iretq}.</p>
     */
    public static int emitTimerIrqStub(
            X86Emitter emitter,
            List<NamedCallTarget> namedCallFixups,
            String timerCallbackKey) {
        int offset = emitter.position();
        emitPushAllGprs(emitter);

        if (timerCallbackKey != null) {
            emitter.emitBytes(0x48, 0x89, 0xE7);         // mov rdi, rsp (arg 0 = savedCtxRsp)
            emitter.emitBytes(0x48, 0x83, 0xE4, 0xF0);   // and rsp, -16 (16B System V ABI align)
            int dispPos = emitter.callRel32(0);
            namedCallFixups.add(new NamedCallTarget(dispPos, timerCallbackKey));
            emitter.emitBytes(0x48, 0x89, 0xC4);         // mov rsp, rax (CONTEXT SWITCH!)
        }

        emitPopAllGprs(emitter);
        emitter.iretq();
        return offset;
    }

    /**
     * Emits a safe, non-switching IRQ stub (for unexpected IRQs or APIC spurious vector).
     * Preserves {@code RSP} across 16-byte alignment in {@code r12} (never clobbered by J-AOT).
     */
    public static int emitSafeIrqStub(
            X86Emitter emitter,
            List<NamedCallTarget> namedCallFixups,
            String callbackKey) {
        int offset = emitter.position();
        if (callbackKey == null) {
            emitter.iretq();
            return offset;
        }
        emitPushAllGprs(emitter);
        emitter.emitBytes(0x49, 0x89, 0xE4);             // mov r12, rsp
        emitter.emitBytes(0x48, 0x83, 0xE4, 0xF0);       // and rsp, -16
        int dispPos = emitter.callRel32(0);
        namedCallFixups.add(new NamedCallTarget(dispPos, callbackKey));
        emitter.emitBytes(0x4C, 0x89, 0xE4);             // mov rsp, r12
        emitPopAllGprs(emitter);
        emitter.iretq();
        return offset;
    }

    private static void emitPushAllGprs(X86Emitter emitter) {
        emitter.pushRax();
        emitter.pushRbx();
        emitter.pushRcx();
        emitter.pushRdx();
        emitter.pushRsi();
        emitter.pushRdi();
        emitter.pushRbp();
        emitter.pushR8();
        emitter.pushR9();
        emitter.pushR10();
        emitter.pushR11();
        emitter.emitBytes(0x41, 0x54); // push r12
        emitter.emitBytes(0x41, 0x55); // push r13
        emitter.emitBytes(0x41, 0x56); // push r14
        emitter.emitBytes(0x41, 0x57); // push r15
    }

    private static void emitPopAllGprs(X86Emitter emitter) {
        emitter.emitBytes(0x41, 0x5F); // pop r15
        emitter.emitBytes(0x41, 0x5E); // pop r14
        emitter.emitBytes(0x41, 0x5D); // pop r13
        emitter.emitBytes(0x41, 0x5C); // pop r12
        emitter.popR11();
        emitter.popR10();
        emitter.popR9();
        emitter.popR8();
        emitter.popRbp();
        emitter.popRdi();
        emitter.popRsi();
        emitter.popRdx();
        emitter.popRcx();
        emitter.popRbx();
        emitter.popRax();
    }

    public static long addString(ByteArrayOutputStream rodata, long rodataBaseVaddr, String text) {
        long addr = rodataBaseVaddr + rodata.size();
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        rodata.write(bytes, 0, bytes.length);
        rodata.write(0);
        return addr;
    }

    public record Rel32Patch(int dispOffset, int targetOffset) {
    }

    public record NamedCallTarget(int dispOffset, String key) {
    }

    public record NamedAddrFixup(int imm64Offset, String key) {
    }
}
