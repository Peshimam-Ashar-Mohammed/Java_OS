package org.javaos.kernel.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ZenThemeTest {
    @Test
    void exposesTheApprovedInitialPalette() {
        assertEquals(0x8B5CF6, ZenTheme.PRIMARY);
        assertEquals(0x4C1D95, ZenTheme.DEEP);
        assertEquals(0x160D24, ZenTheme.BACKGROUND);
        assertEquals(0x241632, ZenTheme.SURFACE);
        assertEquals(0x322044, ZenTheme.ELEVATED);
        assertEquals(0xA78BFA, ZenTheme.ACCENT);
        assertEquals(0xFACC15, ZenTheme.YELLOW);
        assertEquals(0xF8FAFC, ZenTheme.WHITE);
        assertEquals(0xD8D2E2, ZenTheme.MUTED);
        assertEquals(0xF05252, ZenTheme.RED);
        assertEquals(0x17121F, ZenTheme.TEXT);
        assertEquals("\u001B[38;2;139;92;246m", ZenTheme.ANSI_PRIMARY);
        assertEquals("\u001B[38;2;240;82;82m", ZenTheme.ANSI_RED);
        assertEquals("\u001B[0m", ZenTheme.ANSI_RESET);
    }
}
