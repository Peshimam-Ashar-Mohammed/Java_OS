package org.javaos.kernel.driver;

import org.javaos.kernel.cpu.Cpu;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.interrupt.LocalApic;
import org.javaos.kernel.io.PortIo;
import org.javaos.kernel.mem.UnsafeMemory;
import org.javaos.kernel.task.TaskManager;
import org.javaos.kernel.task.TaskState;

/**
 * Pure-Java PS/2 keyboard driver (<b>J-Keyboard</b>) compiled by J-AOT.
 *
 * <p>Handles i8042 initialization, Set 1 scancode decoding (key press/release, Shift,
 * Ctrl, CapsLock, extended {@code 0xE0} arrow keys), interrupt-driven IRQ1 buffering,
 * and blocking task wakeup when input arrives.</p>
 *
 * <p>State in {@code .bss} starting at {@code bssBase() + 0x6100}:</p>
 * <ul>
 *   <li>{@code +0x00}: {@code head} (consumer index)</li>
 *   <li>{@code +0x08}: {@code tail} (producer index)</li>
 *   <li>{@code +0x10}: {@code shiftState}</li>
 *   <li>{@code +0x18}: {@code ctrlState}</li>
 *   <li>{@code +0x20}: {@code capsState}</li>
 *   <li>{@code +0x28}: {@code extPrefix}</li>
 *   <li>{@code +0x30}: {@code irqCount}</li>
 *   <li>{@code +0x38}: {@code waiterTaskId} (-1 if none)</li>
 *   <li>{@code +0x40..+0x13F}: 256-byte ring buffer</li>
 * </ul>
 */
public final class Keyboard {

    public static final int DATA_PORT = 0x60;
    public static final int STATUS_PORT = 0x64;
    public static final int CMD_PORT = 0x64;

    public static final int KEY_UP = 0x11;
    public static final int KEY_DOWN = 0x12;
    public static final int KEY_LEFT = 0x13;
    public static final int KEY_RIGHT = 0x14;

    private static final long BASE_OFF = 0x6100L;
    private static final long BUF_OFF = BASE_OFF + 0x40L;
    private static final int BUF_SIZE = 256;
    private static final long SHELL_INPUT_ENABLED_OFF = BASE_OFF + 0x150L;

    private Keyboard() {
    }

    /** Initializes i8042 PS/2 controller, enables keyboard IRQ1, and resets ring buffer. */
    public static int init() {
        long s = UnsafeMemory.bssBase() + BASE_OFF;
        UnsafeMemory.writeLong(s + 0x00L, 0L);  // head
        UnsafeMemory.writeLong(s + 0x08L, 0L);  // tail
        UnsafeMemory.writeLong(s + 0x10L, 0L);  // shift
        UnsafeMemory.writeLong(s + 0x18L, 0L);  // ctrl
        UnsafeMemory.writeLong(s + 0x20L, 0L);  // caps
        UnsafeMemory.writeLong(s + 0x28L, 0L);  // extPrefix
        UnsafeMemory.writeLong(s + 0x30L, 0L);  // irqCount
        UnsafeMemory.writeLong(s + 0x38L, -1L); // waiterTaskId
        UnsafeMemory.writeLong(UnsafeMemory.bssBase() + SHELL_INPUT_ENABLED_OFF, 1L);

        // Flush any stale output bytes
        flushOutputBuffer();

        // Read controller configuration byte (0x20), enable IRQ1 (bit 0) and translation (bit 6)
        waitInputClear();
        PortIo.outByte(CMD_PORT, 0x20);
        int cfg = readDataPoll();
        cfg = (cfg | 0x01) & ~0x10; // enable first PS/2 port IRQ1, clear port 1 disable clock
        waitInputClear();
        PortIo.outByte(CMD_PORT, 0x60);
        waitInputClear();
        PortIo.outByte(DATA_PORT, cfg);

        // Enable first PS/2 port (0xAE)
        waitInputClear();
        PortIo.outByte(CMD_PORT, 0xAE);

        // Ask keyboard to enable scanning (0xF4) and flush ACK
        waitInputClear();
        PortIo.outByte(DATA_PORT, 0xF4);
        flushOutputBuffer();
        return 0;
    }

    /** Interrupt handler invoked directly by IDT vector {@code 33} (PS/2 IRQ1). */
    public static void onIrq() {
        long base = UnsafeMemory.bssBase();
        long s = base + BASE_OFF;

        int status = PortIo.inByte(STATUS_PORT);
        if ((status & 0x01) != 0) {
            int sc = PortIo.inByte(DATA_PORT);
            UnsafeMemory.writeLong(s + 0x30L, UnsafeMemory.readLong(s + 0x30L) + 1L);
            processScancode(s, sc);
        }
        LocalApic.sendEoi();
    }

    private static void processScancode(long s, int sc) {
        if (sc == 0xE0) {
            UnsafeMemory.writeLong(s + 0x28L, 1L);
            return;
        }
        int ext = (int) UnsafeMemory.readLong(s + 0x28L);
        UnsafeMemory.writeLong(s + 0x28L, 0L);

        int released = (sc & 0x80) != 0 ? 1 : 0;
        int code = sc & 0x7F;

        if (ext != 0) {
            if (released == 0) {
                if (code == 0x48) {
                    pushByte(KEY_UP);
                } else if (code == 0x50) {
                    pushByte(KEY_DOWN);
                } else if (code == 0x4B) {
                    pushByte(KEY_LEFT);
                } else if (code == 0x4D) {
                    pushByte(KEY_RIGHT);
                }
            }
            return;
        }

        // Modifier keys
        if (code == 0x2A || code == 0x36) {
            UnsafeMemory.writeLong(s + 0x10L, released == 0 ? 1L : 0L);
            return;
        }
        if (code == 0x1D) {
            UnsafeMemory.writeLong(s + 0x18L, released == 0 ? 1L : 0L);
            return;
        }
        if (code == 0x3A && released == 0) {
            long caps = UnsafeMemory.readLong(s + 0x20L);
            UnsafeMemory.writeLong(s + 0x20L, caps == 0L ? 1L : 0L);
            return;
        }

        if (released != 0) {
            return;
        }

        int shift = (int) UnsafeMemory.readLong(s + 0x10L);
        int caps = (int) UnsafeMemory.readLong(s + 0x20L);
        int ctrl = (int) UnsafeMemory.readLong(s + 0x18L);
        int ch = decodeScancode(code, shift, caps);
        if (ch != 0) {
            if (ctrl != 0 && ch >= 'a' && ch <= 'z') {
                ch = ch - 'a' + 1; // Ctrl+A..Z control codes (e.g. Ctrl+L = 0x0C)
            }
            if (UnsafeMemory.readLong(UnsafeMemory.bssBase() + SHELL_INPUT_ENABLED_OFF) != 0L) {
                pushByte(ch);
            }
        }
    }

    /** Pushes a decoded input byte into the shared console ring buffer and wakes any waiter. */
    public static void pushByte(int ch) {
        long base = UnsafeMemory.bssBase();
        long s = base + BASE_OFF;
        long head = UnsafeMemory.readLong(s + 0x00L);
        long tail = UnsafeMemory.readLong(s + 0x08L);
        long nextTail = (tail + 1L) & (BUF_SIZE - 1);
        if (nextTail != head) {
            UnsafeMemory.writeByte(base + BUF_OFF + tail, ch);
            UnsafeMemory.writeLong(s + 0x08L, nextTail);
        }
        long waiter = UnsafeMemory.readLong(s + 0x38L);
        if (waiter >= 0L) {
            UnsafeMemory.writeLong(s + 0x38L, -1L);
            TaskManager.setState((int) waiter, TaskState.READY);
        }
    }

    /** Non-blocking read; returns {@code -1} if buffer is empty. */
    public static int tryReadByte() {
        long flags = Interrupts.enterCritical();
        long base = UnsafeMemory.bssBase();
        long s = base + BASE_OFF;
        long head = UnsafeMemory.readLong(s + 0x00L);
        long tail = UnsafeMemory.readLong(s + 0x08L);
        if (head == tail) {
            Interrupts.exitCritical(flags);
            return -1;
        }
        int b = UnsafeMemory.readByte(base + BUF_OFF + head);
        UnsafeMemory.writeLong(s + 0x00L, (head + 1L) & (BUF_SIZE - 1));
        Interrupts.exitCritical(flags);
        return b;
    }

    /** Blocks the calling task until an input byte arrives via IRQ1 or COM1 IRQ4. */
    public static int readByteBlocking(int currentTaskId) {
        while (true) {
            long flags = Interrupts.enterCritical();
            long base = UnsafeMemory.bssBase();
            long s = base + BASE_OFF;
            long head = UnsafeMemory.readLong(s + 0x00L);
            long tail = UnsafeMemory.readLong(s + 0x08L);
            if (head != tail) {
                int b = UnsafeMemory.readByte(base + BUF_OFF + head);
                UnsafeMemory.writeLong(s + 0x00L, (head + 1L) & (BUF_SIZE - 1));
                Interrupts.exitCritical(flags);
                return b;
            }
            UnsafeMemory.writeLong(s + 0x38L, currentTaskId);
            TaskManager.setState(currentTaskId, TaskState.BLOCKED);
            Interrupts.exitCritical(flags);
            Cpu.cli();
            if (TaskManager.getState(currentTaskId) == TaskState.BLOCKED) {
                Cpu.sti();
                Cpu.haltOnce();
            } else {
                Cpu.sti();
            }
        }
    }

    public static long irqCount() {
        return UnsafeMemory.readLong(UnsafeMemory.bssBase() + BASE_OFF + 0x30L);
    }

    /** Enables or pauses PS/2 delivery to the shell when another desktop window has focus. */
    public static void setShellInputEnabled(int enabled) {
        UnsafeMemory.writeLong(UnsafeMemory.bssBase() + SHELL_INPUT_ENABLED_OFF, enabled != 0 ? 1L : 0L);
    }

    /** Pure-Java US-QWERTY Set 1 scancode decoder (host-testable with JUnit). */
    public static int decodeScancode(int code, int shifted, int caps) {
        if (code == 0x1C) return '\n';
        if (code == 0x0E) return '\b';
        if (code == 0x0F) return '\t';
        if (code == 0x39) return ' ';

        int upper = (shifted ^ caps) != 0 ? 1 : 0;

        // Top row digits
        if (code == 0x02) return shifted != 0 ? '!' : '1';
        if (code == 0x03) return shifted != 0 ? '@' : '2';
        if (code == 0x04) return shifted != 0 ? '#' : '3';
        if (code == 0x05) return shifted != 0 ? '$' : '4';
        if (code == 0x06) return shifted != 0 ? '%' : '5';
        if (code == 0x07) return shifted != 0 ? '^' : '6';
        if (code == 0x08) return shifted != 0 ? '&' : '7';
        if (code == 0x09) return shifted != 0 ? '*' : '8';
        if (code == 0x0A) return shifted != 0 ? '(' : '9';
        if (code == 0x0B) return shifted != 0 ? ')' : '0';
        if (code == 0x0C) return shifted != 0 ? '_' : '-';
        if (code == 0x0D) return shifted != 0 ? '+' : '=';

        // Letters row 1 (QWERTY)
        if (code == 0x10) return letter('q', upper);
        if (code == 0x11) return letter('w', upper);
        if (code == 0x12) return letter('e', upper);
        if (code == 0x13) return letter('r', upper);
        if (code == 0x14) return letter('t', upper);
        if (code == 0x15) return letter('y', upper);
        if (code == 0x16) return letter('u', upper);
        if (code == 0x17) return letter('i', upper);
        if (code == 0x18) return letter('o', upper);
        if (code == 0x19) return letter('p', upper);
        if (code == 0x1A) return shifted != 0 ? '{' : '[';
        if (code == 0x1B) return shifted != 0 ? '}' : ']';
        if (code == 0x2B) return shifted != 0 ? '|' : '\\';

        // Letters row 2 (ASDF)
        if (code == 0x1E) return letter('a', upper);
        if (code == 0x1F) return letter('s', upper);
        if (code == 0x20) return letter('d', upper);
        if (code == 0x21) return letter('f', upper);
        if (code == 0x22) return letter('g', upper);
        if (code == 0x23) return letter('h', upper);
        if (code == 0x24) return letter('j', upper);
        if (code == 0x25) return letter('k', upper);
        if (code == 0x26) return letter('l', upper);
        if (code == 0x27) return shifted != 0 ? ':' : ';';
        if (code == 0x28) return shifted != 0 ? '"' : '\'';
        if (code == 0x29) return shifted != 0 ? '~' : '`';

        // Letters row 3 (ZXCV)
        if (code == 0x2C) return letter('z', upper);
        if (code == 0x2D) return letter('x', upper);
        if (code == 0x2E) return letter('c', upper);
        if (code == 0x2F) return letter('v', upper);
        if (code == 0x30) return letter('b', upper);
        if (code == 0x31) return letter('n', upper);
        if (code == 0x32) return letter('m', upper);
        if (code == 0x33) return shifted != 0 ? '<' : ',';
        if (code == 0x34) return shifted != 0 ? '>' : '.';
        if (code == 0x35) return shifted != 0 ? '?' : '/';

        return 0;
    }

    private static int letter(int lower, int upper) {
        if (upper != 0) {
            return lower - 32;
        }
        return lower;
    }

    private static void waitInputClear() {
        int timeout = 100000;
        while (timeout > 0) {
            if ((PortIo.inByte(STATUS_PORT) & 0x02) == 0) {
                return;
            }
            timeout = timeout - 1;
        }
    }

    private static int readDataPoll() {
        int timeout = 100000;
        while (timeout > 0) {
            if ((PortIo.inByte(STATUS_PORT) & 0x01) != 0) {
                return PortIo.inByte(DATA_PORT);
            }
            timeout = timeout - 1;
        }
        return 0;
    }

    private static void flushOutputBuffer() {
        int limit = 64;
        while (limit > 0) {
            if ((PortIo.inByte(STATUS_PORT) & 0x01) == 0) {
                return;
            }
            PortIo.inByte(DATA_PORT);
            limit = limit - 1;
        }
    }
}
