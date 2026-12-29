package org.javaos.aot;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.javaos.aot.compiler.X86Emitter;
import org.junit.jupiter.api.Test;

class X86EmitterTest {

    @Test
    void emitsExactInfiniteHaltEncoding() {
        X86Emitter emitter = new X86Emitter();
        emitter.emitInfiniteHalt();
        // cli (FA), hlt (F4), jmp rel8 -3 (EB FD)
        assertArrayEquals(new byte[]{(byte) 0xFA, (byte) 0xF4, (byte) 0xEB, (byte) 0xFD}, emitter.toByteArray());
    }

    @Test
    void emitsExactPortOutByteEncoding() {
        X86Emitter emitter = new X86Emitter();
        emitter.emitPortOutByte(0x3F8, 0x41);
        // mov dx, 0x03F8 (66 BA F8 03), mov al, 0x41 (B0 41), out dx, al (EE)
        assertArrayEquals(
                new byte[]{0x66, (byte) 0xBA, (byte) 0xF8, 0x03, (byte) 0xB0, 0x41, (byte) 0xEE},
                emitter.toByteArray());
    }

    @Test
    void emitsExactMovRsiImm64Encoding() {
        X86Emitter emitter = new X86Emitter();
        long addr = 0xFFFF_FFFF_8000_1000L;
        emitter.movRsiImm64(addr);
        byte[] bytes = emitter.toByteArray();
        assertEquals(10, bytes.length);
        assertEquals(0x48, Byte.toUnsignedInt(bytes[0]));
        assertEquals(0xBE, Byte.toUnsignedInt(bytes[1]));
        assertEquals(addr, ByteBuffer.wrap(bytes, 2, 8).order(ByteOrder.LITTLE_ENDIAN).getLong());
    }

    @Test
    void com1WriteStringRoutineHasExactBranchDisplacements() {
        X86Emitter emitter = new X86Emitter();
        emitter.emitCom1WriteStringRoutine();
        byte[] code = emitter.toByteArray();
        // Total length: 2+2+2 + 4+1+2+2 + 4+2+1+3+2 + 1 = 28 bytes
        assertEquals(28, code.length);
        // jz done at offset 4..5 targets ret at offset 27: 6 + 21 = 27
        assertEquals(0x74, Byte.toUnsignedInt(code[4]));
        assertEquals(27 - 6, Byte.toUnsignedInt(code[5]));
        // jz wait_thr at offset 13..14 targets in al, dx at offset 10: 15 + (-5) = 10
        assertEquals(0x74, Byte.toUnsignedInt(code[13]));
        assertEquals((byte) -5, code[14]);
        // jmp load_loop at offset 25..26 targets offset 0: 27 + (-27) = 0
        assertEquals(0xEB, Byte.toUnsignedInt(code[25]));
        assertEquals((byte) -27, code[26]);
        // ret at offset 27
        assertEquals(0xC3, Byte.toUnsignedInt(code[27]));
    }
}
