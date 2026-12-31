package org.javaos.kernel.console;

import org.javaos.kernel.ipc.IpcHub;
import org.javaos.kernel.task.KernelTaskBody;

/**
 * Interactive shell task (Task 3): displays the {@code javaos>} prompt, blocks on
 * IRQ1/IRQ4 input in {@link Console#readLine(int, byte[])}, and dispatches commands
 * via {@link Shell#executeLine(byte[], int)}.
 */
public final class ShellTask extends KernelTaskBody {

    public byte[] lineBuf;

    public ShellTask(int taskId) {
        super(taskId);
        this.lineBuf = new byte[64];
    }

    @Override
    public void run() {
        Console.println("");
        Console.println("JavaOS J-Shell ready. Type 'help' for commands.");
        while (IpcHub.stopFlag == 0L) {
            Console.print("javaos> ");
            int len = Console.readLine(this.taskId, this.lineBuf);
            this.batchesCompleted = this.batchesCompleted + 1;
            int shouldStop = Shell.executeLine(this.lineBuf, len);
            if (shouldStop != 0) {
                return;
            }
        }
    }
}
