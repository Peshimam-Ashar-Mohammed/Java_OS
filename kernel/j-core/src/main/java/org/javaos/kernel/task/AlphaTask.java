package org.javaos.kernel.task;

import org.javaos.kernel.interrupt.ApicTimer;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.io.Serial;

/**
 * Preemptively scheduled Task 1: triangular-number accumulator workload.
 * Never yields voluntarily — switched exclusively by the Local APIC timer IRQ.
 */
public final class AlphaTask extends KernelTaskBody {

    public AlphaTask(int taskId) {
        super(taskId);
    }

    @Override
    public void run() {
        long acc = 0L;
        int batch = 1;
        while (batch <= 4) {
            // Compute-bound loop with interrupts ENABLED (preempted asynchronously by timer)
            int i = 1;
            while (i <= 80000) {
                acc = acc + (long) (i + batch);
                i = i + 1;
            }
            this.batchesCompleted = batch;
            this.result = acc;

            long flags = Interrupts.enterCritical();
            Serial.print("[T1]   id=");
            Serial.printInt(this.taskId);
            Serial.print(" batch=");
            Serial.printInt(batch);
            Serial.print(" tri=");
            Serial.printUInt64(acc);
            Serial.print(" tick=");
            Serial.printUInt64(ApicTimer.ticks());
            Serial.println("");
            Interrupts.exitCritical(flags);

            batch = batch + 1;
        }
    }
}
