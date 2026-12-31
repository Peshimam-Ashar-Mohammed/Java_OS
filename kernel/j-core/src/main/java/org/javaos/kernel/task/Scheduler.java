package org.javaos.kernel.task;

import org.javaos.kernel.interrupt.ApicTimer;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.interrupt.LocalApic;
import org.javaos.kernel.io.Serial;
import org.javaos.kernel.mem.UnsafeMemory;

/**
 * Pure-Java preemptive round-robin scheduler (<b>J-Scheduler</b>) compiled by J-AOT.
 *
 * <p>Invoked directly from the x86_64 Local APIC timer IRQ stub (vector {@code 32}).
 * Guards against re-entrancy and defers preemption when a task holds a scheduler
 * critical section ({@link #lockPreemption()} / {@link #unlockPreemption()}).</p>
 */
public final class Scheduler {

    private Scheduler() {
    }

    /** Initializes scheduler state in {@code .bss} and creates bootstrap task {@code 0}. */
    public static void init(int quantumTicks) {
        long s = UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET;
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_TASK_COUNT, 1L);
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_CURRENT_ID, 0L);
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_RUNNING, 0L);
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_IN_SCHEDULER, 0L);
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_LOCK_DEPTH, 0L);
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_SWITCH_COUNT, 0L);
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_PREEMPT_COUNT, 0L);
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_DEFERRED_COUNT, 0L);
        if (quantumTicks < 1) {
            quantumTicks = 1;
        }
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_QUANTUM_TICKS, quantumTicks);
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_SLICE_TICKS, 0L);

        TaskManager.initBootstrapTask();
    }

    /** Marks the scheduler active so timer IRQs perform preemptive round-robin switching. */
    public static void enable() {
        long s = UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET;
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_RUNNING, 1L);
    }

    /** Disables preemptive switching (keeps timer ticks counting safely). */
    public static void disable() {
        long s = UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET;
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_RUNNING, 0L);
    }

    /** Enters a non-preemptible critical section (supports nesting). */
    public static long lockPreemption() {
        long savedFlags = Interrupts.enterCritical();
        long addr = UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET + TaskLayout.SCHED_LOCK_DEPTH;
        UnsafeMemory.writeLong(addr, UnsafeMemory.readLong(addr) + 1L);
        return savedFlags;
    }

    /** Exits a non-preemptible critical section and restores prior interrupt state. */
    public static void unlockPreemption(long savedFlags) {
        long addr = UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET + TaskLayout.SCHED_LOCK_DEPTH;
        long depth = UnsafeMemory.readLong(addr);
        if (depth > 0L) {
            UnsafeMemory.writeLong(addr, depth - 1L);
        }
        Interrupts.exitCritical(savedFlags);
    }

    /**
     * Hardware timer IRQ callback invoked by {@code timer_irq_stub} (vector {@code 32}).
     * Interrupts are already disabled by the x86_64 Interrupt Gate ({@code 0x8E}).
     *
     * @param currentRsp pointer to the interrupted task's saved 160-byte context frame.
     * @return context frame pointer to restore via {@code pop r15..rax; iretq}.
     */
    public static long onTimerTick(long currentRsp) {
        long s = UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET;

        // Always advance global tick counter
        ApicTimer.incrementTicks();

        // Check scheduler active flag
        if (UnsafeMemory.readLong(s + TaskLayout.SCHED_RUNNING) == 0L) {
            LocalApic.sendEoi();
            return currentRsp;
        }

        // Re-entrancy guard (must never re-enter scheduler while switching)
        if (UnsafeMemory.readLong(s + TaskLayout.SCHED_IN_SCHEDULER) != 0L) {
            UnsafeMemory.writeLong(s + TaskLayout.SCHED_DEFERRED_COUNT,
                    UnsafeMemory.readLong(s + TaskLayout.SCHED_DEFERRED_COUNT) + 1L);
            LocalApic.sendEoi();
            return currentRsp;
        }
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_IN_SCHEDULER, 1L);

        int curId = (int) UnsafeMemory.readLong(s + TaskLayout.SCHED_CURRENT_ID);
        long curTcb = TaskManager.tcbAddr(curId);
        UnsafeMemory.writeLong(curTcb + TaskLayout.TCB_SAVED_RSP, currentRsp);
        UnsafeMemory.writeLong(curTcb + TaskLayout.TCB_RUN_TICKS,
                UnsafeMemory.readLong(curTcb + TaskLayout.TCB_RUN_TICKS) + 1L);

        // Defer preemption if inside a critical section
        if (UnsafeMemory.readLong(s + TaskLayout.SCHED_LOCK_DEPTH) > 0L) {
            UnsafeMemory.writeLong(s + TaskLayout.SCHED_DEFERRED_COUNT,
                    UnsafeMemory.readLong(s + TaskLayout.SCHED_DEFERRED_COUNT) + 1L);
            UnsafeMemory.writeLong(s + TaskLayout.SCHED_IN_SCHEDULER, 0L);
            LocalApic.sendEoi();
            return currentRsp;
        }

        // Time-slice accounting
        long slice = UnsafeMemory.readLong(s + TaskLayout.SCHED_SLICE_TICKS) + 1L;
        long quantum = UnsafeMemory.readLong(s + TaskLayout.SCHED_QUANTUM_TICKS);
        int curState = (int) UnsafeMemory.readLong(curTcb + TaskLayout.TCB_STATE);
        if (curState == TaskState.RUNNING && slice < quantum) {
            UnsafeMemory.writeLong(s + TaskLayout.SCHED_SLICE_TICKS, slice);
            UnsafeMemory.writeLong(s + TaskLayout.SCHED_IN_SCHEDULER, 0L);
            LocalApic.sendEoi();
            return currentRsp;
        }
        UnsafeMemory.writeLong(s + TaskLayout.SCHED_SLICE_TICKS, 0L);

        // Find next READY task using round-robin scan
        int nextId = findNextReady(curId);
        long nextRsp = currentRsp;
        if (nextId != curId) {
            if (curState == TaskState.RUNNING) {
                UnsafeMemory.writeLong(curTcb + TaskLayout.TCB_STATE, TaskState.READY);
                UnsafeMemory.writeLong(s + TaskLayout.SCHED_PREEMPT_COUNT,
                        UnsafeMemory.readLong(s + TaskLayout.SCHED_PREEMPT_COUNT) + 1L);
            }
            long nextTcb = TaskManager.tcbAddr(nextId);
            UnsafeMemory.writeLong(nextTcb + TaskLayout.TCB_STATE, TaskState.RUNNING);
            UnsafeMemory.writeLong(nextTcb + TaskLayout.TCB_SWITCH_IN_COUNT,
                    UnsafeMemory.readLong(nextTcb + TaskLayout.TCB_SWITCH_IN_COUNT) + 1L);
            UnsafeMemory.writeLong(s + TaskLayout.SCHED_CURRENT_ID, nextId);
            long nextSwitchCount = UnsafeMemory.readLong(s + TaskLayout.SCHED_SWITCH_COUNT) + 1L;
            UnsafeMemory.writeLong(s + TaskLayout.SCHED_SWITCH_COUNT, nextSwitchCount);
            if (nextSwitchCount <= 12L) {
                Serial.print("[SW]   t=");
                Serial.printUInt64(ApicTimer.ticks());
                Serial.print(" ");
                Serial.printInt(curId);
                Serial.print("->");
                Serial.printInt(nextId);
                Serial.println("");
            }
            nextRsp = UnsafeMemory.readLong(nextTcb + TaskLayout.TCB_SAVED_RSP);
        }

        UnsafeMemory.writeLong(s + TaskLayout.SCHED_IN_SCHEDULER, 0L);
        LocalApic.sendEoi();
        return nextRsp;
    }

    private static int findNextReady(int currentId) {
        int i = 1;
        while (i <= TaskLayout.MAX_TASKS) {
            int candidate = (currentId + i) % TaskLayout.MAX_TASKS;
            long tcb = TaskManager.tcbAddr(candidate);
            long state = UnsafeMemory.readLong(tcb + TaskLayout.TCB_STATE);
            if (state == TaskState.READY) {
                return candidate;
            }
            i = i + 1;
        }
        return currentId;
    }

    public static int currentTaskId() {
        return (int) UnsafeMemory.readLong(
                UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET + TaskLayout.SCHED_CURRENT_ID);
    }

    public static long switchCount() {
        return UnsafeMemory.readLong(
                UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET + TaskLayout.SCHED_SWITCH_COUNT);
    }

    public static long preemptCount() {
        return UnsafeMemory.readLong(
                UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET + TaskLayout.SCHED_PREEMPT_COUNT);
    }

    public static long deferredCount() {
        return UnsafeMemory.readLong(
                UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET + TaskLayout.SCHED_DEFERRED_COUNT);
    }

    public static long taskCount() {
        return UnsafeMemory.readLong(
                UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET + TaskLayout.SCHED_TASK_COUNT);
    }

    /** Returns {@code 1} when all created worker tasks ({@code 1..taskCount-1}) are {@code TERMINATED}. */
    public static int allWorkersTerminated() {
        long count = taskCount();
        if (count <= 1L) {
            return 1;
        }
        int id = 1;
        while (id < (int) count) {
            int state = TaskManager.getState(id);
            if (state != TaskState.TERMINATED) {
                return 0;
            }
            id = id + 1;
        }
        return 1;
    }
}
