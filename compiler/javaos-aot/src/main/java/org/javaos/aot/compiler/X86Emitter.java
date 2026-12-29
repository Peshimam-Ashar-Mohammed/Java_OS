package org.javaos.aot.compiler;

import java.io.ByteArrayOutputStream;

/**
 * Minimal pure-Java x86_64 machine code emitter following the Intel SDM encodings.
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

    /** {@code cli} (disable maskable interrupts). */
    public void cli() {
        emitByte(0xFA);
    }

    /** {@code sti} (enable maskable interrupts). */
    public void sti() {
        emitByte(0xFB);
    }

    /** {@code hlt} (halt until next interrupt). */
    public void hlt() {
        emitByte(0xF4);
    }

    /** {@code ret} (near return). */
    public void ret() {
        emitByte(0xC3);
    }

    /** {@code mov dx, imm16} ({@code 66 BA iw}). */
    public void movDxImm16(int port) {
        emitBytes(0x66, 0xBA);
        emitUInt16LE(port);
    }

    /** {@code mov al, imm8} ({@code B0 ib}). */
    public void movAlImm8(int value) {
        emitBytes(0xB0, value);
    }

    /** {@code mov rsi, imm64} ({@code 48 BE io}). */
    public void movRsiImm64(long value) {
        emitBytes(0x48, 0xBE);
        emitInt64LE(value);
    }

    /** {@code out dx, al} ({@code EE}). */
    public void outDxAl() {
        emitByte(0xEE);
    }

    /** {@code in al, dx} ({@code EC}). */
    public void inAlDx() {
        emitByte(0xEC);
    }

    /** {@code call rel32} ({@code E8 cd}). Returns offset of the 4-byte displacement for patching. */
    public int callRel32(int relativeOffset) {
        emitByte(0xE8);
        int patchPos = position();
        emitInt32LE(relativeOffset);
        return patchPos;
    }

    /** Emits {@code cli; hlt; jmp -3} safe infinite halt loop. */
    public void emitInfiniteHalt() {
        cli();
        hlt();
        emitBytes(0xEB, 0xFD); // jmp back to hlt
    }

    /**
     * Emits {@code out port, value} using DX and AL.
     */
    public void emitPortOutByte(int port, int value) {
        movDxImm16(port);
        movAlImm8(value);
        outDxAl();
    }

    /**
     * Emits standard COM1 (0x3F8) UART 16550 initialization sequence (38400 8N1, FIFO enabled).
     */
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
     * Emits a callable helper routine writing a NUL-terminated ASCII/UTF-8 string pointed to by {@code RSI}
     * to COM1 ({@code 0x3F8}), polling LSR ({@code 0x3FD}) bit 5 until transmit buffer is empty.
     */
    public void emitCom1WriteStringRoutine() {
        // load_loop (offset 0 of routine):
        emitBytes(0x8A, 0x1E);             // mov bl, byte ptr [rsi]
        emitBytes(0x84, 0xDB);             // test bl, bl
        emitBytes(0x74, 0x15);             // jz done (+21 bytes)

        // wait_thr:
        movDxImm16(0x3FD);                 // 4 bytes: LSR port
        inAlDx();                          // 1 byte
        emitBytes(0xA8, 0x20);             // 2 bytes: test al, 0x20 (THRE)
        emitBytes(0x74, 0xFB);             // 2 bytes: jz wait_thr (-5)

        // send byte:
        movDxImm16(0x3F8);                 // 4 bytes: DATA port
        emitBytes(0x88, 0xD8);             // 2 bytes: mov al, bl
        outDxAl();                         // 1 byte
        emitBytes(0x48, 0xFF, 0xC6);       // 3 bytes: inc rsi
        emitBytes(0xEB, 0xE5);             // 2 bytes: jmp load_loop (-27)

        // done:
        ret();                             // 1 byte
    }

    /** Patches a little-endian 32-bit value directly inside an emitted byte array. */
    public static void patchInt32LE(byte[] code, int offset, int value) {
        code[offset] = (byte) value;
        code[offset + 1] = (byte) (value >>> 8);
        code[offset + 2] = (byte) (value >>> 16);
        code[offset + 3] = (byte) (value >>> 24);
    }
}
