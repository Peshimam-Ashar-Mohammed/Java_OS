package org.javaos.kernel.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.javaos.kernel.interrupt.LocalApic;
import org.junit.jupiter.api.Test;

class Phase8TaskAndIrqTest {

    @Test
    void taskStackLayoutSeparatesStacksWithUnmappedGuardPages() {
        long g1 = TaskLayout.guardPageForTask(1);
        long s1 = TaskLayout.stackBaseForTask(1);
        long g2 = TaskLayout.guardPageForTask(2);
        long s2 = TaskLayout.stackBaseForTask(2);

        assertEquals(TaskLayout.GUARD_PAGE_SIZE, s1 - g1);
        assertEquals(s1 + TaskLayout.TASK_STACK_SIZE, g2);
        assertEquals(TaskLayout.GUARD_PAGE_SIZE, s2 - g2);
        assertEquals(0L, s1 & 0xFFFL);
        assertEquals(0L, s2 & 0xFFFL);
    }

    @Test
    void syntheticIretqFrameEnforcesSystemVEntryAlignment() {
        long stackTop = TaskLayout.stackBaseForTask(1) + TaskLayout.TASK_STACK_SIZE;
        long entryRsp = TaskLayout.initialEntryRsp(stackTop);
        long ctxRsp = TaskLayout.initialContextRsp(stackTop);

        // System V AMD64 ABI requires RSP % 16 == 8 upon function entry
        assertEquals(8L, entryRsp & 0xFL);
        assertEquals(0L, ctxRsp & 0xFL);
        assertTrue(ctxRsp + TaskLayout.CTX_FRAME_SIZE < entryRsp);
        assertEquals(160, TaskLayout.CTX_FRAME_SIZE);
        assertEquals(0x98, TaskLayout.CTX_SS);
        assertEquals(0x202L, TaskLayout.INITIAL_RFLAGS);

        assertThrows(IllegalArgumentException.class, () -> TaskLayout.initialEntryRsp(stackTop + 8L));
    }

    @Test
    void tcbTableAndInterruptStateDoNotOverlapStaticFields() {
        long irqEnd = org.javaos.kernel.interrupt.Interrupts.STATE_OFFSET + 0x48L;
        long schedStart = TaskLayout.SCHED_STATE_OFFSET;
        long tcbEnd = TaskLayout.TCB_TABLE_OFFSET + (long) TaskLayout.MAX_TASKS * TaskLayout.TCB_STRIDE;
        long staticFieldsRelativeToBssBase = 0x5000L; // 0x80409000 - 0x80404000

        assertTrue(irqEnd <= schedStart);
        assertTrue(tcbEnd <= staticFieldsRelativeToBssBase);
    }

    @Test
    void taskStatesCoverFullLifecycle() {
        assertEquals("FREE", TaskState.nameOf(TaskState.FREE));
        assertEquals("READY", TaskState.nameOf(TaskState.READY));
        assertEquals("RUNNING", TaskState.nameOf(TaskState.RUNNING));
        assertEquals("BLOCKED", TaskState.nameOf(TaskState.BLOCKED));
        assertEquals("TERMINATED", TaskState.nameOf(TaskState.TERMINATED));
    }

    @Test
    void localApicConstantsMatchIntelSdm() {
        assertEquals(0x1B, LocalApic.IA32_APIC_BASE_MSR);
        assertEquals(0x0B0, LocalApic.REG_EOI);
        assertEquals(0x0F0, LocalApic.REG_SVR);
        assertEquals(0x320, LocalApic.REG_LVT_TIMER);
        assertEquals(0x380, LocalApic.REG_TIMER_INIT_COUNT);
        assertEquals(0x3E0, LocalApic.REG_TIMER_DIVIDE);
        assertEquals(0x20, LocalApic.TIMER_VECTOR);
        assertEquals(0xFF, LocalApic.SPURIOUS_VECTOR);
    }
}
