package org.javaos.kernel.task;

import org.javaos.kernel.interrupt.ApicTimer;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.io.Serial;

/**
 * Preemptively scheduled Task 2: iterative modular Fibonacci workload.
 * Never yields voluntarily — switched exclusively by the Local APIC timer IRQ.
 */
public final class BetaTask extends KernelTaskBody {

    public BetaTask(int taskId) {
        super(taskId);
    }

    @Override
    public void run() {
        long a = 0L;
        long b = 1L;
        int batch = 1;
        while (batch <= 4) {
            // Compute-bound loop with interrupts ENABLED (preempted asynchronously by timer)
            int i = 0;
            while (i < 80000) {
                long next = (a + b) & 0x3FFF_FFFFL;
                a = b;
                b = next;
                i = i + 1;
            }
            this.batchesCompleted = batch;
            this.result = b;

            long flags = Interrupts.enterCritical();
            Serial.print("[T2]   id=");
            Serial.printInt(this.taskId);
            Serial.print(" batch=");
            Serial.printInt(batch);
            Serial.print(" fib=");
            Serial.printUInt64(b);
            Serial.print(" tick=");
            Serial.printUInt64(ApicTimer.ticks());
            Serial.println("");
            Interrupts.exitCritical(flags);

            batch = batch + 1;
        }
    }
}
