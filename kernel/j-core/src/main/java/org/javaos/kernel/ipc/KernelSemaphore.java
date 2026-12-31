package org.javaos.kernel.ipc;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.task.Scheduler;
import org.javaos.kernel.task.TaskManager;
import org.javaos.kernel.task.TaskState;

/**
 * Preemption-safe counting semaphore backed by {@link WaitQueue}.
 */
public final class KernelSemaphore {

    public int count;
    public long acquireCount;
    public long releaseCount;
    public WaitQueue waiters;

    public KernelSemaphore(int initialCount) {
        this.count = initialCount;
        this.acquireCount = 0L;
        this.releaseCount = 0L;
        this.waiters = new WaitQueue(8);
    }

    /** Decrements the semaphore count, blocking if currently zero. */
    public void acquire() {
        int me = Scheduler.currentTaskId();
        while (true) {
            long flags = Interrupts.enterCritical();
            if (this.count > 0) {
                this.count = this.count - 1;
                this.acquireCount = this.acquireCount + 1L;
                Interrupts.exitCritical(flags);
                return;
            }
            this.waiters.enqueueAndBlock(me);
            Interrupts.exitCritical(flags);
            Cpu.cli();
            if (TaskManager.getState(me) == TaskState.BLOCKED) {
                Cpu.sti();
                Cpu.haltOnce();
            } else {
                Cpu.sti();
            }
        }
    }

    /** Increments the semaphore count and wakes one waiting task if present. */
    public void release() {
        long flags = Interrupts.enterCritical();
        this.count = this.count + 1;
        this.releaseCount = this.releaseCount + 1L;
        this.waiters.wakeOne();
        Interrupts.exitCritical(flags);
    }
}
