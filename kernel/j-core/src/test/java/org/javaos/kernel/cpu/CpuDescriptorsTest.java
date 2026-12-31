package org.javaos.kernel.cpu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CpuDescriptorsTest {

    @Test
    void gdtDescriptorsMatchLongModeSpecification() {
        assertEquals(0L, GdtDescriptor.nullDescriptor().encoded());

        GdtDescriptor kcode = GdtDescriptor.kernelCode64();
        assertTrue(kcode.isPresent());
        assertEquals(0, kcode.privilegeLevel());
        assertTrue(kcode.isLongModeCode());

        GdtDescriptor kdata = GdtDescriptor.kernelData64();
        assertTrue(kdata.isPresent());
        assertEquals(0, kdata.privilegeLevel());

        GdtDescriptor ucode = GdtDescriptor.userCode64();
        assertTrue(ucode.isPresent());
        assertEquals(3, ucode.privilegeLevel());
        assertTrue(ucode.isLongModeCode());

        GdtDescriptor udata = GdtDescriptor.userData64();
        assertTrue(udata.isPresent());
        assertEquals(3, udata.privilegeLevel());
    }

    @Test
    void idtGateRoundTripsHigherHalfHandlerAddress() {
        long handler = 0xFFFF_FFFF_8000_0420L;
        IdtGateDescriptor gate = IdtGateDescriptor.create(
                handler, GdtDescriptor.KERNEL_CODE_SELECTOR, 1, IdtGateDescriptor.INTERRUPT_GATE_RING0);

        assertEquals(handler, gate.handlerAddress());
        assertEquals(0x08, gate.selector());
        assertEquals(1, gate.ist());
        assertEquals(0x8E, gate.typeAttributes());
    }

    @Test
    void idtRejectsInvalidIstIndex() {
        assertThrows(IllegalArgumentException.class, () ->
                IdtGateDescriptor.create(0L, 0x08, 8, IdtGateDescriptor.INTERRUPT_GATE_RING0));
    }

    @Test
    void exceptionVectorsEncodeErrorCodeBehaviorCorrectly() {
        assertFalse(ExceptionVector.BREAKPOINT.pushesErrorCode());
        assertFalse(ExceptionVector.DIVIDE_ERROR.pushesErrorCode());
        assertTrue(ExceptionVector.DOUBLE_FAULT.pushesErrorCode());
        assertTrue(ExceptionVector.GENERAL_PROTECTION.pushesErrorCode());
        assertTrue(ExceptionVector.PAGE_FAULT.pushesErrorCode());
        assertEquals(14, ExceptionVector.PAGE_FAULT.vector());
    }
}
