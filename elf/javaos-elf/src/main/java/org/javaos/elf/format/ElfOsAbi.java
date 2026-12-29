package org.javaos.elf.format;

/**
 * ELF OS/ABI identification ({@code e_ident[EI_OSABI]}).
 */
public enum ElfOsAbi {
    NONE((byte) 0),
    LINUX((byte) 3),
    FREEBSD((byte) 9),
    STANDALONE((byte) 255);

    private final byte value;

    ElfOsAbi(byte value) {
        this.value = value;
    }

    public byte value() {
        return value;
    }

    public static ElfOsAbi fromValue(byte value) {
        for (ElfOsAbi abi : values()) {
            if (abi.value == value) {
                return abi;
            }
        }
        throw new IllegalArgumentException("Unsupported ELF OS/ABI value: " + (value & 0xFF));
    }
}
