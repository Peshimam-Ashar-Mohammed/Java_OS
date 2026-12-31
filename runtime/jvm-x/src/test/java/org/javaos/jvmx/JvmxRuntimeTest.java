package org.javaos.jvmx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.javaos.jvmx.except.RuntimeErrorCode;
import org.javaos.jvmx.meta.ClassMetadata;
import org.javaos.jvmx.meta.ClassMetadata.FieldMetadata;
import org.javaos.jvmx.meta.ClassMetadata.MethodMetadata;
import org.javaos.jvmx.object.ArrayType;
import org.javaos.jvmx.object.ObjectHeader;
import org.junit.jupiter.api.Test;

class JvmxRuntimeTest {

    @Test
    void objectHeaderAndArrayLayoutEncodeMetadataCleanly() {
        long instMark = ObjectHeader.encodeInstanceMarkWord(2);
        assertFalse(ObjectHeader.isArray(instMark));
        assertEquals(2L, instMark & ObjectHeader.GC_STATE_MASK);

        long arrMark = ObjectHeader.encodeArrayMarkWord(42, 1);
        assertTrue(ObjectHeader.isArray(arrMark));
        assertEquals(42, ObjectHeader.arrayLength(arrMark));
        assertEquals(ObjectHeader.HEADER_SIZE_BYTES + 24, ArrayType.INT.totalSizeBytes(5)); // 20B rounded to 24B
        assertEquals(ObjectHeader.HEADER_SIZE_BYTES + 40, ArrayType.LONG.totalSizeBytes(5));
        assertThrows(IllegalArgumentException.class, () -> ObjectHeader.encodeArrayMarkWord(-1, 0));
    }

    @Test
    void classMetadataHandlesInheritanceFieldOffsetsAndVtableOverrides() {
        ClassMetadata base = new ClassMetadata(
                "org/javaos/Counter",
                null,
                List.of(new FieldMetadata("value", "I", 0, 0)),
                List.of(
                        new MethodMetadata("org/javaos/Counter", "increment", "()V", 0),
                        new MethodMetadata("org/javaos/Counter", "getValue", "()I", 0)));

        ClassMetadata sub = new ClassMetadata(
                "org/javaos/DoubleCounter",
                base,
                List.of(new FieldMetadata("multiplier", "I", 0, 0)),
                List.of(new MethodMetadata("org/javaos/DoubleCounter", "increment", "()V", 0)));

        assertEquals(16, base.resolveField("value", "I").byteOffset());
        assertEquals(24, base.instanceSizeBytes());
        assertEquals(24, sub.resolveField("multiplier", "I").byteOffset());
        assertEquals(32, sub.instanceSizeBytes());

        MethodMetadata baseInc = base.resolveVirtualMethod("increment", "()V");
        MethodMetadata subInc = sub.resolveVirtualMethod("increment", "()V");
        assertEquals(baseInc.vtableSlot(), subInc.vtableSlot()); // Override preserves slot!
        assertEquals("org/javaos/DoubleCounter", subInc.ownerInternalName());
        assertTrue(sub.isAssignableTo(base));
        assertFalse(base.isAssignableTo(sub));
        assertEquals(1, RuntimeErrorCode.NULL_POINTER.code());
    }
}
