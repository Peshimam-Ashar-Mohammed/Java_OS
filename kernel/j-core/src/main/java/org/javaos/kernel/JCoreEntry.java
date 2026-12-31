package org.javaos.kernel;

import org.javaos.kernel.console.Console;
import org.javaos.kernel.console.ShellTask;
import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.driver.Keyboard;
import org.javaos.kernel.driver.Mouse;
import org.javaos.kernel.driver.SerialRx;
import org.javaos.kernel.gui.DesktopGraphics;
import org.javaos.kernel.gui.DesktopTask;
import org.javaos.kernel.interrupt.AcpiMadt;
import org.javaos.kernel.interrupt.ApicTimer;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.interrupt.IoApic;
import org.javaos.kernel.interrupt.LocalApic;
import org.javaos.kernel.io.Serial;
import org.javaos.kernel.ipc.ConsumerTask;
import org.javaos.kernel.ipc.IpcHub;
import org.javaos.kernel.ipc.ProducerTask;
import org.javaos.kernel.mem.BareMetalPmm;
import org.javaos.kernel.mem.BareMetalVmm;
import org.javaos.kernel.mem.JHeap;
import org.javaos.kernel.task.KernelTaskBody;
import org.javaos.kernel.task.Scheduler;
import org.javaos.kernel.task.TaskManager;

/**
 * J-Core freestanding kernel entry for Phase 9 — <b>Interactive JavaOS (v0.6)</b>:
 * <ul>
 *   <li>64-bit GDT + TSS ({@code TR=0x28}, {@code IST1}) + 256-entry IDT.</li>
 *   <li>Live Limine PMM, 4-level VMM, J-Heap, and JVM-X object/array/vtable runtime.</li>
 *   <li>ACPI RSDP/MADT discovery and real <b>J-IOAPIC</b> routing (IRQ1 -> 33, IRQ4 -> 36).</li>
 *   <li>Interrupt-driven <b>J-Keyboard</b> (PS/2 Set 1) + COM1 RX + <b>J-Console</b> + <b>J-Shell</b>.</li>
 *   <li>Real IPC ({@code MessageChannel}, {@code KernelMutex}, {@code KernelSemaphore}, {@code WaitQueue})
 *       connecting preemptively scheduled Producer, Consumer, and Shell tasks.</li>
 * </ul>
 */
public final class JCoreEntry {

    private JCoreEntry() {
    }

    public static void _start() {
        Cpu.cli();
        Serial.init();
        Serial.println("====================================================");
        Serial.println("  JavaOS (J-Core) v0.6 - Phase 9 Interactive OS     ");
        Serial.println("====================================================");

        // 1. CPU tables: GDT, TSS (IST1), 256-entry IDT
        Cpu.loadGdt();
        Cpu.loadIdt();
        Serial.print("[BOOT] TSS TR=");
        Serial.printHex32(Cpu.readTaskRegister());
        Serial.print(" IST1=");
        Serial.printHex64(Cpu.readTssIst1());
        Serial.println("");

        // 2. Live PMM + J-Heap (256 KiB + unmapped guard pages)
        BareMetalPmm.initFromLimine();
        int heapInit = JHeap.init();
        Serial.print("[BOOT] PMM usable=");
        Serial.printUInt64(BareMetalPmm.usableFrames());
        Serial.print("f heapInit=");
        Serial.printInt(heapInit);
        Serial.print(" heapKiB=");
        Serial.printUInt64(JHeap.totalBytes() >>> 10);
        Serial.println("");

        // 3. Interrupts: remap & mask legacy 8259A PIC, initialize Local APIC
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

        // 4. ACPI RSDP/MADT discovery & real I/O APIC initialization
        int acpiStatus = AcpiMadt.discover();
        Serial.print("[ACPI] madt=");
        Serial.printInt(acpiStatus);
        Serial.print(" rev=");
        Serial.printUInt64(AcpiMadt.acpiRevision());
        Serial.print(" ioapic=");
        Serial.printHex64(AcpiMadt.ioapicPhys());
        Serial.print(" iso=");
        Serial.printUInt64(AcpiMadt.isoCount());
        Serial.print(" irq1Gsi=");
        Serial.printUInt64(AcpiMadt.irq1Gsi());
        Serial.print(" irq4Gsi=");
        Serial.printUInt64(AcpiMadt.irq4Gsi());
        Serial.println("");

        int ioapicStatus = IoApic.init();
        int destApicId = (int) LocalApic.apicId();
        int r1 = -1;
        int r4 = -1;
        int r12 = -1;
        if (ioapicStatus == 0) {
            r1 = IoApic.routeGsi(AcpiMadt.irq1Gsi(), IoApic.KEYBOARD_VECTOR, AcpiMadt.irq1Flags(), destApicId);
            r4 = IoApic.routeGsi(AcpiMadt.irq4Gsi(), IoApic.SERIAL_COM1_VECTOR, AcpiMadt.irq4Flags(), destApicId);
            r12 = IoApic.routeGsi(AcpiMadt.irq12Gsi(), IoApic.PS2_MOUSE_VECTOR, AcpiMadt.irq12Flags(), destApicId);
        }
        Serial.print("[IOAPIC] init=");
        Serial.printInt(ioapicStatus);
        Serial.print(" pins=");
        Serial.printUInt64(IoApic.maxRedirEntries());
        Serial.print(" routeIrq1=");
        Serial.printInt(r1);
        Serial.print(" routeIrq4=");
        Serial.printInt(r4);
        Serial.print(" routeIrq12=");
        Serial.printInt(r12);
        Serial.println("");

        // 5. PS/2 Keyboard (IRQ1 -> 33), COM1 RX (IRQ4 -> 36), Console
        int kbdInit = Keyboard.init();
        SerialRx.init();
        int mouseInit = Mouse.init();
        Console.init();
        Serial.print("[KBD]  init=");
        Serial.printInt(kbdInit);
        Serial.print(" vec=");
        Serial.printInt(IoApic.KEYBOARD_VECTOR);
        Serial.print(" com1Vec=");
        Serial.printInt(IoApic.SERIAL_COM1_VECTOR);
        Serial.println("");
        Serial.print("[MOUSE] init=");
        Serial.printInt(mouseInit);
        Serial.print(" vec=");
        Serial.printInt(IoApic.PS2_MOUSE_VECTOR);
        Serial.println("");

        // 5b. First real framebuffer output; text shell remains available on serial and PS/2.
        int desktopInit = DesktopGraphics.initAndRender();

        // 6. Real IPC hub + Preemptive Scheduler + 3 live tasks (Producer, Consumer, Shell)
        Scheduler.init(1);
        IpcHub.init();

        KernelTaskBody prod = new ProducerTask(1);
        KernelTaskBody cons = new ConsumerTask(2);
        KernelTaskBody shell = new ShellTask(3);
        int id1 = TaskManager.createTask(prod);
        int id2 = TaskManager.createTask(cons);
        int id3 = TaskManager.createTask(shell);
        Serial.print("[TASK] prod=");
        Serial.printInt(id1);
        Serial.print(" cons=");
        Serial.printInt(id2);
        Serial.print(" shell=");
        Serial.printInt(id3);
        Serial.print(" guard1=");
        Serial.printUInt64(BareMetalVmm.translate(0xFFFF_FFFF_A100_5000L));
        Serial.println("");
        int id4 = -1;
        if (mouseInit == 0 && desktopInit != 0) {
            KernelTaskBody desktop = new DesktopTask(4);
            id4 = TaskManager.createTask(desktop);
        }
        Serial.print("[DESK] task=");
        Serial.printInt(id4);
        Serial.println(" launcher=terminal,settings");

        // 7. Start periodic Local APIC timer (~8ms virtual tick) & enable preemptive scheduling
        int timerInit = ApicTimer.startPeriodic(500000);
        Serial.print("[TIMR] init=");
        Serial.printInt(timerInit);
        Serial.print(" vec=");
        Serial.printInt(LocalApic.TIMER_VECTOR);
        Serial.println("");

        Scheduler.enable();
        Cpu.sti();

        // Task 0 (idle) sleeps via hlt while Producer, Consumer, and J-Shell execute concurrently
        while (true) {
            Cpu.haltOnce();
        }
    }
}
