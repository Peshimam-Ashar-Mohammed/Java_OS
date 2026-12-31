package org.javaos.kernel.task;

/**
 * Shared binary layout constants for the J-Task Control Block (TCB) table in {@code .bss}
 * and the 160-byte x86_64 interrupt/context-switch stack frame.
 *
 * <p>Kept free of hardware intrinsics so host-side JUnit tests can verify exact offsets,
 * alignment, and stack-frame construction.</p>
 */
public final class TaskLayout {

    public static final int MAX_TASKS = 8;
    public static final long SCHED_STATE_OFFSET = 0x4400L;
    public static final long TCB_TABLE_OFFSET = 0x4500L;
    public static final long TCB_STRIDE = 128L;

    /** Scheduler header offsets relative to {@code bssBase() + SCHED_STATE_OFFSET}. */
    public static final long SCHED_TASK_COUNT = 0x00L;
    public static final long SCHED_CURRENT_ID = 0x08L;
    public static final long SCHED_RUNNING = 0x10L;
    public static final long SCHED_IN_SCHEDULER = 0x18L;
    public static final long SCHED_LOCK_DEPTH = 0x20L;
    public static final long SCHED_SWITCH_COUNT = 0x28L;
    public static final long SCHED_PREEMPT_COUNT = 0x30L;
    public static final long SCHED_DEFERRED_COUNT = 0x38L;
    public static final long SCHED_QUANTUM_TICKS = 0x40L;
    public static final long SCHED_SLICE_TICKS = 0x48L;

    /** TCB field offsets relative to each 128-byte TCB slot. */
    public static final long TCB_ID = 0x00L;
    public static final long TCB_STATE = 0x08L;
    public static final long TCB_SAVED_RSP = 0x10L;
    public static final long TCB_STACK_BASE = 0x18L;
    public static final long TCB_STACK_TOP = 0x20L;
    public static final long TCB_ENTRY_ADDR = 0x28L;
    public static final long TCB_ARG = 0x30L;
    public static final long TCB_RUN_TICKS = 0x38L;
    public static final long TCB_SWITCH_IN_COUNT = 0x40L;

    /** Dedicated VMM stack region: 4 KiB unmapped guard page + 16 KiB RW+NX stack per task. */
    public static final long STACK_REGION_BASE = 0xFFFF_FFFF_A100_0000L;
    public static final long GUARD_PAGE_SIZE = 0x1000L;
    public static final long TASK_STACK_PAGES = 4L;
    public static final long TASK_STACK_SIZE = TASK_STACK_PAGES * 0x1000L; // 16 KiB
    public static final long STACK_STRIDE = GUARD_PAGE_SIZE + TASK_STACK_SIZE; // 20 KiB

    /** Saved context frame layout (20 qwords = 160 bytes) matching {@code emitPushAllGprs} + {@code iretq}. */
    public static final int CTX_FRAME_SIZE = 160;
    public static final int CTX_R15 = 0x00;
    public static final int CTX_R14 = 0x08;
    public static final int CTX_R13 = 0x10;
    public static final int CTX_R12 = 0x18;
    public static final int CTX_R11 = 0x20;
    public static final int CTX_R10 = 0x28;
    public static final int CTX_R9 = 0x30;
    public static final int CTX_R8 = 0x38;
    public static final int CTX_RBP = 0x40;
    public static final int CTX_RDI = 0x48;
    public static final int CTX_RSI = 0x50;
    public static final int CTX_RDX = 0x58;
    public static final int CTX_RCX = 0x60;
    public static final int CTX_RBX = 0x68;
    public static final int CTX_RAX = 0x70;
    public static final int CTX_RIP = 0x78;
    public static final int CTX_CS = 0x80;
    public static final int CTX_RFLAGS = 0x88;
    public static final int CTX_RSP = 0x90;
    public static final int CTX_SS = 0x98;

    public static final long KERNEL_CS = 0x08L;
    public static final long KERNEL_SS = 0x10L;
    public static final long INITIAL_RFLAGS = 0x202L; // reserved bit 1 + IF=1

    private TaskLayout() {
    }

    /** Returns the virtual base address of the task's mapped 16 KiB stack (after its guard page). */
    public static long stackBaseForTask(int taskId) {
        return STACK_REGION_BASE + (long) taskId * STACK_STRIDE + GUARD_PAGE_SIZE;
    }

    /** Returns the guard page address immediately below the task's stack. */
    public static long guardPageForTask(int taskId) {
        return STACK_REGION_BASE + (long) taskId * STACK_STRIDE;
    }

    /**
     * Computes the initial {@code RSP} placed into a new task's {@code iretq} frame so that
     * {@code RSP % 16 == 8} on entry (matching System V AMD64 ABI after a {@code call}).
     */
    public static long initialEntryRsp(long stackTop) {
        if ((stackTop & 0xFL) != 0L) {
            throw new IllegalArgumentException("stackTop must be 16-byte aligned");
        }
        return stackTop - 8L;
    }

    /** Computes the starting address of the 160-byte synthetic context frame on the new stack. */
    public static long initialContextRsp(long stackTop) {
        return stackTop - 16L - CTX_FRAME_SIZE;
    }
}
