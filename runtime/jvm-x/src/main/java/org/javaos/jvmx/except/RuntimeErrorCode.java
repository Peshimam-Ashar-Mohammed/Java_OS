package org.javaos.jvmx.except;

/**
 * Bare-metal runtime exception codes shared by JVM-X and J-AOT safety traps.
 */
public enum RuntimeErrorCode {
    NULL_POINTER(1, "NullPointerException"),
    ARRAY_INDEX_OUT_OF_BOUNDS(2, "ArrayIndexOutOfBoundsException"),
    NEGATIVE_ARRAY_SIZE(3, "NegativeArraySizeException"),
    OUT_OF_MEMORY(4, "OutOfMemoryError"),
    INVALID_FREE(5, "InvalidFreeError"),
    DOUBLE_FREE(6, "DoubleFreeError"),
    ARITHMETIC_ERROR(7, "ArithmeticException"),
    CLASS_CAST(8, "ClassCastException");

    private final int code;
    private final String name;

    RuntimeErrorCode(int code, String name) {
        this.code = code;
        this.name = name;
    }

    public int code() {
        return code;
    }

    public String exceptionName() {
        return name;
    }
}
