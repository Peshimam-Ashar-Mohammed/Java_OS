package org.javaos.elf.format;

import java.nio.ByteOrder;

/**
 * ELF data encoding / endianness ({@code e_ident[EI_DATA]}).
 */
public enum ElfData {
    LITTLE_ENDIAN((byte) 1, ByteOrder.LITTLE_ENDIAN),
    BIG_ENDIAN((byte) 2, ByteOrder.BIG_ENDIAN);

    private final byte value;
    private final ByteOrder byteOrder;

    ElfData(byte value, ByteOrder byteOrder) {
        this.value = value;
        this.byteOrder = byteOrder;
    }

    public byte value() {
        return value;
    }

    public ByteOrder byteOrder() {
        return byteOrder;
    }

    public static ElfData fromValue(byte value) {
        for (ElfData data : values()) {
            if (data.value == value) {
                return data;
            }
        }
        throw new IllegalArgumentException("Unsupported ELF data encoding value: " + (value & 0xFF));
    }
}
