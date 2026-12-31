package org.javaos.kernel.task;

/**
 * Task lifecycle states used by J-Task and J-Scheduler.
 */
public final class TaskState {

    public static final int FREE = 0;
    public static final int READY = 1;
    public static final int RUNNING = 2;
    public static final int BLOCKED = 3;
    public static final int TERMINATED = 4;

    private TaskState() {
    }

    public static String nameOf(int state) {
        return switch (state) {
            case FREE -> "FREE";
            case READY -> "READY";
            case RUNNING -> "RUNNING";
            case BLOCKED -> "BLOCKED";
            case TERMINATED -> "TERMINATED";
            default -> "UNKNOWN(" + state + ")";
        };
    }
}
