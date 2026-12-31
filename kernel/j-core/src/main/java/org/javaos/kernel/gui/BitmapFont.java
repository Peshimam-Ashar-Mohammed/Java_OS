package org.javaos.kernel.gui;

/**
 * Public-domain 8x8 basic Latin bitmap font, encoded as printable hex bytes in kernel rodata.
 * Source: Daniel Hepper, font8x8_basic.h (IBM public-domain VGA font derivative).
 */
public final class BitmapFont {
    private static final String DATA =
            "0000000000000000183c3c1818001800363600000000000036367f367f3636000c3e031e301f0c00" +
            "006333180c6663001c361c6e3b336e000606030000000000180c0606060c1800060c1818180c0600" +
            "00663cff3c660000000c0c3f0c0c000000000000000c0c060000003f0000000000000000000c0c00" +
            "6030180c060301003e63737b6f673e000c0e0c0c0c0c3f001e33301c06333f001e33301c30331e00" +
            "383c36337f3078003f031f3030331e001c06031f33331e003f3330180c0c0c001e33331e33331e00" +
            "1e33333e30180e00000c0c00000c0c00000c0c00000c0c06180c0603060c180000003f00003f0000" +
            "060c1830180c06001e3330180c000c003e637b7b7b031e000c1e33333f3333003f66663e66663f00" +
            "3c66030303663c001f36666666361f007f46161e16467f007f46161e16060f003c66030373667c00" +
            "3333333f333333001e0c0c0c0c0c1e007830303033331e006766361e366667000f06060646667f00" +
            "63777f7f6b63630063676f7b736363001c36636363361c003f66663e06060f001e3333333b1e3800" +
            "3f66663e366667001e33070e38331e003f2d0c0c0c0c1e003333333333333f0033333333331e0c00" +
            "6363636b7f7763006363361c1c3663003333331e0c0c1e007f6331184c667f001e06060606061e00" +
            "03060c18306040001e18181818181e00081c36630000000000000000000000ff0c0c180000000000" +
            "00001e303e336e000706063e66663b0000001e3303331e003830303e33336e0000001e333f031e00" +
            "1c36060f06060f0000006e33333e301f0706366e666667000c000e0c0c0c1e00300030303033331e" +
            "070666361e3667000e0c0c0c0c0c1e000000337f7f6b630000001f333333330000001e3333331e00" +
            "00003b66663e060f00006e33333e307800003b6e66060f0000003e031e301f00080c3e0c0c2c1800" +
            "0000333333336e0000003333331e0c000000636b7f7f3600000063361c36630000003333333e301f" +
            "00003f190c263f00380c0c070c0c38001818180018181800070c0c380c0c07006e3b000000000000" +
            "0000000000000000";

    private BitmapFont() { }

    /** Returns one 8-pixel row for printable ASCII, or a blank row for unsupported input. */
    public static int row(int ascii, int row) {
        if (ascii < 32 || ascii > 126 || row < 0 || row > 7) {
            return 0;
        }
        int offset = (ascii - 32) * 16 + row * 2;
        return decodeRow(DATA.charAt(offset), DATA.charAt(offset + 1));
    }

    /** Pure helper for decoding two printable hex digits; used by host tests. */
    public static int decodeRow(int high, int low) {
        return (hexValue(high) << 4) | hexValue(low);
    }

    /** Draws one printable ASCII glyph, optionally painting its background. */
    public static void drawChar(int ascii, int x, int y, int scale, int foreground, int background) {
        if (scale < 1 || scale > 4) return;
        if (ascii < 32 || ascii > 126) ascii = '?';
        int row = 0;
        while (row < 8) {
            int bits = row(ascii, row);
            int col = 0;
            while (col < 8) {
                if (((bits >>> col) & 1) != 0) {
                    Framebuffer.fillRect(x + col * scale, y + row * scale, scale, scale, foreground);
                } else if (background != 0) {
                    Framebuffer.fillRect(x + col * scale, y + row * scale, scale, scale, background);
                }
                col = col + 1;
            }
            row = row + 1;
        }
    }

    /** Draws ASCII text and returns its final x position; newline starts the next glyph row. */
    public static int drawText(String text, int x, int y, int scale, int foreground) {
        if (text == null || scale < 1 || scale > 4) return x;
        int startX = x;
        int index = 0;
        while (index < text.length()) {
            int ch = text.charAt(index);
            if (ch == '\n') {
                x = startX;
                y = y + 8 * scale;
            } else {
                drawChar(ch, x, y, scale, foreground, 0);
                x = x + 8 * scale;
            }
            index = index + 1;
        }
        return x;
    }

    private static int hexValue(int value) {
        if (value >= '0' && value <= '9') return value - '0';
        return value - 'a' + 10;
    }
}
