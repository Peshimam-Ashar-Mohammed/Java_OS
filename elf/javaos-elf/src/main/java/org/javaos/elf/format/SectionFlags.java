package org.javaos.elf.format;

/**
 * Bitmask flags for ELF64 section headers ({@code sh_flags}).
 */
public final class SectionFlags {

    /** Writable data during process execution ({@code SHF_WRITE}). */
    public static final long WRITE = 0x1L;

    /** Occupies memory during process execution ({@code SHF_ALLOC}). */
    public static final long ALLOC = 0x2L;

    /** Contains executable machine instructions ({@code SHF_EXECINSTR}). */
    public static final long EXEC_INSTR = 0x4L;

    /** Might be merged ({@code SHF_MERGE}). */
    public static final long MERGE = 0x10L;

    /** Contains NUL-terminated strings ({@code SHF_STRINGS}). */
    public static final long STRINGS = 0x20L;

    private SectionFlags() {
    }

    public static long combine(long... flags) {
        long result = 0L;
        for (long flag : flags) {
            result |= flag;
        }
        return result;
    }
}
