package org.javaos.aot.compiler;

/**
 * Thrown when J-AOT encounters invalid input or unsupported bytecode during compilation.
 */
public final class AotCompilationException extends RuntimeException {

    public AotCompilationException(String message) {
        super(message);
    }

    public AotCompilationException(String message, Throwable cause) {
        super(message, cause);
    }
}
