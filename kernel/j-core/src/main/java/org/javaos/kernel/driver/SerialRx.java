package org.javaos.kernel.driver;

import org.javaos.kernel.interrupt.LocalApic;
import org.javaos.kernel.io.PortIo;
import org.javaos.kernel.mem.UnsafeMemory;

/**
 * Interrupt-driven COM1 (0x3F8) UART RX driver (IRQ4 -> IDT vector {@code 36}).
 * Feeds received bytes into {@link Keyboard#pushByte(int)} so both PS/2 keyboard typing
 * and serial terminal input seamlessly drive {@code J-Console} and {@code J-Shell}.
 */
public final class SerialRx {

    private static final int COM1 = 0x3F8;
    private static final long STATE_OFF = 0x6500L;

    private SerialRx() {
    }

    /** Enables COM1 receive-data-available interrupt (IER bit 0). */
    public static void init() {
        UnsafeMemory.writeLong(UnsafeMemory.bssBase() + STATE_OFF, 0L);
        PortIo.outByte(COM1 + 1, 0x01); // Enable RX Data Available interrupt
    }

    /** Handler invoked directly by IDT vector {@code 36} (COM1 IRQ4 via IOAPIC). */
    public static void onRxIrq() {
        long addr = UnsafeMemory.bssBase() + STATE_OFF;
        while ((PortIo.inByte(COM1 + 5) & 0x01) != 0) {
            int ch = PortIo.inByte(COM1);
            UnsafeMemory.writeLong(addr, UnsafeMemory.readLong(addr) + 1L);
            if (ch == '\r') {
                ch = '\n';
            } else if (ch == 0x7F) {
                ch = '\b';
            }
            Keyboard.pushByte(ch);
        }
        LocalApic.sendEoi();
    }

    public static long rxCount() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + STATE_OFF);
    }
}
