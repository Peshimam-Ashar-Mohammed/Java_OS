package org.javaos.elf.model;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Builds an ELF string table ({@code .shstrtab} or {@code .strtab}) with NUL-terminated UTF-8 entries.
 *
 * <p>Per the ELF64 specification, byte 0 is always {@code 0x00} so that offset {@code 0} represents
 * the empty string.</p>
 */
public final class Elf64StringTable {

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final Map<String, Integer> offsets = new LinkedHashMap<>();

    public Elf64StringTable() {
        buffer.write(0);
        offsets.put("", 0);
    }

    /**
     * Adds a string if not already present and returns its byte offset within the table.
     */
    public int add(String value) {
        Objects.requireNonNull(value, "String table entry must not be null");
        if (value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("String table entry must not contain embedded NUL bytes");
        }
        Integer existing = offsets.get(value);
        if (existing != null) {
            return existing;
        }
        int offset = buffer.size();
        byte[] encoded = value.getBytes(StandardCharsets.UTF_8);
        buffer.write(encoded, 0, encoded.length);
        buffer.write(0);
        offsets.put(value, offset);
        return offset;
    }

    /**
     * Returns the serialized string table bytes.
     */
    public byte[] toByteArray() {
        return buffer.toByteArray();
    }

    /**
     * Returns the current byte length of the string table.
     */
    public int size() {
        return buffer.size();
    }
}
