package org.javaos.kernel.ipc;

/**
 * Shared live IPC registry connecting the background {@link ProducerTask},
 * {@link ConsumerTask}, and {@code J-Shell}'s {@code ipc} inspection command.
 */
public final class IpcHub {

    public static MessageChannel channel;
    public static KernelMutex statsMutex;
    public static KernelSemaphore sem;
    public static long consumedSum;
    public static long lastConsumed;
    public static long stopFlag;

    private IpcHub() {
    }

    public static void init() {
        channel = new MessageChannel(16);
        statsMutex = new KernelMutex();
        sem = new KernelSemaphore(1);
        consumedSum = 0L;
        lastConsumed = 0L;
        stopFlag = 0L;
    }
}
