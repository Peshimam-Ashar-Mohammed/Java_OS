package org.javaos.kernel.ipc;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.interrupt.ApicTimer;
import org.javaos.kernel.task.KernelTaskBody;

/**
 * Background IPC producer task: sends incrementing sequence messages through
 * {@link IpcHub#channel} at timer-tick intervals without touching the shell console.
 */
public final class ProducerTask extends KernelTaskBody {

    public ProducerTask(int taskId) {
        super(taskId);
    }

    @Override
    public void run() {
        long seq = 1L;
        long lastTick = ApicTimer.ticks();
        while (IpcHub.stopFlag == 0L) {
            long now = ApicTimer.ticks();
            if (now - lastTick >= 2L) {
                lastTick = now;
                long msg = (0x5049_0000L << 32) | seq;
                IpcHub.channel.sendBlocking(msg);
                this.batchesCompleted = this.batchesCompleted + 1;
                this.result = seq;
                seq = seq + 1L;
            } else {
                Cpu.haltOnce();
            }
        }
    }
}
