package org.javaos.aot.bytecode;

/**
 * Subset of JVM bytecode opcodes referenced by J-AOT.
 */
public final class Opcodes {

    public static final int NOP = 0x00;
    public static final int ICONST_M1 = 0x02;
    public static final int ICONST_0 = 0x03;
    public static final int ICONST_1 = 0x04;
    public static final int ICONST_2 = 0x05;
    public static final int ICONST_3 = 0x06;
    public static final int ICONST_4 = 0x07;
    public static final int ICONST_5 = 0x08;
    public static final int BIPUSH = 0x10;
    public static final int SIPUSH = 0x11;
    public static final int LDC = 0x12;
    public static final int LDC_W = 0x13;
    public static final int RETURN = 0xB1;
    public static final int INVOKESTATIC = 0xB8;

    private Opcodes() {
    }
}
