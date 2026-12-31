package org.javaos.kernel.gui;

import org.javaos.kernel.mem.UnsafeMemory;

/** Bounded framebuffer terminal surface mirrored from the existing single J-Shell console. */
public final class GraphicalTerminal {
    private static final long HISTORY_OFFSET = 0x7000L;
    private static final int HISTORY_LINES = 64;
    private static final int MAX_COLUMNS = 72;
    private static final int CELL = 16;
    private static final int LINE = 19;
    private static int initialized;
    private static int windowX;
    private static int windowY;
    private static int windowWidth;
    private static int windowHeight;
    private static int contentX;
    private static int contentY;
    private static int columns;
    private static int rows;
    private static int cursorColumn;
    private static int currentLine;
    private static int viewTop;
    private static int visible = 1;

    private GraphicalTerminal() { }

    public static int init() {
        if (Framebuffer.isInitialized() == 0) return 0;
        windowWidth = Framebuffer.width() - 64;
        windowHeight = Framebuffer.height() - 104;
        if (windowWidth > 1180) windowWidth = 1180;
        if (windowHeight > 680) windowHeight = 680;
        if (windowWidth < 240) windowWidth = Framebuffer.width() - 16;
        if (windowHeight < 100) windowHeight = Framebuffer.height() - 16;
        windowX = (Framebuffer.width() - windowWidth) / 2;
        windowY = (Framebuffer.height() - windowHeight) / 2;
        contentX = windowX + 14;
        contentY = windowY + 48;
        columns = (windowWidth - 28) / CELL;
        if (columns > MAX_COLUMNS) columns = MAX_COLUMNS;
        if (columns < 1) columns = 1;
        rows = (windowHeight - 62) / LINE;
        if (rows > 38) rows = 38;
        if (rows < 1) rows = 1;
        cursorColumn = 0;
        currentLine = 0;
        viewTop = 0;
        visible = 1;

        long base = UnsafeMemory.bssBase() + HISTORY_OFFSET;
        int i = 0;
        while (i < HISTORY_LINES * MAX_COLUMNS) {
            UnsafeMemory.writeByte(base + i, 0);
            i = i + 1;
        }
        drawWindow();
        initialized = 1;
        return 1;
    }

    public static void writeString(String text, int color) {
        if (initialized == 0 || text == null) return;
        int i = 0;
        while (i < text.length()) {
            writeChar(text.charAt(i), color);
            i = i + 1;
        }
    }

    /** Writes printable ASCII, wraps lines, and keeps a 64-line kernel scrollback ring. */
    public static void writeChar(int ch, int color) {
        if (initialized == 0) return;
        if (ch == '\r') {
            cursorColumn = 0;
            clearLine(currentLine);
            paintVisibleRow(currentLine);
            return;
        }
        if (ch == '\n') {
            newLine();
            return;
        }
        if (ch == '\b') {
            if (cursorColumn > 0) cursorColumn = cursorColumn - 1;
            return;
        }
        if (ch == '\t') {
            int count = 4 - cursorColumn % 4;
            while (count > 0) { writeChar(' ', color); count = count - 1; }
            return;
        }
        if (ch < 32 || ch > 126) return;
        if (cursorColumn >= columns) newLine();

        long cell = historyAddress(currentLine, cursorColumn);
        UnsafeMemory.writeByte(cell, ch);
        int visibleRow = visibleRow(currentLine);
        if (visible == 1 && visibleRow >= 0 && visibleRow < rows) {
            paintCell(cursorColumn, visibleRow, ch, color);
        }
        cursorColumn = cursorColumn + 1;
        drawCursor();
    }

    public static void clearToEndOfLine() {
        if (initialized == 0) return;
        int col = cursorColumn;
        while (col < columns) {
            UnsafeMemory.writeByte(historyAddress(currentLine, col), 0);
            col = col + 1;
        }
        paintVisibleRow(currentLine);
    }

    public static void clear() {
        if (initialized == 0) return;
        int i = 0;
        long base = UnsafeMemory.bssBase() + HISTORY_OFFSET;
        while (i < HISTORY_LINES * MAX_COLUMNS) {
            UnsafeMemory.writeByte(base + i, 0);
            i = i + 1;
        }
        cursorColumn = 0;
        currentLine = 0;
        viewTop = 0;
        repaint();
    }

    public static int cursorColumn() { return cursorColumn; }
    public static int currentLine() { return currentLine; }
    public static int columns() { return columns; }
    public static int rows() { return rows; }
    public static int x() { return windowX; }
    public static int y() { return windowY; }
    public static int width() { return windowWidth; }
    public static int height() { return windowHeight; }
    public static int isVisible() { return visible; }

    public static void setVisible(int shown) {
        visible = shown != 0 ? 1 : 0;
        if (visible == 1) { drawWindow(); repaint(); }
    }

    public static void moveTo(int x, int y) {
        if (initialized == 0) return;
        windowX = clamp(x, 0, Framebuffer.width() - windowWidth);
        windowY = clamp(y, 42, Framebuffer.height() - windowHeight);
        contentX = windowX + 14;
        contentY = windowY + 48;
        if (visible != 0) { drawWindow(); repaint(); }
    }

    public static void resize(int width, int height) {
        if (initialized == 0) return;
        windowWidth = clamp(width, 300, Framebuffer.width() - 16);
        windowHeight = clamp(height, 150, Framebuffer.height() - 58);
        columns = (windowWidth - 28) / CELL;
        if (columns > MAX_COLUMNS) columns = MAX_COLUMNS;
        rows = (windowHeight - 62) / LINE;
        if (rows > 38) rows = 38;
        contentX = windowX + 14;
        contentY = windowY + 48;
        if (visible != 0) { drawWindow(); repaint(); }
    }

    public static void redraw() { if (visible != 0) { drawWindow(); repaint(); } }

    public static void writeInt(int value, int color) {
        long number = value;
        if (number < 0L) {
            writeChar('-', color);
            number = -number;
        }
        writeUnsigned(number, color);
    }

    public static void writeUInt64(long number, int color) {
        if (number < 0L) return; // Kernel counters and sizes are bounded to signed-positive values.
        writeUnsigned(number, color);
    }

    public static void writeHex64(long number, int color) {
        int shift = 60;
        writeString("0x", color);
        while (shift >= 0) {
            int digit = (int) ((number >>> shift) & 15L);
            writeChar(hexDigit(digit), color);
            shift = shift - 4;
        }
    }

    public static void writeHex32(int number, int color) {
        writeString("0x", color);
        int shift = 28;
        while (shift >= 0) {
            int digit = (number >>> shift) & 15;
            writeChar(hexDigit(digit), color);
            shift = shift - 4;
        }
    }

    private static void writeUnsigned(long number, int color) {
        if (number >= 10L) writeUnsigned(number / 10L, color);
        writeChar('0' + (int) (number % 10L), color);
    }

    private static int hexDigit(int digit) {
        if (digit < 10) return '0' + digit;
        return 'A' + digit - 10;
    }

    private static int clamp(int value, int low, int high) {
        if (value < low) return low;
        if (value > high) return high;
        return value;
    }

    private static void newLine() {
        cursorColumn = 0;
        currentLine = (currentLine + 1) % HISTORY_LINES;
        clearLine(currentLine);
        int visible = (currentLine - viewTop + HISTORY_LINES) % HISTORY_LINES;
        if (visible >= rows) viewTop = (viewTop + 1) % HISTORY_LINES;
        repaint();
    }

    private static long historyAddress(int line, int col) {
        return UnsafeMemory.bssBase() + HISTORY_OFFSET + (long) line * MAX_COLUMNS + col;
    }

    private static int visibleRow(int line) {
        return (line - viewTop + HISTORY_LINES) % HISTORY_LINES;
    }

    private static void clearLine(int line) {
        int col = 0;
        while (col < MAX_COLUMNS) {
            UnsafeMemory.writeByte(historyAddress(line, col), 0);
            col = col + 1;
        }
    }

    private static void drawWindow() {
        Framebuffer.fillRect(windowX, windowY, windowWidth, windowHeight, ZenTheme.SURFACE);
        Framebuffer.drawBorder(windowX, windowY, windowWidth, windowHeight, ZenTheme.PRIMARY);
        Framebuffer.fillRect(windowX + 1, windowY + 1, windowWidth - 2, 32, ZenTheme.DEEP);
        BitmapFont.drawText("TERMINAL  |  ZENJAVAOS", windowX + 16, windowY + 10, 1, ZenTheme.WHITE);
        Framebuffer.fillRect(windowX + windowWidth - 78, windowY + 12, 7, 7, ZenTheme.ACCENT);
        Framebuffer.fillRect(windowX + windowWidth - 50, windowY + 14, 8, 2, ZenTheme.MUTED);
        Framebuffer.fillRect(windowX + windowWidth - 24, windowY + 12, 7, 7, ZenTheme.RED);
        Framebuffer.fillRect(contentX, contentY, columns * CELL, rows * LINE, ZenTheme.BACKGROUND);
        Framebuffer.drawBorder(contentX - 1, contentY - 1, columns * CELL + 2, rows * LINE + 2,
                ZenTheme.ELEVATED);
        Framebuffer.fillRect(windowX + windowWidth - 10, windowY + windowHeight - 10, 6, 6, ZenTheme.MUTED);
    }

    private static void repaint() {
        Framebuffer.fillRect(contentX, contentY, columns * CELL, rows * LINE, ZenTheme.BACKGROUND);
        int row = 0;
        while (row < rows) {
            int line = (viewTop + row) % HISTORY_LINES;
            paintVisibleRow(line);
            row = row + 1;
        }
        drawCursor();
    }

    private static void paintVisibleRow(int line) {
        int row = visibleRow(line);
        if (row < 0 || row >= rows) return;
        int col = 0;
        while (col < columns) {
            int ch = UnsafeMemory.readByte(historyAddress(line, col));
            if (ch != 0) paintCell(col, row, ch, ZenTheme.WHITE);
            col = col + 1;
        }
    }

    private static void paintCell(int col, int row, int ch, int color) {
        int x = contentX + col * CELL;
        int y = contentY + row * LINE;
        Framebuffer.fillRect(x, y, CELL, LINE, ZenTheme.BACKGROUND);
        BitmapFont.drawChar(ch, x, y, 2, color, 0);
    }

    private static void drawCursor() {
        int row = visibleRow(currentLine);
        if (row >= 0 && row < rows && cursorColumn < columns) {
            int x = contentX + cursorColumn * CELL;
            int y = contentY + row * LINE + 16;
            Framebuffer.fillRect(x, y, 10, 2, ZenTheme.ACCENT);
        }
    }
}
