package org.javaos.elf.format;

/**
 * ELF object file type ({@code e_type}).
 */
public enum ElfType {
    NONE(0),
    RELOCATABLE(1),
    EXECUTABLE(2),
    SHARED(3),
    CORE(4);

    private final int value;

    ElfType(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }

    public static ElfType fromValue(int value) {
        for (ElfType type : values()) {
            if (type.value == value) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unsupported ELF type value: " + value);
    }
}
