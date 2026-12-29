package org.javaos.elf.format;

/**
 * Bitmask flags for ELF64 program headers ({@code p_flags}).
 */
public final class ProgramHeaderFlags {

    /** Segment is executable ({@code PF_X}). */
    public static final int EXECUTE = 0x1;

    /** Segment is writable ({@code PF_W}). */
    public static final int WRITE = 0x2;

    /** Segment is readable ({@code PF_R}). */
    public static final int READ = 0x4;

    /** Mask of standard permission bits ({@code PF_R | PF_W | PF_X}). */
    public static final int ALL_PERMISSIONS = EXECUTE | WRITE | READ;

    private ProgramHeaderFlags() {
    }

    public static int combine(int... flags) {
        int result = 0;
        for (int flag : flags) {
            result |= flag;
        }
        return result;
    }

    public static boolean isValid(int flags) {
        return (flags & ~ALL_PERMISSIONS) == 0;
    }
}
