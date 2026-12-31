package org.javaos.jvmx.object;

/**
 * Canonical 16-byte JVM-X object header shared between the runtime specification and J-AOT.
 *
 * <pre>
 *   +0x00 (8B): vtableOrClassPtr  (pointer to class vtable / type descriptor; array type tag for arrays)
 *   +0x08 (8B): markWord
 *                 bits  0..1 : GC state (0=white, 1=gray, 2=black, 3=pinned)
 *                 bit   2    : array flag (1 = array object, 0 = class instance)
 *                 bits  3..31: reserved flags / identity hash
 *                 bits 32..63: array length (unsigned 32-bit) when array flag is set
 * </pre>
 */
public final class ObjectHeader {

    public static final int HEADER_SIZE_BYTES = 16;
    public static final int VTABLE_PTR_OFFSET = 0x00;
    public static final int MARK_WORD_OFFSET = 0x08;
    public static final int FIELD_SLOT_BYTES = 8;

    public static final long GC_STATE_MASK = 0x03L;
    public static final long ARRAY_FLAG = 1L << 2;

    private ObjectHeader() {
    }

    public static long encodeInstanceMarkWord(int gcState) {
        return gcState & GC_STATE_MASK;
    }

    public static long encodeArrayMarkWord(int length, int gcState) {
        if (length < 0) {
            throw new IllegalArgumentException("Array length must be >= 0, got " + length);
        }
        return (gcState & GC_STATE_MASK) | ARRAY_FLAG | ((length & 0xFFFF_FFFFL) << 32);
    }

    public static boolean isArray(long markWord) {
        return (markWord & ARRAY_FLAG) != 0L;
    }

    public static int arrayLength(long markWord) {
        if (!isArray(markWord)) {
            throw new IllegalArgumentException("Mark word does not represent an array object");
        }
        return (int) (markWord >>> 32);
    }

    public static int instanceSizeBytes(int fieldSlotCount) {
        if (fieldSlotCount < 0) {
            throw new IllegalArgumentException("fieldSlotCount must be >= 0");
        }
        return HEADER_SIZE_BYTES + fieldSlotCount * FIELD_SLOT_BYTES;
    }

    public static int fieldOffsetBytes(int fieldSlotIndex) {
        if (fieldSlotIndex < 0) {
            throw new IllegalArgumentException("fieldSlotIndex must be >= 0");
        }
        return HEADER_SIZE_BYTES + fieldSlotIndex * FIELD_SLOT_BYTES;
    }
}
