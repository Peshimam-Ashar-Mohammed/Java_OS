package org.javaos.kernel.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BitmapFontTest {
    @Test
    void decodesBasicLatinGlyphRowsAndRejectsOutsideRange() {
        assertEquals(0x0C, BitmapFont.row('A', 0));
        assertEquals(0x3E, BitmapFont.row('0', 0));
        assertEquals(0x00, BitmapFont.row(' ', 3));
        assertEquals(0, BitmapFont.row(31, 0));
        assertEquals(0, BitmapFont.row(127, 0));
        assertEquals(0, BitmapFont.row('A', 8));
    }

    @Test
    void decodesHexRows() {
        assertEquals(0x0C, BitmapFont.decodeRow('0', 'c'));
        assertEquals(0xFF, BitmapFont.decodeRow('f', 'f'));
    }
}
