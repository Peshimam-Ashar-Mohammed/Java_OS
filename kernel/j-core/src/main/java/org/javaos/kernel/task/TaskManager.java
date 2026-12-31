package org.javaos.kernel.task;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.mem.BareMetalPmm;
import org.javaos.kernel.mem.BareMetalVmm;
import org.javaos.kernel.mem.UnsafeMemory;

/**
 * Pure-Java Task Control Block (TCB) and kernel stack manager (<b>J-Task</b>) compiled by J-AOT.
 *
 * <p>Each non-bootstrap task receives a dedicated 16 KiB {@code RW+NX} kernel stack mapped
 * through {@link BareMetalVmm} and protected below by an unmapped 4 KiB guard page.
 * Initial stack frames mirror the exact 160-byte layout consumed by {@code timer_irq_stub}'s
 * {@code pop r15..rax; iretq} sequence.</p>
 */
public final class TaskManager {

    private TaskManager() {
    }

    /** J-AOT intrinsic returning native virtual address of {@link #taskBootstrap(KernelTaskBody)}. */
    public static long bootstrapAddress() {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }

    /** Returns {@code .bss} virtual address of the TCB slot for {@code taskId}. */
    public static long tcbAddr(int taskId) {
        return UnsafeMemory.bssBase() + TaskLayout.TCB_TABLE_OFFSET + (long) taskId * TaskLayout.TCB_STRIDE;
    }

    /** Clears all TCB slots and registers task {@code 0} as the running bootstrap/idle task. */
    public static void initBootstrapTask() {
        long base = UnsafeMemory.bssBase() + TaskLayout.TCB_TABLE_OFFSET;
        long totalBytes = (long) TaskLayout.MAX_TASKS * TaskLayout.TCB_STRIDE;
        long off = 0L;
        while (off < totalBytes) {
            UnsafeMemory.writeLong(base + off, 0L);
            off = off + 8L;
        }

        // Task 0 = bootstrap kernel context (runs on Limine's initial boot stack)
        long tcb0 = tcbAddr(0);
        UnsafeMemory.writeLong(tcb0 + TaskLayout.TCB_ID, 0L);
        UnsafeMemory.writeLong(tcb0 + TaskLayout.TCB_STATE, TaskState.RUNNING);
        UnsafeMemory.writeLong(tcb0 + TaskLayout.TCB_SAVED_RSP, 0L);
        UnsafeMemory.writeLong(tcb0 + TaskLayout.TCB_STACK_BASE, 0L);
        UnsafeMemory.writeLong(tcb0 + TaskLayout.TCB_STACK_TOP, 0L);
        UnsafeMemory.writeLong(tcb0 + TaskLayout.TCB_ENTRY_ADDR, 0L);
        UnsafeMemory.writeLong(tcb0 + TaskLayout.TCB_ARG, 0L);
        UnsafeMemory.writeLong(tcb0 + TaskLayout.TCB_RUN_TICKS, 0L);
        UnsafeMemory.writeLong(tcb0 + TaskLayout.TCB_SWITCH_IN_COUNT, 1L);
    }

    /**
     * Creates a new {@code READY} kernel task backed by its own 16 KiB VMM-mapped stack
     * (with an unmapped 4 KiB guard page underneath) and a synthetic 160-byte {@code iretq} frame.
     *
     * @return assigned task ID ({@code 1..MAX_TASKS-1}), or negative error code on failure.
     */
    public static int createTask(KernelTaskBody body) {
        if (body == null) {
            return -1;
        }
        long savedFlags = Interrupts.enterCritical();

        int id = 1;
        while (id < TaskLayout.MAX_TASKS) {
            long tcb = tcbAddr(id);
            if (UnsafeMemory.readLong(tcb + TaskLayout.TCB_STATE) == TaskState.FREE) {
                break;
            }
            id = id + 1;
        }
        if (id >= TaskLayout.MAX_TASKS) {
            Interrupts.exitCritical(savedFlags);
            return -2; // No free TCB slot
        }

        long stackBase = TaskLayout.STACK_REGION_BASE + (long) id * TaskLayout.STACK_STRIDE + TaskLayout.GUARD_PAGE_SIZE;
        long stackTop = stackBase + TaskLayout.TASK_STACK_SIZE;
        long rwNx = 3L | (1L << 63);

        // Guard page immediately below stackBase intentionally remains unmapped!
        long p = 0L;
        while (p < TaskLayout.TASK_STACK_PAGES) {
            long frame = BareMetalPmm.allocFrame();
            if (frame == 0L) {
                Interrupts.exitCritical(savedFlags);
                return -3;
            }
            int mapped = BareMetalVmm.mapPage(stackBase + (p << 12), frame, rwNx);
            if (mapped != 0) {
                Interrupts.exitCritical(savedFlags);
                return -4;
            }
            p = p + 1L;
        }

        // Build synthetic 160-byte context frame on the new stack (exact System V alignment: entry RSP % 16 == 8)
        long entryAddr = bootstrapAddress();
        long entryRsp = stackTop - 8L;
        long ctxRsp = stackTop - 16L - TaskLayout.CTX_FRAME_SIZE;

        // Zero entire 160-byte context frame + top 16 bytes
        long z = 0L;
        while (z < TaskLayout.CTX_FRAME_SIZE + 16L) {
            UnsafeMemory.writeLong(ctxRsp + z, 0L);
            z = z + 8L;
        }

        // Return address slot at [stackTop - 8] points back to bootstrapAddress only as safeguard;
        // taskBootstrap itself marks TERMINATED and halts in a loop with IF=1.
        UnsafeMemory.writeLong(entryRsp, entryAddr);

        // Populate GPR + iretq frame fields
        UnsafeMemory.writeLong(ctxRsp + TaskLayout.CTX_RDI, objectToLong(body));
        UnsafeMemory.writeLong(ctxRsp + TaskLayout.CTX_RIP, entryAddr);
        UnsafeMemory.writeLong(ctxRsp + TaskLayout.CTX_CS, TaskLayout.KERNEL_CS);
        UnsafeMemory.writeLong(ctxRsp + TaskLayout.CTX_RFLAGS, TaskLayout.INITIAL_RFLAGS);
        UnsafeMemory.writeLong(ctxRsp + TaskLayout.CTX_RSP, entryRsp);
        UnsafeMemory.writeLong(ctxRsp + TaskLayout.CTX_SS, TaskLayout.KERNEL_SS);

        long tcb = tcbAddr(id);
        UnsafeMemory.writeLong(tcb + TaskLayout.TCB_ID, id);
        UnsafeMemory.writeLong(tcb + TaskLayout.TCB_STATE, TaskState.READY);
        UnsafeMemory.writeLong(tcb + TaskLayout.TCB_SAVED_RSP, ctxRsp);
        UnsafeMemory.writeLong(tcb + TaskLayout.TCB_STACK_BASE, stackBase);
        UnsafeMemory.writeLong(tcb + TaskLayout.TCB_STACK_TOP, stackTop);
        UnsafeMemory.writeLong(tcb + TaskLayout.TCB_ENTRY_ADDR, entryAddr);
        UnsafeMemory.writeLong(tcb + TaskLayout.TCB_ARG, objectToLong(body));
        UnsafeMemory.writeLong(tcb + TaskLayout.TCB_RUN_TICKS, 0L);
        UnsafeMemory.writeLong(tcb + TaskLayout.TCB_SWITCH_IN_COUNT, 0L);

        long countAddr = UnsafeMemory.bssBase() + TaskLayout.SCHED_STATE_OFFSET + TaskLayout.SCHED_TASK_COUNT;
        UnsafeMemory.writeLong(countAddr, UnsafeMemory.readLong(countAddr) + 1L);

        Interrupts.exitCritical(savedFlags);
        return id;
    }

    /**
     * Common native entry point for every created task. Receives the {@link KernelTaskBody}
     * reference in {@code RDI}, dispatches {@link KernelTaskBody#run()} polymorphically,
     * marks the task {@link TaskState#TERMINATED}, and waits with interrupts enabled until
     * the timer preempts it permanently.
     */
    public static void taskBootstrap(KernelTaskBody body) {
        body.run();
        markCurrentTerminated();
        while (true) {
            Cpu.sti();
            Cpu.haltOnce();
        }
    }

    /** Marks the currently running task as {@link TaskState#TERMINATED}. */
    public static void markCurrentTerminated() {
        long savedFlags = Interrupts.enterCritical();
        int curId = Scheduler.currentTaskId();
        if (curId != 0) {
            long tcb = tcbAddr(curId);
            UnsafeMemory.writeLong(tcb + TaskLayout.TCB_STATE, TaskState.TERMINATED);
        }
        Interrupts.exitCritical(savedFlags);
    }

    public static int getState(int taskId) {
        if (taskId < 0 || taskId >= TaskLayout.MAX_TASKS) {
            return TaskState.FREE;
        }
        return (int) UnsafeMemory.readLong(tcbAddr(taskId) + TaskLayout.TCB_STATE);
    }

    public static void setState(int taskId, int state) {
        if (taskId >= 0 && taskId < TaskLayout.MAX_TASKS) {
            UnsafeMemory.writeLong(tcbAddr(taskId) + TaskLayout.TCB_STATE, state);
        }
    }

    public static long getRunTicks(int taskId) {
        return UnsafeMemory.readLong(tcbAddr(taskId) + TaskLayout.TCB_RUN_TICKS);
    }

    public static long getSwitchInCount(int taskId) {
        return UnsafeMemory.readLong(tcbAddr(taskId) + TaskLayout.TCB_SWITCH_IN_COUNT);
    }

    public static long getStackBase(int taskId) {
        return UnsafeMemory.readLong(tcbAddr(taskId) + TaskLayout.TCB_STACK_BASE);
    }

    /** Converts a JVM-X object pointer to raw 64-bit address (compiled as identity on {@code rax}). */
    private static long objectToLong(KernelTaskBody body) {
        return unsafeRefToLong(body);
    }

    /** J-AOT intrinsic hook — wait: we can add this tiny intrinsic right below! */
    public static long unsafeRefToLong(KernelTaskBody body) {
        throw new UnsupportedOperationException("Bare-metal J-AOT intrinsic");
    }
}
