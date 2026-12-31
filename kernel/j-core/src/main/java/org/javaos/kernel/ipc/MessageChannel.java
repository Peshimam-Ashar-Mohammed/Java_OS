package org.javaos.kernel.ipc;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.task.Scheduler;
import org.javaos.kernel.task.TaskManager;
import org.javaos.kernel.task.TaskState;

/**
 * Bounded FIFO inter-task message channel backed by blocking {@link WaitQueue}s.
 * Completely safe against timer-driven preemption.
 */
public final class MessageChannel {

    public long[] buffer;
    public int head;
    public int tail;
    public int count;
    public long sentTotal;
    public long receivedTotal;
    public long lastMessage;
    public WaitQueue recvWaiters;
    public WaitQueue sendWaiters;

    public MessageChannel(int capacity) {
        this.buffer = new long[capacity];
        this.head = 0;
        this.tail = 0;
        this.count = 0;
        this.sentTotal = 0L;
        this.receivedTotal = 0L;
        this.lastMessage = 0L;
        this.recvWaiters = new WaitQueue(8);
        this.sendWaiters = new WaitQueue(8);
    }

    /** Sends a 64-bit message, blocking if the channel is full. */
    public void sendBlocking(long message) {
        int me = Scheduler.currentTaskId();
        while (true) {
            long flags = Interrupts.enterCritical();
            if (this.count < this.buffer.length) {
                this.buffer[this.tail] = message;
                this.tail = this.tail + 1;
                if (this.tail >= this.buffer.length) {
                    this.tail = 0;
                }
                this.count = this.count + 1;
                this.sentTotal = this.sentTotal + 1L;
                this.lastMessage = message;
                this.recvWaiters.wakeOne();
                Interrupts.exitCritical(flags);
                return;
            }
            this.sendWaiters.enqueueAndBlock(me);
            Interrupts.exitCritical(flags);
            sleepIfBlocked(me);
        }
    }

    /** Receives the next 64-bit message, blocking until one is sent. */
    public long receiveBlocking() {
        int me = Scheduler.currentTaskId();
        while (true) {
            long flags = Interrupts.enterCritical();
            if (this.count > 0) {
                long msg = this.buffer[this.head];
                this.head = this.head + 1;
                if (this.head >= this.buffer.length) {
                    this.head = 0;
                }
                this.count = this.count - 1;
                this.receivedTotal = this.receivedTotal + 1L;
                this.sendWaiters.wakeOne();
                Interrupts.exitCritical(flags);
                return msg;
            }
            this.recvWaiters.enqueueAndBlock(me);
            Interrupts.exitCritical(flags);
            sleepIfBlocked(me);
        }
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
