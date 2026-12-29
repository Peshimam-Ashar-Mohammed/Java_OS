package org.javaos.elf.format;

/**
 * ELF object file class ({@code e_ident[EI_CLASS]}).
 */
public enum ElfClass {
    ELF64((byte) 2);

    private final byte value;

    ElfClass(byte value) {
        this.value = value;
    }

    public byte value() {
        return value;
    }

    public static ElfClass fromValue(byte value) {
        for (ElfClass elfClass : values()) {
            if (elfClass.value == value) {
                return elfClass;
            }
        }
        throw new IllegalArgumentException("Unsupported ELF class value: " + (value & 0xFF));
    }
}
