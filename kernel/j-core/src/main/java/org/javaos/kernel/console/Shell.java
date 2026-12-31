package org.javaos.kernel.console;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.driver.Keyboard;
import org.javaos.kernel.driver.SerialRx;
import org.javaos.kernel.interrupt.AcpiMadt;
import org.javaos.kernel.interrupt.ApicTimer;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.interrupt.IoApic;
import org.javaos.kernel.interrupt.LocalApic;
import org.javaos.kernel.io.PortIo;
import org.javaos.kernel.io.Serial;
import org.javaos.kernel.ipc.IpcHub;
import org.javaos.kernel.mem.BareMetalPmm;
import org.javaos.kernel.mem.JHeap;
import org.javaos.kernel.task.Scheduler;
import org.javaos.kernel.task.TaskLayout;
import org.javaos.kernel.task.TaskManager;
import org.javaos.kernel.task.TaskState;

/**
 * Interactive kernel shell (<b>J-Shell</b>) providing live inspection and control over
 * JavaOS hardware, tasks, memory, interrupts, and IPC.
 *
 * <p>Supported commands: {@code help}, {@code clear}, {@code info}, {@code tasks},
 * {@code ps}, {@code mem}, {@code uptime}, {@code echo}, {@code ipc}, {@code reboot},
 * {@code shutdown}.</p>
 */
public final class Shell {

    public static final int CMD_UNKNOWN = -1;
    public static final int CMD_EMPTY = 0;
    public static final int CMD_HELP = 1;
    public static final int CMD_CLEAR = 2;
    public static final int CMD_INFO = 3;
    public static final int CMD_TASKS = 4;
    public static final int CMD_PS = 5;
    public static final int CMD_MEM = 6;
    public static final int CMD_UPTIME = 7;
    public static final int CMD_ECHO = 8;
    public static final int CMD_IPC = 9;
    public static final int CMD_REBOOT = 10;
    public static final int CMD_SHUTDOWN = 11;
    public static final int CMD_HEAP = 12;
    public static final int CMD_VERSION = 13;

    private Shell() {
    }

    /** Executes one parsed command line and returns {@code 1} if shell should stop (shutdown). */
    public static int executeLine(byte[] buf, int rawLen) {
        int start = 0;
        while (start < rawLen && buf[start] == ' ') {
            start = start + 1;
        }
        int end = rawLen;
        while (end > start && buf[end - 1] == ' ') {
            end = end - 1;
        }
        int cmd = parseCommandId(buf, start, end);
        if (cmd == CMD_EMPTY) {
            return 0;
        }
        if (cmd == CMD_HELP) {
            cmdHelp();
            return 0;
        }
        if (cmd == CMD_CLEAR) {
            Console.clearScreen();
            return 0;
        }
        if (cmd == CMD_INFO) {
            cmdInfo();
            return 0;
        }
        if (cmd == CMD_TASKS) {
            cmdTasks(0);
            return 0;
        }
        if (cmd == CMD_PS) {
            cmdTasks(1);
            return 0;
        }
        if (cmd == CMD_MEM) {
            cmdMem();
            return 0;
        }
        if (cmd == CMD_HEAP) {
            cmdHeap();
            return 0;
        }
        if (cmd == CMD_VERSION) {
            cmdVersion();
            return 0;
        }
        if (cmd == CMD_UPTIME) {
            cmdUptime();
            return 0;
        }
        if (cmd == CMD_ECHO) {
            cmdEcho(buf, start, end);
            return 0;
        }
        if (cmd == CMD_IPC) {
            cmdIpc();
            return 0;
        }
        if (cmd == CMD_REBOOT) {
            cmdReboot();
            return 1;
        }
        if (cmd == CMD_SHUTDOWN) {
            cmdShutdown();
            return 1;
        }
        Console.printError("Unknown command: ");
        int i = start;
        while (i < end && buf[i] != ' ') {
            Console.putChar(buf[i] & 0xFF);
            i = i + 1;
        }
        Console.println(" (type 'help')");
        return 0;
    }

    /** Host-testable command parser operating directly on ASCII byte slices. */
    public static int parseCommandId(byte[] buf, int start, int end) {
        if (start >= end) {
            return CMD_EMPTY;
        }
        int cmdEnd = start;
        while (cmdEnd < end && buf[cmdEnd] != ' ') {
            cmdEnd = cmdEnd + 1;
        }
        int len = cmdEnd - start;

        if (len == 2 && match2(buf, start, 'p', 's')) return CMD_PS;
        if (len == 3) {
            if (match3(buf, start, 'm', 'e', 'm')) return CMD_MEM;
            if (match3(buf, start, 'i', 'p', 'c')) return CMD_IPC;
        }
        if (len == 4 && match4(buf, start, 'h', 'e', 'a', 'p')) return CMD_HEAP;
        if (len == 4) {
            if (match4(buf, start, 'h', 'e', 'l', 'p')) return CMD_HELP;
            if (match4(buf, start, 'i', 'n', 'f', 'o')) return CMD_INFO;
            if (match4(buf, start, 'e', 'c', 'h', 'o')) return CMD_ECHO;
        }
        if (len == 5) {
            if (match4(buf, start, 'c', 'l', 'e', 'a') && eq(buf, start + 4, 'r')) return CMD_CLEAR;
            if (match4(buf, start, 't', 'a', 's', 'k') && eq(buf, start + 4, 's')) return CMD_TASKS;
        }
        if (len == 6) {
            if (match4(buf, start, 'u', 'p', 't', 'i') && match2(buf, start + 4, 'm', 'e')) return CMD_UPTIME;
            if (match4(buf, start, 'r', 'e', 'b', 'o') && match2(buf, start + 4, 'o', 't')) return CMD_REBOOT;
        }
        if (len == 7 && match4(buf, start, 'v', 'e', 'r', 's') && match3(buf, start + 4, 'i', 'o', 'n')) return CMD_VERSION;
        if (len == 8) {
            if (match4(buf, start, 's', 'h', 'u', 't') && match4(buf, start + 4, 'd', 'o', 'w', 'n')) return CMD_SHUTDOWN;
        }
        return CMD_UNKNOWN;
    }

    private static void cmdHelp() {
        Console.println("JavaOS J-Shell Commands:");
        Console.println("  help      Show this command list");
        Console.println("  clear     Clear serial console screen");
        Console.println("  info      Show live OS, ACPI, APIC, and IOAPIC info");
        Console.println("  tasks     List live kernel tasks");
        Console.println("  ps        Show detailed task table");
        Console.println("  mem       Show live PMM and J-Heap statistics");
        Console.println("  heap      Show live J-Heap statistics");
        Console.println("  uptime    Show live timer ticks and scheduler counters");
        Console.println("  echo      Echo arguments");
        Console.println("  ipc       Show live IPC channel, mutex, and IRQ stats");
        Console.println("  version   Show JavaOS version and architecture");
        Console.println("  reboot    Reset system via PS/2 controller");
        Console.println("  shutdown  Stop scheduler and power off QEMU");
    }

    private static void cmdInfo() {
        long flags = Interrupts.enterCritical();
        Serial.println("JavaOS (J-Core) v0.6 - x86_64 Pure Java 21 (J-AOT + JVM-X)");
        Serial.print("  ACPI rev=");
        Serial.printUInt64(AcpiMadt.acpiRevision());
        Serial.print(" iso=");
        Serial.printUInt64(AcpiMadt.isoCount());
        Serial.print(" irq1Gsi=");
        Serial.printUInt64(AcpiMadt.irq1Gsi());
        Serial.print(" irq4Gsi=");
        Serial.printUInt64(AcpiMadt.irq4Gsi());
        Serial.println("");
        Serial.print("  LAPIC phys=");
        Serial.printHex64(LocalApic.physBase());
        Serial.print(" id=");
        Serial.printUInt64(LocalApic.apicId());
        Serial.print(" ver=");
        Serial.printUInt64(LocalApic.version());
        Serial.println("");
        Serial.print("  IOAPIC phys=");
        Serial.printHex64(AcpiMadt.ioapicPhys());
        Serial.print(" id=");
        Serial.printUInt64(AcpiMadt.ioapicId());
        Serial.print(" pins=");
        Serial.printUInt64(IoApic.maxRedirEntries());
        Serial.println("");
        Interrupts.exitCritical(flags);
    }

    private static void cmdTasks(int detailed) {
        long flags = Interrupts.enterCritical();
        long count = Scheduler.taskCount();
        int cur = Scheduler.currentTaskId();
        if (detailed != 0) {
            Serial.println("ID  STATE       TICKS  SWIN  STACK");
        } else {
            Serial.println("ID  STATE       TICKS  SWIN");
        }
        int id = 0;
        while (id < (int) count) {
            int st = TaskManager.getState(id);
            Serial.printInt(id);
            if (id == cur) {
                Serial.print("* ");
            } else {
                Serial.print("  ");
            }
            if (st == TaskState.READY) Serial.print("READY       ");
            else if (st == TaskState.RUNNING) Serial.print("RUNNING     ");
            else if (st == TaskState.BLOCKED) Serial.print("BLOCKED     ");
            else if (st == TaskState.TERMINATED) Serial.print("TERMINATED  ");
            else Serial.print("FREE        ");
            Serial.printUInt64(TaskManager.getRunTicks(id));
            Serial.print("      ");
            Serial.printUInt64(TaskManager.getSwitchInCount(id));
            if (detailed != 0) {
                Serial.print("     ");
                Serial.printHex64(TaskManager.getStackBase(id));
            }
            Serial.println("");
            id = id + 1;
        }
        Interrupts.exitCritical(flags);
    }

    private static void cmdMem() {
        long flags = Interrupts.enterCritical();
        long usable = BareMetalPmm.usableFrames();
        long alloc = BareMetalPmm.allocatedFrames();
        long free = BareMetalPmm.freeFrames();
        Serial.print("PMM:   usable=");
        Serial.printUInt64(usable);
        Serial.print("f (");
        Serial.printUInt64(usable >>> 8);
        Serial.print(" MiB) alloc=");
        Serial.printUInt64(alloc);
        Serial.print("f free=");
        Serial.printUInt64(free);
        Serial.println("f");
        Serial.print("HEAP:  total=");
        Serial.printUInt64(JHeap.totalBytes());
        Serial.print("B used=");
        Serial.printUInt64(JHeap.usedBytes());
        Serial.print("B free=");
        Serial.printUInt64(JHeap.freeBytes());
        Serial.print("B allocs=");
        Serial.printUInt64(JHeap.allocCount());
        Serial.print(" frees=");
        Serial.printUInt64(JHeap.freeCount());
        Serial.print(" slabs=");
        Serial.printUInt64(JHeap.slabHits());
        Serial.println("");
        Interrupts.exitCritical(flags);
    }

    private static void cmdHeap() {
        long flags = Interrupts.enterCritical();
        Serial.print("HEAP:  total=");
        Serial.printUInt64(JHeap.totalBytes());
        Serial.print("B used=");
        Serial.printUInt64(JHeap.usedBytes());
        Serial.print("B free=");
        Serial.printUInt64(JHeap.freeBytes());
        Serial.print("B allocs=");
        Serial.printUInt64(JHeap.allocCount());
        Serial.print(" frees=");
        Serial.printUInt64(JHeap.freeCount());
        Serial.print(" slabs=");
        Serial.printUInt64(JHeap.slabHits());
        Serial.println("");
        Interrupts.exitCritical(flags);
    }

    private static void cmdVersion() {
        Console.println("JavaOS v0.6 (J-Core, x86_64, Java 21 AOT)");
    }

    private static void cmdUptime() {
        long flags = Interrupts.enterCritical();
        long ticks = ApicTimer.ticks();
        long approxMs = ticks * 8L; // ~8ms virtual tick at 500000 / div16
        Serial.print("UPTIME: ticks=");
        Serial.printUInt64(ticks);
        Serial.print(" approxMs=");
        Serial.printUInt64(approxMs);
        Serial.print(" switches=");
        Serial.printUInt64(Scheduler.switchCount());
        Serial.print(" preempts=");
        Serial.printUInt64(Scheduler.preemptCount());
        Serial.print(" unexp=");
        Serial.printUInt64(Interrupts.unexpectedCount());
        Serial.print(" spur=");
        Serial.printUInt64(Interrupts.spuriousCount());
        Serial.println("");
        Interrupts.exitCritical(flags);
    }

    private static void cmdEcho(byte[] buf, int start, int end) {
        int i = start + 4;
        while (i < end && buf[i] == ' ') {
            i = i + 1;
        }
        long flags = Interrupts.enterCritical();
        while (i < end) {
            Serial.putChar(buf[i] & 0xFF);
            i = i + 1;
        }
        Serial.println("");
        Interrupts.exitCritical(flags);
    }

    private static void cmdIpc() {
        long flags = Interrupts.enterCritical();
        Serial.print("IPC:   sent=");
        Serial.printUInt64(IpcHub.channel.sentTotal);
        Serial.print(" recv=");
        Serial.printUInt64(IpcHub.channel.receivedTotal);
        Serial.print(" queued=");
        Serial.printInt(IpcHub.channel.count);
        Serial.print(" sum=");
        Serial.printUInt64(IpcHub.consumedSum);
        Serial.print(" last=");
        Serial.printHex64(IpcHub.lastConsumed);
        Serial.println("");
        Serial.print("SYNC:  mtxAcq=");
        Serial.printUInt64(IpcHub.statsMutex.acquireCount);
        Serial.print(" mtxCont=");
        Serial.printUInt64(IpcHub.statsMutex.contentionCount);
        Serial.print(" semAcq=");
        Serial.printUInt64(IpcHub.sem.acquireCount);
        Serial.print(" semRel=");
        Serial.printUInt64(IpcHub.sem.releaseCount);
        Serial.println("");
        Serial.print("INPUT: kbdIrq=");
        Serial.printUInt64(Keyboard.irqCount());
        Serial.print(" com1Rx=");
        Serial.printUInt64(SerialRx.rxCount());
        Serial.println("");
        Interrupts.exitCritical(flags);
    }

    private static void cmdReboot() {
        Console.println("[SYS] Rebooting via PS/2 controller...");
        Cpu.cli();
        IpcHub.stopFlag = 1L;
        ApicTimer.stop();
        PortIo.outByte(0x64, 0xFE);
        Cpu.halt();
    }

    private static void cmdShutdown() {
        Console.println("[SYS] Shutting down JavaOS. Goodbye.");
        Cpu.cli();
        IpcHub.stopFlag = 1L;
        Scheduler.disable();
        ApicTimer.stop();
        PortIo.outWord(0x604, 0x2000);  // QEMU q35 ACPI S5 power-off
        PortIo.outWord(0xB004, 0x2000); // Fallback PIIX4/Bochs power-off
        Cpu.halt();
    }

    private static boolean eq(byte[] b, int o, int c0) {
        return (b[o] & 0xFF) == c0;
    }

    private static boolean match2(byte[] b, int o, int c0, int c1) {
        return eq(b, o, c0) && eq(b, o + 1, c1);
    }

    private static boolean match3(byte[] b, int o, int c0, int c1, int c2) {
        return match2(b, o, c0, c1) && eq(b, o + 2, c2);
    }

    private static boolean match4(byte[] b, int o, int c0, int c1, int c2, int c3) {
        return match3(b, o, c0, c1, c2) && eq(b, o + 3, c3);
    }
}
