package org.javaos.kernel.gui;

import org.javaos.kernel.driver.Keyboard;
import org.javaos.kernel.driver.Mouse;
import org.javaos.kernel.interrupt.ApicTimer;
import org.javaos.kernel.mem.BareMetalPmm;
import org.javaos.kernel.mem.JHeap;

/** Small fixed-capacity desktop window manager for the real Terminal and System Settings apps. */
public final class WindowManager {
    private static final int TERM = 1;
    private static final int SETTINGS = 2;
    private static int cursorX;
    private static int cursorY;
    private static int buttons;
    private static int dragging;
    private static int dragX;
    private static int dragY;
    private static int resizing;
    private static int launcherOpen;
    private static int focus = TERM;
    private static int settingsOpen;
    private static int settingsMinimized;
    private static int settingsMaximized;
    private static int settingsX = 190;
    private static int settingsY = 118;
    private static int settingsW = 600;
    private static int settingsH = 430;
    private static int restoreX;
    private static int restoreY;
    private static int restoreW;
    private static int restoreH;

    private WindowManager() { }

    public static void init() {
        cursorX = Framebuffer.width() / 2;
        cursorY = Framebuffer.height() / 2;
        buttons = 0;
        dragging = 0;
        resizing = 0;
        launcherOpen = 0;
        focus = TERM;
        settingsOpen = 0;
        settingsMinimized = 0;
        Keyboard.setShellInputEnabled(1);
        redraw();
    }

    /** Accepts decoded relative mouse movement and button state from IRQ12's event queue. */
    public static void onMouseEvent(int dx, int dy, int newButtons) {
        cursorX = clamp(cursorX + dx, 0, Framebuffer.width() - 1);
        cursorY = clamp(cursorY + dy, 42, Framebuffer.height() - 1);
        if ((newButtons & 1) != 0 && dragging == TERM) {
            GraphicalTerminal.moveTo(cursorX - dragX, cursorY - dragY);
        } else if ((newButtons & 1) != 0 && dragging == SETTINGS) {
            settingsX = clamp(cursorX - dragX, 42, Framebuffer.width() - settingsW);
            settingsY = clamp(cursorY - dragY, 42, Framebuffer.height() - settingsH);
        } else if ((newButtons & 1) != 0 && resizing == TERM) {
            GraphicalTerminal.resize(cursorX - GraphicalTerminal.x(), cursorY - GraphicalTerminal.y());
        } else if ((newButtons & 1) != 0 && resizing == SETTINGS) {
            settingsW = clamp(cursorX - settingsX, 360, Framebuffer.width() - settingsX);
            settingsH = clamp(cursorY - settingsY, 260, Framebuffer.height() - settingsY);
        }

        if ((newButtons & 1) != 0 && (buttons & 1) == 0) onLeftPress();
        if ((newButtons & 1) == 0) { dragging = 0; resizing = 0; }
        buttons = newButtons;
        redraw();
    }

    private static void onLeftPress() {
        if (cursorY < 42 && cursorX >= 238 && cursorX < 330) {
            launcherOpen = launcherOpen == 0 ? 1 : 0;
            return;
        }
        if (launcherOpen != 0 && cursorX >= 18 && cursorX < 220 && cursorY >= 50 && cursorY < 154) {
            if (cursorY < 112) { GraphicalTerminal.setVisible(1); focus = TERM; Keyboard.setShellInputEnabled(1); }
            else { settingsOpen = 1; settingsMinimized = 0; focus = SETTINGS; Keyboard.setShellInputEnabled(0); }
            launcherOpen = 0;
            return;
        }
        if (settingsOpen != 0 && settingsMinimized == 0 && hit(cursorX, cursorY, settingsX, settingsY, settingsW, settingsH) != 0) {
            focus = SETTINGS;
            Keyboard.setShellInputEnabled(0);
            if (cursorY < settingsY + 34) {
                if (cursorX >= settingsX + settingsW - 28) { settingsOpen = 0; focus = GraphicalTerminal.isVisible() != 0 ? TERM : 0; Keyboard.setShellInputEnabled(GraphicalTerminal.isVisible()); return; }
                if (cursorX >= settingsX + settingsW - 56) { settingsMinimized = 1; focus = GraphicalTerminal.isVisible() != 0 ? TERM : 0; Keyboard.setShellInputEnabled(GraphicalTerminal.isVisible()); return; }
                if (cursorX >= settingsX + settingsW - 84) { toggleSettingsMaximize(); return; }
                dragging = SETTINGS; dragX = cursorX - settingsX; dragY = cursorY - settingsY;
            } else if (cursorX >= settingsX + settingsW - 16 && cursorY >= settingsY + settingsH - 16) {
                resizing = SETTINGS;
            }
            return;
        }
        if (GraphicalTerminal.isVisible() != 0
                && hit(cursorX, cursorY, GraphicalTerminal.x(), GraphicalTerminal.y(), GraphicalTerminal.width(), GraphicalTerminal.height()) != 0) {
            focus = TERM;
            Keyboard.setShellInputEnabled(1);
            int tx = GraphicalTerminal.x();
            int ty = GraphicalTerminal.y();
            int tw = GraphicalTerminal.width();
            if (cursorY < ty + 34) {
                if (cursorX >= tx + tw - 28) { GraphicalTerminal.setVisible(0); focus = 0; Keyboard.setShellInputEnabled(0); return; }
                if (cursorX >= tx + tw - 56) { GraphicalTerminal.setVisible(0); focus = 0; Keyboard.setShellInputEnabled(0); return; }
                if (cursorX >= tx + tw - 84) { toggleTerminalMaximize(); return; }
                dragging = TERM; dragX = cursorX - tx; dragY = cursorY - ty;
            } else if (cursorX >= tx + tw - 16 && cursorY >= ty + GraphicalTerminal.height() - 16) {
                resizing = TERM;
            }
            return;
        }
        launcherOpen = 0;
        if (GraphicalTerminal.isVisible() != 0) {
            focus = TERM;
            Keyboard.setShellInputEnabled(1);
        } else if (settingsOpen != 0 && settingsMinimized == 0) {
            focus = SETTINGS;
            Keyboard.setShellInputEnabled(0);
        } else {
            focus = 0;
            Keyboard.setShellInputEnabled(0);
        }
    }

    private static int terminalMaximized;
    private static int terminalRestoreX;
    private static int terminalRestoreY;
    private static int terminalRestoreW;
    private static int terminalRestoreH;

    private static void toggleTerminalMaximize() {
        if (terminalMaximized == 0) {
            terminalRestoreX = GraphicalTerminal.x(); terminalRestoreY = GraphicalTerminal.y();
            terminalRestoreW = GraphicalTerminal.width(); terminalRestoreH = GraphicalTerminal.height();
            GraphicalTerminal.moveTo(8, 48);
            GraphicalTerminal.resize(Framebuffer.width() - 16, Framebuffer.height() - 56);
            terminalMaximized = 1;
        } else {
            GraphicalTerminal.resize(terminalRestoreW, terminalRestoreH);
            GraphicalTerminal.moveTo(terminalRestoreX, terminalRestoreY);
            terminalMaximized = 0;
        }
    }

    private static void toggleSettingsMaximize() {
        if (settingsMaximized == 0) {
            restoreX = settingsX; restoreY = settingsY; restoreW = settingsW; restoreH = settingsH;
            settingsX = 8; settingsY = 48; settingsW = Framebuffer.width() - 16; settingsH = Framebuffer.height() - 56;
            settingsMaximized = 1;
        } else {
            settingsX = restoreX; settingsY = restoreY; settingsW = restoreW; settingsH = restoreH;
            settingsMaximized = 0;
        }
    }

    /** Redraws stable desktop layers and the pointer from retained app state. */
    public static void redraw() {
        Framebuffer.clear(ZenTheme.BACKGROUND);
        Framebuffer.fillRect(0, 0, Framebuffer.width(), 42, ZenTheme.SURFACE);
        Framebuffer.fillRect(0, 40, Framebuffer.width(), 2, ZenTheme.DEEP);
        Framebuffer.fillRect(16, 12, 18, 18, ZenTheme.PRIMARY);
        Framebuffer.fillRect(20, 16, 10, 10, ZenTheme.SURFACE);
        BitmapFont.drawText("ZENJAVAOS", 44, 16, 2, ZenTheme.WHITE);
        Framebuffer.fillRect(238, 7, 84, 28, ZenTheme.ELEVATED);
        BitmapFont.drawText("APPS", 254, 16, 1, ZenTheme.ACCENT);
        BitmapFont.drawText("UP ", Framebuffer.width() - 128, 18, 1, ZenTheme.MUTED);
        drawNumber((int) (ApicTimer.ticks() / 125L), Framebuffer.width() - 104, 18, ZenTheme.WHITE);
        BitmapFont.drawText("s", Framebuffer.width() - 72, 18, 1, ZenTheme.MUTED);

        if (focus == SETTINGS && settingsOpen != 0 && settingsMinimized == 0) GraphicalTerminal.redraw();
        if (settingsOpen != 0 && settingsMinimized == 0) drawSettings();
        if (focus != SETTINGS && GraphicalTerminal.isVisible() != 0) GraphicalTerminal.redraw();
        if (launcherOpen != 0) drawLauncher();
        drawPointer();
    }

    private static void drawSettings() {
        Framebuffer.fillRect(settingsX, settingsY, settingsW, settingsH, ZenTheme.SURFACE);
        Framebuffer.drawBorder(settingsX, settingsY, settingsW, settingsH, ZenTheme.PRIMARY);
        Framebuffer.fillRect(settingsX + 1, settingsY + 1, settingsW - 2, 34, ZenTheme.DEEP);
        BitmapFont.drawText("SETTINGS  |  SYSTEM", settingsX + 14, settingsY + 12, 1, ZenTheme.WHITE);
        drawWindowControls(settingsX, settingsY, settingsW);
        BitmapFont.drawText("Display", settingsX + 22, settingsY + 56, 2, ZenTheme.ACCENT);
        BitmapFont.drawText("Framebuffer RGB32", settingsX + 22, settingsY + 94, 1, ZenTheme.WHITE);
        drawNumber(Framebuffer.width(), settingsX + 22, settingsY + 116, ZenTheme.MUTED);
        BitmapFont.drawText("x", settingsX + 62, settingsY + 116, 1, ZenTheme.MUTED);
        drawNumber(Framebuffer.height(), settingsX + 76, settingsY + 116, ZenTheme.MUTED);
        BitmapFont.drawText("Keyboard", settingsX + 22, settingsY + 156, 2, ZenTheme.ACCENT);
        BitmapFont.drawText("PS/2 Set 1  |  IRQ1", settingsX + 22, settingsY + 194, 1, ZenTheme.WHITE);
        BitmapFont.drawText("System", settingsX + 22, settingsY + 234, 2, ZenTheme.ACCENT);
        BitmapFont.drawText("Usable memory frames", settingsX + 22, settingsY + 272, 1, ZenTheme.MUTED);
        drawNumber((int) BareMetalPmm.usableFrames(), settingsX + 260, settingsY + 272, ZenTheme.WHITE);
        BitmapFont.drawText("J-Heap total bytes", settingsX + 22, settingsY + 302, 1, ZenTheme.MUTED);
        drawNumber((int) JHeap.totalBytes(), settingsX + 260, settingsY + 302, ZenTheme.WHITE);
        BitmapFont.drawText("Uptime seconds", settingsX + 22, settingsY + 332, 1, ZenTheme.MUTED);
        drawNumber((int) (ApicTimer.ticks() / 125L), settingsX + 260, settingsY + 332, ZenTheme.WHITE);
        BitmapFont.drawText("Mouse IRQ12 events", settingsX + 22, settingsY + 362, 1, ZenTheme.MUTED);
        drawNumber((int) Mouse.irqCount(), settingsX + 260, settingsY + 362, ZenTheme.WHITE);
    }

    private static void drawWindowControls(int x, int y, int width) {
        Framebuffer.fillRect(x + width - 78, y + 12, 7, 7, ZenTheme.ACCENT);
        Framebuffer.fillRect(x + width - 50, y + 14, 8, 2, ZenTheme.MUTED);
        Framebuffer.fillRect(x + width - 24, y + 12, 7, 7, ZenTheme.RED);
    }

    private static void drawLauncher() {
        Framebuffer.fillRect(18, 48, 202, 108, ZenTheme.ELEVATED);
        Framebuffer.drawBorder(18, 48, 202, 108, ZenTheme.PRIMARY);
        BitmapFont.drawText("APPLICATIONS", 30, 58, 1, ZenTheme.MUTED);
        Framebuffer.fillRect(26, 78, 186, 30, ZenTheme.SURFACE);
        BitmapFont.drawText("TERMINAL", 40, 88, 1, ZenTheme.WHITE);
        Framebuffer.fillRect(26, 112, 186, 30, ZenTheme.SURFACE);
        BitmapFont.drawText("SETTINGS", 40, 122, 1, ZenTheme.WHITE);
    }

    private static void drawPointer() {
        Framebuffer.fillRect(cursorX, cursorY, 2, 14, ZenTheme.WHITE);
        Framebuffer.fillRect(cursorX, cursorY, 9, 2, ZenTheme.WHITE);
        Framebuffer.fillRect(cursorX + 2, cursorY + 3, 2, 6, ZenTheme.ACCENT);
    }

    private static void drawNumber(int value, int x, int y, int color) {
        if (value < 0) { BitmapFont.drawChar('-', x, y, 1, color, 0); return; }
        int divisor = 1;
        while (value / divisor >= 10 && divisor < 100000000) divisor *= 10;
        int col = 0;
        while (divisor > 0) {
            int digit = value / divisor % 10;
            BitmapFont.drawChar('0' + digit, x + col * 8, y, 1, color, 0);
            divisor /= 10; col++;
        }
    }

    private static int hit(int x, int y, int left, int top, int width, int height) {
        return x >= left && y >= top && x < left + width && y < top + height ? 1 : 0;
    }

    private static int clamp(int value, int low, int high) {
        if (high < low) return low;
        if (value < low) return low;
        if (value > high) return high;
        return value;
    }
}
