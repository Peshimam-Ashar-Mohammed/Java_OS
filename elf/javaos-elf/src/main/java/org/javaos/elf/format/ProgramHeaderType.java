package org.javaos.elf.format;

/**
 * ELF64 program header segment type ({@code p_type}).
 */
public enum ProgramHeaderType {
    NULL(0),
    LOAD(1),
    DYNAMIC(2),
    INTERP(3),
    NOTE(4),
    PHDR(6),
    TLS(7),
    GNU_STACK(0x6474_E551);

    private final int value;

    ProgramHeaderType(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }

    public static ProgramHeaderType fromValue(int value) {
        for (ProgramHeaderType type : values()) {
            if (type.value == value) {
                return type;
            }
        }
        throw new IllegalArgumentException(
                "Unsupported ELF program header type: 0x" + Integer.toHexString(value));
    }
}
