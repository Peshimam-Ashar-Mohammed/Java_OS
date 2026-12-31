package org.javaos.kernel.task;

import org.javaos.kernel.interrupt.ApicTimer;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.io.Serial;

/**
 * Preemptively scheduled Task 3: xorshift64 checksum workload.
 * Never yields voluntarily — switched exclusively by the Local APIC timer IRQ.
 */
public final class GammaTask extends KernelTaskBody {

    public GammaTask(int taskId) {
        super(taskId);
    }

    @Override
    public void run() {
        long state = 0x9E37_79B9_7F4A_7C15L;
        int batch = 1;
        while (batch <= 4) {
            // Compute-bound loop with interrupts ENABLED (preempted asynchronously by timer)
            int i = 0;
            while (i < 80000) {
                state = state ^ (state << 13);
                state = state ^ (state >>> 7);
                state = state ^ (state << 17);
                i = i + 1;
            }
            this.batchesCompleted = batch;
            this.result = state;

            long flags = Interrupts.enterCritical();
            Serial.print("[T3]   id=");
            Serial.printInt(this.taskId);
            Serial.print(" batch=");
            Serial.printInt(batch);
            Serial.print(" xor=");
            Serial.printHex64(state);
            Serial.print(" tick=");
            Serial.printUInt64(ApicTimer.ticks());
            Serial.println("");
            Interrupts.exitCritical(flags);

            batch = batch + 1;
        }
    }
}
