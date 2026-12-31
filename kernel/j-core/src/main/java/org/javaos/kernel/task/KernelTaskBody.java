package org.javaos.kernel.task;

/**
 * Base class for preemptively scheduled JavaOS tasks allocated on {@code JHeap}.
 *
 * <p>Subclasses hold their own independent instance state and override {@link #run()},
 * dispatched polymorphically via JVM-X vtable inside {@link TaskManager#taskBootstrap}.</p>
 */
public class KernelTaskBody {

    public int taskId;
    public int batchesCompleted;
    public long result;

    public KernelTaskBody(int taskId) {
        this.taskId = taskId;
        this.batchesCompleted = 0;
        this.result = 0L;
    }

    public void run() {
    }
}
