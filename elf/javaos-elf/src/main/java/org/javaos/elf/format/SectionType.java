package org.javaos.elf.format;

/**
 * ELF64 section header type ({@code sh_type}).
 */
public enum SectionType {
    NULL(0),
    PROGBITS(1),
    SYMTAB(2),
    STRTAB(3),
    RELA(4),
    NOBITS(8),
    REL(9),
    DYNSYM(11);

    private final int value;

    SectionType(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }

    public static SectionType fromValue(int value) {
        for (SectionType type : values()) {
            if (type.value == value) {
                return type;
            }
        }
        throw new IllegalArgumentException(
                "Unsupported ELF section header type: 0x" + Integer.toHexString(value));
    }
}
