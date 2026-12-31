package org.javaos.kernel.console;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import org.javaos.kernel.driver.Keyboard;
import org.javaos.kernel.interrupt.AcpiMadt;
import org.javaos.kernel.interrupt.IoApic;
import org.junit.jupiter.api.Test;

class Phase9InteractiveTest {

    @Test
    void keyboardDecodesLowerUpperCapsShiftAndControlKeys() {
        assertEquals('a', Keyboard.decodeScancode(0x1E, 0, 0));
        assertEquals('A', Keyboard.decodeScancode(0x1E, 1, 0));
        assertEquals('A', Keyboard.decodeScancode(0x1E, 0, 1));
        assertEquals('a', Keyboard.decodeScancode(0x1E, 1, 1));
        assertEquals('1', Keyboard.decodeScancode(0x02, 0, 0));
        assertEquals('!', Keyboard.decodeScancode(0x02, 1, 0));
        assertEquals(' ', Keyboard.decodeScancode(0x39, 0, 0));
        assertEquals('\n', Keyboard.decodeScancode(0x1C, 0, 0));
        assertEquals('\b', Keyboard.decodeScancode(0x0E, 0, 0));
        assertEquals(0, Keyboard.decodeScancode(0x58, 0, 0));
    }

    @Test
    void shellParserRecognizesAllPhase9Commands() {
        assertEquals(Shell.CMD_EMPTY, parse(""));
        assertEquals(Shell.CMD_HELP, parse("help"));
        assertEquals(Shell.CMD_CLEAR, parse("clear"));
        assertEquals(Shell.CMD_INFO, parse("info"));
        assertEquals(Shell.CMD_TASKS, parse("tasks"));
        assertEquals(Shell.CMD_PS, parse("ps"));
        assertEquals(Shell.CMD_MEM, parse("mem"));
        assertEquals(Shell.CMD_HEAP, parse("heap"));
        assertEquals(Shell.CMD_UPTIME, parse("uptime"));
        assertEquals(Shell.CMD_ECHO, parse("echo hello world"));
        assertEquals(Shell.CMD_IPC, parse("ipc"));
        assertEquals(Shell.CMD_REBOOT, parse("reboot"));
        assertEquals(Shell.CMD_SHUTDOWN, parse("shutdown"));
        assertEquals(Shell.CMD_VERSION, parse("version"));
        assertEquals(Shell.CMD_UNKNOWN, parse("bogus"));
    }

    @Test
    void acpiAndIoApicConstantsMatchSpecs() {
        assertEquals(0x2052_5450_2044_5352L, AcpiMadt.RSDP_SIGNATURE); // "RSD PTR "
        assertEquals(0x4349_5041, AcpiMadt.MADT_SIGNATURE);           // "APIC"
        assertEquals(33, IoApic.KEYBOARD_VECTOR);
        assertEquals(36, IoApic.SERIAL_COM1_VECTOR);
    }

    private static int parse(String line) {
        byte[] bytes = line.getBytes(StandardCharsets.US_ASCII);
        return Shell.parseCommandId(bytes, 0, bytes.length);
    }
}
