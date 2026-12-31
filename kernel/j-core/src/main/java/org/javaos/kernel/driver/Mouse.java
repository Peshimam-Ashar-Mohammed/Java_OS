package org.javaos.kernel.driver;

import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.interrupt.LocalApic;
import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.io.PortIo;
import org.javaos.kernel.mem.UnsafeMemory;
import org.javaos.kernel.task.TaskManager;
import org.javaos.kernel.task.TaskState;

/** Interrupt-driven three-button PS/2 auxiliary-device driver. Events are decoded in IRQ12. */
public final class Mouse {
    private static final int DATA = 0x60;
    private static final int STATUS_COMMAND = 0x64;
    private static final long BASE_OFF = 0x8000L;
    private static final long EVENTS_OFF = BASE_OFF + 0x80L;
    private static final int QUEUE_SIZE = 32;
    private static final int QUEUE_MASK = QUEUE_SIZE - 1;

    private Mouse() { }

    /** Enables the i8042 auxiliary port and standard three-byte mouse packets. */
    public static int init() {
        long s = UnsafeMemory.bssBase() + BASE_OFF;
        UnsafeMemory.writeLong(s, 0L);
        UnsafeMemory.writeLong(s + 8L, 0L);
        UnsafeMemory.writeLong(s + 16L, 0L);
        UnsafeMemory.writeLong(s + 24L, 0L);
        UnsafeMemory.writeLong(s + 32L, 0L);
        UnsafeMemory.writeLong(s + 40L, 0L);
        UnsafeMemory.writeLong(s + 48L, 0L);
        UnsafeMemory.writeLong(s + 56L, -1L);
        flushOutput();
        waitInputClear();
        PortIo.outByte(STATUS_COMMAND, 0xA8); // Enable auxiliary port clock.
        waitInputClear();
        PortIo.outByte(STATUS_COMMAND, 0x20);
        int cfg = readOutput();
        if (cfg < 0) return -1;
        cfg = (cfg | 0x02) & ~0x20; // IRQ12 enabled, auxiliary clock enabled.
        waitInputClear();
        PortIo.outByte(STATUS_COMMAND, 0x60);
        waitInputClear();
        PortIo.outByte(DATA, cfg);
        if (sendAux(0xF6) != 0 || sendAux(0xF4) != 0) return -2;
        return 0;
    }

    /** IRQ12 callback: packet assembly and bounded event enqueue only; never renders. */
    public static void onIrq() {
        int status = PortIo.inByte(STATUS_COMMAND);
        if ((status & 1) != 0 && (status & 0x20) != 0) {
            int value = PortIo.inByte(DATA);
            long s = UnsafeMemory.bssBase() + BASE_OFF;
            int index = (int) UnsafeMemory.readLong(s + 16L);
            if (index == 0) {
                if ((value & 0x08) != 0) {
                    UnsafeMemory.writeLong(s + 24L, value);
                    UnsafeMemory.writeLong(s + 16L, 1L);
                }
            } else if (index == 1) {
                UnsafeMemory.writeLong(s + 32L, value);
                UnsafeMemory.writeLong(s + 16L, 2L);
            } else {
                UnsafeMemory.writeLong(s + 40L, value);
                UnsafeMemory.writeLong(s + 16L, 0L);
                int first = (int) UnsafeMemory.readLong(s + 24L);
                int dx = (int) UnsafeMemory.readLong(s + 32L);
                int dy = value;
                if ((first & 0x40) == 0 && (first & 0x80) == 0) {
                    if ((first & 0x10) != 0) dx = dx - 256;
                    if ((first & 0x20) != 0) dy = dy - 256;
                    dy = -dy;
                    enqueue(dx, dy, first & 7);
                }
            }
        }
        LocalApic.sendEoi();
    }

    /** Non-blocking dequeue into event[0]=dx, event[1]=dy, event[2]=buttons. */
    public static int tryReadEvent(int[] event) {
        if (event == null || event.length < 3) return 0;
        long flags = Interrupts.enterCritical();
        long s = UnsafeMemory.bssBase() + BASE_OFF;
        long head = UnsafeMemory.readLong(s);
        long tail = UnsafeMemory.readLong(s + 8L);
        if (head == tail) { Interrupts.exitCritical(flags); return 0; }
        long p = UnsafeMemory.bssBase() + EVENTS_OFF + head * 24L;
        event[0] = (int) UnsafeMemory.readLong(p);
        event[1] = (int) UnsafeMemory.readLong(p + 8L);
        event[2] = (int) UnsafeMemory.readLong(p + 16L);
        UnsafeMemory.writeLong(s, (head + 1L) & QUEUE_MASK);
        Interrupts.exitCritical(flags);
        return 1;
    }

    /** Blocks the caller without polling until IRQ12 queues an event. */
    public static void readEventBlocking(int taskId, int[] event) {
        while (true) {
            long flags = Interrupts.enterCritical();
            long s = UnsafeMemory.bssBase() + BASE_OFF;
            long head = UnsafeMemory.readLong(s);
            long tail = UnsafeMemory.readLong(s + 8L);
            if (head != tail) {
                long p = UnsafeMemory.bssBase() + EVENTS_OFF + head * 24L;
                event[0] = (int) UnsafeMemory.readLong(p);
                event[1] = (int) UnsafeMemory.readLong(p + 8L);
                event[2] = (int) UnsafeMemory.readLong(p + 16L);
                UnsafeMemory.writeLong(s, (head + 1L) & QUEUE_MASK);
                Interrupts.exitCritical(flags);
                return;
            }
            UnsafeMemory.writeLong(s + 56L, taskId);
            TaskManager.setState(taskId, TaskState.BLOCKED);
            Interrupts.exitCritical(flags);
            Cpu.cli();
            if (TaskManager.getState(taskId) == TaskState.BLOCKED) {
                Cpu.sti();
                Cpu.haltOnce();
            } else {
                Cpu.sti();
            }
        }
    }

    public static long irqCount() { return UnsafeMemory.readLong(UnsafeMemory.bssBase() + BASE_OFF + 48L); }

    private static void enqueue(int dx, int dy, int buttons) {
        long s = UnsafeMemory.bssBase() + BASE_OFF;
        UnsafeMemory.writeLong(s + 48L, UnsafeMemory.readLong(s + 48L) + 1L);
        long head = UnsafeMemory.readLong(s);
        long tail = UnsafeMemory.readLong(s + 8L);
        long next = (tail + 1L) & QUEUE_MASK;
        if (next != head) {
            long p = UnsafeMemory.bssBase() + EVENTS_OFF + tail * 24L;
            UnsafeMemory.writeLong(p, dx);
            UnsafeMemory.writeLong(p + 8L, dy);
            UnsafeMemory.writeLong(p + 16L, buttons);
            UnsafeMemory.writeLong(s + 8L, next);
        }
        long waiter = UnsafeMemory.readLong(s + 56L);
        if (waiter >= 0L) {
            UnsafeMemory.writeLong(s + 56L, -1L);
            TaskManager.setState((int) waiter, TaskState.READY);
        }
    }

    private static int sendAux(int command) {
        waitInputClear();
        PortIo.outByte(STATUS_COMMAND, 0xD4);
        waitInputClear();
        PortIo.outByte(DATA, command);
        int tries = 100000;
        while (tries > 0) {
            if ((PortIo.inByte(STATUS_COMMAND) & 1) != 0) return PortIo.inByte(DATA) == 0xFA ? 0 : -1;
            tries = tries - 1;
        }
        return -1;
    }

    private static int readOutput() {
        int tries = 100000;
        while (tries > 0) {
            if ((PortIo.inByte(STATUS_COMMAND) & 1) != 0) return PortIo.inByte(DATA);
            tries = tries - 1;
        }
        return -1;
    }

    private static void flushOutput() {
        int tries = 10000;
        while (tries > 0 && (PortIo.inByte(STATUS_COMMAND) & 1) != 0) {
            PortIo.inByte(DATA);
            tries = tries - 1;
        }
    }

    private static void waitInputClear() {
        int tries = 100000;
        while (tries > 0) {
            if ((PortIo.inByte(STATUS_COMMAND) & 2) == 0) return;
            tries = tries - 1;
        }
    }
}
