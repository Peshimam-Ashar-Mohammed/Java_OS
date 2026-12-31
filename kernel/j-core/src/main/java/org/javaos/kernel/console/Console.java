package org.javaos.kernel.console;

import org.javaos.kernel.driver.Keyboard;
import org.javaos.kernel.interrupt.Interrupts;
import org.javaos.kernel.io.Serial;
import org.javaos.kernel.gui.ZenTheme;
import org.javaos.kernel.gui.GraphicalTerminal;
import org.javaos.kernel.mem.UnsafeMemory;

/**
 * Interactive serial console (<b>J-Console</b>) supporting formatted output,
 * line editing (Backspace, Left/Right cursor, Ctrl+L), ANSI escape sequence decoding,
 * and a 4-entry command history ring buffer (Up/Down arrows).
 *
 * <p>Uses {@code .bss} starting at {@code bssBase() + 0x6900} (zero runtime heap allocations):</p>
 * <ul>
 *   <li>{@code +0x00}: {@code histCount}</li>
 *   <li>{@code +0x08}: {@code histWriteIdx}</li>
 *   <li>{@code +0x10..+0x10F}: 4 x 64-byte history slots ({@code [0]=len, [1..63]=chars})</li>
 * </ul>
 */
public final class Console {

    public static final int LINE_MAX = 63;
    private static final long HIST_BASE_OFF = 0x6900L;
    private static final long HIST_COUNT_OFF = HIST_BASE_OFF + 0x00L;
    private static final long HIST_WRITE_OFF = HIST_BASE_OFF + 0x08L;
    private static final long HIST_SLOTS_OFF = HIST_BASE_OFF + 0x10L;
    private static final int HIST_SLOTS = 4;
    private static final int HIST_STRIDE = 64;

    private Console() {
    }

    public static void init() {
        long base = UnsafeMemory.bssBase();
        UnsafeMemory.writeLong(base + HIST_COUNT_OFF, 0L);
        UnsafeMemory.writeLong(base + HIST_WRITE_OFF, 0L);
    }

    public static void print(String s) {
        long flags = Interrupts.enterCritical();
        Serial.print(s);
        GraphicalTerminal.writeString(s, ZenTheme.WHITE);
        Interrupts.exitCritical(flags);
    }

    public static void println(String s) {
        long flags = Interrupts.enterCritical();
        Serial.println(s);
        GraphicalTerminal.writeString(s, ZenTheme.WHITE);
        GraphicalTerminal.writeChar('\n', ZenTheme.WHITE);
        Interrupts.exitCritical(flags);
    }

    /** Prints the shell prompt in the ZenJavaOS primary purple when the terminal supports ANSI colors. */
    public static void printPrompt() {
        long flags = Interrupts.enterCritical();
        writePrompt();
        GraphicalTerminal.writeString("javaos> ", ZenTheme.PRIMARY);
        Interrupts.exitCritical(flags);
    }

    /** Prints an error label in the ZenJavaOS red token when the terminal supports ANSI colors. */
    public static void printError(String message) {
        long flags = Interrupts.enterCritical();
        Serial.print(ZenTheme.ANSI_RED);
        Serial.print(message);
        Serial.print(ZenTheme.ANSI_RESET);
        GraphicalTerminal.writeString(message, ZenTheme.RED);
        Interrupts.exitCritical(flags);
    }

    public static void printInt(int value) {
        long flags = Interrupts.enterCritical();
        Serial.printInt(value);
        GraphicalTerminal.writeInt(value, ZenTheme.WHITE);
        Interrupts.exitCritical(flags);
    }

    public static void printUInt64(long value) {
        long flags = Interrupts.enterCritical();
        Serial.printUInt64(value);
        GraphicalTerminal.writeUInt64(value, ZenTheme.WHITE);
        Interrupts.exitCritical(flags);
    }

    public static void printHex64(long value) {
        long flags = Interrupts.enterCritical();
        Serial.printHex64(value);
        GraphicalTerminal.writeHex64(value, ZenTheme.WHITE);
        Interrupts.exitCritical(flags);
    }

    public static void printHex32(int value) {
        long flags = Interrupts.enterCritical();
        Serial.printHex32(value);
        GraphicalTerminal.writeHex32(value, ZenTheme.WHITE);
        Interrupts.exitCritical(flags);
    }

    /** Echoes a decoded key into the shell line in the terminal's yellow highlight token. */
    public static void putInputChar(int ch) {
        long flags = Interrupts.enterCritical();
        Serial.putChar(ch);
        GraphicalTerminal.writeChar(ch, ZenTheme.YELLOW);
        Interrupts.exitCritical(flags);
    }

    public static void putChar(int ch) {
        long flags = Interrupts.enterCritical();
        Serial.putChar(ch);
        GraphicalTerminal.writeChar(ch, ZenTheme.WHITE);
        Interrupts.exitCritical(flags);
    }

    public static void clearScreen() {
        long flags = Interrupts.enterCritical();
        Serial.putChar(27);
        Serial.print("[2J");
        Serial.putChar(27);
        Serial.print("[H");
        GraphicalTerminal.clear();
        Interrupts.exitCritical(flags);
    }

    /**
     * Reads one edited line from PS/2 keyboard IRQ1 or COM1 RX IRQ4 into {@code lineBuf}.
     * Blocks via {@link Keyboard#readByteBlocking(int)} without busy-spinning.
     *
     * @return length of the submitted line (0..{@link #LINE_MAX}).
     */
    public static int readLine(int taskId, byte[] lineBuf) {
        int len = 0;
        int cursor = 0;
        int histNav = -1; // -1 = editing new line, 0..count-1 = browsing history back
        int escState = 0; // 0=normal, 1=ESC, 2=ESC [

        while (true) {
            int ch = Keyboard.readByteBlocking(taskId);

            // Handle ANSI arrow escape sequences (ESC [ A/B/C/D) from serial terminals
            if (escState == 1) {
                if (ch == '[') {
                    escState = 2;
                } else {
                    escState = 0;
                }
                continue;
            }
            if (escState == 2) {
                escState = 0;
                if (ch == 'A') {
                    ch = Keyboard.KEY_UP;
                } else if (ch == 'B') {
                    ch = Keyboard.KEY_DOWN;
                } else if (ch == 'C') {
                    ch = Keyboard.KEY_RIGHT;
                } else if (ch == 'D') {
                    ch = Keyboard.KEY_LEFT;
                } else {
                    continue;
                }
            }
            if (ch == 27) {
                escState = 1;
                continue;
            }

            // Ctrl+L clears screen and redraws prompt + current line
            if (ch == 12) {
                clearScreen();
                redrawPromptAndLine(lineBuf, len, cursor);
                continue;
            }

            // Enter submits line
            if (ch == '\n' || ch == '\r') {
                println("");
                if (len > 0) {
                    saveHistory(lineBuf, len);
                }
                return len;
            }

            // Backspace deletes char before cursor
            if (ch == '\b' || ch == 0x7F) {
                if (cursor > 0) {
                    int i = cursor - 1;
                    while (i < len - 1) {
                        lineBuf[i] = lineBuf[i + 1];
                        i = i + 1;
                    }
                    len = len - 1;
                    cursor = cursor - 1;
                    if (cursor == len) {
                        print("\b \b");
                    } else {
                        redrawPromptAndLine(lineBuf, len, cursor);
                    }
                }
                continue;
            }

            // Cursor movement
            if (ch == Keyboard.KEY_LEFT) {
                if (cursor > 0) {
                    cursor = cursor - 1;
                    putInputChar('\b');
                }
                continue;
            }
            if (ch == Keyboard.KEY_RIGHT) {
                if (cursor < len) {
                    putInputChar(lineBuf[cursor] & 0xFF);
                    cursor = cursor + 1;
                }
                continue;
            }

            // History navigation (Up / Down)
            if (ch == Keyboard.KEY_UP) {
                int hCount = historyCount();
                if (hCount > 0 && histNav + 1 < hCount) {
                    histNav = histNav + 1;
                    len = loadHistory(histNav, lineBuf);
                    cursor = len;
                    redrawPromptAndLine(lineBuf, len, cursor);
                }
                continue;
            }
            if (ch == Keyboard.KEY_DOWN) {
                if (histNav >= 0) {
                    histNav = histNav - 1;
                    if (histNav < 0) {
                        len = 0;
                        cursor = 0;
                    } else {
                        len = loadHistory(histNav, lineBuf);
                        cursor = len;
                    }
                    redrawPromptAndLine(lineBuf, len, cursor);
                }
                continue;
            }

            // Printable ASCII character insertion
            if (ch >= 32 && ch <= 126 && len < LINE_MAX) {
                if (cursor == len) {
                    lineBuf[len] = (byte) ch;
                    len = len + 1;
                    cursor = cursor + 1;
                    putInputChar(ch);
                } else {
                    int i = len;
                    while (i > cursor) {
                        lineBuf[i] = lineBuf[i - 1];
                        i = i - 1;
                    }
                    lineBuf[cursor] = (byte) ch;
                    len = len + 1;
                    cursor = cursor + 1;
                    redrawPromptAndLine(lineBuf, len, cursor);
                }
            }
        }
    }

    private static void redrawPromptAndLine(byte[] lineBuf, int len, int cursor) {
        long flags = Interrupts.enterCritical();
        Serial.putChar('\r');
        writePrompt();
        GraphicalTerminal.writeChar('\r', ZenTheme.WHITE);
        GraphicalTerminal.writeString("javaos> ", ZenTheme.PRIMARY);
        int i = 0;
        while (i < len) {
            Serial.putChar(lineBuf[i] & 0xFF);
            GraphicalTerminal.writeChar(lineBuf[i] & 0xFF, ZenTheme.YELLOW);
            i = i + 1;
        }
        // Clear to end of line (ESC [ K)
        Serial.putChar(27);
        Serial.print("[K");
        GraphicalTerminal.clearToEndOfLine();
        // Move cursor back to edit position if mid-line
        int back = len - cursor;
        while (back > 0) {
            Serial.putChar('\b');
            back = back - 1;
        }
        Interrupts.exitCritical(flags);
    }

    private static void writePrompt() {
        Serial.print(ZenTheme.ANSI_PRIMARY);
        Serial.print("javaos> ");
        Serial.print(ZenTheme.ANSI_RESET);
    }

    private static void saveHistory(byte[] lineBuf, int len) {
        long base = UnsafeMemory.bssBase();
        int writeIdx = (int) UnsafeMemory.readLong(base + HIST_WRITE_OFF);
        int count = (int) UnsafeMemory.readLong(base + HIST_COUNT_OFF);

        long slotAddr = base + HIST_SLOTS_OFF + (long) writeIdx * HIST_STRIDE;
        int copyLen = len;
        if (copyLen > LINE_MAX) {
            copyLen = LINE_MAX;
        }
        UnsafeMemory.writeByte(slotAddr, copyLen);
        int i = 0;
        while (i < copyLen) {
            UnsafeMemory.writeByte(slotAddr + 1L + i, lineBuf[i] & 0xFF);
            i = i + 1;
        }

        writeIdx = (writeIdx + 1) % HIST_SLOTS;
        UnsafeMemory.writeLong(base + HIST_WRITE_OFF, writeIdx);
        if (count < HIST_SLOTS) {
            UnsafeMemory.writeLong(base + HIST_COUNT_OFF, count + 1L);
        }
    }

    private static int historyCount() {
        return (int) UnsafeMemory.readLong(UnsafeMemory.bssBase() + HIST_COUNT_OFF);
    }

    private static int loadHistory(int stepsBack, byte[] lineBuf) {
        long base = UnsafeMemory.bssBase();
        int writeIdx = (int) UnsafeMemory.readLong(base + HIST_WRITE_OFF);
        int idx = (writeIdx - 1 - stepsBack + HIST_SLOTS * 2) % HIST_SLOTS;
        long slotAddr = base + HIST_SLOTS_OFF + (long) idx * HIST_STRIDE;
        int len = UnsafeMemory.readByte(slotAddr);
        if (len > LINE_MAX) {
            len = LINE_MAX;
        }
        int i = 0;
        while (i < len) {
            lineBuf[i] = (byte) UnsafeMemory.readByte(slotAddr + 1L + i);
            i = i + 1;
        }
        return len;
    }
}
