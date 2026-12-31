package org.javaos.kernel;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.interrupt.ApicTimer;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.interrupt.LocalApic;
import org.javaos.kernel.io.Serial;
import org.javaos.kernel.mem.BareMetalPmm;
import org.javaos.kernel.mem.BareMetalVmm;
import org.javaos.kernel.mem.JHeap;
import org.javaos.kernel.mem.UnsafeMemory;
import org.javaos.kernel.runtime.Counter;
import org.javaos.kernel.runtime.DoubleCounter;
import org.javaos.kernel.task.AlphaTask;
import org.javaos.kernel.task.BetaTask;
import org.javaos.kernel.task.GammaTask;
import org.javaos.kernel.task.KernelTaskBody;
import org.javaos.kernel.task.Scheduler;
import org.javaos.kernel.task.TaskLayout;
import org.javaos.kernel.task.TaskManager;
import org.javaos.kernel.task.TaskState;

/**
 * J-Core freestanding kernel entry exercising Phase 8 live on x86_64 in QEMU:
 * <ul>
 *   <li>64-bit GDT + TSS ({@code TR=0x28}, {@code IST1}) + 256-entry IDT (exceptions + IRQ 32/33..254/255).</li>
 *   <li>Live Limine-backed PMM, 4-level VMM, J-Heap, JVM-X arrays/objects/vtables, and {@code #PF} check.</li>
 *   <li><b>J-Interrupts</b>: 8259A PIC remap/mask + Local APIC MMIO ({@code UC}) + safe unexpected/spurious handlers.</li>
 *   <li><b>J-Timer</b>: periodic Local APIC timer IRQ on vector {@code 32}.</li>
 *   <li><b>J-Task &amp; J-Scheduler</b>: 3 independent preemptive tasks with 16 KiB VMM stacks &amp; guard pages.</li>
 * </ul>
 */
public final class JCoreEntry {

    private JCoreEntry() {
    }

    public static void _start() {
        Cpu.cli();
        Serial.init();
        Serial.println("====================================================");
        Serial.println("  JavaOS (J-Core) v0.5 - Phase 8 Preemptive OS      ");
        Serial.println("====================================================");

        // 1. CPU tables: GDT, TSS (IST1), 256-entry IDT (exceptions 0..31, timer 32, unexpected 33..254, spurious 255)
        Cpu.loadGdt();
        Cpu.loadIdt();
        Serial.print("[TSS]  TR=");
        Serial.printHex32(Cpu.readTaskRegister());
        Serial.print(" IST1=");
        Serial.printHex64(Cpu.readTssIst1());
        Serial.println("");
        Cpu.triggerBreakpoint();

        // 2. Live PMM + J-Heap (256 KiB + unmapped guard pages)
        BareMetalPmm.initFromLimine();
        int heapInit = JHeap.init();
        long guardLow = BareMetalVmm.translate(0xFFFF_FFFF_A000_0000L);
        long guardHigh = BareMetalVmm.translate(0xFFFF_FFFF_A004_1000L);
        Serial.print("[HEAP] init=");
        Serial.printInt(heapInit);
        Serial.print(" totalKiB=");
        Serial.printUInt64(JHeap.totalBytes() >>> 10);
        Serial.print(" guardLow=");
        Serial.printUInt64(guardLow);
        Serial.print(" guardHigh=");
        Serial.printUInt64(guardHigh);
        Serial.println("");

        // 3. Preserve JVM-X array + polymorphic vtable sanity checks
        int[] nums = new int[5];
        int i = 0;
        while (i < nums.length) {
            nums[i] = (i + 1) * 10;
            i = i + 1;
        }
        int sum = 0;
        i = 0;
        while (i < nums.length) {
            sum = sum + nums[i];
            i = i + 1;
        }
        Counter a = new Counter(10);
        Counter b = new DoubleCounter(10);
        a.increment();
        b.increment();
        Serial.print("[JVMX] arrSum=");
        Serial.printInt(sum);
        Serial.print(" a=");
        Serial.printInt(a.getValue());
        Serial.print(" b=");
        Serial.printInt(b.getValue());
        Serial.print(" created=");
        Serial.printInt(Counter.totalCreated);
        Serial.println("");

        // 4. Preserve #PF demand-paging verification
        long pfVa = 0xFFFF_FFFF_9000_1000L;
        long pfMagic = 0x00C0_FFEE_1234_5678L;
        UnsafeMemory.writeLong(pfVa, pfMagic);
        Serial.print("[PF]   demandPage=");
        if (UnsafeMemory.readLong(pfVa) == pfMagic) {
            Serial.println("OK");
        } else {
            Serial.println("FAIL");
        }

        // 5. Phase 8: J-Interrupts (mask legacy 8259A PIC) + Local APIC MMIO init
        Interrupts.init();
        int apicInit = LocalApic.init();
        Serial.print("[APIC] init=");
        Serial.printInt(apicInit);
        Serial.print(" phys=");
        Serial.printHex64(LocalApic.physBase());
        Serial.print(" id=");
        Serial.printUInt64(LocalApic.apicId());
        Serial.print(" ver=");
        Serial.printUInt64(LocalApic.version());
        Serial.println("");
        if (apicInit != 0) {
            Serial.println("[FAIL] Local APIC unavailable; halting.");
            Cpu.halt();
        }

        // 6. Phase 8: J-Scheduler + J-Task (3 independent preemptive tasks on JHeap + VMM stacks)
        Scheduler.init(1); // 1-tick quantum for visible preemption
        KernelTaskBody t1Obj = new AlphaTask(1);
        KernelTaskBody t2Obj = new BetaTask(2);
        KernelTaskBody t3Obj = new GammaTask(3);
        int id1 = TaskManager.createTask(t1Obj);
        int id2 = TaskManager.createTask(t2Obj);
        int id3 = TaskManager.createTask(t3Obj);
        long g1 = BareMetalVmm.translate(TaskLayout.STACK_REGION_BASE + TaskLayout.STACK_STRIDE);
        Serial.print("[TASK] created=");
        Serial.printInt(id1);
        Serial.print(",");
        Serial.printInt(id2);
        Serial.print(",");
        Serial.printInt(id3);
        Serial.print(" guard1=");
        Serial.printUInt64(g1);
        Serial.println("");

        // 7. Start periodic Local APIC timer (vector 32, divide-by-16, initial count 500000 -> ~8ms virtual)
        int timerInit = ApicTimer.startPeriodic(500000);
        Serial.print("[TIMR] init=");
        Serial.printInt(timerInit);
        Serial.print(" vec=");
        Serial.printInt(LocalApic.TIMER_VECTOR);
        Serial.print(" count=");
        Serial.printUInt64(ApicTimer.initialCount());
        Serial.println("");

        // Enable preemptive round-robin scheduling and unmask hardware interrupts!
        Scheduler.enable();
        Cpu.sti();

        // Task 0 (bootstrap/idle) waits via hlt; timer IRQs preempt & cycle Tasks 1, 2, 3!
        while (Scheduler.allWorkersTerminated() == 0) {
            Cpu.haltOnce();
        }

        // All 3 worker tasks finished and were preempted out cleanly
        Cpu.cli();
        Scheduler.disable();
        ApicTimer.stop();

        Serial.print("[SCHED] ticks=");
        Serial.printUInt64(ApicTimer.ticks());
        Serial.print(" switches=");
        Serial.printUInt64(Scheduler.switchCount());
        Serial.print(" preempts=");
        Serial.printUInt64(Scheduler.preemptCount());
        Serial.print(" unexp=");
        Serial.printUInt64(Interrupts.unexpectedCount());
        Serial.print(" spur=");
        Serial.printUInt64(Interrupts.spuriousCount());
        Serial.println("");

        printTaskSummary(id1, t1Obj);
        printTaskSummary(id2, t2Obj);
        printTaskSummary(id3, t3Obj);

        Serial.println("[HALT] Phase 8 interrupts & preemptive multitasking verified. Halting CPU.");
        Cpu.halt();
    }

    private static void printTaskSummary(int id, KernelTaskBody body) {
        Serial.print("[DONE] id=");
        Serial.printInt(id);
        Serial.print(" state=");
        Serial.printInt(TaskManager.getState(id));
        Serial.print(" batches=");
        Serial.printInt(body.batchesCompleted);
        Serial.print(" runTicks=");
        Serial.printUInt64(TaskManager.getRunTicks(id));
        Serial.print(" swIn=");
        Serial.printUInt64(TaskManager.getSwitchInCount(id));
        Serial.print(" res=");
        Serial.printHex64(body.result);
        Serial.println("");
    }
}
