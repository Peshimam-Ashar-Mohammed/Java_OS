package org.javaos.elf.io;

/**
 * Thrown when an ELF64 structure or serialized binary fails specification validation.
 */
public final class ElfValidationException extends RuntimeException {

    public ElfValidationException(String message) {
        super(message);
    }

    public ElfValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
