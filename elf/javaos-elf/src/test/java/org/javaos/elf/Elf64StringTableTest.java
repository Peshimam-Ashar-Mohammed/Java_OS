package org.javaos.elf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import org.javaos.elf.model.Elf64StringTable;
import org.junit.jupiter.api.Test;

class Elf64StringTableTest {

    @Test
    void startsWithMandatoryNulByteAndDeduplicatesEntries() {
        Elf64StringTable table = new Elf64StringTable();
        assertEquals(0, table.add(""));
        assertEquals(1, table.size());

        int textOffset = table.add(".text");
        int shstrtabOffset = table.add(".shstrtab");
        assertEquals(1, textOffset);
        assertEquals(7, shstrtabOffset);

        // Deduplication returns identical offset without growing table
        assertEquals(textOffset, table.add(".text"));
        assertEquals(17, table.size());

        byte[] expected = "\0.text\0.shstrtab\0".getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(expected, table.toByteArray());
    }

    @Test
    void rejectsEmbeddedNulCharacter() {
        Elf64StringTable table = new Elf64StringTable();
        assertThrows(IllegalArgumentException.class, () -> table.add("bad\0name"));
    }
}
