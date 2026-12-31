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
        assertArrayEquals(new byte[]{(byte) 0xFA, (byte) 0xF4, (byte) 0xEB, (byte) 0xFD}, emitter.toByteArray());
    }

    @Test
    void emitsExactPortOutByteEncoding() {
        X86Emitter emitter = new X86Emitter();
        emitter.emitPortOutByte(0x3F8, 0x41);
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
    void com1WriteStringRoutinePreservesRegistersAndEndsWithRet() {
        X86Emitter emitter = new X86Emitter();
        emitter.emitCom1WriteStringRoutine();
        byte[] code = emitter.toByteArray();
        // 4 pushes + 28-byte loop/ret + 4 pops + ret = 4 + 27 + 4 + 1 = 36 bytes
        assertEquals(36, code.length);
        assertEquals(0x50, Byte.toUnsignedInt(code[0]));  // push rax
        assertEquals(0x53, Byte.toUnsignedInt(code[1]));  // push rbx
        assertEquals(0x52, Byte.toUnsignedInt(code[2]));  // push rdx
        assertEquals(0x56, Byte.toUnsignedInt(code[3]));  // push rsi
        assertEquals(0x74, Byte.toUnsignedInt(code[8]));  // jz done
        assertEquals(21, Byte.toUnsignedInt(code[9]));    // skips 21 bytes to pop rsi
        assertEquals(0xC3, Byte.toUnsignedInt(code[35])); // ret
    }
}
