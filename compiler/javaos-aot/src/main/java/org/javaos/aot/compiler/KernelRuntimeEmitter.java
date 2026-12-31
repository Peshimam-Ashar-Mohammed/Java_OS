package org.javaos.aot.compiler;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Emits low-level x86_64 kernel runtime tables (64-bit GDT, 256-entry IDT),
 * CPU exception handlers, and Limine boot diagnostic routines.
 *
 * <p>Layout of {@code .data} segment at {@code dataVaddr}:</p>
 * <pre>
 *   0x000 (40B):  GDT (null, 0x08 kcode, 0x10 kdata, 0x18 ucode, 0x20 udata)
 *   0x028 (10B):  GDTR (limit=39, base=dataVaddr)
 *   0x032 (6B):   alignment padding
 *   0x038 (10B):  IDTR (limit=4095, base=dataVaddr + 0x050)
 *   0x042 (14B):  alignment padding
 *   0x050 (4096B): IDT (256 x 16-byte 64-bit interrupt gates)
 * </pre>
 */
public final class KernelRuntimeEmitter {

    public static final int GDT_OFFSET = 0x000;
    public static final int GDT_SIZE = 40;
    public static final int GDTR_OFFSET = 0x028;
    public static final int IDTR_OFFSET = 0x038;
    public static final int IDT_OFFSET = 0x050;
    public static final int IDT_SIZE = 256 * 16;
    public static final int DATA_SECTION_SIZE = IDT_OFFSET + IDT_SIZE;

    public static final int KERNEL_CODE_SELECTOR = 0x08;
    public static final int KERNEL_DATA_SELECTOR = 0x10;

    private KernelRuntimeEmitter() {
    }

    /**
     * Builds the initial {@code .data} section containing the 64-bit GDT, GDTR, IDTR,
     * and zeroed 256-entry IDT (populated at runtime by {@code load_idt}).
     */
    public static byte[] buildInitialDataSection(long dataVaddr) {
        ByteBuffer buf = ByteBuffer.allocate(DATA_SECTION_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        // GDT entries (Intel SDM Vol. 3A 3.4.5, long mode descriptors)
        buf.putLong(0x0000_0000_0000_0000L); // 0x00: null
        buf.putLong(0x00AF_9A00_0000_FFFFL); // 0x08: kernel code (64-bit L=1, DPL=0, RX)
        buf.putLong(0x00CF_9200_0000_FFFFL); // 0x10: kernel data (DPL=0, RW)
        buf.putLong(0x00AF_FA00_0000_FFFFL); // 0x18: user code   (64-bit L=1, DPL=3, RX)
        buf.putLong(0x00CF_F200_0000_FFFFL); // 0x20: user data   (DPL=3, RW)

        // GDTR at 0x028
        buf.position(GDTR_OFFSET);
        buf.putShort((short) (GDT_SIZE - 1));
        buf.putLong(dataVaddr + GDT_OFFSET);

        // IDTR at 0x038
        buf.position(IDTR_OFFSET);
        buf.putShort((short) (IDT_SIZE - 1));
        buf.putLong(dataVaddr + IDT_OFFSET);

        return buf.array();
    }

    /**
     * Emits {@code load_idt}: populates all 256 64-bit IDT gates (vectors 0..31 wired to
     * {@code bpHandlerVaddr} for vector 3 and {@code fatalHandlerVaddr} for all other vectors,
     * with vectors 32..255 wired to {@code defaultHandlerVaddr}) and executes {@code lidt}.
     */
    public static void emitLoadIdtRoutine(
            X86Emitter emitter,
            long dataVaddr,
            long bpHandlerVaddr,
            long fatalHandlerVaddr,
            long defaultHandlerVaddr,
            int writeGateHelperOffset) {

        emitter.pushRax();
        emitter.pushRbx();
        emitter.pushRcx();
        emitter.pushRdi();

        long idtVaddr = dataVaddr + IDT_OFFSET;

        // Fill vectors 0..255 with default trap/fault handler
        emitter.movRdiImm64(idtVaddr);
        emitter.movRaxImm64(fatalHandlerVaddr);
        emitter.emitBytes(0xB9, 0x00, 0x01, 0x00, 0x00); // mov ecx, 256
        int loopTop = emitter.position();
        int nextRip = emitter.position() + 5;
        emitter.callRel32(writeGateHelperOffset - nextRip);
        emitter.emitBytes(0x48, 0x83, 0xC7, 16);         // add rdi, 16
        emitter.emitBytes(0xFF, 0xC9);                   // dec ecx
        int rel = loopTop - (emitter.position() + 2);
        emitter.emitBytes(0x75, rel & 0xFF);             // jnz loopTop

        // Override vector 3 (#BP breakpoint) with resumable handler
        emitter.movRdiImm64(idtVaddr + 3L * 16L);
        emitter.movRaxImm64(bpHandlerVaddr);
        emitter.callRel32(writeGateHelperOffset - (emitter.position() + 5));

        // Override vectors 32..255 (IRQs / spurious) with default resumable stub
        emitter.movRdiImm64(idtVaddr + 32L * 16L);
        emitter.movRaxImm64(defaultHandlerVaddr);
        emitter.emitBytes(0xB9, 224, 0, 0, 0);           // mov ecx, 224
        int loopIrq = emitter.position();
        emitter.callRel32(writeGateHelperOffset - (emitter.position() + 5));
        emitter.emitBytes(0x48, 0x83, 0xC7, 16);         // add rdi, 16
        emitter.emitBytes(0xFF, 0xC9);                   // dec ecx
        int relIrq = loopIrq - (emitter.position() + 2);
        emitter.emitBytes(0x75, relIrq & 0xFF);          // jnz loopIrq

        // lidt [idtrVaddr]
        emitter.movRaxImm64(dataVaddr + IDTR_OFFSET);
        emitter.emitBytes(0x0F, 0x01, 0x18);             // lidt [rax]

        emitter.popRdi();
        emitter.popRcx();
        emitter.popRbx();
        emitter.popRax();
        emitter.ret();
    }

    /**
     * Emits helper {@code write_idt_gate(rdi = gatePtr, rax = handlerAddr)}.
     * Writes a 16-byte 64-bit Interrupt Gate (selector=0x08, IST=0, type_attr=0x8E).
     */
    public static void emitWriteIdtGateHelper(X86Emitter emitter) {
        emitter.pushRax();
        emitter.pushRbx();
        emitter.emitBytes(0x48, 0x89, 0xC3);             // mov rbx, rax
        emitter.emitBytes(0x66, 0x89, 0x1F);             // mov word ptr [rdi + 0], bx (offset low)
        emitter.emitBytes(0x66, 0xC7, 0x47, 0x02, KERNEL_CODE_SELECTOR, 0x00); // selector = 0x08
        emitter.emitBytes(0xC6, 0x47, 0x04, 0x00);       // IST = 0
        emitter.emitBytes(0xC6, 0x47, 0x05, 0x8E);       // type_attr = P=1, DPL=0, Interrupt Gate (0xE)
        emitter.emitBytes(0x48, 0xC1, 0xEB, 16);         // shr rbx, 16
        emitter.emitBytes(0x66, 0x89, 0x5F, 0x06);       // mov word ptr [rdi + 6], bx (offset mid)
        emitter.emitBytes(0x48, 0xC1, 0xEB, 16);         // shr rbx, 16
        emitter.emitBytes(0x89, 0x5F, 0x08);             // mov dword ptr [rdi + 8], ebx (offset high)
        emitter.emitBytes(0xC7, 0x47, 0x0C, 0x00, 0x00, 0x00, 0x00); // reserved = 0
        emitter.popRbx();
        emitter.popRax();
        emitter.ret();
    }

    /**
     * Emits resumable {@code #BP} (vector 3) handler printing diagnostic line + faulting RIP over COM1.
     */
    public static void emitBreakpointHandler(
            X86Emitter emitter,
            long bpMsgVaddr,
            long crlfVaddr,
            int writeStringOffset,
            int writeHex64Offset) {

        emitter.pushRax();
        emitter.pushRsi();

        emitter.movRsiImm64(bpMsgVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));

        // Faulting RIP sits at [rsp + 16] (above pushed rax + rsi)
        emitter.emitBytes(0x48, 0x8B, 0x44, 0x24, 0x10); // mov rax, [rsp + 16]
        emitter.callRel32(writeHex64Offset - (emitter.position() + 5));

        emitter.movRsiImm64(crlfVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));

        emitter.popRsi();
        emitter.popRax();
        emitter.iretq();
    }

    /**
     * Emits fatal CPU exception handler printing diagnostic header + CR2 + RIP then halting cleanly.
     */
    public static void emitFatalExceptionHandler(
            X86Emitter emitter,
            long fatalMsgVaddr,
            long cr2MsgVaddr,
            long crlfVaddr,
            int writeStringOffset,
            int writeHex64Offset) {

        emitter.cli();
        emitter.movRsiImm64(fatalMsgVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));

        emitter.emitBytes(0x48, 0x8B, 0x04, 0x24);       // mov rax, [rsp] (RIP or error code)
        emitter.callRel32(writeHex64Offset - (emitter.position() + 5));

        emitter.movRsiImm64(cr2MsgVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));

        emitter.emitBytes(0x0F, 0x20, 0xD0);             // mov rax, cr2
        emitter.callRel32(writeHex64Offset - (emitter.position() + 5));

        emitter.movRsiImm64(crlfVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));

        emitter.emitInfiniteHalt();
    }

    /**
     * Emits {@code print_limine_info}: inspects the REAL Limine HHDM and Memmap responses
     * plus active {@code CR3} (PML4 physical address) and logs formatted stats over COM1.
     */
    public static void emitPrintLimineInfoRoutine(
            X86Emitter emitter,
            long limineVaddr,
            long hhdmLabelVaddr,
            long cr3LabelVaddr,
            long memEntriesLabelVaddr,
            long memUsableLabelVaddr,
            long mibSuffixVaddr,
            long crlfVaddr,
            int writeStringOffset,
            int writeHex64Offset,
            int writeUInt64DecOffset,
            java.util.List<Rel32Patch> patches) {

        emitter.pushRax();
        emitter.pushRbx();
        emitter.pushRcx();
        emitter.pushRdx();
        emitter.pushRsi();
        emitter.pushRdi();
        emitter.pushR8();
        emitter.pushR9();

        // 1. Print CR3 (active PML4 page-table root)
        emitter.movRsiImm64(cr3LabelVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
        emitter.emitBytes(0x0F, 0x20, 0xD8);             // mov rax, cr3
        emitter.callRel32(writeHex64Offset - (emitter.position() + 5));
        emitter.movRsiImm64(crlfVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));

        // 2. Print HHDM offset from limine_hhdm_request.response
        emitter.movRaxImm64(limineVaddr + LimineProtocol.HHDM_RESPONSE_PTR_OFFSET);
        emitter.emitBytes(0x48, 0x8B, 0x00);             // mov rax, [rax] (response ptr)
        emitter.emitBytes(0x48, 0x85, 0xC0);             // test rax, rax
        int jzNoHhdm = emitter.jccRel32(0x84, 0);
        emitter.movRsiImm64(hhdmLabelVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
        emitter.emitBytes(0x48, 0x8B, 0x40, 0x08);       // mov rax, [rax + 8] (offset)
        emitter.callRel32(writeHex64Offset - (emitter.position() + 5));
        emitter.movRsiImm64(crlfVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
        int afterHhdm = emitter.position();
        patches.add(new Rel32Patch(jzNoHhdm, afterHhdm));

        // 3. Print Limine memmap entry count & total usable MiB
        emitter.movRaxImm64(limineVaddr + LimineProtocol.MEMMAP_RESPONSE_PTR_OFFSET);
        emitter.emitBytes(0x48, 0x8B, 0x00);             // mov rax, [rax] (memmap response ptr)
        emitter.emitBytes(0x48, 0x85, 0xC0);             // test rax, rax
        int jzNoMap = emitter.jccRel32(0x84, 0);

        emitter.emitBytes(0x48, 0x8B, 0x48, 0x08);       // mov rcx, [rax + 8] (entry_count)
        emitter.emitBytes(0x48, 0x8B, 0x70, 0x10);       // mov rsi, [rax + 16] (entries**)

        emitter.pushRsi();
        emitter.movRsiImm64(memEntriesLabelVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
        emitter.emitBytes(0x48, 0x89, 0xC8);             // mov rax, rcx
        emitter.callRel32(writeUInt64DecOffset - (emitter.position() + 5));
        emitter.movRsiImm64(crlfVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
        emitter.popRsi();

        // Sum usable bytes into r8 (type == 0 == LIMINE_MEMMAP_USABLE)
        emitter.emitBytes(0x4D, 0x31, 0xC0);             // xor r8, r8 (totalUsableBytes)
        emitter.emitBytes(0x48, 0x85, 0xC9);             // test rcx, rcx
        int jzLoopDone = emitter.jccRel32(0x84, 0);

        int entryLoop = emitter.position();
        emitter.emitBytes(0x48, 0x8B, 0x3E);             // mov rdi, [rsi] (entry*)
        emitter.emitBytes(0x48, 0x8B, 0x57, 0x10);       // mov rdx, [rdi + 16] (type)
        emitter.emitBytes(0x48, 0x85, 0xD2);             // test rdx, rdx
        emitter.emitBytes(0x75, 0x04);                   // jnz skip_add (+4)
        emitter.emitBytes(0x4C, 0x03, 0x47, 0x08);       // add r8, [rdi + 8] (length, 4B)
        emitter.emitBytes(0x48, 0x83, 0xC6, 0x08);       // add rsi, 8
        emitter.emitBytes(0x48, 0xFF, 0xC9);             // dec rcx
        int backRel = entryLoop - (emitter.position() + 2);
        emitter.emitBytes(0x75, backRel & 0xFF);         // jnz entryLoop

        int loopDone = emitter.position();
        patches.add(new Rel32Patch(jzLoopDone, loopDone));

        emitter.movRsiImm64(memUsableLabelVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));
        emitter.emitBytes(0x4C, 0x89, 0xC0);             // mov rax, r8
        emitter.emitBytes(0x48, 0xC1, 0xE8, 20);         // shr rax, 20 (bytes -> MiB)
        emitter.callRel32(writeUInt64DecOffset - (emitter.position() + 5));
        emitter.movRsiImm64(mibSuffixVaddr);
        emitter.callRel32(writeStringOffset - (emitter.position() + 5));

        int afterMap = emitter.position();
        patches.add(new Rel32Patch(jzNoMap, afterMap));

        emitter.popR9();
        emitter.popR8();
        emitter.popRdi();
        emitter.popRsi();
        emitter.popRdx();
        emitter.popRcx();
        emitter.popRbx();
        emitter.popRax();
        emitter.ret();
    }

    /** Adds a NUL-terminated UTF-8 string to {@code rodata} and returns its virtual address. */
    public static long addString(ByteArrayOutputStream rodata, long rodataBaseVaddr, String text) {
        long addr = rodataBaseVaddr + rodata.size();
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        rodata.write(bytes, 0, bytes.length);
        rodata.write(0);
        return addr;
    }

    public record Rel32Patch(int dispOffset, int targetOffset) {
    }
}
