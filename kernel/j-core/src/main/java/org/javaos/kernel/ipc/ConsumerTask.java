package org.javaos.kernel.ipc;

import org.javaos.kernel.task.KernelTaskBody;

/**
 * Background IPC consumer task: blocks on {@link IpcHub#channel#receiveBlocking()},
 * wakes when the producer sends a message, and updates shared totals under
 * {@link IpcHub#statsMutex} + {@link IpcHub#sem} without spamming the shell console.
 */
public final class ConsumerTask extends KernelTaskBody {

    public ConsumerTask(int taskId) {
        super(taskId);
    }

    @Override
    public void run() {
        while (IpcHub.stopFlag == 0L) {
            long msg = IpcHub.channel.receiveBlocking();
            long seq = msg & 0xFFFF_FFFFL;

            IpcHub.sem.acquire();
            IpcHub.statsMutex.lock();
            IpcHub.lastConsumed = msg;
            IpcHub.consumedSum = IpcHub.consumedSum + seq;
            IpcHub.statsMutex.unlock();
            IpcHub.sem.release();

            this.batchesCompleted = this.batchesCompleted + 1;
            this.result = IpcHub.consumedSum;
        }
    }
}
