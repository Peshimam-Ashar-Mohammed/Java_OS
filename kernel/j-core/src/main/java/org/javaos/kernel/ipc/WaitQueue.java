package org.javaos.kernel.ipc;

import org.javaos.kernel.task.TaskManager;
import org.javaos.kernel.task.TaskState;

/**
 * Blocking FIFO wait queue of task IDs integrated directly with {@link TaskManager}.
 * Callers MUST hold {@code Interrupts.enterCritical()} while mutating the queue.
 */
public final class WaitQueue {

    public int[] slots;
    public int head;
    public int tail;
    public int count;

    public WaitQueue(int capacity) {
        this.slots = new int[capacity];
        this.head = 0;
        this.tail = 0;
        this.count = 0;
    }

    /** Enqueues {@code taskId} and marks it {@link TaskState#BLOCKED}. */
    public int enqueueAndBlock(int taskId) {
        if (this.count >= this.slots.length) {
            return -1;
        }
        this.slots[this.tail] = taskId;
        this.tail = this.tail + 1;
        if (this.tail >= this.slots.length) {
            this.tail = 0;
        }
        this.count = this.count + 1;
        TaskManager.setState(taskId, TaskState.BLOCKED);
        return 0;
    }

    /** Wakes the oldest waiting task ({@code BLOCKED -> READY}) and returns its ID, or {@code -1}. */
    public int wakeOne() {
        if (this.count <= 0) {
            return -1;
        }
        int taskId = this.slots[this.head];
        this.head = this.head + 1;
        if (this.head >= this.slots.length) {
            this.head = 0;
        }
        this.count = this.count - 1;
        if (TaskManager.getState(taskId) == TaskState.BLOCKED) {
            TaskManager.setState(taskId, TaskState.READY);
        }
        return taskId;
    }

    /** Wakes all waiting tasks. Returns number of tasks woken. */
    public int wakeAll() {
        int woken = 0;
        while (this.count > 0) {
            if (wakeOne() >= 0) {
                woken = woken + 1;
            }
        }
        return woken;
    }

    public int size() {
        return this.count;
    }
}
