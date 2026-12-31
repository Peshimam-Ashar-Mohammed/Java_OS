package org.javaos.aot.compiler;

import java.io.ByteArrayOutputStream;

/**
 * Pure-Java x86_64 machine code emitter following Intel SDM encodings.
 *
 * <p>Provides low-level control, port I/O, stack-frame, integer ALU, branching,
 * COM1 serial formatting, and GDT/IDT descriptor helper emission.</p>
 */
public final class X86Emitter {

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    public int position() {
        return out.size();
    }

    public byte[] toByteArray() {
        return out.toByteArray();
    }

    public void emitByte(int value) {
        out.write(value & 0xFF);
    }

    public void emitBytes(int... values) {
        for (int v : values) {
            emitByte(v);
        }
    }

    public void emitUInt16LE(int value) {
        emitByte(value);
        emitByte(value >>> 8);
    }

    public void emitInt32LE(int value) {
        emitByte(value);
        emitByte(value >>> 8);
        emitByte(value >>> 16);
        emitByte(value >>> 24);
    }

    public void emitInt64LE(long value) {
        emitInt32LE((int) value);
        emitInt32LE((int) (value >>> 32));
    }

    // --- CPU control ---

    public void cli() {
        emitByte(0xFA);
    }

    public void sti() {
        emitByte(0xFB);
    }

    public void hlt() {
        emitByte(0xF4);
    }

    public void int3() {
        emitByte(0xCC);
    }

    public void ret() {
        emitByte(0xC3);
    }

    public void iretq() {
        emitBytes(0x48, 0xCF);
    }

    public void retfq() {
        emitBytes(0x48, 0xCB);
    }

    public void nop() {
        emitByte(0x90);
    }

    // --- Stack & frame ---

    public void pushRbp() {
        emitByte(0x55);
    }

    public void popRbp() {
        emitByte(0x5D);
    }

    public void movRbpRsp() {
        emitBytes(0x48, 0x89, 0xE5);
    }

    public void movRspRbp() {
        emitBytes(0x48, 0x89, 0xEC);
    }

    public void subRspImm32(int imm) {
        emitBytes(0x48, 0x81, 0xEC);
        emitInt32LE(imm);
    }

    public void pushRax() {
        emitByte(0x50);
    }

    public void popRax() {
        emitByte(0x58);
    }

    public void popRcx() {
        emitByte(0x59);
    }

    public void popRdx() {
        emitByte(0x5A);
    }

    public void pushRcx() {
        emitByte(0x51);
    }

    public void pushRdx() {
        emitByte(0x52);
    }

    public void pushRbx() {
        emitByte(0x53);
    }

    public void popRbx() {
        emitByte(0x5B);
    }

    public void pushRsi() {
        emitByte(0x56);
    }

    public void popRsi() {
        emitByte(0x5E);
    }

    public void pushRdi() {
        emitByte(0x57);
    }

    public void popRdi() {
        emitByte(0x5F);
    }

    public void pushR8() {
        emitBytes(0x41, 0x50);
    }

    public void popR8() {
        emitBytes(0x41, 0x58);
    }

    public void pushR9() {
        emitBytes(0x41, 0x51);
    }

    public void popR9() {
        emitBytes(0x41, 0x59);
    }

    public void pushR10() {
        emitBytes(0x41, 0x52);
    }

    public void popR10() {
        emitBytes(0x41, 0x5A);
    }

    public void pushR11() {
        emitBytes(0x41, 0x53);
    }

    public void popR11() {
        emitBytes(0x41, 0x5B);
    }

    // --- Moves ---

    public void movDxImm16(int port) {
        emitBytes(0x66, 0xBA);
        emitUInt16LE(port);
    }

    public void movAlImm8(int value) {
        emitBytes(0xB0, value);
    }

    public void movEaxImm32(int value) {
        emitByte(0xB8);
        emitInt32LE(value);
    }

    public void movRaxImm64(long value) {
        emitBytes(0x48, 0xB8);
        emitInt64LE(value);
    }

    public void movRcxImm64(long value) {
        emitBytes(0x48, 0xB9);
        emitInt64LE(value);
    }

    public void movRdxImm64(long value) {
        emitBytes(0x48, 0xBA);
        emitInt64LE(value);
    }

    public void movRdiImm64(long value) {
        emitBytes(0x48, 0xBF);
        emitInt64LE(value);
    }

    public void movRsiImm64(long value) {
        emitBytes(0x48, 0xBE);
        emitInt64LE(value);
    }

    public void movR8Imm64(long value) {
        emitBytes(0x49, 0xB8);
        emitInt64LE(value);
    }

    /** {@code mov [rbp + disp32], rax} (64-bit store) */
    public void storeLocalRax(int disp32) {
        emitBytes(0x48, 0x89, 0x85);
        emitInt32LE(disp32);
    }

    /** {@code mov rax, [rbp + disp32]} (64-bit load) */
    public void loadLocalRax(int disp32) {
        emitBytes(0x48, 0x8B, 0x85);
        emitInt32LE(disp32);
    }

    /** Copies System V incoming 64-bit arg register index {@code 0..5} into local slot {@code [rbp+disp32]}. */
    public void storeArg64ToLocal(int argIndex, int disp32) {
        switch (argIndex) {
            case 0 -> emitBytes(0x48, 0x89, 0xBD);  // rdi
            case 1 -> emitBytes(0x48, 0x89, 0xB5);  // rsi
            case 2 -> emitBytes(0x48, 0x89, 0x95);  // rdx
            case 3 -> emitBytes(0x48, 0x89, 0x8D);  // rcx
            case 4 -> emitBytes(0x4C, 0x89, 0x85);  // r8
            case 5 -> emitBytes(0x4C, 0x89, 0x8D);  // r9
            default -> throw new IllegalArgumentException("Supported arg index is 0..5, got " + argIndex);
        }
        emitInt32LE(disp32);
    }

    /** Moves 64-bit {@code rax} into System V outgoing arg register {@code 0..5}. */
    public void movArg64FromRax(int argIndex) {
        switch (argIndex) {
            case 0 -> emitBytes(0x48, 0x89, 0xC7);  // mov rdi, rax
            case 1 -> emitBytes(0x48, 0x89, 0xC6);  // mov rsi, rax
            case 2 -> emitBytes(0x48, 0x89, 0xC2);  // mov rdx, rax
            case 3 -> emitBytes(0x48, 0x89, 0xC1);  // mov rcx, rax
            case 4 -> emitBytes(0x49, 0x89, 0xC0);  // mov r8, rax
            case 5 -> emitBytes(0x49, 0x89, 0xC1);  // mov r9, rax
            default -> throw new IllegalArgumentException("Supported arg index is 0..5, got " + argIndex);
        }
    }

    // --- 64-bit Integer ALU (left in RAX, right in RCX, result in RAX) ---

    public void addRaxRcx() {
        emitBytes(0x48, 0x01, 0xC8);
    }

    public void subRaxRcx() {
        emitBytes(0x48, 0x29, 0xC8);
    }

    public void imulRaxRcx() {
        emitBytes(0x48, 0x0F, 0xAF, 0xC1);
    }

    public void idivRaxRcx() {
        emitBytes(0x48, 0x99, 0x48, 0xF7, 0xF9); // cqo; idiv rcx
    }

    public void iremRaxRcx() {
        emitBytes(0x48, 0x99, 0x48, 0xF7, 0xF9, 0x48, 0x89, 0xD0); // cqo; idiv rcx; mov rax, rdx
    }

    public void negRax() {
        emitBytes(0x48, 0xF7, 0xD8);
    }

    public void andRaxRcx() {
        emitBytes(0x48, 0x21, 0xC8);
    }

    public void orRaxRcx() {
        emitBytes(0x48, 0x09, 0xC8);
    }

    public void xorRaxRcx() {
        emitBytes(0x48, 0x31, 0xC8);
    }

    public void shlRaxCl() {
        emitBytes(0x48, 0xD3, 0xE0);
    }

    public void sarRaxCl() {
        emitBytes(0x48, 0xD3, 0xF8);
    }

    public void shrRaxCl() {
        emitBytes(0x48, 0xD3, 0xE8);
    }

    /** Sign-extends 32-bit {@code eax} to 64-bit {@code rax} ({@code cdqe}). */
    public void cdqe() {
        emitBytes(0x48, 0x98);
    }

    /**
     * Emits JVM {@code lcmp}: compares left ({@code rax}) and right ({@code rcx}) signed 64-bit,
     * leaves {@code -1}, {@code 0}, or {@code +1} in {@code eax}.
     */
    public void emitLcmpRaxRcx() {
        emitBytes(0x48, 0x39, 0xC8);             // cmp rax, rcx (3B)
        emitBytes(0x0F, 0x9F, 0xC0);             // setg al (3B)
        emitBytes(0x0F, 0x9C, 0xC1);             // setl cl (3B)
        emitBytes(0x0F, 0xB6, 0xC0);             // movzx eax, al (3B)
        emitBytes(0x0F, 0xB6, 0xC9);             // movzx ecx, cl (3B)
        emitBytes(0x29, 0xC8);                   // sub eax, ecx (2B) -> +1 if >, 0 if ==, -1 if <
    }

    /** {@code mov [rbp + disp32], eax} */
    public void storeLocalEax(int disp32) {
        emitBytes(0x89, 0x85);
        emitInt32LE(disp32);
    }

    /** {@code mov eax, [rbp + disp32]} */
    public void loadLocalEax(int disp32) {
        emitBytes(0x8B, 0x85);
        emitInt32LE(disp32);
    }

    /** Copies System V incoming {@code int} arg index {@code 0..5} into local slot {@code [rbp+disp32]}. */
    public void storeArgToLocal(int argIndex, int disp32) {
        switch (argIndex) {
            case 0 -> emitBytes(0x89, 0xBD);        // edi
            case 1 -> emitBytes(0x89, 0xB5);        // esi
            case 2 -> emitBytes(0x89, 0x95);        // edx
            case 3 -> emitBytes(0x89, 0x8D);        // ecx
            case 4 -> emitBytes(0x44, 0x89, 0x85);  // r8d
            case 5 -> emitBytes(0x44, 0x89, 0x8D);  // r9d
            default -> throw new IllegalArgumentException("Supported arg index is 0..5, got " + argIndex);
        }
        emitInt32LE(disp32);
    }

    /** Moves {@code eax} into System V outgoing {@code int} arg register {@code 0..5}. */
    public void movArgFromEax(int argIndex) {
        switch (argIndex) {
            case 0 -> emitBytes(0x89, 0xC7);        // mov edi, eax
            case 1 -> emitBytes(0x89, 0xC6);        // mov esi, eax
            case 2 -> emitBytes(0x89, 0xC2);        // mov edx, eax
            case 3 -> emitBytes(0x89, 0xC1);        // mov ecx, eax
            case 4 -> emitBytes(0x41, 0x89, 0xC0);  // mov r8d, eax
            case 5 -> emitBytes(0x41, 0x89, 0xC1);  // mov r9d, eax
            default -> throw new IllegalArgumentException("Supported arg index is 0..5, got " + argIndex);
        }
    }

    /** {@code add dword ptr [rbp + disp32], imm32} */
    public void addLocalImm32(int disp32, int imm) {
        emitBytes(0x81, 0x85);
        emitInt32LE(disp32);
        emitInt32LE(imm);
    }

    // --- 32-bit Integer ALU (left in EAX, right in ECX, result in EAX) ---

    public void addEaxEcx() {
        emitBytes(0x01, 0xC8);
    }

    public void subEaxEcx() {
        emitBytes(0x29, 0xC8);
    }

    public void imulEaxEcx() {
        emitBytes(0x0F, 0xAF, 0xC1);
    }

    public void idivEaxEcx() {
        emitBytes(0x99, 0xF7, 0xF9); // cdq; idiv ecx
    }

    public void iremEaxEcx() {
        emitBytes(0x99, 0xF7, 0xF9, 0x89, 0xD0); // cdq; idiv ecx; mov eax, edx
    }

    public void negEax() {
        emitBytes(0xF7, 0xD8);
    }

    public void andEaxEcx() {
        emitBytes(0x21, 0xC8);
    }

    public void orEaxEcx() {
        emitBytes(0x09, 0xC8);
    }

    public void xorEaxEcx() {
        emitBytes(0x31, 0xC8);
    }

    public void shlEaxCl() {
        emitBytes(0xD3, 0xE0);
    }

    public void sarEaxCl() {
        emitBytes(0xD3, 0xF8);
    }

    public void shrEaxCl() {
        emitBytes(0xD3, 0xE8);
    }

    public void testEaxEax() {
        emitBytes(0x85, 0xC0);
    }

    public void cmpEaxEcx() {
        emitBytes(0x39, 0xC8);
    }

    // --- Port I/O ---

    public void outDxAl() {
        emitByte(0xEE);
    }

    public void inAlDx() {
        emitByte(0xEC);
    }

    // --- Branches & Calls (return patch offset of rel32 displacement) ---

    public int callRel32(int relativeOffset) {
        emitByte(0xE8);
        int patchPos = position();
        emitInt32LE(relativeOffset);
        return patchPos;
    }

    public int jmpRel32(int relativeOffset) {
        emitByte(0xE9);
        int patchPos = position();
        emitInt32LE(relativeOffset);
        return patchPos;
    }

    /** Emits conditional {@code jcc rel32} using the second opcode byte (e.g. {@code 0x84} for {@code je}). */
    public int jccRel32(int condOp2, int relativeOffset) {
        emitBytes(0x0F, condOp2);
        int patchPos = position();
        emitInt32LE(relativeOffset);
        return patchPos;
    }

    /** Emits {@code cli; hlt; jmp -3} safe infinite halt loop. */
    public void emitInfiniteHalt() {
        cli();
        hlt();
        emitBytes(0xEB, 0xFD);
    }

    public void emitPortOutByte(int port, int value) {
        movDxImm16(port);
        movAlImm8(value);
        outDxAl();
    }

    /** Emits standard COM1 (0x3F8) UART 16550 initialization sequence (38400 8N1, FIFO enabled). */
    public void emitCom1Init() {
        final int com1 = 0x3F8;
        emitPortOutByte(com1 + 1, 0x00); // Disable interrupts
        emitPortOutByte(com1 + 3, 0x80); // Enable DLAB
        emitPortOutByte(com1, 0x03);     // Divisor low byte (38400 baud)
        emitPortOutByte(com1 + 1, 0x00); // Divisor high byte
        emitPortOutByte(com1 + 3, 0x03); // 8 bits, no parity, 1 stop bit
        emitPortOutByte(com1 + 2, 0xC7); // Enable FIFO, clear, 14-byte threshold
        emitPortOutByte(com1 + 4, 0x0B); // IRQs enabled, RTS/DSR set
    }

    /**
     * Emits a register-preserving helper writing one byte in {@code AL} to COM1 ({@code 0x3F8}).
     */
    public void emitCom1WriteByteRoutine() {
        pushRax();
        pushRdx();
        pushRcx();
        emitBytes(0x88, 0xC1);             // mov cl, al (preserve byte)

        // wait_thr:
        movDxImm16(0x3FD);                 // 4 bytes
        inAlDx();                          // 1 byte
        emitBytes(0xA8, 0x20);             // 2 bytes: test al, 0x20
        emitBytes(0x74, 0xFB);             // 2 bytes: jz wait_thr (-5)

        movDxImm16(0x3F8);                 // 4 bytes
        emitBytes(0x88, 0xC8);             // 2 bytes: mov al, cl
        outDxAl();                         // 1 byte

        popRcx();
        popRdx();
        popRax();
        ret();
    }

    /**
     * Emits a register-preserving helper writing a NUL-terminated string in {@code RSI} to COM1 ({@code 0x3F8}).
     */
    public void emitCom1WriteStringRoutine() {
        pushRax();
        pushRbx();
        pushRdx();
        pushRsi();

        // load_loop:
        emitBytes(0x8A, 0x1E);             // mov bl, byte ptr [rsi]
        emitBytes(0x84, 0xDB);             // test bl, bl
        emitBytes(0x74, 0x15);             // jz done (+21 bytes)

        // wait_thr:
        movDxImm16(0x3FD);                 // 4 bytes
        inAlDx();                          // 1 byte
        emitBytes(0xA8, 0x20);             // 2 bytes
        emitBytes(0x74, 0xFB);             // 2 bytes

        // send byte:
        movDxImm16(0x3F8);                 // 4 bytes
        emitBytes(0x88, 0xD8);             // 2 bytes: mov al, bl
        outDxAl();                         // 1 byte
        emitBytes(0x48, 0xFF, 0xC6);       // 3 bytes: inc rsi
        emitBytes(0xEB, 0xE5);             // 2 bytes: jmp load_loop (-27)

        // done:
        popRsi();
        popRdx();
        popRbx();
        popRax();
        ret();
    }

    /** Patches a little-endian 32-bit value directly inside an emitted byte array. */
    public static void patchInt32LE(byte[] code, int offset, int value) {
        code[offset] = (byte) value;
        code[offset + 1] = (byte) (value >>> 8);
        code[offset + 2] = (byte) (value >>> 16);
        code[offset + 3] = (byte) (value >>> 24);
    }

    /** Patches a single signed 8-bit branch displacement inside an emitted byte array. */
    public static void patchInt8(byte[] code, int offset, int value) {
        if (value < -128 || value > 127) {
            throw new IllegalArgumentException("rel8 displacement out of range: " + value);
        }
        code[offset] = (byte) value;
    }

    private void patchCallTo(int targetOffset) {
        int nextRip = position() + 5;
        callRel32(targetOffset - nextRip);
    }

    /**
     * Emits {@code com1_write_hex64} (value in {@code RAX}) calling {@code writeByteOffset}.
     * Fixed relative byte offsets verified with {@code objdump}.
     */
    public void emitCom1WriteHex64(int writeByteOffset) {
        pushRax();
        pushRbx();
        pushRcx();

        emitBytes(0x48, 0x89, 0xC3);             // mov rbx, rax
        movAlImm8('0');
        patchCallTo(writeByteOffset);
        movAlImm8('x');
        patchCallTo(writeByteOffset);

        emitBytes(0xB9, 16, 0, 0, 0);            // mov ecx, 16
        int loopStart = position();
        emitBytes(0x48, 0xC1, 0xC3, 4);          // rol rbx, 4 (4B)
        emitBytes(0x89, 0xD8);                   // mov eax, ebx (2B)
        emitBytes(0x83, 0xE0, 0x0F);             // and eax, 0x0F (3B)
        emitBytes(0x3C, 0x0A);                   // cmp al, 10 (2B)
        emitBytes(0x72, 0x04);                   // jb digit (+4 -> skips 2B add + 2B jmp)
        emitBytes(0x04, 'A' - 10);               // add al, 55 (2B)
        emitBytes(0xEB, 0x02);                   // jmp emit (+2 -> skips 2B add)
        emitBytes(0x04, '0');                    // add al, '0' (2B)
        patchCallTo(writeByteOffset);            // call writeByte (5B)
        emitBytes(0xFF, 0xC9);                   // dec ecx (2B)
        int backRel = loopStart - (position() + 2);
        emitBytes(0x75, backRel & 0xFF);         // jnz loopStart

        popRcx();
        popRbx();
        popRax();
        ret();
    }

    /**
     * Emits {@code com1_write_hex32} (value in {@code EAX}) calling {@code writeByteOffset}.
     */
    public void emitCom1WriteHex32(int writeByteOffset) {
        pushRax();
        pushRbx();
        pushRcx();

        emitBytes(0x89, 0xC3);                   // mov ebx, eax
        movAlImm8('0');
        patchCallTo(writeByteOffset);
        movAlImm8('x');
        patchCallTo(writeByteOffset);

        emitBytes(0xB9, 8, 0, 0, 0);             // mov ecx, 8
        int loopStart = position();
        emitBytes(0xC1, 0xC3, 4);                // rol ebx, 4 (3B)
        emitBytes(0x89, 0xD8);                   // mov eax, ebx (2B)
        emitBytes(0x83, 0xE0, 0x0F);             // and eax, 0x0F (3B)
        emitBytes(0x3C, 0x0A);                   // cmp al, 10 (2B)
        emitBytes(0x72, 0x04);                   // jb digit (+4)
        emitBytes(0x04, 'A' - 10);               // add al, 55 (2B)
        emitBytes(0xEB, 0x02);                   // jmp emit (+2)
        emitBytes(0x04, '0');                    // add al, '0' (2B)
        patchCallTo(writeByteOffset);            // call writeByte (5B)
        emitBytes(0xFF, 0xC9);                   // dec ecx (2B)
        int backRel = loopStart - (position() + 2);
        emitBytes(0x75, backRel & 0xFF);         // jnz loopStart

        popRcx();
        popRbx();
        popRax();
        ret();
    }

    /**
     * Emits {@code com1_write_uint64_dec} (unsigned 64-bit value in {@code RAX}) calling {@code writeByteOffset}.
     * Uses 16-byte stack scratch buffer; zero heap allocations.
     */
    public void emitCom1WriteUInt64Dec(int writeByteOffset) {
        pushRax();
        pushRbx();
        pushRcx();
        pushRdx();
        pushRsi();

        // Reserve 32 bytes for decimal digits (max 20 digits for uint64)
        emitBytes(0x48, 0x83, 0xEC, 0x20);       // sub rsp, 32
        emitBytes(0x48, 0x8D, 0x74, 0x24, 0x1F); // lea rsi, [rsp+31] (end of buffer)
        emitBytes(0x31, 0xC9);                   // xor ecx, ecx (digit count = 0)
        emitBytes(0x48, 0xC7, 0xC3, 10, 0, 0, 0);// mov rbx, 10

        // do { rdx=0; div rbx; *rsi-- = '0'+dl; ecx++; } while (rax != 0)
        int divLoop = position();
        emitBytes(0x31, 0xD2);                   // xor edx, edx (2B)
        emitBytes(0x48, 0xF7, 0xF3);             // div rbx (3B)
        emitBytes(0x80, 0xC2, '0');              // add dl, '0' (3B)
        emitBytes(0x88, 0x16);                   // mov [rsi], dl (2B)
        emitBytes(0x48, 0xFF, 0xCE);             // dec rsi (3B)
        emitBytes(0xFF, 0xC1);                   // inc ecx (2B)
        emitBytes(0x48, 0x85, 0xC0);             // test rax, rax (3B)
        int backDiv = divLoop - (position() + 2);
        emitBytes(0x75, backDiv & 0xFF);         // jnz divLoop

        // print_loop: inc rsi; mov al, [rsi]; call writeByte; dec ecx; jnz print_loop
        int printLoop = position();
        emitBytes(0x48, 0xFF, 0xC6);             // inc rsi (3B)
        emitBytes(0x8A, 0x06);                   // mov al, [rsi] (2B)
        patchCallTo(writeByteOffset);            // call writeByte (5B)
        emitBytes(0xFF, 0xC9);                   // dec ecx (2B)
        int backPrint = printLoop - (position() + 2);
        emitBytes(0x75, backPrint & 0xFF);       // jnz printLoop

        emitBytes(0x48, 0x83, 0xC4, 0x20);       // add rsp, 32
        popRsi();
        popRdx();
        popRcx();
        popRbx();
        popRax();
        ret();
    }

    /** Emits signed 32-bit decimal print using exact verified displacement ({@code 16} bytes). */
    public void emitCom1WriteInt32DecExact(int writeByteOffset, int writeUInt64DecOffset) {
        pushRax();
        pushRbx();
        emitBytes(0x48, 0x98);                   // cdqe
        emitBytes(0x48, 0x85, 0xC0);             // test rax, rax
        emitBytes(0x79, 16);                     // jns positive (+16 bytes)
        emitBytes(0x48, 0x89, 0xC3);             // mov rbx, rax (3B)
        movAlImm8('-');                          // 2B
        patchCallTo(writeByteOffset);            // 5B
        emitBytes(0x48, 0x89, 0xD8);             // mov rax, rbx (3B)
        emitBytes(0x48, 0xF7, 0xD8);             // neg rax (3B)
        // positive:
        patchCallTo(writeUInt64DecOffset);
        popRbx();
        popRax();
        ret();
    }

    /** Exact {@code load_gdt} routine with verified RIP-relative displacement. */
    public void emitLoadGdtRoutineExact(long gdtrVaddr) {
        pushRax();
        movRaxImm64(gdtrVaddr);
        emitBytes(0x0F, 0x01, 0x10);             // lgdt [rax]

        // Far reload of CS = 0x08
        emitBytes(0x6A, 0x08);                               // push 0x08
        emitBytes(0x48, 0x8D, 0x05, 0x03, 0x00, 0x00, 0x00); // lea rax, [rip + 3]
        emitBytes(0x50);                                     // push rax (1B)
        retfq();                                             // retfq (2B)

        // reloaded:
        emitBytes(0x66, 0xB8, 0x10, 0x00);       // mov ax, 0x10 (kernel data selector)
        emitBytes(0x8E, 0xD8);                   // mov ds, ax
        emitBytes(0x8E, 0xC0);                   // mov es, ax
        emitBytes(0x8E, 0xE0);                   // mov fs, ax
        emitBytes(0x8E, 0xE8);                   // mov gs, ax
        emitBytes(0x8E, 0xD0);                   // mov ss, ax

        popRax();
        ret();
    }
}
