package org.javaos.kernel.ipc;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.task.Scheduler;
import org.javaos.kernel.task.TaskManager;
import org.javaos.kernel.task.TaskState;

/**
 * Preemption-safe blocking kernel mutex backed by {@link WaitQueue}.
 */
public final class KernelMutex {

    public int locked;
    public int ownerTaskId;
    public long acquireCount;
    public long contentionCount;
    public WaitQueue waiters;

    public KernelMutex() {
        this.locked = 0;
        this.ownerTaskId = -1;
        this.acquireCount = 0L;
        this.contentionCount = 0L;
        this.waiters = new WaitQueue(8);
    }

    /** Acquires the mutex, blocking the calling task if currently held by another task. */
    public void lock() {
        int me = Scheduler.currentTaskId();
        while (true) {
            long flags = Interrupts.enterCritical();
            if (this.locked == 0) {
                this.locked = 1;
                this.ownerTaskId = me;
                this.acquireCount = this.acquireCount + 1L;
                Interrupts.exitCritical(flags);
                return;
            }
            this.contentionCount = this.contentionCount + 1L;
            this.waiters.enqueueAndBlock(me);
            Interrupts.exitCritical(flags);
            sleepIfBlocked(me);
        }
    }

    /** Releases the mutex and wakes one waiting task if present. */
    public int unlock() {
        int me = Scheduler.currentTaskId();
        long flags = Interrupts.enterCritical();
        if (this.locked == 0 || this.ownerTaskId != me) {
            Interrupts.exitCritical(flags);
            return -1;
        }
        this.locked = 0;
        this.ownerTaskId = -1;
        this.waiters.wakeOne();
        Interrupts.exitCritical(flags);
        return 0;
    }

    private static void sleepIfBlocked(int taskId) {
        Cpu.cli();
        if (TaskManager.getState(taskId) == TaskState.BLOCKED) {
            Cpu.sti();
            Cpu.haltOnce();
        } else {
            Cpu.sti();
        }
    }
}
