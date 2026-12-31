package org.javaos.kernel.gui;

import org.javaos.kernel.driver.Mouse;
import org.javaos.kernel.task.KernelTaskBody;

/** Sleeps until PS/2 events arrive, then routes them into the graphical window manager. */
public final class DesktopTask extends KernelTaskBody {
    private final int taskId;

    public DesktopTask(int taskId) {
        super(taskId);
        this.taskId = taskId;
    }

    @Override
    public void run() {
        int[] event = new int[3];
        while (true) {
            Mouse.readEventBlocking(taskId, event);
            WindowManager.onMouseEvent(event[0], event[1], event[2]);
        }
    }
}
