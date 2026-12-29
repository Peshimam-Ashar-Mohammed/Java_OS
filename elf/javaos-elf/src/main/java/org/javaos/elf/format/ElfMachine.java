package org.javaos.elf.format;

/**
 * ELF target machine architecture ({@code e_machine}).
 */
public enum ElfMachine {
    NONE(0),
    X86_64(62);

    private final int value;

    ElfMachine(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }

    public static ElfMachine fromValue(int value) {
        for (ElfMachine machine : values()) {
            if (machine.value == value) {
                return machine;
            }
        }
        throw new IllegalArgumentException("Unsupported ELF machine value: " + value);
    }
}
