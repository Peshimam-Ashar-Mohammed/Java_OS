package org.javaos.kernel.cpu;

/**
 * Architectural x86_64 CPU exception vectors (0..31) per Intel SDM Vol. 3A, Table 6-1.
 */
public enum ExceptionVector {
    DIVIDE_ERROR(0, "#DE", false),
    DEBUG(1, "#DB", false),
    NMI(2, "NMI", false),
    BREAKPOINT(3, "#BP", false),
    OVERFLOW(4, "#OF", false),
    BOUND_RANGE(5, "#BR", false),
    INVALID_OPCODE(6, "#UD", false),
    DEVICE_NOT_AVAILABLE(7, "#NM", false),
    DOUBLE_FAULT(8, "#DF", true),
    INVALID_TSS(10, "#TS", true),
    SEGMENT_NOT_PRESENT(11, "#NP", true),
    STACK_SEGMENT_FAULT(12, "#SS", true),
    GENERAL_PROTECTION(13, "#GP", true),
    PAGE_FAULT(14, "#PF", true),
    X87_FP_EXCEPTION(16, "#MF", false),
    ALIGNMENT_CHECK(17, "#AC", true),
    MACHINE_CHECK(18, "#MC", false),
    SIMD_FP_EXCEPTION(19, "#XM", false),
    CONTROL_PROTECTION(21, "#CP", true);

    private final int vector;
    private final String mnemonic;
    private final boolean pushesErrorCode;

    ExceptionVector(int vector, String mnemonic, boolean pushesErrorCode) {
        this.vector = vector;
        this.mnemonic = mnemonic;
        this.pushesErrorCode = pushesErrorCode;
    }

    public int vector() {
        return vector;
    }

    public String mnemonic() {
        return mnemonic;
    }

    public boolean pushesErrorCode() {
        return pushesErrorCode;
    }
}
