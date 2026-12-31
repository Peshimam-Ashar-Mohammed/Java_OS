package org.javaos.jvmx.object;

/**
 * JVM-X primitive array element codes (matching JVM {@code newarray} {@code atype} values)
 * and byte-size layout helpers.
 */
public enum ArrayType {
    BOOLEAN(4, 1),
    CHAR(5, 2),
    FLOAT(6, 4),
    DOUBLE(7, 8),
    BYTE(8, 1),
    SHORT(9, 2),
    INT(10, 4),
    LONG(11, 8);

    public static final long ARRAY_TAG_PREFIX = 0xFFFF_0000L;

    private final int atype;
    private final int elementBytes;

    ArrayType(int atype, int elementBytes) {
        this.atype = atype;
        this.elementBytes = elementBytes;
    }

    public int atype() {
        return atype;
    }

    public int elementBytes() {
        return elementBytes;
    }

    public long typeTag() {
        return ARRAY_TAG_PREFIX | atype;
    }

    public long totalSizeBytes(int length) {
        if (length < 0) {
            throw new IllegalArgumentException("Negative array length: " + length);
        }
        long payload = (long) length * elementBytes;
        long aligned = (payload + 7L) & ~7L;
        return ObjectHeader.HEADER_SIZE_BYTES + aligned;
    }

    public static ArrayType fromAtype(int atype) {
        for (ArrayType t : values()) {
            if (t.atype == atype) {
                return t;
            }
        }
        throw new IllegalArgumentException("Unsupported JVM newarray atype: " + atype);
    }
}
