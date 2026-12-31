package org.javaos.kernel.runtime;

/**
 * Subclass overriding {@link #increment()} to prove live polymorphic vtable dispatch on bare metal.
 */
public class DoubleCounter extends Counter {

    public DoubleCounter(int initial) {
        super(initial);
    }

    @Override
    public void increment() {
        this.value = this.value + 2;
    }
}
